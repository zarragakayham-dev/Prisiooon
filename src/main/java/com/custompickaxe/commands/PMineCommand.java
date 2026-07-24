package com.custompickaxe.commands;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.admin.AdminEditorManager;
import com.custompickaxe.utils.ColorUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * /pmine — private mines command.
 *
 *   /pmine admineditor create <schematicName> — start a new editor session
 *   /pmine admineditor setspawn              — save current location as spawn offset
 *   /pmine admineditor done                  — finalise the session, save config, clean up
 *   /pmine create <schematicKey>             — create a private mine (runs template validation)
 *
 * Permission: custompickaxe.admin (or privatemines.admin).
 */
public class PMineCommand implements CommandExecutor {

    private final CustomPickaxe plugin;

    public PMineCommand(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ColorUtil.color("&cThis command can only be used by players!"));
            return true;
        }

        Player player = (Player) sender;
        if (!player.hasPermission("custompickaxe.admin") && !player.hasPermission("privatemines.admin")) {
            player.sendMessage(ColorUtil.color("&cYou don't have permission to use this command."));
            return true;
        }

        if (args.length == 0) {
            sendUsage(player, label);
            return true;
        }

        String sub = args[0].toLowerCase();

        if (sub.equals("admineditor")) {
            return handleAdminEditor(player, label, args);
        } else if (sub.equals("create")) {
            return handleCreate(player, label, args);
        } else {
            sendUsage(player, label);
            return true;
        }
    }

    private boolean handleAdminEditor(Player player, String label, String[] args) {
        if (args.length < 2) {
            player.sendMessage(ColorUtil.color("&e/" + label + " admineditor create <schematicName> &7- Start a new editor session"));
            player.sendMessage(ColorUtil.color("&e/" + label + " admineditor setspawn &7- Save current location as spawn offset"));
            player.sendMessage(ColorUtil.color("&e/" + label + " admineditor done &7- Finalise and save the template"));
            return true;
        }

        String action = args[1].toLowerCase();
        AdminEditorManager editor = plugin.getAdminEditorManager();
        if (editor == null) {
            player.sendMessage(ColorUtil.color("&cThe admin editor is not available."));
            return true;
        }

        if (action.equals("create")) {
            if (args.length < 3) {
                player.sendMessage(ColorUtil.color("&cUsage: /" + label + " admineditor create <schematicName>"));
                return true;
            }
            editor.createSession(player, args[2]);
            return true;
        } else if (action.equals("setspawn")) {
            editor.setSpawn(player);
            return true;
        } else if (action.equals("done")) {
            editor.finishSession(player);
            return true;
        } else {
            player.sendMessage(ColorUtil.color("&cUnknown admineditor action: &e" + action));
            return true;
        }
    }

    private boolean handleCreate(Player player, String label, String[] args) {
        if (args.length < 2) {
            player.sendMessage(ColorUtil.color("&cUsage: /" + label + " create <schematicKey>"));
            return true;
        }
        plugin.getMineManager().createMine(player, args[1]);
        return true;
    }

    private void sendUsage(Player player, String label) {
        player.sendMessage(ColorUtil.color("&6Private Mines commands:"));
        player.sendMessage(ColorUtil.color("&e/" + label + " admineditor create <schematicName> &7- Start an editor session"));
        player.sendMessage(ColorUtil.color("&e/" + label + " admineditor setspawn &7- Save spawn offset"));
        player.sendMessage(ColorUtil.color("&e/" + label + " admineditor done &7- Finalise the template"));
        player.sendMessage(ColorUtil.color("&e/" + label + " create <schematicKey> &7- Create a private mine"));
    }
}
