package com.custompickaxe.listeners;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.data.PlayerData;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Handles loading player data on join, issuing the first-join pickaxe, and
 * saving player data on quit.
 *
 * Task 4 — enforcePickaxeSlot() is called on every join so that any player
 * who somehow acquired duplicate pickaxes has them collapsed to exactly one
 * item in slot 0.
 */
public class PlayerJoinQuitListener implements Listener {
    private final CustomPickaxe plugin;

    public PlayerJoinQuitListener(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        PlayerData data = plugin.getPlayerDataManager().load(player.getUniqueId());

        boolean firstJoin = !data.isReceivedFirstJoinPickaxe();
        if (firstJoin && plugin.getConfig().getBoolean("first-join-pickaxe.enabled", true)) {
            // giveStarterPickaxe already calls enforcePickaxeSlot internally.
            plugin.getPickaxeManager().giveStarterPickaxe(player);
        } else {
            // Already joined before — refresh pickaxe lore in inventory, then
            // enforce the single-pickaxe-in-slot-0 rule.
            plugin.getPickaxeManager().refreshPickaxeInInventory(player);
            plugin.getPickaxeManager().enforcePickaxeSlot(player);
        }
        // Feature 1 — show the player's pickaxe level/progress on the XP bar.
        plugin.getXpBarManager().refresh(player);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        // Remove passive potion effects (Speed, Haste) when the player quits.
        if (player.hasPotionEffect(org.bukkit.potion.PotionEffectType.SPEED)) {
            player.removePotionEffect(org.bukkit.potion.PotionEffectType.SPEED);
        }
        if (player.hasPotionEffect(org.bukkit.potion.PotionEffectType.FAST_DIGGING)) {
            player.removePotionEffect(org.bukkit.potion.PotionEffectType.FAST_DIGGING);
        }
        plugin.getPlayerDataManager().unload(player.getUniqueId());
        plugin.getGuiManager().clearPurchaseContext(player);
        // Feature 3 — drop any Whisperer cooldown entry so it doesn't linger for offline players.
        plugin.getWhispererManager().onPlayerQuit(player.getUniqueId());
    }
}
