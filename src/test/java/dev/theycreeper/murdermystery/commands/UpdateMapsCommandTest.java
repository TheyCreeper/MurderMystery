package dev.theycreeper.murdermystery.commands;

import dev.theycreeper.murdermystery.MurderMystery;
import dev.theycreeper.murdermystery.manager.MMGameManager;
import dev.theycreeper.murdermystery.manager.ZoneCreationManager;
import dev.theycreeper.murdermystery.model.MurderMysteryZone;
import dev.theycreeper.murdermystery.saving.SQLHandler;
import dev.theycreeper.murdermystery.utils.ConfigHandler;
import dev.theycreeper.murdermystery.utils.WorldEditHelper;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.io.IOException;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

class UpdateMapsCommandTest {
    @Test
    void originUpdatesOnlyTheNamedSchemeAndReportsErrors() throws Exception {
        Player player = mock(Player.class);
        Command command = mock(Command.class);
        MurderMystery plugin = mock(MurderMystery.class);
        MMGameManager games = mock(MMGameManager.class);
        ConfigHandler config = mock(ConfigHandler.class);
        SQLHandler database = mock(SQLHandler.class);
        World world = mock(World.class);
        Location first = new Location(world, 1, 2, 3);
        Location second = new Location(world, 4, 5, 6);
        SQLHandler.MapRegion region = new SQLHandler.MapRegion(23, 10, first, second, new byte[]{0});
        MurderMysteryZone zone = new MurderMysteryZone();
        zone.setCorner1(first);
        zone.setCorner2(second);
        when(plugin.getGameManager()).thenReturn(games);
        when(plugin.getLogger()).thenReturn(Logger.getLogger("test"));
        when(config.getServerType()).thenReturn("origin");
        when(database.getMapScheme("house")).thenReturn(region);
        when(database.getZone("house")).thenReturn(zone);

        try (MockedStatic<MurderMystery> instance = mockStatic(MurderMystery.class);
             MockedStatic<ConfigHandler> configs = mockStatic(ConfigHandler.class);
             MockedStatic<SQLHandler> sql = mockStatic(SQLHandler.class);
             MockedStatic<WorldEditHelper> helper = mockStatic(WorldEditHelper.class)) {
            instance.when(MurderMystery::getInstance).thenReturn(plugin);
            configs.when(ConfigHandler::getInstance).thenReturn(config);
            sql.when(SQLHandler::getInstance).thenReturn(database);
            helper.when(() -> WorldEditHelper.getRegionBytes(first, second, world)).thenReturn(new byte[]{1, 2});
            UpdateMapsCommand executor = new UpdateMapsCommand();

            assertTrue(executor.onCommand(player, command, "mmupdatemaps", new String[]{"house"}));
            verify(database).updateMapSchemeSchematic(23, new byte[]{1, 2});
            verify(player).sendMessage("Updated schematic for map: house");
            helper.verify(() -> WorldEditHelper.pasteSchematic(any(), any(), any(), any()), never());

            assertTrue(executor.onCommand(player, command, "mmupdatemaps", new String[0]));
            assertTrue(executor.onCommand(player, command, "mmupdatemaps", new String[]{"missing"}));
            verify(player).sendMessage("Map scheme not found: missing");
            helper.when(() -> WorldEditHelper.getRegionBytes(first, second, world)).thenThrow(new IOException("copy failed"));
            assertTrue(executor.onCommand(player, command, "mmupdatemaps", new String[]{"house"}));
            verify(player).sendMessage("Could not update schematic for map house: copy failed");
            when(games.hasActiveGame()).thenReturn(true);
            assertTrue(executor.onCommand(player, command, "mmupdatemaps", new String[]{"house"}));
            verify(database, times(1)).updateMapSchemeSchematic(anyLong(), any(byte[].class));
        }
    }

    @Test
    void destinationReportsCompletionAndPreventsUpdatesDuringGamesOrEditing() throws Exception {
        Player player = mock(Player.class);
        Command command = mock(Command.class);
        MurderMystery plugin = mock(MurderMystery.class);
        MMGameManager games = mock(MMGameManager.class);
        ZoneCreationManager zones = mock(ZoneCreationManager.class);
        ConfigHandler config = mock(ConfigHandler.class);
        SQLHandler database = mock(SQLHandler.class);
        Location destination = new Location(null, 10, 64, 20);
        byte[] schematic = {1, 2};
        when(plugin.getGameManager()).thenReturn(games);
        when(plugin.getZoneCreationManager()).thenReturn(zones);
        when(plugin.getLogger()).thenReturn(Logger.getLogger("test"));
        when(config.getServerType()).thenReturn("destination");
        when(database.getMapScheme("house")).thenReturn(
                new SQLHandler.MapRegion(23, 10, destination, destination, schematic));
        try (MockedStatic<MurderMystery> instance = mockStatic(MurderMystery.class);
             MockedStatic<ConfigHandler> configs = mockStatic(ConfigHandler.class);
             MockedStatic<SQLHandler> sql = mockStatic(SQLHandler.class);
             MockedStatic<WorldEditHelper> helper = mockStatic(WorldEditHelper.class)) {
            instance.when(MurderMystery::getInstance).thenReturn(plugin);
            configs.when(ConfigHandler::getInstance).thenReturn(config);
            sql.when(SQLHandler::getInstance).thenReturn(database);
            UpdateMapsCommand executor = new UpdateMapsCommand();

            assertTrue(executor.onCommand(player, command, "mmupdatemaps", new String[]{"house"}));
            verify(player).sendMessage("Updating world for map: house");
            verify(player, never()).sendMessage("Updated world for map: house");
            ArgumentCaptor<Runnable> completion = ArgumentCaptor.forClass(Runnable.class);
            helper.verify(() -> WorldEditHelper.pasteSchematic(eq(schematic), eq(destination), completion.capture(), any()));
            completion.getValue().run();
            verify(player).sendMessage("Updated world for map: house");

            when(games.hasActiveGame()).thenReturn(true);
            executor.onCommand(player, command, "mmupdatemaps", new String[]{"house"});
            when(games.hasActiveGame()).thenReturn(false);
            when(zones.hasEditors()).thenReturn(true);
            executor.onCommand(player, command, "mmupdatemaps", new String[]{"house"});
            helper.verify(() -> WorldEditHelper.pasteSchematic(any(), any(), any(), any()), times(1));
            verify(player).sendMessage("Finish the current game before editing a map.");
            verify(player).sendMessage("Could not update world for map house: Finish editing maps before updating a map");
        }
    }
}
