package com.custompickaxe.autosell.listeners;

import com.custompickaxe.CustomPickaxe;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;

/**
 * Handles clicks in the AutoSell "Your Multipliers" GUI: cancels item theft,
 * and routes clicks on the filter, previous-page, and next-page slots to the
 * MenuManager. Reason items are display-only.
 */
public class MenuListener implements Listener {

    private final CustomPickaxe plugin;

    public MenuListener(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        if (!plugin.getAutoSellMenuManager().isMenuInventory(event.getInventory())) return;

        event.setCancelled(true);

        if (event.getCurrentItem() == null) return;

        Player player = (Player) event.getWhoClicked();
        int slot = event.getSlot();
        int filterSlot = plugin.getAutoSellConfigManager().getMenuConfig().getInt("filter-item.slot", 0);
        int previousPageSlot = plugin.getAutoSellConfigManager().getMenuConfig().getInt("previous-page-item.slot", 45);
        int nextPageSlot = plugin.getAutoSellConfigManager().getMenuConfig().getInt("next-page-item.slot", 53);

        if (slot == filterSlot) {
            if (plugin.getAutoSellConfigManager().getMenuConfig().getString("filter-item-toggle", "enabled").equalsIgnoreCase("enabled")) {
                plugin.getAutoSellMenuManager().toggleFilter(player);
            }
            return;
        }
        if (slot == previousPageSlot) {
            if (plugin.getAutoSellConfigManager().getMenuConfig().getString("previous-page-item-toggle", "enabled").equalsIgnoreCase("enabled")) {
                plugin.getAutoSellMenuManager().previousPage(player);
            }
            return;
        }
        if (slot == nextPageSlot) {
            if (plugin.getAutoSellConfigManager().getMenuConfig().getString("next-page-item-toggle", "enabled").equalsIgnoreCase("enabled")) {
                plugin.getAutoSellMenuManager().nextPage(player);
            }
        }
    }
}
