package dev.theycreeper.murdermystery.listeners;

import dev.theycreeper.murdermystery.model.MMPlayer;
import dev.theycreeper.murdermystery.model.MurderMysteryGame;
import dev.theycreeper.murdermystery.model.PlayerState;
import dev.theycreeper.murdermystery.model.PlayerType;
import dev.theycreeper.murdermystery.utils.RechargeManager;
import dev.theycreeper.murdermystery.utils.MethodHelper;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import java.util.Map;

public class DetectiveArrowListener implements Listener {
    private final MurderMysteryGame game;
    private final RechargeManager recharges = new RechargeManager(this::isDetective, MethodHelper::showCountdown,
            this::giveArrow, player -> MethodHelper.sendActionBar(player, ChatColor.GREEN + "Arrow ready!"));

    public DetectiveArrowListener(MurderMysteryGame game) {
        this.game = game;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBowShot(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player player)
                || !(event.getProjectile() instanceof AbstractArrow)
                || event.getBow() == null || event.getBow().getType() != Material.BOW
                || !isDetective(player)) return;

        recharges.start(player, 5);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        recharges.cancelPlayer(event.getPlayer().getUniqueId());
    }

    public void cancelAll() {
        recharges.cancelAll();
    }

    private void giveArrow(Player player) {
        Map<Integer, ItemStack> leftovers = player.getInventory().addItem(new ItemStack(Material.ARROW));
        if (!leftovers.isEmpty()) {
            leftovers.values().forEach(item -> player.getWorld().dropItemNaturally(player.getLocation(), item));
            player.sendMessage("Your inventory is full, so your arrow was dropped.");
        }
    }

    private boolean isDetective(Player player) {
        MMPlayer mmPlayer = game.getMmPlayer(player);
        return mmPlayer != null && mmPlayer.getPlayerType() == PlayerType.detective
                && mmPlayer.getPlayerState() == PlayerState.alive;
    }

}
