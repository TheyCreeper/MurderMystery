package dev.theycreeper.murdermystery.manager;

import dev.theycreeper.murdermystery.model.CurrentPlayerMenu;
import dev.theycreeper.murdermystery.model.MurderMysteryZone;
import dev.theycreeper.murdermystery.model.Pair;
import dev.theycreeper.murdermystery.saving.SQLHandler;
import dev.theycreeper.murdermystery.utils.PlayerStateChanger;
import dev.theycreeper.murdermystery.utils.ConfigHandler;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ZoneEditTest {
    @Test
    void goldSelectionsMustStayInsideTheMap() {
        try (Fixture f = new Fixture()) {
            f.manager.setZoneEditMode(f.player, f.map);
            PlayerInteractEvent event = mock(PlayerInteractEvent.class);
            ItemStack item = mock(ItemStack.class);
            Block selected = mock(Block.class);
            when(event.getPlayer()).thenReturn(f.player);
            when(event.getItem()).thenReturn(item);
            when(event.getClickedBlock()).thenReturn(selected);
            when(item.getType()).thenReturn(Material.GOLD_INGOT);
            when(event.getAction()).thenReturn(Action.LEFT_CLICK_BLOCK);
            when(selected.getLocation()).thenReturn(new Location(f.world, 11, 65, 5));
            f.manager.handleGoldAreaClick(event);
            verify(f.player).sendMessage("Gold areas must be inside the map zone.");

            when(event.getAction()).thenReturn(Action.RIGHT_CLICK_BLOCK);
            when(selected.getLocation()).thenReturn(f.gold1);
            f.manager.handleGoldAreaClick(event);
            when(item.getType()).thenReturn(Material.GREEN_DYE);
            f.manager.handleGoldAreaClick(event);
            assertEquals(2, f.map.getAllGoldLoc().size());

            when(item.getType()).thenReturn(Material.GOLD_INGOT);
            when(event.getAction()).thenReturn(Action.LEFT_CLICK_BLOCK);
            when(selected.getLocation()).thenReturn(f.corner2);
            f.manager.handleGoldAreaClick(event);
            when(item.getType()).thenReturn(Material.GREEN_DYE);
            f.manager.handleGoldAreaClick(event);
            assertEquals(3, f.map.getAllGoldLoc().size());
        }
    }

    @Test
    void cannotRecordOffLimitsOutsideTheMap() {
        try (Fixture f = new Fixture()) {
            f.manager.setZoneEditMode(f.player, f.map);
            assertThrows(IllegalArgumentException.class,
                    () -> f.manager.addOffLimitBlock(new Location(f.world, 11, 65, 5)));
            assertThrows(IllegalArgumentException.class,
                    () -> f.manager.addOffLimitBlock(new Location(mock(World.class), 5, 65, 5)));
            f.manager.addOffLimitBlock(f.corner2);
            assertTrue(f.map.getOffLimits().contains(f.corner2));
        }
    }

    @Test
    void destinationServersCannotCreateOrEditMaps() {
        try (Fixture f = new Fixture(); MockedStatic<ConfigHandler> configs = mockStatic(ConfigHandler.class)) {
            ConfigHandler config = mock(ConfigHandler.class);
            configs.when(ConfigHandler::getInstance).thenReturn(config);
            when(config.getServerType()).thenReturn("destination");
            assertThrows(IllegalStateException.class, () -> f.manager.setZoneCreationMode(f.player, "new"));
            assertThrows(IllegalStateException.class, () -> f.manager.setZoneEditMode(f.player, f.map));
            assertFalse(f.manager.hasEditors());
        }
    }

    @Test
    void opensExistingMapRendersAllAreasAndSavesChanges() {
        try (Fixture f = new Fixture()) {
            f.manager.setZoneEditMode(f.player, f.map);
            assertSame(f.map, f.manager.getZone());
            assertTrue(f.manager.isPlayerEditing(f.id));
            assertEquals(CurrentPlayerMenu.mainMenu, f.manager.getPlayerState(f.id));
            verify(f.barrier).setType(Material.BARRIER, false);
            f.displays.verify(() -> BlockDisplayHelper.createDisplayHighlight(
                    f.corner1, f.corner2, Color.AQUA, "zone", false));
            f.displays.verify(() -> BlockDisplayHelper.createDisplayHighlight(
                    f.gold1, f.gold2, Color.YELLOW, "goldZone", false));
            f.displays.verify(() -> BlockDisplayHelper.createDisplayHighlight(
                    f.gold2, f.corner2, Color.YELLOW, "goldZone", false));

            f.manager.showZoneDisplays();
            verify(f.border, times(3)).remove();
            assertThrows(IllegalStateException.class, () -> f.manager.setZoneEditMode(mock(Player.class), f.map));
            Location newCorner = new Location(f.world, 4, 5, 6);
            f.manager.getZone().setCorner1(newCorner);
            f.manager.saveZone(f.player);

            verify(f.database).storeOrUpdateMapScheme(f.map);
            assertEquals(newCorner, f.map.getCorner1());
            f.states.verify(() -> PlayerStateChanger.normalMode(f.player, GameMode.SURVIVAL));
            verify(f.player).teleport(f.original);
            verify(f.barrier).setType(Material.AIR, false);
            assertFalse(f.manager.hasEditors());
            assertNull(f.manager.getPlayerState(f.id));
        }
    }

    @Test
    void showsAndCleansUpSavedSpawnHighlight() {
        try (Fixture f = new Fixture()) {
            Location spawn = new Location(f.world, 4.5, 65, 6.5);
            BlockDisplay spawnDisplay = mock(BlockDisplay.class);
            f.map.setLobbySpawnPoint(spawn);
            f.displays.when(() -> BlockDisplayHelper.createDisplayHighlight(
                    spawn, spawn, Color.LIME, "spawnpoint", false)).thenReturn(List.of(spawnDisplay));

            f.manager.setZoneEditMode(f.player, f.map);
            f.displays.verify(() -> BlockDisplayHelper.createDisplayHighlight(
                    spawn, spawn, Color.LIME, "spawnpoint", false));
            f.manager.showZoneDisplays();
            verify(spawnDisplay).remove();
            f.manager.cancelZoneEditing(f.player);
            verify(spawnDisplay, times(2)).remove();
            assertEquals(spawn, f.map.getLobbySpawnPoint());
        }
    }

    @Test
    void showsRelativeSpawnAtItsWorldLocation() {
        try (Fixture f = new Fixture()) {
            Location relative = new Location(null, 4.5, 5, 6.5, 30, 10);
            Location absolute = new Location(f.world, 4.5, 65, 6.5, 30, 10);
            f.map.setLobbySpawnPoint(relative);

            f.manager.setZoneEditMode(f.player, f.map);
            f.displays.verify(() -> BlockDisplayHelper.createDisplayHighlight(
                    absolute, absolute, Color.LIME, "spawnpoint", false));
            assertSame(relative, f.map.getLobbySpawnPoint());
            f.manager.cancelZoneEditing(f.player);
        }
    }

    @Test
    void selectedSpawnKeepsItsWorldWhenSaving() {
        try (Fixture f = new Fixture()) {
            f.manager.setZoneEditMode(f.player, f.map);
            PlayerInteractEvent event = mock(PlayerInteractEvent.class);
            ItemStack item = mock(ItemStack.class);
            Location spawn = new Location(f.world, 4.5, 65, 6.5, 30, 10);
            when(event.getPlayer()).thenReturn(f.player);
            when(event.getItem()).thenReturn(item);
            when(item.getType()).thenReturn(Material.BLAZE_ROD);
            when(event.getInteractionPoint()).thenReturn(spawn);

            f.manager.handleClickEvent(event);
            assertEquals(spawn, f.map.getLobbySpawnPoint());
            f.displays.verify(() -> BlockDisplayHelper.createDisplayHighlight(
                    spawn, spawn, Color.LIME, "spawnpoint", false));
            f.manager.saveZone(f.player);
            verify(f.database).storeOrUpdateMapScheme(f.map);
            assertEquals(spawn, f.map.getLobbySpawnPoint());
        }
    }

    @Test
    void missingInteractionPointLeavesSpawnUnchanged() {
        try (Fixture f = new Fixture()) {
            Location spawn = new Location(f.world, 4, 65, 6);
            f.map.setLobbySpawnPoint(spawn);
            f.manager.setZoneEditMode(f.player, f.map);
            PlayerInteractEvent event = mock(PlayerInteractEvent.class);
            ItemStack item = mock(ItemStack.class);
            when(event.getPlayer()).thenReturn(f.player);
            when(event.getItem()).thenReturn(item);
            when(item.getType()).thenReturn(Material.BLAZE_ROD);

            f.manager.handleClickEvent(event);
            assertEquals(spawn, f.map.getLobbySpawnPoint());
            verify(f.player).sendMessage("Select a block to set the lobby spawn.");
            f.manager.cancelZoneEditing(f.player);
        }
    }

    @Test
    void cancellingDiscardsChangesAndCleansUpDisplaysAndBarriers() {
        try (Fixture f = new Fixture()) {
            f.manager.setZoneEditMode(f.player, f.map);
            f.manager.cancelZoneEditing(f.player);
            verify(f.database, never()).storeOrUpdateMapScheme(any());
            verify(f.border, times(3)).remove();
            verify(f.barrier).setType(Material.AIR, false);
            f.states.verify(() -> PlayerStateChanger.normalMode(f.player, GameMode.SURVIVAL));
            verify(f.player).teleport(f.original);
            assertFalse(f.manager.hasEditors());
        }
    }

    @Test
    void obstructionDoesNotStartEditing() {
        try (Fixture f = new Fixture()) {
            when(f.barrier.isEmpty()).thenReturn(false);
            when(f.barrier.getType()).thenReturn(Material.STONE);
            assertThrows(IllegalStateException.class, () -> f.manager.setZoneEditMode(f.player, f.map));
            assertFalse(f.manager.hasEditors());
            f.states.verifyNoInteractions();
        }
    }

    @Test
    void failedSaveKeepsTheEditorOpenForCorrection() {
        try (Fixture f = new Fixture()) {
            f.manager.setZoneEditMode(f.player, f.map);
            doThrow(new IllegalArgumentException("Invalid map")).when(f.database).storeOrUpdateMapScheme(f.map);
            f.manager.saveZone(f.player);
            assertTrue(f.manager.isPlayerEditing(f.id));
            verify(f.player, never()).teleport(any(Location.class));
            verify(f.player).sendMessage("Could not save map: Invalid map");
            f.manager.cancelZoneEditing(f.player);
        }
    }

    private static class Fixture implements AutoCloseable {
        final MockedStatic<SQLHandler> sql = mockStatic(SQLHandler.class);
        final MockedStatic<PlayerStateChanger> states = mockStatic(PlayerStateChanger.class);
        final MockedStatic<BlockDisplayHelper> displays = mockStatic(BlockDisplayHelper.class);
        final SQLHandler database = mock(SQLHandler.class);
        final ZoneCreationManager manager = new ZoneCreationManager();
        final Player player = mock(Player.class);
        final UUID id = UUID.randomUUID();
        final World world = mock(World.class);
        final Location original = new Location(world, 20, 70, 20);
        final Location corner1 = new Location(world, 0, 60, 0);
        final Location corner2 = new Location(world, 10, 70, 10);
        final Location gold1 = new Location(world, 1, 60, 1);
        final Location gold2 = new Location(world, 2, 60, 2);
        final Location barrierLocation = mock(Location.class);
        final Block barrier = mock(Block.class);
        final AtomicReference<Material> blockType = new AtomicReference<>(Material.AIR);
        final BlockDisplay border = mock(BlockDisplay.class);
        final MurderMysteryZone map = new MurderMysteryZone();

        Fixture() {
            sql.when(SQLHandler::getInstance).thenReturn(database);
            displays.when(() -> BlockDisplayHelper.createDisplayHighlight(
                    any(), any(), any(), anyString(), anyBoolean())).thenReturn(List.of(border));
            when(player.getUniqueId()).thenReturn(id);
            when(database.getPlayerGamemode(id)).thenReturn(GameMode.SURVIVAL);
            when(database.getPlayerLocation(id)).thenReturn(original);
            when(player.teleport(original)).thenReturn(true);
            when(barrierLocation.getBlock()).thenReturn(barrier);
            when(barrier.isEmpty()).thenAnswer(invocation -> blockType.get() == Material.AIR);
            when(barrier.getType()).thenAnswer(invocation -> blockType.get());
            doAnswer(invocation -> {
                blockType.set(invocation.getArgument(0));
                return null;
            }).when(barrier).setType(any(), anyBoolean());
            map.setMapName("house");
            map.setCorner1(corner1);
            map.setCorner2(corner2);
            map.addGoldLocation(new Pair<>(gold1, gold2));
            map.addGoldLocation(new Pair<>(gold2, corner2));
            map.addOffLimits(barrierLocation);
        }

        @Override
        public void close() {
            displays.close();
            states.close();
            sql.close();
        }
    }
}
