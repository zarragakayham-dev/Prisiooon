package com.custompickaxe.listeners;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.managers.DrillManager;
import com.custompickaxe.managers.ZoneManager;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.ItemStack;

/**
 * Listens for drill item placement on the ground.
 *
 * When a player places a drill item:
 *   1. Check if the placement location is inside a valid zone.
 *   2. If valid: consume the drill item and start the mining sequence.
 *   3. If invalid: cancel the placement (do NOT consume the drill) and
 *      send the no-allowed-zone message.
 *
 * Cooldown is checked before placement — if the player is on cooldown,
 * the placement is cancelled and the cooldown message is sent.
 *
 * --- Bug 2B: Also cancels block-break attempts on visual drill blocks
 * so they cannot be broken by players (they are fake/packet-based). ---
 */
public class DrillPlaceListener implements Listener {
    private final CustomPickaxe plugin;

    public DrillPlaceListener(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        Player player = event.getPlayer();
        ItemStack item = event.getItemInHand();
        if (item == null) return;

        // Check if this is a drill item.
        String drillType = plugin.getDrillManager().getDrillType(item);
        if (drillType == null) return;

        DrillManager.DrillDefinition def = plugin.getDrillManager().getDrill(drillType);
        if (def == null) return;

        // Cancel the placement — we handle the block ourselves.
        event.setCancelled(true);

        // Check cooldown.
        if (def.cooldownEnabled && plugin.getDrillManager().isOnCooldown(player.getUniqueId())) {
            plugin.getDrillManager().sendCooldownMessage(player, def);
            return;
        }

        // Check if the placement location is inside a valid zone.
        Location placeLoc = event.getBlock().getLocation();
        ZoneManager.Zone zone = plugin.getZoneManager().getZoneAt(placeLoc);
        if (zone == null) {
            // Invalid zone — do NOT consume the drill.
            plugin.getDrillManager().sendNoZoneMessage(player, def);
            return;
        }

        // Valid zone — consume the drill item from the player's hand.
        if (item.getAmount() > 1) {
            item.setAmount(item.getAmount() - 1);
            player.getInventory().setItemInHand(item);
        } else {
            player.getInventory().setItemInHand(null);
        }
        player.updateInventory();

        // Start cooldown if enabled.
        if (def.cooldownEnabled) {
            plugin.getDrillManager().startCooldown(player.getUniqueId(), def.cooldownTime);
        }

        // Begin the drill mining sequence.
        plugin.getDrillManager().startDrill(player, zone, def, placeLoc);
    }

    // --- Bug 2B: Cancel block-break attempts on visual drill blocks ---
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (plugin.getDrillManager().isVisualBlock(event.getBlock().getLocation())) {
            event.setCancelled(true);
        }
    }
}
