package com.custompickaxe.commands;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.utils.ColorUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;

/**
 * /custompickaxe reload — reload all YAML configs without restarting.
 * Permission: custompickaxe.admin
 */
public class CustomPickaxeCommand implements CommandExecutor {
    private final CustomPickaxe plugin;

    public CustomPickaxeCommand(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("custompickaxe.admin")) {
            sender.sendMessage(ColorUtil.color("&cYou don't have permission."));
            return true;
        }
        if (args.length == 0 || !args[0].equalsIgnoreCase("reload")) {
            sender.sendMessage(ColorUtil.color("&e/" + label + " reload &7- Reload all configuration files."));
            return true;
        }
        plugin.reloadAll();
        sender.sendMessage(ColorUtil.color("&aCustomPickaxe configuration reloaded."));
        return true;
    }
}
