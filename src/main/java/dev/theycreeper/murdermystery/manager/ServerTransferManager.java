package dev.theycreeper.murdermystery.manager;

import com.google.common.io.ByteArrayDataOutput;
import com.google.common.io.ByteStreams;
import dev.theycreeper.murdermystery.MurderMystery;
import dev.theycreeper.murdermystery.model.MurderMysteryZone;
import dev.theycreeper.murdermystery.saving.SQLHandler;
import dev.theycreeper.murdermystery.utils.ConfigHandler;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Moves a party from the origin server to the destination server through the proxy and
 * starts the game there once everyone has arrived. The party is handed over via the shared database.
 */
public class ServerTransferManager {
    public static final String CHANNEL = "BungeeCord";
    private static final long PENDING_GAME_TTL_MILLIS = 60_000L;

    private final MurderMystery plugin;
    private final Map<Long, Set<UUID>> arrivals = new HashMap<>();

    public ServerTransferManager(MurderMystery plugin) {
        this.plugin = plugin;
    }

    public boolean shouldTransfer() {
        ConfigHandler config = ConfigHandler.getInstance();
        return config.isProxyEnabled() && "origin".equals(config.getServerType());
    }

    private boolean isDestination() {
        ConfigHandler config = ConfigHandler.getInstance();
        return config.isProxyEnabled() && "destination".equals(config.getServerType());
    }

    /** Origin side: store the party for the destination, then send everyone over. */
    public void sendParty(Collection<Player> players, String mapName) {
        List<UUID> ids = players.stream().map(Player::getUniqueId).toList();
        SQLHandler.getInstance().createPendingGame(mapName, ids);
        String server = ConfigHandler.getInstance().getDestinationServer();
        for (Player player : players) {
            ByteArrayDataOutput out = ByteStreams.newDataOutput();
            out.writeUTF("Connect");
            out.writeUTF(server);
            player.sendPluginMessage(plugin, CHANNEL, out.toByteArray());
        }
    }

    /** Destination side: called when a player joins, to see whether they belong to a pending game. */
    public void handleJoin(Player player) {
        if (!isDestination()) return;
        UUID uuid = player.getUniqueId();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            SQLHandler.PendingGame game;
            try {
                game = SQLHandler.getInstance().findPendingGame(uuid, System.currentTimeMillis() - PENDING_GAME_TTL_MILLIS);
            } catch (RuntimeException e) {
                plugin.getLogger().log(Level.WARNING, "Could not look up pending game for " + player.getName(), e);
                return;
            }
            if (game == null) return;
            Bukkit.getScheduler().runTask(plugin, () -> registerArrival(game, uuid));
        });
    }

    private void registerArrival(SQLHandler.PendingGame game, UUID uuid) {
        boolean first = !arrivals.containsKey(game.id());
        Set<UUID> arrived = arrivals.computeIfAbsent(game.id(), id -> new LinkedHashSet<>());
        arrived.add(uuid);
        if (arrived.containsAll(game.players())) {
            startGame(game);
        } else if (first) {
            long delay = ConfigHandler.getInstance().getTransferTimeoutSeconds() * 20L;
            Bukkit.getScheduler().runTaskLater(plugin, () -> startGame(game), delay);
        }
    }

    private void startGame(SQLHandler.PendingGame game) {
        Set<UUID> arrived = arrivals.remove(game.id());
        if (arrived == null) return;
        List<Player> players = new ArrayList<>();
        for (UUID uuid : arrived) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null) players.add(player);
        }
        try {
            SQLHandler.getInstance().deletePendingGame(game.id());
            if (players.isEmpty()) return;
            MurderMysteryZone map = SQLHandler.getInstance().getZone(game.mapName());
            if (map == null) {
                tell(players, "Map not found on the destination server: " + game.mapName());
            } else if (!plugin.getGameManager().StartGame(new ArrayList<>(players), map)) {
                tell(players, "Cannot start: barrier locations are obstructed.");
            }
        } catch (IllegalStateException e) {
            plugin.getLogger().log(Level.WARNING, "Failed to start transferred game on " + game.mapName(), e);
            tell(players, "Could not start game: " + e.getMessage());
        }
    }

    private void tell(Collection<Player> players, String message) {
        for (Player player : players) player.sendMessage(message);
    }
}
