package dev.theycreeper.murdermystery.commands;

import dev.theycreeper.murdermystery.manager.MMGameManager;
import dev.theycreeper.murdermystery.manager.ServerTransferManager;
import dev.theycreeper.murdermystery.MurderMystery;
import dev.theycreeper.murdermystery.model.MurderMysteryZone;
import dev.theycreeper.murdermystery.saving.SQLHandler;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class StartMurderMystery implements TabExecutor {
    @Override
    public boolean onCommand(@NotNull CommandSender commandSender, @NotNull Command command, @NotNull String s, @NotNull String @NotNull [] strings) {
        if (!(commandSender instanceof Player p)) return false;
        if (strings.length != 1) {
            commandSender.sendMessage("Usage: /mmstart <map>");
            return true;
        }
        MMGameManager gameManager = MurderMystery.getInstance().getGameManager();
        try {
            MurderMysteryZone map = SQLHandler.getInstance().getZone(strings[0]);
            if (map == null) {
                commandSender.sendMessage("Map not found: " + strings[0]);
                return true;
            }
            ServerTransferManager transfer = MurderMystery.getInstance().getTransferManager();
            if (transfer.shouldTransfer()) {
                ArrayList<Player> party = MurderMystery.getInstance().getPartyManager().playersForGame(p);
                transfer.sendParty(party, strings[0]);
                commandSender.sendMessage("Sending your party to the game server...");
                return true;
            }
            if (!gameManager.StartGame(MurderMystery.getInstance().getPartyManager().playersForGame(p), map)) {
                commandSender.sendMessage("Cannot start: barrier locations are obstructed and highlighted in red.");
                return true;
            }
        } catch (IllegalStateException e) {
            commandSender.sendMessage("Could not start game: " + e.getMessage());
            return true;
        }
        commandSender.sendRichMessage("Started game listeners");
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String @NotNull [] args) {
        return SQLHandler.getInstance().getMurderMysteryZones();
    }
}
