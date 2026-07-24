package com.custompickaxe.managers;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.utils.ColorUtil;
import com.custompickaxe.utils.ItemBuilder;
import com.custompickaxe.utils.NBTUtil;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Loads and manages bomb definitions from bombs.yml.
 *
 * Each bomb is keyed by a string ID and carries:
 *   - Flags controlling which post-explosion integrations run
 *     (pickaxe levels, TokenHammer, AutoSell).
 *   - Item appearance (material, name, lore, glowing shimmer).
 *   - Explosion behaviour (animation toggle, radius, entity launch).
 *
 * Bomb items are tagged with NBT keys so identification is reliable
 * and does not depend on display-name matching.
 */
public class BombManager {
    private static final String NBT_KEY = "custompickaxe.bomb";
    private static final String NBT_TYPE_KEY = "custompickaxe.bomb.type";

    private final CustomPickaxe plugin;
    private File file;
    private FileConfiguration config;
    private final Map<String, BombDefinition> bombs = new ConcurrentHashMap<>();

    public BombManager(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    /** (Re)load all bomb definitions from bombs.yml. */
    public void reload() {
        bombs.clear();
        file = new File(plugin.getDataFolder(), "bombs.yml");
        if (!file.exists()) plugin.saveResource("bombs.yml", false);
        config = YamlConfiguration.loadConfiguration(file);

        ConfigurationSection root = config.getConfigurationSection("bombs");
        if (root == null) {
            plugin.getLogger().warning("bombs.yml has no 'bombs' section.");
            return;
        }
        for (String key : root.getKeys(false)) {
            ConfigurationSection sec = root.getConfigurationSection(key);
            if (sec == null) continue;
            BombDefinition def = loadDefinition(key, sec);
            if (def != null) {
                bombs.put(key, def);
                plugin.getLogger().info("Loaded bomb: " + key);
            }
        }
    }

    private BombDefinition loadDefinition(String key, ConfigurationSection sec) {
        try {
            BombDefinition def = new BombDefinition();
            def.id = key;
            def.affectPickaxeLevels = sec.getBoolean("affect-pickaxe-levels", false);
            def.affectTokenhammer = sec.getBoolean("affect-tokenhammer", false);
            def.affectAutosell = sec.getBoolean("affect-autosell", false);

            ConfigurationSection item = sec.getConfigurationSection("item");
            if (item == null) {
                plugin.getLogger().warning("Bomb '" + key + "' missing 'item' section; skipping.");
                return null;
            }
            def.animation = item.getBoolean("animation", false);
            def.explosionRadius = Math.max(1, item.getInt("explosion-radius", 4));
            def.sendEntity = item.getBoolean("send-entity", true);
            def.name = item.getString("name", key);
            def.material = Material.matchMaterial(item.getString("material", "TNT"));
            if (def.material == null) def.material = Material.TNT;
            def.glowing = item.getBoolean("glowing", false);
            def.lore = item.getStringList("lore");
            return def;
        } catch (Throwable t) {
            plugin.getLogger().warning("Failed to load bomb '" + key + "': " + t.getMessage());
            return null;
        }
    }

    public BombDefinition getBomb(String id) { return bombs.get(id); }
    public Collection<BombDefinition> getAllBombs() { return bombs.values(); }

    /** Create a bomb ItemStack tagged with its bomb ID via NBT. */
    public ItemStack createBombItem(String bombId, int amount) {
        BombDefinition def = bombs.get(bombId);
        if (def == null) return null;

        ItemBuilder builder = new ItemBuilder(def.material, Math.max(1, amount), (short) 0)
                .name(def.name)
                .lore(def.lore);
        if (def.glowing) {
            builder.enchant(Enchantment.DURABILITY, 1);
        }
        ItemStack item = builder.build();

        if (def.glowing) {
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                meta.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ENCHANTS);
                item.setItemMeta(meta);
            }
        }

        item = NBTUtil.setStringNBT(item, NBT_KEY, "true");
        item = NBTUtil.setStringNBT(item, NBT_TYPE_KEY, bombId);
        return item;
    }

    /** Return the bomb ID encoded in the item's NBT, or null if not a bomb. */
    public String getBombType(ItemStack item) {
        if (item == null) return null;
        String isBomb = NBTUtil.getStringNBT(item, NBT_KEY);
        if (!"true".equals(isBomb)) return null;
        return NBTUtil.getStringNBT(item, NBT_TYPE_KEY);
    }

    public static class BombDefinition {
        public String id;
        public boolean affectPickaxeLevels;
        public boolean affectTokenhammer;
        public boolean affectAutosell;
        public boolean animation;
        public int explosionRadius;
        public boolean sendEntity;
        public String name;
        public Material material;
        public boolean glowing;
        public List<String> lore = new ArrayList<>();
    }
}
