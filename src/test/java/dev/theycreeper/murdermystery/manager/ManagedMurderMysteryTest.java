package dev.theycreeper.murdermystery.manager;

import dev.theycreeper.miniGameManager.api.GameSession;
import dev.theycreeper.murdermystery.model.MurderMysteryZone;
import dev.theycreeper.murdermystery.model.MurderMysteryGame;
import dev.theycreeper.murdermystery.saving.MMSqlHandler;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.util.List;
import java.util.ArrayList;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ManagedMurderMysteryTest {
    @Test
    void usesTheMurderMysteryLobbySpawnInTheCopiedWorld() {
        MMSqlHandler database = mock(MMSqlHandler.class);
        World world = mock(World.class);
        MurderMysteryZone zone = new MurderMysteryZone();
        Location spawn = new Location(world, 10.5, 65, -2.5, 90, 0);
        zone.setLobbySpawnPoint(spawn);
        when(database.getZone("house", world)).thenReturn(zone);
        try (MockedStatic<MMSqlHandler> databases = mockStatic(MMSqlHandler.class)) {
            databases.when(MMSqlHandler::getInstance).thenReturn(database);
            ManagedMurderMystery provider = new ManagedMurderMystery(mock(MMGameManager.class));
            assertSame(spawn, provider.queueSpawn("house", world));
            assertThrows(IllegalStateException.class, () -> provider.queueSpawn("missing", world));
        }
    }

    @Test
    void startsWithCopiedMapAndReportsCompletion() {
        MMGameManager manager = mock(MMGameManager.class);
        MMSqlHandler database = mock(MMSqlHandler.class);
        GameSession session = mock(GameSession.class);
        World world = mock(World.class);
        MurderMysteryZone zone = new MurderMysteryZone();
        Player player = mock(Player.class);
        UUID playerId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        when(session.id()).thenReturn(sessionId);
        when(session.mapName()).thenReturn("house");
        when(session.world()).thenReturn(world);
        when(session.players()).thenReturn(List.of(playerId));
        when(database.getZone("house", world)).thenReturn(zone);
        when(manager.startManagedGame(any(), eq(zone), any())).thenReturn(true);
        try (MockedStatic<MMSqlHandler> databases = mockStatic(MMSqlHandler.class);
             MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            databases.when(MMSqlHandler::getInstance).thenReturn(database);
            bukkit.when(() -> Bukkit.getPlayer(playerId)).thenReturn(player);
            ManagedMurderMystery provider = new ManagedMurderMystery(manager);
            provider.start(session);

            ArgumentCaptor<Runnable> finished = ArgumentCaptor.forClass(Runnable.class);
            verify(manager).startManagedGame(eq(new ArrayList<>(List.of(player))), eq(zone), finished.capture());
            finished.getValue().run();
            verify(session).finish();
            provider.stop(session);
            verify(manager, never()).StopGame();
        }
    }

    @Test
    void removesPlayersFromTheMatchingRunningGame() {
        MMGameManager manager = mock(MMGameManager.class);
        MMSqlHandler database = mock(MMSqlHandler.class);
        GameSession session = mock(GameSession.class);
        World world = mock(World.class);
        MurderMysteryZone zone = new MurderMysteryZone();
        MurderMysteryGame game = mock(MurderMysteryGame.class);
        Player player = mock(Player.class);
        UUID playerId = UUID.randomUUID();
        when(session.id()).thenReturn(UUID.randomUUID());
        when(session.mapName()).thenReturn("house");
        when(session.world()).thenReturn(world);
        when(session.players()).thenReturn(List.of(playerId));
        when(database.getZone("house", world)).thenReturn(zone);
        when(manager.startManagedGame(any(), eq(zone), any())).thenReturn(true);
        when(manager.getPlayerGame(player)).thenReturn(game);
        try (MockedStatic<MMSqlHandler> databases = mockStatic(MMSqlHandler.class);
             MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            databases.when(MMSqlHandler::getInstance).thenReturn(database);
            bukkit.when(() -> Bukkit.getPlayer(playerId)).thenReturn(player);
            ManagedMurderMystery provider = new ManagedMurderMystery(manager);
            provider.start(session);
            assertTrue(provider.canRemovePlayer());
            provider.removePlayer(session, player);
            verify(game).removePlayer(player);
        }
    }

    @Test
    void rejectsMissingMapSettings() {
        MMGameManager manager = mock(MMGameManager.class);
        MMSqlHandler database = mock(MMSqlHandler.class);
        GameSession session = mock(GameSession.class);
        try (MockedStatic<MMSqlHandler> databases = mockStatic(MMSqlHandler.class)) {
            databases.when(MMSqlHandler::getInstance).thenReturn(database);
            assertThrows(IllegalStateException.class, () -> new ManagedMurderMystery(manager).start(session));
            verify(manager, never()).startManagedGame(any(), any(), any());
        }
    }
}
