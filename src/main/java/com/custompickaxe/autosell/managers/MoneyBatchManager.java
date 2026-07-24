package com.custompickaxe.autosell.managers;

import com.custompickaxe.CustomPickaxe;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Batches money deposits for the AutoSell system. Instead of calling Vault
 * for every block broken, pending money is accumulated per player and flushed
 * every 10 ticks (0.5s) in a single deposit per player, drastically reducing
 * economy-plugin load while mining fast (e.g. with JackHammer layer breaks).
 *
 * A flush also sends the batched "block-sold-batch" message when enabled.
 */
public class MoneyBatchManager {

    private final CustomPickaxe plugin;
    private final Map<UUID, Double> pendingMoney;
    private final Map<UUID, Integer> blockCount;
    private int taskId = -1;

    public MoneyBatchManager(CustomPickaxe plugin) {
        this.plugin = plugin;
        this.pendingMoney = new HashMap<>();
        this.blockCount = new HashMap<>();
        startBatchTask();
    }

    /** Add money for one sold block to the player's pending batch. */
    public void addPendingMoney(UUID playerId, double amount) {
        if (amount <= 0) return;
        pendingMoney.put(playerId, pendingMoney.getOrDefault(playerId, 0.0) + amount);
        blockCount.put(playerId, blockCount.getOrDefault(playerId, 0) + 1);
    }

    public double getPendingMoney(UUID playerId) {
        return pendingMoney.getOrDefault(playerId, 0.0);
    }

    public int getBlockCount(UUID playerId) {
        return blockCount.getOrDefault(playerId, 0);
    }

    private void startBatchTask() {
        taskId = new BukkitRunnable() {
            @Override
            public void run() {
                processBatches();
            }
        }.runTaskTimer(plugin, 10L, 10L).getTaskId();
    }

    private void processBatches() {
        if (pendingMoney.isEmpty()) return;

        Map<UUID, Double> toProcess = new HashMap<>(pendingMoney);
        Map<UUID, Integer> countToProcess = new HashMap<>(blockCount);

        pendingMoney.clear();
        blockCount.clear();

        for (Map.Entry<UUID, Double> entry : toProcess.entrySet()) {
            UUID playerId = entry.getKey();
            double totalMoney = entry.getValue();
            int blocks = countToProcess.get(playerId);

            Player player = plugin.getServer().getPlayer(playerId);
            if (player != null && player.isOnline()) {
                plugin.getAutoSellEconomyManager().depositPlayer(player, totalMoney);

                String messageToggle = plugin.getAutoSellConfigManager().getConfig()
                        .getString("block-sold-message-toggle", "enabled");
                if (messageToggle.equalsIgnoreCase("enabled")) {
                    double multiplier = plugin.getAutoSellMultiplierManager().getMultiplier(playerId);
                    String message = plugin.getAutoSellConfigManager().getMessage("block-sold-batch")
                            .replace("%amount%", String.format("%.2f", totalMoney))
                            .replace("%blocks%", String.valueOf(blocks))
                            .replace("%multiplier%", String.format("%.1f", multiplier));
                    player.sendMessage(message);
                }
            } else {
                // Player offline — deposit via OfflinePlayer so they still get paid.
                OfflinePlayer offline = plugin.getServer().getOfflinePlayer(playerId);
                plugin.getAutoSellEconomyManager().depositPlayer(offline, totalMoney);
            }
        }
    }

    /** Force a flush — used on reload and disable. */
    public void forceProcessBatches() {
        processBatches();
    }

    /** Cancel the batch task — called on disable. */
    public void shutdown() {
        forceProcessBatches();
        if (taskId != -1) {
            plugin.getServer().getScheduler().cancelTask(taskId);
            taskId = -1;
        }
    }
}
