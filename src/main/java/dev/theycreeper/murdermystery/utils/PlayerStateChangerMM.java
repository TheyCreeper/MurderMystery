package dev.theycreeper.murdermystery.utils;

import dev.theycreeper.miniGameManager.manager.SQLHandler;
import dev.theycreeper.miniGameManager.utils.PlayerStateChanger;
import dev.theycreeper.murdermystery.MurderMystery;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

public class PlayerStateChangerMM extends PlayerStateChanger {
    // Sets the player back to their previous state
    public static void editingMode(Player p) {
        savePlayerInventory(p);
        p.setGameMode(GameMode.CREATIVE);
    }

    /// Zone editting
    public static void PushMainMenu(Player p) {
        Inventory inv = p.getInventory();
        inv.clear();
        //  menu item
        ItemStack stickMenuItem = getItem(Material.STICK, "Area Selection");
        ItemStack goldMenuItem = getItem(Material.GOLD_INGOT, "Gold spawn area");
        ItemStack barrierMenuItem = getItem(Material.BARRIER, "Off-limit zones");
        ItemStack spawnPointItem = getItem(Material.BLAZE_ROD, "Lobby spawn");

        inv.setItem(0, stickMenuItem);
        inv.setItem(1, goldMenuItem);
        inv.setItem(2, barrierMenuItem);
        inv.setItem(3, spawnPointItem);
        inv.setItem(7, getItem(Material.GREEN_WOOL, "Confirm"));
        inv.setItem(8, getItem(Material.RED_WOOL, "Cancel"));
    }

    public static void PushLimitMaker(Player p) {
        PushSingleMenuItem(p, Material.BARRIER, "Barrier");
    }

    public static void PushGoldAreaMenu(Player p) {
        PushSingleMenuItem(p, Material.GOLD_INGOT, "Gold spawning areas");
        Inventory inv = p.getInventory();
        inv.setItem(1, getItem(Material.GREEN_DYE, "Add another zone"));
        inv.setItem(2, getItem(Material.RED_DYE, "Remove a zone"));
    }

    public static void PushSelectionMenu(Player p) {
        PushSingleMenuItem(p, Material.STICK, "Area selection tool");
    }

    private static void PushSingleMenuItem(Player p, Material material, String name) {
        Inventory inv = p.getInventory();
        inv.clear();

        inv.setItem(0, getItem(material, name));
        inv.setItem(7, getItem(Material.GREEN_WOOL, "Confirm"));
        inv.setItem(8, getItem(Material.RED_WOOL, "Cancel"));
    }

    /// Helper methods
    public static void pushInventoryInnocent(Player p) {
        p.getInventory().clear();
        p.getInventory().setHeldItemSlot(0);
    }

    public static void pushInventoryPlayerMurderer(Player p) {
        p.getInventory().clear();
        Inventory inv = p.getInventory();
        p.getInventory().setHeldItemSlot(0);

        inv.setItem(1, getItem(Material.STONE_SWORD));
    }

    public static void pushInventoryPlayerDetective(Player p) {
        p.getInventory().clear();
        Inventory inv = p.getInventory();
        p.getInventory().setHeldItemSlot(0);

        inv.setItem(1, getItem(Material.BOW));
        inv.setItem(2, getItem(Material.ARROW));
    }
}
