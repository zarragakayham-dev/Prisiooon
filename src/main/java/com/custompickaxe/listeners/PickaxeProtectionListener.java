package com.custompickaxe.listeners;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.utils.ColorUtil;
import com.custompickaxe.utils.NBTUtil;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Implements the pickaxe restriction and keep-on-death systems from config.yml.
 *
 * block-pickaxe: true  — the custom pickaxe cannot be dropped, moved between
 *   inventory slots, placed in containers, or swapped. All relevant inventory
 *   click/drag/drop events are cancelled when they involve the custom pickaxe.
 * Keep-After-Death: true — on death the pickaxe is removed from the drops list
 *   and stored; on respawn it is returned to the player's inventory.
 */
public class PickaxeProtectionListener implements Listener {
    private final CustomPickaxe plugin;
    private final Map<UUID, ItemStack> savedPickaxes = new HashMap<>();

    public PickaxeProtectionListener(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    private boolean isBlockPickaxe() {
        return plugin.getConfig().getBoolean("block-pickaxe", true);
    }

    private boolean isBlockMessage() {
        return plugin.getConfig().getBoolean("block-message", true);
    }

    private void sendBlockMessage(Player player) {
        if (!isBlockMessage()) return;
        List<String> lines = plugin.getConfig().getStringList("message");
        for (String line : lines) {
            player.sendMessage(ColorUtil.color(line));
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        if (!isBlockPickaxe()) return;
        if (NBTUtil.isCustomPickaxe(event.getItemDrop().getItemStack())) {
            event.setCancelled(true);
            sendBlockMessage(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!isBlockPickaxe()) return;
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player player = (Player) event.getWhoClicked();

        boolean involvesPickaxe = false;

        if (event.getCurrentItem() != null && NBTUtil.isCustomPickaxe(event.getCurrentItem())) {
            involvesPickaxe = true;
        }
        if (event.getCursor() != null && NBTUtil.isCustomPickaxe(event.getCursor())) {
            involvesPickaxe = true;
        }
        // Hotbar swap via number keys
        int hotbarButton = event.getHotbarButton();
        if (hotbarButton >= 0 && player.getInventory().getItem(hotbarButton) != null
                && NBTUtil.isCustomPickaxe(player.getInventory().getItem(hotbarButton))) {
            involvesPickaxe = true;
        }
        // Shift-click from player inventory into top inventory
        if (event.isShiftClick() && event.getClickedInventory() != null
                && event.getClickedInventory().equals(event.getView().getBottomInventory())
                && event.getCurrentItem() != null && NBTUtil.isCustomPickaxe(event.getCurrentItem())) {
            involvesPickaxe = true;
        }

        if (involvesPickaxe) {
            event.setCancelled(true);
            player.updateInventory();
            sendBlockMessage(player);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!isBlockPickaxe()) return;
        if (!(event.getWhoClicked() instanceof Player)) return;
        if (event.getOldCursor() != null && NBTUtil.isCustomPickaxe(event.getOldCursor())) {
            event.setCancelled(true);
            sendBlockMessage((Player) event.getWhoClicked());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent event) {
        if (!plugin.getConfig().getBoolean("Keep-After-Death", true)) return;
        Player player = event.getEntity();

        ItemStack pickaxe = null;
        for (ItemStack item : player.getInventory().getContents()) {
            if (item != null && NBTUtil.isCustomPickaxe(item)) {
                pickaxe = item.clone();
                break;
            }
        }
        if (pickaxe == null) return;

        // Remove pickaxe from drops so it stays with the player.
        event.getDrops().removeIf(item -> item != null && NBTUtil.isCustomPickaxe(item));
        savedPickaxes.put(player.getUniqueId(), pickaxe);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        ItemStack pickaxe = savedPickaxes.remove(player.getUniqueId());
        if (pickaxe == null) return;

        // Rebuild lore in case data changed, then use enforcePickaxeSlot to
        // place it in slot 0 and remove any duplicates that may have been
        // re-added by other plugins during respawn (Task 4).
        ItemStack rebuilt = plugin.getPickaxeManager().rebuildLore(pickaxe, player);
        player.getInventory().addItem(rebuilt);
        plugin.getPickaxeManager().enforcePickaxeSlot(player);

        if (plugin.getConfig().getBoolean("Keep-death-message", true)) {
            List<String> lines = plugin.getConfig().getStringList("keep-death-message-lines");
            for (String line : lines) {
                player.sendMessage(ColorUtil.color(line));
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onItemDamage(PlayerItemDamageEvent event) {
        if (!plugin.getConfig().getBoolean("unbreakable-pickaxe", true)) return;
        if (NBTUtil.isCustomPickaxe(event.getItem())) {
            event.setCancelled(true);
            // Force durability back to 0 in case some damage already applied.
            event.getItem().setDurability((short) 0);
        }
    }
}
