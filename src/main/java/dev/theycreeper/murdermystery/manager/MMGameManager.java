package dev.theycreeper.murdermystery.manager;

import dev.theycreeper.murdermystery.MurderMystery;
import dev.theycreeper.murdermystery.model.*;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;

import java.util.ArrayList;

public class MMGameManager implements Listener {
    private final ArrayList<MurderMysteryGameSession> activeGames = new ArrayList<>();

    public record MurderMysteryGameSession(MurderMysteryGame game, MurderMysteryZone map) {
    }

    public boolean StartGame(ArrayList<Player> p, MurderMysteryZone map) {
        return startGame(p, map, false, () -> {});
    }

    public boolean startManagedGame(ArrayList<Player> players, MurderMysteryZone map, Runnable onFinished) {
        return startGame(players, map, true, onFinished);
    }

    private Runnable onFinished = () -> {};

    private boolean startGame(ArrayList<Player> p, MurderMysteryZone map, boolean managed, Runnable onFinished) {
        if (hasActiveGame()) throw new IllegalStateException("A game is already running");
        ZoneCreationManager zones = MurderMystery.getInstance().getZoneCreationManager();
        if (zones.hasEditors()) {
            throw new IllegalStateException("Finish editing maps before starting a game");
        }
        if (!zones.loadMap(map)) return false;
        MurderMysteryGame game = null;
        try {
            game = new MurderMysteryGame(map);
            for (Player player : p) game.addPlayer(player);
            // TODO: make this based on percentages like real MM
            if (managed) game.startManagedGame();
            else game.startQueue();
            activeGames.add(new MurderMysteryGameSession(game, map));
            this.onFinished = onFinished;
        } catch (RuntimeException e) {
            try {
                if (game != null) game.endGame();
            } catch (RuntimeException cleanupError) {
                e.addSuppressed(cleanupError);
            }
            try {
                zones.unloadMap(map);
            } catch (RuntimeException cleanupError) {
                e.addSuppressed(cleanupError);
            }
            throw e;
        }
        return true;
    }

    public void StopGame() {
        if (activeGames.isEmpty()) throw new IllegalStateException("No game is running");
        MurderMysteryGameSession session = activeGames.getFirst();
        try {
            session.game().endGame();
        } finally {
            try {
                MurderMystery.getInstance().getZoneCreationManager().unloadMap(session.map());
            } finally {
                activeGames.remove(session);
                Runnable finished = onFinished;
                onFinished = () -> {};
                finished.run();
            }
        }
    }

    public void innocentsWin(MurderMysteryGame game) {
        if (activeGames.isEmpty() || activeGames.getFirst().game() != game) {
            throw new IllegalStateException("Cannot end a game that is not active");
        }
        game.innocentsWin();
        StopGame();
    }

    public void murdererWin(MurderMysteryGame game) {
        if (activeGames.isEmpty() || activeGames.getFirst().game() != game) {
            throw new IllegalStateException("Cannot end a game that is not active");
        }
        game.murdererWin();
        StopGame();
    }

    public boolean hasActiveGame() {
        return !activeGames.isEmpty();
    }

    public boolean isPlayerInGame(Player p) {
        return activeGames.stream()
                .flatMap(session -> session.game().getPlayerList().stream())
                .anyMatch(mmPlayer ->
                        mmPlayer.getPlayer().getUniqueId().equals(p.getUniqueId()));
    }

    public MurderMysteryGame getPlayerGame(Player p) {
        return activeGames.stream()
                .filter(session -> session.game().getPlayerList().stream()
                        .anyMatch(mmPlayer ->
                                mmPlayer.getPlayer().getUniqueId().equals(p.getUniqueId())))
                .map(session -> session.game())
                .findFirst()
                .orElse(null);
    }

    public boolean isPlayerCanKill(Player p) {
        return activeGames.stream().anyMatch(session -> session.game().isPlayerCanKill(p));
    }
}
