package dev.theycreeper.murdermystery.commands;

import dev.theycreeper.murdermystery.MurderMystery;
import dev.theycreeper.murdermystery.model.MurderMysteryZone;
import dev.theycreeper.murdermystery.saving.SQLHandler;
import dev.theycreeper.murdermystery.utils.ConfigHandler;
import dev.theycreeper.murdermystery.utils.WorldEditHelper;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;

public class UpdateMapsCommand implements TabExecutor {
    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String @NotNull [] args) {
        if (!(sender instanceof Player)) return false;
        if (MurderMystery.getInstance().getGameManager().hasActiveGame()) {
            sender.sendMessage("Finish the current game before editing a map.");
            return true;
        }
        switch(ConfigHandler.getInstance().getServerType()) {
            case "origin":
                return executeForOrigin(sender, label, args);
            case "destination":
                return executeForDestination(sender, label, args);
            default:
                sender.sendMessage("Invalid server type; expected origin or destination.");
                return true;
        }
    }

    private boolean executeForDestination(@NotNull CommandSender sender, @NotNull String label, @NotNull String @NotNull [] args) {
        List<String> argList = CommandUtils.getSanitizedArgsList(args);
        if (argList.size() != 1) {
            sender.sendMessage("Usage: /" + label + " <map>");
            return true;
        }
        String mapName = argList.getFirst();
        try {
            if (MurderMystery.getInstance().getZoneCreationManager().hasEditors()) {
                throw new IllegalStateException("Finish editing maps before updating a map");
            }
            SQLHandler.MapRegion region = SQLHandler.getInstance().getMapScheme(mapName);
            if (region == null) {
                sender.sendMessage("Map scheme not found: " + mapName);
                return true;
            }
            WorldEditHelper.pasteSchematic(region.schematic(), region.destinationCorner1(),
                    () -> sender.sendMessage("Updated world for map: " + mapName),
                    error -> reportPasteFailure(sender, mapName, error));
            sender.sendMessage("Updating world for map: " + mapName);
        } catch (IOException | IllegalArgumentException | IllegalStateException e) {
            reportPasteFailure(sender, mapName, e);
        }
        return true;
    }

    private void reportPasteFailure(CommandSender sender, String mapName, Exception error) {
        MurderMystery.getInstance().getLogger().log(java.util.logging.Level.WARNING,
                "Failed to paste schematic for map " + mapName, error);
        sender.sendMessage("Could not update world for map " + mapName + ": " + error.getMessage());
    }

    private boolean executeForOrigin(@NotNull CommandSender sender, @NotNull String label, @NotNull String @NotNull [] args) {
        List<String> argList = CommandUtils.getSanitizedArgsList(args);
        if (argList.size() != 1) {
            sender.sendMessage("Usage: /" + label + " <map>");
            return true;
        }
        String mapName = argList.getFirst();
        try {
            SQLHandler database = SQLHandler.getInstance();
            SQLHandler.MapRegion region = database.getMapScheme(mapName);
            if (region == null) {
                sender.sendMessage("Map scheme not found: " + mapName);
                return true;
            }
            MurderMysteryZone zone = database.getZone(mapName);
            if (zone == null) throw new IllegalStateException("Map data not found: " + mapName);
            Location corner1 = zone.getCorner1();
            Location corner2 = zone.getCorner2();
            if (corner1 == null || corner2 == null || corner1.getWorld() == null || corner2.getWorld() == null
                    || !corner1.getWorld().equals(corner2.getWorld())) {
                throw new IllegalStateException("Origin corners must have the same loaded world");
            }
            byte[] schematic = WorldEditHelper.getRegionBytes(
                    corner1, corner2, corner1.getWorld());
            database.updateMapSchemeSchematic(region.id(), schematic);
            sender.sendMessage("Updated schematic for map: " + mapName);
        } catch (IOException | IllegalArgumentException | IllegalStateException e) {
            MurderMystery.getInstance().getLogger().log(java.util.logging.Level.WARNING,
                    "Failed to update schematic for map " + mapName, e);
            sender.sendMessage("Could not update schematic for map " + mapName + ": " + e.getMessage());
        }
        return true;
    }


    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String @NotNull [] args) {
        return SQLHandler.getInstance().getMurderMysteryZones();
    }
}
