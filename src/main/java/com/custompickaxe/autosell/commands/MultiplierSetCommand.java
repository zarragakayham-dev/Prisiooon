package com.custompickaxe.autosell.commands;

import com.custompickaxe.CustomPickaxe;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * /multiplierset &lt;player&gt; &lt;multiplier&gt; &lt;reason&gt; — sets a
 * player's total multiplier to an exact value (replacing whatever they had),
 * clears their reason history, and seeds it with the new reason. Notifies
 * both sender and target.
 */
public class MultiplierSetCommand implements CommandExecutor {

    private final CustomPickaxe plugin;

    public MultiplierSetCommand(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("autosell.admin")) {
            sender.sendMessage("§cYou don't have permission to use this command!");
            return true;
        }
        if (args.length < 3) {
            sender.sendMessage("§cUsage: /" + label + " <player> <multiplier> <reason>");
            return true;
        }

        Player target = Bukkit.getPlayer(args[0]);
        if (target == null) {
            sender.sendMessage(plugin.getAutoSellConfigManager().getMessage("player-not-found"));
            return true;
        }

        double multiplier;
        try {
            multiplier = Double.parseDouble(args[1]);
            multiplier = Math.round(multiplier * 10.0) / 10.0;
        } catch (NumberFormatException e) {
            sender.sendMessage(plugin.getAutoSellConfigManager().getMessage("invalid-multiplier"));
            return true;
        }

        String reason = MultiplierGiveCommand.buildReason(args, 2);
        plugin.getAutoSellMultiplierManager().setMultiplier(target.getUniqueId(), multiplier, reason);

        String message = plugin.getAutoSellConfigManager().getMessage("multiplier-set")
                .replace("%player%", target.getName())
                .replace("%multiplier%", String.format("%.1f", multiplier));
        sender.sendMessage(message);

        String receivedMessage = plugin.getAutoSellConfigManager().getMessage("multiplier-received")
                .replace("%multiplier%", String.format("%.1f", multiplier))
                .replace("%reason%", plugin.getAutoSellConfigManager().colorize(reason));
        target.sendMessage(receivedMessage);
        return true;
    }
}
