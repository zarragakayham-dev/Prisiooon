package com.custompickaxe.managers;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.enchants.CustomEnchant;
import com.custompickaxe.enchants.JackHammer;
import com.custompickaxe.enchants.TokenHammer;
import com.custompickaxe.enchants.Whisperer;
import com.custompickaxe.enchants.Speed;
import com.custompickaxe.enchants.Haste;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Loads and registers all custom enchantments from the `enchants/` folder.
 *
 * Each .yml file in the folder is loaded and paired with a Java subclass of
 * CustomEnchant. The mapping from raw-name → enchant class is hardcoded here
 * (extensible: add new enchant classes and register them below).
 */
public class EnchantManager {
    private final CustomPickaxe plugin;
    private final File folder;
    private final Map<String, CustomEnchant> enchants = new LinkedHashMap<>();

    public EnchantManager(CustomPickaxe plugin) {
        this.plugin = plugin;
        this.folder = new File(plugin.getDataFolder(), "enchants");
        if (!folder.exists()) folder.mkdirs();
    }

    /** Reload all enchantment definitions from disk. */
    public void reload() {
        enchants.clear();
        File[] files = folder.listFiles((d, name) -> name.endsWith(".yml"));
        if (files == null || files.length == 0) {
            // Extract default enchant(s) from resources.
            saveDefaultEnchant("TokenHammer.yml");
            saveDefaultEnchant("JackHammer.yml");
            saveDefaultEnchant("Whisperer.yml");
            files = folder.listFiles((d, name) -> name.endsWith(".yml"));
        }
        if (files == null) return;

        for (File f : files) {
            try {
                FileConfiguration cfg = YamlConfiguration.loadConfiguration(f);
                String rawName = cfg.getString("Item-In-GUI.raw-name");
                if (rawName == null) {
                    plugin.getLogger().warning("Enchant file " + f.getName() + " missing raw-name; skipping.");
                    continue;
                }
                CustomEnchant enchant = createEnchant(rawName);
                if (enchant == null) {
                    plugin.getLogger().warning("No Java class registered for enchant '" + rawName + "' in " + f.getName() + "; skipping.");
                    continue;
                }
                enchant.setConfig(cfg);
                enchants.put(rawName, enchant);
                plugin.getLogger().info("Loaded enchant: " + rawName + " (" + f.getName() + ")");
            } catch (Throwable t) {
                plugin.getLogger().warning("Failed to load enchant file " + f.getName() + ": " + t.getMessage());
            }
        }
    }

    /** Instantiate the Java class for a given raw-name. Add new enchants here. */
    private CustomEnchant createEnchant(String rawName) {
        switch (rawName) {
            case "TokenHammer": return new TokenHammer();
            case "JackHammer": return new JackHammer();
            case "Whisperer": return new Whisperer();
            case "Speed": return new Speed();
            case "Haste": return new Haste();
            default: return null;
        }
    }

    private void saveDefaultEnchant(String name) {
        File target = new File(folder, name);
        if (!target.exists()) {
            try {
                plugin.saveResource("enchants/" + name, false);
            } catch (Throwable ignored) {}
        }
    }

    public CustomEnchant getEnchant(String rawName) { return enchants.get(rawName); }

    public Collection<CustomEnchant> getEnchants() { return enchants.values(); }

    public boolean isRegistered(String rawName) { return enchants.containsKey(rawName); }
}
