package dev.theycreeper.murdermystery.utils;

import dev.theycreeper.murdermystery.MurderMystery;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.List;

public class ConfigHandler {

    private static ConfigHandler instance;

    private List<String> allowedMaterials;
    private int minGoldForBow, minPlayerForGame, queueTime;
    private boolean mysql, proxyEnabled;
    private String destinationServer;
    private int transferTimeoutSeconds;
    private String ip, name, username, password, serverType;

    public static ConfigHandler getInstance() {
        if (instance == null) instance = new ConfigHandler();
        return instance;
    }

    public void loadConfigValues() {
        MurderMystery.getInstance().reloadConfig();
        FileConfiguration config = MurderMystery.getInstance().getConfig();
        // general game settings
        minGoldForBow = config.getInt("min-gold-for-bow", 10);
        allowedMaterials = config.getStringList("sword-types");
        minPlayerForGame = config.getInt("min-player");
        queueTime = config.getInt("queue-time");
        // mysql config
        mysql = config.getBoolean("mysql.enabled", false);
        ip = config.getString("mysql.ip");
        name = config.getString("mysql.name");
        username = config.getString("mysql.username");
        password = config.getString("mysql.password");
        serverType = config.getString("server-type");
        proxyEnabled = config.getBoolean("proxy.enabled", false);
        destinationServer = config.getString("proxy.destination-server", "minigame");
        transferTimeoutSeconds = Math.max(1, config.getInt("proxy.transfer-timeout", 15));

    }

    public int getMinGoldForBow() {
        return minGoldForBow;
    }

    public List<String> getAllowedMaterials() {
        return allowedMaterials;
    }

    public String getIp() {
        return ip;
    }

    public String getName() {
        return name;
    }

    public String getUsername() {
        return username;
    }

    public String getPassword() {
        return password;
    }

    public String getServerType() {
        return serverType;
    }

    public boolean isUsingMysql() {
        return mysql;
    }

    public int getQueueTime() {
        return queueTime;
    }

    public int getMinPlayerCount() {
        return minPlayerForGame;
    }

    public boolean isProxyEnabled() {
        return proxyEnabled;
    }

    public String getDestinationServer() {
        return destinationServer;
    }

    public int getTransferTimeoutSeconds() {
        return transferTimeoutSeconds;
    }
}
