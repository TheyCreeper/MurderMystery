package dev.theycreeper.murdermystery.commands;

import dev.theycreeper.murdermystery.MurderMystery;
import dev.theycreeper.murdermystery.model.MurderMysteryZone;
import dev.theycreeper.murdermystery.saving.MMSqlHandler;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class MMZoneEditCommand implements TabExecutor {
    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String s, @NotNull String @NotNull [] strings) {
        if (!(sender instanceof Player p)) return false;
        if (MurderMystery.getInstance().getGameManager().hasActiveGame()) {
            sender.sendMessage("Finish the current game before editing a map.");
            return true;
        }
        if (strings.length != 1) {
            sender.sendMessage("Usage: /mmedit <map>");
            return true;
        }
        try {
            MurderMysteryZone map = MMSqlHandler.getInstance().getZone(strings[0]);
            if (map == null) {
                sender.sendMessage("Map not found: " + strings[0]);
                return true;
            }
            MurderMystery.getInstance().getZoneCreationManager().setZoneEditMode(p, map);
            sender.sendMessage("Editing map: " + strings[0]);
        } catch (IllegalArgumentException | IllegalStateException e) {
            sender.sendMessage("Could not edit map: " + e.getMessage());
        }
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String @NotNull [] args) {
        return MMSqlHandler.getInstance().getMurderMysteryZones();
    }
}
