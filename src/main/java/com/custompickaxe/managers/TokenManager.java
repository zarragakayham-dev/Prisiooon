package com.custompickaxe.managers;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.data.PlayerData;
import com.custompickaxe.data.PlayerDataManager;

import java.util.UUID;

/**
 * Built-in token economy. No external plugin dependencies.
 * All token values are stored as longs in each player's YAML file.
 */
public class TokenManager {
    private final CustomPickaxe plugin;
    private final PlayerDataManager pdm;

    public TokenManager(CustomPickaxe plugin) {
        this.plugin = plugin;
        this.pdm = plugin.getPlayerDataManager();
    }

    public long getTokens(UUID uuid) {
        PlayerData data = pdm.getOrLoad(uuid);
        return data.getTokens();
    }

    public void addTokens(UUID uuid, long amount) {
        if (amount <= 0) return;
        PlayerData data = pdm.getOrLoad(uuid);
        data.setTokens(data.getTokens() + amount);
        pdm.save(uuid);
    }

    /** Returns false if the player has fewer than amount tokens. */
    public boolean removeTokens(UUID uuid, long amount) {
        if (amount <= 0) return true;
        PlayerData data = pdm.getOrLoad(uuid);
        if (data.getTokens() < amount) return false;
        data.setTokens(data.getTokens() - amount);
        pdm.save(uuid);
        return true;
    }

    public boolean hasTokens(UUID uuid, long amount) {
        return getTokens(uuid) >= amount;
    }

    /** Add tokens to an offline player (used by console commands). */
    public void addTokensOffline(UUID uuid, long amount) {
        if (amount <= 0) return;
        PlayerData data = pdm.getOffline(uuid);
        data.setTokens(data.getTokens() + amount);
        pdm.saveOffline(uuid, data);
    }

    public boolean removeTokensOffline(UUID uuid, long amount) {
        if (amount <= 0) return true;
        PlayerData data = pdm.getOffline(uuid);
        if (data.getTokens() < amount) return false;
        data.setTokens(data.getTokens() - amount);
        pdm.saveOffline(uuid, data);
        return true;
    }

    public long getTokensOffline(UUID uuid) {
        return pdm.getOffline(uuid).getTokens();
    }
}
