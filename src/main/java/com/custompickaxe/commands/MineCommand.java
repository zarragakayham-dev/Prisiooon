package com.custompickaxe.commands;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.utils.ColorUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * /mine — player-facing private mines command.
 *
 *   /mine tp — teleport to your mine's spawn point.
 *
 * The spawn must have been set during admin editor configuration
 * (/pmine admineditor setspawn) and the mine created with /pmine create.
 * If no mine exists, the player is told to create one first.
 */
public class MineCommand implements CommandExecutor {

    private final CustomPickaxe plugin;

    public MineCommand(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ColorUtil.color("&cThis command can only be used by players!"));
            return true;
        }

        Player player = (Player) sender;

        if (args.length == 0 || args[0].equalsIgnoreCase("tp")) {
            plugin.getMineManager().teleportToMine(player);
            return true;
        }

        sendUsage(player, label);
        return true;
    }

    private void sendUsage(Player player, String label) {
        player.sendMessage(ColorUtil.color("&6Private Mines commands:"));
        player.sendMessage(ColorUtil.color("&e/" + label + " tp &7- Teleport to your mine"));
    }
}
