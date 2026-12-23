package dev.theycreeper.murdermystery.saving;

import dev.theycreeper.murdermystery.model.MurderMysteryZone;
import dev.theycreeper.murdermystery.model.Pair;
import dev.theycreeper.murdermystery.utils.ConfigHandler;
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

import java.io.IOException;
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
    private SQLHandler handler;
    private MockedStatic<Bukkit> bukkit;
    private World world;

    @BeforeEach
    void setUp() throws Exception {
        database = DriverManager.getConnection("jdbc:sqlite::memory:");
        try (Statement statement = database.createStatement()) {
            statement.execute("CREATE TABLE location (id INTEGER PRIMARY KEY AUTOINCREMENT, x INTEGER NOT NULL, y INTEGER NOT NULL, z INTEGER NOT NULL)");
            statement.execute("CREATE TABLE player (uuid TEXT PRIMARY KEY, realname TEXT)");
        }

        handler = new SQLHandler(database, Logger.getLogger("test"));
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
        ResultSet schemeColumns = mock(ResultSet.class);
        ResultSet schemeKeys = mock(ResultSet.class);
        ConfigHandler config = mock(ConfigHandler.class);
        when(config.isUsingMysql()).thenReturn(true);
        when(mysql.isValid(2)).thenReturn(true);
        when(mysql.createStatement()).thenReturn(statement);
        when(mysql.getMetaData()).thenReturn(metadata);
        when(mysql.getCatalog()).thenReturn("murdermystery");
        when(statement.getConnection()).thenReturn(mysql);
        when(metadata.getIndexInfo(null, null, "inventory_item", false, false)).thenReturn(indexes);
        when(metadata.getColumns("murdermystery", null, "location", null))
                .thenReturn(existing, missingYaw, missingPitch);
        when(metadata.getColumns("murdermystery", null, "player", null)).thenReturn(missingGamemode);
        when(metadata.getColumns("murdermystery", null, "map_zone", null)).thenReturn(missingMapZoneSpawnPoint);
        when(metadata.getColumns("murdermystery", null, "map_scheme", null)).thenReturn(schemeColumns);
        when(metadata.getImportedKeys("murdermystery", null, "map_scheme")).thenReturn(schemeKeys);
        when(schemeColumns.next()).thenReturn(true, true, false);
        when(schemeColumns.getString("COLUMN_NAME")).thenReturn("origin_corner_1", "origin_corner_2");
        when(schemeKeys.next()).thenReturn(true, true, false);
        when(schemeKeys.getString("FKCOLUMN_NAME")).thenReturn("origin_corner_1", "origin_corner_2");
        when(schemeKeys.getString("FK_NAME")).thenReturn("fk_origin_1", "fk_origin_2");
        when(existing.next()).thenReturn(true, false);
        when(existing.getString("COLUMN_NAME")).thenReturn("WORLD");

        try (MockedStatic<ConfigHandler> configHandler = mockStatic(ConfigHandler.class)) {
            configHandler.when(ConfigHandler::getInstance).thenReturn(config);
            new SQLHandler(mysql, Logger.getLogger("test")).init();
        }

        verify(statement, never()).executeQuery(anyString());
        verify(statement, never()).execute("ALTER TABLE location ADD COLUMN world TEXT");
        verify(statement).execute("ALTER TABLE location ADD COLUMN yaw REAL NOT NULL DEFAULT 0");
        verify(statement).execute("ALTER TABLE location ADD COLUMN pitch REAL NOT NULL DEFAULT 0");
        verify(statement).execute("ALTER TABLE player ADD COLUMN gamemode TEXT");
        verify(statement).execute("ALTER TABLE map_zone ADD COLUMN spawn_point_id INTEGER");
        verify(statement).execute("ALTER TABLE map_scheme DROP FOREIGN KEY `fk_origin_1`, "
                + "DROP FOREIGN KEY `fk_origin_2`, DROP COLUMN `origin_corner_1`, DROP COLUMN `origin_corner_2`");
    }

    @Test
    void storesFindsAndReplacesPendingGames() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID();
        long first = handler.createPendingGame("house", List.of(a, b));
        SQLHandler.PendingGame found = handler.findPendingGame(b, 0);
        assertEquals(first, found.id());
        assertEquals("house", found.mapName());
        assertEquals(java.util.Set.of(a, b), found.players());
        assertNull(handler.findPendingGame(c, 0));
        assertNull(handler.findPendingGame(a, System.currentTimeMillis() + 60_000));

        long second = handler.createPendingGame("castle", List.of(a, c));
        assertEquals(second, handler.findPendingGame(a, 0).id());
        assertNull(handler.findPendingGame(b, 0));

        handler.deletePendingGame(second);
        assertNull(handler.findPendingGame(a, 0));
    }

    @Test
    void migratesLegacySchemeWithoutLosingData() throws Exception {
        try (Statement statement = database.createStatement()) {
            statement.execute("PRAGMA foreign_keys = ON");
            statement.execute("DROP TABLE map_scheme");
            statement.execute("""
                    CREATE TABLE map_scheme (
                        id INTEGER PRIMARY KEY AUTOINCREMENT, origin_corner_1 INTEGER NOT NULL,
                        origin_corner_2 INTEGER NOT NULL, dest_corner_1 INTEGER NOT NULL,
                        dest_corner_2 INTEGER NOT NULL, map_id INTEGER NOT NULL, schematic LONGBLOB NOT NULL,
                        FOREIGN KEY(origin_corner_1) REFERENCES location(id),
                        FOREIGN KEY(origin_corner_2) REFERENCES location(id),
                        FOREIGN KEY(dest_corner_1) REFERENCES location(id),
                        FOREIGN KEY(dest_corner_2) REFERENCES location(id),
                        FOREIGN KEY(map_id) REFERENCES mm_map(id))""");
            statement.execute("INSERT INTO mm_map (id, name) VALUES (10, 'house')");
            statement.execute("""
                    INSERT INTO location (id, x, y, z) VALUES
                    (1, 1, 2, 3), (2, 4, 5, 6), (3, 7, 8, 9), (4, 10, 11, 12)""");
            statement.execute("INSERT INTO map_scheme VALUES (20, 1, 2, 3, 4, 10, X'00FF')");
            statement.execute("INSERT INTO map_scheme VALUES (50, 1, 2, 3, 4, 10, X'01')");
            statement.execute("DELETE FROM map_scheme WHERE id = 50");
        }

        handler.init();
        handler.init();
        try (Statement statement = database.createStatement();
             ResultSet row = statement.executeQuery("SELECT * FROM map_scheme")) {
            assertTrue(row.next());
            assertEquals(20, row.getLong("id"));
            assertEquals(10, row.getLong("map_id"));
            assertEquals(3, row.getLong("dest_corner_1"));
            assertEquals(4, row.getLong("dest_corner_2"));
            assertArrayEquals(new byte[]{0, (byte) 0xff}, row.getBytes("schematic"));
            assertThrows(java.sql.SQLException.class, () -> row.findColumn("origin_corner_1"));
            assertFalse(row.next());
        }
        try (Statement statement = database.createStatement();
             ResultSet problems = statement.executeQuery("PRAGMA foreign_key_check")) {
            assertFalse(problems.next());
        }
        try (Statement statement = database.createStatement()) {
            statement.execute("INSERT INTO map_scheme (dest_corner_1, dest_corner_2, map_id, schematic) VALUES (3, 4, 10, X'01')");
            try (ResultSet row = statement.executeQuery("SELECT MAX(id) FROM map_scheme")) {
                assertTrue(row.next());
                assertEquals(51, row.getLong(1));
            }
        }
    }

    @Test
    void refusesToDiscardCustomLegacySchemaObjects() throws Exception {
        try (Statement statement = database.createStatement()) {
            statement.execute("DROP TABLE map_scheme");
            statement.execute("""
                    CREATE TABLE map_scheme (id INTEGER PRIMARY KEY, origin_corner_1 INTEGER NOT NULL,
                    origin_corner_2 INTEGER NOT NULL, dest_corner_1 INTEGER NOT NULL, dest_corner_2 INTEGER NOT NULL,
                    map_id INTEGER NOT NULL, schematic BLOB NOT NULL)""");
            statement.execute("CREATE INDEX custom_scheme_index ON map_scheme(map_id)");
        }
        assertThrows(IllegalStateException.class, () -> handler.init());
        try (ResultSet columns = database.getMetaData().getColumns(null, null, "map_scheme", "origin_corner_1")) {
            assertTrue(columns.next());
        }
    }

    @Test
    void updatesOnlyTheRequestedMapSchemeSchematic() throws Exception {
        try (Statement statement = database.createStatement()) {
            statement.execute("INSERT INTO map_scheme VALUES (1, 13, 14, 21, X'01')");
            statement.execute("INSERT INTO map_scheme VALUES (2, 33, 34, 22, X'02')");
        }

        byte[] replacement = {0, 1, (byte) 0xff};
        handler.updateMapSchemeSchematic(1, replacement);
        handler.updateMapSchemeSchematic(1, replacement);
        try (Statement statement = database.createStatement();
             ResultSet rows = statement.executeQuery("SELECT * FROM map_scheme ORDER BY id")) {
            assertTrue(rows.next());
            assertArrayEquals(replacement, rows.getBytes("schematic"));
            assertEquals(13, rows.getLong("dest_corner_1"));
            assertEquals(14, rows.getLong("dest_corner_2"));
            assertEquals(21, rows.getLong("map_id"));
            assertTrue(rows.next());
            assertArrayEquals(new byte[]{2}, rows.getBytes("schematic"));
        }
        assertThrows(IllegalStateException.class, () -> handler.updateMapSchemeSchematic(999, replacement));
        assertThrows(NullPointerException.class, () -> handler.updateMapSchemeSchematic(1, null));
    }

    @Test
    void acceptsAnUnchangedSchematicWhenTheDriverReportsNoChangedRows() throws Exception {
        Connection connection = mock(Connection.class);
        PreparedStatement update = mock(PreparedStatement.class);
        PreparedStatement find = mock(PreparedStatement.class);
        ResultSet row = mock(ResultSet.class);
        when(connection.isValid(2)).thenReturn(true);
        when(connection.prepareStatement("UPDATE map_scheme SET schematic = ? WHERE id = ?")).thenReturn(update);
        when(connection.prepareStatement("SELECT id FROM map_scheme WHERE id = ?")).thenReturn(find);
        when(find.executeQuery()).thenReturn(row);
        when(row.next()).thenReturn(true);

        assertDoesNotThrow(() -> new SQLHandler(connection, Logger.getLogger("test"))
                .updateMapSchemeSchematic(1, new byte[]{1}));
    }

    @Test
    void retrievesMapSchemesDirectlyByIdOrName() throws Exception {
        bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
        try (Statement statement = database.createStatement()) {
            statement.execute("INSERT INTO mm_map (id, name) VALUES (10, 'house'), (11, 'empty')");
            statement.execute("""
                    INSERT INTO location (id, x, y, z, world) VALUES
                    (1, 1, 2, 3, 'world'), (2, 4, 5, 6, 'world'),
                    (3, 7, 8, 9, 'world'), (4, 10, 11, 12, 'world')""");
            statement.execute("INSERT INTO map_scheme VALUES (20, 3, 4, 10, X'00FF01')");
        }

        SQLHandler.MapRegion byId = handler.getMapScheme(10);
        SQLHandler.MapRegion byName = handler.getMapScheme("house");
        SQLHandler.MapRegion expected = new SQLHandler.MapRegion(20, 10,
                new Location(world, 7, 8, 9), new Location(world, 10, 11, 12), byId.schematic());
        assertEquals(expected, byId);
        assertArrayEquals(new byte[]{0, (byte) 0xff, 1}, byId.schematic());
        assertArrayEquals(byId.schematic(), byName.schematic());
        assertEquals(expected, new SQLHandler.MapRegion(byName.id(), byName.mapId(),
                byName.destinationCorner1(),
                byName.destinationCorner2(), byId.schematic()));
        assertNull(handler.getMapScheme(11));
        assertNull(handler.getMapScheme("empty"));
        assertNull(handler.getMapScheme("missing"));
    }

    @Test
    void resolvesMapSchemeDestinationWorldByStoredUuid() throws Exception {
        String worldId = world.getUID().toString();
        try (PreparedStatement location = database.prepareStatement(
                "INSERT INTO location (id, x, y, z, world) VALUES (?, 1, 2, 3, ?)")) {
            for (int id = 1; id <= 4; id++) {
                location.setInt(1, id);
                location.setString(2, worldId);
                location.executeUpdate();
            }
        }
        try (Statement statement = database.createStatement()) {
            statement.execute("INSERT INTO map_scheme VALUES (20, 1, 2, 10, X'01')");
        }
        assertSame(world, handler.getMapScheme(10).destinationCorner1().getWorld());
    }

    @Test
    void retrievesEveryMapSchemeIncludingMultipleForOneMap() throws Exception {
        assertTrue(handler.getMapSchemes().isEmpty());
        bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
        try (Statement statement = database.createStatement()) {
            statement.execute("INSERT INTO mm_map (id, name) VALUES (10, 'house'), (11, 'other')");
            statement.execute("""
                    INSERT INTO location (id, x, y, z, world, yaw, pitch) VALUES
                    (1, 1, 2, 3, 'world', 45, 10), (2, 4, 5, 6, 'world', 0, 0),
                    (3, 7, 8, 9, NULL, 0, 0), (4, 10, 11, 12, NULL, 0, 0)""");
            statement.execute("INSERT INTO map_scheme VALUES (20, 3, 4, 10, X'01')");
            statement.execute("INSERT INTO map_scheme VALUES (21, 4, 3, 10, X'02')");
            statement.execute("INSERT INTO map_scheme VALUES (22, 3, 4, 11, X'03')");
        }

        Location destination1 = new Location(null, 7, 8, 9);
        Location destination2 = new Location(null, 10, 11, 12);
        List<SQLHandler.MapRegion> regions = handler.getMapSchemes();
        assertEquals(3, regions.size());
        assertEquals(new SQLHandler.MapRegion(20, 10, destination1, destination2,
                regions.get(0).schematic()), regions.get(0));
        assertEquals(new SQLHandler.MapRegion(21, 10, destination2, destination1,
                regions.get(1).schematic()), regions.get(1));
        assertEquals(new SQLHandler.MapRegion(22, 11, destination1, destination2,
                regions.get(2).schematic()), regions.get(2));
        assertArrayEquals(new byte[]{1}, regions.get(0).schematic());
        assertArrayEquals(new byte[]{2}, regions.get(1).schematic());
        assertArrayEquals(new byte[]{3}, regions.get(2).schematic());
    }

    @Test
    void reportsMapSchemesWithMissingLocations() throws Exception {
        try (Statement statement = database.createStatement()) {
            statement.execute("INSERT INTO map_scheme VALUES (20, 1, 2, 10, X'01')");
        }
        IllegalStateException error = assertThrows(IllegalStateException.class, () -> handler.getMapSchemes());
        assertTrue(error.getCause().getMessage().contains("missing location"));
    }

    @Test
    void savesZoneAndSchematicTogetherAndUpdatesZoneCorners() throws Exception {
        Location first = new Location(world, 1, 2, 3);
        Location second = new Location(world, 4, 5, 6);
        MurderMysteryZone zone = new MurderMysteryZone();
        zone.setMapName("house");
        zone.setCorner1(first);
        zone.setCorner2(second);
        zone.addGoldLocation(new Pair<>(first, second));
        zone.addOffLimits(first);
        try (Statement statement = database.createStatement()) {
            statement.execute("PRAGMA foreign_keys = ON");
        }

        try (MockedStatic<WorldEditHelper> helper = mockStatic(WorldEditHelper.class)) {
            helper.when(() -> WorldEditHelper.getRegionBytes(any(), any(), eq(world)))
                    .thenReturn(new byte[]{1}, new byte[]{2}, new byte[]{3});
            handler.storeOrUpdateMapScheme(zone);
            SQLHandler.MapRegion original = handler.getMapScheme("house");
            assertEquals(first, handler.getZone("house").getCorner1());
            assertEquals(1, handler.getZone("house").getAllGoldLoc().size());
            assertEquals(List.of(first), handler.getZone("house").getOffLimits());
            assertArrayEquals(new byte[]{1}, original.schematic());

            Location changed = new Location(world, 8, 9, 10);
            zone.setCorner1(changed);
            zone.getAllGoldLoc().clear();
            zone.getOffLimits().clear();
            handler.storeOrUpdateMapScheme(zone);
            SQLHandler.MapRegion updated = handler.getMapScheme("house");
            assertEquals(original.id(), updated.id());
            assertEquals(changed, handler.getZone("house").getCorner1());
            assertTrue(handler.getZone("house").getAllGoldLoc().isEmpty());
            assertTrue(handler.getZone("house").getOffLimits().isEmpty());
            assertEquals(original.destinationCorner1(), updated.destinationCorner1());
            assertEquals(original.destinationCorner2(), updated.destinationCorner2());
            assertArrayEquals(new byte[]{2}, updated.schematic());

            MurderMysteryZone other = new MurderMysteryZone();
            other.setMapName("other");
            other.setCorner1(first);
            other.setCorner2(second);
            handler.storeOrUpdateMapScheme(other);
            assertEquals(503, handler.getMapScheme("other").destinationCorner1().getX());
        }
    }

    @Test
    void failedSchematicSaveRollsBackMapDataAndRespectsOuterTransactions() throws Exception {
        Location first = new Location(world, 1, 2, 3);
        Location second = new Location(world, 4, 5, 6);
        MurderMysteryZone zone = new MurderMysteryZone();
        zone.setMapName("house");
        zone.setCorner1(first);
        zone.setCorner2(second);
        try (MockedStatic<WorldEditHelper> helper = mockStatic(WorldEditHelper.class)) {
            helper.when(() -> WorldEditHelper.getRegionBytes(any(), any(), eq(world)))
                    .thenThrow(new IOException("failure"));
            assertThrows(IllegalStateException.class, () -> handler.storeOrUpdateMapScheme(zone));
            assertNull(handler.getZone("house"));
            assertNull(handler.getMapScheme("house"));

            helper.when(() -> WorldEditHelper.getRegionBytes(any(), any(), eq(world))).thenReturn(new byte[]{1});
            handler.storeOrUpdateMapScheme(zone);
            zone.setCorner1(new Location(world, 7, 8, 9));
            helper.when(() -> WorldEditHelper.getRegionBytes(any(), any(), eq(world)))
                    .thenThrow(new IOException("failure"));
            assertThrows(IllegalStateException.class, () -> handler.storeOrUpdateMapScheme(zone));
            assertEquals(first, handler.getZone("house").getCorner1());
            assertArrayEquals(new byte[]{1}, handler.getMapScheme("house").schematic());

            helper.when(() -> WorldEditHelper.getRegionBytes(any(), any(), eq(world))).thenReturn(new byte[]{2});
            database.setAutoCommit(false);
            handler.storeOrUpdateMapScheme(zone);
            assertFalse(database.getAutoCommit());
            database.rollback();
            database.setAutoCommit(true);
            assertEquals(first, handler.getZone("house").getCorner1());
            assertArrayEquals(new byte[]{1}, handler.getMapScheme("house").schematic());

            try (Statement statement = database.createStatement()) {
                statement.execute("""
                        CREATE TRIGGER fail_scheme BEFORE UPDATE ON map_scheme
                        BEGIN SELECT RAISE(ABORT, 'test failure'); END""");
            }
            assertThrows(IllegalStateException.class, () -> handler.storeOrUpdateMapScheme(zone));
            assertEquals(first, handler.getZone("house").getCorner1());
            assertArrayEquals(new byte[]{1}, handler.getMapScheme("house").schematic());
        }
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

    @Test
    void preservesLocationsReferencedBySchematicDestinations() throws Exception {
        MurderMysteryZone zone = new MurderMysteryZone();
        zone.setMapName("scheme-shared");
        zone.setCorner1(new Location(world, 1, 60, 1));
        zone.setCorner2(new Location(world, 10, 70, 10));
        handler.storeZone(zone);
        List<Long> ids = mapCoordinateIds("scheme-shared");
        try (Statement statement = database.createStatement()) {
            statement.execute("INSERT INTO map_scheme (map_id, dest_corner_1, dest_corner_2, schematic) "
                    + "SELECT id, " + ids.get(0) + ", " + ids.get(1) + ", X'01' FROM mm_map");
        }

        zone.setCorner1(new Location(world, 2, 60, 2));
        handler.storeZone(zone);
        try (Statement statement = database.createStatement();
             ResultSet rows = statement.executeQuery("""
                     SELECT l.x, l.z FROM map_scheme s JOIN location l ON l.id = s.dest_corner_1""")) {
            assertTrue(rows.next());
            assertEquals(1, rows.getDouble("x"));
            assertEquals(1, rows.getDouble("z"));
        }
        assertEquals(zone.getCorner1(), handler.getZone("scheme-shared").getCorner1());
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
        bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(target);
        bukkit.when(() -> Bukkit.getWorld(sourceWorldId)).thenReturn(null);
        ConfigHandler config = mock(ConfigHandler.class);
        when(config.getServerType()).thenReturn("destination");
        try (MockedStatic<ConfigHandler> configs = mockStatic(ConfigHandler.class)) {
            configs.when(ConfigHandler::getInstance).thenReturn(config);
            assertThrows(IllegalStateException.class, () -> handler.getZone("relocated"));
            try (Statement statement = database.createStatement()) {
                statement.execute("INSERT INTO location (id, x, y, z) VALUES (100, 100, 72, 200), (101, 105, 77, 208)");
                statement.execute("""
                        INSERT INTO map_scheme (map_id, dest_corner_1, dest_corner_2, schematic)
                        SELECT id, 100, 101, X'01' FROM mm_map WHERE name = 'relocated'""");
            }
            MurderMysteryZone relocated = handler.getZone("relocated");
            assertEquals(new Location(target, 105.75, 72.5, 208.25), relocated.getCorner1());
            assertEquals(new Location(target, 100.25, 77, 200.5), relocated.getCorner2());
            assertEquals(new Location(target, 103.5, 74, 204.25, 80, 10), relocated.getLobbySpawnPoint());
            assertEquals(new Location(target, 102.25, 73.5, 203.25, 40, 5),
                    relocated.getAllGoldLoc().getFirst().getFirst());
            assertEquals(new Location(target, 100, 72, 200), relocated.getOffLimits().getFirst());
        }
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
