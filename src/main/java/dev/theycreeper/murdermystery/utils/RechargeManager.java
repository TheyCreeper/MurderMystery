package dev.theycreeper.murdermystery.utils;

import dev.theycreeper.murdermystery.MurderMystery;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Manages independent recharges for one ability on the server thread.
 * This only runs timers; callers must enforce any restrictions on using the ability.
 * Cancel a player's timers on quit and all timers when the ability or game ends.
 */
public class RechargeManager {
    private final Map<UUID, List<Recharge>> pending = new HashMap<>();
    private final Predicate<Player> canRecharge;
    private final BiConsumer<Player, Integer> showCountdown;
    private final Consumer<Player> onRecharge;
    private final Consumer<Player> onReady;

    /**
     * The countdown shows the first pending recharge. onRecharge runs for each completed timer;
     * onReady runs when the player's last pending timer completes.
     */
    public RechargeManager(Predicate<Player> canRecharge, BiConsumer<Player, Integer> showCountdown,
                           Consumer<Player> onRecharge, Consumer<Player> onReady) {
        this.canRecharge = canRecharge;
        this.showCountdown = showCountdown;
        this.onRecharge = onRecharge;
        this.onReady = onReady;
    }

    public void start(Player player, int seconds) {
        if (seconds <= 0) throw new IllegalArgumentException("Recharge duration must be positive");

        List<Recharge> recharges = pending.computeIfAbsent(player.getUniqueId(), id -> new ArrayList<>());
        Recharge recharge = new Recharge(seconds);
        recharges.add(recharge);
        recharge.task = Bukkit.getScheduler().runTaskTimer(MurderMystery.getInstance(),
                () -> tick(player, recharge), 20L, 20L);
        if (recharges.size() == 1) showCountdown.accept(player, seconds);
    }

    public boolean isRecharging(UUID playerId) {
        return pending.containsKey(playerId);
    }

    public void cancelPlayer(UUID playerId) {
        List<Recharge> recharges = pending.remove(playerId);
        if (recharges != null) recharges.forEach(recharge -> recharge.task.cancel());
    }

    public void cancelAll() {
        for (List<Recharge> recharges : pending.values()) {
            recharges.forEach(recharge -> recharge.task.cancel());
        }
        pending.clear();
    }

    private void tick(Player player, Recharge recharge) {
        if (!player.isOnline() || !canRecharge.test(player)) {
            cancelPlayer(player.getUniqueId());
            return;
        }

        List<Recharge> recharges = pending.get(player.getUniqueId());
        if (recharges == null) return;
        boolean first = recharges.getFirst() == recharge;
        if (--recharge.secondsLeft == 0) {
            recharge.task.cancel();
            recharges.remove(recharge);
            onRecharge.accept(player);
            if (recharges.isEmpty()) {
                pending.remove(player.getUniqueId());
                onReady.accept(player);
            } else if (first) {
                showCountdown.accept(player, recharges.getFirst().secondsLeft);
            }
        } else if (first) {
            showCountdown.accept(player, recharge.secondsLeft);
        }
    }

    private static class Recharge {
        private int secondsLeft;
        private BukkitTask task;

        private Recharge(int secondsLeft) {
            this.secondsLeft = secondsLeft;
        }
    }
}
