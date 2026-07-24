package com.custompickaxe.autosell.managers;

import com.custompickaxe.CustomPickaxe;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;

/**
 * Vault economy hook for the AutoSell system. Resolves the Economy service
 * from Vault at setup time and exposes deposit/balance helpers used by the
 * batched payout and sell-price logic.
 */
public class EconomyManager {

    private final CustomPickaxe plugin;
    private Economy economy;

    public EconomyManager(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    /** Resolve the Vault Economy service. Returns false if Vault or an economy provider is missing. */
    public boolean setupEconomy() {
        if (plugin.getServer().getPluginManager().getPlugin("Vault") == null) {
            return false;
        }
        RegisteredServiceProvider<Economy> rsp = plugin.getServer().getServicesManager().getRegistration(Economy.class);
        if (rsp == null) {
            return false;
        }
        economy = rsp.getProvider();
        return economy != null;
    }

    public void depositPlayer(Player player, double amount) {
        if (economy != null && amount > 0) {
            economy.depositPlayer(player, amount);
        }
    }

    public void depositPlayer(OfflinePlayer player, double amount) {
        if (economy != null && amount > 0) {
            economy.depositPlayer(player, amount);
        }
    }

    public double getBalance(Player player) {
        if (economy != null) {
            return economy.getBalance(player);
        }
        return 0.0;
    }

    public Economy getEconomy() {
        return economy;
    }

    public boolean isReady() {
        return economy != null;
    }
}
