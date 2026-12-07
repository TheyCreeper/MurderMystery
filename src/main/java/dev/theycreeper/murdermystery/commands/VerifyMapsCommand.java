package dev.theycreeper.murdermystery.commands;

import dev.theycreeper.murdermystery.MurderMystery;
import dev.theycreeper.murdermystery.saving.SQLHandler;
import dev.theycreeper.murdermystery.utils.ConfigHandler;
import dev.theycreeper.murdermystery.utils.WorldEditHelper;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Queue;
import java.util.logging.Level;

public class VerifyMapsCommand implements TabExecutor {
    private boolean running;

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String @NotNull [] args) {
        if (!"destination".equals(ConfigHandler.getInstance().getServerType())) {
            sender.sendMessage("Maps can only be verified on a destination server.");
            return true;
        }
        if (running || WorldEditHelper.isPasting()) {
            sender.sendMessage("A map update or verification is already in progress.");
            return true;
        }
        List<String> argList = CommandUtils.getSanitizedArgsList(args);
        if (argList.size() > 1) {
            sender.sendMessage("Usage: /" + label + " [map]");
            return true;
        }
        List<String> maps = argList.isEmpty() ? SQLHandler.getInstance().getMurderMysteryZones() : argList;
        if (maps.isEmpty()) {
            sender.sendMessage("No maps found.");
            return true;
        }
        running = true;
        sender.sendMessage("Verifying " + maps.size() + " map(s)...");
        verifyNext(sender, new ArrayDeque<>(maps));
        return true;
    }

    private void verifyNext(CommandSender sender, Queue<String> pending) {
        String mapName = pending.poll();
        if (mapName == null) {
            running = false;
            sender.sendMessage("Verification finished.");
            return;
        }
        try {
            SQLHandler.MapRegion region = SQLHandler.getInstance().getMapScheme(mapName);
            if (region == null) {
                sender.sendMessage(mapName + ": no schematic in the database");
                verifyNext(sender, pending);
                return;
            }
            WorldEditHelper.verifySchematic(region.schematic(), region.destinationCorner1(), result -> {
                if (result.matches()) {
                    sender.sendMessage(mapName + ": up to date");
                } else {
                    sender.sendMessage(mapName + ": OUT OF DATE (" + result.mismatches() + " of "
                            + result.checked() + " blocks differ, first at " + result.firstMismatch() + ")");
                }
                verifyNext(sender, pending);
            }, error -> reportFailure(sender, mapName, error, pending));
        } catch (IOException | RuntimeException e) {
            reportFailure(sender, mapName, e, pending);
        }
    }

    private void reportFailure(CommandSender sender, String mapName, Exception error, Queue<String> pending) {
        MurderMystery.getInstance().getLogger().log(Level.WARNING, "Failed to verify map " + mapName, error);
        sender.sendMessage(mapName + ": could not verify (" + error.getMessage() + ")");
        verifyNext(sender, pending);
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String @NotNull [] args) {
        return SQLHandler.getInstance().getMurderMysteryZones();
    }
}
