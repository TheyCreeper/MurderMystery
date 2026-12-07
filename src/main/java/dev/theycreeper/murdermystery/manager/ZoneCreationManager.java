package dev.theycreeper.murdermystery.manager;

import dev.theycreeper.murdermystery.model.CurrentPlayerMenu;
import dev.theycreeper.murdermystery.model.MurderMysteryZone;
import dev.theycreeper.murdermystery.model.Pair;
import dev.theycreeper.murdermystery.saving.SQLHandler;
import dev.theycreeper.murdermystery.utils.ConfigHandler;
import dev.theycreeper.murdermystery.utils.PlayerStateChanger;
import dev.theycreeper.murdermystery.utils.WorldEditHelper;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;

import java.util.*;

public class ZoneCreationManager {
    private MurderMysteryZone zone = new MurderMysteryZone();
    private ArrayList<UUID> edittingPlayers = new ArrayList<>();
    private final Map<String, List<BlockDisplay>> highlights = new HashMap<>();
    private Map<UUID, CurrentPlayerMenu> playerMode = new HashMap<>();
    private Location tempGoldCorner1, tempGoldCorner2;
    private final Map<String, List<BlockDisplay>> obstructedDisplays = new HashMap<>();

    /// Event handlers
    public void handleClickEvent(PlayerInteractEvent e) {
        if (e.getItem() == null) return;
        if (e.getItem().getType() == Material.BLAZE_ROD) {
            handleSetSpawnLoc(e);
            return;
        }
        switch (playerMode.get(e.getPlayer().getUniqueId())) {
            case CurrentPlayerMenu.mainMenu -> handleMainMenuClick(e);
            case CurrentPlayerMenu.goldZoneEdit -> handleGoldAreaClick(e);
            case CurrentPlayerMenu.zoneEdit -> handleAreaSelectionMenuClick(e);
            case CurrentPlayerMenu.offLimitZoneEdit -> handleBarrierClick(e);
        }
    }

    private void handleSetSpawnLoc(PlayerInteractEvent e) {
        Location spawn = e.getInteractionPoint();
        if (spawn == null) {
            e.getPlayer().sendMessage("Select a block to set the lobby spawn.");
            return;
        }
        zone.setLobbySpawnPoint(spawn);
        removeDisplays("spawnpoint");
        addHighlight(spawn, spawn, Color.LIME, "spawnpoint", false);
    }

    public void handleMainMenuClick(PlayerInteractEvent e) {
        switch (e.getItem().getType()) {
            case Material.STICK -> setPlayerMenu(e.getPlayer(), CurrentPlayerMenu.zoneEdit);
            case Material.GOLD_INGOT -> setPlayerMenu(e.getPlayer(), CurrentPlayerMenu.goldZoneEdit);
            case Material.BARRIER -> setPlayerMenu(e.getPlayer(), CurrentPlayerMenu.offLimitZoneEdit);
            case Material.GREEN_WOOL -> {
                saveZone(e.getPlayer());
            }
            case Material.RED_WOOL -> {
                cancelZoneEditing(e.getPlayer());
            }
        }
        e.setCancelled(true);
    }

    public void handleAreaSelectionMenuClick(PlayerInteractEvent e) {
        switch (e.getItem().getType()) {
            case Material.STICK -> {
                if (e.getClickedBlock() == null && e.getAction() == Action.LEFT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_AIR) {
                    changeCornerZone(e.getPlayer().getLocation(), e.getAction());
                } else {
                    changeCornerZone(e.getClickedBlock().getLocation(), e.getAction());
                }
            }
            case Material.GREEN_WOOL -> {
                removeDisplays("zone");
                addHighlight(zone.getCorner1(), zone.getCorner2(), Color.AQUA, "zone", false);
                setPlayerMenu(e.getPlayer(), CurrentPlayerMenu.mainMenu);
            }
            case Material.RED_WOOL -> setPlayerMenu(e.getPlayer(), CurrentPlayerMenu.mainMenu);
        }
    }

    public void handleGoldAreaClick(PlayerInteractEvent e) {
        switch (e.getItem().getType()) {
            case Material.GOLD_INGOT -> {
                if (e.getClickedBlock() == null && e.getAction() == Action.LEFT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_AIR) {
                    changeCornerGold(e.getPlayer().getLocation(), e.getAction(), e.getPlayer());
                } else {
                    changeCornerGold(e.getClickedBlock().getLocation(), e.getAction(), e.getPlayer());
                }
            }
            case Material.GREEN_DYE -> {
                removeDisplays("goldZoneTemp");
                addGoldCornerZone(e.getPlayer());
                displayGoldZone();
            }
            case Material.RED_DYE -> {
                if (e.getClickedBlock() != null) {
                    removeGoldCornerZone(e.getClickedBlock().getLocation());
                    displayGoldZone();
                }
            }
            case Material.GREEN_WOOL -> {
                displayGoldZone();
                setPlayerMenu(e.getPlayer(), CurrentPlayerMenu.mainMenu);
            }
            case Material.RED_WOOL -> setPlayerMenu(e.getPlayer(), CurrentPlayerMenu.mainMenu);
        }
    }

    public void handleBarrierClick(PlayerInteractEvent e) {
        if (e.getItem().getType() == Material.GREEN_WOOL) {
            setPlayerMenu(e.getPlayer(), CurrentPlayerMenu.mainMenu);
        }
    }

    ///  Change, add and remove zones/corner
    private void changeCornerZone(Location location, Action action) {
        if (action == Action.LEFT_CLICK_AIR || action == Action.LEFT_CLICK_BLOCK) {
            zone.setCorner1(location);
        } else if (action == Action.RIGHT_CLICK_AIR || action == Action.RIGHT_CLICK_BLOCK) {
            zone.setCorner2(location);
        }
        removeDisplays("zone");
        addHighlight(zone.getCorner1(), zone.getCorner2(), Color.AQUA, "zone", true);
    }

    private void changeCornerGold(Location location, Action action, Player player) {
        if (!zone.containsLocation(location)) {
            player.sendMessage("Gold areas must be inside the map zone.");
            return;
        }
        if (action == Action.LEFT_CLICK_AIR || action == Action.LEFT_CLICK_BLOCK) {
            tempGoldCorner1 = location;
        } else if (action == Action.RIGHT_CLICK_AIR || action == Action.RIGHT_CLICK_BLOCK) {
            tempGoldCorner2 = location;
        }
        removeDisplays("goldZoneTemp");
        addHighlight(tempGoldCorner1, tempGoldCorner2, Color.YELLOW, "goldZoneTemp", true);
    }

    private void removeGoldCornerZone(Location loc) {
        zone.removeGoldLocationZone(loc);
        if (tempGoldCorner1 != null && tempGoldCorner2 != null &&
                loc.getWorld().equals(tempGoldCorner1.getWorld())
                && loc.getWorld().equals(tempGoldCorner2.getWorld())
                && loc.getX() >= Math.min(tempGoldCorner1.getX(), tempGoldCorner2.getX())
                && loc.getX() <= Math.max(tempGoldCorner1.getX(), tempGoldCorner2.getX())
                && loc.getY() >= Math.min(tempGoldCorner1.getY(), tempGoldCorner2.getY())
                && loc.getY() <= Math.max(tempGoldCorner1.getY(), tempGoldCorner2.getY())
                && loc.getZ() >= Math.min(tempGoldCorner1.getZ(), tempGoldCorner2.getZ())
                && loc.getZ() <= Math.max(tempGoldCorner1.getZ(), tempGoldCorner2.getZ())) {
            removeDisplays("goldZoneTemp");
            tempGoldCorner1 = null;
            tempGoldCorner2 = null;
        }
    }

    private void addGoldCornerZone(Player player) {
        if (tempGoldCorner1 != null && tempGoldCorner2 != null) {
            if (!zone.containsLocation(tempGoldCorner1) || !zone.containsLocation(tempGoldCorner2)) {
                player.sendMessage("Gold areas must be inside the map zone.");
                return;
            }
            zone.addGoldLocation(new Pair<>(tempGoldCorner1, tempGoldCorner2));
            tempGoldCorner1 = null;
            tempGoldCorner2 = null;
        }
    }

    public void addOffLimitBlock(Location loc) {
        if (!zone.containsLocation(loc))
            throw new IllegalArgumentException("Off-limits blocks must be inside the map zone");
        zone.addOffLimits(loc);
    }

    public void remOffLimitBlock(Location loc) {
        zone.remOffLimits(loc);
    }

    /// Display zones
    private void displayGoldZone() {
        removeDisplays("goldZone");
        removeDisplays("goldZoneTemp");
        for (var loc : zone.getAllGoldLoc()) {
            addHighlight(loc.getFirst(), loc.getSecond(), Color.YELLOW, "goldZone", false);
        }
    }

    public void showZoneDisplays() {
        removeDisplays("zone");
        addHighlight(zone.getCorner1(), zone.getCorner2(), Color.AQUA, "zone", false);
        displayGoldZone();
        removeDisplays("spawnpoint");
        Location spawn = zone.getLobbySpawnPoint();
        if (spawn != null) {
            if (spawn.getWorld() == null && zone.getCorner1() != null) {
                Location corner = zone.getCorner1();
                spawn = new Location(corner.getWorld(), corner.x() + spawn.x(), corner.y() + spawn.y(),
                        corner.z() + spawn.z(), spawn.getYaw(), spawn.getPitch());
            }
            addHighlight(spawn, spawn, Color.LIME, "spawnpoint", false);
        }
    }

    private void addHighlight(Location first, Location second, Color color, String name, boolean corners) {
        highlights.computeIfAbsent(name, ignored -> new ArrayList<>())
                .addAll(BlockDisplayHelper.createDisplayHighlight(first, second, color, name, corners));
    }

    public void removeDisplays() {
        removeDisplays("zone");
        removeDisplays("goldZone");
        removeDisplays("goldZoneTemp");
        removeDisplays("spawnpoint");
    }

    public void removeDisplays(String name) {
        List<BlockDisplay> displays = highlights.remove(name);
        if (displays != null) displays.forEach(Entity::remove);
    }

    public boolean loadMap(MurderMysteryZone map) {
        clearObstructionHighlights(map.getMapName());
        List<Location> obstructions = new ArrayList<>();
        for (Location location : map.getOffLimits()) {
            Block block = location.getBlock();
            if (!block.isEmpty() && block.getType() != Material.BARRIER) {
                obstructions.add(location);
            }
        }
        if (!obstructions.isEmpty()) {
            List<BlockDisplay> displays = new ArrayList<>();
            obstructedDisplays.put(map.getMapName(), displays);
            for (Location location : obstructions) {
                displays.addAll(BlockDisplayHelper.createDisplayHighlight(
                        location, location, Color.RED, "mapObstruction", false));
            }
            return false;
        }
        List<Block> placed = new ArrayList<>();
        try {
            for (Location location : map.getOffLimits()) {
                Block block = location.getBlock();
                if (block.isEmpty()) {
                    block.setType(Material.BARRIER, false);
                    placed.add(block);
                }
            }
        } catch (RuntimeException e) {
            for (Block block : placed) {
                try {
                    if (block.getType() == Material.BARRIER) block.setType(Material.AIR, false);
                } catch (RuntimeException cleanupError) {
                    e.addSuppressed(cleanupError);
                }
            }
            throw e;
        }
        return true;
    }

    public void unloadMap(MurderMysteryZone map) {
        clearObstructionHighlights(map.getMapName());
        for (Location location : map.getOffLimits()) {
            Block block = location.getBlock();
            if (block.getType() == Material.BARRIER) block.setType(Material.AIR, false);
        }
    }

    public void clearObstructionHighlights() {
        obstructedDisplays.values().forEach(displays -> displays.forEach(Entity::remove));
        obstructedDisplays.clear();
    }

    private void clearObstructionHighlights(String mapName) {
        List<BlockDisplay> displays = obstructedDisplays.remove(mapName);
        if (displays != null) displays.forEach(Entity::remove);
    }

    public MurderMysteryZone getZone() {
        return zone;
    }

    /// Set player mode
    public void setZoneCreationMode(Player player, String mapName) {
        requireOriginServer();
        if (WorldEditHelper.isPasting()) throw new IllegalStateException("Wait for the map update to finish");
        if (hasEditors()) throw new IllegalStateException("Another map is already being edited");
        if (SQLHandler.getInstance().getMurderMysteryZones().contains(mapName)) {
            setZoneEditMode(player, SQLHandler.getInstance().getZone(mapName));
        } else {
            MurderMysteryZone newZone = new MurderMysteryZone();
            newZone.setMapName(mapName);
            beginEditing(player, newZone);
        }
    }

    public void setZoneEditMode(Player player, MurderMysteryZone map) {
        requireOriginServer();
        if (WorldEditHelper.isPasting()) throw new IllegalStateException("Wait for the map update to finish");
        if (hasEditors()) throw new IllegalStateException("Another map is already being edited");
        if (!loadMap(map)) {
            throw new IllegalStateException("Barrier locations are obstructed and highlighted in red");
        }
        beginEditing(player, map);
    }

    private void setPlayerMenu(Player p, CurrentPlayerMenu newMode) {
        switch (newMode) {
            case CurrentPlayerMenu.mainMenu -> {
                PlayerStateChanger.PushMainMenu(p);
            }
            case CurrentPlayerMenu.goldZoneEdit -> {
                PlayerStateChanger.PushGoldAreaMenu(p);
            }
            case CurrentPlayerMenu.offLimitZoneEdit -> {
                PlayerStateChanger.PushLimitMaker(p);
            }
            case CurrentPlayerMenu.zoneEdit -> {
                PlayerStateChanger.PushSelectionMenu(p);
            }
        }
        playerMode.put(p.getUniqueId(), newMode);
    }

    private void beginEditing(Player player, MurderMysteryZone map) {
        zone = map;
        boolean prepared = false;
        try {
            PlayerStateChanger.editingMode(player);
            prepared = true;
            edittingPlayers.add(player.getUniqueId());
            setPlayerMenu(player, CurrentPlayerMenu.mainMenu);
            showZoneDisplays();
        } catch (RuntimeException failure) {
            if (prepared) {
                try {
                    restorePlayer(player);
                } catch (RuntimeException cleanupError) {
                    failure.addSuppressed(cleanupError);
                }

            }
            try {
                unloadMap(zone);
                removeDisplays();
            } catch (RuntimeException cleanupError) {
                failure.addSuppressed(cleanupError);
            }
            edittingPlayers.remove(player.getUniqueId());
            playerMode.remove(player.getUniqueId());
            zone = new MurderMysteryZone();
            throw failure;
        }
    }

    private void requireOriginServer() {
        if ("destination".equals(ConfigHandler.getInstance().getServerType())) {
            throw new IllegalStateException("Maps can only be edited on the origin server");
        }
    }

    public void saveZone(Player p) {
        try {
            SQLHandler.getInstance().storeOrUpdateMapScheme(zone);
        } catch (IllegalArgumentException | IllegalStateException e) {
            p.sendMessage("Could not save map: " + e.getMessage());
            return;
        }
        finishEditing(p);
        p.sendMessage("Map saved.");
    }

    public void cancelZoneEditing(Player player) {
        if (!isPlayerEditing(player.getUniqueId())) return;
        finishEditing(player);
        player.sendMessage("Map editing cancelled.");
    }

    public void cancelAllEditing() {
        for (UUID uuid : List.copyOf(edittingPlayers)) {
            Player player = Bukkit.getPlayer(uuid);
            if (player == null) throw new IllegalStateException("Editor is not online: " + uuid);
            cancelZoneEditing(player);
        }
    }

    private void finishEditing(Player player) {
        restorePlayer(player);
        unloadMap(zone);
        removeDisplays();
        edittingPlayers.remove(player.getUniqueId());
        playerMode.remove(player.getUniqueId());
        zone = new MurderMysteryZone();
        tempGoldCorner1 = null;
        tempGoldCorner2 = null;
    }

    public CurrentPlayerMenu getPlayerState(UUID uuid) {
        return playerMode.get(uuid);
    }

    public boolean isPlayerEditing(UUID uuid) {
        return edittingPlayers.contains(uuid);
    }

    public boolean hasEditors() {
        return !edittingPlayers.isEmpty();
    }

    private void restorePlayer(Player player) {
        UUID uuid = player.getUniqueId();
        SQLHandler database = SQLHandler.getInstance();
        PlayerStateChanger.normalMode(player, database.getPlayerGamemode(uuid));
        Location location = database.getPlayerLocation(uuid);
        if (!player.teleport(location)) {
            throw new IllegalStateException("Could not return " + player.getName() + " to their saved location");
        }
    }
}