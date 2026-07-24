package com.custompickaxe.listeners;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.managers.ZoneManager;
import com.custompickaxe.utils.ColorUtil;
import com.custompickaxe.utils.NBTUtil;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;

/**
 * Handles:
 *   - Wand left-click → set corner 1
 *   - Wand right-click → set corner 2
 *   - Wand shift+right-click → save zone
 *   - Custom pickaxe right-click → open EnchantGUI
 */
public class PlayerInteractListener implements Listener {
    private final CustomPickaxe plugin;

    public PlayerInteractListener(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        ItemStack hand = player.getItemInHand();
        if (hand == null) return;

        if (isWand(hand)) {
            handleWandInteract(event, player, hand);
            return;
        }

        if (NBTUtil.isCustomPickaxe(hand)) {
            if (event.getAction() == Action.RIGHT_CLICK_AIR || event.getAction() == Action.RIGHT_CLICK_BLOCK) {
                // Right-click with custom pickaxe → open EnchantGUI.
                event.setCancelled(true);
                plugin.getGuiManager().getEnchantGUI().open(player);
            }
            return;
        }

        // Right-click in air with any pickaxe → open EnchantGUI.
        if (event.getAction() == Action.RIGHT_CLICK_AIR && isPickaxe(hand.getType())) {
            event.setCancelled(true);
            plugin.getGuiManager().getEnchantGUI().open(player);
        }
    }

    /** Whether the material is any pickaxe type. */
    private boolean isPickaxe(Material material) {
        if (material == null) return false;
        switch (material) {
            case WOOD_PICKAXE:
            case STONE_PICKAXE:
            case IRON_PICKAXE:
            case GOLD_PICKAXE:
            case DIAMOND_PICKAXE:
                return true;
            default:
                return false;
        }
    }

    /** Identify the wand by its material + display name (per config). */
    private boolean isWand(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) return false;
        String matName = plugin.getConfig().getString("wand.material", "STICK");
        Material expected = Material.matchMaterial(matName);
        if (expected == null) expected = Material.STICK;
        if (item.getType() != expected) return false;
        if (!item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) return false;
        String expectedName = ColorUtil.color(plugin.getConfig().getString("wand.name", "&6&lEnchant Zone Wand"));
        return item.getItemMeta().getDisplayName().equals(expectedName);
    }

    private void handleWandInteract(PlayerInteractEvent event, Player player, ItemStack wand) {
        Action action = event.getAction();
        ZoneManager.Selection sel = plugin.getZoneManager().getSelection(player);

        if (action == Action.LEFT_CLICK_BLOCK) {
            Block b = event.getClickedBlock();
            if (b == null) return;
            event.setCancelled(true);
            sel.corner1 = b.getLocation();
            player.sendMessage(ColorUtil.color("&aCorner 1 set at &e" + b.getX() + ", " + b.getY() + ", " + b.getZ()
                    + " &ain &e" + b.getWorld().getName()));
        } else if (action == Action.RIGHT_CLICK_BLOCK || action == Action.RIGHT_CLICK_AIR) {
            event.setCancelled(true);
            if (player.isSneaking() && action == Action.RIGHT_CLICK_BLOCK) {
                // Save zone.
                if (sel.corner1 == null || sel.corner2 == null) {
                    player.sendMessage(ColorUtil.color("&cBoth corners must be set before saving the zone."));
                    return;
                }
                int id = plugin.getZoneManager().saveZone(player);
                if (id < 0) {
                    player.sendMessage(ColorUtil.color("&cFailed to save zone. Are both corners in the same world?"));
                } else {
                    player.sendMessage(ColorUtil.color("&aZone &e#" + id + " &asaved successfully!"));
                }
            } else {
                // Set corner 2.
                Block b = event.getClickedBlock();
                if (b == null) {
                    player.sendMessage(ColorUtil.color("&cRight-click a block to set Corner 2."));
                    return;
                }
                sel.corner2 = b.getLocation();
                player.sendMessage(ColorUtil.color("&aCorner 2 set at &e" + b.getX() + ", " + b.getY() + ", " + b.getZ()
                        + " &ain &e" + b.getWorld().getName()));
            }
        }
    }
}
