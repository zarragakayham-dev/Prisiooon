package com.custompickaxe.commands;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.utils.ColorUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * /givefirstjoinpickaxe <player> — gives the specified player the exact same
 * starter pickaxe that is given on first join. Admin-only command.
 */
public class GiveFirstJoinPickaxeCommand implements CommandExecutor {
    private final CustomPickaxe plugin;

    public GiveFirstJoinPickaxeCommand(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("custompickaxe.admin")) {
            sender.sendMessage(ColorUtil.color("&cYou don't have permission."));
            return true;
        }
        if (args.length < 1) {
            sender.sendMessage(ColorUtil.color("&cUsage: /" + label + " <player>"));
            return true;
        }

        Player target = Bukkit.getPlayer(args[0]);
        if (target == null) {
            sender.sendMessage(ColorUtil.color("&cPlayer not found: &e" + args[0]));
            return true;
        }

        plugin.getPickaxeManager().giveStarterPickaxe(target);
        sender.sendMessage(ColorUtil.color("&aGave the first-join pickaxe to &e" + target.getName() + "&a."));
        return true;
    }
}
