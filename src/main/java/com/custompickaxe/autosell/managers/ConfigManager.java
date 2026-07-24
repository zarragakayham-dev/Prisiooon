package com.custompickaxe.autosell.managers;

import com.custompickaxe.CustomPickaxe;
import org.bukkit.ChatColor;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;

/**
 * Loads and provides the AutoSell system's two configuration files:
 *   - autosell/autosellconfiguration.yml  (settings + messages)
 *   - autosell/menu.yml                   (multipliers GUI layout)
 *
 * Both are copied from the packaged resources on first run into the plugin's
 * data folder (under the `autosell/` subfolder, matching the resource layout),
 * then loaded as YamlConfiguration objects with the packaged defaults applied
 * as fallbacks so missing keys never throw.
 */
public class ConfigManager {

    private final CustomPickaxe plugin;
    private FileConfiguration config;
    private File configFile;
    private FileConfiguration menuConfig;
    private File menuFile;

    public ConfigManager(CustomPickaxe plugin) {
        this.plugin = plugin;
        setupConfigs();
    }

    private void setupConfigs() {
        // --- autosellconfiguration.yml (lives in the autosell/ subfolder) ---
        File autosellDir = new File(plugin.getDataFolder(), "autosell");
        if (!autosellDir.exists()) autosellDir.mkdirs();

        configFile = new File(autosellDir, "autosellconfiguration.yml");
        if (!configFile.exists()) {
            try {
                plugin.saveResource("autosell/autosellconfiguration.yml", false);
            } catch (IllegalArgumentException e) {
                // Resource not packaged — create an empty file as a fallback.
                try { configFile.createNewFile(); } catch (IOException ignored) {}
            }
        }
        config = YamlConfiguration.loadConfiguration(configFile);
        applyDefaults(config, configFile, "autosell/autosellconfiguration.yml");

        // --- menu.yml (also lives in the autosell/ subfolder) ---
        menuFile = new File(autosellDir, "menu.yml");
        if (!menuFile.exists()) {
            try {
                plugin.saveResource("autosell/menu.yml", false);
            } catch (IllegalArgumentException e) {
                try { menuFile.createNewFile(); } catch (IOException ignored) {}
            }
        }
        menuConfig = YamlConfiguration.loadConfiguration(menuFile);
        applyDefaults(menuConfig, menuFile, "autosell/menu.yml");
    }

    /** Load packaged-resource defaults and attach them to the live config. */
    private void applyDefaults(FileConfiguration live, File file, String resourcePath) {
        InputStream defConfigStream = plugin.getResource(resourcePath);
        if (defConfigStream != null) {
            YamlConfiguration defConfig = YamlConfiguration.loadConfiguration(new InputStreamReader(defConfigStream));
            live.setDefaults(defConfig);
        }
    }

    public FileConfiguration getConfig() {
        return config;
    }

    public FileConfiguration getMenuConfig() {
        return menuConfig;
    }

    public void reloadConfigs() {
        config = YamlConfiguration.loadConfiguration(configFile);
        applyDefaults(config, configFile, "autosell/autosellconfiguration.yml");
        reloadMenuConfig();
    }

    public void reloadMenuConfig() {
        menuConfig = YamlConfiguration.loadConfiguration(menuFile);
        applyDefaults(menuConfig, menuFile, "autosell/menu.yml");
    }

    public void saveMenuConfig() {
        try {
            menuConfig.save(menuFile);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save autosell/menu.yml: " + e.getMessage());
        }
    }

    /** Look up a message under messages.<path> and colorize it. */
    public String getMessage(String path) {
        return colorize(getConfig().getString("messages." + path, "&cMessage not found: " + path));
    }

    public String colorize(String message) {
        return ChatColor.translateAlternateColorCodes('&', message);
    }
}
