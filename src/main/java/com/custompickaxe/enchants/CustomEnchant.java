package com.custompickaxe.enchants;

import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * Abstract base for all custom enchantments.
 *
 * Each subclass is paired with a YAML file in the `enchants/` folder. The
 * YAML defines the GUI item, cost/level metadata, activation chance, the
 * `amountToGive` formula, and localized messages. Subclasses implement
 * {@link #onActivate(Player, Block, int)} to apply the effect when the
 * enchantment successfully triggers.
 *
 * To add a new enchantment:
 *   1. Create a new YAML file in enchants/ following the TokenHammer format.
 *   2. Create a subclass of CustomEnchant implementing onActivate.
 *   3. Register it in EnchantManager at startup.
 */
public abstract class CustomEnchant {
    private final String rawName;
    private FileConfiguration config;

    /**
     * When true, enchant subclasses suppress their own activation messages.
     * Used by the Whisperer zombie mining path so the zombie-triggered enchants
     * don't send their normal message; the WhispererManager sends the
     * "enchant-activated" override instead.
     */
    private static final ThreadLocal<Boolean> suppressMessages = ThreadLocal.withInitial(() -> Boolean.FALSE);

    public CustomEnchant(String rawName) {
        this.rawName = rawName;
    }

    /** True while the Whisperer zombie is mining — subclasses should skip their chat messages. */
    public static boolean isSuppressMessages() { return suppressMessages.get(); }

    /** Set by WhispererManager around onActivate calls for zombie-mined blocks. */
    public static void setSuppressMessages(boolean v) { suppressMessages.set(v); }

    /** The internal identifier used in player data and lore. */
    public final String getRawName() { return rawName; }

    /** The YAML config backing this enchantment. */
    public final FileConfiguration getConfig() { return config; }
    public final void setConfig(FileConfiguration config) { this.config = config; }

    // ----- Metadata accessors (parsed from YAML) -----

    public int getPickaxeLevelRequired() {
        return parseInt(getConfig().getString("enchantment-information.pickaxeLevelRequired", "1"), 1);
    }

    public int getMaxLevel() {
        return parseInt(getConfig().getString("enchantment-information.max-level", "500"), 500);
    }

    public int getInitialCost() {
        return parseInt(getConfig().getString("enchantment-information.initialCost", "10"), 10);
    }

    public int getIncreaseCostBy() {
        return parseInt(getConfig().getString("enchantment-information.increaseCostBy", "5"), 5);
    }

    public double getChance() {
        return getConfig().getDouble("enchantment-information.chance", 0.1);
    }

    public String getAmountToGive() {
        return getConfig().getString("enchantment-information.amountToGive", "0");
    }

    public boolean isCountBlocks() {
        return getConfig().getBoolean("enchantment-information.count-blocks", false);
    }

    /** Formula string for the minimum tokens awarded on activation (e.g. "level * 5"). */
    public String getMinTokens() {
        return getConfig().getString("enchantment-information.min-tokens", "0");
    }

    /** Formula string for the maximum tokens awarded on activation (e.g. "level * 15"). */
    public String getMaxTokens() {
        return getConfig().getString("enchantment-information.max-tokens", "0");
    }

    public String getDisplayName() {
        return getConfig().getString("Item-In-GUI.name", rawName);
    }

    public String getGuiMaterial() {
        return getConfig().getString("Item-In-GUI.material", "STONE");
    }

    public int getGuiData() {
        return getConfig().getInt("Item-In-GUI.data", 0);
    }

    public int getGuiSlot() {
        return getConfig().getInt("Item-In-GUI.slot", 0);
    }

    public List<String> getGuiLore() {
        return getConfig().getStringList("Item-In-GUI.lore");
    }

    // ----- Messages -----

    public List<String> getMessage(String key) {
        ConfigurationSection sec = getConfig().getConfigurationSection("messages." + key);
        if (sec == null || !sec.getBoolean("enabled", false)) return new ArrayList<>();
        return sec.getStringList("message");
    }

    // ----- Cost / chance math -----

    /** Cost to purchase level N (1-indexed) = initialCost + (N-1) * increaseCostBy. */
    public long costForLevel(int level) {
        if (level <= 0) return 0;
        return (long) getInitialCost() + (long) (level - 1) * getIncreaseCostBy();
    }

    /** Total cost to purchase `quantity` levels starting from `currentLevel`. */
    public long costForBundle(int currentLevel, int quantity) {
        long total = 0;
        for (int i = 1; i <= quantity; i++) {
            total += costForLevel(currentLevel + i);
        }
        return total;
    }

    /** Maximum number of levels affordable with `tokens` starting from `currentLevel`, capped at maxLevel. */
    public int maxAffordable(int currentLevel, long tokens) {
        int max = getMaxLevel();
        int affordable = 0;
        long spent = 0;
        int nextLevel = currentLevel + 1;
        while (nextLevel <= max) {
            long c = costForLevel(nextLevel);
            if (spent + c > tokens) break;
            spent += c;
            affordable++;
            nextLevel++;
            if (affordable >= max) break;
        }
        return affordable;
    }

    /**
     * Per-enchant maximum activation chance cap (0.0 - 1.0).
     * Read from the enchant's own yml; defaults to 0.95.
     */
    public double getMaxChance() {
        return getConfig().getDouble("enchantment-information.max-chance", 0.95);
    }

    /**
     * Final activation chance for a given enchantment level, driven entirely
     * by this enchant's own yml config (no global settings).
     *
     * finalChance = baseChance + evaluate(amountToGive, level, baseChance),
     * capped at [0, maxChance].
     *
     * Here `amountToGive` is a formula string such as "level * 0.1" that scales
     * the activation probability per level.
     */
    public double finalChance(int level) {
        double base = getChance();
        double scaled = com.custompickaxe.utils.FormulaUtil.evaluate(getAmountToGive(), level, base);
        double chance = base + scaled;
        if (chance < 0) chance = 0;
        return Math.min(chance, getMaxChance());
    }

    // ----- Proc message toggle config (read from enchant's own yml) -----

    /**
     * Whether the toggle-proc-message feature is enabled for this enchantment.
     * When false the toggle has no effect — messages always fire if enabled in YAML.
     */
    public boolean isToggleProcMessageEnabled() {
        return getConfig().getBoolean("toggle-proc-message", false);
    }

    /**
     * Whether the toggle item should be displayed in the PurchaseEnchant GUI.
     * Only meaningful when toggle-proc-message is true.
     */
    public boolean isToggleProcItemVisible() {
        return getConfig().getBoolean("toggle-proc-item", false);
    }

    /**
     * When true the toggle item is sourced from the global default-proc-item
     * in EnchantGUI.yml instead of this enchantment's own proc-item block.
     */
    public boolean useDefaultProcItem() {
        return getConfig().getBoolean("use-defaultprocitem", false);
    }

    // ----- Effect (implemented by subclasses) -----

    /**
     * Apply the enchantment's effect. Called only after a successful chance roll.
     * @param player the player who broke the block
     * @param block  the block that was broken
     * @param level  the player's current level of this enchantment
     * @return the number of additional blocks affected (for count-blocks tracking); 0 if none
     */
    public abstract int onActivate(Player player, Block block, int level);

    protected static int parseInt(String s, int def) {
        try { return Integer.parseInt(s.trim()); } catch (Throwable t) { return def; }
    }
}
