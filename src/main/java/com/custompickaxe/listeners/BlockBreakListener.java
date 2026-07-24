package com.custompickaxe.listeners;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.data.PlayerData;
import com.custompickaxe.enchants.CustomEnchant;
import com.custompickaxe.managers.WhispererManager;
import com.custompickaxe.utils.ColorUtil;
import com.custompickaxe.utils.NBTUtil;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Random;

/**
 * Core mining listener.
 *
 * On block break (with the custom pickaxe, inside a zone):
 *   1. Increment block count.
 *   2. Check block-reward milestones; execute once per milestone.
 *   3. Check pickaxe level thresholds; level up + execute rewards.
 *   4. Roll each custom enchantment and apply its effect.
 *   5. Rebuild pickaxe lore if anything changed.
 */
public class BlockBreakListener implements Listener {
    private final CustomPickaxe plugin;
    private final Random random = new Random();

    public BlockBreakListener(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        Block block = event.getBlock();

        // Only process if holding the custom pickaxe.
        ItemStack hand = player.getItemInHand();
        if (hand == null || !NBTUtil.isCustomPickaxe(hand)) return;

        // Enchantments only activate inside zones.
        boolean inZone = plugin.getZoneManager().isInAnyZone(block.getLocation());

        PlayerData data = plugin.getPlayerDataManager().getOrLoad(player.getUniqueId());

        // Always count the broken block itself toward progress.
        long newCount = data.getBlocksMined() + 1;
        data.setBlocksMined(newCount);

        // Track whether we need to rebuild the pickaxe lore at the end.
        boolean loreDirty = false;

        // --- Block-reward milestones ---
        ConfigurationSection rewards = plugin.getBlockRewardsConfig().getConfigurationSection("rewards");
        if (rewards != null) {
            for (String key : rewards.getKeys(false)) {
                int milestone;
                try { milestone = Integer.parseInt(key); } catch (NumberFormatException e) { continue; }
                if (newCount >= milestone && !data.getClaimedMilestones().contains(milestone)) {
                    data.getClaimedMilestones().add(milestone);
                    data.markDirty();
                    executeRewardSection(player, rewards.getConfigurationSection(key));
                }
            }
        }

        // --- Pickaxe level-up ---
        // Process levels in ascending order so crossing multiple thresholds
        // executes each intermediate level's rewards in sequence.
        ConfigurationSection levels = plugin.getPickaxeLevelsConfig().getConfigurationSection("levels");
        if (levels != null) {
            java.util.TreeSet<Integer> sortedLevels = new java.util.TreeSet<>();
            for (String key : levels.getKeys(false)) {
                try { sortedLevels.add(Integer.parseInt(key)); } catch (NumberFormatException ignored) {}
            }
            for (int targetLevel : sortedLevels) {
                if (targetLevel <= data.getPickaxeLevel()) continue;
                int required = levels.getInt(String.valueOf(targetLevel) + ".blocks_required", Integer.MAX_VALUE);
                if (newCount < required) break;
                data.setPickaxeLevel(targetLevel);
                String toggle = levels.getString(String.valueOf(targetLevel) + ".rewards-toggle", "enabled");
                if ("enabled".equalsIgnoreCase(toggle)) {
                    List<String> cmds = levels.getStringList(String.valueOf(targetLevel) + ".rewards");
                    for (String cmd : cmds) {
                        if (cmd == null) continue;
                        Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                                cmd.replace("%player%", player.getName()));
                    }
                }
                loreDirty = true;
            }
        }

        // --- Enchantment activation (only in zones) ---
        if (inZone) {
            // Start the per-player summary timer on first zone block break.
            plugin.getSummaryManager().startTimerIfNeeded(player);
            plugin.getSummaryManager().recordBlockBreak(player.getUniqueId());

            WhispererManager whispererManager = plugin.getWhispererManager();
            for (CustomEnchant ench : plugin.getEnchantManager().getEnchants()) {
                int level = data.getEnchantLevel(ench.getRawName());
                if (level <= 0) continue;

                // Whisperer-specific gating: cooldown + active-zombie restriction
                // are per player and apply before the chance roll.
                if (ench.getRawName().equals("Whisperer") && whispererManager != null) {
                    if (!whispererManager.canActivate(player)) {
                        whispererManager.notifyBlocked(player);
                        continue;
                    }
                }

                double chance = ench.finalChance(level);
                if (random.nextDouble() < chance) {
                    int extraBlocks = ench.onActivate(player, block, level);
                    if (ench.isCountBlocks() && extraBlocks > 0) {
                        // Count additional affected blocks toward progress.
                        data.setBlocksMined(data.getBlocksMined() + extraBlocks);
                    }
                }
            }
        }

        // Save data and refresh lore if needed.
        plugin.getPlayerDataManager().save(player.getUniqueId());
        if (loreDirty) {
            plugin.getPickaxeManager().updateHeldPickaxe(player);
        }
        // Feature 1 — keep the visual XP bar in sync after every block break.
        plugin.getXpBarManager().refresh(player);
    }

    /** Execute a block-reward section: send messages (if enabled) and dispatch console commands. */
    private void executeRewardSection(Player player, ConfigurationSection sec) {
        if (sec == null) return;
        boolean sendMessage = sec.getBoolean("message", false);
        if (sendMessage) {
            List<String> messages = sec.getStringList("messages");
            for (String m : messages) {
                player.sendMessage(ColorUtil.color(m.replace("%player%", player.getName())));
            }
        }
        List<String> commands = sec.getStringList("commands");
        for (String cmd : commands) {
            if (cmd == null) continue;
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                    cmd.replace("%player%", player.getName()));
        }
    }
}
