package com.custompickaxe.listeners;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerExpChangeEvent;

/**
 * Blocks all external XP gain so the vanilla XP bar exclusively reflects the
 * plugin's pickaxe level progression (driven by {@link com.custompickaxe.managers.XPBarManager}
 * via {@link org.bukkit.entity.Player#setLevel(int)} / {@link org.bukkit.entity.Player#setExp(float)},
 * which do NOT fire {@link PlayerExpChangeEvent}).
 *
 * Cancels every PlayerExpChangeEvent unconditionally — this covers XP from ore
 * mining, mob kills, smelting, fishing, trading, breeding, and orb pickup.
 */
public class XPBlockListener implements Listener {

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlayerExpChange(PlayerExpChangeEvent event) {
        event.setAmount(0);
    }
}
