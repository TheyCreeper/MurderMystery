package dev.theycreeper.murdermystery.utils;

import dev.theycreeper.murdermystery.MurderMystery;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.List;

public class ConfigHandler {

    private static ConfigHandler instance;

    private List<String> allowedMaterials;
    private int minGoldForBow, minPlayerForGame;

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
    }

    public int getMinGoldForBow() {
        return minGoldForBow;
    }

    public List<String> getAllowedMaterials() {
        return allowedMaterials;
    }

    public int getMinPlayerCount() {
        return minPlayerForGame;
    }

}
