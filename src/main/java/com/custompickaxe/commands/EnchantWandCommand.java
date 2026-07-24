package com.custompickaxe.commands;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.utils.ColorUtil;
import com.custompickaxe.utils.ItemBuilder;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * /enchantwand — gives the executing staff member the zone selection wand.
 * Permission: custompickaxe.staff
 */
public class EnchantWandCommand implements CommandExecutor {
    private final CustomPickaxe plugin;

    public EnchantWandCommand(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ColorUtil.color("&cThis command can only be run by a player."));
            return true;
        }
        Player player = (Player) sender;
        if (!player.hasPermission("custompickaxe.staff")) {
            player.sendMessage(ColorUtil.color("&cYou don't have permission."));
            return true;
        }

        String matName = plugin.getConfig().getString("wand.material", "STICK");
        Material mat = Material.matchMaterial(matName);
        if (mat == null) mat = Material.STICK;
        String name = plugin.getConfig().getString("wand.name", "&6&lEnchant Zone Wand");
        java.util.List<String> lore = plugin.getConfig().getStringList("wand.lore");

        ItemStack wand = new ItemBuilder(mat, 1, (short) 0).name(name).lore(lore).build();
        player.getInventory().addItem(wand);
        player.sendMessage(ColorUtil.color("&aYou have received the Enchant Zone Wand."));
        return true;
    }
}
