package io.github.badgersmc.advancements.pilot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fren_gor.ultimateAdvancementAPI.advancement.display.AdvancementFrameType;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import java.util.UUID;

class KothPresentationTest {
    @BeforeAll static void initialize() { UaaDisplayFixture.initialize(); }

    @Test void onlyTheOwnedKothTabHasItsOwnHeadingAndTheCrownUsesTheWatchToast() {
        try (var ignored = mockConstruction(ItemStack.class, (i,c) -> when(i.clone()).thenReturn(i))) {
            var icon = new ItemStack(Material.GOLDEN_HELMET);
            var tab = PilotDisplays.rootDisplay("ekoth", icon);
            assertEquals("King of the Hill", tab.getTitle());
            assertFalse(tab.doesShowToast());
            assertFalse(tab.doesAnnounceToChat());
            assertEquals("Enthusia", PilotDisplays.rootDisplay("guilds", icon).getTitle());
            assertEquals("Enthusia", PilotDisplays.rootDisplay("koth", icon).getTitle());
        }
        var challenge = AdvancementFrameType.CHALLENGE;
        assertEquals(AdvancementFrameType.TASK, LastWatchToastPolicy.toastFrame("ekoth", "sovereign_crown", challenge));
        assertEquals(challenge, LastWatchToastPolicy.toastFrame("ekoth", "veteran", challenge));
        assertEquals(challenge, LastWatchToastPolicy.toastFrame("guilds", "sovereign_crown", challenge));
        assertEquals(AdvancementFrameType.GOAL, LastWatchToastPolicy.toastFrame("ekoth", "sovereign_crown", AdvancementFrameType.GOAL));
    }

    @Test void singleReceiptCardsNeverDisplayOrAcceptPartialCredit() {
        for (String key : new String[] {"honors/first_standard", "honors/first_victor",
            "honors/blitz_pioneer", "cosmetics/koth_rimefall", "cosmetics/koth_last_light"}) {
            assertEquals(1, ProjectionChecks.criteria("ekoth", key));
            assertEquals(0, ProjectionChecks.clientProgress("ekoth", key, 0));
            assertEquals(0, ProjectionChecks.clientProgress("ekoth", key, 999));
            assertEquals(1, ProjectionChecks.clientProgress("ekoth", key, 1000));
            assertEquals(100, ProjectionChecks.criteria("guilds", key));
            assertEquals(99, ProjectionChecks.clientProgress("guilds", key, 999));
        }
        for (String key : new String[] {"first_ascent", "contender", "veteran", "archive/veteran", "sovereign_crown"}) {
            assertEquals(100, ProjectionChecks.criteria("ekoth", key));
            assertEquals(37, ProjectionChecks.clientProgress("ekoth", key, 370));
        }
    }

    private Player session(UUID id) {
        var p = mock(Player.class);
        when(p.getUniqueId()).thenReturn(id);
        when(p.hasResourcePack()).thenReturn(true);
        when(p.isOnline()).thenReturn(true);
        when(p.getLocation()).thenReturn(new Location(null, 1, 2, 3));
        return p;
    }

    @Test void freshAuthoritativeEdgePlusExplicitCelebrationPlaysTheExactWatchSoundJustOnce() {
        var cue = new CrownCelebration();
        var p = session(UUID.randomUUID());
        cue.observe(p, 990, false, 0);
        cue.observe(p, 1000, false, 1);
        verify(p, never()).playSound(any(Location.class), anyString(), any(SoundCategory.class), anyFloat(), anyFloat());
        assertTrue(cue.consume(p, 1));
        CrownCelebration.play(p, false);
        verify(p, times(1)).playSound(p.getLocation(), "enthusia_last_watch:challenge.last_watch", SoundCategory.MASTER, 1f, 1f);
        assertFalse(cue.consume(p, 2));
        cue.observe(p, 1000, true, 3);
        assertFalse(cue.consume(p, 4));
        cue.observe(p, 0, true, 5);
        cue.observe(p, 1000, false, 6);
        assertFalse(cue.consume(p, 6), "resync after a reset is not a new award");
    }

    @Test void firstSyncRestartReconnectPartialDuplicateAndStaleSignalsCannotPlay() {
        var cue = new CrownCelebration();
        var p = session(UUID.randomUUID());
        cue.observe(p, 1000, false, 1);
        assertFalse(cue.consume(p, 1));
        var restart = new CrownCelebration();
        restart.observe(p, 1000, true, 2);
        assertFalse(restart.consume(p, 2));
        var next = session(UUID.randomUUID());
        cue.observe(next, 0, false, 0);
        cue.observe(next, 999, false, 1);
        assertFalse(cue.consume(next, 1));
        cue.observe(next, 1000, false, 2);
        var reconnect = session(next.getUniqueId());
        assertFalse(cue.consume(reconnect, 2));
        cue.observe(reconnect, 1000, true, 3);
        assertFalse(cue.consume(reconnect, 3));
        var stale = session(UUID.randomUUID());
        cue.observe(stale, 0, false, 8);
        cue.observe(stale, 1000, false, 9);
        assertFalse(cue.consume(stale, 12));
        assertFalse(cue.consume(stale, 9));
        var pending = session(UUID.randomUUID());
        cue.observe(pending, 0, false, 1);
        cue.observe(pending, 1000, true, 2);
        assertFalse(cue.consume(pending, 2));
    }

    @Test void missingPackOfflineAndBedrockNeverBroadcastOrPlayFallbacks() {
        var p = session(UUID.randomUUID());
        CrownCelebration.play(p, true);
        when(p.hasResourcePack()).thenReturn(false);
        CrownCelebration.play(p, false);
        when(p.hasResourcePack()).thenReturn(true);
        when(p.isOnline()).thenReturn(false);
        CrownCelebration.play(p, false);
        verify(p, never()).playSound(any(Location.class), anyString(), any(SoundCategory.class), anyFloat(), anyFloat());
    }
}
