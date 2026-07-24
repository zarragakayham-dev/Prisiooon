package com.custompickaxe.admin;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.utils.ColorUtil;
import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.LocalSession;
import com.sk89q.worldedit.Vector;
import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.bukkit.BukkitPlayer;
import com.sk89q.worldedit.bukkit.BukkitWorld;
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.regions.Region;
import com.sk89q.worldedit.schematic.ClipboardFormat;
import com.sk89q.worldedit.world.World;
import org.bukkit.Bukkit;
import org.bukkit.Location;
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
 * Manages active AdminSession instances (one per admin UUID).
 *
 * System 1 — Admin Editor: an interactive in-game flow that lets an admin
 * configure the mine hole offsets and spawn point for a schematic template.
 * Uses the WorldEdit 6 API (LocalSession, Region, ClipboardFormat).
 *
 * All WorldEdit operations (paste, fill with AIR) run asynchronously via
 * BukkitRunnable.runTaskAsynchronously. Bukkit API calls (messages) are
 * scheduled back on the main thread via Bukkit.getScheduler().runTask.
 */
public class AdminEditorManager {

    private final CustomPickaxe plugin;
    private final Map<UUID, AdminSession> sessions = new HashMap<>();

    public AdminEditorManager(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    public boolean hasSession(UUID uuid) {
        return sessions.containsKey(uuid);
    }

    public AdminSession getSession(UUID uuid) {
        return sessions.get(uuid);
    }

    public void removeSession(UUID uuid) {
        sessions.remove(uuid);
    }

    private File getSchematicsFolder() {
        return new File(plugin.getDataFolder(), "schematics");
    }

    /**
     * createSession — validate the schematic file exists, paste it at the
     * admin's current location using WorldEdit asynchronously, store the paste
     * location as baseLocation, and instruct the admin to use the WE wand.
     */
    public void createSession(final Player player, final String schematicName) {
        if (hasSession(player.getUniqueId())) {
            player.sendMessage(ColorUtil.color("&cYou already have an active editor session. Run &e/pmine admineditor done &cfirst."));
            return;
        }

        File schematicsFolder = getSchematicsFolder();
        File schematicFile = findSchematic(schematicsFolder, schematicName);
        if (schematicFile == null || !schematicFile.exists()) {
            player.sendMessage(ColorUtil.color("&cSchematic '&e" + schematicName + "&c' not found in &eplugins/CustomPickaxe/schematics/&c."));
            return;
        }

        final Location base = player.getLocation().clone();
        final File finalSchematicFile = schematicFile;

        player.sendMessage(ColorUtil.color("&aPasting schematic '&e" + schematicName + "&a' at your location..."));

        new BukkitRunnable() {
            @Override
            public void run() {
                try {
                    pasteSchematic(finalSchematicFile, base);
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        AdminSession session = new AdminSession(player.getUniqueId(), schematicName, base);
                        sessions.put(player.getUniqueId(), session);
                        player.sendMessage(ColorUtil.color("&aSchematic pasted successfully!"));
                        player.sendMessage(ColorUtil.color("&7Now use the &ewooden axe &7(WorldEdit wand) to select &epos1 &7and &epos2 &7of the mine hole."));
                        player.sendMessage(ColorUtil.color("&7Stand at the spawn point and run &e/pmine admineditor setspawn&7, then &e/pmine admineditor done&7."));
                    });
                } catch (final Throwable t) {
                    Bukkit.getScheduler().runTask(plugin, () ->
                            player.sendMessage(ColorUtil.color("&cFailed to paste schematic: " + t.getMessage())));
                }
            }
        }.runTaskAsynchronously(plugin);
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
     * setSpawn — require an active session, compute the relative offset
     * (playerLocation - baseLocation), and store it in the session.
     */
    public void setSpawn(Player player) {
        AdminSession session = getSession(player.getUniqueId());
        if (session == null) {
            player.sendMessage(ColorUtil.color("&cYou have no active editor session. Run &e/pmine admineditor create <schematic>&c first."));
            return;
        }

        Location base = session.getBaseLocation();
        Location loc = player.getLocation();
        double dx = loc.getX() - base.getX();
        double dy = loc.getY() - base.getY();
        double dz = loc.getZ() - base.getZ();
        float yaw = loc.getYaw();
        float pitch = loc.getPitch();

        session.setSpawnOffset(new AdminSession.SpawnOffset(dx, dy, dz, yaw, pitch));
        player.sendMessage(ColorUtil.color("&aSpawn point saved! &7(offset: &e" + String.format("%.2f", dx) + ", " + String.format("%.2f", dy) + ", " + String.format("%.2f", dz) + "&7)"));
    }

    /**
     * finishSession — read the admin's current WorldEdit selection, compute
     * min/max offsets relative to baseLocation, save to config.yml under
     * templates.<schematicName>, then asynchronously clean up the pasted
     * region (fill with AIR) and remove the session.
     */
    public void finishSession(final Player player) {
        final AdminSession session = getSession(player.getUniqueId());
        if (session == null) {
            player.sendMessage(ColorUtil.color("&cYou have no active editor session. Run &e/pmine admineditor create <schematic>&c first."));
            return;
        }

        World weWorld = new BukkitWorld(player.getWorld());
        LocalSession localSession;
        Region region;
        try {
            localSession = WorldEdit.getInstance().getSessionManager().get(new BukkitPlayer(player));
            region = localSession.getSelection(weWorld);
        } catch (Throwable t) {
            player.sendMessage(ColorUtil.color("&cPlease select the two corners of the mine hole with the WorldEdit wand before finishing."));
            return;
        }

        if (region == null) {
            player.sendMessage(ColorUtil.color("&cPlease select the two corners of the mine hole with the WorldEdit wand before finishing."));
            return;
        }

        Vector min = region.getMinimumPoint();
        Vector max = region.getMaximumPoint();
        Location base = session.getBaseLocation();

        int minX = min.getBlockX() - base.getBlockX();
        int minY = min.getBlockY() - base.getBlockY();
        int minZ = min.getBlockZ() - base.getBlockZ();
        int maxX = max.getBlockX() - base.getBlockX();
        int maxY = max.getBlockY() - base.getBlockY();
        int maxZ = max.getBlockZ() - base.getBlockZ();

        saveTemplateConfig(session.getSchematicName(), minX, minY, minZ, maxX, maxY, maxZ, session.getSpawnOffset());

        player.sendMessage(ColorUtil.color("&aTemplate '&e" + session.getSchematicName() + "&a' saved to config.yml!"));
        player.sendMessage(ColorUtil.color("&7Cleaning up the pasted schematic..."));

        final Vector finalMin = min;
        final Vector finalMax = max;
        final World finalWeWorld = weWorld;

        new BukkitRunnable() {
            @Override
            public void run() {
                try {
                    fillWithAir(finalWeWorld, finalMin, finalMax);
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        removeSession(player.getUniqueId());
                        player.sendMessage(ColorUtil.color("&aCleanup complete! Editor session finished."));
                    });
                } catch (final Throwable t) {
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        removeSession(player.getUniqueId());
                        player.sendMessage(ColorUtil.color("&cCleanup failed: " + t.getMessage() + " &7(session removed anyway)"));
                    });
                }
            }
        }.runTaskAsynchronously(plugin);
    }

    /** Fill a cuboid region with AIR using WorldEdit. Off-main-thread only. */
    private void fillWithAir(World weWorld, Vector min, Vector max) throws Exception {
        try (EditSession editSession = WorldEdit.getInstance().getEditSessionFactory().getEditSession(weWorld, -1)) {
            Region region = new CuboidRegion(weWorld, min, max);
            editSession.setBlocks(region, new com.sk89q.worldedit.blocks.BaseBlock(0));
        }
    }

    /** Save the template configuration to config.yml under templates.<schematicName>. */
    private void saveTemplateConfig(String schematicName, int minX, int minY, int minZ,
                                    int maxX, int maxY, int maxZ,
                                    AdminSession.SpawnOffset spawn) {
        File configFile = new File(plugin.getDataFolder(), "config.yml");
        FileConfiguration cfg = YamlConfiguration.loadConfiguration(configFile);

        String base = "templates." + schematicName + ".";
        cfg.set(base + "offsets.min.x", minX);
        cfg.set(base + "offsets.min.y", minY);
        cfg.set(base + "offsets.min.z", minZ);
        cfg.set(base + "offsets.max.x", maxX);
        cfg.set(base + "offsets.max.y", maxY);
        cfg.set(base + "offsets.max.z", maxZ);

        if (spawn != null) {
            cfg.set(base + "spawn.x", spawn.getX());
            cfg.set(base + "spawn.y", spawn.getY());
            cfg.set(base + "spawn.z", spawn.getZ());
            cfg.set(base + "spawn.yaw", (double) spawn.getYaw());
            cfg.set(base + "spawn.pitch", (double) spawn.getPitch());
        }

        try {
            cfg.save(configFile);
        } catch (IOException e) {
            plugin.getLogger().severe("Failed to save template config: " + e.getMessage());
        }

        plugin.reloadConfig();
    }

    /** Locate a schematic file by name, trying exact, .schematic, and .schem extensions. */
    private File findSchematic(File folder, String name) {
        if (!folder.exists()) return null;
        File f = new File(folder, name);
        if (f.exists()) return f;
        f = new File(folder, name + ".schematic");
        if (f.exists()) return f;
        f = new File(folder, name + ".schem");
        if (f.exists()) return f;
        return null;
    }
}
