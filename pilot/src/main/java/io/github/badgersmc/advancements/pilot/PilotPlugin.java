package io.github.badgersmc.advancements.pilot;

import com.fren_gor.ultimateAdvancementAPI.AdvancementTab;
import com.fren_gor.ultimateAdvancementAPI.UltimateAdvancementAPI;
import com.fren_gor.ultimateAdvancementAPI.advancement.Advancement;
import com.fren_gor.ultimateAdvancementAPI.advancement.BaseAdvancement;
import com.fren_gor.ultimateAdvancementAPI.advancement.RootAdvancement;
import com.fren_gor.ultimateAdvancementAPI.advancement.display.AdvancementDisplay;
import com.fren_gor.ultimateAdvancementAPI.util.AdvancementUtils;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

/** Deliberately excludes the full distribution's bundled trees and reward executors. */
public final class PilotPlugin extends JavaPlugin implements ProjectionService {

    private static final String STAFF_PRESENCE = "enthusiastaff:hidden_presence";

    private UltimateAdvancementAPI api;
    private final Map<String, Tree> trees = new LinkedHashMap<>();
    private DiscordAdvancementAnnouncer discord;
    private final CrownCelebration crown = new CrownCelebration();

    private record Tree(
        Plugin owner,
        AdvancementTab tab,
        RootAdvancement root,
        Map<String, BaseAdvancement> nodes,
        Registration registration
    ) {}

    @Override
    public void onEnable() {
        saveDefaultConfig();
        api = UltimateAdvancementAPI.getInstance(this);
        if (getConfig().getBoolean("discord.enabled", false) &&
            getServer().getPluginManager().isPluginEnabled("DiscordSRV")) {
            discord = new DiscordAdvancementAnnouncer(this);
        }
        getServer()
            .getServicesManager()
            .register(
                ProjectionService.class,
                this,
                this,
                ServicePriority.Normal
            );
        getLogger().info(
            "Projection-only pilot enabled. No default challenge trees or rewards are loaded."
        );
        Objects.requireNonNull(getCommand("enthusia-export-catalogue")).setExecutor((sender, command, label, args) -> {
            if (!(sender instanceof org.bukkit.command.ConsoleCommandSender)
                || !getConfig().getBoolean("website.local-catalogue-export", false)) {
                sender.sendMessage("Local catalogue export is disabled or requires the local server console.");
                return true;
            }
            Map<String, Object> snapshot = websiteAchievements();
            if (((List<?>) snapshot.get("items")).isEmpty()) {
                sender.sendMessage("No registered provider definitions; no catalogue was exported."); return true;
            }
            try {
                java.nio.file.Path directory = getDataFolder().toPath().resolve("website-export");
                java.nio.file.Path output = PublicCatalogueFiles.write(directory, snapshot);
                sender.sendMessage("Exported registered catalogue to " + output);
            } catch (java.io.IOException error) {
                getLogger().warning("Local catalogue export failed: " + error.getClass().getSimpleName());
                sender.sendMessage("Local catalogue could not be saved.");
            }
            return true;
        });
    }

    @Override
    public void onDisable() {
        getServer().getServicesManager().unregisterAll(this);
        if (api != null) api.unregisterPluginAdvancementTabs();
        trees.clear();
        crown.clear();
        discord = null;
    }

    private void mainThread() {
        if (!Bukkit.isPrimaryThread()) throw new IllegalStateException(
            "Projection API requires the server thread"
        );
    }

    /** Additive public catalogue for the website bridge. Invoke on the server thread. */
    public Map<String, Object> websiteAchievements() {
        mainThread();
        Map<String, List<Node>> definitions = new LinkedHashMap<>();
        trees.forEach((namespace, tree) -> definitions.put(namespace, tree.registration().definitions()));
        return PublicAchievementCatalog.build(definitions, java.time.Instant.now());
    }

    /** Opt-in requested loaded individuals only. Never loads users or grants/redeems anything. */
    public Map<String, Object> websitePlayerAchievements(List<java.util.UUID> requested) {
        mainThread();
        if (!getConfig().getBoolean("website.public-player-completions", false))
            throw new IllegalStateException("Public player completion export is disabled");
        return PublicPlayerAchievements.build(requested, id -> {
            Player player = Bukkit.getPlayer(id);
            if (trees.isEmpty() || !isPubliclyPresent(player) || !ready(player)) return null;
            List<String> completed = new java.util.ArrayList<>();
            for (Tree tree : trees.values()) for (Node definition : tree.registration().definitions()) {
                BaseAdvancement node = tree.nodes().get(definition.key());
                if (node != null && node.isGranted(player)) completed.add(definition.title());
            }
            return new PublicPlayerAchievements.Completion(player.getName(), completed);
        }, java.time.Instant.now());
    }

    /** Match the backend's public presence signal; an uncertain read must not reveal a live session. */
    @SuppressWarnings("deprecation") // EnthusiaStaff publishes a live, non-persisted Bukkit metadata signal.
    private static boolean isPubliclyPresent(Player player) {
        if (player == null || !player.isOnline()) return false;
        try {
            var staff = Bukkit.getPluginManager().getPlugin("EnthusiaStaff");
            if (staff != null && !staff.isEnabled()) return false;
            boolean staffConfirmedPublic = staff == null;
            for (var signal : player.getMetadata(STAFF_PRESENCE)) {
                if (!Boolean.FALSE.equals(signal.value())) return false;
                if (staff != null && signal.getOwningPlugin() == staff) staffConfirmedPublic = true;
            }
            // Respect ordinary vanish as well; it can exist independently of the Staff Mode signal.
            return staffConfirmedPublic && player.getMetadata("vanished").stream()
                .allMatch(signal -> Boolean.FALSE.equals(signal.value()));
        } catch (RuntimeException | LinkageError unavailable) {
            return false;
        }
    }

    private record Branch(Plugin owner, Registration source, List<Node> placed) {}

    @Override
    public boolean registerKothBranch(Plugin owner, List<Node> definitions) {
        mainThread();
        if (owner == null || !"EnthusiaKOTH".equals(owner.getName()))
            throw new IllegalArgumentException("KOTH cards require the EnthusiaKOTH owner");
        Tree prior = trees.get(GuildKothLayout.BRANCH);
        assertTreeOwner(prior, owner);
        Tree host = trees.get(GuildKothLayout.HOST);
        if (host == null || !"LumaGuilds".equals(host.owner().getName())) return false;
        if (definitions == null || definitions.isEmpty()) throw new IllegalArgumentException("Missing KOTH cards");
        if (prior != null && prior.tab() == host.tab() && prior.registration().definitions().equals(definitions)) {
            return true;
        }
        if (!GuildKothLayout.accepts(host.registration().definitions())) return false;
        Registration logical = Registration.validated(GuildKothLayout.BRANCH, host.registration().icon(), definitions);
        Branch branch = branch(owner, logical, host.registration());
        replaceTree(host.owner(), GuildKothLayout.HOST, host, host.registration(), branch);
        return true;
    }

    private static Branch branch(Plugin owner, Registration source, Registration host) {
        return new Branch(owner, source, GuildKothLayout.place(host.definitions(), source.definitions()));
    }

    @Override
    public void registerTree(Plugin owner, String namespace, ItemStack icon, List<Node> definitions) {
        mainThread();
        Objects.requireNonNull(owner, "Missing owner");
        // Older KOTH providers still call the original entry point. Never make an ekoth tab.
        if (GuildKothLayout.BRANCH.equals(namespace)) {
            if (!registerKothBranch(owner, definitions))
                throw new IllegalStateException("Waiting for the Guild Mastery tab");
            return;
        }
        Tree existing = trees.get(namespace);
        assertTreeOwner(existing, owner);
        Registration registration = Registration.validated(namespace, icon, definitions);
        Tree prior = GuildKothLayout.HOST.equals(namespace) ? trees.get(GuildKothLayout.BRANCH) : null;
        Branch keep = null;
        if (prior != null && GuildKothLayout.accepts(registration.definitions())) {
            keep = branch(prior.owner(), prior.registration(), registration);
        }
        replaceTree(owner, namespace, existing, registration, keep);
    }

    private void replaceTree(
        Plugin owner,
        String namespace,
        Tree existing,
        Registration registration,
        Branch branch
    ) {
        boolean mastery = GuildKothLayout.HOST.equals(namespace);
        Tree oldBranch = mastery ? trees.get(GuildKothLayout.BRANCH) : null;
        List<Player> viewers = mastery && existing != null ? List.copyOf(existing.tab().getPlayers()) : List.of();
        if (existing != null) api.unregisterAdvancementTab(namespace);
        // Keep LinkedHashMap slots stable. A disposed UAA tab must never serve another call.
        if (oldBranch != null) crown.clear();
        try {
            install(owner, namespace, registration, branch);
        } catch (RuntimeException failure) {
            trees.remove(namespace);
            if (mastery) trees.remove(GuildKothLayout.BRANCH);
            if (existing != null) {
                try {
                    Branch restore = oldBranch == null ? null :
                        branch(oldBranch.owner(), oldBranch.registration(), existing.registration());
                    install(existing.owner(), namespace, existing.registration(), restore);
                } catch (RuntimeException recovery) {
                    if (recovery != failure) failure.addSuppressed(recovery);
                }
            }
            throw failure;
        } finally {
            if (!viewers.isEmpty()) restoreViewers(trees.get(namespace), viewers);
        }
    }

    private void restoreViewers(Tree replacement, List<Player> viewers) {
        if (replacement == null) return;
        for (Player player : viewers) {
            try {
                // Showing the layout does not mean the player earned any Guilds progress.
                if (ready(player)) replacement.tab().showTab(player);
            } catch (RuntimeException unavailable) {
                getLogger().warning("Guild Mastery viewer will resync on the next provider update");
            }
        }
    }

    private void install(Plugin owner, String namespace, Registration registration, Branch branch) {
        AdvancementTab tab = api.createAdvancementTab(namespace);
        try {
            var root = rootAdvancement(tab, registration.icon());
            Map<String, BaseAdvancement> nodes = new LinkedHashMap<>();
            for (Node definition : registration.definitions()) {
                nodes.put(definition.key(), createNode(namespace, definition, root, nodes));
            }
            Map<String, BaseAdvancement> cards = new LinkedHashMap<>();
            if (branch != null) {
                for (Node node : branch.placed()) {
                    String key = node.key().substring(GuildKothLayout.PREFIX.length());
                    var parent = node.parentKey().startsWith(GuildKothLayout.PREFIX)
                        ? cards.get(node.parentKey().substring(GuildKothLayout.PREFIX.length()))
                        : nodes.get(node.parentKey());
                    cards.put(key, new BaseAdvancement(node.key(), nodeDisplay(node), parent,
                        ProjectionChecks.criteria(GuildKothLayout.BRANCH, key)));
                }
            }
            var all = new java.util.LinkedHashSet<>(nodes.values());
            all.addAll(cards.values());
            tab.registerAdvancements(root, all);
            trees.put(namespace, new Tree(owner, tab, root, nodes, registration));
            if (branch != null) {
                // Two disjoint maps and owners, one physical tab. The website also sees the
                // original logical IDs, not a second copy of either provider's rewards.
                trees.put(GuildKothLayout.BRANCH, new Tree(branch.owner(), tab, root, cards, branch.source()));
            } else if (GuildKothLayout.HOST.equals(namespace)) {
                trees.remove(GuildKothLayout.BRANCH);
            }
        } catch (RuntimeException failure) {
            try {
                api.unregisterAdvancementTab(namespace);
            } catch (RuntimeException cleanup) {
                if (cleanup != failure) failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    private static void assertTreeOwner(Tree existing, Plugin owner) {
        if (existing != null && existing.owner() != owner) {
            throw new IllegalStateException("Namespace already owned");
        }
    }

    private static RootAdvancement rootAdvancement(AdvancementTab tab, ItemStack icon) {
        // Progress sync never emits toasts or chat; live celebration is explicit.
        return new RootAdvancement(tab, "root", PilotDisplays.rootDisplay(icon), "minecraft:textures/block/stone.png");
    }

    static AdvancementDisplay rootDisplay(ItemStack icon) {
        return PilotDisplays.rootDisplay(icon);
    }

    private static BaseAdvancement createNode(
        String namespace,
        Node definition,
        RootAdvancement root,
        Map<String, BaseAdvancement> nodes
    ) {
        Advancement parent =
            definition.parentKey() == null
                ? root
                : nodes.get(definition.parentKey());
        return new BaseAdvancement(
            definition.key(),
            nodeDisplay(definition),
            parent,
            ProjectionChecks.criteria(namespace, definition.key())
        );
    }

    static AdvancementDisplay nodeDisplay(Node definition) {
        return PilotDisplays.nodeDisplay(definition);
    }

    @Override
    public void removeTree(Plugin owner, String namespace) {
        mainThread();
        Tree tree = trees.get(namespace);
        if (tree == null || tree.owner() != owner) return;
        if (GuildKothLayout.BRANCH.equals(namespace)) {
            Tree host = Objects.requireNonNull(trees.get(GuildKothLayout.HOST));
            replaceTree(host.owner(), GuildKothLayout.HOST, host, host.registration(), null);
            return;
        }
        api.unregisterAdvancementTab(namespace);
        trees.remove(namespace);
        if (GuildKothLayout.HOST.equals(namespace) && trees.remove(GuildKothLayout.BRANCH) != null) {
            crown.clear();
        }
    }

    @Override
    public boolean ready(Player player) {
        // Never project one player's personal completion into a shared UAA team.
        return (
            player.isOnline() &&
            api.isLoaded(player) &&
            api.getTeamProgression(player).getSize() == 1
        );
    }

    @Override
    public void project(
        Plugin owner,
        String namespace,
        Player player,
        Map<String, Integer> progress
    ) {
        mainThread();
        Tree tree = ownedTree(owner, namespace);
        if (tree == null) return;
        // Snapshot and validate every entry before granting the root, showing a tab, or changing nodes.
        Map<String, Integer> checked = ProjectionChecks.checkedProgress(
            progress
        );
        if (!ready(player)) return;
        showTree(tree, player, !GuildKothLayout.BRANCH.equals(namespace));
        for (var entry : checked.entrySet()) {
            if (CrownCelebration.matches(namespace, entry.getKey())) {
                BaseAdvancement node = tree.nodes().get(entry.getKey());
                if (node == null || !"EnthusiaKOTH".equals(owner.getName())) continue;
                boolean previouslyGranted = node.isGranted(player);
                projectNode(tree, namespace, player, entry.getKey(), entry.getValue());
                // A failed or deferred UAA write cannot arm a later celebration.
                boolean delivered = entry.getValue() != 1000 || node.isGranted(player);
                crown.observe(player, entry.getValue(), previouslyGranted || !delivered, Bukkit.getCurrentTick());
            } else {
                projectNode(tree, namespace, player, entry.getKey(), entry.getValue());
            }
        }
    }

    private static void showTree(Tree tree, Player player, boolean ownsRoot) {
        // Solo participation may reveal the tab, but only LumaGuilds grants its own root.
        if (ownsRoot && !tree.root().isGranted(player)) tree.root().grant(player, false);
        if (!tree.tab().isShownTo(player)) tree.tab().showTab(player);
    }

    private static void projectNode(
        Tree tree,
        String namespace,
        Player player,
        String key,
        int value
    ) {
        BaseAdvancement node = tree.nodes().get(key);
        if (node == null || value < 0 || value > 1000) return;
        int clientValue = ProjectionChecks.clientProgress(namespace, key, value);
        if (node.getProgression(player) != clientValue) {
            node.setProgression(player, clientValue, false);
        }
    }

    private Tree ownedTree(Plugin owner, String namespace) {
        if (owner == null) throw new IllegalArgumentException(
            "Missing projection owner"
        );
        Tree tree = trees.get(namespace);
        if (
            tree != null && tree.owner() != owner
        ) throw new IllegalArgumentException(
            "Namespace is owned by a different provider: " + namespace
        );
        return tree;
    }

    static Map<String, Integer> checkedProgress(Map<String, Integer> progress) {
        return ProjectionChecks.checkedProgress(progress);
    }

    static int clientProgress(int verifiedValue) {
        return ProjectionChecks.clientProgress(verifiedValue);
    }

    @Override
    public void celebrate(
        Plugin owner,
        String namespace,
        Player player,
        String key
    ) {
        celebrate(owner, namespace, player, key, true);
    }

    @Override
    public void celebrate(
        Plugin owner,
        String namespace,
        Player player,
        String key,
        boolean announce
    ) {
        mainThread();
        Tree tree = ownedTree(owner, namespace);
        if (tree == null || !ready(player)) return;
        BaseAdvancement node = tree.nodes().get(key);
        if (node == null || !node.isGranted(player)) return;
        boolean special = CrownCelebration.matches(namespace, key);
        if (special && (!"EnthusiaKOTH".equals(owner.getName()) ||
            !crown.consume(player, Bukkit.getCurrentTick()))) return;
        var toastFrame = LastWatchToastPolicy.toastFrame(namespace, key, node.getDisplay().getFrame());
        LastWatchToastPolicy.show(node, player, AdvancementUtils::displayToast, toastFrame);
        if (special) CrownCelebration.play(player, CrownCelebration.bedrock(player));
        if (!announce) return;
        if (
            Boolean.FALSE.equals(
                player
                    .getWorld()
                    .getGameRuleValue(
                        com.fren_gor.ultimateAdvancementAPI.util.AdvancementUtils.SHOW_ADVANCEMENT_MESSAGES_GAMERULE
                    )
            )
        ) return;
        var message = MinecraftAdvancementColors.format(
            node.getAnnounceMessage(player), node.getDisplay().getFrame(),
            new MinecraftAdvancementColors.Announcement(namespace, key, node.getDisplay().getTitle())
        );
        if (message != null) for (Player viewer : Bukkit.getOnlinePlayers()) {
            if (viewer.canSee(player)) viewer.spigot().sendMessage(message);
        }
        if (discord != null && message != null) {
            tree.registration().definitions().stream()
                .filter(definition -> definition.key().equals(key))
                .findFirst()
                .ifPresent(definition -> discord.announce(player, namespace, definition));
        }
    }
}
