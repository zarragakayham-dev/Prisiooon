package com.custompickaxe.managers;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.data.PlayerData;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;

/**
 * Feature 1 — Visual pickaxe-level progress on the vanilla XP bar.
 *
 * The XP level number shown above the bar mirrors the player's current
 * pickaxe level, and the bar fill (0.0 - 1.0) represents progress toward
 * the next pickaxe level, based on the thresholds in pickaxe-levels.yml.
 *
 * This is purely visual: it only calls {@link Player#setLevel(int)} and
 * {@link Player#setExp(float)} and never touches the underlying XP total.
 * A repeating task keeps the display pinned so vanilla XP gains don't
 * visually override it.
 */
public class XPBarManager {
    private final CustomPickaxe plugin;

    public XPBarManager(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    /** Recompute and apply the XP bar display for a player. */
    public void refresh(Player player) {
        if (player == null) return;
        PlayerData data = plugin.getPlayerDataManager().getOrLoad(player.getUniqueId());
        int level = data.getPickaxeLevel();
        long blocks = data.getBlocksMined();

        long cur = thresholdForLevel(level);
        if (cur < 0) cur = 0;
        long next = thresholdForLevel(level + 1);

        float exp;
        if (next < 0) {
            // No further level defined → treat as maxed.
            exp = 1.0f;
        } else {
            long span = next - cur;
            if (span <= 0) {
                exp = 1.0f;
            } else {
                long into = blocks - cur;
                if (into < 0) into = 0;
                if (into > span) into = span;
                exp = (float) ((double) into / (double) span);
                if (exp < 0f) exp = 0f;
                if (exp > 1f) exp = 1f;
            }
        }

        player.setLevel(level);
        player.setExp(exp);
    }

    /**
     * Blocks required to REACH the given pickaxe level.
     * Level 1 is the starting level (0 blocks). Returns -1 if the level
     * is not defined in pickaxe-levels.yml (i.e. no such threshold).
     */
    private long thresholdForLevel(int level) {
        if (level <= 1) return 0;
        FileConfiguration cfg = plugin.getPickaxeLevelsConfig();
        ConfigurationSection levels = cfg.getConfigurationSection("levels");
        if (levels == null) return -1;
        int req = levels.getInt(String.valueOf(level) + ".blocks_required", -1);
        return req;
    }
}
