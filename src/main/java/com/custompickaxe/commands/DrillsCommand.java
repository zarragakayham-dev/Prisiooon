package com.custompickaxe.commands;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.managers.DrillManager;
import com.custompickaxe.utils.ColorUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * /drills give <player> <drill_name> <amount>
 *
 * Gives the specified player the specified drill item with the correct
 * material, name, lore, and NBT metadata. Amount allows giving multiple
 * drills at once.
 */
public class DrillsCommand implements CommandExecutor {
    private final CustomPickaxe plugin;

    public DrillsCommand(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("custompickaxe.admin")) {
            sender.sendMessage(ColorUtil.color("&cYou don't have permission to use this command."));
            return true;
        }

        if (args.length < 4 || !args[0].equalsIgnoreCase("give")) {
            sender.sendMessage(ColorUtil.color("&7Usage: /drills give <player> <drill_name> <amount>"));
            return true;
        }

        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage(ColorUtil.color("&cPlayer not found: " + args[1]));
            return true;
        }

        String drillName = args[2];
        DrillManager.DrillDefinition def = plugin.getDrillManager().getDrill(drillName);
        if (def == null) {
            sender.sendMessage(ColorUtil.color("&cUnknown drill type: " + drillName));
            return true;
        }

        int amount;
        try {
            amount = Integer.parseInt(args[3]);
        } catch (NumberFormatException e) {
            sender.sendMessage(ColorUtil.color("&cInvalid amount: " + args[3]));
            return true;
        }
        if (amount < 1) amount = 1;

        ItemStack drillItem = plugin.getDrillManager().createDrillItem(drillName, amount);
        if (drillItem == null) {
            sender.sendMessage(ColorUtil.color("&cFailed to create drill item."));
            return true;
        }

        target.getInventory().addItem(drillItem);
        sender.sendMessage(ColorUtil.color("&aGave " + amount + "x " + def.name + " &ato " + target.getName() + "."));
        return true;
    }
}
