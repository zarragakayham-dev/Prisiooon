package com.custompickaxe.autosell.commands;

import com.custompickaxe.CustomPickaxe;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;

/**
 * /autosellreload — reloads the AutoSell config files (autosellconfiguration.yml,
 * menu.yml), the sell-price table, and the multipliers table. Also flushes any
 * pending batched money so nothing is lost across the reload boundary.
 */
public class ReloadCommand implements CommandExecutor {

    private final CustomPickaxe plugin;

    public ReloadCommand(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("autosell.admin")) {
            sender.sendMessage("§cYou don't have permission to use this command!");
            return true;
        }

        // Flush pending payouts before reloading so no money is lost.
        plugin.getAutoSellMoneyBatchManager().forceProcessBatches();

        plugin.getAutoSellConfigManager().reloadConfigs();
        plugin.getAutoSellSellPriceManager().loadPrices();
        plugin.getAutoSellMultiplierManager().loadMultipliers();

        sender.sendMessage("§aAutoSellMultiplier has been reloaded successfully!");
        return true;
    }
}
