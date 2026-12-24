package dev.theycreeper.murdermystery.saving;

import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class PrefixedTablesTest {
    @Test
    void initializesAndReadsMapsWithOnlyPrefixedTables() throws SQLException {
        try (Connection database = DriverManager.getConnection("jdbc:sqlite::memory:");
             Statement statement = database.createStatement()) {
            statement.execute("PRAGMA foreign_keys = ON");
            statement.execute("CREATE TABLE mgm_player (uuid TEXT PRIMARY KEY, gamemode TEXT)");
            statement.execute("CREATE TABLE mgm_inventory_item (uuid TEXT NOT NULL)");

            MMSqlHandler handler = new MMSqlHandler(database, Logger.getLogger("test"));
            handler.init();
            handler.init();
            statement.execute("INSERT INTO murdermystery_mm_map (id, name) VALUES (1, 'map')");
            statement.execute("INSERT INTO murdermystery_location (id, x, y, z) VALUES (1, 0, 0, 0)");
            statement.execute("INSERT INTO murdermystery_map_zone (corner1, corner2, spawn_point_id, map_id) VALUES (1, 1, 1, 1)");

            assertEquals(List.of("map"), handler.getMurderMysteryZones());
            assertThrows(SQLException.class, () -> statement.execute(
                    "INSERT INTO murdermystery_map_gold (corner1, corner2, map_id) VALUES (999, 1, 1)"));
        }
    }
}
