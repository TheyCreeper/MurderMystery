package dev.theycreeper.murdermystery.listeners;

import dev.theycreeper.murdermystery.MurderMystery;
import dev.theycreeper.murdermystery.game.MMPlayer;
import dev.theycreeper.murdermystery.game.MurderMysteryGame;
import dev.theycreeper.murdermystery.game.PlayerState;
import dev.theycreeper.murdermystery.game.PlayerType;
import dev.theycreeper.murdermystery.utils.methodHelper;
import org.bukkit.*;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;

public class PlayerKillListener implements Listener {
    private final MurderMysteryGame game;

    public PlayerKillListener(MurderMysteryGame game) {
        this.game = game;
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlayerHit(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player hitPlayer)) return;
        if (event.getDamager() instanceof AbstractArrow arrow && arrow.getShooter() instanceof Player shooter) {
            handleArrowHit(event, arrow, shooter, hitPlayer);
            return;
        }
        if (!(event.getDamager() instanceof Player damagerPlayer)) return;
        if (game.getMmPlayer(damagerPlayer) == null && game.getMmPlayer(hitPlayer) == null) return;
        if (!playersInGame(damagerPlayer, hitPlayer) ||
                !isAlive(damagerPlayer) || !isAlive(hitPlayer) ||
                !game.isPlayerCanKill(damagerPlayer) ||
                !methodHelper.isValidWeapon(event)) {
            event.setCancelled(true);
            return;
        }
        event.setCancelled(true);
        game.killPlayer(hitPlayer);
    }

    private void handleArrowHit(EntityDamageByEntityEvent event, AbstractArrow arrow, Player shooter, Player target) {
        MMPlayer shootingPlayer = game.getMmPlayer(shooter);
        MMPlayer hitPlayer = game.getMmPlayer(target);
        if (shootingPlayer == null && hitPlayer == null) return;
        event.setCancelled(true);
        ItemStack weapon = arrow.getWeapon();
        arrow.remove();
        if (shootingPlayer == null || hitPlayer == null || shooter.equals(target)
                || shootingPlayer.getPlayerState() != PlayerState.alive
                || hitPlayer.getPlayerState() != PlayerState.alive
                || !isInnocentTeam(shootingPlayer.getPlayerType())
                || weapon == null || weapon.getType() != Material.BOW) return;

        if (hitPlayer.getPlayerType() == PlayerType.murderer) {
            MurderMystery.getInstance().getGameManager().innocentsWin(game);
        } else if (isInnocentTeam(hitPlayer.getPlayerType())) {
            game.killPlayer(target);
            game.killPlayer(shooter);
        }
    }

    private boolean isInnocentTeam(PlayerType type) {
        return type == PlayerType.innocent || type == PlayerType.detective;
    }

    private boolean isAlive(Player player) {
        MMPlayer mmPlayer = game.getMmPlayer(player);
        return mmPlayer != null && mmPlayer.getPlayerState() == PlayerState.alive;
    }

    private boolean playersInGame(Player p1, Player p2) {
        return game.getMmPlayer(p1) != null && game.getMmPlayer(p2) != null;
    }
}
