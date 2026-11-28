package dev.theycreeper.murdermystery.listeners;

import dev.theycreeper.murdermystery.MurderMystery;
import dev.theycreeper.murdermystery.configs.ConfigHandler;
import dev.theycreeper.murdermystery.game.MurderMysteryGame;
import dev.theycreeper.murdermystery.model.ItemDisplayCollideEvent;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

public class ItemDisplayCollideListener implements Listener {
    @EventHandler
    public void itemCollideEvent(ItemDisplayCollideEvent e) {
        Material itemMaterial = e.getItemDisplay().getItemStack().getType();
        if (itemMaterial == Material.BOW) {
            MurderMysteryGame game = MurderMystery.getInstance().getGameManager().getPlayerGame(e.getPlayer());
            if (game == null || !game.giveBowIfLocValid(e.getPlayer(), e.getItemDisplay())) {
                e.setCancelled(true);
            }
            return;
        }
        if (MurderMystery.getInstance().getGameManager().getPlayerGame(e.getPlayer()) instanceof MurderMysteryGame game) {
            if (ConfigHandler.getInstance().getAllowedMaterials().contains(itemMaterial.name().toLowerCase())) {
                game.killPlayer(e.getPlayer());
            }
        }
    }
}
