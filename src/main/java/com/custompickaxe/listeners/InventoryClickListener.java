package com.custompickaxe.listeners;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.data.PlayerData;
import com.custompickaxe.enchants.CustomEnchant;
import com.custompickaxe.gui.EnchantGUI;
import com.custompickaxe.utils.ColorUtil;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/**
 * Handles clicks in the EnchantGUI and PurchaseEnchant GUI.
 *
 * We identify which GUI is open by the inventory title, since 1.8.9 does not
 * provide a holder-based custom inventory API out of the box (we use a plain
 * Bukkit.createInventory(null, ...) so the holder is null). Title matching is
 * safe here because the titles are color-coded and unlikely to collide.
 *
 * PurchaseEnchant GUI click routing:
 *   - Slot matches a PURCHASE_LEVELS action → execute purchase.
 *   - Slot matches the proc toggle item slot for the current enchant →
 *     flip the player's toggle state and refresh the GUI.
 *   - Anything else → no-op (click is still cancelled).
 */
public class InventoryClickListener implements Listener {
    private final CustomPickaxe plugin;

    public InventoryClickListener(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        Inventory inv = event.getInventory();
        if (inv == null) return;
        String title = event.getView().getTitle();
        if (title == null) return;

        String enchantGuiTitle = ColorUtil.color(plugin.getEnchantGuiConfig().getString("title", "&8Custom Enchantments"));
        String purchaseTitleTemplate = ColorUtil.color(plugin.getPurchaseConfig().getString("title", "&8Purchase %enchant%"));

        boolean isEnchantGui = title.equals(enchantGuiTitle);
        // Match the purchase GUI by its prefix (everything before %enchant%).
        boolean isPurchaseGui = title.startsWith(purchaseTitleTemplate.split("%enchant%")[0]);

        if (!isEnchantGui && !isPurchaseGui) return;

        // Cancel the click to prevent item theft in all our GUIs.
        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player)) return;
        Player player = (Player) event.getWhoClicked();
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= inv.getSize()) return;

        if (isEnchantGui) {
            handleEnchantGuiClick(player, slot);
        } else if (isPurchaseGui) {
            handlePurchaseGuiClick(player, slot, inv);
        }
    }

    /** Click on an enchantment item in the EnchantGUI → open the purchase GUI. */
    private void handleEnchantGuiClick(Player player, int slot) {
        CustomEnchant ench = plugin.getGuiManager().getEnchantGUI().getEnchantAtSlot(slot);
        if (ench == null) return;
        plugin.getGuiManager().getPurchaseGUI().open(player, ench);
    }

    /**
     * Click inside the PurchaseEnchant GUI.
     *
     * Two possible actions:
     *   1. PURCHASE_LEVELS — buy enchantment levels (existing behaviour).
     *   2. Toggle slot — flip the per-player proc message toggle for the current
     *      enchantment and update the item in place (real-time feedback).
     */
    private void handlePurchaseGuiClick(Player player, int slot, Inventory inv) {
        String rawName = plugin.getGuiManager().getPurchaseContext(player);
        if (rawName == null) return;
        CustomEnchant ench = plugin.getEnchantManager().getEnchant(rawName);
        if (ench == null) return;

        // Check whether the clicked slot is the proc toggle slot for this enchant.
        if (ench.isToggleProcItemVisible()) {
            int toggleSlot = plugin.getGuiManager().getPurchaseGUI().getToggleSlot(ench);
            if (toggleSlot >= 0 && slot == toggleSlot) {
                handleToggleClick(player, ench, inv, toggleSlot);
                return;
            }
        }

        // --- Existing purchase logic ---
        org.bukkit.configuration.ConfigurationSection items = plugin.getPurchaseConfig().getConfigurationSection("items");
        if (items == null) return;
        for (String key : items.getKeys(false)) {
            org.bukkit.configuration.ConfigurationSection itemSec = items.getConfigurationSection(key);
            if (itemSec == null) continue;
            if (!itemSec.contains("slot")) continue;
            if (itemSec.getInt("slot") != slot) continue;

            String action = itemSec.getString("action", "");
            String quantityStr = itemSec.getString("quantity", "0");
            if ("LEVEL_MAXED".equals(action)) return;
            if (!"PURCHASE_LEVELS".equals(action)) return;

            // If the enchant is already maxed, the slot shows the LEVEL_MAXED
            // item — ignore the click (nothing to purchase).
            PlayerData pd = plugin.getPlayerDataManager().getOrLoad(player.getUniqueId());
            int currentLevel = pd.getEnchantLevel(ench.getRawName());
            if (currentLevel >= ench.getMaxLevel()) return;

            int quantity;
            if (quantityStr.equalsIgnoreCase("MAX")) {
                quantity = Math.max(0, ench.getMaxLevel() - currentLevel);
            } else if (quantityStr.equalsIgnoreCase("MAX_CAN_AFFORD")) {
                long tokens = pd.getTokens();
                quantity = ench.maxAffordable(currentLevel, tokens);
            } else {
                try { quantity = Integer.parseInt(quantityStr.trim()); } catch (NumberFormatException e) { return; }
            }

            boolean ok = plugin.getGuiManager().purchaseEnchant(player, ench, quantity);
            if (ok) {
                plugin.getGuiManager().getEnchantGUI().open(player);
            }
            return;
        }
    }

    /**
     * Flip the proc message toggle for the enchantment, update the item in the
     * open inventory immediately so the player sees the change without reopening.
     */
    private void handleToggleClick(Player player, CustomEnchant ench, Inventory inv, int slot) {
        PlayerData data = plugin.getPlayerDataManager().getOrLoad(player.getUniqueId());
        boolean current = data.isProcMessageEnabled(ench.getRawName());
        boolean next = !current;
        data.setProcMessageEnabled(ench.getRawName(), next);
        plugin.getPlayerDataManager().save(player.getUniqueId());

        // Update the item in the open inventory in real time.
        ItemStack newItem = plugin.getGuiManager().getPurchaseGUI()
                .buildToggleItem(ench, next, inv.getSize());
        if (newItem != null) {
            inv.setItem(slot, newItem);
            player.updateInventory();
        }
    }
}
