package dev.theycreeper.murdermystery.listeners;

import dev.theycreeper.murdermystery.MurderMystery;
import dev.theycreeper.murdermystery.manager.MMGameManager;
import dev.theycreeper.murdermystery.manager.ZoneCreationManager;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerQuitEvent;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import static org.mockito.Mockito.*;

class EditorQuitTest {
    @Test
    void quittingCancelsMapEditing() {
        MurderMystery plugin = mock(MurderMystery.class);
        ZoneCreationManager zones = mock(ZoneCreationManager.class);
        MMGameManager games = mock(MMGameManager.class);
        Player player = mock(Player.class);
        PlayerQuitEvent event = mock(PlayerQuitEvent.class);
        when(event.getPlayer()).thenReturn(player);
        when(plugin.getZoneCreationManager()).thenReturn(zones);
        when(plugin.getGameManager()).thenReturn(games);
        try (MockedStatic<MurderMystery> instance = mockStatic(MurderMystery.class)) {
            instance.when(MurderMystery::getInstance).thenReturn(plugin);
            new OnPlayerLeaveListener().onPlayerLeave(event);
            verify(zones).cancelZoneEditing(player);
        }
    }
}
