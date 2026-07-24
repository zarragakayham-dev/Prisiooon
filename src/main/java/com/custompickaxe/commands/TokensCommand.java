package com.custompickaxe.commands;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.utils.ColorUtil;
import com.custompickaxe.utils.NumberUtil;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.UUID;

/**
 * /tokens — built-in token economy.
 *
 *   /tokens give <player> <amount>   (custompickaxe.tokens.admin)
 *   /tokens take <player> <amount>   (custompickaxe.tokens.admin)
 *   /tokens balance [player]         (none for self, admin for others)
 */
public class TokensCommand implements CommandExecutor {
    private final CustomPickaxe plugin;

    public TokensCommand(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sendUsage(sender, label);
            return true;
        }

        String sub = args[0].toLowerCase();

        switch (sub) {
            case "give":
            case "take":
                return handleGiveTake(sender, label, sub, args);
            case "balance":
                return handleBalance(sender, args);
            default:
                sendUsage(sender, label);
                return true;
        }
    }

    private boolean handleGiveTake(CommandSender sender, String label, String sub, String[] args) {
        if (!sender.hasPermission("custompickaxe.tokens.admin")) {
            sender.sendMessage(ColorUtil.color("&cYou don't have permission."));
            return true;
        }
        if (args.length < 3) {
            sender.sendMessage(ColorUtil.color("&cUsage: /" + label + " " + sub + " <player> <amount>"));
            return true;
        }
        OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
        if (target == null || (target.getUniqueId() == null)) {
            sender.sendMessage(ColorUtil.color("&cPlayer not found."));
            return true;
        }
        long amount;
        try { amount = Long.parseLong(args[2]); } catch (NumberFormatException e) {
            sender.sendMessage(ColorUtil.color("&cInvalid amount."));
            return true;
        }
        if (amount < 0) {
            sender.sendMessage(ColorUtil.color("&cAmount must be positive."));
            return true;
        }
        UUID uuid = target.getUniqueId();
        if (sub.equals("give")) {
            plugin.getTokenManager().addTokensOffline(uuid, amount);
            sender.sendMessage(ColorUtil.color("&aGave &e" + NumberUtil.formatCompact(amount) + " &atokens to &e" + target.getName() + "&a."));
        } else {
            boolean ok = plugin.getTokenManager().removeTokensOffline(uuid, amount);
            if (ok) {
                sender.sendMessage(ColorUtil.color("&aRemoved &e" + NumberUtil.formatCompact(amount) + " &atokens from &e" + target.getName() + "&a."));
            } else {
                sender.sendMessage(ColorUtil.color("&c" + target.getName() + " does not have enough tokens."));
            }
        }
        return true;
    }

    private boolean handleBalance(CommandSender sender, String[] args) {
        UUID uuid;
        String name;
        if (args.length < 2) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ColorUtil.color("&cUsage: /tokens balance <player>"));
                return true;
            }
            Player p = (Player) sender;
            uuid = p.getUniqueId();
            name = p.getName();
        } else {
            if (!sender.hasPermission("custompickaxe.tokens.admin")) {
                sender.sendMessage(ColorUtil.color("&cYou don't have permission to check other players' balances."));
                return true;
            }
            OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
            if (target == null || target.getUniqueId() == null) {
                sender.sendMessage(ColorUtil.color("&cPlayer not found."));
                return true;
            }
            uuid = target.getUniqueId();
            name = target.getName();
        }
        long balance = plugin.getTokenManager().getTokensOffline(uuid);
        sender.sendMessage(ColorUtil.color("&e" + name + " &7has &e" + NumberUtil.formatCompact(balance) + " &7tokens."));
        return true;
    }

    private void sendUsage(CommandSender sender, String label) {
        sender.sendMessage(ColorUtil.color("&6Tokens commands:"));
        sender.sendMessage(ColorUtil.color("&e/" + label + " give <player> <amount> &7- Give tokens"));
        sender.sendMessage(ColorUtil.color("&e/" + label + " take <player> <amount> &7- Remove tokens"));
        sender.sendMessage(ColorUtil.color("&e/" + label + " balance [player] &7- Check balance"));
    }
}
