package dev.theycreeper.murdermystery.listeners;

import dev.theycreeper.murdermystery.MurderMystery;
import dev.theycreeper.murdermystery.model.MurderMysteryGame;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;


public class OnPlayerLeaveListener implements Listener {
    @EventHandler
    public void onPlayerLeave(PlayerQuitEvent event) {
        MurderMystery.getInstance().getZoneCreationManager().cancelZoneEditing(event.getPlayer());
        MurderMysteryGame game = MurderMystery.getInstance().getGameManager().getPlayerGame(event.getPlayer());
        if (game != null) {
            game.removePlayer(event.getPlayer());
        }
    }
}
