package com.custompickaxe.autosell.commands;

import com.custompickaxe.CustomPickaxe;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * /sellprice &lt;amount&gt; — sets the sell price of the item in the executing
 * player's hand (material + data) and saves the price table.
 */
public class SellPriceCommand implements CommandExecutor {

    private final CustomPickaxe plugin;

    public SellPriceCommand(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("§cThis command can only be used by players!");
            return true;
        }
        Player player = (Player) sender;
        if (!player.hasPermission("autosell.admin")) {
            player.sendMessage("§cYou don't have permission to use this command!");
            return true;
        }
        if (args.length < 1) {
            player.sendMessage("§cUsage: /sellprice <amount>");
            return true;
        }

        ItemStack itemInHand = player.getItemInHand();
        if (itemInHand == null || itemInHand.getType() == Material.AIR) {
            player.sendMessage(plugin.getAutoSellConfigManager().getMessage("no-item-in-hand"));
            return true;
        }

        double price;
        try {
            price = Double.parseDouble(args[0]);
        } catch (NumberFormatException e) {
            player.sendMessage(plugin.getAutoSellConfigManager().getMessage("invalid-amount"));
            return true;
        }

        Material material = itemInHand.getType();
        byte data = itemInHand.getData().getData();
        plugin.getAutoSellSellPriceManager().setSellPrice(material, data, price);

        String message = plugin.getAutoSellConfigManager().getMessage("sell-price-set")
                .replace("%material%", material.name())
                .replace("%price%", String.format("%.2f", price));
        player.sendMessage(message);
        return true;
    }
}
