package dev.theycreeper.murdermystery.listeners;

import dev.theycreeper.murdermystery.MurderMystery;
import dev.theycreeper.murdermystery.model.MurderMysteryGame;
import dev.theycreeper.murdermystery.manager.ZoneCreationManager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;

public class ItemUsedListener implements Listener {
    private ZoneCreationManager zoneManager;

    public ItemUsedListener(ZoneCreationManager manager) {
        zoneManager = manager;
    }

    @EventHandler
    public void onItemUse(PlayerInteractEvent e) {
        if (MurderMystery.getInstance().getZoneCreationManager().isPlayerEditing(e.getPlayer().getUniqueId())) {
            MurderMystery.getInstance().getZoneCreationManager().handleClickEvent(e);
        }
        if (e.getAction() == Action.RIGHT_CLICK_AIR && MurderMystery.getInstance().getGameManager().getPlayerGame(e.getPlayer()) instanceof MurderMysteryGame game) {
            if (game.isPlayerCanKill(e.getPlayer())) {
                game.handleSwordThrow(e);
            }
        }
    }
}
