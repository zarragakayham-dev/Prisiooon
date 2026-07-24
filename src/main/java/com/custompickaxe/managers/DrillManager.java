package com.custompickaxe.managers;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.data.PlayerData;
import com.custompickaxe.utils.ColorUtil;
import com.custompickaxe.utils.FormulaUtil;
import com.custompickaxe.utils.ItemBuilder;
import com.custompickaxe.utils.NBTUtil;
import com.custompickaxe.autosell.managers.SellPriceManager;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Collection;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class DrillManager {
    private static final String NBT_KEY = "custompickaxe.drill";
    private static final String NBT_TYPE_KEY = "custompickaxe.drill.type";

    private final CustomPickaxe plugin;
    private File file;
    private FileConfiguration config;
    private final Map<String, DrillDefinition> drills = new ConcurrentHashMap<>();
    private final Map<UUID, Long> cooldowns = new ConcurrentHashMap<>();
    private final java.util.Set<Location> activeDrillBlocks = ConcurrentHashMap.newKeySet();

    public DrillManager(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    public void reload() {
        drills.clear();
        file = new File(plugin.getDataFolder(), "drills.yml");
        if (!file.exists()) plugin.saveResource("drills.yml", false);
        config = YamlConfiguration.loadConfiguration(file);

        for (String key : config.getKeys(false)) {
            ConfigurationSection sec = config.getConfigurationSection(key);
            if (sec == null) continue;
            DrillDefinition def = loadDefinition(key, sec);
            if (def != null) {
                drills.put(key, def);
                plugin.getLogger().info("Loaded drill: " + key);
            }
        }
    }

    private DrillDefinition loadDefinition(String key, ConfigurationSection sec) {
        try {
            DrillDefinition def = new DrillDefinition();
            def.key = key;
            def.rawName = sec.getString("raw-name", key);
            def.material = Material.matchMaterial(sec.getString("material", "HOPPER"));
            if (def.material == null) def.material = Material.HOPPER;
            def.data = (short) sec.getInt("data", 0);
            def.name = sec.getString("name", key);
            def.lore = sec.getStringList("lore");
            def.area = parseIntSafe(sec.getString("area", "5"), 5);
            def.speed = parseIntSafe(sec.getString("speed", "1"), 1);
            def.countBlocks = sec.getBoolean("count-blocks", true);
            def.giveTokens = sec.getBoolean("give-tokens", true);
            def.tokensPercentage = sec.getString("tokens-percentage", "0");
            def.autoSell = sec.getBoolean("auto-sell-items-broken", true);

            ConfigurationSection cd = sec.getConfigurationSection("cooldown");
            if (cd != null) {
                def.cooldownEnabled = cd.getBoolean("enabled", false);
                def.cooldownTime = parseIntSafe(cd.getString("time", "5"), 5);
                ConfigurationSection cdm = cd.getConfigurationSection("message");
                if (cdm != null) {
                    def.cooldownMessageEnabled = cdm.getBoolean("enabled", true);
                    def.cooldownMessageLines = cdm.getStringList("lines");
                }
            }

            ConfigurationSection naz = sec.getConfigurationSection("no-allowed-zone");
            if (naz != null) {
                def.noZoneEnabled = naz.getBoolean("enabled", true);
                def.noZoneMessage = naz.getStringList("message");
            }

            return def;
        } catch (Throwable t) {
            plugin.getLogger().warning("Failed to load drill '" + key + "': " + t.getMessage());
            return null;
        }
    }

    private static int parseIntSafe(String value, int defaultValue) {
        if (value == null) return defaultValue;
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    public DrillDefinition getDrill(String key) { return drills.get(key); }
    public Collection<DrillDefinition> getAllDrills() { return drills.values(); }

    public ItemStack createDrillItem(String drillKey, int amount) {
        DrillDefinition def = drills.get(drillKey);
        if (def == null) return null;

        ItemBuilder builder = new ItemBuilder(def.material, Math.max(1, amount), def.data)
                .name(def.name)
                .lore(def.lore);
        ItemStack item = builder.build();
        item = NBTUtil.setStringNBT(item, NBT_KEY, "true");
        item = NBTUtil.setStringNBT(item, NBT_TYPE_KEY, drillKey);
        return item;
    }

    public String getDrillType(ItemStack item) {
        if (item == null) return null;
        String isDrill = NBTUtil.getStringNBT(item, NBT_KEY);
        if (!"true".equals(isDrill)) return null;
        return NBTUtil.getStringNBT(item, NBT_TYPE_KEY);
    }

    public boolean isOnCooldown(UUID playerId) {
        Long until = cooldowns.get(playerId);
        if (until == null) return false;
        if (System.currentTimeMillis() < until) return true;
        cooldowns.remove(playerId);
        return false;
    }

    public void startCooldown(UUID playerId, int seconds) {
        if (seconds <= 0) return;
        cooldowns.put(playerId, System.currentTimeMillis() + seconds * 1000L);
    }

    public void sendCooldownMessage(Player player, DrillDefinition def) {
        if (!def.cooldownMessageEnabled) return;
        for (String line : def.cooldownMessageLines) {
            player.sendMessage(ColorUtil.color(line));
        }
    }

    public void sendNoZoneMessage(Player player, DrillDefinition def) {
        if (!def.noZoneEnabled) return;
        for (String line : def.noZoneMessage) {
            player.sendMessage(ColorUtil.color(line));
        }
    }

    /**
     * Begin the drill mining sequence at the given placement location.
     *
     * The drill block is placed as a REAL physical block in the world (not a
     * packet-based fake). This ensures it remains visible and persistent —
     * previous implementations used sendBlockChange which created a visual
     * that disappeared after ~1 second because the underlying block was AIR.
     *
     * The drill block visually descends one layer at a time alongside the
     * mining area, starting 1 above the top of the zone and ending 1 above
     * the bottom. The mining area moves downward layer by layer until the
     * zone's bottom Y is reached, then the block is removed and tokens are
     * awarded.
     */
    public void startDrill(Player player, ZoneManager.Zone zone, DrillDefinition def, Location placeLoc) {
        World world = placeLoc.getWorld();
        if (world == null) return;

        int cx = placeLoc.getBlockX();
        int cz = placeLoc.getBlockZ();
        int topY = zone.maxY;
        int bottomY = zone.minY;

        int area = def.area;
        int startOffset = -(area / 2);

        long tickDelay = Math.max(1L, 20L / Math.max(1, def.speed));

        plugin.getSummaryManager().recordDrillProc(player.getUniqueId(), def.rawName);
        plugin.getSummaryManager().startTimerForDrill(player);

        // The drill block visually descends one layer at a time alongside
        // the mining area, starting 1 above the top layer and ending 1 above
        // the bottom layer. It is moved (removed + re-placed) every tick so
        // the player sees it travel downward as the mine is consumed.
        int drillStartY = topY + 1;

        BukkitTask[] taskHolder = new BukkitTask[1];
        final int[] currentY = {topY};
        final int[] drillY = {drillStartY};

        // Place the initial drill block on the surface.
        placeDrillBlock(world, cx, drillY[0], cz, def.material, def.data);

        taskHolder[0] = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (currentY[0] < bottomY) {
                // Mining complete — remove the drill block and award tokens.
                if (def.giveTokens) {
                    giveDrillTokens(player, def);
                }
                removeDrillBlock(world, cx, drillY[0], cz);
                taskHolder[0].cancel();
                return;
            }

            // Mine the current layer.
            for (int di = 0; di < area; di++) {
                for (int dj = 0; dj < area; dj++) {
                    int x = cx + startOffset + di;
                    int z = cz + startOffset + dj;
                    if (x < zone.minX || x > zone.maxX || z < zone.minZ || z > zone.maxZ) continue;
                    Block b = world.getBlockAt(x, currentY[0], z);
                    if (b.getType() == Material.AIR || b.getType() == Material.BEDROCK) continue;

                    Material blockMaterial = b.getType();
                    byte blockData = b.getData();
                    b.setType(Material.AIR);

                    if (def.autoSell) {
                        sellBlockForDrill(player, blockMaterial, blockData);
                    }

                    if (def.countBlocks) {
                        PlayerData data = plugin.getPlayerDataManager().getOrLoad(player.getUniqueId());
                        data.setBlocksMined(data.getBlocksMined() + 1);
                    }
                }
            }

            // Move the drill block down one layer so it visually descends.
            removeDrillBlock(world, cx, drillY[0], cz);
            drillY[0]--;
            placeDrillBlock(world, cx, drillY[0], cz, def.material, def.data);

            currentY[0]--;
        }, 0L, tickDelay);
    }

    /** Place a real physical drill block in the world. */
    private void placeDrillBlock(World world, int x, int y, int z, Material material, short data) {
        Location loc = new Location(world, x, y, z);
        Block block = world.getBlockAt(x, y, z);
        // Only place if the spot is air — don't overwrite existing solid blocks.
        if (block.getType() == Material.AIR) {
            block.setType(material);
            block.setData((byte) data);
        }
        activeDrillBlocks.add(loc);
    }

    /** Remove the physical drill block and restore the spot to air. */
    private void removeDrillBlock(World world, int x, int y, int z) {
        Location loc = new Location(world, x, y, z);
        Block block = world.getBlockAt(x, y, z);
        block.setType(Material.AIR);
        activeDrillBlocks.remove(loc);
    }

    /** Check whether a location currently has an active drill block. */
    public boolean isVisualBlock(Location loc) {
        return activeDrillBlocks.contains(loc);
    }

    private void sellBlockForDrill(Player player, Material material, byte data) {
        CustomPickaxe plugin = CustomPickaxe.getInstance();
        if (plugin.getAutoSellSellPriceManager() == null) return;

        SellPriceManager sellPriceManager = plugin.getAutoSellSellPriceManager();
        Double basePrice = null;
        if (sellPriceManager.hasSellPrice(material, data)) {
            basePrice = sellPriceManager.getSellPrice(material, data);
        } else {
            String allItemsSold = plugin.getAutoSellConfigManager().getConfig().getString("all-items-sold", "disable");
            if (allItemsSold.equalsIgnoreCase("enable")) {
                basePrice = plugin.getAutoSellConfigManager().getConfig().getDouble("all-items-price", 3000.0);
            } else {
                return;
            }
        }
        if (basePrice == null || basePrice <= 0) return;

        double multiplier = plugin.getAutoSellMultiplierManager().getMultiplier(player.getUniqueId());
        double finalPrice = basePrice * multiplier;
        plugin.getAutoSellMoneyBatchManager().addPendingMoney(player.getUniqueId(), finalPrice);
        plugin.getSummaryManager().recordMoney(player.getUniqueId(), finalPrice);
    }

    private void giveDrillTokens(Player player, DrillDefinition def) {
        long currentTokens = plugin.getTokenManager().getTokens(player.getUniqueId());
        String formula = def.tokensPercentage.replace("%player_tokens%", String.valueOf(currentTokens));
        double result = FormulaUtil.evaluate(formula, 0, 0);
        long toGive = (long) Math.floor(result);
        if (toGive > 0) {
            plugin.getTokenManager().addTokens(player.getUniqueId(), toGive);
        }
    }

    public static class DrillDefinition {
        public String key;
        public String rawName;
        public Material material;
        public short data;
        public String name;
        public List<String> lore = new ArrayList<>();
        public int area = 5;
        public int speed = 1;
        public boolean cooldownEnabled = false;
        public int cooldownTime = 5;
        public boolean cooldownMessageEnabled = true;
        public List<String> cooldownMessageLines = new ArrayList<>();
        public boolean noZoneEnabled = true;
        public List<String> noZoneMessage = new ArrayList<>();
        public boolean countBlocks = true;
        public boolean giveTokens = true;
        public String tokensPercentage = "0";
        public boolean autoSell = true;
    }
}
