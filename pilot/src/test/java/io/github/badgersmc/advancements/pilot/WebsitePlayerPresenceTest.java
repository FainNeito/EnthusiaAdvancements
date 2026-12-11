package io.github.badgersmc.advancements.pilot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.metadata.MetadataValue;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Exercise the public exporter, not the private renderer or catalogue paths. */
class WebsitePlayerPresenceTest extends RegistrationTestSupport {
    private static final String STAFF_PRESENCE = "enthusiastaff:hidden_presence";
    private final PluginManager plugins = mock(PluginManager.class);
    private final Plugin staff = mock(Plugin.class);
    private final YamlConfiguration config = new YamlConfiguration();
    private Fixture f;

    @BeforeEach
    void setUpExport() throws Exception {
        f = fixture();
        doReturn(config).when(f.service()).getConfig();
        config.set("website.public-player-completions", true);
        bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
        register(f, "completion");
    }

    @Test
    void hiddenStaffAndVanishedAreIndistinguishableFromOffline() {
        enableStaff();
        UUID visibleId = UUID.randomUUID(), staffId = UUID.randomUUID();
        UUID vanishedId = UUID.randomUUID(), offlineId = UUID.randomUUID();
        Player visible = online(visibleId, "Visible");
        Player hidden = online(staffId, "PrivateStaff");
        Player vanished = online(vanishedId, "PrivateVanished");
        mark(visible, STAFF_PRESENCE, staff, false);
        mark(hidden, STAFF_PRESENCE, staff, true);
        mark(vanished, STAFF_PRESENCE, staff, false);
        mark(vanished, "vanished", mock(Plugin.class), true);
        var advancement = children.constructed().getFirst();
        when(advancement.isGranted(visible)).thenReturn(true);
        when(advancement.isGranted(hidden)).thenReturn(true);

        assertEquals(List.of(Map.of("id", visibleId.toString(), "name", "Visible", "achievementsKnown", true,
            "achievements", List.of("completion"))), items(staffId, visibleId, offlineId, vanishedId));
        assertEquals(items(offlineId), items(staffId, vanishedId));
        for (Player player : List.of(hidden, vanished)) {
            verify(f.api(), never()).isLoaded(player);
            verify(advancement, never()).isGranted(player);
            verify(player, never()).getName();
        }
    }

    @Test
    void missingMalformedAndFailedStaffReadAreUnknown() {
        enableStaff();
        UUID missingId = UUID.randomUUID(), forgedId = UUID.randomUUID();
        UUID malformedId = UUID.randomUUID(), failedId = UUID.randomUUID();
        Player missing = online(missingId, "MissingSignal");
        Player forged = online(forgedId, "WrongOwner");
        Player malformed = online(malformedId, "MalformedSignal");
        Player failed = online(failedId, "FailedSignal");
        mark(forged, STAFF_PRESENCE, mock(Plugin.class), false);
        mark(malformed, STAFF_PRESENCE, staff, "false");
        when(failed.getMetadata(STAFF_PRESENCE)).thenThrow(new IllegalStateException("metadata unavailable"));

        assertEquals(List.of(), items(missingId, forgedId, malformedId, failedId));
        for (Player player : List.of(missing, forged, malformed, failed)) verify(f.api(), never()).isLoaded(player);
    }

    @Test
    void installedButDisabledStaffProviderIsNotProofOfPublicPresence() {
        when(plugins.getPlugin("EnthusiaStaff")).thenReturn(staff);
        UUID id = UUID.randomUUID();
        Player player = online(id, "DisabledProvider");
        mark(player, STAFF_PRESENCE, staff, false);
        assertEquals(List.of(), items(id));
        verify(f.api(), never()).isLoaded(player);
    }

    @Test
    void withoutStaffPluginAVisibleLoadedIndividualStillExportsAndVanishDoesNot() {
        UUID visibleId = UUID.randomUUID(), vanishedId = UUID.randomUUID(), offlineId = UUID.randomUUID();
        online(visibleId, "Visible");
        Player vanished = online(vanishedId, "Hidden");
        Player offline = online(offlineId, "OfflineObject");
        when(offline.isOnline()).thenReturn(false);
        mark(vanished, "vanished", mock(Plugin.class), true);
        assertEquals(List.of(Map.of("id", visibleId.toString(), "name", "Visible", "achievementsKnown", true,
            "achievements", List.of())), items(visibleId, vanishedId, offlineId));
        verify(f.api(), never()).isLoaded(vanished);
        verify(f.api(), never()).isLoaded(offline);
    }

    @Test
    void aPresenceChangeIsAppliedOnTheVeryNextExport() {
        enableStaff();
        UUID id = UUID.randomUUID();
        Player player = online(id, "OtherwiseVisible");
        MetadataValue status = mock(MetadataValue.class);
        when(status.getOwningPlugin()).thenReturn(staff);
        when(status.value()).thenReturn(false, true, false);
        when(player.getMetadata(STAFF_PRESENCE)).thenReturn(List.of(status));
        var visible = List.of(Map.of("id", id.toString(), "name", "OtherwiseVisible", "achievementsKnown", true,
            "achievements", List.of()));
        assertEquals(visible, items(id));
        assertEquals(List.of(), items(id));
        assertEquals(visible, items(id));
    }

    @Test
    void absentOptInStillFailsBeforeLookingUpAPlayer() {
        UUID id = UUID.randomUUID();
        config.set("website.public-player-completions", null);
        assertThrows(IllegalStateException.class, () -> items(id));
        bukkit.verify(() -> Bukkit.getPlayer(id), never());
    }

    private Object items(UUID... ids) {
        return f.service().websitePlayerAchievements(List.of(ids)).get("items");
    }

    private void enableStaff() {
        when(plugins.getPlugin("EnthusiaStaff")).thenReturn(staff);
        when(staff.isEnabled()).thenReturn(true);
    }

    private Player online(UUID id, String name) {
        Player player = mock(Player.class);
        bukkit.when(() -> Bukkit.getPlayer(id)).thenReturn(player);
        when(player.isOnline()).thenReturn(true);
        when(player.getName()).thenReturn(name);
        when(f.api().isLoaded(player)).thenReturn(true);
        when(f.api().getTeamProgression(player).getSize()).thenReturn(1);
        return player;
    }

    private static void mark(Player player, String key, Plugin owner, Object value) {
        MetadataValue metadata = mock(MetadataValue.class);
        when(metadata.getOwningPlugin()).thenReturn(owner);
        when(metadata.value()).thenReturn(value);
        when(player.getMetadata(key)).thenReturn(List.of(metadata));
    }
}
