package dev.theycreeper.murdermystery;

import dev.theycreeper.murdermystery.commands.*;
import dev.theycreeper.murdermystery.model.MurderMysteryGame;
import dev.theycreeper.murdermystery.utils.ConfigHandler;
import dev.theycreeper.murdermystery.listeners.*;
import dev.theycreeper.murdermystery.manager.CorpseManager;
import dev.theycreeper.murdermystery.manager.MMGameManager;
import dev.theycreeper.murdermystery.manager.ManagedMurderMystery;
import dev.theycreeper.murdermystery.manager.ZoneCreationManager;
import dev.theycreeper.murdermystery.model.CollisionTask;
import dev.theycreeper.murdermystery.saving.SQLHandler;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.Objects;

public class MurderMystery extends JavaPlugin implements Listener {
    private static MurderMystery instance;
    private MMGameManager gameManager;
    private PartyManager partyManager;
    private CorpseManager corpseManager;
    private ServerTransferManager transferManager;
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

    public PartyManager getPartyManager() {
        return partyManager;
    }

    public ServerTransferManager getTransferManager() {
        return transferManager;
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
        partyManager = new PartyManager();
        corpseManager = new CorpseManager(this);
        transferManager = new ServerTransferManager(this);
        getServer().getMessenger().registerOutgoingPluginChannel(this, ServerTransferManager.CHANNEL);
        zoneCreationManager = new ZoneCreationManager();
        playerLeaveListener = new OnPlayerLeaveListener();
        itemDisplayCollideListener = new ItemDisplayCollideListener();
        playerJoinListener = new PlayerJoinListener();
        getServer().getPluginManager().registerEvents(itemUsedListener, this);
        getServer().getPluginManager().registerEvents(blockPlaceListener, this);
        getServer().getPluginManager().registerEvents(partyManager, this);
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
        SQLHandler.getInstance().init();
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
        WorldEditHelper.cancelPaste();
        if (gameManager != null && gameManager.hasActiveGame()) gameManager.StopGame();
        if (zoneCreationManager != null) {
            zoneCreationManager.cancelAllEditing();
            zoneCreationManager.clearObstructionHighlights();
        }
        corpseManager.removeAll();
    }


    private void registerCommands() {
        Objects.requireNonNull(this.getCommand("mmstart")).setExecutor(new StartMurderMystery());
        Objects.requireNonNull(this.getCommand("mmstop")).setExecutor(new StopMurderMystery());
        Objects.requireNonNull(this.getCommand("mmnew")).setExecutor(new CreateNewMMZone());
        Objects.requireNonNull(this.getCommand("mmedit")).setExecutor(new MMZoneEditCommand());
        Objects.requireNonNull(this.getCommand("mmupdatemaps")).setExecutor(new UpdateMapsCommand());
        Objects.requireNonNull(this.getCommand("mmverifymaps")).setExecutor(new VerifyMapsCommand());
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
