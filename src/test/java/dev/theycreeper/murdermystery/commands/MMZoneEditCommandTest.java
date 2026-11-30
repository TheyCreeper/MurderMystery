package dev.theycreeper.murdermystery.commands;

import dev.theycreeper.murdermystery.MurderMystery;
import dev.theycreeper.murdermystery.manager.MMGameManager;
import dev.theycreeper.murdermystery.manager.ZoneCreationManager;
import dev.theycreeper.murdermystery.model.MurderMysteryZone;
import dev.theycreeper.murdermystery.saving.SQLHandler;
import dev.theycreeper.murdermystery.utils.ConfigHandler;
import org.bukkit.command.Command;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

class MMZoneEditCommandTest {
    @Test
    void destinationRejectsEditingBeforeLoadingMap() {
        Player player = mock(Player.class);
        MurderMystery plugin = mock(MurderMystery.class);
        when(plugin.getGameManager()).thenReturn(mock(MMGameManager.class));
        ConfigHandler config = mock(ConfigHandler.class);
        when(config.getServerType()).thenReturn("destination");
        try (MockedStatic<MurderMystery> instance = mockStatic(MurderMystery.class);
             MockedStatic<ConfigHandler> configs = mockStatic(ConfigHandler.class);
             MockedStatic<SQLHandler> sql = mockStatic(SQLHandler.class)) {
            instance.when(MurderMystery::getInstance).thenReturn(plugin);
            configs.when(ConfigHandler::getInstance).thenReturn(config);
            assertTrue(new MMZoneEditCommand().onCommand(player, mock(Command.class), "mmedit", new String[]{"house"}));
            verify(player).sendMessage("Maps can only be edited on the origin server.");
            sql.verifyNoInteractions();
        }
    }

    @Test
    void opensOnlyExistingMapsWithoutStartingAGame() {
        Player player = mock(Player.class);
        Command command = mock(Command.class);
        MurderMystery plugin = mock(MurderMystery.class);
        MMGameManager games = mock(MMGameManager.class);
        ZoneCreationManager zones = mock(ZoneCreationManager.class);
        SQLHandler database = mock(SQLHandler.class);
        MurderMysteryZone map = new MurderMysteryZone();
        when(plugin.getGameManager()).thenReturn(games);
        when(plugin.getZoneCreationManager()).thenReturn(zones);
        when(database.getZone("house")).thenReturn(map);
        try (MockedStatic<MurderMystery> instance = mockStatic(MurderMystery.class);
             MockedStatic<SQLHandler> sql = mockStatic(SQLHandler.class)) {
            instance.when(MurderMystery::getInstance).thenReturn(plugin);
            sql.when(SQLHandler::getInstance).thenReturn(database);
            MMZoneEditCommand executor = new MMZoneEditCommand();
            assertTrue(executor.onCommand(player, command, "mmedit", new String[0]));
            assertTrue(executor.onCommand(player, command, "mmedit", new String[]{"missing"}));
            verify(player).sendMessage("Map not found: missing");
            assertTrue(executor.onCommand(player, command, "mmedit", new String[]{"house"}));
            verify(zones).setZoneEditMode(player, map);
            verify(games, never()).StartGame(any(), any());
            when(games.hasActiveGame()).thenReturn(true);
            executor.onCommand(player, command, "mmedit", new String[]{"house"});
            verify(zones, times(1)).setZoneEditMode(player, map);
        }
    }
}
