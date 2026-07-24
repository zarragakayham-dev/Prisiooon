package com.custompickaxe.autosell.managers;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.autosell.models.MultiplierReason;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Loads/saves per-player money multipliers from `multipliers.yml` in the
 * plugin's main data folder. Each player has a `total` multiplier (the value
 * actually applied to sell prices) and a list of `MultiplierReason` entries
 * recording how the multiplier was built up (shown in the multipliers GUI).
 */
public class MultiplierManager {

    private final CustomPickaxe plugin;
    private final Map<UUID, Double> playerMultipliers;
    private final Map<UUID, List<MultiplierReason>> playerReasons;
    private File multipliersFile;
    private FileConfiguration multipliersConfig;

    public MultiplierManager(CustomPickaxe plugin) {
        this.plugin = plugin;
        this.playerMultipliers = new HashMap<>();
        this.playerReasons = new HashMap<>();
        setupMultipliersFile();
    }

    private void setupMultipliersFile() {
        File autosellDir = new File(plugin.getDataFolder(), "autosell");
        if (!autosellDir.exists()) autosellDir.mkdirs();
        multipliersFile = new File(autosellDir, "multipliers.yml");
        if (!multipliersFile.exists()) {
            try {
                multipliersFile.createNewFile();
            } catch (IOException e) {
                plugin.getLogger().severe("Could not create autosell/multipliers.yml: " + e.getMessage());
            }
        }
        multipliersConfig = YamlConfiguration.loadConfiguration(multipliersFile);
    }

    public void loadMultipliers() {
        playerMultipliers.clear();
        playerReasons.clear();

        if (multipliersConfig.contains("players")) {
            ConfigurationSection playersSection = multipliersConfig.getConfigurationSection("players");
            if (playersSection == null) return;
            for (String uuidString : playersSection.getKeys(false)) {
                UUID uuid;
                try { uuid = UUID.fromString(uuidString); } catch (IllegalArgumentException e) { continue; }
                double totalMultiplier = multipliersConfig.getDouble("players." + uuidString + ".total", 1.0);
                playerMultipliers.put(uuid, totalMultiplier);

                List<MultiplierReason> reasons = new ArrayList<>();
                if (multipliersConfig.contains("players." + uuidString + ".reasons")) {
                    List<Map<?, ?>> reasonsList = multipliersConfig.getMapList("players." + uuidString + ".reasons");
                    for (Map<?, ?> reasonMap : reasonsList) {
                        Object multObj = reasonMap.get("multiplier");
                        Object reasonObj = reasonMap.get("reason");
                        Object tsObj = reasonMap.get("timestamp");
                        if (multObj == null || reasonObj == null || tsObj == null) continue;
                        double multiplier = ((Number) multObj).doubleValue();
                        String reason = String.valueOf(reasonObj);
                        long timestamp = ((Number) tsObj).longValue();
                        reasons.add(new MultiplierReason(multiplier, reason, timestamp));
                    }
                }
                playerReasons.put(uuid, reasons);
            }
        }
        plugin.getLogger().info("Loaded multipliers for " + playerMultipliers.size() + " players.");
    }

    public void saveMultipliers() {
        multipliersConfig.set("players", null);

        for (Map.Entry<UUID, Double> entry : playerMultipliers.entrySet()) {
            String uuidString = entry.getKey().toString();
            multipliersConfig.set("players." + uuidString + ".total", entry.getValue());

            List<MultiplierReason> reasons = playerReasons.get(entry.getKey());
            if (reasons != null && !reasons.isEmpty()) {
                List<Map<String, Object>> reasonsList = new ArrayList<>();
                for (MultiplierReason reason : reasons) {
                    Map<String, Object> reasonMap = new HashMap<>();
                    reasonMap.put("multiplier", reason.getMultiplier());
                    reasonMap.put("reason", reason.getReason());
                    reasonMap.put("timestamp", reason.getTimestamp());
                    reasonsList.add(reasonMap);
                }
                multipliersConfig.set("players." + uuidString + ".reasons", reasonsList);
            }
        }
        try {
            multipliersConfig.save(multipliersFile);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save multipliers.yml: " + e.getMessage());
        }
    }

    public double getMultiplier(UUID uuid) {
        return playerMultipliers.getOrDefault(uuid, 1.0);
    }

    public void giveMultiplier(UUID uuid, double multiplier, String reason) {
        double currentMultiplier = getMultiplier(uuid);
        double newMultiplier = currentMultiplier + multiplier;
        playerMultipliers.put(uuid, newMultiplier);

        List<MultiplierReason> reasons = playerReasons.computeIfAbsent(uuid, k -> new ArrayList<>());
        reasons.add(new MultiplierReason(multiplier, reason, System.currentTimeMillis()));

        saveMultipliers();
    }

    public void setMultiplier(UUID uuid, double multiplier, String reason) {
        playerMultipliers.put(uuid, multiplier);

        List<MultiplierReason> reasons = playerReasons.computeIfAbsent(uuid, k -> new ArrayList<>());
        reasons.clear();
        reasons.add(new MultiplierReason(multiplier, reason, System.currentTimeMillis()));

        saveMultipliers();
    }

    public List<MultiplierReason> getReasons(UUID uuid) {
        return playerReasons.getOrDefault(uuid, new ArrayList<>());
    }
}
