package io.github.badgersmc.advancements.pilot;

import io.github.badgersmc.advancements.pilot.ProjectionService.Node;
import java.util.ArrayList;
import java.util.List;

/** Places the logical KOTH cards below Guild Mastery's last row, without editing the host. */
final class GuildKothLayout {
    static final String HOST = "lumaguilds_mastery";
    static final String BRANCH = "ekoth";
    static final String PREFIX = "koth/";
    private static final String SPINE = "guilds_root";
    private static final float GAP = 1.5f;

    private GuildKothLayout() {}

    static boolean accepts(List<Node> host) {
        return host.stream().anyMatch(node -> SPINE.equals(node.key()) && node.parentKey() == null)
            && host.stream().noneMatch(node -> node.key().startsWith(PREFIX));
    }

    static List<Node> place(List<Node> host, List<Node> rewards) {
        if (!accepts(host)) throw new IllegalArgumentException("Missing or conflicting Guild Mastery spine");
        var spine = host.stream().filter(node -> SPINE.equals(node.key())).findFirst().orElseThrow();
        float base = (float) host.stream().mapToDouble(Node::y).max().orElseThrow() + GAP;
        var placed = new ArrayList<Node>(rewards.size());
        for (Node source : rewards) {
            float x = spine.x() + source.x();
            float y = base + source.y();
            if (source.x() < 1 || source.y() < 0 || !Float.isFinite(x) || !Float.isFinite(y)
                || y < base || placed.stream().anyMatch(node ->
                    Math.abs(node.x() - x) < 1 && Math.abs(node.y() - y) < 1)) {
                throw new IllegalArgumentException("Invalid KOTH branch placement: " + source.key());
            }
            var moved = new Node(PREFIX + source.key(),
                source.parentKey() == null ? SPINE : PREFIX + source.parentKey(),
                source.title(), source.description(), source.icon(), source.customModelData(),
                source.itemModel(), source.frame(), x, y);
            PilotDisplays.nodeDisplay(moved); // reject invalid UAA coordinates before disposal
            placed.add(moved);
        }
        return List.copyOf(placed);
    }
}
