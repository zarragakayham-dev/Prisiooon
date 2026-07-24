package com.custompickaxe.managers;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.utils.ColorUtil;
import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.Vector;
import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.bukkit.BukkitWorld;
import com.sk89q.worldedit.schematic.ClipboardFormat;
import com.sk89q.worldedit.world.World;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * System 2 — Mine creation manager with template validation.
 *
 * Before creating a mine, validates that the requested schematic template is
 * fully configured in config.yml under templates.<schematicKey>. A template
 * is considered fully configured when it has:
 *   offsets.min.x / .y / .z
 *   offsets.max.x / .y / .z
 *   spawn.x / .y / .z / .yaw / .pitch
 *
 * If any key is missing or the section does not exist, mine creation is
 * cancelled and the player is sent the exact message:
 *   "§cMine not configurated! Please contact an admin"
 * A warning is logged to console.
 *
 * Created mines are persisted in mines.yml keyed by player UUID, storing the
 * absolute spawn Location so /mine tp can teleport the player back.
 */
public class MineManager {

    private final CustomPickaxe plugin;
    private final File minesFile;
    private FileConfiguration minesConfig;

    /** In-memory cache of player UUID -> mine spawn Location. */
    private final Map<UUID, Location> mineSpawns = new HashMap<>();

    public MineManager(CustomPickaxe plugin) {
        this.plugin = plugin;
        this.minesFile = new File(plugin.getDataFolder(), "mines.yml");
        if (!minesFile.exists()) {
            try { minesFile.createNewFile(); } catch (IOException ignored) {}
        }
        loadMines();
    }

    /** Load persisted mine spawns from mines.yml into the cache. */
    private void loadMines() {
        mineSpawns.clear();
        minesConfig = YamlConfiguration.loadConfiguration(minesFile);
        ConfigurationSection root = minesConfig.getConfigurationSection("mines");
        if (root == null) return;
        for (String uuidStr : root.getKeys(false)) {
            try {
                UUID uuid = UUID.fromString(uuidStr);
                String worldName = root.getString(uuidStr + ".world");
                double x = root.getDouble(uuidStr + ".x");
                double y = root.getDouble(uuidStr + ".y");
                double z = root.getDouble(uuidStr + ".z");
                float yaw = (float) root.getDouble(uuidStr + ".yaw");
                float pitch = (float) root.getDouble(uuidStr + ".pitch");
                if (worldName == null) continue;
                org.bukkit.World w = Bukkit.getWorld(worldName);
                if (w == null) continue;
                mineSpawns.put(uuid, new Location(w, x, y, z, yaw, pitch));
            } catch (Throwable ignored) {}
        }
    }

    /** Save a single mine spawn to mines.yml. */
    private void saveMine(UUID uuid, Location loc) {
        String path = "mines." + uuid + ".";
        minesConfig.set(path + "world", loc.getWorld().getName());
        minesConfig.set(path + "x", loc.getX());
        minesConfig.set(path + "y", loc.getY());
        minesConfig.set(path + "z", loc.getZ());
        minesConfig.set(path + "yaw", (double) loc.getYaw());
        minesConfig.set(path + "pitch", (double) loc.getPitch());
        try {
            minesConfig.save(minesFile);
        } catch (IOException e) {
            plugin.getLogger().severe("Failed to save mines.yml: " + e.getMessage());
        }
    }

    /**
     * Validate that the template is fully configured in config.yml.
     * Returns true if valid, false otherwise (and sends the player the
     * exact error message + logs a console warning).
     */
    public boolean validateTemplate(Player player, String schematicKey) {
        FileConfiguration cfg = plugin.getConfig();
        ConfigurationSection tmpl = cfg.getConfigurationSection("templates." + schematicKey);

        if (tmpl == null) {
            reject(player, schematicKey);
            return false;
        }

        if (!tmpl.contains("offsets.min.x") || !tmpl.contains("offsets.min.y") || !tmpl.contains("offsets.min.z")
                || !tmpl.contains("offsets.max.x") || !tmpl.contains("offsets.max.y") || !tmpl.contains("offsets.max.z")) {
            reject(player, schematicKey);
            return false;
        }

        if (!tmpl.contains("spawn.x") || !tmpl.contains("spawn.y") || !tmpl.contains("spawn.z")
                || !tmpl.contains("spawn.yaw") || !tmpl.contains("spawn.pitch")) {
            reject(player, schematicKey);
            return false;
        }

        return true;
    }

    private void reject(Player player, String schematicKey) {
        player.sendMessage(ColorUtil.color("&cMine not configurated! Please contact an admin"));
        plugin.getLogger().warning("[CustomPickaxe] Template '" + schematicKey + "' is not fully configured. Missing offsets or spawn.");
    }

    private File getSchematicsFolder() {
        return new File(plugin.getDataFolder(), "schematics");
    }

    private File findSchematic(File folder, String name) {
        File f = new File(folder, name);
        if (f.exists()) return f;
        f = new File(folder, name + ".schematic");
        if (f.exists()) return f;
        f = new File(folder, name + ".schem");
        if (f.exists()) return f;
        return null;
    }

    /**
     * Create a private mine for the player using the given schematic template.
     * Validates the template first; if validation fails, creation is cancelled
     * immediately and nothing is pasted.
     *
     * Pastes the schematic at the player's location, computes the absolute
     * spawn point from the template's spawn offset, stores it in mines.yml,
     * and teleports the player to the spawn.
     */
    public boolean createMine(final Player player, final String schematicKey) {
        if (!validateTemplate(player, schematicKey)) {
            return false;
        }

        File schematicsFolder = getSchematicsFolder();
        File schematicFile = findSchematic(schematicsFolder, schematicKey);
        if (schematicFile == null || !schematicFile.exists()) {
            player.sendMessage(ColorUtil.color("&cSchematic file '&e" + schematicKey + "&c' not found."));
            return false;
        }

        final Location base = player.getLocation().clone();
        final File finalSchematicFile = schematicFile;
        final FileConfiguration cfg = plugin.getConfig();
        final String baseKey = "templates." + schematicKey + ".";

        final double spawnX = base.getX() + cfg.getDouble(baseKey + "spawn.x");
        final double spawnY = base.getY() + cfg.getDouble(baseKey + "spawn.y");
        final double spawnZ = base.getZ() + cfg.getDouble(baseKey + "spawn.z");
        final float spawnYaw = (float) cfg.getDouble(baseKey + "spawn.yaw");
        final float spawnPitch = (float) cfg.getDouble(baseKey + "spawn.pitch");

        player.sendMessage(ColorUtil.color("&aCreating your mine from template '&e" + schematicKey + "&a'..."));

        new BukkitRunnable() {
            @Override
            public void run() {
                try {
                    pasteSchematic(finalSchematicFile, base);
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        Location spawn = new Location(base.getWorld(), spawnX, spawnY, spawnZ, spawnYaw, spawnPitch);
                        mineSpawns.put(player.getUniqueId(), spawn);
                        saveMine(player.getUniqueId(), spawn);

                        player.teleport(spawn);
                        player.sendMessage(ColorUtil.color("&aYour mine has been created! You can return with &e/mine tp&a."));
                    });
                } catch (final Throwable t) {
                    Bukkit.getScheduler().runTask(plugin, () ->
                            player.sendMessage(ColorUtil.color("&cFailed to create mine: " + t.getMessage())));
                }
            }
        }.runTaskAsynchronously(plugin);

        return true;
    }

    /** Paste a schematic at the given Bukkit location using WorldEdit. Off-main-thread only. */
    private void pasteSchematic(File schematicFile, Location base) throws Exception {
        World weWorld = new BukkitWorld(base.getWorld());
        Vector pasteAt = new Vector(base.getBlockX(), base.getBlockY(), base.getBlockZ());

        ClipboardFormat format = ClipboardFormat.findByFile(schematicFile);
        if (format == null) {
            format = ClipboardFormat.SCHEMATIC;
        }

        try (EditSession editSession = WorldEdit.getInstance().getEditSessionFactory().getEditSession(weWorld, -1)) {
            format.load(schematicFile).paste(editSession, pasteAt, false);
        }
    }

    /**
     * Teleport the player to their mine's spawn point.
     * Returns true if the player has a mine, false otherwise.
     * If the mine has no spawn set, sends the exact message:
     *   "§cMine not configurated! Please contact an admin"
     */
    public boolean teleportToMine(Player player) {
        Location spawn = mineSpawns.get(player.getUniqueId());
        if (spawn == null) {
            player.sendMessage(ColorUtil.color("&cYou don't have a mine yet. Use &e/pmine create <schematicKey>&c first."));
            return false;
        }
        player.teleport(spawn);
        player.sendMessage(ColorUtil.color("&aTeleported to your mine!"));
        return true;
    }

    /** Reload mines from disk. */
    public void reload() {
        loadMines();
    }
}
