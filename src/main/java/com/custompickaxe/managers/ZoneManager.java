package com.custompickaxe.managers;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.utils.ColorUtil;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Manages enchantment zones defined by the staff wand.
 *
 * A zone is an axis-aligned box between two corners (possibly across worlds
 * are NOT supported by a single zone, but each zone stores its own world UID
 * so different zones can live in different worlds). A block location is
 * "inside" a zone if it shares the zone's world and falls within the box
 * bounds (inclusive).
 */
public class ZoneManager {
    private final CustomPickaxe plugin;
    private final File file;
    private FileConfiguration config;
    private final List<Zone> zones = new ArrayList<>();
    private int nextId = 1;

    /** A single enchantment zone. */
    public static class Zone {
        public final int id;
        public final UUID worldUid;
        public final int minX, minY, minZ, maxX, maxY, maxZ;
        public Zone(int id, UUID worldUid, int x1, int y1, int z1, int x2, int y2, int z2) {
            this.id = id;
            this.worldUid = worldUid;
            this.minX = Math.min(x1, x2); this.maxX = Math.max(x1, x2);
            this.minY = Math.min(y1, y2); this.maxY = Math.max(y1, y2);
            this.minZ = Math.min(z1, z2); this.maxZ = Math.max(z1, z2);
        }
        public boolean contains(Location loc) {
            if (loc.getWorld() == null) return false;
            if (!loc.getWorld().getUID().equals(worldUid)) return false;
            int x = loc.getBlockX(), y = loc.getBlockY(), z = loc.getBlockZ();
            return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
        }
    }

    /** Per-player corner selection state for the wand. */
    public static class Selection {
        public Location corner1;
        public Location corner2;
    }

    private final Map<UUID, Selection> selections = new HashMap<>();

    public ZoneManager(CustomPickaxe plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "zones.yml");
        if (!file.exists()) {
            try { file.createNewFile(); } catch (IOException ignored) {}
        }
        reload();
    }

    public void reload() {
        zones.clear();
        config = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection sec = config.getConfigurationSection("zones");
        int highest = 0;
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                try {
                    int id = Integer.parseInt(key);
                    String worldUidStr = sec.getString(key + ".world");
                    if (worldUidStr == null) continue;
                    UUID worldUid = UUID.fromString(worldUidStr);
                    int x1 = sec.getInt(key + ".x1"), y1 = sec.getInt(key + ".y1"), z1 = sec.getInt(key + ".z1");
                    int x2 = sec.getInt(key + ".x2"), y2 = sec.getInt(key + ".y2"), z2 = sec.getInt(key + ".z2");
                    zones.add(new Zone(id, worldUid, x1, y1, z1, x2, y2, z2));
                    if (id > highest) highest = id;
                } catch (Throwable ignored) {}
            }
        }
        nextId = highest + 1;
    }

    public Selection getSelection(Player p) {
        return selections.computeIfAbsent(p.getUniqueId(), k -> new Selection());
    }

    public void clearSelection(Player p) {
        selections.remove(p.getUniqueId());
    }

    /** Save a new zone from a player's two corners. Returns the assigned id, or -1 if corners missing. */
    public int saveZone(Player p) {
        Selection sel = getSelection(p);
        if (sel.corner1 == null || sel.corner2 == null) return -1;
        if (sel.corner1.getWorld() == null || sel.corner2.getWorld() == null) return -1;
        if (!sel.corner1.getWorld().getUID().equals(sel.corner2.getWorld().getUID())) return -1;

        int id = nextId++;
        Zone zone = new Zone(id, sel.corner1.getWorld().getUID(),
                sel.corner1.getBlockX(), sel.corner1.getBlockY(), sel.corner1.getBlockZ(),
                sel.corner2.getBlockX(), sel.corner2.getBlockY(), sel.corner2.getBlockZ());
        zones.add(zone);

        String path = "zones." + id + ".";
        config.set(path + "world", zone.worldUid.toString());
        config.set(path + "x1", sel.corner1.getBlockX());
        config.set(path + "y1", sel.corner1.getBlockY());
        config.set(path + "z1", sel.corner1.getBlockZ());
        config.set(path + "x2", sel.corner2.getBlockX());
        config.set(path + "y2", sel.corner2.getBlockY());
        config.set(path + "z2", sel.corner2.getBlockZ());
        try {
            config.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Failed to save zones.yml: " + e.getMessage());
        }
        clearSelection(p);
        return id;
    }

    /** Check if a location falls within any defined zone. */
    public boolean isInAnyZone(Location loc) {
        for (Zone z : zones) if (z.contains(loc)) return true;
        return false;
    }

    /** Return the first zone containing the given location, or null if none. */
    public Zone getZoneAt(Location loc) {
        for (Zone z : zones) if (z.contains(loc)) return z;
        return null;
    }

    public List<Zone> getZones() { return zones; }
}
