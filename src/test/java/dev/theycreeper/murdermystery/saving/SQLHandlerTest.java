package dev.theycreeper.murdermystery.saving;

import dev.theycreeper.murdermystery.model.MurderMysteryZone;
import dev.theycreeper.murdermystery.model.Pair;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SQLHandlerTest {
    private Connection database;
    private MMSqlHandler handler;
    private MockedStatic<Bukkit> bukkit;
    private World world;

    @BeforeEach
    void setUp() throws Exception {
        database = DriverManager.getConnection("jdbc:sqlite::memory:");
        try (Statement statement = database.createStatement()) {
            statement.execute("CREATE TABLE location (id INTEGER PRIMARY KEY AUTOINCREMENT, x INTEGER NOT NULL, y INTEGER NOT NULL, z INTEGER NOT NULL)");
            statement.execute("CREATE TABLE player (uuid TEXT PRIMARY KEY, realname TEXT)");
        }

        handler = new MMSqlHandler(database, Logger.getLogger("test"));
        handler.init();
        handler.init();
        UUID worldId = UUID.randomUUID();
        world = mock(World.class);
        when(world.getUID()).thenReturn(worldId);
        bukkit = mockStatic(Bukkit.class);
        bukkit.when(() -> Bukkit.getWorld(worldId)).thenReturn(world);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (bukkit != null) bukkit.close();
        database.close();
    }

    @Test
    void initializesOnlyGameDataWithoutSchematicOrTransferTables() throws Exception {
        try (ResultSet tables = database.getMetaData().getTables(null, null, "map_scheme", null)) {
            assertFalse(tables.next());
        }

        try (ResultSet tables = database.getMetaData().getTables(null, null, "pending_game", null)) {
            assertFalse(tables.next());
        }
        try (ResultSet tables = database.getMetaData().getTables(null, null, "pending_game_player", null)) {
            assertFalse(tables.next());
        }
    }

    @Test
    void closesItsDatabaseConnection() throws Exception {
        handler.close();
        assertTrue(database.isClosed());
    }

    @Test
    void loadsMapCoordinatesIntoCopiedWorldWithoutLoadingOriginalWorld() {
        MurderMysteryZone zone = new MurderMysteryZone();
        zone.setMapName("copy");
        zone.setCorner1(new Location(world, 1, 60, 2));
        zone.setCorner2(new Location(world, 10, 70, 12));
        zone.setLobbySpawnPoint(new Location(world, 3, 65, 4, 90, 10));
        zone.addGoldLocation(new Pair<>(new Location(world, 4, 61, 5), new Location(world, 6, 62, 7)));
        zone.addOffLimits(new Location(world, 8, 63, 9));
        handler.storeZone(zone);
        bukkit.when(() -> Bukkit.getWorld(world.getUID())).thenReturn(null);

        World copy = mock(World.class);
        MurderMysteryZone loaded = handler.getZone("copy", copy);

        assertEquals(new Location(copy, 1, 60, 2), loaded.getCorner1());
        assertEquals(new Location(copy, 10, 70, 12), loaded.getCorner2());
        assertEquals(new Location(copy, 3, 65, 4, 90, 10), loaded.getLobbySpawnPoint());
        assertEquals(new Location(copy, 4, 61, 5), loaded.getAllGoldLoc().getFirst().getFirst());
        assertEquals(List.of(new Location(copy, 8, 63, 9)), loaded.getOffLimits());
    }

    @Test
    void initializesMysqlUsingMetadataForColumnMigrations() throws Exception {
        Connection mysql = mock(Connection.class);
        Statement statement = mock(Statement.class);
        DatabaseMetaData metadata = mock(DatabaseMetaData.class);
        ResultSet indexes = mock(ResultSet.class);
        ResultSet existing = mock(ResultSet.class);
        ResultSet missingYaw = mock(ResultSet.class);
        ResultSet missingPitch = mock(ResultSet.class);
        ResultSet missingGamemode = mock(ResultSet.class);
        ResultSet missingMapZoneSpawnPoint = mock(ResultSet.class);
        when(mysql.isValid(2)).thenReturn(true);
        when(mysql.createStatement()).thenReturn(statement);
        when(mysql.getMetaData()).thenReturn(metadata);
        when(metadata.getDatabaseProductName()).thenReturn("MySQL");
        when(mysql.getCatalog()).thenReturn("murdermystery");
        when(statement.getConnection()).thenReturn(mysql);
        when(metadata.getIndexInfo(null, null, "inventory_item", false, false)).thenReturn(indexes);
        when(metadata.getColumns("murdermystery", null, "location", null))
                .thenReturn(existing, missingYaw, missingPitch);
        when(metadata.getColumns("murdermystery", null, "player", null)).thenReturn(missingGamemode);
        when(metadata.getColumns("murdermystery", null, "map_zone", null)).thenReturn(missingMapZoneSpawnPoint);
        when(existing.next()).thenReturn(true, false);
        when(existing.getString("COLUMN_NAME")).thenReturn("WORLD");

        new MMSqlHandler(mysql, Logger.getLogger("test")).init();

        verify(statement, atLeastOnce()).execute(contains("ENGINE=InnoDB"));
        verify(statement, never()).executeQuery(anyString());
        verify(statement, never()).execute("ALTER TABLE location ADD COLUMN world TEXT");
        verify(statement).execute("ALTER TABLE location ADD COLUMN yaw REAL NOT NULL DEFAULT 0");
        verify(statement).execute("ALTER TABLE location ADD COLUMN pitch REAL NOT NULL DEFAULT 0");
        verify(statement).execute("ALTER TABLE player ADD COLUMN gamemode TEXT");
        verify(statement).execute("ALTER TABLE map_zone ADD COLUMN spawn_point_id INTEGER");
    }

    @Test
    void storesTheLatestGamemodeForExistingPlayers() {
        Player player = mock(Player.class);
        PlayerInventory inventory = mock(PlayerInventory.class);
        UUID uuid = UUID.randomUUID();
        when(player.getUniqueId()).thenReturn(uuid);
        when(player.getName()).thenReturn("player");
        when(player.getInventory()).thenReturn(inventory);
        when(player.getGameMode()).thenReturn(GameMode.CREATIVE, GameMode.SURVIVAL);
        Location first = new Location(world, -3.25, 70.5, 6, 90, -15);
        Location second = new Location(world, 10, 64, -2, 20, 5);
        when(player.getLocation()).thenReturn(first, second);
        handler.storeInventory(player);
        assertEquals(GameMode.CREATIVE, handler.getPlayerGamemode(uuid));
        assertEquals(first, handler.getPlayerLocation(uuid));
        handler.storeInventory(player);
        assertEquals(GameMode.SURVIVAL, handler.getPlayerGamemode(uuid));
        assertEquals(second, handler.getPlayerLocation(uuid));
    }

    @Test
    void playerLocationsCanBeSetAndRetrievedByUuid() {
        UUID uuid = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        Location first = new Location(world, -1.25, 72.5, 3.75, 35, -12);
        Location second = new Location(world, 4, 5, 6, -90, 30);
        assertThrows(IllegalStateException.class, () -> handler.getPlayerLocation(uuid));
        handler.setPlayerLocation(uuid, first);
        handler.setPlayerLocation(other, second);
        handler.setPlayerLocation(uuid, second);
        assertEquals(second, handler.getPlayerLocation(uuid));
        assertEquals(second, handler.getPlayerLocation(other));
        assertThrows(IllegalArgumentException.class,
                () -> handler.setPlayerLocation(uuid, new Location(world, Double.NaN, 1, 2)));
        assertEquals(second, handler.getPlayerLocation(uuid));
        UUID worldId = world.getUID();
        bukkit.when(() -> Bukkit.getWorld(worldId)).thenReturn(null);
        assertThrows(IllegalStateException.class, () -> handler.getPlayerLocation(uuid));
    }

    @Test
    void inventoryFailureRollsBackLocationAndGamemode() throws Exception {
        Player player = mock(Player.class);
        PlayerInventory inventory = mock(PlayerInventory.class);
        ItemStack item = mock(ItemStack.class);
        UUID uuid = UUID.randomUUID();
        Location first = new Location(world, 1, 2, 3);
        Location second = new Location(world, 8, 9, 10);
        when(player.getUniqueId()).thenReturn(uuid);
        when(player.getName()).thenReturn("player");
        when(player.getInventory()).thenReturn(inventory);
        when(player.getGameMode()).thenReturn(GameMode.SURVIVAL, GameMode.CREATIVE);
        when(player.getLocation()).thenReturn(first, second);
        when(inventory.getSize()).thenReturn(0, 1);
        when(inventory.getItem(0)).thenReturn(item);
        when(item.getType()).thenReturn(Material.GOLD_INGOT);
        when(item.getAmount()).thenReturn(1);
        when(item.serializeAsBytes()).thenReturn(new byte[]{1});
        handler.storeInventory(player);
        try (Statement statement = database.createStatement()) {
            statement.execute("CREATE TRIGGER fail_inventory BEFORE INSERT ON inventory_item BEGIN SELECT RAISE(ABORT, 'test failure'); END");
        }
        assertThrows(IllegalStateException.class, () -> handler.storeInventory(player));
        assertEquals(first, handler.getPlayerLocation(uuid));
        assertEquals(GameMode.SURVIVAL, handler.getPlayerGamemode(uuid));
    }

    @Test
    void roundTripsAndReplacesAllMapData() throws Exception {
        Location first = new Location(world, -1.25, 70.5, 2.75, 35, -12);
        Location second = new Location(world, 20, 90, 30);
        Location spawnPoint = new Location(world, 12.5, 72, -3.25, 80, 10);
        Location gold = new Location(world, 4.5, 71, 6);
        MurderMysteryZone zone = new MurderMysteryZone();
        zone.setMapName("map 'one'");
        zone.setCorner1(first);
        zone.setCorner2(second);
        zone.setLobbySpawnPoint(spawnPoint);
        zone.addGoldLocation(new Pair<>(gold, second));
        zone.addOffLimits(first);
        zone.addOffLimits(gold);

        assertNull(handler.getZone("missing"));
        handler.storeZone(zone);
        assertEquals(List.of("map 'one'"), handler.getMurderMysteryZones());
        MurderMysteryZone loaded = handler.getZone("map 'one'");
        assertEquals(first, loaded.getCorner1());
        assertEquals(second, loaded.getCorner2());
        assertEquals(spawnPoint, loaded.getLobbySpawnPoint());
        assertEquals(gold, loaded.getAllGoldLoc().getFirst().getFirst());
        assertEquals(second, loaded.getAllGoldLoc().getFirst().getSecond());
        assertEquals(List.of(first, gold), loaded.getOffLimits());

        zone.getAllGoldLoc().clear();
        zone.getOffLimits().clear();
        zone.setCorner1(gold);
        handler.storeZone(zone);
        loaded = handler.getZone("map 'one'");
        assertEquals(gold, loaded.getCorner1());
        assertTrue(loaded.getAllGoldLoc().isEmpty());
        assertTrue(loaded.getOffLimits().isEmpty());
        try (Statement statement = database.createStatement();
             var rows = statement.executeQuery("SELECT COUNT(*) FROM location")) {
            assertTrue(rows.next());
            assertEquals(3, rows.getInt(1));
        }
    }

    @Test
    void updatesExistingCoordinateRowsAndReconcilesAddedAndRemovedAreas() throws Exception {
        try (Statement statement = database.createStatement()) {
            statement.execute("PRAGMA foreign_keys = ON");
        }
        MurderMysteryZone zone = new MurderMysteryZone();
        zone.setMapName("update");
        zone.setCorner1(new Location(world, 0, 60, 0));
        zone.setCorner2(new Location(world, 20, 80, 20));
        zone.setLobbySpawnPoint(new Location(world, 2, 65, 2));
        zone.addGoldLocation(new Pair<>(new Location(world, 3, 65, 3), new Location(world, 5, 65, 5)));
        zone.addOffLimits(new Location(world, 6, 65, 6));
        handler.storeZone(zone);
        List<Long> ids = mapCoordinateIds("update");

        zone.setCorner1(new Location(world, 1, 60, 1));
        zone.setLobbySpawnPoint(new Location(world, 4, 65, 4));
        zone.getAllGoldLoc().set(0, new Pair<>(new Location(world, 7, 65, 7), new Location(world, 9, 65, 9)));
        zone.getOffLimits().set(0, new Location(world, 8, 65, 8));
        handler.storeZone(zone);
        assertEquals(ids, mapCoordinateIds("update"));
        MurderMysteryZone loaded = handler.getZone("update");
        assertEquals(zone.getCorner1(), loaded.getCorner1());
        assertEquals(zone.getLobbySpawnPoint(), loaded.getLobbySpawnPoint());
        assertEquals(zone.getAllGoldLoc().getFirst().getFirst(), loaded.getAllGoldLoc().getFirst().getFirst());
        assertEquals(zone.getOffLimits(), loaded.getOffLimits());

        zone.getAllGoldLoc().clear();
        zone.addOffLimits(new Location(world, 10, 65, 10));
        handler.storeZone(zone);
        List<Long> updated = mapCoordinateIds("update");
        assertEquals(ids.subList(0, 3), updated.subList(0, 3));
        assertEquals(ids.getLast(), updated.get(3));
        assertEquals(5, updated.size());
        try (Statement statement = database.createStatement();
             ResultSet rows = statement.executeQuery("SELECT COUNT(*) FROM location")) {
            assertTrue(rows.next());
            assertEquals(5, rows.getInt(1));
        }
        loaded = handler.getZone("update");
        assertTrue(loaded.getAllGoldLoc().isEmpty());
        assertEquals(zone.getOffLimits(), loaded.getOffLimits());
    }

    @Test
    void preservesSharedCoordinatesAndSeparatesDefaultSpawnWhenChanged() throws Exception {
        try (Statement statement = database.createStatement()) {
            statement.execute("PRAGMA foreign_keys = ON");
        }
        MurderMysteryZone zone = new MurderMysteryZone();
        zone.setMapName("shared");
        zone.setCorner1(new Location(world, 1, 60, 1));
        zone.setCorner2(new Location(world, 10, 70, 10));
        handler.storeZone(zone);
        List<Long> original = mapCoordinateIds("shared");
        assertEquals(original.get(0), original.get(2));
        try (Statement statement = database.createStatement()) {
            statement.execute("INSERT INTO mm_map (id, name) VALUES (100, 'other')");
            statement.execute("INSERT INTO map_zone (map_id, corner1, corner2, spawn_point_id) "
                    + "VALUES (100, " + original.get(0) + ", " + original.get(1) + ", " + original.get(0) + ")");
        }
        zone.setCorner1(new Location(world, 2, 60, 2));
        zone.setLobbySpawnPoint(new Location(world, 3, 65, 3));
        handler.storeZone(zone);
        MurderMysteryZone other = handler.getZone("other");
        assertEquals(new Location(world, 1, 60, 1), other.getCorner1());
        assertEquals(other.getCorner1(), other.getLobbySpawnPoint());
        MurderMysteryZone updated = handler.getZone("shared");
        assertEquals(zone.getCorner1(), updated.getCorner1());
        assertEquals(zone.getLobbySpawnPoint(), updated.getLobbySpawnPoint());
    }

    private List<Long> mapCoordinateIds(String name) throws Exception {
        List<Long> ids = new ArrayList<>();
        try (PreparedStatement statement = database.prepareStatement("""
                     SELECT corner1, corner2, spawn_point_id FROM map_zone WHERE map_id =
                         (SELECT id FROM mm_map WHERE name = ?)""")) {
            statement.setString(1, name);
            try (ResultSet rows = statement.executeQuery()) {
                assertTrue(rows.next());
                for (int i = 1; i <= 3; i++) ids.add(rows.getLong(i));
            }
        }
        try (Statement statement = database.createStatement();
             ResultSet rows = statement.executeQuery("SELECT corner1, corner2 FROM map_gold ORDER BY id")) {
            while (rows.next()) {
                ids.add(rows.getLong(1));
                ids.add(rows.getLong(2));
            }
        }
        try (Statement statement = database.createStatement();
             ResultSet rows = statement.executeQuery("SELECT coordinate_id FROM mm_offlimit ORDER BY id")) {
            while (rows.next()) ids.add(rows.getLong(1));
        }
        return ids;
    }

    @Test
    void storesOffsetsAndLoadsRelocatedMapWithoutOriginWorld() throws Exception {
        Location first = new Location(world, 10.75, 65.5, 20.25);
        Location second = new Location(world, 5.25, 70, 12.5);
        Location spawn = new Location(world, 8.5, 67, 16.25, 80, 10);
        Location gold = new Location(world, 7.25, 66.5, 15.25, 40, 5);
        Location barrier = new Location(world, 5, 65, 12);
        MurderMysteryZone zone = new MurderMysteryZone();
        zone.setMapName("relocated");
        zone.setCorner1(first);
        zone.setCorner2(second);
        zone.setLobbySpawnPoint(spawn);
        zone.addGoldLocation(new Pair<>(gold, second));
        zone.addOffLimits(barrier);
        handler.storeZone(zone);

        try (Statement statement = database.createStatement();
             ResultSet row = statement.executeQuery("""
                     SELECT l.* FROM map_gold g JOIN location l ON l.id = g.corner1""")) {
            assertTrue(row.next());
            assertEquals(-3.5, row.getDouble("x"));
            assertEquals(1, row.getDouble("y"));
            assertEquals(-5, row.getDouble("z"));
            assertNull(row.getString("world"));
        }
        try (Statement statement = database.createStatement();
             ResultSet row = statement.executeQuery("""
                     SELECT l.* FROM mm_offlimit o JOIN location l ON l.id = o.coordinate_id""")) {
            assertTrue(row.next());
            assertEquals(-5.75, row.getDouble("x"));
            assertEquals(-0.5, row.getDouble("y"));
            assertEquals(-8.25, row.getDouble("z"));
            assertNull(row.getString("world"));
        }
        MurderMysteryZone source = handler.getZone("relocated");
        assertEquals(spawn, source.getLobbySpawnPoint());
        assertEquals(gold, source.getAllGoldLoc().getFirst().getFirst());
        assertEquals(barrier, source.getOffLimits().getFirst());

        World target = mock(World.class);
        UUID sourceWorldId = world.getUID();
        bukkit.when(() -> Bukkit.getWorld(sourceWorldId)).thenReturn(null);
        assertThrows(IllegalStateException.class, () -> handler.getZone("relocated"));
        MurderMysteryZone relocated = handler.getZone("relocated", target);
        assertEquals(new Location(target, 10.75, 65.5, 20.25), relocated.getCorner1());
        assertEquals(new Location(target, 5.25, 70, 12.5), relocated.getCorner2());
        assertEquals(new Location(target, 8.5, 67, 16.25, 80, 10), relocated.getLobbySpawnPoint());
        assertEquals(new Location(target, 7.25, 66.5, 15.25, 40, 5),
                relocated.getAllGoldLoc().getFirst().getFirst());
        assertEquals(new Location(target, 5, 65, 12), relocated.getOffLimits().getFirst());
    }

    @Test
    void rejectsGoldAndOffLimitsOutsideMapBeforeSaving() {
        MurderMysteryZone zone = new MurderMysteryZone();
        zone.setMapName("map");
        zone.setCorner1(new Location(world, 10, 70, 10));
        zone.setCorner2(new Location(world, -5, 60, -5));
        Location boundary = new Location(world, -5, 60, -5);
        zone.addGoldLocation(new Pair<>(boundary, zone.getCorner1()));
        zone.addOffLimits(boundary);
        handler.storeZone(zone);

        zone.addGoldLocation(new Pair<>(boundary, new Location(world, 11, 65, 0)));
        assertThrows(IllegalArgumentException.class, () -> handler.storeZone(zone));
        zone.getAllGoldLoc().removeLast();
        zone.addOffLimits(new Location(mock(World.class), 0, 65, 0));
        assertThrows(IllegalArgumentException.class, () -> handler.storeZone(zone));
        zone.getOffLimits().removeLast();
        zone.setCorner2(new Location(world, 0, 60, 0));
        assertThrows(IllegalArgumentException.class, () -> handler.storeZone(zone));
        assertEquals(boundary, handler.getZone("map").getOffLimits().getFirst());
    }

    @Test
    void reportsLegacyAbsoluteGoldAndOffLimitsInsteadOfMisplacingThem() throws Exception {
        MurderMysteryZone zone = new MurderMysteryZone();
        zone.setMapName("map");
        zone.setCorner1(new Location(world, 1, 2, 3));
        zone.setCorner2(new Location(world, 4, 5, 6));
        zone.addOffLimits(zone.getCorner1());
        handler.storeZone(zone);
        try (PreparedStatement statement = database.prepareStatement("""
                UPDATE location SET world = ? WHERE id = (SELECT coordinate_id FROM mm_offlimit)""")) {
            statement.setString(1, world.getUID().toString());
            statement.executeUpdate();
        }
        IllegalStateException error = assertThrows(IllegalStateException.class, () -> handler.getZone("map"));
        assertTrue(error.getMessage().contains("old absolute format"));
    }

    @Test
    void failedReplacementRollsBackAndMissingWorldIsReported() throws Exception {
        MurderMysteryZone zone = new MurderMysteryZone();
        zone.setMapName("map");
        zone.setCorner1(new Location(world, 1, 2, 3));
        zone.setCorner2(new Location(world, 4, 5, 6));
        handler.storeZone(zone);
        Location originalCorner = zone.getCorner1();
        try (Statement statement = database.createStatement()) {
            statement.execute("CREATE TRIGGER fail_gold BEFORE INSERT ON map_gold BEGIN SELECT RAISE(ABORT, 'test failure'); END");
        }
        zone.setCorner1(new Location(world, 2, 2, 3));
        zone.addGoldLocation(new Pair<>(zone.getCorner1(), zone.getCorner2()));
        assertThrows(IllegalStateException.class, () -> handler.storeZone(zone));
        assertTrue(handler.getZone("map").getAllGoldLoc().isEmpty());
        assertEquals(originalCorner, handler.getZone("map").getCorner1());

        UUID worldId = world.getUID();
        bukkit.when(() -> Bukkit.getWorld(worldId)).thenReturn(null);
        assertThrows(IllegalStateException.class, () -> handler.getZone("map"));
    }

    @Test
    void rejectsIncompleteMapsAndBrokenLocationReferences() throws Exception {
        MurderMysteryZone zone = new MurderMysteryZone();
        zone.setMapName("map");
        zone.setCorner1(new Location(world, 1, 2, 3));
        assertThrows(IllegalArgumentException.class, () -> handler.storeZone(zone));
        assertTrue(handler.getMurderMysteryZones().isEmpty());

        zone.setCorner2(new Location(world, 4, 5, 6));
        zone.addOffLimits(zone.getCorner1());
        handler.storeZone(zone);
        try (Statement statement = database.createStatement()) {
            statement.execute("DELETE FROM location WHERE id = (SELECT coordinate_id FROM mm_offlimit)");
        }
        assertThrows(IllegalStateException.class, () -> handler.getZone("map"));
    }
}
