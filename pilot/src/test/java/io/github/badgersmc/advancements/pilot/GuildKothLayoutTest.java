package io.github.badgersmc.advancements.pilot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fren_gor.ultimateAdvancementAPI.AdvancementTab;
import com.fren_gor.ultimateAdvancementAPI.advancement.RootAdvancement;
import io.github.badgersmc.advancements.pilot.ProjectionService.Node;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;

/** Uses the white-banner Guild Mastery spine, not the logo-based tags tab. */
class GuildKothLayoutTest extends RegistrationTestSupport {
    private static final String MASTER = "lumaguilds_mastery";
    private static final List<Node> HOST = List.of(
        new Node("guilds_root", null, "Guild Mastery", List.of("Join"), Material.SHIELD, "TASK", 1, 16),
        new Node("industrial_revolution", "guilds_root", "Industrial Revolution", List.of("Smelt"),
            Material.FURNACE, "GOAL", 2, 17),
        new Node("first_month", "guilds_root", "The First Month", List.of("Grow"), Material.CANDLE, "TASK", 2, 32.5f));
    private static final List<Node> KOTH = List.of(
        new Node("honors/first_victor", null, "First Victor", List.of("Win"), Material.GOLDEN_SWORD, "CHALLENGE", 1, 0),
        new Node("contender", null, "Contender", List.of("Score"), Material.GOLDEN_HELMET, "GOAL", 1, 1.5f),
        new Node("cosmetics/koth_ember_sigil", "contender", "Ember Sigil", List.of("Earn"),
            Material.FIRE_CHARGE, 712, "enthusia:sigil", "TASK", 2, 1.5f));

    private static Fixture liveFixture() throws Exception {
        Fixture f = fixture();
        when(f.owner().getName()).thenReturn("LumaGuilds");
        var field = PilotPlugin.class.getDeclaredField("crown");
        field.setAccessible(true);
        field.set(f.service(), new CrownCelebration());
        return f;
    }

    private static Plugin koth() {
        Plugin koth = mock(Plugin.class);
        when(koth.getName()).thenReturn("EnthusiaKOTH");
        return koth;
    }

    private static void registerHost(Fixture f) {
        f.service().registerTree(f.owner(), MASTER, new ItemStack(Material.WHITE_BANNER), HOST);
    }

    private static Player online(Fixture f) {
        Player player = mock(Player.class);
        when(player.isOnline()).thenReturn(true);
        when(f.api().isLoaded(player)).thenReturn(true);
        when(f.api().getTeamProgression(player).getSize()).thenReturn(1);
        return player;
    }

    // The mocked ItemStacks don't provide ItemMeta; the metadata test uses a mocked icon.
    private static List<Node> plain() { return KOTH.subList(0, 2); }

    @Test void threeMilestonesAndThreeFirstsShareTheBannerWithoutNineCosmeticChildren() {
        var host = new java.util.ArrayList<>(HOST);
        for (int n = 0; n < 57; n++) {
            host.add(new Node("fixture_" + n, "guilds_root", "Existing " + n,
                List.of("Previous goal"), Material.PAPER, "GOAL", 3 + n % 4, 1.5f * (n / 4)));
        }
        var before = List.copyOf(host);
        var cards = List.of(
            new Node("honors/first_standard", null, "First Standard", List.of("Guild"), Material.RED_BANNER, "CHALLENGE", 1, 0),
            new Node("honors/first_victor", null, "First Victor", List.of("Solo"), Material.GOLDEN_SWORD, "CHALLENGE", 2, 0),
            new Node("honors/blitz_pioneer", null, "Blitz Pioneer", List.of("Series"), Material.CLOCK, "CHALLENGE", 3, 0),
            new Node("first_ascent", null, "First Ascent", List.of("Rimefall"), Material.IRON_HELMET, "GOAL", 1, 1.5f),
            new Node("contender", null, "Contender", List.of("Ember Sigil"), Material.GOLDEN_HELMET, "GOAL", 2, 1.5f),
            new Node("veteran", null, "Warzone Veteran", List.of("Black Banner"), Material.NETHERITE_HELMET, "CHALLENGE", 3, 1.5f));
        try (var displays = mockStatic(PilotDisplays.class)) {
            var placed = GuildKothLayout.place(host, cards);
            assertEquals(before, host);
            assertEquals(67, 1 + host.size() + placed.size());
            for (int i = 0; i < cards.size(); i++) {
                Node node = placed.get(i);
                assertEquals("guilds_root", node.parentKey());
                assertEquals("koth/" + cards.get(i).key(), node.key());
                assertEquals(cards.get(i).description(), node.description());
                assertEquals(2f + i % 3, node.x());
                assertEquals(i < 3 ? 34f : 35.5f, node.y());
            }
        }
    }

    @Test void displayTranslationKeepsOriginalKeysModelsAndRelativeParents() {
        try (var displays = mockStatic(PilotDisplays.class)) {
            var result = GuildKothLayout.place(HOST, KOTH);
            assertEquals(3, result.size());
            assertEquals("guilds_root", result.getFirst().parentKey());
            assertEquals(2f, result.getFirst().x());
            assertEquals(34f, result.getFirst().y());
            assertEquals("koth/contender", result.getLast().parentKey());
            assertEquals("koth/cosmetics/koth_ember_sigil", result.getLast().key());
            assertEquals("contender", KOTH.getLast().parentKey());
            assertEquals(3f, result.getLast().x());
            assertEquals(35.5f, result.getLast().y());
            assertEquals(712, result.getLast().customModelData());
            assertEquals("enthusia:sigil", result.getLast().itemModel());
            assertEquals(32.5f, HOST.getLast().y());
            assertThrows(IllegalArgumentException.class, () -> GuildKothLayout.place(HOST, List.of(KOTH.getFirst(), KOTH.getFirst())));
            assertThrows(IllegalArgumentException.class, () -> GuildKothLayout.place(nodes("not_mastery"), KOTH));
            assertFalse(GuildKothLayout.accepts(List.of(HOST.getFirst(), result.getFirst())));
        }
    }

    @Test void waitsForRealHostAndNeverInventsASeparateTabOrGuildCredit() throws Exception {
        var f = liveFixture();
        var k = koth();
        var player = online(f);
        assertFalse(f.service().registerKothBranch(k, plain()));
        assertThrows(IllegalStateException.class, () ->
            f.service().registerTree(k, "ekoth", new ItemStack(Material.CLOCK), plain()));
        verify(f.api(), never()).createAdvancementTab(anyString());
        var old = mock(AdvancementTab.class);
        var combined = mock(AdvancementTab.class);
        when(f.api().createAdvancementTab(MASTER)).thenReturn(old, combined);
        when(old.getPlayers()).thenReturn(Set.of(player));
        registerHost(f);
        assertTrue(f.service().registerKothBranch(k, plain()));
        assertTrue(f.service().registerKothBranch(k, plain()));
        verify(combined).registerAdvancements(any(RootAdvancement.class), argThat((Set<com.fren_gor.ultimateAdvancementAPI.advancement.BaseAdvancement> set) -> set.size() == 5));
        verify(combined).showTab(player);
        verify(f.api(), times(2)).createAdvancementTab(MASTER);
        verify(f.api(), never()).createAdvancementTab("ekoth");
        assertThrows(IllegalStateException.class, () -> f.service().registerKothBranch(koth(), plain()));
        assertThrows(IllegalArgumentException.class, () -> f.service().registerKothBranch(f.owner(), plain()));

        f.service().project(k, "ekoth", player, Map.of("honors/first_victor", 1000, "guilds_root", 1000));
        verify(roots.constructed().getLast(), never()).grant(any(Player.class), anyBoolean());
        verify(children.constructed().get(6)).setProgression(player, 1, false);
        verifyNoInteractions(children.constructed().get(3));
        f.service().project(f.owner(), MASTER, player, Map.of("guilds_root", 1000, "koth/contender", 1000));
        verify(children.constructed().get(3)).setProgression(player, 100, false);
        verifyNoInteractions(children.constructed().get(7));
        assertThrows(IllegalArgumentException.class, () -> f.service().project(k, MASTER, player, Map.of()));
        assertThrows(IllegalArgumentException.class, () -> f.service().project(f.owner(), "ekoth", player, Map.of()));
        var catalogue = (List<?>) f.service().websiteAchievements().get("items");
        assertEquals(5, catalogue.size());
        assertTrue(catalogue.toString().contains("id=ekoth:honors/first_victor"));
        assertFalse(catalogue.toString().contains("id=lumaguilds_mastery:koth/"));
    }

    @Test void independentReloadRemovalAndServiceLossPreserveOnlyOwnedKeys() throws Exception {
        var f = liveFixture();
        var k = koth();
        var restored = mock(AdvancementTab.class);
        when(f.api().createAdvancementTab(MASTER)).thenReturn(mock(AdvancementTab.class),
            mock(AdvancementTab.class), mock(AdvancementTab.class), restored, mock(AdvancementTab.class));
        registerHost(f);
        f.service().registerTree(k, "ekoth", new ItemStack(Material.CLOCK), plain());
        registerHost(f); // LumaGuilds re-registration keeps the bound branch
        assertEquals(5, ((List<?>) f.service().websiteAchievements().get("items")).size());
        f.service().removeTree(f.owner(), "ekoth");
        assertEquals(5, ((List<?>) f.service().websiteAchievements().get("items")).size());
        f.service().removeTree(k, "ekoth");
        assertEquals(3, ((List<?>) f.service().websiteAchievements().get("items")).size());
        verify(restored).registerAdvancements(any(RootAdvancement.class), argThat((Set<com.fren_gor.ultimateAdvancementAPI.advancement.BaseAdvancement> set) -> set.size() == 3));
        assertTrue(f.service().registerKothBranch(k, plain()));
        f.service().removeTree(f.owner(), MASTER);
        assertFalse(f.service().registerKothBranch(k, plain()));
        assertEquals(0, ((List<?>) f.service().websiteAchievements().get("items")).size());
        verify(f.api(), never()).unregisterAdvancementTab("ekoth");
    }

    @Test void badBranchCannotRemoveHealthyGuildTreeAndFailedSwapRebuildsBothOwners() throws Exception {
        var f = liveFixture();
        var k = koth();
        var restored = mock(AdvancementTab.class);
        when(f.api().createAdvancementTab(MASTER))
            .thenReturn(mock(AdvancementTab.class), mock(AdvancementTab.class))
            .thenThrow(new IllegalStateException("swap failure")).thenReturn(restored);
        registerHost(f);
        var collision = new Node("duplicate_position", null, "Invalid", List.of("Bad"), Material.BOOK, "GOAL", 1, 0);
        assertThrows(IllegalArgumentException.class, () -> f.service().registerKothBranch(k, List.of(plain().getFirst(), collision)));
        verify(f.api(), never()).unregisterAdvancementTab(MASTER);
        assertTrue(f.service().registerKothBranch(k, plain()));
        assertThrows(IllegalStateException.class, () -> f.service().registerKothBranch(k, List.of(plain().getFirst())));
        verify(restored).registerAdvancements(any(RootAdvancement.class), argThat((Set<com.fren_gor.ultimateAdvancementAPI.advancement.BaseAdvancement> set) -> set.size() == 5));
        var player = online(f);
        f.service().project(k, "ekoth", player, Map.of("contender", 850));
        verify(children.constructed().getLast()).setProgression(player, 85, false);
        f.service().project(f.owner(), MASTER, player, Map.of("first_month", 1000));
        verify(children.constructed().get(children.constructed().size() - 3)).setProgression(player, 100, false);
    }
}
