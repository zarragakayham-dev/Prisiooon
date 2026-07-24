package com.custompickaxe.autosell.placeholders;

import com.custompickaxe.CustomPickaxe;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.entity.Player;

/**
 * PlaceholderAPI expansion exposing the player's current AutoSell money
 * multiplier as %autosellmultiplier_multiplier%. The output is formatted
 * through the configured placeholder-format template (e.g. "&7(&9%quantity%&7)")
 * with %quantity% replaced by the multiplier value rounded to 1 decimal.
 */
public class MultiplierPlaceholder extends PlaceholderExpansion {

    private final CustomPickaxe plugin;

    public MultiplierPlaceholder(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getIdentifier() {
        return "autosellmultiplier";
    }

    @Override
    public String getAuthor() {
        return "bry111";
    }

    @Override
    public String getVersion() {
        return plugin.getDescription().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onPlaceholderRequest(Player player, String identifier) {
        if (player == null) return "";
        if (identifier.equals("multiplier")) {
            double multiplier = plugin.getAutoSellMultiplierManager().getMultiplier(player.getUniqueId());
            String format = plugin.getAutoSellConfigManager().getConfig()
                    .getString("placeholder-format", "&7(&9%quantity%&7)");
            String formatted = format.replace("%quantity%", String.format("%.1f", multiplier));
            return formatted.replace("&", "§");
        }
        return null;
    }
}
