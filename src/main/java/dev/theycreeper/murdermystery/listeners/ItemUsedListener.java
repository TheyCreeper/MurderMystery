package dev.theycreeper.murdermystery.listeners;

import dev.theycreeper.murdermystery.MurderMystery;
import dev.theycreeper.murdermystery.game.MurderMysteryGame;
import dev.theycreeper.murdermystery.manager.ZoneCreationManager;
import org.bukkit.Material;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.bukkit.Location;

import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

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
