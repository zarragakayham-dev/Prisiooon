package com.custompickaxe;

import com.custompickaxe.autosell.commands.MultiplierGiveCommand;
import com.custompickaxe.autosell.commands.MultiplierSetCommand;
import com.custompickaxe.autosell.commands.MultipliersCommand;
import com.custompickaxe.autosell.commands.ReloadCommand;
import com.custompickaxe.autosell.commands.SellPriceCommand;
import com.custompickaxe.autosell.listeners.MenuListener;
import com.custompickaxe.autosell.managers.ConfigManager;
import com.custompickaxe.autosell.managers.EconomyManager;
import com.custompickaxe.autosell.managers.MenuManager;
import com.custompickaxe.autosell.managers.MoneyBatchManager;
import com.custompickaxe.autosell.managers.MultiplierManager;
import com.custompickaxe.autosell.managers.SellPriceManager;
import com.custompickaxe.autosell.placeholders.MultiplierPlaceholder;
import com.custompickaxe.admin.AdminEditorManager;
import com.custompickaxe.commands.BombsCommand;
import com.custompickaxe.commands.CustomPickaxeCommand;
import com.custompickaxe.commands.EnchantWandCommand;
import com.custompickaxe.commands.GiveFirstJoinPickaxeCommand;
import com.custompickaxe.commands.MineCommand;
import com.custompickaxe.commands.PMineCommand;
import com.custompickaxe.commands.TokensCommand;
import com.custompickaxe.data.PlayerDataManager;
import com.custompickaxe.gui.GUIManager;
import com.custompickaxe.listeners.BlockBreakListener;
import com.custompickaxe.listeners.InventoryClickListener;
import com.custompickaxe.listeners.PickaxeProtectionListener;
import com.custompickaxe.listeners.BombListener;
import com.custompickaxe.listeners.PlayerInteractListener;
import com.custompickaxe.listeners.PlayerJoinQuitListener;
import com.custompickaxe.listeners.PotionEffectListener;
import com.custompickaxe.listeners.XPBlockListener;
import com.custompickaxe.managers.EnchantManager;
import com.custompickaxe.managers.PickaxeManager;
import com.custompickaxe.managers.SummaryManager;
import com.custompickaxe.managers.TokenManager;
import com.custompickaxe.managers.WhispererManager;
import com.custompickaxe.managers.XPBarManager;
import com.custompickaxe.managers.ZoneManager;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;

/**
 * CustomPickaxe — feature-rich mining plugin.
 *
 * Systems:
 *   - Custom enchantments (YAML-driven, zone-restricted, GUI-based)
 *   - Pickaxe level progression
 *   - Block break milestone rewards
 *   - Built-in token economy
 *   - Custom pickaxe with dynamic lore
 *   - Staff wand for defining enchantment zones
 *   - Pickaxe restriction & keep-on-death protection
 *   - 30-second mining summary with hover tooltip
 *
 * All player data is stored in per-player YAML files. No external plugin
 * dependencies are required.
 */
public class CustomPickaxe extends JavaPlugin {
    private static CustomPickaxe instance;

    private PlayerDataManager playerDataManager;
    private TokenManager tokenManager;
    private ZoneManager zoneManager;
    private EnchantManager enchantManager;
    private PickaxeManager pickaxeManager;
    private GUIManager guiManager;
    private XPBarManager xpBarManager;       // Feature 1 — visual XP bar
    private WhispererManager whispererManager; // Feature 3 — Whisperer zombies
    private SummaryManager summaryManager;   // 30-second mining summary

    // AutoSell system (integrated module) — managers.
    private ConfigManager autoSellConfigManager;
    private EconomyManager autoSellEconomyManager;
    private SellPriceManager autoSellSellPriceManager;
    private MultiplierManager autoSellMultiplierManager;
    private MenuManager autoSellMenuManager;
    private MoneyBatchManager autoSellMoneyBatchManager;
    private com.custompickaxe.managers.DrillManager drillManager;
    private com.custompickaxe.managers.BombManager bombManager;
    private com.custompickaxe.managers.MineManager mineManager;
    private AdminEditorManager adminEditorManager;

    // Separate config files.
    private FileConfiguration blockRewardsConfig;
    private FileConfiguration pickaxeLevelsConfig;
    private FileConfiguration enchantGuiConfig;
    private FileConfiguration purchaseConfig;

    @Override
    public void onEnable() {
        instance = this;

        // Save default configs.
        saveDefaultConfig();
        saveResourceIfMissing("block-rewards.yml");
        saveResourceIfMissing("pickaxe-levels.yml");
        saveResourceIfMissing("EnchantGUI.yml");
        saveResourceIfMissing("PurchaseEnchant.yml");
        saveResourceIfMissing("enchants/TokenHammer.yml");
        saveResourceIfMissing("enchants/JackHammer.yml");
        saveResourceIfMissing("enchants/Whisperer.yml");
        saveResourceIfMissing("enchants/Speed.yml");
        saveResourceIfMissing("enchants/Haste.yml");
        saveResourceIfMissing("drills.yml");
        saveResourceIfMissing("bombs.yml");
        // AutoSell packaged resources (live under the autosell/ subfolder).
        saveResourceIfMissing("autosell/autosellconfiguration.yml");
        saveResourceIfMissing("autosell/menu.yml");

        // Load separate config files.
        loadSubConfigs();

        // Initialize managers.
        playerDataManager = new PlayerDataManager(this);
        tokenManager = new TokenManager(this);
        zoneManager = new ZoneManager(this);
        enchantManager = new EnchantManager(this);
        pickaxeManager = new PickaxeManager(this);
        guiManager = new GUIManager(this);
        xpBarManager = new XPBarManager(this);
        whispererManager = new WhispererManager(this);
        summaryManager = new SummaryManager(this);
        drillManager = new com.custompickaxe.managers.DrillManager(this);
        drillManager.reload();
        bombManager = new com.custompickaxe.managers.BombManager(this);
        bombManager.reload();
        mineManager = new com.custompickaxe.managers.MineManager(this);
        adminEditorManager = new AdminEditorManager(this);

        enchantManager.reload();

        // --- AutoSell system initialization ---
        // Config + economy first; the other managers depend on them.
        autoSellConfigManager = new ConfigManager(this);
        autoSellEconomyManager = new EconomyManager(this);
        if (!autoSellEconomyManager.setupEconomy()) {
            getLogger().severe("Vault or an economy plugin was not found! AutoSell system disabled.");
        } else {
            autoSellSellPriceManager = new SellPriceManager(this);
            autoSellMultiplierManager = new MultiplierManager(this);
            autoSellMenuManager = new MenuManager(this);
            autoSellMoneyBatchManager = new MoneyBatchManager(this);
            autoSellSellPriceManager.loadPrices();
            autoSellMultiplierManager.loadMultipliers();
            getLogger().info("AutoSell system enabled.");
        }

        // Register commands.
        getCommand("enchantwand").setExecutor(new EnchantWandCommand(this));
        getCommand("tokens").setExecutor(new TokensCommand(this));
        getCommand("custompickaxe").setExecutor(new CustomPickaxeCommand(this));
        getCommand("givefirstjoinpickaxe").setExecutor(new GiveFirstJoinPickaxeCommand(this));
        getCommand("drills").setExecutor(new com.custompickaxe.commands.DrillsCommand(this));
        getCommand("bombs").setExecutor(new BombsCommand(this));
        getCommand("pmine").setExecutor(new PMineCommand(this));
        getCommand("mine").setExecutor(new MineCommand(this));
        registerAutoSellCommands();

        // Register listeners.
        getServer().getPluginManager().registerEvents(new PlayerJoinQuitListener(this), this);
        getServer().getPluginManager().registerEvents(new BlockBreakListener(this), this);
        getServer().getPluginManager().registerEvents(new InventoryClickListener(this), this);
        getServer().getPluginManager().registerEvents(new PlayerInteractListener(this), this);
        // Block all external XP gain — the XP bar is exclusively driven by the pickaxe level system.
        getServer().getPluginManager().registerEvents(new XPBlockListener(), this);
        // Feature 3 — register the Whisperer manager so its suffocation handler fires.
        getServer().getPluginManager().registerEvents(whispererManager, this);
        // Pickaxe restriction & keep-on-death listener.
        getServer().getPluginManager().registerEvents(new PickaxeProtectionListener(this), this);
        // Drill placement listener.
        getServer().getPluginManager().registerEvents(new com.custompickaxe.listeners.DrillPlaceListener(this), this);
        // Passive potion-effect enchantments (Speed, Haste).
        getServer().getPluginManager().registerEvents(new PotionEffectListener(this), this);
        // Bomb system listener.
        getServer().getPluginManager().registerEvents(new BombListener(this), this);
        // AutoSell listeners — BlockBreakListener at HIGHEST (runs after the
        // existing MONITOR listener and after enchant activation), plus the
        // multipliers-menu click handler.
        registerAutoSellListeners();

        // Register PlaceholderAPI expansion if available.
        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null
                && autoSellMultiplierManager != null) {
            new MultiplierPlaceholder(this).register();
            getLogger().info("PlaceholderAPI hook registered!");
        }

        // Start auto-save.
        playerDataManager.startAutoSave();

        // Feature 3 — start the Whisperer zombie AI/boundary task.
        whispererManager.start();

        // Refresh every online player's pickaxe lore once per second so that
        // dynamic placeholders like %blocksbroken% stay up to date while mining.
        // Feature 1 — also refresh the visual XP bar here so it stays pinned.
        getServer().getScheduler().runTaskTimer(this, () -> {
            for (org.bukkit.entity.Player p : getServer().getOnlinePlayers()) {
                pickaxeManager.refreshPickaxeInInventory(p);
                xpBarManager.refresh(p);
            }
        }, 20L, 20L);

        getLogger().info("CustomPickaxe enabled.");
    }

    @Override
    public void onDisable() {
        if (whispererManager != null) {
            whispererManager.stop();
        }
        if (summaryManager != null) {
            summaryManager.shutdown();
        }
        if (playerDataManager != null) {
            playerDataManager.shutdown();
        }
        // AutoSell — flush pending payouts then persist data tables.
        if (autoSellMoneyBatchManager != null) {
            autoSellMoneyBatchManager.shutdown();
        }
        if (autoSellSellPriceManager != null) {
            autoSellSellPriceManager.savePrices();
        }
        if (autoSellMultiplierManager != null) {
            autoSellMultiplierManager.saveMultipliers();
        }
        getLogger().info("CustomPickaxe disabled.");
    }

    /** Register the AutoSell command executors (guarded so a missing command in plugin.yml doesn't NPE). */
    private void registerAutoSellCommands() {
        if (getCommand("sellprice") != null) getCommand("sellprice").setExecutor(new SellPriceCommand(this));
        if (getCommand("multipliergive") != null) getCommand("multipliergive").setExecutor(new MultiplierGiveCommand(this));
        if (getCommand("multiplierset") != null) getCommand("multiplierset").setExecutor(new MultiplierSetCommand(this));
        if (getCommand("multipliers") != null) getCommand("multipliers").setExecutor(new MultipliersCommand(this));
        if (getCommand("autosellreload") != null) getCommand("autosellreload").setExecutor(new ReloadCommand(this));
    }

    /** Register AutoSell listeners (only when the economy hook succeeded). */
    private void registerAutoSellListeners() {
        if (autoSellEconomyManager == null || !autoSellEconomyManager.isReady()) return;
        getServer().getPluginManager().registerEvents(
                new com.custompickaxe.autosell.listeners.BlockBreakListener(this), this);
        getServer().getPluginManager().registerEvents(new MenuListener(this), this);
    }

    /** Reload all YAML configs without restarting. */
    public void reloadAll() {
        reloadConfig();
        loadSubConfigs();
        zoneManager.reload();
        enchantManager.reload();
        if (drillManager != null) drillManager.reload();
        if (bombManager != null) bombManager.reload();
    }

    /** Load the auxiliary YAML config files from disk. */
    private void loadSubConfigs() {
        blockRewardsConfig = loadYaml("block-rewards.yml");
        pickaxeLevelsConfig = loadYaml("pickaxe-levels.yml");
        enchantGuiConfig = loadYaml("EnchantGUI.yml");
        purchaseConfig = loadYaml("PurchaseEnchant.yml");
    }

    private FileConfiguration loadYaml(String name) {
        File file = new File(getDataFolder(), name);
        if (!file.exists()) saveResourceIfMissing(name);
        return YamlConfiguration.loadConfiguration(file);
    }

    private void saveResourceIfMissing(String name) {
        File file = new File(getDataFolder(), name);
        if (file.exists()) return;
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        try {
            saveResource(name, false);
        } catch (IllegalArgumentException e) {
            // Resource not packaged; create empty file as fallback.
            try { file.createNewFile(); } catch (IOException ignored) {}
        }
    }

    // --- Static / accessor API ---

    public static CustomPickaxe getInstance() { return instance; }

    public PlayerDataManager getPlayerDataManager() { return playerDataManager; }
    public TokenManager getTokenManager() { return tokenManager; }
    public ZoneManager getZoneManager() { return zoneManager; }
    public EnchantManager getEnchantManager() { return enchantManager; }
    public PickaxeManager getPickaxeManager() { return pickaxeManager; }
    public GUIManager getGuiManager() { return guiManager; }
    public XPBarManager getXpBarManager() { return xpBarManager; }
    public WhispererManager getWhispererManager() { return whispererManager; }
    public SummaryManager getSummaryManager() { return summaryManager; }

    public FileConfiguration getBlockRewardsConfig() { return blockRewardsConfig; }
    public FileConfiguration getPickaxeLevelsConfig() { return pickaxeLevelsConfig; }
    public FileConfiguration getEnchantGuiConfig() { return enchantGuiConfig; }
    public FileConfiguration getPurchaseConfig() { return purchaseConfig; }

    // --- AutoSell manager accessors ---
    public ConfigManager getAutoSellConfigManager() { return autoSellConfigManager; }
    public EconomyManager getAutoSellEconomyManager() { return autoSellEconomyManager; }
    public SellPriceManager getAutoSellSellPriceManager() { return autoSellSellPriceManager; }
    public MultiplierManager getAutoSellMultiplierManager() { return autoSellMultiplierManager; }
    public MenuManager getAutoSellMenuManager() { return autoSellMenuManager; }
    public MoneyBatchManager getAutoSellMoneyBatchManager() { return autoSellMoneyBatchManager; }
    public com.custompickaxe.managers.DrillManager getDrillManager() { return drillManager; }
    public com.custompickaxe.managers.BombManager getBombManager() { return bombManager; }
    public com.custompickaxe.managers.MineManager getMineManager() { return mineManager; }
    public AdminEditorManager getAdminEditorManager() { return adminEditorManager; }
}
