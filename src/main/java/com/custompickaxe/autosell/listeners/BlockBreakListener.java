package com.custompickaxe.autosell.listeners;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.autosell.managers.MoneyBatchManager;
import com.custompickaxe.autosell.managers.SellPriceManager;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;

/**
 * AutoSell block-break listener.
 *
 * On every successful block break, resolves the block's sell price (from the
 * per-material price table, or the global all-items fallback if enabled),
 * multiplies it by the player's money multiplier, and queues the payout into
 * the {@link MoneyBatchManager} so Vault is only hit once every 0.5s per player
 * instead of once per block.
 *
 * Compatibility with the existing enchantment listeners:
 *   - Runs at {@link EventPriority#HIGHEST} with ignoreCancelled=true. The
 *     existing CustomPickaxe BlockBreakListener runs at MONITOR (after HIGHEST),
 *     so this listener sells the original block first, then the existing
 *     listener rolls enchants. None of the existing enchants read the original
 *     block's type (JackHammer/Whisperer use coordinates/location only), so
 *     clearing the block to AIR here is safe.
 *   - It never cancels the event; it only clears the block + exp so the player
 *     isn't double-paid in items + money.
 *   - JackHammer breaks its collateral layer blocks via Block.breakNaturally(),
 *     which does NOT fire a new BlockBreakEvent. To route those through
 *     AutoSell, JackHammer calls the static {@link #sellBlock(Player, Block)}
 *     helper for each collateral block.
 *   - Whisperer spawns mobs and breaks no blocks, so it needs no integration.
 *   - TokenHammer gives tokens (no block breaks); if it ever triggers a block
 *     break, that break fires this listener normally.
 */
public class BlockBreakListener implements Listener {

    private final CustomPickaxe plugin;

    public BlockBreakListener(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (player == null) return;
        if (player.getGameMode() == GameMode.CREATIVE) return;
        if (plugin.getAutoSellSellPriceManager() == null) return; // AutoSell disabled (no economy)

        if (processBlock(plugin, player, event.getBlock())) {
            // Sold — strip drops/exp so the player isn't double-paid in items.
            event.setExpToDrop(0);
        }
    }

    /**
     * Run a single block through the AutoSell pipeline: resolve its sell price,
     * apply the player's multiplier, queue the money into the batch manager,
     * and set the block to AIR so no item drops.
     *
     * Returns true if the block was sold (had a sell price or the all-items
     * fallback was enabled), false otherwise (caller should let the block drop
     * normally, e.g. via Block.breakNaturally()).
     */
    private static boolean processBlock(CustomPickaxe plugin, Player player, Block block) {
        if (player == null || block == null) return false;
        Material material = block.getType();
        if (material == Material.AIR) return false;

        SellPriceManager sellPriceManager = plugin.getAutoSellSellPriceManager();
        if (sellPriceManager == null) return false;
        byte data = block.getData();

        Double basePrice = null;
        if (sellPriceManager.hasSellPrice(material, data)) {
            basePrice = sellPriceManager.getSellPrice(material, data);
        } else {
            String allItemsSold = plugin.getAutoSellConfigManager().getConfig().getString("all-items-sold", "disable");
            if (allItemsSold.equalsIgnoreCase("enable")) {
                basePrice = plugin.getAutoSellConfigManager().getConfig().getDouble("all-items-price", 3000.0);
            } else {
                return false;
            }
        }
        if (basePrice == null || basePrice <= 0) return false;

        double multiplier = plugin.getAutoSellMultiplierManager().getMultiplier(player.getUniqueId());
        double finalPrice = basePrice * multiplier;

        plugin.getAutoSellMoneyBatchManager().addPendingMoney(player.getUniqueId(), finalPrice);
        plugin.getSummaryManager().recordMoney(player.getUniqueId(), finalPrice);
        block.setType(Material.AIR);
        return true;
    }

    /**
     * Public entry point for other plugin code to sell a block through AutoSell
     * without a BlockBreakEvent — used by JackHammer for its collateral layer
     * blocks (Block.breakNaturally() does not fire BlockBreakEvent, so they
     * would otherwise bypass AutoSell).
     *
     * Sells the block (price × multiplier → batch) and sets it to AIR. Returns
     * true if the block had a sell price and was processed; false if AutoSell
     * is disabled or the block had no price (caller should break normally).
     */
    public static boolean sellBlock(Player player, Block block) {
        CustomPickaxe plugin = CustomPickaxe.getInstance();
        if (plugin == null || plugin.getAutoSellSellPriceManager() == null) return false;
        return processBlock(plugin, player, block);
    }
}
