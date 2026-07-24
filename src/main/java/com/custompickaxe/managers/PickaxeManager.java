package com.custompickaxe.managers;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.data.PlayerData;
import com.custompickaxe.enchants.CustomEnchant;
import com.custompickaxe.utils.ColorUtil;
import com.custompickaxe.utils.ItemBuilder;
import com.custompickaxe.utils.NBTUtil;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds and maintains the custom pickaxe item, including its dynamic lore.
 *
 * The pickaxe is identified by an NBT tag (NBTUtil). Its lore is rebuilt from
 * the template in config.yml whenever enchants change, the pickaxe levels up,
 * or the player joins.
 *
 * Lore Enchantments section:
 *   - Custom enchants (JackHammer, TokenHammer, Whisperer, ...) always appear
 *     when the player has level > 0 in them.
 *   - Efficiency (a vanilla enchant on the item) appears in the same section
 *     when show-efficiency-in-lore is true and the item carries the enchant.
 *
 * Task 4 — Single pickaxe rule:
 *   enforcePickaxeSlot() scans the full inventory for custom pickaxes, keeps
 *   only the first one found (with rebuilt lore), removes all duplicates, then
 *   places the single pickaxe in slot 0. Called on join, on respawn after
 *   death, and after giveStarterPickaxe().
 */
public class PickaxeManager {
    private final CustomPickaxe plugin;

    public PickaxeManager(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    /** Parse a "name level" vanilla enchant string (e.g. "efficiency 10"). */
    private static Map<Enchantment, Integer> parseVanillaEnchants(List<String> list) {
        Map<Enchantment, Integer> out = new HashMap<>();
        if (list == null) return out;
        for (String s : list) {
            if (s == null) continue;
            String[] parts = s.trim().split("\\s+");
            if (parts.length != 2) continue;
            Enchantment ench = Enchantment.getByName(parts[0].toUpperCase());
            if (ench == null) {
                switch (parts[0].toLowerCase()) {
                    case "efficiency": ench = Enchantment.DIG_SPEED; break;
                    case "unbreaking": ench = Enchantment.DURABILITY; break;
                    case "fortune": ench = Enchantment.LOOT_BONUS_BLOCKS; break;
                    case "silk_touch": ench = Enchantment.SILK_TOUCH; break;
                    default: continue;
                }
            }
            try { out.put(ench, Integer.parseInt(parts[1])); } catch (NumberFormatException ignored) {}
        }
        return out;
    }

    /** Create a brand-new starter pickaxe for a player. */
    public ItemStack createStarterPickaxe(Player player) {
        String name = plugin.getConfig().getString("first-join-pickaxe.name", "&8[&e&lStarter Pickaxe&8]");
        Material mat = Material.matchMaterial(plugin.getConfig().getString("first-join-pickaxe.material", "DIAMOND_PICKAXE"));
        if (mat == null) mat = Material.DIAMOND_PICKAXE;

        Map<Enchantment, Integer> vanilla = parseVanillaEnchants(plugin.getConfig().getStringList("first-join-pickaxe.enchants"));
        ItemBuilder builder = new ItemBuilder(mat, 1, (short) 0).name(name).enchantAll(vanilla);
        ItemStack item = NBTUtil.markCustomPickaxe(builder.build());
        applyUnbreakable(item);
        return rebuildLore(item, player);
    }

    /** Rebuild the lore of a custom pickaxe item based on the player's current data. */
    public ItemStack rebuildLore(ItemStack item, Player player) {
        if (item == null) return item;
        PlayerData data = plugin.getPlayerDataManager().getOrLoad(player.getUniqueId());
        List<String> template = plugin.getConfig().getStringList("Pickaxe.lore");

        // Collect active enchants (level > 0) in stable order.
        List<String> activeEnchantLines = new ArrayList<>();
        for (CustomEnchant ench : plugin.getEnchantManager().getEnchants()) {
            int level = data.getEnchantLevel(ench.getRawName());
            if (level > 0) {
                activeEnchantLines.add("&e" + ench.getRawName() + " &7[&6" + level + "&7]");
            }
        }

        // Efficiency is never shown in the pickaxe lore — the enchantment can
        // still be applied to the item, but its display is suppressed here.
        if (plugin.getConfig().getBoolean("show-efficiency-in-lore", false)) {
            int effLevel = getVanillaEnchantLevel(item, Enchantment.DIG_SPEED);
            if (effLevel > 0) {
                activeEnchantLines.add("&eEfficiency &7[&6" + effLevel + "&7]");
            }
        }

        List<String> out = new ArrayList<>();
        for (String line : template) {
            if (line == null) { out.add(""); continue; }
            String replaced = line
                    .replace("%player_name%", player.getName())
                    .replace("%PickaxeLevel%", String.valueOf(data.getPickaxeLevel()))
                    .replace("%blocksbroken%", String.valueOf(data.getBlocksMined()));

            if (replaced.contains("%Enchant-")) {
                int idxStart = replaced.indexOf("%Enchant-");
                if (idxStart == -1) { out.add(ColorUtil.color(replaced)); continue; }
                int idxEnd = replaced.indexOf("%", idxStart + 9);
                if (idxEnd == -1) { out.add(ColorUtil.color(replaced)); continue; }
                String numStr = replaced.substring(idxStart + 9, idxEnd);
                try {
                    int n = Integer.parseInt(numStr);
                    if (n >= 1 && n <= activeEnchantLines.size()) {
                        String filled = replaced.replace("%Enchant-" + n + "%", activeEnchantLines.get(n - 1));
                        out.add(ColorUtil.color(filled));
                    }
                } catch (NumberFormatException ignored) {
                    out.add(ColorUtil.color(replaced));
                }
            } else {
                out.add(ColorUtil.color(replaced));
            }
        }

        org.bukkit.inventory.meta.ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setLore(out);
            // Hide vanilla enchantment display (e.g. "Efficiency V") from the
            // item lore. The enchantment itself remains on the item — only its
            // automatic lore display is suppressed. Custom enchantments are
            // shown via the lore text we set above, so they remain visible.
            meta.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ENCHANTS);
            item.setItemMeta(meta);
        }
        return item;
    }

    /** Read the level of a vanilla enchantment from an ItemStack (0 if absent). */
    private int getVanillaEnchantLevel(ItemStack item, Enchantment ench) {
        if (item == null) return 0;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return 0;
        return meta.getEnchantLevel(ench);
    }

    /** Update the pickaxe in the player's hand with rebuilt lore. */
    public void updateHeldPickaxe(Player player) {
        PlayerInventory inv = player.getInventory();
        ItemStack hand = inv.getItemInHand();
        if (hand != null && NBTUtil.isCustomPickaxe(hand)) {
            ItemStack rebuilt = rebuildLore(hand, player);
            inv.setItemInHand(rebuilt);
            player.updateInventory();
        }
    }

    /** Find the custom pickaxe anywhere in the player's inventory, rebuild lore, and put it back. */
    public void refreshPickaxeInInventory(Player player) {
        PlayerInventory inv = player.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            if (it != null && NBTUtil.isCustomPickaxe(it)) {
                inv.setItem(i, rebuildLore(it, player));
            }
        }
        player.updateInventory();
    }

    /** Give the starter pickaxe to a player (first join). */
    public void giveStarterPickaxe(Player player) {
        ItemStack pick = createStarterPickaxe(player);
        PlayerData data = plugin.getPlayerDataManager().getOrLoad(player.getUniqueId());
        for (String s : plugin.getConfig().getStringList("first-join-pickaxe.enchants")) {
            if (s == null) continue;
            String[] parts = s.trim().split("\\s+");
            if (parts.length != 2) continue;
            if (plugin.getEnchantManager().isRegistered(parts[0])) {
                try { data.setEnchantLevel(parts[0], Integer.parseInt(parts[1])); } catch (NumberFormatException ignored) {}
            }
        }
        data.setReceivedFirstJoinPickaxe(true);
        plugin.getPlayerDataManager().save(player.getUniqueId());
        pick = rebuildLore(pick, player);

        // Place the pickaxe in slot 0 directly instead of using addItem(), then
        // enforce the single-pickaxe rule so any stale duplicates are removed.
        PlayerInventory inv = player.getInventory();
        ItemStack existing = inv.getItem(0);
        if (existing != null && existing.getType() != Material.AIR) {
            inv.addItem(existing);
        }
        inv.setItem(0, pick);
        player.updateInventory();

        // Task 4 — enforce single pickaxe after giving.
        enforcePickaxeSlot(player);
    }

    /** When unbreakable-pickaxe is true, set the item's durability to 0 and keep it there. */
    public void applyUnbreakable(ItemStack item) {
        if (item == null) return;
        if (!plugin.getConfig().getBoolean("unbreakable-pickaxe", true)) return;
        item.setDurability((short) 0);
    }

    /**
     * Task 4 — Enforce the single-pickaxe rule.
     *
     * Scans the player's full inventory for all custom pickaxe items. Keeps
     * only the first one found (rebuilds its lore), removes all duplicates,
     * and places the single pickaxe in slot 0. If no pickaxe is found at all,
     * this method is a no-op.
     *
     * Called on:
     *   - Player join (PlayerJoinQuitListener.onJoin)
     *   - Player respawn (PickaxeProtectionListener.onRespawn)
     *   - After giveStarterPickaxe()
     */
    public void enforcePickaxeSlot(Player player) {
        PlayerInventory inv = player.getInventory();
        ItemStack kept = null;

        // First pass — find the first custom pickaxe and clear all occurrences.
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack item = inv.getItem(i);
            if (item == null || !NBTUtil.isCustomPickaxe(item)) continue;
            if (kept == null) {
                kept = item.clone();
            }
            inv.setItem(i, null);
        }

        if (kept == null) return; // No pickaxe in inventory; nothing to do.

        // Rebuild lore to make sure it's current.
        kept = rebuildLore(kept, player);

        // If slot 0 is occupied by a non-pickaxe item, relocate it.
        ItemStack slotZero = inv.getItem(0);
        if (slotZero != null && slotZero.getType() != Material.AIR) {
            inv.addItem(slotZero);
            inv.setItem(0, null);
        }

        inv.setItem(0, kept);
        player.updateInventory();
    }
}
