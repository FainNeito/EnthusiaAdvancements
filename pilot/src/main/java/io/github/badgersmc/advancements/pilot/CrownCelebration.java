package io.github.badgersmc.advancements.pilot;

import java.lang.ref.WeakReference;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * Presentation only. No registration, grant, progress inference from holdings, or issuance.
 * The KOTH owner must explicitly celebrate a NEW durable award immediately after projecting it.
 * History sync, reconnects and isolated renderer reloads never qualify on their own.
 */
final class CrownCelebration {
    static final String SOUND = "enthusia_last_watch:challenge.last_watch";

    private record State(WeakReference<Player> session, boolean completed, Integer tick) {}

    // Bounded and main-thread only. Eviction loses a toast rather than replaying history.
    private final Map<UUID, State> sessions = new LinkedHashMap<>(128, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<UUID, State> entry) {
            return size() > 2048;
        }
    };

    static boolean matches(String namespace, String key) {
        return "ekoth".equals(namespace) && "sovereign_crown".equals(key);
    }

    void clear() { sessions.clear(); }

    void observe(Player player, int value, boolean previouslyGranted, int tick) {
        if (value < 0 || value > 1000) return;
        UUID id = player.getUniqueId();
        State prior = sessions.get(id);
        boolean sameSession = prior != null && prior.session().get() == player;
        boolean seen = previouslyGranted || (sameSession && prior.completed());
        boolean fresh = sameSession && !seen && value == 1000;
        sessions.put(id, new State(new WeakReference<>(player), seen || value == 1000, fresh ? tick : null));
    }

    boolean consume(Player player, int tick) {
        UUID id = player.getUniqueId();
        State prior = sessions.get(id);
        if (prior == null || prior.tick() == null) return false;
        sessions.put(id, new State(prior.session(), true, null));
        return prior.session().get() == player && prior.tick() == tick;
    }

    static void play(Player player, boolean bedrock) {
        if (!bedrock && player.isOnline() && player.hasResourcePack()) {
            player.playSound(player.getLocation(), SOUND, SoundCategory.MASTER, 1f, 1f);
        }
    }

    /** Same fail-closed Java-client guard as Holidays. The generated pack is checked at release. */
    static boolean bedrock(Player player) {
        try {
            Plugin floodgate = Bukkit.getPluginManager().getPlugin("floodgate");
            if (floodgate == null) return false;
            if (!floodgate.isEnabled()) return true;
            Class<?> api = floodgate.getClass().getClassLoader().loadClass("org.geysermc.floodgate.api.FloodgateApi");
            Object instance = api.getMethod("getInstance").invoke(null);
            return !Boolean.FALSE.equals(api.getMethod("isFloodgatePlayer", UUID.class).invoke(instance, player.getUniqueId()));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return true;
        }
    }
}
