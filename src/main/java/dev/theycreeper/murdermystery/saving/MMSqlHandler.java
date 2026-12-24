package dev.theycreeper.murdermystery.saving;

import dev.theycreeper.miniGameManager.MiniGameManager;
import dev.theycreeper.murdermystery.MurderMystery;
import dev.theycreeper.murdermystery.model.MurderMysteryZone;
import dev.theycreeper.murdermystery.model.Pair;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;

import java.sql.*;
import java.util.*;
import java.util.logging.Logger;

public class MMSqlHandler {

    private Connection connection;
    private final Logger logger;

    private MMSqlHandler() {
        this(null, MurderMystery.getInstance().getLogger());
    }

    MMSqlHandler(Connection connection, Logger logger) {
        this.connection = connection;
        this.logger = logger;
    }

    private static MMSqlHandler instance;

    public static MMSqlHandler getInstance() {
        if (instance == null) instance = new MMSqlHandler();
        return instance;
    }

    public void init() {
        try (Statement statement = getConnection().createStatement()) {

            boolean mysql = isMysql(statement.getConnection());

            String autoIncrement = mysql ? "INT AUTO_INCREMENT PRIMARY KEY" : "INTEGER PRIMARY KEY AUTOINCREMENT";

            String real = mysql ? "DOUBLE" : "REAL";

            String engine = mysql ? " ENGINE=InnoDB" : "";


            statement.execute("""
                    CREATE TABLE IF NOT EXISTS murdermystery_location (
                        id %s,
                        x %s NOT NULL,
                        y %s NOT NULL,
                        z %s NOT NULL,
                        world TEXT,
                        yaw %s NOT NULL DEFAULT 0,
                        pitch %s NOT NULL DEFAULT 0
                    )""".formatted(autoIncrement, real, real, real, real, real) + engine);

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS murdermystery_mm_map (
                        id %s,
                        name TEXT NOT NULL
                    )""".formatted(autoIncrement) + engine);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS murdermystery_map_gold (
                        id %s,
                        corner1 INTEGER NOT NULL,
                        corner2 INTEGER NOT NULL,
                        map_id INTEGER,
                        FOREIGN KEY(corner1) REFERENCES murdermystery_location(id),
                        FOREIGN KEY(corner2) REFERENCES murdermystery_location(id),
                        FOREIGN KEY(map_id) REFERENCES murdermystery_mm_map(id)
                    )""".formatted(autoIncrement) + engine);

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS murdermystery_map_zone (
                        id %s,
                        corner1 INTEGER NOT NULL,
                        corner2 INTEGER NOT NULL,
                        spawn_point_id INTEGER NOT NULL,
                        map_id INTEGER,
                        FOREIGN KEY(corner1) REFERENCES murdermystery_location(id),
                        FOREIGN KEY(corner2) REFERENCES murdermystery_location(id),
                        FOREIGN KEY(spawn_point_id) REFERENCES murdermystery_location(id),
                        FOREIGN KEY(map_id) REFERENCES murdermystery_mm_map(id)
                    )""".formatted(autoIncrement) + engine);

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS murdermystery_mm_offlimit (
                        id %s,
                        map_id INTEGER NOT NULL,
                        coordinate_id INTEGER NOT NULL,
                        FOREIGN KEY(coordinate_id) REFERENCES murdermystery_location(id),
                        FOREIGN KEY(map_id) REFERENCES murdermystery_mm_map(id)
                    )""".formatted(autoIncrement) + engine);

            // Create index if it doesn't already exist
            boolean indexExists = false;

            try (ResultSet indexes = statement.getConnection().getMetaData().getIndexInfo(null, null, "mgm_inventory_item", false, false)) {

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
                        ON mgm_inventory_item (uuid)""");
            }

            addColumnIfMissing(statement, "murdermystery_location", "world", "TEXT");
            addColumnIfMissing(statement, "murdermystery_location", "yaw", "REAL NOT NULL DEFAULT 0");
            addColumnIfMissing(statement, "murdermystery_location", "pitch", "REAL NOT NULL DEFAULT 0");
            addColumnIfMissing(statement, "mgm_player", "gamemode", "TEXT");
            addColumnIfMissing(statement, "murdermystery_map_zone", "spawn_point_id", "INTEGER");
            statement.executeUpdate("UPDATE murdermystery_map_zone SET spawn_point_id = corner1 WHERE spawn_point_id IS NULL");
        } catch (SQLException e) {
            logger.severe("Failed to initialize the database: " + e.getMessage());
            throw new IllegalStateException("Failed to initialize the database", e);
        }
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

    public List<String> getMurderMysteryZones() {
        List<String> names = new ArrayList<>();
        try (Statement statement = getConnection().createStatement(); ResultSet rows = statement.executeQuery("SELECT name FROM murdermystery_mm_map ORDER BY name")) {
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
            try (PreparedStatement statement = database.prepareStatement("SELECT id FROM murdermystery_mm_map WHERE name = ?")) {
                statement.setString(1, name);
                try (ResultSet rows = statement.executeQuery()) {
                    if (!rows.next()) return null;
                    long mapId = rows.getLong("id");
                    if (rows.next()) throw new IllegalStateException("Multiple maps named " + name);
                    MurderMysteryZone zone = new MurderMysteryZone();
                    zone.setMapName(name);
                    List<Pair<Location, Location>> corners = getLocationPairs(database, "murdermystery_map_zone", mapId, null,
                            copiedWorld == null);
                    if (corners.size() != 1) {
                        throw new IllegalStateException("Map " + name + " must have exactly one zone");
                    }
                    Location first = corners.getFirst().getFirst();
                    Location second = corners.getFirst().getSecond();
                    if (copiedWorld != null) {
                        first.setWorld(copiedWorld);
                        second.setWorld(copiedWorld);
                    }
                    zone.setCorner1(first);
                    zone.setCorner2(second);
                    try (PreparedStatement spawn = database.prepareStatement("""
                            SELECT l.* FROM murdermystery_map_zone z LEFT JOIN murdermystery_location l ON l.id = z.spawn_point_id
                            WHERE z.map_id = ? ORDER BY z.id""")) {
                        spawn.setLong(1, mapId);
                        try (ResultSet location = spawn.executeQuery()) {
                            if (!location.next())
                                throw new IllegalStateException("Map " + name + " has no spawn point");
                            Location spawnPoint = copiedWorld != null
                                    ? readCoordinates(location, "", copiedWorld)
                                    : readLocation(location, "");
                            zone.setLobbySpawnPoint(spawnPoint);
                            if (location.next())
                                throw new IllegalStateException("Map " + name + " has multiple spawn points");
                        }
                    }
                    getLocationPairs(database, "murdermystery_map_gold", mapId, first, false).forEach(zone::addGoldLocation);
                    try (PreparedStatement offLimits = database.prepareStatement("""
                            SELECT l.* FROM murdermystery_mm_offlimit o LEFT JOIN murdermystery_location l ON l.id = o.coordinate_id
                            WHERE o.map_id = ? ORDER BY o.id""")) {
                        offLimits.setLong(1, mapId);
                        try (ResultSet locations = offLimits.executeQuery()) {
                            while (locations.next())
                                zone.addOffLimits(readRelativeLocation(locations, "", zone.getCorner1()));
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
                FROM %s p LEFT JOIN murdermystery_location a ON a.id = p.corner1 LEFT JOIN murdermystery_location b ON b.id = p.corner2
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
        if (!zone.getCorner1().getWorld().equals(zone.getCorner2().getWorld())) {
            throw new IllegalArgumentException("Map corners must be in the same world");
        }
        zone.getCorner1().checkFinite();
        zone.getCorner2().checkFinite();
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
                try (PreparedStatement find = database.prepareStatement("SELECT id FROM murdermystery_mm_map WHERE name = ?")) {
                    find.setString(1, name);
                    try (ResultSet rows = find.executeQuery()) {
                        if (rows.next()) {
                            mapId = rows.getLong(1);
                            if (rows.next()) throw new IllegalStateException("Multiple maps named " + name);
                        }
                    }
                }
                if (mapId == null) {
                    try (PreparedStatement insert = database.prepareStatement("INSERT INTO murdermystery_mm_map (name) VALUES (?)")) {
                        insert.setString(1, name);
                        insert.executeUpdate();
                    }
                    mapId = lastInsertId(database);
                }
                List<Long> oldZone = new ArrayList<>();
                List<Pair<Long, Long>> oldGold = new ArrayList<>();
                List<Long> oldOffLimits = new ArrayList<>();
                try (PreparedStatement select = database.prepareStatement(
                        "SELECT corner1, corner2, spawn_point_id FROM murdermystery_map_zone WHERE map_id = ? ORDER BY id")) {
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
                        "SELECT corner1, corner2 FROM murdermystery_map_gold WHERE map_id = ? ORDER BY id")) {
                    select.setLong(1, mapId);
                    try (ResultSet rows = select.executeQuery()) {
                        while (rows.next()) oldGold.add(new Pair<>(rows.getLong(1), rows.getLong(2)));
                    }
                }
                try (PreparedStatement select = database.prepareStatement(
                        "SELECT coordinate_id FROM murdermystery_mm_offlimit WHERE map_id = ? ORDER BY id")) {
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
                for (String table : List.of("murdermystery_map_zone", "murdermystery_map_gold", "murdermystery_mm_offlimit")) {
                    try (PreparedStatement delete = database.prepareStatement("DELETE FROM " + table + " WHERE map_id = ?")) {
                        delete.setLong(1, mapId);
                        delete.executeUpdate();
                    }
                }
                Set<Long> reusable = new HashSet<>(oldLocations);
                if (!reusable.isEmpty()) {
                    try (Statement references = database.createStatement(); ResultSet rows = references.executeQuery("""
                            SELECT corner1 FROM murdermystery_map_zone UNION SELECT corner2 FROM murdermystery_map_zone
                            UNION SELECT spawn_point_id FROM murdermystery_map_zone
                            UNION SELECT corner1 FROM murdermystery_map_gold UNION SELECT corner2 FROM murdermystery_map_gold
                            UNION SELECT coordinate_id FROM murdermystery_mm_offlimit""")) {
                        while (rows.next()) reusable.remove(rows.getLong(1));
                    }
                }
                long corner1Id = reuseLocation(database, zone.getCorner1(), oldZone.isEmpty() ? null : oldZone.get(0), reusable);
                long corner2Id = reuseLocation(database, zone.getCorner2(), oldZone.isEmpty() ? null : oldZone.get(1), reusable);
                long spawnPointId = zone.getLobbySpawnPoint() == null
                        ? corner1Id
                        : reuseLocation(database, spawnPoint, oldZone.isEmpty() ? null : oldZone.get(2), reusable);
                try (PreparedStatement insert = database.prepareStatement("""
                        INSERT INTO murdermystery_map_zone (map_id, corner1, corner2, spawn_point_id) VALUES (?, ?, ?, ?)""")) {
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
                            "INSERT INTO murdermystery_map_gold (map_id, corner1, corner2) VALUES (?, ?, ?)")) {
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
                    try (PreparedStatement insert = database.prepareStatement("INSERT INTO murdermystery_mm_offlimit (map_id, coordinate_id) VALUES (?, ?)")) {
                        insert.setLong(1, mapId);
                        insert.setLong(2, locationId);
                        insert.executeUpdate();
                    }
                }
                try (PreparedStatement cleanup = database.prepareStatement("DELETE FROM murdermystery_location WHERE id = ?")) {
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
                "UPDATE murdermystery_location SET world = ?, x = ?, y = ?, z = ?, yaw = ?, pitch = ? WHERE id = ?")) {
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
        try (PreparedStatement insert = database.prepareStatement("INSERT INTO murdermystery_location (world, x, y, z, yaw, pitch) VALUES (?, ?, ?, ?, ?, ?)")) {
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
        String query = isMysql(database) ? "SELECT LAST_INSERT_ID()" : "SELECT last_insert_rowid()";
        try (Statement statement = database.createStatement(); ResultSet row = statement.executeQuery(query)) {
            if (!row.next()) throw new SQLException("Failed to retrieve inserted row ID");
            return row.getLong(1);
        }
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

    private Connection getConnection() throws SQLException {
        if (connection == null || connection.isClosed() || !connection.isValid(2)) {
            if (connection != null && !connection.isClosed()) connection.close();
            connection = MiniGameManager.getInstance().getSqlConnection();
        }
        return connection;
    }

    private boolean isMysql(Connection database) throws SQLException {
        String product = database.getMetaData().getDatabaseProductName();
        if ("MySQL".equalsIgnoreCase(product)) return true;
        if ("SQLite".equalsIgnoreCase(product)) return false;
        throw new SQLException("Unsupported database: " + product);
    }

    public void close() throws SQLException {
        if (connection != null && !connection.isClosed()) connection.close();
        connection = null;
    }
}
