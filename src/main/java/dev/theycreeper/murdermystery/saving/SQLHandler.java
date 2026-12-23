package dev.theycreeper.murdermystery.saving;

import dev.theycreeper.murdermystery.MurderMystery;
import dev.theycreeper.murdermystery.model.MurderMysteryZone;
import dev.theycreeper.murdermystery.model.Pair;
import dev.theycreeper.murdermystery.utils.ConfigHandler;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.io.IOException;
import java.sql.*;
import java.util.*;
import java.util.logging.Logger;

public class SQLHandler {

    private Connection connection;
    private final Logger logger;

    private SQLHandler() {
        this(null, MurderMystery.getInstance().getLogger());
    }

    SQLHandler(Connection connection, Logger logger) {
        this.connection = connection;
        this.logger = logger;
    }

    private static SQLHandler instance;

    public static SQLHandler getInstance() {
        if (instance == null) instance = new SQLHandler();
        return instance;
    }

    public void init() {
        try (Statement statement = getConnection().createStatement()) {

            boolean mysql = ConfigHandler.getInstance().isUsingMysql();

            String autoIncrement = mysql ? "INT AUTO_INCREMENT PRIMARY KEY" : "INTEGER PRIMARY KEY AUTOINCREMENT";

            String real = mysql ? "DOUBLE" : "REAL";

            String engine = mysql ? " ENGINE=InnoDB" : "";

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS player (
                        uuid VARCHAR(36) NOT NULL PRIMARY KEY,
                        realname TEXT,
                        gamemode TEXT
                    )""" + engine);

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS location (
                        id %s,
                        x %s NOT NULL,
                        y %s NOT NULL,
                        z %s NOT NULL,
                        world TEXT,
                        yaw %s NOT NULL DEFAULT 0,
                        pitch %s NOT NULL DEFAULT 0
                    )""".formatted(autoIncrement, real, real, real, real, real) + engine);

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS mm_map (
                        id %s,
                        name TEXT NOT NULL
                    )""".formatted(autoIncrement) + engine);

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS inventory_item (
                        id %s,
                        uuid VARCHAR(36) NOT NULL,
                        slot INTEGER NOT NULL,
                        material TEXT NOT NULL,
                        amount INTEGER NOT NULL DEFAULT 1,
                        item_data BLOB NOT NULL,
                        FOREIGN KEY(uuid) REFERENCES player(uuid)
                    )""".formatted(autoIncrement) + engine);

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS player_location (
                        uuid VARCHAR(36) NOT NULL PRIMARY KEY,
                        world TEXT NOT NULL,
                        x %s NOT NULL,
                        y %s NOT NULL,
                        z %s NOT NULL,
                        yaw %s NOT NULL,
                        pitch %s NOT NULL
                    )""".formatted(real, real, real, real, real) + engine);

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS map_gold (
                        id %s,
                        corner1 INTEGER NOT NULL,
                        corner2 INTEGER NOT NULL,
                        map_id INTEGER,
                        FOREIGN KEY(corner1) REFERENCES location(id),
                        FOREIGN KEY(corner2) REFERENCES location(id),
                        FOREIGN KEY(map_id) REFERENCES mm_map(id)
                    )""".formatted(autoIncrement) + engine);

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS map_zone (
                        id %s,
                        corner1 INTEGER NOT NULL,
                        corner2 INTEGER NOT NULL,
                        spawn_point_id INTEGER NOT NULL,
                        map_id INTEGER,
                        FOREIGN KEY(corner1) REFERENCES location(id),
                        FOREIGN KEY(corner2) REFERENCES location(id),
                        FOREIGN KEY(spawn_point_id) REFERENCES location(id),
                        FOREIGN KEY(map_id) REFERENCES mm_map(id)
                    )""".formatted(autoIncrement) + engine);

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS mm_offlimit (
                        id %s,
                        map_id INTEGER NOT NULL,
                        coordinate_id INTEGER NOT NULL,
                        FOREIGN KEY(coordinate_id) REFERENCES location(id),
                        FOREIGN KEY(map_id) REFERENCES mm_map(id)
                    )""".formatted(autoIncrement) + engine);

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS map_scheme (
                        id %s,
                        dest_corner_1 INTEGER NOT NULL,
                        dest_corner_2 INTEGER NOT NULL,
                        map_id INTEGER NOT NULL,
                        schematic LONGBLOB NOT NULL,
                        FOREIGN KEY(dest_corner_1) REFERENCES location(id),
                        FOREIGN KEY(dest_corner_2) REFERENCES location(id),
                        FOREIGN KEY(map_id) REFERENCES mm_map(id)
                    )""".formatted(autoIncrement) + engine);

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS pending_game (
                        id %s,
                        map_name TEXT NOT NULL,
                        created_at BIGINT NOT NULL
                    )""".formatted(autoIncrement) + engine);

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS pending_game_player (
                        game_id INTEGER NOT NULL,
                        uuid VARCHAR(36) NOT NULL,
                        PRIMARY KEY(game_id, uuid)
                    )""" + engine);

            migrateMapScheme(getConnection(), mysql);

            // Create index if it doesn't already exist
            boolean indexExists = false;

            try (ResultSet indexes = statement.getConnection().getMetaData().getIndexInfo(null, null, "inventory_item", false, false)) {

                while (indexes.next()) {
                    if ("idx_items_owner_type".equalsIgnoreCase(indexes.getString("INDEX_NAME"))) {
                        indexExists = true;
                        break;
                    }
                }
            }

            if (!indexExists) {
                statement.execute("""
                        CREATE INDEX idx_items_owner_type
                        ON inventory_item (uuid)""");
            }

            addColumnIfMissing(statement, "location", "world", "TEXT");
            addColumnIfMissing(statement, "location", "yaw", "REAL NOT NULL DEFAULT 0");
            addColumnIfMissing(statement, "location", "pitch", "REAL NOT NULL DEFAULT 0");
            addColumnIfMissing(statement, "player", "gamemode", "TEXT");
            addColumnIfMissing(statement, "map_zone", "spawn_point_id", "INTEGER");
            statement.executeUpdate("UPDATE map_zone SET spawn_point_id = corner1 WHERE spawn_point_id IS NULL");
        } catch (SQLException e) {
            logger.severe("Failed to initialize the database: " + e.getMessage());
            throw new IllegalStateException("Failed to initialize the database", e);
        }
    }

    private void migrateMapScheme(Connection database, boolean mysql) throws SQLException {
        Set<String> columns = new HashSet<>();
        try (ResultSet rows = database.getMetaData().getColumns(database.getCatalog(), null, "map_scheme", null)) {
            while (rows.next()) columns.add(rows.getString("COLUMN_NAME").toLowerCase(Locale.ROOT));
        }
        List<String> obsolete = List.of("origin_corner_1", "origin_corner_2").stream()
                .filter(columns::contains).toList();
        if (obsolete.isEmpty()) return;

        if (mysql) {
            Set<String> constraints = new LinkedHashSet<>();
            try (ResultSet keys = database.getMetaData().getImportedKeys(database.getCatalog(), null, "map_scheme")) {
                while (keys.next()) {
                    if (obsolete.contains(keys.getString("FKCOLUMN_NAME").toLowerCase(Locale.ROOT))) {
                        String name = keys.getString("FK_NAME");
                        if (name == null) throw new SQLException("Unnamed map_scheme foreign key");
                        constraints.add(name);
                    }
                }
            }
            List<String> changes = new ArrayList<>();
            for (String name : constraints) changes.add("DROP FOREIGN KEY `" + name.replace("`", "``") + "`");
            for (String name : obsolete) changes.add("DROP COLUMN `" + name + "`");
            try (Statement statement = database.createStatement()) {
                statement.execute("ALTER TABLE map_scheme " + String.join(", ", changes));
            }
            return;
        }

        Set<String> expected = Set.of("id", "map_id", "dest_corner_1", "dest_corner_2", "schematic",
                "origin_corner_1", "origin_corner_2");
        if (!expected.containsAll(columns)) {
            throw new SQLException("Cannot migrate map_scheme with additional columns");
        }
        try (Statement statement = database.createStatement();
             ResultSet objects = statement.executeQuery("""
                     SELECT name FROM sqlite_master
                     WHERE tbl_name = 'map_scheme' AND type IN ('index', 'trigger')""")) {
            if (objects.next()) throw new SQLException("Cannot migrate map_scheme with custom indexes or triggers");
        }
        inTransaction(database, () -> {
            Long sequence = null;
            try (Statement statement = database.createStatement();
                 ResultSet row = statement.executeQuery("SELECT seq FROM sqlite_sequence WHERE name = 'map_scheme'")) {
                if (row.next()) sequence = row.getLong(1);
            }
            try (Statement statement = database.createStatement()) {
                statement.execute("""
                        CREATE TABLE map_scheme_migration (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            dest_corner_1 INTEGER NOT NULL,
                            dest_corner_2 INTEGER NOT NULL,
                            map_id INTEGER NOT NULL,
                            schematic LONGBLOB NOT NULL,
                            FOREIGN KEY(dest_corner_1) REFERENCES location(id),
                            FOREIGN KEY(dest_corner_2) REFERENCES location(id),
                            FOREIGN KEY(map_id) REFERENCES mm_map(id)
                        )""");
                statement.execute("""
                        INSERT INTO map_scheme_migration (id, dest_corner_1, dest_corner_2, map_id, schematic)
                        SELECT id, dest_corner_1, dest_corner_2, map_id, schematic FROM map_scheme""");
                statement.execute("DROP TABLE map_scheme");
                statement.execute("ALTER TABLE map_scheme_migration RENAME TO map_scheme");
            }
            if (sequence != null) {
                try (PreparedStatement update = database.prepareStatement(
                        "UPDATE sqlite_sequence SET seq = MAX(seq, ?) WHERE name = 'map_scheme'")) {
                    update.setLong(1, sequence);
                    if (update.executeUpdate() == 0) {
                        try (PreparedStatement insert = database.prepareStatement(
                                "INSERT INTO sqlite_sequence (name, seq) VALUES ('map_scheme', ?)")) {
                            insert.setLong(1, sequence);
                            insert.executeUpdate();
                        }
                    }
                }
            }
        });
    }

    private void addColumnIfMissing(Statement statement, String table, String name, String definition) throws SQLException {
        Connection database = statement.getConnection();
        try (ResultSet columns = database.getMetaData().getColumns(database.getCatalog(), null, table, null)) {
            while (columns.next()) {
                if (name.equalsIgnoreCase(columns.getString("COLUMN_NAME"))) return;
            }
        }
        statement.execute("ALTER TABLE " + table + " ADD COLUMN " + name + " " + definition);
    }

    public record PendingGame(long id, String mapName, Set<UUID> players, long createdAt) {
    }

    /**
     * Records a game the origin server is sending players to; replaces any earlier pending entry for those players.
     */
    public synchronized long createPendingGame(String mapName, Collection<UUID> players) {
        try {
            Connection database = getConnection();
            boolean autoCommit = database.getAutoCommit();
            database.setAutoCommit(false);
            try {
                for (UUID uuid : players) deletePendingGamesFor(database, uuid);
                long id;
                try (PreparedStatement insert = database.prepareStatement(
                        "INSERT INTO pending_game (map_name, created_at) VALUES (?, ?)", Statement.RETURN_GENERATED_KEYS)) {
                    insert.setString(1, mapName);
                    insert.setLong(2, System.currentTimeMillis());
                    insert.executeUpdate();
                    try (ResultSet keys = insert.getGeneratedKeys()) {
                        if (!keys.next()) throw new SQLException("No generated pending game id");
                        id = keys.getLong(1);
                    }
                }
                try (PreparedStatement insert = database.prepareStatement(
                        "INSERT INTO pending_game_player (game_id, uuid) VALUES (?, ?)")) {
                    for (UUID uuid : players) {
                        insert.setLong(1, id);
                        insert.setString(2, uuid.toString());
                        insert.addBatch();
                    }
                    insert.executeBatch();
                }
                database.commit();
                return id;
            } catch (SQLException | RuntimeException e) {
                database.rollback();
                throw e;
            } finally {
                database.setAutoCommit(autoCommit);
            }
        } catch (SQLException e) {
            logger.severe("Failed to store pending game: " + e.getMessage());
            throw new IllegalStateException("Failed to store pending game", e);
        }
    }

    private void deletePendingGamesFor(Connection database, UUID uuid) throws SQLException {
        try (PreparedStatement delete = database.prepareStatement(
                "DELETE FROM pending_game_player WHERE game_id IN (SELECT game_id FROM (SELECT game_id FROM pending_game_player WHERE uuid = ?) AS old)")) {
            delete.setString(1, uuid.toString());
            delete.executeUpdate();
        }
        try (Statement cleanup = database.createStatement()) {
            cleanup.executeUpdate("DELETE FROM pending_game WHERE id NOT IN (SELECT game_id FROM pending_game_player)");
        }
    }

    public synchronized PendingGame findPendingGame(UUID player, long notBefore) {
        try {
            Connection database = getConnection();
            long id;
            String mapName;
            long createdAt;
            try (PreparedStatement query = database.prepareStatement("""
                    SELECT g.id, g.map_name, g.created_at FROM pending_game g
                    JOIN pending_game_player p ON p.game_id = g.id
                    WHERE p.uuid = ? AND g.created_at >= ? ORDER BY g.id DESC""")) {
                query.setString(1, player.toString());
                query.setLong(2, notBefore);
                try (ResultSet row = query.executeQuery()) {
                    if (!row.next()) return null;
                    id = row.getLong("id");
                    mapName = row.getString("map_name");
                    createdAt = row.getLong("created_at");
                }
            }
            Set<UUID> players = new LinkedHashSet<>();
            try (PreparedStatement query = database.prepareStatement(
                    "SELECT uuid FROM pending_game_player WHERE game_id = ?")) {
                query.setLong(1, id);
                try (ResultSet row = query.executeQuery()) {
                    while (row.next()) players.add(UUID.fromString(row.getString("uuid")));
                }
            }
            return new PendingGame(id, mapName, players, createdAt);
        } catch (SQLException e) {
            logger.severe("Failed to read pending game: " + e.getMessage());
            throw new IllegalStateException("Failed to read pending game", e);
        }
    }

    public synchronized void deletePendingGame(long id) {
        try {
            Connection database = getConnection();
            try (PreparedStatement delete = database.prepareStatement("DELETE FROM pending_game_player WHERE game_id = ?")) {
                delete.setLong(1, id);
                delete.executeUpdate();
            }
            try (PreparedStatement delete = database.prepareStatement("DELETE FROM pending_game WHERE id = ?")) {
                delete.setLong(1, id);
                delete.executeUpdate();
            }
        } catch (SQLException e) {
            logger.severe("Failed to delete pending game: " + e.getMessage());
            throw new IllegalStateException("Failed to delete pending game", e);
        }
    }

    public List<String> getMurderMysteryZones() {
        List<String> names = new ArrayList<>();
        try (Statement statement = getConnection().createStatement(); ResultSet rows = statement.executeQuery("SELECT name FROM mm_map ORDER BY name")) {
            while (rows.next()) names.add(rows.getString("name"));
            return names;
        } catch (SQLException e) {
            logger.severe("Failed to list maps: " + e.getMessage());
            throw new IllegalStateException("Failed to list maps", e);
        }
    }

    public MurderMysteryZone getZone(String name) {
        return getZone(name, null);
    }

    public MurderMysteryZone getZone(String name, World copiedWorld) {
        try {
            Connection database = getConnection();
            try (PreparedStatement statement = database.prepareStatement("SELECT id FROM mm_map WHERE name = ?")) {
                statement.setString(1, name);
                try (ResultSet rows = statement.executeQuery()) {
                    if (!rows.next()) return null;
                    long mapId = rows.getLong("id");
                    if (rows.next()) throw new IllegalStateException("Multiple maps named " + name);
                    MurderMysteryZone zone = new MurderMysteryZone();
                    zone.setMapName(name);
                    boolean destination = copiedWorld == null
                            && "destination".equals(ConfigHandler.getInstance().getServerType());
                    List<Pair<Location, Location>> corners = getLocationPairs(database, "map_zone", mapId, null,
                            !destination && copiedWorld == null);
                    if (corners.size() != 1) {
                        throw new IllegalStateException("Map " + name + " must have exactly one zone");
                    }
                    Location first = corners.getFirst().getFirst();
                    Location second = corners.getFirst().getSecond();
                    double dx = 0;
                    double dy = 0;
                    double dz = 0;
                    World world = copiedWorld;
                    if (destination) {
                        world = Bukkit.getWorld("world");
                        if (world == null) throw new IllegalStateException("Destination world 'world' is not loaded");
                        Location paste = getDestinationAnchor(database, mapId);
                        dx = (double) paste.getBlockX() - Math.min(first.getBlockX(), second.getBlockX());
                        dy = (double) paste.getBlockY() - Math.min(first.getBlockY(), second.getBlockY());
                        dz = (double) paste.getBlockZ() - Math.min(first.getBlockZ(), second.getBlockZ());
                        first = new Location(world, first.x() + dx, first.y() + dy, first.z() + dz,
                                first.getYaw(), first.getPitch());
                        second = new Location(world, second.x() + dx, second.y() + dy, second.z() + dz,
                                second.getYaw(), second.getPitch());
                    } else if (copiedWorld != null) {
                        first.setWorld(copiedWorld);
                        second.setWorld(copiedWorld);
                    }
                    zone.setCorner1(first);
                    zone.setCorner2(second);
                    try (PreparedStatement spawn = database.prepareStatement("""
                            SELECT l.* FROM map_zone z LEFT JOIN location l ON l.id = z.spawn_point_id
                            WHERE z.map_id = ? ORDER BY z.id""")) {
                        spawn.setLong(1, mapId);
                        try (ResultSet location = spawn.executeQuery()) {
                            if (!location.next()) throw new IllegalStateException("Map " + name + " has no spawn point");
                            Location spawnPoint = destination || copiedWorld != null
                                    ? readCoordinates(location, "", copiedWorld)
                                    : readLocation(location, "");
                            if (destination) {
                                spawnPoint = new Location(world, spawnPoint.x() + dx, spawnPoint.y() + dy,
                                        spawnPoint.z() + dz, spawnPoint.getYaw(), spawnPoint.getPitch());
                            }
                            zone.setLobbySpawnPoint(spawnPoint);
                            if (location.next()) throw new IllegalStateException("Map " + name + " has multiple spawn points");
                        }
                    }
                    getLocationPairs(database, "map_gold", mapId, first, false).forEach(zone::addGoldLocation);
                    try (PreparedStatement offLimits = database.prepareStatement("""
                            SELECT l.* FROM mm_offlimit o LEFT JOIN location l ON l.id = o.coordinate_id
                            WHERE o.map_id = ? ORDER BY o.id""")) {
                        offLimits.setLong(1, mapId);
                        try (ResultSet locations = offLimits.executeQuery()) {
                            while (locations.next()) zone.addOffLimits(readRelativeLocation(locations, "", zone.getCorner1()));
                        }
                    }
                    return zone;
                }
            }
        } catch (SQLException e) {
            logger.severe("Failed to retrieve map " + name + ": " + e.getMessage());
            throw new IllegalStateException("Failed to retrieve map " + name, e);
        }
    }

    private List<Pair<Location, Location>> getLocationPairs(Connection database, String table, long mapId,
                                                             Location anchor, boolean resolveWorld) throws SQLException {
        List<Pair<Location, Location>> pairs = new ArrayList<>();
        String query = """
                SELECT a.world AS a_world, a.x AS a_x, a.y AS a_y, a.z AS a_z, a.yaw AS a_yaw, a.pitch AS a_pitch,
                       b.world AS b_world, b.x AS b_x, b.y AS b_y, b.z AS b_z, b.yaw AS b_yaw, b.pitch AS b_pitch
                FROM %s p LEFT JOIN location a ON a.id = p.corner1 LEFT JOIN location b ON b.id = p.corner2
                WHERE p.map_id = ? ORDER BY p.id""".formatted(table);
        try (PreparedStatement statement = database.prepareStatement(query)) {
            statement.setLong(1, mapId);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    if (anchor != null) {
                        pairs.add(new Pair<>(readRelativeLocation(rows, "a_", anchor), readRelativeLocation(rows, "b_", anchor)));
                    } else if (resolveWorld) {
                        pairs.add(new Pair<>(readLocation(rows, "a_"), readLocation(rows, "b_")));
                    } else {
                        pairs.add(new Pair<>(readCoordinates(rows, "a_", null), readCoordinates(rows, "b_", null)));
                    }
                }
            }
        }
        return pairs;
    }

    private Location getDestinationAnchor(Connection database, long mapId) throws SQLException {
        try (PreparedStatement statement = database.prepareStatement("""
                SELECT l.x, l.y, l.z, l.yaw, l.pitch FROM map_scheme m
                LEFT JOIN location l ON l.id = m.dest_corner_1 WHERE m.map_id = ? ORDER BY m.id""")) {
            statement.setLong(1, mapId);
            try (ResultSet row = statement.executeQuery()) {
                if (!row.next()) throw new IllegalStateException("No map scheme for map " + mapId);
                Location anchor = readCoordinates(row, "", null);
                if (row.next()) throw new IllegalStateException("Multiple regions for map " + mapId);
                return anchor;
            }
        }
    }

    private Location readCoordinates(ResultSet row, String prefix, World world) throws SQLException {
        if (row.getObject(prefix + "x") == null) throw new SQLException("Stored location is missing");
        return new Location(world, row.getDouble(prefix + "x"), row.getDouble(prefix + "y"),
                row.getDouble(prefix + "z"), row.getFloat(prefix + "yaw"), row.getFloat(prefix + "pitch"));
    }

    private Location readRelativeLocation(ResultSet row, String prefix, Location anchor) throws SQLException {
        if (row.getString(prefix + "world") != null) {
            throw new IllegalStateException("Stored gold or off-limits coordinates use the old absolute format");
        }
        Location offset = readCoordinates(row, prefix, anchor.getWorld());
        return offset.add(anchor.x(), anchor.y(), anchor.z());
    }

    private Location readLocation(ResultSet row, String prefix) throws SQLException {
        String worldId = row.getString(prefix + "world");
        if (worldId == null) throw new IllegalStateException("Stored location has no world");
        World world;
        try {
            world = Bukkit.getWorld(UUID.fromString(worldId));
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Stored location has invalid world UUID: " + worldId, e);
        }
        if (world == null) throw new IllegalStateException("World is not loaded: " + worldId);
        return readCoordinates(row, prefix, world);
    }

    public void storeZone(MurderMysteryZone zone) {
        if (zone == null || zone.getMapName() == null || zone.getMapName().isBlank()) {
            throw new IllegalArgumentException("Map must have a name");
        }
        validateLocation(zone.getCorner1());
        validateLocation(zone.getCorner2());
        validateOrigin(zone.getCorner1(), zone.getCorner2());
        Location spawnPoint = zone.getLobbySpawnPoint() == null ? zone.getCorner1() : zone.getLobbySpawnPoint();
        validateLocation(spawnPoint);
        spawnPoint.checkFinite();
        for (Pair<Location, Location> gold : zone.getAllGoldLoc()) {
            if (gold == null) throw new IllegalArgumentException("Gold area must have two corners");
            validateMapMember(zone, gold.getFirst(), "Gold area");
            validateMapMember(zone, gold.getSecond(), "Gold area");
        }
        for (Location location : zone.getOffLimits()) validateMapMember(zone, location, "Off-limits block");

        String name = zone.getMapName();
        try {
            Connection database = getConnection();
            inTransaction(database, () -> {
                Long mapId = null;
                try (PreparedStatement find = database.prepareStatement("SELECT id FROM mm_map WHERE name = ?")) {
                    find.setString(1, name);
                    try (ResultSet rows = find.executeQuery()) {
                        if (rows.next()) {
                            mapId = rows.getLong(1);
                            if (rows.next()) throw new IllegalStateException("Multiple maps named " + name);
                        }
                    }
                }
                if (mapId == null) {
                    try (PreparedStatement insert = database.prepareStatement("INSERT INTO mm_map (name) VALUES (?)")) {
                        insert.setString(1, name);
                        insert.executeUpdate();
                    }
                    mapId = lastInsertId(database);
                }
                List<Long> oldZone = new ArrayList<>();
                List<Pair<Long, Long>> oldGold = new ArrayList<>();
                List<Long> oldOffLimits = new ArrayList<>();
                try (PreparedStatement select = database.prepareStatement(
                        "SELECT corner1, corner2, spawn_point_id FROM map_zone WHERE map_id = ? ORDER BY id")) {
                    select.setLong(1, mapId);
                    try (ResultSet rows = select.executeQuery()) {
                        if (rows.next()) {
                            oldZone.add(rows.getLong(1));
                            oldZone.add(rows.getLong(2));
                            oldZone.add(rows.getLong(3));
                            if (rows.next()) throw new IllegalStateException("Multiple zones for map " + name);
                        }
                    }
                }
                try (PreparedStatement select = database.prepareStatement(
                        "SELECT corner1, corner2 FROM map_gold WHERE map_id = ? ORDER BY id")) {
                    select.setLong(1, mapId);
                    try (ResultSet rows = select.executeQuery()) {
                        while (rows.next()) oldGold.add(new Pair<>(rows.getLong(1), rows.getLong(2)));
                    }
                }
                try (PreparedStatement select = database.prepareStatement(
                        "SELECT coordinate_id FROM mm_offlimit WHERE map_id = ? ORDER BY id")) {
                    select.setLong(1, mapId);
                    try (ResultSet rows = select.executeQuery()) {
                        while (rows.next()) oldOffLimits.add(rows.getLong(1));
                    }
                }
                Set<Long> oldLocations = new HashSet<>(oldZone);
                for (Pair<Long, Long> pair : oldGold) {
                    oldLocations.add(pair.getFirst());
                    oldLocations.add(pair.getSecond());
                }
                oldLocations.addAll(oldOffLimits);
                for (String table : List.of("map_zone", "map_gold", "mm_offlimit")) {
                    try (PreparedStatement delete = database.prepareStatement("DELETE FROM " + table + " WHERE map_id = ?")) {
                        delete.setLong(1, mapId);
                        delete.executeUpdate();
                    }
                }
                Set<Long> reusable = new HashSet<>(oldLocations);
                if (!reusable.isEmpty()) {
                    try (Statement references = database.createStatement(); ResultSet rows = references.executeQuery("""
                            SELECT corner1 FROM map_zone UNION SELECT corner2 FROM map_zone
                            UNION SELECT spawn_point_id FROM map_zone
                            UNION SELECT corner1 FROM map_gold UNION SELECT corner2 FROM map_gold
                            UNION SELECT coordinate_id FROM mm_offlimit
                            UNION SELECT dest_corner_1 FROM map_scheme UNION SELECT dest_corner_2 FROM map_scheme""")) {
                        while (rows.next()) reusable.remove(rows.getLong(1));
                    }
                }
                long corner1Id = reuseLocation(database, zone.getCorner1(), oldZone.isEmpty() ? null : oldZone.get(0), reusable);
                long corner2Id = reuseLocation(database, zone.getCorner2(), oldZone.isEmpty() ? null : oldZone.get(1), reusable);
                long spawnPointId = zone.getLobbySpawnPoint() == null
                        ? corner1Id
                        : reuseLocation(database, spawnPoint, oldZone.isEmpty() ? null : oldZone.get(2), reusable);
                try (PreparedStatement insert = database.prepareStatement("""
                        INSERT INTO map_zone (map_id, corner1, corner2, spawn_point_id) VALUES (?, ?, ?, ?)""")) {
                    insert.setLong(1, mapId);
                    insert.setLong(2, corner1Id);
                    insert.setLong(3, corner2Id);
                    insert.setLong(4, spawnPointId);
                    insert.executeUpdate();
                }
                for (int i = 0; i < zone.getAllGoldLoc().size(); i++) {
                    Pair<Location, Location> gold = zone.getAllGoldLoc().get(i);
                    Pair<Long, Long> old = i < oldGold.size() ? oldGold.get(i) : null;
                    long firstId = reuseLocation(database, zone.getRelativeLocation(gold.getFirst()),
                            old == null ? null : old.getFirst(), reusable);
                    long secondId = reuseLocation(database, zone.getRelativeLocation(gold.getSecond()),
                            old == null ? null : old.getSecond(), reusable);
                    try (PreparedStatement insert = database.prepareStatement(
                            "INSERT INTO map_gold (map_id, corner1, corner2) VALUES (?, ?, ?)")) {
                        insert.setLong(1, mapId);
                        insert.setLong(2, firstId);
                        insert.setLong(3, secondId);
                        insert.executeUpdate();
                    }
                }
                for (int i = 0; i < zone.getOffLimits().size(); i++) {
                    Location location = zone.getOffLimits().get(i);
                    long locationId = reuseLocation(database, zone.getRelativeLocation(location),
                            i < oldOffLimits.size() ? oldOffLimits.get(i) : null, reusable);
                    try (PreparedStatement insert = database.prepareStatement("INSERT INTO mm_offlimit (map_id, coordinate_id) VALUES (?, ?)")) {
                        insert.setLong(1, mapId);
                        insert.setLong(2, locationId);
                        insert.executeUpdate();
                    }
                }
                try (PreparedStatement cleanup = database.prepareStatement("DELETE FROM location WHERE id = ?")) {
                    for (long id : reusable) {
                        cleanup.setLong(1, id);
                        cleanup.addBatch();
                    }
                    cleanup.executeBatch();
                }
            });
        } catch (SQLException e) {
            logger.severe("Failed to store map " + name + ": " + e.getMessage());
            throw new IllegalStateException("Failed to store map " + name, e);
        }
    }

    private void validateLocation(Location location) {
        if (location == null || location.getWorld() == null) {
            throw new IllegalArgumentException("Each map location must have a loaded world");
        }
    }

    private void validateMapMember(MurderMysteryZone zone, Location location, String description) {
        validateLocation(location);
        location.checkFinite();
        if (!zone.containsLocation(location)) {
            throw new IllegalArgumentException(description + " must be inside the map zone");
        }
    }

    private long reuseLocation(Connection database, Location location, Long oldId, Set<Long> reusable) throws SQLException {
        if (oldId == null || !reusable.remove(oldId)) return insertLocation(database, location);
        try (PreparedStatement update = database.prepareStatement(
                "UPDATE location SET world = ?, x = ?, y = ?, z = ?, yaw = ?, pitch = ? WHERE id = ?")) {
            update.setString(1, location.getWorld() == null ? null : location.getWorld().getUID().toString());
            update.setDouble(2, location.getX());
            update.setDouble(3, location.getY());
            update.setDouble(4, location.getZ());
            update.setFloat(5, location.getYaw());
            update.setFloat(6, location.getPitch());
            update.setLong(7, oldId);
            update.executeUpdate();
        }
        return oldId;
    }

    private long insertLocation(Connection database, Location location) throws SQLException {
        try (PreparedStatement insert = database.prepareStatement("INSERT INTO location (world, x, y, z, yaw, pitch) VALUES (?, ?, ?, ?, ?, ?)")) {
            insert.setString(1, location.getWorld() == null ? null : location.getWorld().getUID().toString());
            insert.setDouble(2, location.getX());
            insert.setDouble(3, location.getY());
            insert.setDouble(4, location.getZ());
            insert.setFloat(5, location.getYaw());
            insert.setFloat(6, location.getPitch());
            insert.executeUpdate();
        }
        return lastInsertId(database);
    }

    private long lastInsertId(Connection database) throws SQLException {
        String query = ConfigHandler.getInstance().isUsingMysql() ? "SELECT LAST_INSERT_ID()" : "SELECT last_insert_rowid()";
        try (Statement statement = database.createStatement(); ResultSet row = statement.executeQuery(query)) {
            if (!row.next()) throw new SQLException("Failed to retrieve inserted row ID");
            return row.getLong(1);
        }
    }

    public GameMode getPlayerGamemode(UUID uuid) {
        String query = "SELECT gamemode FROM player WHERE uuid = ?";
        try (PreparedStatement statement = getConnection().prepareStatement(query)) {
            statement.setString(1, uuid.toString());
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    String gamemode = resultSet.getString("gamemode");
                    if (gamemode != null) return GameMode.valueOf(gamemode);
                }
            }
        } catch (SQLException e) {
            logger.severe("Failed to retrieve gamemode for " + uuid + ": " + e.getMessage());
            throw new IllegalStateException("Failed to retrieve gamemode for " + uuid, e);
        }
        throw new IllegalStateException("No stored gamemode for " + uuid);
    }

    public void setPlayerLocation(UUID uuid, Location location) {
        Objects.requireNonNull(uuid, "Player UUID must not be null");
        validatePlayerLocation(location);
        try {
            setPlayerLocation(getConnection(), uuid, location);
        } catch (SQLException e) {
            logger.severe("Failed to store location for " + uuid + ": " + e.getMessage());
            throw new IllegalStateException("Failed to store location for " + uuid, e);
        }
    }

    public Location getPlayerLocation(UUID uuid) {
        Objects.requireNonNull(uuid, "Player UUID must not be null");
        try (PreparedStatement statement = getConnection().prepareStatement("SELECT world, x, y, z, yaw, pitch FROM player_location WHERE uuid = ?")) {
            statement.setString(1, uuid.toString());
            try (ResultSet row = statement.executeQuery()) {
                if (row.next()) return readLocation(row, "");
            }
        } catch (SQLException e) {
            logger.severe("Failed to retrieve location for " + uuid + ": " + e.getMessage());
            throw new IllegalStateException("Failed to retrieve location for " + uuid, e);
        }
        throw new IllegalStateException("No stored location for " + uuid);
    }

    private void validatePlayerLocation(Location location) {
        if (location == null || location.getWorld() == null) {
            throw new IllegalArgumentException("Player location must have a loaded world");
        }
        location.checkFinite();
    }

    private void setPlayerLocation(Connection database, UUID uuid, Location location) throws SQLException {
        String sql = ConfigHandler.getInstance().isUsingMysql() ?
                "INSERT INTO player_location (uuid, world, x, y, z, yaw, pitch) VALUES (?, ?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE world = VALUES(world), x = VALUES(x), y = VALUES(y), z = VALUES(z), yaw = VALUES(yaw), pitch = VALUES(pitch)" :
                "INSERT INTO player_location (uuid, world, x, y, z, yaw, pitch) VALUES (?, ?, ?, ?, ?, ?, ?) ON CONFLICT(uuid) DO UPDATE SET world = excluded.world, x = excluded.x, y = excluded.y, z = excluded.z, yaw = excluded.yaw, pitch = excluded.pitch";
        try (PreparedStatement statement = database.prepareStatement(sql)) {
            statement.setString(1, uuid.toString());
            statement.setString(2, location.getWorld().getUID().toString());
            statement.setDouble(3, location.getX());
            statement.setDouble(4, location.getY());
            statement.setDouble(5, location.getZ());
            statement.setFloat(6, location.getYaw());
            statement.setFloat(7, location.getPitch());
            statement.executeUpdate();
        }
    }

    public Inventory getStoredInventory(UUID uuid) {
        Inventory inventory = Bukkit.createInventory(null, 45);
        String query = "SELECT slot, item_data FROM inventory_item WHERE uuid = ? ORDER BY slot";
        try (PreparedStatement statement = getConnection().prepareStatement(query)) {
            statement.setString(1, uuid.toString());
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    int slot = resultSet.getInt("slot");
                    if (slot < 0 || slot >= 41) {
                        throw new IllegalStateException("Stored inventory contains invalid slot " + slot);
                    }
                    inventory.setItem(slot, ItemStack.deserializeBytes(resultSet.getBytes("item_data")));
                }
            }
        } catch (SQLException e) {
            logger.severe("Failed to retrieve inventory for " + uuid + ": " + e.getMessage());
            throw new IllegalStateException("Failed to retrieve stored inventory for " + uuid, e);
        }
        return inventory;
    }

    public void storeInventory(Player player) {
        UUID uuid = player.getUniqueId();
        Location location = player.getLocation();
        validatePlayerLocation(location);
        Connection database;
        try {
            database = getConnection();
            boolean previousAutoCommit = database.getAutoCommit();
            try {
                database.setAutoCommit(false);
                String ensurePlayerSql = ConfigHandler.getInstance().isUsingMysql() ?
                        "INSERT INTO player (uuid, realname, gamemode) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE realname = VALUES(realname), gamemode = VALUES(gamemode)" :
                        "INSERT INTO player (uuid, realname, gamemode) VALUES (?, ?, ?) ON CONFLICT(uuid) DO UPDATE SET realname = excluded.realname, gamemode = excluded.gamemode";
                try (PreparedStatement ensurePlayer = database.prepareStatement(ensurePlayerSql); PreparedStatement deleteInventory = database.prepareStatement("DELETE FROM inventory_item WHERE uuid = ?"); PreparedStatement insertItem = database.prepareStatement("INSERT INTO inventory_item (uuid, slot, material, amount, item_data) VALUES (?, ?, ?, ?, ?)")) {
                    ensurePlayer.setString(1, uuid.toString());
                    ensurePlayer.setString(2, player.getName());
                    ensurePlayer.setString(3, player.getGameMode().name());
                    ensurePlayer.executeUpdate();
                    setPlayerLocation(database, uuid, location);

                    deleteInventory.setString(1, uuid.toString());
                    deleteInventory.executeUpdate();

                    for (int slot = 0; slot < player.getInventory().getSize(); slot++) {
                        ItemStack item = player.getInventory().getItem(slot);
                        if (item == null || item.isEmpty()) {
                            continue;
                        }

                        insertItem.setString(1, uuid.toString());
                        insertItem.setInt(2, slot);
                        insertItem.setString(3, item.getType().name());
                        insertItem.setInt(4, item.getAmount());
                        insertItem.setBytes(5, item.serializeAsBytes());
                        insertItem.addBatch();
                    }
                    insertItem.executeBatch();
                }
                database.commit();
            } catch (SQLException | RuntimeException e) {
                try {
                    database.rollback();
                } catch (SQLException rollbackError) {
                    e.addSuppressed(rollbackError);
                }
                throw e;
            } finally {
                database.setAutoCommit(previousAutoCommit);
            }
        } catch (SQLException e) {
            logger.severe("Failed to store inventory for " + uuid + ": " + e.getMessage());
            throw new IllegalStateException("Failed to store inventory for " + uuid, e);
        }
    }

    //region MapScheme
    public record MapRegion(long id, long mapId, Location destinationCorner1,
                            Location destinationCorner2, byte[] schematic) {
    }

    public synchronized void storeOrUpdateMapScheme(MurderMysteryZone zone) {
        try {
            Connection database = getConnection();
            inTransaction(database, () -> {
                storeZone(zone);
                storeMapScheme(zone.getMapName(), zone.getCorner1(), zone.getCorner2());
            });
        } catch (SQLException e) {
            logger.severe("Failed to store map and schematic: " + e.getMessage());
            throw new IllegalStateException("Failed to store map and schematic", e);
        }
    }

    /**
     * Replaces the schematic for a map_scheme row identified by its primary key.
     */
    public synchronized void updateMapSchemeSchematic(long schemeId, byte[] schematic) {
        Objects.requireNonNull(schematic, "Schematic must not be null");
        try {
            Connection database = getConnection();
            try (PreparedStatement update = database.prepareStatement(
                    "UPDATE map_scheme SET schematic = ? WHERE id = ?")) {
                update.setBytes(1, schematic);
                update.setLong(2, schemeId);
                if (update.executeUpdate() == 0) {
                    try (PreparedStatement find = database.prepareStatement(
                            "SELECT id FROM map_scheme WHERE id = ?")) {
                        find.setLong(1, schemeId);
                        try (ResultSet row = find.executeQuery()) {
                            if (!row.next()) throw new IllegalStateException("No map scheme with id " + schemeId);
                        }
                    }
                }
            }
        } catch (SQLException e) {
            logger.severe("Failed to update schematic for map scheme " + schemeId + ": " + e.getMessage());
            throw new IllegalStateException("Failed to update schematic for map scheme " + schemeId, e);
        }
    }

    /**
     * Creates or updates the region associated with an existing mm_map name.
     * Updating a region leaves its destination corners unchanged.
     */
    public synchronized void storeMapScheme(String mapName, Location corner1, Location corner2) {
        if (mapName == null || mapName.isBlank()) {
            throw new IllegalArgumentException("Map name must not be blank");
        }
        validateOrigin(corner1, corner2);
        try {
            Connection database = getConnection();
            inTransaction(database, () -> {
                long mapId = requireMapId(database, mapName);
                MapRegion existing = findMap(database, mapId);
                byte[] schematicBytes;
                try {
                    schematicBytes = WorldEditHelper.getRegionBytes(corner1, corner2, corner1.getWorld());
                } catch (IOException e) {
                    logger.severe("Failed to serialize schematic for map " + mapName + ": " + e.getMessage());
                    throw new IllegalStateException("Failed to serialize schematic for map " + mapName, e);
                }
                if (existing == null) {
                    double startX = nextDestinationX(database);
                    double minX = Math.min(corner1.x(), corner2.x());
                    long dest1 = insertLocation(database, destinationCorner(corner1, startX, minX));
                    long dest2 = insertLocation(database, destinationCorner(corner2, startX, minX));
                    try (PreparedStatement insert = database.prepareStatement("""
                            INSERT INTO map_scheme (map_id, dest_corner_1, dest_corner_2, schematic)
                            VALUES (?, ?, ?, ?)""")) {
                        insert.setLong(1, mapId);
                        insert.setLong(2, dest1);
                        insert.setLong(3, dest2);
                        insert.setBytes(4, schematicBytes);
                        insert.executeUpdate();
                    }
                } else {
                    updateMapSchemeSchematic(existing.id(), schematicBytes);
                }
            });
        } catch (SQLException e) {
            logger.severe("Failed to store map " + mapName + ": " + e.getMessage());
            throw new IllegalStateException("Failed to store map " + mapName, e);
        }
    }

    /**
     * Returns the region associated with an mm_map ID, or null if none has been stored.
     */
    public synchronized MapRegion getMapScheme(long mapId) {
        try {
            return findMap(getConnection(), mapId);
        } catch (SQLException e) {
            logger.severe("Failed to retrieve map " + mapId + ": " + e.getMessage());
            throw new IllegalStateException("Failed to retrieve map " + mapId, e);
        }
    }

    /**
     * Returns the region associated with an mm_map name, or null if none has been stored.
     */
    public synchronized MapRegion getMapScheme(String mapName) {
        if (mapName == null || mapName.isBlank()) {
            throw new IllegalArgumentException("Map name must not be blank");
        }
        try {
            Connection database = getConnection();
            OptionalLong mapId = findMapId(database, mapName);
            return mapId.isPresent() ? findMap(database, mapId.getAsLong()) : null;
        } catch (SQLException e) {
            logger.severe("Failed to retrieve map " + mapName + ": " + e.getMessage());
            throw new IllegalStateException("Failed to retrieve map " + mapName, e);
        }
    }
    /**
     * Returns every stored map region, ordered by scheme ID.
     */
    public synchronized List<MapRegion> getMapSchemes() {
        List<MapRegion> regions = new ArrayList<>();
        try (Statement statement = getConnection().createStatement();
             ResultSet rows = statement.executeQuery(MAP_REGION_QUERY + " ORDER BY m.id")) {
            while (rows.next()) {
                regions.add(readMapRegion(rows));
            }
            return regions;
        } catch (SQLException e) {
            logger.severe("Failed to retrieve map schemes: " + e.getMessage());
            throw new IllegalStateException("Failed to retrieve map schemes", e);
        }
    }

    private void validateOrigin(Location first, Location second) {
        Objects.requireNonNull(first, "First origin corner must not be null");
        Objects.requireNonNull(second, "Second origin corner must not be null");
        if (first.getWorld() == null || !first.getWorld().equals(second.getWorld())) {
            throw new IllegalArgumentException("Origin corners must have the same world");
        }
        for (Location location : List.of(first, second)) {
            if (!Double.isFinite(location.x()) || !Double.isFinite(location.y()) || !Double.isFinite(location.z())
                    || !Float.isFinite(location.getYaw()) || !Float.isFinite(location.getPitch())) {
                throw new IllegalArgumentException("Origin coordinates must be finite");
            }
        }
    }

    private Location destinationCorner(Location origin, double startX, double minX) {
        double x = startX + (Math.floor(origin.x()) - Math.floor(minX));
        if (!Double.isFinite(x)) throw new IllegalArgumentException("Destination X is not finite");
        return new Location(null, x, origin.y(), origin.z(), origin.getYaw(), origin.getPitch());
    }

    private double nextDestinationX(Connection database) throws SQLException {
        try (Statement statement = database.createStatement();
             ResultSet row = statement.executeQuery("""
                     SELECT MAX(x) FROM (
                         SELECT l.x FROM map_scheme m JOIN location l ON l.id = m.dest_corner_1
                         UNION ALL
                         SELECT l.x FROM map_scheme m JOIN location l ON l.id = m.dest_corner_2
                     ) destinations""")) {
            row.next();
            double highest = row.getDouble(1);
            return row.wasNull() ? 0 : highest + 500;
        }
    }


    private static final String MAP_REGION_QUERY = """
                SELECT m.id, m.map_id, m.schematic,
                    c.id AS c_id, d.id AS d_id,
                    c.world AS c_world, c.x AS c_x, c.y AS c_y, c.z AS c_z, c.yaw AS c_yaw, c.pitch AS c_pitch,
                    d.world AS d_world, d.x AS d_x, d.y AS d_y, d.z AS d_z, d.yaw AS d_yaw, d.pitch AS d_pitch
                FROM map_scheme m
                LEFT JOIN location c ON c.id = m.dest_corner_1
                LEFT JOIN location d ON d.id = m.dest_corner_2""";

    private MapRegion findMap(Connection database, long mapId) throws SQLException {
        try (PreparedStatement statement = database.prepareStatement(
                MAP_REGION_QUERY + " WHERE m.map_id = ? ORDER BY m.id")) {
            statement.setLong(1, mapId);
            try (ResultSet row = statement.executeQuery()) {
                if (!row.next()) return null;
                MapRegion region = readMapRegion(row);
                if (row.next()) throw new IllegalStateException("Multiple regions for map " + mapId);
                return region;
            }
        }
    }

    private MapRegion readMapRegion(ResultSet row) throws SQLException {
        for (String prefix : List.of("c_", "d_")) {
            if (row.getObject(prefix + "id") == null) {
                throw new SQLException("Map scheme " + row.getLong("id") + " references a missing location");
            }
        }
        return new MapRegion(row.getLong("id"), row.getLong("map_id"),
                readMapLocation(row, "c_"), readMapLocation(row, "d_"), row.getBytes("schematic"));
    }

    private Location readMapLocation(ResultSet row, String prefix) throws SQLException {
        String worldId = row.getString(prefix + "world");
        World world = null;
        if (worldId != null) {
            try {
                world = Bukkit.getWorld(UUID.fromString(worldId));
            } catch (IllegalArgumentException e) {
                world = Bukkit.getWorld(worldId);
            }
        }
        return new Location(world, row.getDouble(prefix + "x"),
                row.getDouble(prefix + "y"), row.getDouble(prefix + "z"),
                row.getFloat(prefix + "yaw"), row.getFloat(prefix + "pitch"));

    }

    private long requireMapId(Connection database, String mapName) throws SQLException {
        return findMapId(database, mapName)
                .orElseThrow(() -> new IllegalArgumentException("No mm_map named " + mapName));
    }

    private OptionalLong findMapId(Connection database, String mapName) throws SQLException {
        try (PreparedStatement statement = database.prepareStatement("SELECT id FROM mm_map WHERE name = ?")) {
            statement.setString(1, mapName);
            try (ResultSet row = statement.executeQuery()) {
                if (!row.next()) return OptionalLong.empty();
                long mapId = row.getLong(1);
                if (row.next()) throw new IllegalStateException("Multiple mm_maps named " + mapName);
                return OptionalLong.of(mapId);
            }
        }
    }

    private boolean isSqlite(Connection database) throws SQLException {
        return database.getMetaData().getDatabaseProductName().equalsIgnoreCase("SQLite");
    }

    @FunctionalInterface
    private interface SqlOperation {
        void run() throws SQLException;
    }

    private void inTransaction(Connection database, SqlOperation operation) throws SQLException {
        boolean autoCommit = database.getAutoCommit();
        Savepoint savepoint = null;
        if (autoCommit) {
            database.setAutoCommit(false);
        } else {
            savepoint = database.setSavepoint();
        }
        try {
            operation.run();
            if (autoCommit) database.commit();
            else database.releaseSavepoint(savepoint);
        } catch (SQLException | RuntimeException e) {
            try {
                if (autoCommit) database.rollback();
                else database.rollback(savepoint);
            } catch (SQLException rollbackError) {
                e.addSuppressed(rollbackError);
            }
            throw e;
        } finally {
            if (autoCommit) database.setAutoCommit(true);
        }
    }

    //endregion MapScheme

    private Connection getConnection() throws SQLException {
        if (connection == null || connection.isClosed() || !connection.isValid(2)) {
            connection = sqlOrSqlLite();
        }
        return connection;
    }

    private Connection sqlOrSqlLite() throws SQLException {
        if (ConfigHandler.getInstance().isUsingMysql()) {
            return DriverManager.getConnection("jdbc:mysql://" + ConfigHandler.getInstance().getIp() + "/" + ConfigHandler.getInstance().getName(), ConfigHandler.getInstance().getUsername(), ConfigHandler.getInstance().getPassword());
        } else {
            return DriverManager.getConnection("jdbc:sqlite:" + MurderMystery.getInstance().getDataFolder() + "/homes.db");
        }
    }
}
