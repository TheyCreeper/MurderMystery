package dev.theycreeper.murdermystery.manager;

import dev.theycreeper.murdermystery.MurderMystery;
import dev.theycreeper.murdermystery.model.MurderMysteryGame;
import dev.theycreeper.murdermystery.model.MurderMysteryZone;
import dev.theycreeper.murdermystery.model.PlayerType;
import dev.theycreeper.murdermystery.model.MMPlayer;
import dev.theycreeper.miniGameManager.manager.SQLHandler;
import dev.theycreeper.miniGameManager.utils.PlayerStateChanger;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MMGameManagerTest {
    @Test
    void lastInnocentLeavingEndsTheGame() {
        MurderMystery plugin = mock(MurderMystery.class);
        MMGameManager manager = mock(MMGameManager.class);
        SQLHandler database = mock(SQLHandler.class);
        Player innocent = mock(Player.class);
        Player murderer = mock(Player.class);
        UUID id = UUID.randomUUID();
        Location destination = new Location(mock(World.class), 0, 64, 0);
        when(innocent.getUniqueId()).thenReturn(id);
        when(innocent.getLocation()).thenReturn(destination);
        when(innocent.teleport(destination)).thenReturn(true);
        when(database.getPlayerGameMode(id)).thenReturn(GameMode.SURVIVAL);
        when(database.getPlayerLocation(id)).thenReturn(destination);
        when(plugin.getGameManager()).thenReturn(manager);
        MurderMysteryGame game = new MurderMysteryGame(new MurderMysteryZone());
        game.getPlayerList().add(new MMPlayer(innocent));
        MMPlayer killer = new MMPlayer(murderer);
        killer.setPlayerType(PlayerType.murderer);
        game.getPlayerList().add(killer);
        try (MockedStatic<MurderMystery> instance = mockStatic(MurderMystery.class);
             MockedStatic<SQLHandler> databases = mockStatic(SQLHandler.class);
             MockedStatic<PlayerStateChanger> states = mockStatic(PlayerStateChanger.class);
             MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            instance.when(MurderMystery::getInstance).thenReturn(plugin);
            databases.when(SQLHandler::getInstance).thenReturn(database);
            bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of());
            game.removePlayer(innocent);
            verify(manager).murdererWin(game);
            assertNull(game.getMmPlayer(innocent));
        }
    }

    @Test
    void choosesDistinctMurdererAndDetective() {
        MurderMysteryGame game = new MurderMysteryGame(new MurderMysteryZone());
        Player first = mock(Player.class);
        Player second = mock(Player.class);
        List<MMPlayer> players = List.of(new MMPlayer(first), new MMPlayer(second));
        for (int i = 0; i < 20; i++) {
            List<Player> roles = game.getPlayerForRoles(players);
            assertNotSame(roles.getFirst(), roles.getLast());
        }
    }

    @Test
    void mapEditingBlocksStartingAnyGame() {
        MurderMystery plugin = mock(MurderMystery.class);
        ZoneCreationManager zones = mock(ZoneCreationManager.class);
        when(plugin.getZoneCreationManager()).thenReturn(zones);
        when(zones.hasEditors()).thenReturn(true);
        try (MockedStatic<MurderMystery> instance = mockStatic(MurderMystery.class)) {
            instance.when(MurderMystery::getInstance).thenReturn(plugin);
            assertThrows(IllegalStateException.class, () ->
                    new MMGameManager().startManagedGame(new ArrayList<>(), new MurderMysteryZone(), () -> {}));
            verify(zones, never()).loadMap(any());
        }
    }

    @Test
    void innocentWinAnnouncesAndStopsTheMatchingGame() {
        MurderMystery plugin = mock(MurderMystery.class);
        ZoneCreationManager zones = mock(ZoneCreationManager.class);
        MurderMysteryZone map = new MurderMysteryZone();
        Player first = mock(Player.class);
        Player second = mock(Player.class);
        when(first.getUniqueId()).thenReturn(UUID.randomUUID());
        when(second.getUniqueId()).thenReturn(UUID.randomUUID());
        when(plugin.getZoneCreationManager()).thenReturn(zones);
        when(zones.loadMap(map)).thenReturn(true);
        try (MockedStatic<MurderMystery> instance = mockStatic(MurderMystery.class);
             MockedConstruction<MurderMysteryGame> games = mockConstruction(MurderMysteryGame.class)) {
            instance.when(MurderMystery::getInstance).thenReturn(plugin);
            MMGameManager manager = new MMGameManager();
            manager.startManagedGame(new ArrayList<>(List.of(first, second)), map, () -> {});
            MurderMysteryGame game = games.constructed().getFirst();
            assertThrows(IllegalStateException.class, () -> manager.innocentsWin(mock(MurderMysteryGame.class)));
            assertTrue(manager.hasActiveGame());
            manager.innocentsWin(game);
            verify(game).innocentsWin();
            verify(game).endGame();
            verify(zones).unloadMap(map);
            assertFalse(manager.hasActiveGame());
        }
    }

    @Test
    void innocentWinAnnouncesTheOutcomeForEachRole() {
        MurderMysteryGame game = new MurderMysteryGame(new MurderMysteryZone());
        Player innocent = mock(Player.class);
        Player murderer = mock(Player.class);
        game.addPlayer(innocent);
        game.addPlayer(murderer);
        game.getMmPlayer(murderer).setPlayerType(PlayerType.murderer);

        game.innocentsWin();

        verify(innocent).sendTitle(eq(ChatColor.GREEN + "You win!"), anyString(), eq(10), eq(70), eq(20));
        verify(murderer).sendTitle(eq(ChatColor.RED + "You lost!"), anyString(), eq(10), eq(70), eq(20));
    }

    @Test
    void loadsSelectedMapForGameAndUnloadsOnStop() {
        MurderMystery plugin = mock(MurderMystery.class);
        ZoneCreationManager zones = mock(ZoneCreationManager.class);
        MurderMysteryZone map = new MurderMysteryZone();
        Player player = mock(Player.class);
        Player member = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(member.getUniqueId()).thenReturn(UUID.randomUUID());
        when(plugin.getZoneCreationManager()).thenReturn(zones);
        when(zones.loadMap(map)).thenReturn(true);
        try (MockedStatic<MurderMystery> instance = mockStatic(MurderMystery.class);
             MockedConstruction<MurderMysteryGame> games = mockConstruction(MurderMysteryGame.class)) {
            instance.when(MurderMystery::getInstance).thenReturn(plugin);
            MMGameManager manager = new MMGameManager();
            ArrayList<Player> players = new ArrayList<>(List.of(player, member));
            assertTrue(manager.startManagedGame(players, map, () -> {}));
            assertTrue(manager.hasActiveGame());
            MurderMysteryGame game = games.constructed().getFirst();
            verify(game).addManagedPlayer(player);
            verify(game).addManagedPlayer(member);
            verify(game).startManagedGame();
            assertThrows(IllegalStateException.class, () -> manager.startManagedGame(players, map, () -> {}));
            manager.StopGame();
            assertFalse(manager.hasActiveGame());
            verify(game).endGame();
            verify(zones).unloadMap(map);
        }
    }

    @Test
    void managedGameStartsImmediatelyAndReportsCompletionOnce() {
        MurderMystery plugin = mock(MurderMystery.class);
        ZoneCreationManager zones = mock(ZoneCreationManager.class);
        MurderMysteryZone map = new MurderMysteryZone();
        Runnable finished = mock(Runnable.class);
        when(plugin.getZoneCreationManager()).thenReturn(zones);
        when(zones.loadMap(map)).thenReturn(true);
        try (MockedStatic<MurderMystery> instance = mockStatic(MurderMystery.class);
             MockedConstruction<MurderMysteryGame> games = mockConstruction(MurderMysteryGame.class)) {
            instance.when(MurderMystery::getInstance).thenReturn(plugin);
            MMGameManager manager = new MMGameManager();
            assertTrue(manager.startManagedGame(new ArrayList<>(), map, finished));
            MurderMysteryGame game = games.constructed().getFirst();
            verify(game).startManagedGame();
            manager.StopGame();
            verify(finished, times(1)).run();
        }
    }

    @Test
    void obstructionPreventsStartingGame() {
        MurderMystery plugin = mock(MurderMystery.class);
        ZoneCreationManager zones = mock(ZoneCreationManager.class);
        MurderMysteryZone map = new MurderMysteryZone();
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(plugin.getZoneCreationManager()).thenReturn(zones);
        when(zones.loadMap(map)).thenReturn(false);
        try (MockedStatic<MurderMystery> instance = mockStatic(MurderMystery.class);
             MockedConstruction<MurderMysteryGame> games = mockConstruction(MurderMysteryGame.class)) {
            instance.when(MurderMystery::getInstance).thenReturn(plugin);
            MMGameManager manager = new MMGameManager();
            assertFalse(manager.startManagedGame(new ArrayList<>(List.of(player)), map, () -> {}));
            assertFalse(manager.hasActiveGame());
            assertTrue(games.constructed().isEmpty());
            verify(zones, never()).unloadMap(map);
        }
    }

    @Test
    void unloadsMapEvenIfGameCleanupFails() {
        MurderMystery plugin = mock(MurderMystery.class);
        ZoneCreationManager zones = mock(ZoneCreationManager.class);
        MurderMysteryZone map = new MurderMysteryZone();
        Player player = mock(Player.class);
        Player member = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(member.getUniqueId()).thenReturn(UUID.randomUUID());
        when(plugin.getZoneCreationManager()).thenReturn(zones);
        when(zones.loadMap(map)).thenReturn(true);
        try (MockedStatic<MurderMystery> instance = mockStatic(MurderMystery.class);
             MockedConstruction<MurderMysteryGame> games = mockConstruction(MurderMysteryGame.class)) {
            instance.when(MurderMystery::getInstance).thenReturn(plugin);
            MMGameManager manager = new MMGameManager();
            manager.startManagedGame(new ArrayList<>(List.of(player, member)), map, () -> {});
            doThrow(new IllegalStateException("cleanup failed")).when(games.constructed().getFirst()).endGame();
            assertThrows(IllegalStateException.class, manager::StopGame);
            verify(zones).unloadMap(map);
            assertFalse(manager.hasActiveGame());
        }
    }
}
