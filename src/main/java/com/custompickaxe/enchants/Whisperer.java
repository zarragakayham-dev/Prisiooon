package com.custompickaxe.enchants;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.managers.WhispererManager;
import com.custompickaxe.managers.ZoneManager;
import com.custompickaxe.utils.ColorUtil;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import java.util.List;

/**
 * Feature 3 — Whisperer enchantment.
 *
 * On activation while mining inside a zone, spawns a flying baby zombie at
 * the top-center of the mine region. The zombie mines blocks downward using
 * the owning player's pickaxe + enchantments, with all token/enchant rewards
 * credited to the player. The zombie despawns after `zombie-duration`
 * seconds (see enchants/Whisperer.yml).
 *
 * Activation follows the same pattern as JackHammer/TokenHammer: the chance
 * roll happens in BlockBreakListener via finalChance(level); on a successful
 * roll onActivate runs, applies the effect, and sends the "activated" message
 * so the player gets visible confirmation the enchant triggered.
 */
public class Whisperer extends CustomEnchant {
    public Whisperer() {
        super("Whisperer");
    }

    @Override
    public int onActivate(Player player, Block block, int level) {
        CustomPickaxe plugin = CustomPickaxe.getInstance();

        // Only spawn a zombie if the player is mining inside a defined zone.
        ZoneManager.Zone zone = plugin.getZoneManager().getZoneAt(block.getLocation());
        if (zone == null) return 0;

        WhispererManager manager = plugin.getWhispererManager();
        if (manager == null) return 0;

        // Apply the effect: spawn the mining zombie.
        manager.spawnZombie(player, zone, level);

        // Send the activation message — skip during Whisperer-zombie mining and
        // when the player has toggled this enchant's proc message OFF.
        if (!CustomEnchant.isSuppressMessages()) {
            com.custompickaxe.data.PlayerData pd = plugin.getPlayerDataManager().getOrLoad(player.getUniqueId());
            boolean procEnabled = !isToggleProcMessageEnabled() || pd.isProcMessageEnabled(getRawName());
            if (procEnabled) {
                List<String> messages = getMessage("activated");
                if (!messages.isEmpty()) {
                    for (String line : messages) {
                        player.sendMessage(ColorUtil.color(line));
                    }
                }
            }
        }

        CustomPickaxe.getInstance().getSummaryManager().recordProc(player.getUniqueId(), getRawName());
        return 0;
    }
}
