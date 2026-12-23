package dev.theycreeper.murdermystery.model;

import dev.theycreeper.murdermystery.MurderMystery;
import dev.theycreeper.murdermystery.listeners.DetectiveArrowListener;
import dev.theycreeper.murdermystery.listeners.ItemCollectListener;
import dev.theycreeper.murdermystery.listeners.PlayerKillListener;
import dev.theycreeper.murdermystery.utils.ConfigHandler;
import dev.theycreeper.murdermystery.utils.PlayerStateChanger;
import dev.theycreeper.murdermystery.saving.SQLHandler;
import dev.theycreeper.murdermystery.utils.RechargeManager;
import dev.theycreeper.murdermystery.utils.MethodHelper;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.Display;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scoreboard.*;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class MurderMysteryGame implements Listener {
    private static final int MAX_SPAWN_SEARCH_BLOCKS = 100_000;
    private BukkitRunnable ticker, goldSpawner;
    List<MMPlayer> playerList = new ArrayList<MMPlayer>();
    int playersLeft, murdererKills, goldTickCounter, minPlayerCount;
    MMTimer mmTimer;
    private List<Listener> eventListeners = new ArrayList<Listener>();
    private final List<UUID> corpses = new ArrayList<>();
    private final Set<UUID> preparedPlayers = new HashSet<>();
    private final Set<UUID> returningPlayers = new HashSet<>();
    private MurderMysteryZone zone;
    private ItemDisplay droppedBow;
    private final DetectiveArrowListener detectiveArrowListener = new DetectiveArrowListener(this);
    private ArrayList<Item> goldItem = new ArrayList<>();
    private final RechargeManager throwRecharge = new RechargeManager(this::isPlayerCanThrow,
            (player, seconds) -> MethodHelper.sendActionBar(player,
                    ChatColor.GRAY + "Throw recharging: " + ChatColor.YELLOW + seconds + "s"),
            player -> MethodHelper.sendActionBar(player, ChatColor.GREEN + "Throw ready!"), player -> {
    });
    private boolean isQueuing = true;

    public MurderMysteryGame(MurderMysteryZone zone) {
        eventListeners.add(new ItemCollectListener(this));
        eventListeners.add(new PlayerKillListener(this));
        eventListeners.add(detectiveArrowListener);
        minPlayerCount = ConfigHandler.getInstance().getMinPlayerCount();
        this.zone = zone;
        mmTimer = new MMTimer(0, ConfigHandler.getInstance().getQueueTime());
    }

    /* Get/Set methods and general utils stuff. Not actual game logic */
    // Queued players
    public void addPlayer(Player player) {
        playerList.add(new MMPlayer(player));
        teleportToMapSpawn(player);
    }

    public void removePlayer(Player player) {
        MMPlayer mmPlayer = getMmPlayer(player);
        if (mmPlayer == null) throw new IllegalStateException("Player is not in this game");
        throwRecharge.cancelPlayer(player.getUniqueId());
        Location gameLocation = player.getLocation();
        RuntimeException failure = null;
        try {
            restorePlayer(player);
        } catch (RuntimeException e) {
            failure = e;
        }
        if (!preparedPlayers.contains(player.getUniqueId())) {
            playerList.remove(mmPlayer);
            try {
                if (mmPlayer.getPlayerState() == PlayerState.alive
                        && mmPlayer.getPlayerType() == PlayerType.detective) {
                    createDetectiveBow(gameLocation, mmPlayer.getPlayer().getUniqueId());
                } else if (mmPlayer.getPlayerState() == PlayerState.alive
                        && mmPlayer.getPlayerType() == PlayerType.murderer) {
                    MurderMystery.getInstance().getGameManager().innocentsWin(this);
                }
            } catch (RuntimeException e) {
                if (failure == null) failure = e;
                else failure.addSuppressed(e);
            }
        }
        if (failure != null) throw failure;
    }

    /// Get & Sets
    public void setMurderer(Player p) {
        MMPlayer mmPlayer = getMmPlayer(p);
        preparePlayer(p);
        mmPlayer.setPlayerType(PlayerType.murderer);
        PlayerStateChanger.pushInventoryPlayerMurderer(p);
        p.sendTitle(
                ChatColor.RED + "Murderer!",   // Main title
                ChatColor.GRAY + "Kill all innocents", // Subtitle (or "" / null)
                10,                               // Fade in (ticks)
                70,                               // Stay on screen (ticks)
                20                                // Fade out (ticks)
        );
    }

    public void setDetective(Player p, boolean shouldPrepare) {
        MMPlayer mmPlayer = getMmPlayer(p);
        if (shouldPrepare) {
            preparePlayer(p);
        }
        mmPlayer.setPlayerType(PlayerType.detective);
        PlayerStateChanger.pushInventoryPlayerDetective(p);
        p.sendTitle(
                ChatColor.AQUA + "Detective!",   // Main title
                ChatColor.GRAY + "Find and shoot the murderer", // Subtitle (or "" / null)
                10,                               // Fade in (ticks)
                70,                               // Stay on screen (ticks)
                20                                // Fade out (ticks)
        );
    }

    public void setDetective(Player p) {
        setDetective(p, true);
    }

    public void setInnocents(List<MMPlayer> p) {
        for (MMPlayer mmPlayer : p) {
            if (mmPlayer.getPlayerType() != PlayerType.detective && mmPlayer.getPlayerType() != PlayerType.murderer) {
                preparePlayer(mmPlayer.getPlayer());
                mmPlayer.setPlayerType(PlayerType.innocent);
                PlayerStateChanger.pushInventoryInnocent(mmPlayer.getPlayer());
                mmPlayer.getPlayer().sendTitle(
                        ChatColor.AQUA + "Innocent!",   // Main title
                        ChatColor.GRAY + "Don't get killed by the murderer!", // Subtitle (or "" / null)
                        10,                               // Fade in (ticks)
                        70,                               // Stay on screen (ticks)
                        20                                // Fade out (ticks)
                );
            }
        }
    }

    public MMPlayer getMmPlayer(Player player) {
        return playerList.stream().filter(m -> m.getPlayer().equals(player)).findFirst().orElse(null);
    }

    public PlayerType getPlayerType(Player p) {
        return getMmPlayer(p).getPlayerType();
    }

    public PlayerState getPlayerState(Player p) {
        return getMmPlayer(p).getPlayerState();
    }

    public List<MMPlayer> getPlayerList() {
        return playerList;
    }

    /// game state
    public void startGame() {
        mmTimer.setTime(4, 30);
        List<Player> players = getPlayerForRoles(playerList);
        setMurderer(players.getFirst());
        setDetective(players.getLast());
        setInnocents(playerList);
        var pluginManager = MurderMystery.getInstance().getServer().getPluginManager();
        teleportPlayersSpawn();
        eventListeners.forEach(listener -> pluginManager.registerEvents(listener, MurderMystery.getInstance()));
    }

    public void endGame() {
        detectiveArrowListener.cancelAll();
        throwRecharge.cancelAll();
        RuntimeException failure = null;
        for (MMPlayer mmPlayer : playerList) {
            Player player = mmPlayer.getPlayer();
            player.setScoreboard(Bukkit.getScoreboardManager().getNewScoreboard());
            if (!preparedPlayers.contains(player.getUniqueId())) continue;
            try {
                restorePlayer(player);
            } catch (RuntimeException e) {
                if (failure == null) failure = e;
                else failure.addSuppressed(e);
            }
        }
        goldItem.forEach(Item::remove);
        eventListeners.forEach(HandlerList::unregisterAll);
        corpses.forEach(MurderMystery.getInstance().getCorpseManager()::remove);
        corpses.clear();
        playerList.clear();
        preparedPlayers.clear();
        playersLeft = 0;
        stopTicker();
        removeDetectiveBow();
        murdererKills = 0;
        if (failure != null) throw failure;
    }

    public void innocentsWin() {
        for (var player : playerList) {
            if (player.getPlayerType() != PlayerType.murderer) {
                player.getPlayer().sendTitle(ChatColor.GREEN + "You win!",
                        ChatColor.GRAY + "The murderer was stopped", 10, 70, 20);
            } else {
                player.getPlayer().sendTitle(ChatColor.RED + "You lost!",
                        ChatColor.GRAY + "You were killed by a player", 10, 70, 20);
            }
        }
    }

    public void murdererWin() {
        for (var player : playerList) {
            if (player.getPlayerType() != PlayerType.murderer) {
                player.getPlayer().sendTitle(ChatColor.RED + "You Lost!",
                        ChatColor.GRAY + "The murderer killed everyone", 10, 70, 20);
            } else {
                player.getPlayer().sendTitle(ChatColor.GREEN + "You win!",
                        ChatColor.GRAY + "You killed everyone", 10, 70, 20);
            }
        }
    }

    public List<Player> getPlayerForRoles(List<MMPlayer> p) {
        if (p.size() == 1) return List.of(p.getFirst().getPlayer(), p.getFirst().getPlayer());
        int playerIndex1 = (int) (Math.random() * p.size());
        int playerIndex2 = (int) (Math.random() * (p.size() - 1));
        if (playerIndex2 >= playerIndex1) playerIndex2++;
        List<Player> toRet = new ArrayList<>();
        toRet.add(p.get(playerIndex1).getPlayer());
        toRet.add(p.get(playerIndex2).getPlayer());
        return toRet;
    }

    public void startQueue() {
        startTicker();
    }

    public void startManagedGame() {
        if (playerList.size() < 2) throw new IllegalStateException("At least two players are required");
        isQueuing = false;
        startGame();
        startTicker();
    }

    private void teleportToMapSpawn(Player p) {
        p.teleport(zone.getLobbySpawnPoint());
    }

    /// Location & Player states
    private void teleportPlayersSpawn() {
        if (playerList.isEmpty()) return;
        Location mapCorner1 = zone.getCorner1();
        Location mapCorner2 = zone.getCorner2();
        if (mapCorner1 == null || mapCorner2 == null || mapCorner1.getWorld() == null
                || !mapCorner1.getWorld().equals(mapCorner2.getWorld())) {
            throw new IllegalStateException("Map must have two corners in the same loaded world");
        }
        World world = mapCorner1.getWorld();
        List<Pair<Location, Location>> goldAreas = zone.getAllGoldLoc();
        if (goldAreas.isEmpty()) throw new IllegalStateException("Map has no gold areas for player spawns");

        long searchBlocks = 0;
        for (Pair<Location, Location> area : goldAreas) {
            Location first = area.getFirst();
            Location second = area.getSecond();
            if (!zone.containsLocation(first) || !zone.containsLocation(second)) {
                throw new IllegalStateException("Gold areas must be inside the map and in the same world");
            }
            long width = (long) Math.max(first.getBlockX(), second.getBlockX())
                    - Math.min(first.getBlockX(), second.getBlockX()) + 1;
            long depth = (long) Math.max(first.getBlockZ(), second.getBlockZ())
                    - Math.min(first.getBlockZ(), second.getBlockZ()) + 1;
            if (width > MAX_SPAWN_SEARCH_BLOCKS / depth
                    || (searchBlocks += width * depth) > MAX_SPAWN_SEARCH_BLOCKS) {
                throw new IllegalStateException("Gold areas exceed the player spawn search limit");
            }
        }

        Set<Location> spawns = new HashSet<>();
        Map<Long, Integer> highestSolidBlocks = new HashMap<>();
        int mapMinY = Math.min(mapCorner1.getBlockY(), mapCorner2.getBlockY());
        int mapMaxY = Math.max(mapCorner1.getBlockY(), mapCorner2.getBlockY());
        for (Pair<Location, Location> area : goldAreas) {
            Location first = area.getFirst();
            Location second = area.getSecond();
            long y = (long) first.getBlockY() + 1;
            if (y < world.getMinHeight() + 1L || y + 1 >= world.getMaxHeight()
                    || y < mapMinY || y + 1 > mapMaxY) continue;
            int minX = Math.min(first.getBlockX(), second.getBlockX());
            int maxX = Math.max(first.getBlockX(), second.getBlockX());
            int minZ = Math.min(first.getBlockZ(), second.getBlockZ());
            int maxZ = Math.max(first.getBlockZ(), second.getBlockZ());
            for (long x = minX; x <= maxX; x++) {
                for (long z = minZ; z <= maxZ; z++) {
                    addSafeSpawn(spawns, highestSolidBlocks, world, (int) x, (int) y, (int) z);
                }
            }
        }
        if (spawns.size() < playerList.size()) {
            throw new IllegalStateException("Not enough distinct safe covered spawns in the gold areas for all players");
        }

        List<Location> candidates = new ArrayList<>(spawns);
        candidates.sort(Comparator.comparingInt(Location::getBlockX)
                .thenComparingInt(Location::getBlockY).thenComparingInt(Location::getBlockZ));
        List<Location> choices = new ArrayList<>();
        double[] nearestDistances = new double[candidates.size()];
        Arrays.fill(nearestDistances, Double.POSITIVE_INFINITY);
        int next = 0;
        while (choices.size() < playerList.size()) {
            Location chosen = candidates.get(next);
            choices.add(chosen);
            nearestDistances[next] = -1;
            int farthest = -1;
            for (int i = 0; i < candidates.size(); i++) {
                if (nearestDistances[i] < 0) continue;
                nearestDistances[i] = Math.min(nearestDistances[i], chosen.distanceSquared(candidates.get(i)));
                if (farthest < 0 || nearestDistances[i] > nearestDistances[farthest]) farthest = i;
            }
            next = farthest;
        }

        List<Player> teleported = new ArrayList<>();
        List<Location> originals = new ArrayList<>();
        try {
            for (int i = 0; i < playerList.size(); i++) {
                Player player = playerList.get(i).getPlayer();
                Location original = player.getLocation();
                Location spawn = choices.get(i).clone();
                spawn.setYaw(original.getYaw());
                spawn.setPitch(original.getPitch());
                if (!player.teleport(spawn)) {
                    throw new IllegalStateException("Could not teleport " + player.getName() + " to the map");
                }
                teleported.add(player);
                originals.add(original);
            }
        } catch (RuntimeException failure) {
            for (int i = 0; i < teleported.size(); i++) {
                try {
                    if (!teleported.get(i).teleport(originals.get(i))) {
                        failure.addSuppressed(new IllegalStateException(
                                "Could not return " + teleported.get(i).getName() + " to their original location"));
                    }
                } catch (RuntimeException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
            }
            throw failure;
        }
    }

    private void addSafeSpawn(Set<Location> spawns, Map<Long, Integer> highestSolidBlocks,
                              World world, int x, int y, int z) {
        Location location = new Location(world, x + 0.5, y, z + 0.5);
        if (!world.getWorldBorder().isInside(location)) return;
        Block floor = world.getBlockAt(x, y - 1, z);
        Material floorType = floor.getType();
        if (!floor.isSolid() || floorType == Material.BARRIER || floorType == Material.MAGMA_BLOCK
                || floorType == Material.CACTUS || floorType == Material.CAMPFIRE
                || floorType == Material.SOUL_CAMPFIRE) return;
        if (!world.getBlockAt(x, y, z).isEmpty() || !world.getBlockAt(x, y + 1, z).isEmpty()) return;
        long column = ((long) x << 32) | (z & 0xffffffffL);
        int highestSolid = highestSolidBlocks.computeIfAbsent(column, key -> {
            for (int height = world.getHighestBlockYAt(x, z); height >= world.getMinHeight(); height--) {
                Block block = world.getBlockAt(x, height, z);
                if (block.isSolid() && block.getType() != Material.BARRIER) return height;
            }
            return world.getMinHeight() - 1;
        });
        if (highestSolid <= y + 1) return;
        spawns.add(location);
    }

    public void createCorpse(Player player) {
        MMPlayer mmPlayer = getMmPlayer(player);
        if (mmPlayer.getPlayerType() == PlayerType.detective)
            createDetectiveBow(player.getLocation(), player.getUniqueId());
        corpses.add(MurderMystery.getInstance().getCorpseManager().spawn(player).getUuid());
    }

    private void restorePlayer(Player player) {
        UUID uuid = player.getUniqueId();
        SQLHandler database = SQLHandler.getInstance();
        PlayerStateChanger.normalMode(player, database.getPlayerGamemode(uuid));
        preparedPlayers.remove(uuid);
        revivePlayer(player);
        Location location = database.getPlayerLocation(uuid);
        returningPlayers.add(uuid);
        try {
            if (!player.teleport(location)) {
                throw new IllegalStateException("Could not return " + player.getName() + " to their saved location");
            }
        } finally {
            returningPlayers.remove(uuid);
        }
    }

    public void revivePlayer(Player player) {
        player.setFlying(false);
        player.setAllowFlight(false);

        player.setCollidable(true);

        player.showPlayer(MurderMystery.getInstance(), player);
        player.setHealth(20.0);
        player.setFoodLevel(20);
        player.setFireTicks(0);
        for (Player online : Bukkit.getOnlinePlayers()) {
            online.showPlayer(MurderMystery.getInstance(), player);
        }
    }

    private Location getRandomValidLocation(List<Pair<Location, Location>> locations) {
        int locationIndex = (int) (Math.random() * locations.size());

        Pair<Location, Location> pair = locations.get(locationIndex);

        Location corner1 = pair.getFirst();
        Location corner2 = pair.getSecond();

        double minX = Math.min(corner1.getX(), corner2.getX());
        double maxX = Math.max(corner1.getX(), corner2.getX());

        double minY = Math.min(corner1.getY(), corner2.getY());
        double maxY = Math.max(corner1.getY(), corner2.getY());

        double minZ = Math.min(corner1.getZ(), corner2.getZ());
        double maxZ = Math.max(corner1.getZ(), corner2.getZ());

        double x = minX + Math.random() * (maxX - minX);
        double z = minZ + Math.random() * (maxZ - minZ);

        return new Location(
                corner1.getWorld(),
                x,
                corner1.getY() + 1,
                z
        );
    }

    public void killPlayer(Player player) {
        MMPlayer mmPlayer = getMmPlayer(player);
        if (mmPlayer == null || mmPlayer.getPlayerState() != PlayerState.alive) return;
        createCorpse(player);
        mmPlayer.setPlayerState(PlayerState.dead);
        if (mmPlayer.getPlayerType() == PlayerType.detective) {
            mmPlayer.setPlayerType(PlayerType.innocent);
            player.getInventory().remove(Material.BOW);
            player.getInventory().remove(Material.ARROW);
        }
        spectatePlayer(player);
        player.sendTitle(
                ChatColor.RED + "You Died!",   // Main title
                ChatColor.GRAY + "You are now a spectator", // Subtitle (or "" / null)
                10,                               // Fade in (ticks)
                70,                               // Stay on screen (ticks)
                20                                // Fade out (ticks)
        );
        player.getWorld().playSound(player.getLocation(), "minecraft:entity.player.hurt", 3.0F, 1.0F);
        if (!isInnocentsLeft()) {
            MurderMystery.getInstance().getGameManager().murdererWin(this);
        }
    }

    private void spectatePlayer(Player player) {
        player.setHealth(20.0);
        player.setFoodLevel(20);
        player.setFireTicks(0);

        player.setAllowFlight(true);
        player.setFlying(true);

        // 3. No collision (players/mobs won't push them, arrows/items pass through)
        player.setCollidable(false);
        for (Player online : Bukkit.getOnlinePlayers()) {
            online.hidePlayer(MurderMystery.getInstance(), player);
        }
    }

    public boolean isPlayerCanKill(Player p) {
        MMPlayer player = getMmPlayer(p);
        if (player == null) return false;
        PlayerType pt = player.getPlayerType();
        return pt == PlayerType.murderer ||
                pt == PlayerType.assassin ||
                pt == PlayerType.alpha ||
                pt == PlayerType.infected;
    }

    public boolean isPlayerCanShoot(Player p) {
        MMPlayer player = getMmPlayer(p);
        if (player == null) return false;
        PlayerType pt = player.getPlayerType();
        return pt == PlayerType.innocent ||
                pt == PlayerType.detective ||
                pt == PlayerType.survivor;
    }

    private boolean isPlayerCanThrow(Player p) {
        MMPlayer player = getMmPlayer(p);
        return player != null && player.getPlayerState() == PlayerState.alive && isPlayerCanKill(p);
    }

    public boolean isInnocentsLeft() {
        for (MMPlayer mmPlayer : playerList) {
            if (mmPlayer.getPlayerType() != PlayerType.murderer && mmPlayer.getPlayerState() == PlayerState.alive)
                return true;
        }
        return false;
    }

    public boolean isGoingOutOfBounds(PlayerMoveEvent event) {
        Location corner1 = zone.getCorner1();
        Location corner2 = zone.getCorner2();
        if (corner1 == null || corner2 == null || corner1.getWorld() == null
                || !corner1.getWorld().equals(corner2.getWorld())) {
            throw new IllegalStateException("Map must have two corners in the same loaded world");
        }

        Location destination = event.getTo();
        destination.checkFinite();
        if (!corner1.getWorld().equals(destination.getWorld())) return true;

        int x = destination.getBlockX();
        int y = destination.getBlockY();
        int z = destination.getBlockZ();
        return x < Math.min(corner1.getBlockX(), corner2.getBlockX())
                || x > Math.max(corner1.getBlockX(), corner2.getBlockX())
                || y < Math.min(corner1.getBlockY(), corner2.getBlockY())
                || y > Math.max(corner1.getBlockY(), corner2.getBlockY())
                || z < Math.min(corner1.getBlockZ(), corner2.getBlockZ())
                || z > Math.max(corner1.getBlockZ(), corner2.getBlockZ());
    }

    private void preparePlayer(Player player) {
        if (preparedPlayers.contains(player.getUniqueId())) {
            throw new IllegalStateException("Player has already been prepared for the game");
        }
        SQLHandler.getInstance().storeInventory(player);
        preparedPlayers.add(player.getUniqueId());
    }

    public boolean isReturningPlayer(Player player) {
        return returningPlayers.contains(player.getUniqueId());
    }

    public boolean giveBowIfLocValid(Player p, ItemDisplay bow) {
        MMPlayer player = getMmPlayer(p);
        if (droppedBow == null || !droppedBow.equals(bow) || player == null
                || player.getPlayerState() != PlayerState.alive
                || player.getPlayerType() != PlayerType.innocent) return false;
        setDetective(p, false);
        removeDetectiveBow();
        return true;
    }

    ///  Ticking
    public void startTicker() {
        stopTicker();

        ticker = new BukkitRunnable() {
            @Override
            public void run() {
                if (!isQueuing) {
                    // Tick the timer
                    mmTimer.tick();
                    // Tick the scoreboards
                    boolean detectiveAlive = playerList.stream().anyMatch(player ->
                            player.getPlayerType() == PlayerType.detective
                                    && player.getPlayerState() == PlayerState.alive);
                    String detectiveState = detectiveAlive ? "Alive" : droppedBow != null ? "Bow dropped" : "Dead";
                    for (MMPlayer mmPlayer : playerList) {
                        setScoreboard(mmPlayer, playersLeft, mmTimer.toString(), detectiveState, zone.getMapName());
                    }
                    // Tick the gold
                    tickGold();
                } else refreshQueue();
            }
        };

        // Run immediately, then every 100 ticks (5 seconds)
        ticker.runTaskTimer(MurderMystery.getInstance(), 0L, 20L);
    }

    public void stopTicker() {
        if (ticker != null) {
            ticker.cancel();
            ticker = null;
        }
    }

    public void refreshQueue() {
        if (playerList.size() < minPlayerCount) {
            for (MMPlayer mmPlayer : playerList) {
                setQueueScoreboard(mmPlayer, playerList.size(), "Waiting for players", zone.getMapName());
                return;
            }
        } else if (mmTimer.seconds <= 0) {
            isQueuing = false;
            startGame();
        }
        for (MMPlayer mmPlayer : playerList) {
            setQueueScoreboard(mmPlayer, playerList.size(), mmTimer.toString(), zone.getMapName());
        }
        mmTimer.tick();
    }

    /// Scoreboards
    public static void setScoreboard(MMPlayer p, int playerLeft, String timeLeft, String detectiveState, String mapName) {
        ScoreboardManager manager = Bukkit.getScoreboardManager();
        if (manager == null) {
            return;
        }

        Scoreboard board = manager.getNewScoreboard();
        Objective objective = board.registerNewObjective(
                "serverInfo",
                "dummy",
                ChatColor.GOLD + "Murder mystery game"
        );
        objective.setDisplaySlot(DisplaySlot.SIDEBAR);

        String state;
        if (p.getPlayerState() == PlayerState.alive) {
            state = p.getPlayerType().toString();
        } else {
            state = p.getPlayerState().toString();
        }
        Score roleLine = objective.getScore(ChatColor.YELLOW + "Role:  " + ChatColor.GREEN + state);
        roleLine.setScore(2);
        Score innocentsLeft = objective.getScore(ChatColor.YELLOW + "Innocents left: " + ChatColor.GREEN + playerLeft);
        innocentsLeft.setScore(1);
        Score timeLeftLine = objective.getScore(ChatColor.YELLOW + "Time left: " + ChatColor.GREEN + timeLeft);
        timeLeftLine.setScore(1);
        Score detectiveLine = objective.getScore(ChatColor.YELLOW + "Detective: " + ChatColor.GREEN + detectiveState);
        detectiveLine.setScore(1);
        Score mapLine = objective.getScore(ChatColor.YELLOW + "Map: " + ChatColor.GREEN + mapName);
        detectiveLine.setScore(1);

        p.getPlayer().setScoreboard(board);
    }

    public static void setQueueScoreboard(MMPlayer p, int queuedPlayers, String timeLeft, String mapName) {
        ScoreboardManager manager = Bukkit.getScoreboardManager();
        if (manager == null) {
            return;
        }

        Scoreboard board = manager.getNewScoreboard();
        Objective objective = board.registerNewObjective(
                "serverInfo",
                "dummy",
                ChatColor.GOLD + "Murder mystery game"
        );
        objective.setDisplaySlot(DisplaySlot.SIDEBAR);

        Score innocentsLeft = objective.getScore(ChatColor.YELLOW + "Players: " + ChatColor.GREEN + queuedPlayers);
        innocentsLeft.setScore(1);
        Score timeLeftLine = objective.getScore(ChatColor.YELLOW + "Game starts in: " + ChatColor.GREEN + timeLeft);
        timeLeftLine.setScore(1);
        Score mapLine = objective.getScore(ChatColor.YELLOW + "Map: " + ChatColor.GREEN + mapName);
        mapLine.setScore(1);

        p.getPlayer().setScoreboard(board);
    }

    /// Gold
    public void removeGoldFromDropped(Item item) {
        if (goldItem.contains(item)) goldItem.remove(item);
    }

    private void tickGold() {
        if (++goldTickCounter < 6) return;
        goldTickCounter = 0;

        goldItem.removeIf(item -> !item.isValid());
        int goldOnGround = goldItem.stream()
                .mapToInt(item -> item.getItemStack().getAmount())
                .sum();
        int limit = Math.min(playerList.size() * 2, playerList.size() * 4);

        if (goldOnGround < limit) {
            spawnAGold();
        }
    }

    public void spawnAGold() {
        int x = playerList.size() / 2;
        int y = playerList.size();
        int amountSpawn = (int) (Math.random() * (y - x + 1)) + x;
        Bukkit.getScheduler().runTask(MurderMystery.getInstance(), () -> {
            for (int i = 0; i < amountSpawn; i++) {
                Location spawnLoc = getRandomValidLocation(zone.getAllGoldLoc());
                World world = spawnLoc.getWorld();

                if (world == null) {
                    return;
                }

                ItemStack itemStack = new ItemStack(Material.GOLD_INGOT, 1);

                Item droppedItem = world.dropItemNaturally(
                        spawnLoc,
                        itemStack
                );

                droppedItem.setPickupDelay(20);
                goldItem.add(droppedItem);
            }
        });

    }

    ///  Item Displays
    public ItemDisplay spawnDetectiveBow(Location corpseLocation, UUID playerId) {
        Location bowLocation = corpseLocation.clone().add(0, 1, 0);

        return bowLocation.getWorld().spawn(
                bowLocation,
                ItemDisplay.class,
                bow -> {
                    bow.setItemStack(new ItemStack(Material.BOW));
                    bow.getPersistentDataContainer().set(
                            MurderMystery.CREATOR_KEY,
                            PersistentDataType.STRING,
                            playerId.toString()
                    );
                    bow.getPersistentDataContainer().set(
                            MurderMystery.DETECTIVE_BOW_KEY, PersistentDataType.BYTE, (byte) 1
                    );
                    animateBow(bow);
                    bow.setGravity(false);
                    bow.setInvulnerable(true);
                    bow.setPersistent(false);

                    // Keep its orientation fixed
                    bow.setBillboard(Display.Billboard.FIXED);
                }
        );
    }

    public void animateBow(ItemDisplay bow) {
        Bukkit.getScheduler().runTaskTimer(
                MurderMystery.getInstance(),
                task -> {
                    if (!bow.isValid()) {
                        task.cancel();
                        return;
                    }

                    bow.setTransformation(
                            new Transformation(
                                    new Vector3f(0, 0, 0),
                                    new AxisAngle4f(
                                            (float) Math.toRadians(
                                                    (System.currentTimeMillis() / 20) % 360
                                            ),
                                            0, 1, 0
                                    ),
                                    new Vector3f(1f, 1f, 1f),
                                    new AxisAngle4f()
                            )
                    );
                },
                0L,
                1L
        );
    }

    public void handleSwordThrow(PlayerInteractEvent e) {
        Player player = e.getPlayer();
        ItemStack item = e.getItem();
        if (!isPlayerCanThrow(player) || throwRecharge.isRecharging(player.getUniqueId())
                || item == null || item.getType() != Material.STONE_SWORD) return;
        throwItem(player, item);
        throwRecharge.start(player, 1);
    }

    private void throwItem(Player player, ItemStack item) {
        ItemStack throwItem = item.clone();
        throwItem.setAmount(1);

        Location start = player.getEyeLocation();
        Vector direction = start.getDirection().normalize();

        ItemDisplay sword = player.getWorld().spawn(
                start,
                ItemDisplay.class
        );

        sword.getPersistentDataContainer().set(
                MurderMystery.CREATOR_KEY,
                PersistentDataType.STRING,
                player.getUniqueId().toString()
        );
        sword.setItemStack(throwItem);
        sword.setItemDisplayTransform(
                ItemDisplay.ItemDisplayTransform.FIXED
        );

        sword.setTransformation(new Transformation(
                new Vector3f(),
                new Quaternionf().rotationAxis((float) Math.toRadians(135), 90f, 50f, 90f),
                new Vector3f(1, 1, 1),
                new Quaternionf()
        ));
        sword.setTeleportDuration(1);
        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                if (!sword.isValid() || ticks++ >= 100) {
                    sword.remove();
                    cancel();
                    return;
                }

                sword.teleport(
                        sword.getLocation().add(
                                direction.clone().multiply(1)
                        )
                );
            }
        }.runTaskTimer(MurderMystery.getInstance(), 0L, 1L);
    }

    public void createDetectiveBow(Location loc, UUID playerId) {
        droppedBow = spawnDetectiveBow(loc, playerId);
    }

    private void removeDetectiveBow() {
        if (droppedBow != null) {
            droppedBow.remove();
            droppedBow = null;
        }
    }
}
