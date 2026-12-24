package dev.theycreeper.murdermystery.manager;

import dev.theycreeper.miniGameManager.api.GameSession;
import dev.theycreeper.miniGameManager.api.MiniGameProvider;
import dev.theycreeper.miniGameManager.MiniGameManager;
import dev.theycreeper.murdermystery.MurderMystery;
import dev.theycreeper.murdermystery.model.MurderMysteryZone;
import dev.theycreeper.murdermystery.saving.MMSqlHandler;
import dev.theycreeper.murdermystery.utils.ConfigHandler;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.UUID;

public final class ManagedMurderMystery implements MiniGameProvider {
    public static final String GAME_ID = "murdermystery";
    private final MMGameManager manager;
    private UUID sessionId;

    public ManagedMurderMystery(MMGameManager manager) {
        this.manager = manager;
    }

    public static void register(MurderMystery plugin, MMGameManager manager) {
        MiniGameManager.getInstance().registerGame(plugin, new ManagedMurderMystery(manager));
    }

    public static void unregister(MurderMystery plugin) {
        MiniGameManager.getInstance().unregisterGame(plugin, GAME_ID);
    }

    @Override public String id() { return GAME_ID; }
    @Override public int minPlayers() { return Math.max(2, ConfigHandler.getInstance().getMinPlayerCount()); }
    @Override public int maxPlayers() { return 16; }
    @Override public boolean isAvailable() { return !manager.hasActiveGame(); }
    @Override public boolean canRemovePlayer() { return true; }

    @Override
    public void removePlayer(GameSession session, Player player) {
        if (!session.id().equals(sessionId)) throw new IllegalStateException("Game session is not active");
        var game = manager.getPlayerGame(player);
        if (game == null) throw new IllegalStateException("Player is not in this game");
        game.removePlayer(player);
    }

    @Override
    public Location queueSpawn(String mapName, World world) {
        return getMap(mapName, world).getLobbySpawnPoint();
    }

    @Override
    public void start(GameSession session) {
        MurderMysteryZone map = getMap(session.mapName(), session.world());
        ArrayList<Player> players = new ArrayList<>();
        for (UUID id : session.players()) {
            Player player = Bukkit.getPlayer(id);
            if (player == null) throw new IllegalStateException("A player went offline before the game started");
            players.add(player);
        }
        if (!manager.startManagedGame(players, map, () -> {
            sessionId = null;
            session.finish();
        })) {
            throw new IllegalStateException("Map barrier locations are obstructed");
        }
        sessionId = session.id();
    }

    @Override
    public void stop(GameSession session) {
        if (session.id().equals(sessionId)) manager.StopGame();
    }

    private MurderMysteryZone getMap(String mapName, World world) {
        MurderMysteryZone map = MMSqlHandler.getInstance().getZone(mapName, world);
        if (map == null) throw new IllegalStateException("MurderMystery map settings not found: " + mapName);
        return map;
    }
}
