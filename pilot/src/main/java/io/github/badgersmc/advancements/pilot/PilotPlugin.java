package io.github.badgersmc.advancements.pilot;

import com.fren_gor.ultimateAdvancementAPI.AdvancementTab;
import com.fren_gor.ultimateAdvancementAPI.UltimateAdvancementAPI;
import com.fren_gor.ultimateAdvancementAPI.advancement.Advancement;
import com.fren_gor.ultimateAdvancementAPI.advancement.BaseAdvancement;
import com.fren_gor.ultimateAdvancementAPI.advancement.RootAdvancement;
import com.fren_gor.ultimateAdvancementAPI.advancement.display.AdvancementDisplay;
import com.fren_gor.ultimateAdvancementAPI.util.AdvancementUtils;
import java.util.HashSet;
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

    @Override
    public void registerTree(
        Plugin owner,
        String namespace,
        ItemStack icon,
        List<Node> definitions
    ) {
        mainThread();
        Objects.requireNonNull(owner, "Missing owner");
        Tree existing = trees.get(namespace);
        assertTreeOwner(existing, owner);
        Registration registration = Registration.validated(
            namespace,
            icon,
            definitions
        );
        replaceTree(owner, namespace, existing, registration);
    }

    private void replaceTree(
        Plugin owner,
        String namespace,
        Tree existing,
        Registration registration
    ) {
        replaceExistingTree(owner, namespace, existing);
        try {
            trees.put(
                namespace,
                createRegisteredTree(owner, namespace, registration)
            );
        } catch (RuntimeException ex) {
            restorePreviousTree(namespace, existing, ex);
            throw ex;
        }
    }

    private Tree createRegisteredTree(
        Plugin owner,
        String namespace,
        Registration registration
    ) {
        AdvancementTab tab = api.createAdvancementTab(namespace);
        try {
            return registerDefinitions(owner, namespace, registration, tab);
        } catch (RuntimeException failure) {
            try {
                api.unregisterAdvancementTab(namespace);
            } catch (RuntimeException cleanupFailure) {
                if (cleanupFailure != failure) failure.addSuppressed(
                    cleanupFailure
                );
            }
            throw failure;
        }
    }

    private void restorePreviousTree(
        String namespace,
        Tree existing,
        RuntimeException failure
    ) {
        if (existing == null) return;
        try {
            // Unregistered UAA tabs are disposed; reconstruct, never reuse the old tab.
            trees.put(
                namespace,
                createRegisteredTree(
                    existing.owner(),
                    namespace,
                    existing.registration()
                )
            );
        } catch (RuntimeException recoveryFailure) {
            if (recoveryFailure != failure) failure.addSuppressed(
                recoveryFailure
            );
        }
    }

    private static void assertTreeOwner(Tree existing, Plugin owner) {
        if (existing != null && existing.owner() != owner) {
            throw new IllegalStateException("Namespace already owned");
        }
    }

    private void replaceExistingTree(
        Plugin owner,
        String namespace,
        Tree existing
    ) {
        if (existing != null) removeTree(owner, namespace);
    }

    private static Tree registerDefinitions(
        Plugin owner,
        String namespace,
        Registration registration,
        AdvancementTab tab
    ) {
        RootAdvancement root = rootAdvancement(tab, namespace, registration.icon());
        Map<String, BaseAdvancement> nodes = new LinkedHashMap<>();
        for (Node definition : registration.definitions()) {
            nodes.put(definition.key(), createNode(namespace, definition, root, nodes));
        }
        tab.registerAdvancements(root, new HashSet<>(nodes.values()));
        return new Tree(owner, tab, root, nodes, registration);
    }

    private static RootAdvancement rootAdvancement(
        AdvancementTab tab,
        String namespace,
        ItemStack icon
    ) {
        // Progress sync never emits toasts or chat; live celebration is explicit.
        return new RootAdvancement(
            tab,
            "root",
            PilotDisplays.rootDisplay(namespace, icon),
            "minecraft:textures/block/stone.png"
        );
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
        if (tree != null && tree.owner() == owner) {
            api.unregisterAdvancementTab(namespace);
            trees.remove(namespace);
            if ("ekoth".equals(namespace)) crown.clear();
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
        showTree(tree, player);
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

    private static void showTree(Tree tree, Player player) {
        if (!tree.root().isGranted(player)) tree.root().grant(player, false);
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
