package com.custompickaxe.autosell.commands;

import com.custompickaxe.CustomPickaxe;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * /multipliers — opens the paginated "Your Multipliers" GUI for the executing
 * player. Console senders are rejected (no inventory to open).
 */
public class MultipliersCommand implements CommandExecutor {

    private final CustomPickaxe plugin;

    public MultipliersCommand(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("§cThis command can only be used by players!");
            return true;
        }
        plugin.getAutoSellMenuManager().openMenu((Player) sender, 0);
        return true;
    }
}
