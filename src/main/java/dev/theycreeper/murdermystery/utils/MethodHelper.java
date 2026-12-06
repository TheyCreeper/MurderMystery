package dev.theycreeper.murdermystery.utils;

import dev.theycreeper.murdermystery.MurderMystery;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.Objects;
import java.util.UUID;

public class MethodHelper {
    public static boolean isValidWeapon(EntityDamageByEntityEvent event) {
        Entity damager = event.getDamager();
        ItemStack weaponUsed = null;

        // 1. Direct Melee Attack (Player, Zombie, etc.)
        if (damager instanceof LivingEntity livingDamager) {
            EntityEquipment equipment = livingDamager.getEquipment();
            if (equipment != null) {
                weaponUsed = equipment.getItemInMainHand();
            }
        }
        // Verify a valid item was found (empty hand returns Material.AIR)
        if (weaponUsed != null && weaponUsed.getType() != Material.AIR) {
            Material toolType = weaponUsed.getType();
            return toolType == Material.STONE_SWORD;
        }
        return false;
    }

    public static void showCountdown(Player player, int seconds) {
        sendActionBar(player, ChatColor.GRAY + "Arrow recharging: " + ChatColor.YELLOW + seconds + "s");
    }

    public static void sendActionBar(Player player, String message) {
        player.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(message));
    }

    public static UUID getDisplayCreator(ItemDisplay display) {
        PersistentDataContainer pdc = display.getPersistentDataContainer();

        if (!pdc.has(MurderMystery.CREATOR_KEY, PersistentDataType.STRING)) {
            return null; // Not created by your plugin
        }

        String uuidString = pdc.get(MurderMystery.CREATOR_KEY, PersistentDataType.STRING);

        assert uuidString != null;
        return UUID.fromString(uuidString);
    }

    public static void addEntityToNoCollision(Entity entity) {
        Scoreboard scoreboard = Bukkit.getScoreboardManager().getMainScoreboard();

        Team team = scoreboard.getTeam("noCollision");

        if (team != null) {
            team.addEntities(entity);
        }
    }

    public static void addEntityToNoCollision(UUID entity) {
        Scoreboard scoreboard = Bukkit.getScoreboardManager().getMainScoreboard();

        Team team = scoreboard.getTeam("noCollision");

        if (team != null) {
            team.addEntity(Objects.requireNonNull(Bukkit.getEntity(entity)));
        }
    }
}
