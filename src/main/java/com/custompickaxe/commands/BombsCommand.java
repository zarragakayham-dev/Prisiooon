package com.custompickaxe.commands;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.managers.BombManager;
import com.custompickaxe.utils.ColorUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * /bombs give <player> <bomb_id> <amount>
 *
 * Gives the specified player bomb items with the correct material,
 * name, lore, glowing effect, and NBT metadata.
 */
public class BombsCommand implements CommandExecutor {
    private final CustomPickaxe plugin;

    public BombsCommand(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("custompickaxe.admin")) {
            sender.sendMessage(ColorUtil.color("&cYou don't have permission to use this command."));
            return true;
        }

        if (args.length < 4 || !args[0].equalsIgnoreCase("give")) {
            sender.sendMessage(ColorUtil.color("&7Usage: /bombs give <player> <bomb_id> <amount>"));
            return true;
        }

        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage(ColorUtil.color("&cPlayer not found: " + args[1]));
            return true;
        }

        String bombId = args[2];
        BombManager.BombDefinition def = plugin.getBombManager().getBomb(bombId);
        if (def == null) {
            sender.sendMessage(ColorUtil.color("&cUnknown bomb type: " + bombId));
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

        ItemStack bombItem = plugin.getBombManager().createBombItem(bombId, amount);
        if (bombItem == null) {
            sender.sendMessage(ColorUtil.color("&cFailed to create bomb item."));
            return true;
        }

        target.getInventory().addItem(bombItem);
        sender.sendMessage(ColorUtil.color("&aGave " + amount + "x " + def.name + " &ato " + target.getName() + "."));
        return true;
    }
}
