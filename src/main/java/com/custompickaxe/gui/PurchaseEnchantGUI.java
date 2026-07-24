package com.custompickaxe.gui;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.data.PlayerData;
import com.custompickaxe.enchants.CustomEnchant;
import com.custompickaxe.utils.ColorUtil;
import com.custompickaxe.utils.ItemBuilder;
import com.custompickaxe.utils.NumberUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds the PurchaseEnchant GUI — opened when a player clicks an enchantment
 * in the EnchantGUI. Supports buying 1/50/100/500/MAX/MAX_CAN_AFFORD levels at once.
 *
 * Feature 1:
 *   - LEVEL_MAXED: when the enchant is already at max level, all PURCHASE_LEVELS
 *     items are replaced by the LEVEL_MAXED item.
 *   - Placeholders: %enchant_max_level%, %current_enchant_level%,
 *     %enchant_max_can_afford%, %tokens_to_remove% (compact formatted).
 *   - quantity: MAX buys up to the max level; cost is the total to reach max.
 *   - quantity: MAX_CAN_AFFORD buys the maximum levels the player can afford.
 *
 * Proc message toggle:
 *   If `toggle-proc-item: true` in the enchant's YAML, an additional item is
 *   placed at the configured slot (proc-item.slot) showing the current
 *   enabled/disabled state. Clicking it flips the toggle and refreshes the GUI
 *   in real time. The item definition is sourced from the enchant's own YAML
 *   unless `use-defaultprocitem: true`, in which case it is sourced from the
 *   `default-proc-item` block in EnchantGUI.yml.
 */
public class PurchaseEnchantGUI {
    private final CustomPickaxe plugin;

    public PurchaseEnchantGUI(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    /** Open the purchase GUI for a specific enchantment. */
    public void open(Player player, CustomEnchant ench) {
        int rows = plugin.getPurchaseConfig().getInt("rows", 3);
        String title = ColorUtil.color(plugin.getPurchaseConfig().getString("title", "&8Purchase %enchant%")
                .replace("%enchant%", ench.getRawName()));
        int size = rows * 9;
        Inventory inv = Bukkit.createInventory(null, size, title);

        PlayerData data = plugin.getPlayerDataManager().getOrLoad(player.getUniqueId());
        int currentLevel = data.getEnchantLevel(ench.getRawName());
        int maxLevel = ench.getMaxLevel();
        boolean maxed = currentLevel >= maxLevel;

        // Find the LEVEL_MAXED item config (if any) to use when the enchant is maxed.
        ConfigurationSection items = plugin.getPurchaseConfig().getConfigurationSection("items");
        ConfigurationSection maxedItemSec = null;
        if (items != null) {
            for (String key : items.getKeys(false)) {
                ConfigurationSection sec = items.getConfigurationSection(key);
                if (sec == null) continue;
                if ("LEVEL_MAXED".equals(sec.getString("action", ""))) {
                    maxedItemSec = sec;
                    break;
                }
            }
        }

        // --- Standard purchase items from PurchaseEnchant.yml ---
        if (items != null) {
            for (String key : items.getKeys(false)) {
                ConfigurationSection itemSec = items.getConfigurationSection(key);
                if (itemSec == null) continue;
                String action = itemSec.getString("action", "");

                // Skip the LEVEL_MAXED item here — it's placed separately below.
                if ("LEVEL_MAXED".equals(action)) continue;

                String matName = itemSec.getString("material", "STAINED_GLASS_PANE");
                Material mat = Material.matchMaterial(matName);
                if (mat == null) mat = Material.STAINED_GLASS_PANE;
                int dataVal = itemSec.getInt("data", 0);
                String name = itemSec.getString("name", " ");
                List<String> lore = itemSec.getStringList("lore");

                String quantityStr = itemSec.getString("quantity", "0");

                // If the enchant is maxed, replace each PURCHASE_LEVELS item
                // with the LEVEL_MAXED item in that item's own slot.
                if (maxed && "PURCHASE_LEVELS".equals(action)) {
                    if (maxedItemSec != null) {
                        ItemStack maxedItem = buildItemFromSection(maxedItemSec, size, ench, data,
                                currentLevel, maxLevel, 0, 0);
                        placeItemAtSlot(itemSec, maxedItem, size, inv);
                    }
                    continue;
                }

                // Compute quantity and cost for display.
                int quantity = parseQuantity(quantityStr, ench, data, currentLevel);
                long cost = 0;
                int canAfford = 0;
                if ("PURCHASE_LEVELS".equals(action) && quantity > 0) {
                    cost = ench.costForBundle(currentLevel, quantity);
                }
                if ("PURCHASE_LEVELS".equals(action) && "MAX_CAN_AFFORD".equalsIgnoreCase(quantityStr)) {
                    canAfford = ench.maxAffordable(currentLevel, data.getTokens());
                }

                List<String> replacedLore = new ArrayList<>();
                for (String l : lore) {
                    replacedLore.add(l
                            .replace("%tokens_to_remove%", NumberUtil.formatCompact(cost))
                            .replace("%enchant_max_level%", String.valueOf(maxLevel))
                            .replace("%current_enchant_level%", String.valueOf(currentLevel))
                            .replace("%enchant_max_can_afford%", String.valueOf(canAfford)));
                }

                ItemStack item = new ItemBuilder(mat, 1, (short) dataVal).name(name).lore(replacedLore).build();
                placeItem(itemSec, item, size, inv);
            }
        }

        // --- Proc message toggle item ---
        if (ench.isToggleProcItemVisible()) {
            boolean procEnabled = data.isProcMessageEnabled(ench.getRawName());
            ItemStack toggleItem = buildToggleItem(ench, procEnabled, size);
            if (toggleItem != null) {
                int slot = getToggleSlot(ench);
                if (slot >= 0 && slot < size) {
                    inv.setItem(slot, toggleItem);
                }
            }
        }

        plugin.getGuiManager().setPurchaseContext(player, ench.getRawName());
        player.openInventory(inv);
    }

    /** Build an ItemStack from a config section, applying all placeholders. */
    private ItemStack buildItemFromSection(ConfigurationSection itemSec, int size,
                                           CustomEnchant ench, PlayerData data,
                                           int currentLevel, int maxLevel,
                                           long cost, int canAfford) {
        String matName = itemSec.getString("material", "STAINED_GLASS_PANE");
        Material mat = Material.matchMaterial(matName);
        if (mat == null) mat = Material.STAINED_GLASS_PANE;
        int dataVal = itemSec.getInt("data", 0);
        String name = itemSec.getString("name", " ");
        List<String> lore = itemSec.getStringList("lore");

        List<String> replacedLore = new ArrayList<>();
        for (String l : lore) {
            replacedLore.add(l
                    .replace("%tokens_to_remove%", NumberUtil.formatCompact(cost))
                    .replace("%enchant_max_level%", String.valueOf(maxLevel))
                    .replace("%current_enchant_level%", String.valueOf(currentLevel))
                    .replace("%enchant_max_can_afford%", String.valueOf(canAfford)));
        }

        return new ItemBuilder(mat, 1, (short) dataVal).name(name).lore(replacedLore).build();
    }

    /** Place an item at the slot(s) defined in the config section. */
    private void placeItem(ConfigurationSection itemSec, ItemStack item, int size, Inventory inv) {
        if (itemSec.contains("slot")) {
            int slot = itemSec.getInt("slot");
            if (slot >= 0 && slot < size) inv.setItem(slot, item);
        } else {
            List<Integer> slots = itemSec.getIntegerList("slots");
            for (int s : slots) if (s >= 0 && s < size) inv.setItem(s, item);
        }
    }

    /**
     * Place an item at the slot defined in a DIFFERENT config section than the
     * one the item came from. Used when the LEVEL_MAXED item (which has no slot
     * of its own) needs to be placed at a PURCHASE_LEVELS item's slot.
     */
    private void placeItemAtSlot(ConfigurationSection slotSourceSec, ItemStack item, int size, Inventory inv) {
        if (slotSourceSec.contains("slot")) {
            int slot = slotSourceSec.getInt("slot");
            if (slot >= 0 && slot < size) inv.setItem(slot, item);
        } else {
            List<Integer> slots = slotSourceSec.getIntegerList("slots");
            for (int s : slots) if (s >= 0 && s < size) inv.setItem(s, item);
        }
    }

    /**
     * Build the toggle item in the correct state (enabled or disabled).
     * Sources the item config from the enchant's own YAML or from the global
     * default-proc-item block in EnchantGUI.yml if use-defaultprocitem is true.
     */
    public ItemStack buildToggleItem(CustomEnchant ench, boolean procEnabled, int invSize) {
        ConfigurationSection itemRoot = resolveToggleItemConfig(ench);
        if (itemRoot == null) return null;

        String stateKey = procEnabled ? "enabled" : "disabled";
        ConfigurationSection stateSec = itemRoot.getConfigurationSection(stateKey);
        if (stateSec == null) return null;

        String matName = stateSec.getString("material", "PAPER");
        Material mat = Material.matchMaterial(matName);
        if (mat == null) mat = Material.PAPER;
        int dataVal = stateSec.getInt("data", 0);
        String name = stateSec.getString("name", "&7Proc Message");
        List<String> lore = stateSec.getStringList("lore");

        return new ItemBuilder(mat, 1, (short) dataVal).name(name).lore(lore).build();
    }

    /**
     * Get the slot for the toggle item. Reads from the enchant's own YAML or
     * from EnchantGUI.yml when use-defaultprocitem is true.
     */
    public int getToggleSlot(CustomEnchant ench) {
        ConfigurationSection itemRoot = resolveToggleItemConfig(ench);
        if (itemRoot == null) return -1;
        String slotStr = itemRoot.getString("slot", "-1");
        try {
            return Integer.parseInt(slotStr.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /**
     * Resolve the ConfigurationSection that contains slot + enabled/disabled
     * sub-sections. Points to either the enchant's own `proc-item` block or
     * the global `default-proc-item` in EnchantGUI.yml.
     */
    private ConfigurationSection resolveToggleItemConfig(CustomEnchant ench) {
        if (ench.useDefaultProcItem()) {
            return plugin.getEnchantGuiConfig().getConfigurationSection("default-proc-item");
        }
        return ench.getConfig().getConfigurationSection("proc-item");
    }

    /**
     * Parse the quantity field.
     * "MAX" → levels remaining to reach max level.
     * "MAX_CAN_AFFORD" → max levels the player can afford with current tokens.
     */
    public int parseQuantity(String q, CustomEnchant ench, PlayerData data, int currentLevel) {
        if (q == null) return 0;
        if (q.equalsIgnoreCase("MAX")) {
            // Bring the player to the max level.
            int max = ench.getMaxLevel();
            return Math.max(0, max - currentLevel);
        }
        if (q.equalsIgnoreCase("MAX_CAN_AFFORD")) {
            long tokens = data.getTokens();
            return ench.maxAffordable(currentLevel, tokens);
        }
        try { return Integer.parseInt(q.trim()); } catch (NumberFormatException e) { return 0; }
    }
}
