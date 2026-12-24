package dev.theycreeper.murdermystery.game;

import dev.theycreeper.murdermystery.MurderMystery;
import dev.theycreeper.murdermystery.model.MurderMysteryGame;
import dev.theycreeper.murdermystery.model.MurderMysteryZone;
import dev.theycreeper.murdermystery.model.Pair;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PlayerSpawnTest {
    @Test
    void teleportsPlayersToDistinctSafeBlocksWithinReversedCorners() {
        try (Fixture f = new Fixture()) {
            f.floor(0, Material.STONE);
            f.floor(1, Material.STONE);
            Player first = f.addPlayer();
            Player second = f.addPlayer();
            f.game.startGame();

            ArgumentCaptor<Location> firstSpawn = ArgumentCaptor.forClass(Location.class);
            ArgumentCaptor<Location> secondSpawn = ArgumentCaptor.forClass(Location.class);
            verify(first).teleport(firstSpawn.capture());
            verify(second).teleport(secondSpawn.capture());
            assertEquals(10, firstSpawn.getValue().getBlockY());
            assertEquals(10, secondSpawn.getValue().getBlockY());
            assertEquals(0, firstSpawn.getValue().getBlockZ());
            assertEquals(0, secondSpawn.getValue().getBlockZ());
            assertNotEquals(firstSpawn.getValue().getBlockX(), secondSpawn.getValue().getBlockX());
            assertEquals(90, firstSpawn.getValue().getYaw());
        }
    }

    @Test
    void refusesUnsafeFloorsAndBlockedHeadroomWithoutTeleporting() {
        try (Fixture f = new Fixture()) {
            f.floor(0, Material.MAGMA_BLOCK);
            f.floor(1, Material.STONE);
            f.blocks.put("1,11,0", f.block(Material.STONE));
            Player player = f.addPlayer();
            IllegalStateException error = assertThrows(IllegalStateException.class, f.game::startGame);
            assertTrue(error.getMessage().contains("safe spawn"));
            verify(player, never()).teleport(any(Location.class));
            verify(f.pluginManager, never()).registerEvents(any(), any());
        }
    }

    @Test
    void rejectsTooFewDistinctSpotsOutsideWorldBorderWithoutTeleporting() {
        try (Fixture f = new Fixture()) {
            f.floor(0, Material.STONE);
            f.floor(1, Material.STONE);
            when(f.border.isInside(any(Location.class))).thenAnswer(
                    invocation -> ((Location) invocation.getArgument(0)).getBlockX() == 1);
            Player first = f.addPlayer();
            Player second = f.addPlayer();
            assertThrows(IllegalStateException.class, f.game::startGame);
            verify(first, never()).teleport(any(Location.class));
            verify(second, never()).teleport(any(Location.class));
        }
    }

    @Test
    void rollsBackEarlierTeleportsWhenAPlayerCannotTeleport() {
        try (Fixture f = new Fixture()) {
            f.floor(0, Material.STONE);
            f.floor(1, Material.STONE);
            Player first = f.addPlayer();
            Player second = f.addPlayer();
            Location original = first.getLocation();
            when(second.teleport(any(Location.class))).thenReturn(false);
            assertThrows(IllegalStateException.class, f.game::startGame);
            verify(first).teleport(original);
            verify(f.pluginManager, never()).registerEvents(any(), any());
        }
    }

    @Test
    void spawnsUnderRoofRatherThanOnTopOfIt() {
        try (Fixture f = new Fixture()) {
            f.floor(0, Material.STONE);
            f.zone.setCorner1(new Location(f.world, 1, 16, 0));
            Player player = f.addPlayer();
            f.game.startGame();
            verify(player).teleport(argThat((Location location) ->
                    location.getBlockX() == 0 && location.getBlockY() == 10));
        }
    }

    @Test
    void spawnsPlayersOnAnExposedFloorWithHeadroom() {
        try (Fixture f = new Fixture()) {
            f.floor(0, Material.STONE);
            f.floor(1, Material.STONE);
            f.blocks.remove("0,12,0");
            f.blocks.remove("1,12,0");
            Player first = f.addPlayer();
            Player second = f.addPlayer();
            f.game.startGame();
            verify(first).teleport(argThat((Location location) ->
                    location.getBlockX() == 0 && location.getBlockY() == 10));
            verify(second).teleport(argThat((Location location) ->
                    location.getBlockX() == 1 && location.getBlockY() == 10));
        }
    }

    @Test
    void spreadsPlayersAcrossGoldAreas() {
        try (Fixture f = new Fixture()) {
            f.zone.setCorner1(new Location(f.world, 10, 16, 0));
            f.zone.getAllGoldLoc().clear();
            f.zone.addGoldLocation(new Pair<>(new Location(f.world, 10, 9, 0),
                    new Location(f.world, 8, 9, 0)));
            f.zone.addGoldLocation(new Pair<>(new Location(f.world, 0, 9, 0),
                    new Location(f.world, 2, 9, 0)));
            for (int x : new int[]{0, 1, 2, 8, 9, 10}) f.floor(x, Material.STONE);
            Player first = f.addPlayer();
            Player second = f.addPlayer();
            Player third = f.addPlayer();

            f.game.startGame();

            verify(first).teleport(argThat((Location location) -> location.getBlockX() == 0));
            verify(second).teleport(argThat((Location location) -> location.getBlockX() == 10));
            verify(third).teleport(argThat((Location location) -> location.getBlockX() == 2));
        }
    }

    @Test
    void overlappingGoldAreasDoNotProvideDuplicateSpawns() {
        try (Fixture f = new Fixture()) {
            f.floor(0, Material.STONE);
            f.zone.addGoldLocation(new Pair<>(new Location(f.world, 0, 9, 0),
                    new Location(f.world, 0, 9, 0)));
            Player first = f.addPlayer();
            Player second = f.addPlayer();
            assertThrows(IllegalStateException.class, f.game::startGame);
            verify(first, never()).teleport(any(Location.class));
            verify(second, never()).teleport(any(Location.class));
        }
    }

    @Test
    void samplesLargeAreasAndStillUsesDistantSafeSpawns() {
        try (Fixture f = new Fixture()) {
            f.zone.setCorner1(new Location(f.world, 9999, 16, 0));
            f.zone.getAllGoldLoc().clear();
            f.zone.addGoldLocation(new Pair<>(new Location(f.world, 0, 9, 0),
                    new Location(f.world, 9999, 9, 0)));
            Block floor = f.block(Material.STONE);
            when(f.world.getBlockAt(anyInt(), eq(9), eq(0))).thenReturn(floor);
            Player first = f.addPlayer();
            Player second = f.addPlayer();

            f.game.startGame();

            verify(first).teleport(argThat((Location location) -> location.getBlockX() == 0));
            verify(second).teleport(argThat((Location location) -> location.getBlockX() == 9999));
            verify(f.world, atMost(2050)).getBlockAt(anyInt(), eq(9), eq(0));
        }
    }

    @Test
    void fallsBackToFullSearchWhenSamplingMissesSafeSpawns() {
        try (Fixture f = new Fixture()) {
            f.zone.setCorner1(new Location(f.world, 9999, 16, 0));
            f.zone.getAllGoldLoc().clear();
            f.zone.addGoldLocation(new Pair<>(new Location(f.world, 0, 9, 0),
                    new Location(f.world, 9999, 9, 0)));
            f.floor(1, Material.STONE);
            f.floor(2, Material.STONE);
            Player first = f.addPlayer();
            Player second = f.addPlayer();

            f.game.startGame();

            verify(first).teleport(argThat((Location location) -> location.getBlockX() == 1));
            verify(second).teleport(argThat((Location location) -> location.getBlockX() == 2));
        }
    }

    @Test
    void rejectsMissingGoldAreasAndOversizedSearches() {
        try (Fixture f = new Fixture()) {
            Player player = f.addPlayer();
            f.zone.getAllGoldLoc().clear();
            assertTrue(assertThrows(IllegalStateException.class, f.game::startGame)
                    .getMessage().contains("no gold areas"));
            f.zone.setCorner1(new Location(f.world, 100_000, 16, 0));
            f.zone.addGoldLocation(new Pair<>(new Location(f.world, 0, 9, 0),
                    new Location(f.world, 100_000, 9, 0)));
            assertTrue(assertThrows(IllegalStateException.class, f.game::startGame)
                    .getMessage().contains("search limit"));
            verify(player, never()).teleport(any(Location.class));
        }
    }

    private static class Fixture implements AutoCloseable {
        final MurderMystery plugin = mock(MurderMystery.class);
        final Server server = mock(Server.class);
        final PluginManager pluginManager = mock(PluginManager.class);
        final BukkitScheduler scheduler = mock(BukkitScheduler.class);
        final World world = mock(World.class);
        final WorldBorder border = mock(WorldBorder.class);
        final Map<String, Block> blocks = new HashMap<>();
        final Block air = block(Material.AIR);
        final MurderMysteryZone zone = new MurderMysteryZone();
        final MurderMysteryGame game = spy(new MurderMysteryGame(zone));
        final MockedStatic<MurderMystery> instance = mockStatic(MurderMystery.class);
        final MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);

        Fixture() {
            instance.when(MurderMystery::getInstance).thenReturn(plugin);
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            when(plugin.getServer()).thenReturn(server);
            when(server.getPluginManager()).thenReturn(pluginManager);
            when(scheduler.runTaskTimer(eq(plugin), any(Runnable.class), eq(0L), eq(20L)))
                    .thenReturn(mock(BukkitTask.class));
            when(world.getMinHeight()).thenReturn(-64);
            when(world.getMaxHeight()).thenReturn(320);
            when(world.getUID()).thenReturn(UUID.randomUUID());
            when(world.getWorldBorder()).thenReturn(border);
            when(border.isInside(any(Location.class))).thenReturn(true);
            when(world.getBlockAt(anyInt(), anyInt(), anyInt())).thenAnswer(invocation ->
                    blocks.getOrDefault(invocation.getArgument(0) + "," + invocation.getArgument(1)
                            + "," + invocation.getArgument(2), air));
            doNothing().when(game).setMurderer(any(Player.class));
            doNothing().when(game).setDetective(any(Player.class));
            doNothing().when(game).setInnocents(anyList());
            zone.setCorner1(new Location(world, 1, 16, 0));
            zone.setCorner2(new Location(world, 0, 9, 0));
            zone.setLobbySpawnPoint(new Location(world, 0, 10, 0));
            zone.addGoldLocation(new Pair<>(new Location(world, 1, 9, 0), new Location(world, 0, 9, 0)));
        }

        Block block(Material material) {
            Block block = mock(Block.class);
            when(block.getType()).thenReturn(material);
            when(block.isEmpty()).thenReturn(material == Material.AIR);
            when(block.isSolid()).thenReturn(material != Material.AIR);
            return block;
        }

        void floor(int x, Material material) {
            blocks.put(x + ",9,0", block(material));
            blocks.put(x + ",12,0", block(Material.STONE));
        }

        Player addPlayer() {
            Player player = mock(Player.class);
            when(player.getLocation()).thenReturn(new Location(world, -20, 10, -20, 90, 0));
            when(player.teleport(any(Location.class))).thenReturn(true);
            game.addPlayer(player);
            clearInvocations(player);
            return player;
        }

        @Override
        public void close() {
            bukkit.close();
            instance.close();
        }
    }
}
