package com.custompickaxe.enchants;

import org.bukkit.block.Block;
import org.bukkit.entity.Player;

/**
 * Speed — a passive enchantment that applies the Speed potion effect while
 * the player holds the custom pickaxe. The effect is applied and refreshed by
 * PotionEffectListener, not by onActivate (which is for mining-triggered enchants).
 *
 * This class exists to register the enchant in the EnchantManager and provide
 * its YAML metadata. The actual potion effect logic lives in PotionEffectListener.
 */
public class Speed extends CustomEnchant {
    public Speed() {
        super("Speed");
    }

    @Override
    public int onActivate(Player player, Block block, int level) {
        // Speed is a passive enchant — it does not trigger on block break.
        return 0;
    }
}
