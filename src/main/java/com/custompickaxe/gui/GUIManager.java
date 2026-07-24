package com.custompickaxe.gui;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.data.PlayerData;
import com.custompickaxe.enchants.CustomEnchant;
import com.custompickaxe.utils.ColorUtil;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Coordinates GUI state: which GUI a player has open, and the enchant context
 * for the purchase GUI. Also contains the purchase execution logic.
 */
public class GUIManager {
    private final CustomPickaxe plugin;
    private final EnchantGUI enchantGUI;
    private final PurchaseEnchantGUI purchaseGUI;

    /** Tracks which enchant a player is currently purchasing. */
    private final Map<UUID, String> purchaseContext = new HashMap<>();

    public GUIManager(CustomPickaxe plugin) {
        this.plugin = plugin;
        this.enchantGUI = new EnchantGUI(plugin);
        this.purchaseGUI = new PurchaseEnchantGUI(plugin);
    }

    public EnchantGUI getEnchantGUI() { return enchantGUI; }
    public PurchaseEnchantGUI getPurchaseGUI() { return purchaseGUI; }

    public void setPurchaseContext(Player p, String enchantRawName) {
        purchaseContext.put(p.getUniqueId(), enchantRawName);
    }

    public String getPurchaseContext(Player p) {
        return purchaseContext.get(p.getUniqueId());
    }

    public void clearPurchaseContext(Player p) {
        purchaseContext.remove(p.getUniqueId());
    }

    /**
     * Execute a purchase of `quantity` levels of the given enchant for the player.
     * Returns true on success.
     */
    public boolean purchaseEnchant(Player player, CustomEnchant ench, int quantity) {
        if (quantity <= 0) return false;
        PlayerData data = plugin.getPlayerDataManager().getOrLoad(player.getUniqueId());
        int currentLevel = data.getEnchantLevel(ench.getRawName());
        int max = ench.getMaxLevel();

        // Cap quantity so we don't exceed max-level.
        int affordableByCap = max - currentLevel;
        if (affordableByCap <= 0) return false;
        if (quantity > affordableByCap) quantity = affordableByCap;

        // Check pickaxe level requirement.
        if (data.getPickaxeLevel() < ench.getPickaxeLevelRequired()) {
            for (String line : ench.getMessage("not-pickaxe-level-required")) {
                player.sendMessage(ColorUtil.color(line));
            }
            return false;
        }

        long cost = ench.costForBundle(currentLevel, quantity);
        if (!plugin.getTokenManager().hasTokens(player.getUniqueId(), cost) || cost <= 0) {
            for (String line : ench.getMessage("no-tokens")) {
                player.sendMessage(ColorUtil.color(line));
            }
            return false;
        }

        // Deduct tokens and set new level.
        plugin.getTokenManager().removeTokens(player.getUniqueId(), cost);
        data.setEnchantLevel(ench.getRawName(), currentLevel + quantity);
        plugin.getPlayerDataManager().save(player.getUniqueId());

        // Update pickaxe lore.
        plugin.getPickaxeManager().updateHeldPickaxe(player);
        return true;
    }
}
