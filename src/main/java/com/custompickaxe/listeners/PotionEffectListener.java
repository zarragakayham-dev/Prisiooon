package com.custompickaxe.listeners;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.data.PlayerData;
import com.custompickaxe.utils.NBTUtil;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/**
 * Applies passive potion-effect enchantments (Speed, Haste) while the custom
 * pickaxe is held in the player's hand.
 *
 *   - When the player switches to a slot holding the custom pickaxe, the Speed
 *     and/or Haste effects are applied at the enchantment's level.
 *   - When the player switches away from the pickaxe, the effects are removed.
 *   - A repeating task refreshes the effect every second so it never
 *     expires while the pickaxe remains held (infinite duration).
 *
 * The effect is applied at amplifier = enchantLevel - 1 (so level 1 = Speed I,
 * level 10 = Speed X), matching the vanilla potion effect convention.
 * Duration is infinite (Integer.MAX_VALUE ticks) so there are no gaps or
 * flickering between refreshes.
 */
public class PotionEffectListener implements Listener {
    private final CustomPickaxe plugin;

    public PotionEffectListener(CustomPickaxe plugin) {
        this.plugin = plugin;
        // Repeating task: refresh effects every second (20 ticks) for all
        // online players holding the custom pickaxe. Effects use infinite
        // duration so there are no expiration gaps while held.
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::refreshAll, 20L, 20L);
    }

    /** Refresh potion effects for all online players. */
    private void refreshAll() {
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            refreshPlayer(p);
        }
    }

    /** Apply or remove effects based on whether the player is holding the pickaxe. */
    private void refreshPlayer(Player player) {
        PlayerInventory inv = player.getInventory();
        ItemStack hand = inv.getItemInHand();
        boolean holdingPickaxe = hand != null && NBTUtil.isCustomPickaxe(hand);

        if (holdingPickaxe) {
            PlayerData data = plugin.getPlayerDataManager().getOrLoad(player.getUniqueId());
            applyEffect(player, "Speed", PotionEffectType.SPEED, data);
            applyEffect(player, "Haste", PotionEffectType.FAST_DIGGING, data);
        } else {
            removeEffect(player, PotionEffectType.SPEED);
            removeEffect(player, PotionEffectType.FAST_DIGGING);
        }
    }

    /**
     * Apply a potion effect if the player has the enchantment at level > 0.
     * The amplifier is enchantLevel - 1 (level 1 = amplifier 0 = Speed I).
     * Duration is infinite (Integer.MAX_VALUE ticks) so the effect never
     * expires while the pickaxe is held; the repeating task reasserts it every
     * second and the onItemHeld handler removes it immediately when the player
     * switches away.
     */
    private void applyEffect(Player player, String enchantName, PotionEffectType type, PlayerData data) {
        int level = data.getEnchantLevel(enchantName);
        if (level <= 0) return;

        // Only (re)apply if the player doesn't already have the effect at the
        // correct amplifier — avoids flickering.
        // Spigot 1.8.9 has no getPotionEffect(PotionEffectType) method, so we
        // iterate through getActivePotionEffects() to find a matching effect.
        for (PotionEffect active : player.getActivePotionEffects()) {
            if (active.getType().equals(type) && active.getAmplifier() == level - 1) {
                return;
            }
        }

        player.addPotionEffect(new PotionEffect(type, Integer.MAX_VALUE, level - 1, true, true), true);
    }

    /** Remove a potion effect if the player has it. */
    private void removeEffect(Player player, PotionEffectType type) {
        if (player.hasPotionEffect(type)) {
            player.removePotionEffect(type);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onItemHeld(PlayerItemHeldEvent event) {
        Player player = event.getPlayer();
        PlayerInventory inv = player.getInventory();
        ItemStack newSlot = inv.getItem(event.getNewSlot());
        ItemStack oldSlot = inv.getItem(event.getPreviousSlot());

        boolean newIsPickaxe = newSlot != null && NBTUtil.isCustomPickaxe(newSlot);
        boolean oldIsPickaxe = oldSlot != null && NBTUtil.isCustomPickaxe(oldSlot);

        if (newIsPickaxe) {
            // Switched TO the pickaxe — apply effects.
            PlayerData data = plugin.getPlayerDataManager().getOrLoad(player.getUniqueId());
            applyEffect(player, "Speed", PotionEffectType.SPEED, data);
            applyEffect(player, "Haste", PotionEffectType.FAST_DIGGING, data);
        } else if (oldIsPickaxe) {
            // Switched AWAY from the pickaxe — remove effects.
            removeEffect(player, PotionEffectType.SPEED);
            removeEffect(player, PotionEffectType.FAST_DIGGING);
        }
    }
}
