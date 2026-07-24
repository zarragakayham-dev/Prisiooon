package com.custompickaxe.gui;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.data.PlayerData;
import com.custompickaxe.enchants.CustomEnchant;
import com.custompickaxe.utils.ColorUtil;
import com.custompickaxe.utils.ItemBuilder;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds the EnchantGUI — the main enchantment shop opened by right-clicking
 * the custom pickaxe. Decorative items come from EnchantGUI.yml; enchantment
 * items come from each enchant's individual YAML, with dynamic lore showing
 * the player's current level and the cost for the next level.
 */
public class EnchantGUI {
    public static final String TITLE_KEY = "EnchantGUI";

    private final CustomPickaxe plugin;

    public EnchantGUI(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    /** Open the EnchantGUI for a player. */
    public void open(Player player) {
        int lines = plugin.getEnchantGuiConfig().getInt("lines", 6);
        String title = ColorUtil.color(plugin.getEnchantGuiConfig().getString("title", "&8Custom Enchantments"));
        int size = lines * 9;
        Inventory inv = Bukkit.createInventory(null, size, title);

        // Decorative items.
        ConfigurationSection dec = plugin.getEnchantGuiConfig().getConfigurationSection("decorative-items");
        if (dec != null) {
            for (String key : dec.getKeys(false)) {
                String matName = dec.getString(key + ".material", "STAINED_GLASS_PANE");
                Material mat = Material.matchMaterial(matName);
                if (mat == null) mat = Material.STAINED_GLASS_PANE;
                int data = dec.getInt(key + ".data", 0);
                String name = dec.getString(key + ".name", " ");
                List<String> lore = dec.getStringList(key + ".lore");
                List<Integer> slots = dec.getIntegerList(key + ".slots");
                ItemStack item = new ItemBuilder(mat, 1, (short) data).name(name).lore(lore).build();
                for (int slot : slots) {
                    if (slot >= 0 && slot < size) inv.setItem(slot, item);
                }
            }
        }

        // Enchantment items.
        PlayerData data = plugin.getPlayerDataManager().getOrLoad(player.getUniqueId());
        for (CustomEnchant ench : plugin.getEnchantManager().getEnchants()) {
            int slot = ench.getGuiSlot();
            if (slot < 0 || slot >= size) continue;
            Material mat = Material.matchMaterial(ench.getGuiMaterial());
            if (mat == null) mat = Material.STONE;
            ItemStack item = new ItemBuilder(mat, 1, (short) ench.getGuiData())
                    .name(ench.getDisplayName())
                    .lore(ench.getGuiLore())
                    .build();

            // Append dynamic level + cost lines.
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                List<String> lore = meta.getLore();
                if (lore == null) lore = new ArrayList<>();
                int current = data.getEnchantLevel(ench.getRawName());
                int max = ench.getMaxLevel();
                long nextCost = (current < max) ? ench.costForLevel(current + 1) : 0;
                lore.add(ColorUtil.color("&7Current Level: &e" + current + "/" + max));
                if (current < max) {
                    lore.add(ColorUtil.color("&7Cost for next level: &e" + nextCost + " tokens"));
                } else {
                    lore.add(ColorUtil.color("&aMAX LEVEL REACHED"));
                }
                meta.setLore(lore);
                item.setItemMeta(meta);
            }
            inv.setItem(slot, item);
        }

        player.openInventory(inv);
    }

    /** Identify the enchant at a given slot, if any. */
    public CustomEnchant getEnchantAtSlot(int slot) {
        for (CustomEnchant ench : plugin.getEnchantManager().getEnchants()) {
            if (ench.getGuiSlot() == slot) return ench;
        }
        return null;
    }
}
