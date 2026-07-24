package com.custompickaxe.autosell.managers;

import com.custompickaxe.CustomPickaxe;
import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * Loads/saves the block sell-price table from `sellprices.yml` in the plugin's
 * main data folder. Prices are keyed by "<MATERIAL>:<data>" so 1.8 block
 * variants (e.g. STAINED_CLAY:5) can have distinct prices.
 */
public class SellPriceManager {

    private final CustomPickaxe plugin;
    private final Map<String, Double> sellPrices;
    private File pricesFile;
    private FileConfiguration pricesConfig;

    public SellPriceManager(CustomPickaxe plugin) {
        this.plugin = plugin;
        this.sellPrices = new HashMap<>();
        setupPricesFile();
    }

    private void setupPricesFile() {
        File autosellDir = new File(plugin.getDataFolder(), "autosell");
        if (!autosellDir.exists()) autosellDir.mkdirs();
        pricesFile = new File(autosellDir, "sellprices.yml");
        if (!pricesFile.exists()) {
            try {
                pricesFile.createNewFile();
            } catch (IOException e) {
                plugin.getLogger().severe("Could not create autosell/sellprices.yml: " + e.getMessage());
            }
        }
        pricesConfig = YamlConfiguration.loadConfiguration(pricesFile);
    }

    public void loadPrices() {
        sellPrices.clear();
        if (pricesConfig.contains("prices")) {
            org.bukkit.configuration.ConfigurationSection sec = pricesConfig.getConfigurationSection("prices");
            if (sec != null) {
                for (String key : sec.getKeys(false)) {
                    double price = pricesConfig.getDouble("prices." + key);
                    sellPrices.put(key, price);
                }
            }
        }
        plugin.getLogger().info("Loaded " + sellPrices.size() + " sell prices.");
    }

    public void savePrices() {
        pricesConfig.set("prices", null);
        for (Map.Entry<String, Double> entry : sellPrices.entrySet()) {
            pricesConfig.set("prices." + entry.getKey(), entry.getValue());
        }
        try {
            pricesConfig.save(pricesFile);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save sellprices.yml: " + e.getMessage());
        }
    }

    public void setSellPrice(Material material, byte data, double price) {
        String key = key(material, data);
        sellPrices.put(key, price);
        savePrices();
    }

    public Double getSellPrice(Material material, byte data) {
        return sellPrices.get(key(material, data));
    }

    public boolean hasSellPrice(Material material, byte data) {
        return sellPrices.containsKey(key(material, data));
    }

    private String key(Material material, byte data) {
        return material.name() + ":" + data;
    }
}
