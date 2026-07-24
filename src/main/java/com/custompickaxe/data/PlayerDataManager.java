package com.custompickaxe.data;

import com.custompickaxe.CustomPickaxe;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages per-player YAML files under plugins/CustomPickaxe/players/<UUID>.yml.
 *
 * Data is cached in memory while the player is online and flushed to disk on
 * quit and on a periodic auto-save task. File writes are dispatched on the
 * main thread (Bukkit YAML is not thread-safe) but are infrequent enough that
 * this is acceptable; the periodic save uses a BukkitRunnable so the writes
 * are serialized with the tick loop.
 */
public class PlayerDataManager {
    private final CustomPickaxe plugin;
    private final File dataFolder;
    private final Map<UUID, PlayerData> cache = new ConcurrentHashMap<>();

    public PlayerDataManager(CustomPickaxe plugin) {
        this.plugin = plugin;
        this.dataFolder = new File(plugin.getDataFolder(), "players");
        if (!dataFolder.exists()) dataFolder.mkdirs();
    }

    /** Start the periodic auto-save task. */
    public void startAutoSave() {
        long intervalTicks = plugin.getConfig().getLong("auto-save-interval-seconds", 300L) * 20L;
        new BukkitRunnable() {
            @Override public void run() {
                saveAll();
            }
        }.runTaskTimer(plugin, intervalTicks, intervalTicks);
    }

    /** Load a player's data into memory (called on join). */
    public PlayerData load(UUID uuid) {
        File file = new File(dataFolder, uuid.toString() + ".yml");
        PlayerData data = new PlayerData();
        if (file.exists()) {
            try {
                FileConfiguration cfg = YamlConfiguration.loadConfiguration(file);
                data.setTokens(cfg.getLong("tokens", 0));
                data.setBlocksMined(cfg.getLong("blocks-mined", 0));
                data.setPickaxeLevel(cfg.getInt("pickaxe-level", 1));
                data.setReceivedFirstJoinPickaxe(cfg.getBoolean("received-first-join-pickaxe", false));

                loadClaimedMilestones(cfg, data);

                if (cfg.isConfigurationSection("enchantments")) {
                    for (String key : cfg.getConfigurationSection("enchantments").getKeys(false)) {
                        data.getEnchantments().put(key, cfg.getInt("enchantments." + key, 0));
                    }
                }
                if (cfg.isConfigurationSection("proc-message-toggle")) {
                    for (String key : cfg.getConfigurationSection("proc-message-toggle").getKeys(false)) {
                        String val = cfg.getString("proc-message-toggle." + key, "enabled");
                        data.setProcMessageEnabled(key, !"disabled".equalsIgnoreCase(val));
                    }
                }
            } catch (Throwable t) {
                plugin.getLogger().warning("Failed to load data for " + uuid + ": " + t.getMessage());
            }
        }
        data.setDirty(false);
        cache.put(uuid, data);
        return data;
    }

    /** Save a single player's data to disk. */
    public void save(UUID uuid) {
        PlayerData data = cache.get(uuid);
        if (data == null) return;
        File file = new File(dataFolder, uuid.toString() + ".yml");
        FileConfiguration cfg = new YamlConfiguration();
        cfg.set("tokens", data.getTokens());
        cfg.set("blocks-mined", data.getBlocksMined());
        cfg.set("pickaxe-level", data.getPickaxeLevel());
        cfg.set("received-first-join-pickaxe", data.isReceivedFirstJoinPickaxe());
        cfg.set("claimed-milestones", new java.util.ArrayList<>(data.getClaimedMilestones()));
        for (Map.Entry<String, Integer> e : data.getEnchantments().entrySet()) {
            cfg.set("enchantments." + e.getKey(), e.getValue());
        }
        for (Map.Entry<String, Boolean> e : data.getProcMessageToggles().entrySet()) {
            cfg.set("proc-message-toggle." + e.getKey(), e.getValue() ? "enabled" : "disabled");
        }
        try {
            cfg.save(file);
            data.setDirty(false);
        } catch (IOException e) {
            plugin.getLogger().warning("Failed to save data for " + uuid + ": " + e.getMessage());
        }
    }

    /** Save all cached players. */
    public void saveAll() {
        for (UUID uuid : cache.keySet()) save(uuid);
    }

    /** Remove a player from cache and persist their data (called on quit). */
    public void unload(UUID uuid) {
        save(uuid);
        cache.remove(uuid);
    }

    /** Get cached data for a player. Returns null if not loaded. */
    public PlayerData get(UUID uuid) { return cache.get(uuid); }

    /** Get cached data for an online player, loading if necessary. */
    public PlayerData getOrLoad(UUID uuid) {
        PlayerData data = cache.get(uuid);
        if (data == null) data = load(uuid);
        return data;
    }

    /** Get data for a possibly-offline player by reading their file directly (no cache). */
    public PlayerData getOffline(UUID uuid) {
        PlayerData cached = cache.get(uuid);
        if (cached != null) return cached;
        File file = new File(dataFolder, uuid.toString() + ".yml");
        PlayerData data = new PlayerData();
        if (file.exists()) {
            try {
                FileConfiguration cfg = YamlConfiguration.loadConfiguration(file);
                data.setTokens(cfg.getLong("tokens", 0));
                data.setBlocksMined(cfg.getLong("blocks-mined", 0));
                data.setPickaxeLevel(cfg.getInt("pickaxe-level", 1));
                data.setReceivedFirstJoinPickaxe(cfg.getBoolean("received-first-join-pickaxe", false));
                loadClaimedMilestones(cfg, data);
                if (cfg.isConfigurationSection("enchantments")) {
                    for (String key : cfg.getConfigurationSection("enchantments").getKeys(false)) {
                        data.getEnchantments().put(key, cfg.getInt("enchantments." + key, 0));
                    }
                }
                if (cfg.isConfigurationSection("proc-message-toggle")) {
                    for (String key : cfg.getConfigurationSection("proc-message-toggle").getKeys(false)) {
                        String val = cfg.getString("proc-message-toggle." + key, "enabled");
                        data.setProcMessageEnabled(key, !"disabled".equalsIgnoreCase(val));
                    }
                }
            } catch (Throwable t) {
                plugin.getLogger().warning("Failed to read offline data for " + uuid + ": " + t.getMessage());
            }
        }
        data.setDirty(false);
        return data;
    }

    /** Persist offline data directly to disk (used by token admin commands). */
    public void saveOffline(UUID uuid, PlayerData data) {
        if (cache.containsKey(uuid)) {
            // Player is online — just update the cache; it will be saved normally.
            cache.put(uuid, data);
            data.markDirty();
            save(uuid);
            return;
        }
        File file = new File(dataFolder, uuid.toString() + ".yml");
        FileConfiguration cfg = new YamlConfiguration();
        cfg.set("tokens", data.getTokens());
        cfg.set("blocks-mined", data.getBlocksMined());
        cfg.set("pickaxe-level", data.getPickaxeLevel());
        cfg.set("received-first-join-pickaxe", data.isReceivedFirstJoinPickaxe());
        cfg.set("claimed-milestones", new java.util.ArrayList<>(data.getClaimedMilestones()));
        for (Map.Entry<String, Integer> e : data.getEnchantments().entrySet()) {
            cfg.set("enchantments." + e.getKey(), e.getValue());
        }
        for (Map.Entry<String, Boolean> e : data.getProcMessageToggles().entrySet()) {
            cfg.set("proc-message-toggle." + e.getKey(), e.getValue() ? "enabled" : "disabled");
        }
        try {
            cfg.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Failed to save offline data for " + uuid + ": " + e.getMessage());
        }
    }

    public void shutdown() {
        saveAll();
        cache.clear();
    }

    /**
     * Load claimed-milestones from a player's config, supporting both the new
     * list format ([100, 500]) and the legacy !!set map format ({100: null}).
     */
    private void loadClaimedMilestones(FileConfiguration cfg, PlayerData data) {
        Object raw = cfg.get("claimed-milestones");
        if (raw == null) return;
        if (raw instanceof java.util.List) {
            for (Object o : (java.util.List<?>) raw) {
                try { data.getClaimedMilestones().add(Integer.parseInt(String.valueOf(o))); }
                catch (NumberFormatException ignored) {}
            }
        } else if (raw instanceof java.util.Map) {
            // Legacy !!set serialization: keys are the milestone values.
            for (Object key : ((java.util.Map<?, ?>) raw).keySet()) {
                try { data.getClaimedMilestones().add(Integer.parseInt(String.valueOf(key))); }
                catch (NumberFormatException ignored) {}
            }
        }
    }
}
