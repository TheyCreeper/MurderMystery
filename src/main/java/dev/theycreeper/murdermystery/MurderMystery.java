package dev.theycreeper.murdermystery;

import dev.theycreeper.murdermystery.commands.*;
import dev.theycreeper.murdermystery.model.MurderMysteryGame;
import dev.theycreeper.murdermystery.saving.MMSqlHandler;
import dev.theycreeper.murdermystery.utils.ConfigHandler;
import dev.theycreeper.murdermystery.listeners.*;
import dev.theycreeper.murdermystery.manager.CorpseManager;
import dev.theycreeper.murdermystery.manager.MMGameManager;
import dev.theycreeper.murdermystery.manager.ManagedMurderMystery;
import dev.theycreeper.murdermystery.manager.ZoneCreationManager;
import dev.theycreeper.murdermystery.model.CollisionTask;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.sql.SQLException;
import java.util.Objects;
import java.util.logging.Level;

public class MurderMystery extends JavaPlugin implements Listener {
    private static MurderMystery instance;
    private MMGameManager gameManager;
    private CorpseManager corpseManager;
    private ZoneCreationManager zoneCreationManager;
    private ItemUsedListener itemUsedListener;
    private BlockPlaceListener blockPlaceListener;
    private OnPlayerLeaveListener playerLeaveListener;
    private ItemDisplayCollideListener itemDisplayCollideListener;
    private PlayerJoinListener playerJoinListener;
    private MurderMysteryGame murderMysteryGame;
    private boolean managerRegistered;

    public static MurderMystery getInstance() {
        return instance;
    }

    public static NamespacedKey CREATOR_KEY;
    public static NamespacedKey DETECTIVE_BOW_KEY;

    public MMGameManager getGameManager() {
        return gameManager;
    }

    public CorpseManager getCorpseManager() {
        return corpseManager;
    }

    public ZoneCreationManager getZoneCreationManager() {
        return zoneCreationManager;
    }

    @Override
    public void onEnable() {
        instance = this;
        itemUsedListener = new ItemUsedListener(zoneCreationManager);
        blockPlaceListener = new BlockPlaceListener();
        gameManager = new MMGameManager();
        corpseManager = new CorpseManager(this);
        zoneCreationManager = new ZoneCreationManager();
        playerLeaveListener = new OnPlayerLeaveListener();
        itemDisplayCollideListener = new ItemDisplayCollideListener();
        playerJoinListener = new PlayerJoinListener();
        getServer().getPluginManager().registerEvents(itemUsedListener, this);
        getServer().getPluginManager().registerEvents(blockPlaceListener, this);
        getServer().getPluginManager().registerEvents(playerLeaveListener, this);
        getServer().getPluginManager().registerEvents(itemDisplayCollideListener, this);
        getServer().getPluginManager().registerEvents(playerJoinListener, this);
        CREATOR_KEY = new NamespacedKey(this, "item_display_creator");
        DETECTIVE_BOW_KEY = new NamespacedKey(this, "detective_bow");
        new CollisionTask(this, 1L);
        saveDefaultConfig();
        registerCommands();
        handleConfig();
        handleNoCollisions();
        getServer().getPluginManager().registerEvents(this, this);
        getLogger().info("MurderMystery enabled!");
        MMSqlHandler.getInstance().init();
        if (getServer().getPluginManager().isPluginEnabled("MiniGameManager")) {
            ManagedMurderMystery.register(this, gameManager);
            managerRegistered = true;
        }
    }

    @Override
    public void onDisable() {
        if (managerRegistered && getServer().getPluginManager().isPluginEnabled("MiniGameManager")) {
            ManagedMurderMystery.unregister(this);
            managerRegistered = false;
        }
        if (gameManager != null && gameManager.hasActiveGame()) gameManager.StopGame();
        if (zoneCreationManager != null) {
            zoneCreationManager.cancelAllEditing();
            zoneCreationManager.clearObstructionHighlights();
        }
        corpseManager.removeAll();
        try {
            MMSqlHandler.getInstance().close();
        } catch (SQLException e) {
            getLogger().log(Level.SEVERE, "Failed to close the database connection", e);
        }
    }


    private void registerCommands() {
        Objects.requireNonNull(this.getCommand("mmstop")).setExecutor(new StopMurderMystery());
        Objects.requireNonNull(this.getCommand("mmnew")).setExecutor(new CreateNewMMZone());
        Objects.requireNonNull(this.getCommand("mmedit")).setExecutor(new MMZoneEditCommand());
    }

    private void handleConfig() {
        saveDefaultConfig();
        getConfig().options().copyDefaults(true);
        saveConfig();
        ConfigHandler.getInstance().loadConfigValues();
    }

    public void handleNoCollisions() {
        Scoreboard scoreboard = Bukkit.getScoreboardManager().getMainScoreboard();

        Team team = scoreboard.getTeam("noCollision");

        if (team == null) {
            team = scoreboard.registerNewTeam("noCollision");
        }

        team.setOption(Team.Option.COLLISION_RULE, Team.OptionStatus.NEVER);

        for (Player player : Bukkit.getOnlinePlayers()) {
            team.addEntry(player.getName());
        }
    }
}
