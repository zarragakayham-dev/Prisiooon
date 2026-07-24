package com.custompickaxe.autosell.managers;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.autosell.models.MultiplierReason;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Builds and paginates the "Your Multipliers" GUI from autosell/menu.yml.
 * Shows the player's total multiplier, a filter toggle (newest/oldest), one
 * item per MultiplierReason entry, filler panes, and prev/next page buttons.
 */
public class MenuManager {

    private final CustomPickaxe plugin;
    private final Map<UUID, Boolean> filterModes; // true = newest, false = oldest
    private final Map<UUID, Integer> currentPages;

    public MenuManager(CustomPickaxe plugin) {
        this.plugin = plugin;
        this.filterModes = new HashMap<>();
        this.currentPages = new HashMap<>();
    }

    public void openMenu(Player player, int page) {
        ConfigManager configManager = plugin.getAutoSellConfigManager();
        MultiplierManager multiplierManager = plugin.getAutoSellMultiplierManager();

        String title = configManager.colorize(configManager.getMenuConfig().getString("menu.title", "&c&lYour Multipliers"));
        int rows = configManager.getMenuConfig().getInt("menu.rows", 6);
        int size = rows * 9;

        Inventory inv = Bukkit.createInventory(null, size, title);
        currentPages.put(player.getUniqueId(), page);

        if (configManager.getMenuConfig().getString("filter-item-toggle", "enabled").equalsIgnoreCase("enabled")) {
            inv.setItem(getSlot("filter-item.slot", 0), createFilterItem(player));
        }
        if (configManager.getMenuConfig().getString("multiplier-info-item-toggle", "enabled").equalsIgnoreCase("enabled")) {
            inv.setItem(getSlot("multiplier-info-item.slot", 4), createMultiplierInfoItem(player));
        }
        addFillers(inv);

        Set<Integer> occupiedSlots = getOccupiedSlots();

        List<MultiplierReason> reasons = new ArrayList<>(multiplierManager.getReasons(player.getUniqueId()));
        sortReasons(reasons, player);

        int startSlot = configManager.getMenuConfig().getInt("reason-slots-start-from-slot", 9);
        int itemsPerPage = size - occupiedSlots.size() - 2;
        if (itemsPerPage < 1) itemsPerPage = 1;
        int startIndex = page * itemsPerPage;
        int endIndex = Math.min(startIndex + itemsPerPage, reasons.size());

        int currentSlot = startSlot;
        for (int i = startIndex; i < endIndex; i++) {
            while (occupiedSlots.contains(currentSlot)) {
                currentSlot++;
            }
            if (currentSlot >= size) break;
            inv.setItem(currentSlot, createReasonItem(reasons.get(i)));
            currentSlot++;
        }

        if (page > 0 && configManager.getMenuConfig().getString("previous-page-item-toggle", "enabled").equalsIgnoreCase("enabled")) {
            inv.setItem(getSlot("previous-page-item.slot", 45), createPreviousPageItem());
        }
        if (endIndex < reasons.size() && configManager.getMenuConfig().getString("next-page-item-toggle", "enabled").equalsIgnoreCase("enabled")) {
            inv.setItem(getSlot("next-page-item.slot", 53), createNextPageItem());
        }

        player.openInventory(inv);
    }

    private ItemStack createFilterItem(Player player) {
        ConfigManager configManager = plugin.getAutoSellConfigManager();
        ConfigurationSection section = configManager.getMenuConfig().getConfigurationSection("filter-item");
        if (section == null) return new ItemStack(Material.AIR);
        Material material = Material.valueOf(section.getString("material", "SIGN"));
        int data = section.getInt("data", 0);
        ItemStack item = new ItemStack(material, 1, (short) data);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(configManager.colorize(section.getString("name", "&a&lFilter")));
            boolean isNewest = filterModes.getOrDefault(player.getUniqueId(), true);
            String lorePath = isNewest ? "lore-newest" : "lore-oldest";
            List<String> lore = new ArrayList<>();
            for (String line : section.getStringList(lorePath)) {
                lore.add(configManager.colorize(line));
            }
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack createMultiplierInfoItem(Player player) {
        ConfigManager configManager = plugin.getAutoSellConfigManager();
        MultiplierManager multiplierManager = plugin.getAutoSellMultiplierManager();
        ConfigurationSection section = configManager.getMenuConfig().getConfigurationSection("multiplier-info-item");
        if (section == null) return new ItemStack(Material.AIR);
        Material material = Material.valueOf(section.getString("material", "PAPER"));
        int data = section.getInt("data", 0);
        ItemStack item = new ItemStack(material, 1, (short) data);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(configManager.colorize(section.getString("name", "&a&lYour Multiplier"))
                    .replace("%player_name%", player.getName()));
            double multiplier = multiplierManager.getMultiplier(player.getUniqueId());
            List<String> lore = new ArrayList<>();
            for (String line : section.getStringList("lore")) {
                lore.add(configManager.colorize(line)
                        .replace("%multiplier%", String.format("%.1f", multiplier)));
            }
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack createReasonItem(MultiplierReason reason) {
        ConfigManager configManager = plugin.getAutoSellConfigManager();
        ConfigurationSection section = configManager.getMenuConfig().getConfigurationSection("reason-item");
        if (section == null) return new ItemStack(Material.AIR);
        Material material = Material.valueOf(section.getString("material", "MAP"));
        int data = section.getInt("data", 0);
        ItemStack item = new ItemStack(material, 1, (short) data);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(configManager.colorize(section.getString("name", "&a&lMultiplier Reason")));
            List<String> lore = new ArrayList<>();
            for (String line : section.getStringList("lore")) {
                lore.add(configManager.colorize(line)
                        .replace("%multipliergive%", String.format("%.1f", reason.getMultiplier()))
                        .replace("%reason%", configManager.colorize(reason.getReason())));
            }
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack createPreviousPageItem() {
        return createNavArrow("previous-page-item", "&c&lPrevious Page");
    }

    private ItemStack createNextPageItem() {
        return createNavArrow("next-page-item", "&c&lNext Page");
    }

    private ItemStack createNavArrow(String sectionKey, String defaultName) {
        ConfigManager configManager = plugin.getAutoSellConfigManager();
        ConfigurationSection section = configManager.getMenuConfig().getConfigurationSection(sectionKey);
        if (section == null) return new ItemStack(Material.AIR);
        Material material = Material.valueOf(section.getString("material", "ARROW"));
        int data = section.getInt("data", 0);
        ItemStack item = new ItemStack(material, 1, (short) data);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(configManager.colorize(section.getString("name", defaultName)));
            List<String> lore = new ArrayList<>();
            for (String line : section.getStringList("lore")) {
                lore.add(configManager.colorize(line));
            }
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    private void addFillers(Inventory inv) {
        ConfigManager configManager = plugin.getAutoSellConfigManager();
        ConfigurationSection fillersSection = configManager.getMenuConfig().getConfigurationSection("fillers");
        if (fillersSection == null) return;
        for (String key : fillersSection.getKeys(false)) {
            ConfigurationSection filler = fillersSection.getConfigurationSection(key);
            if (filler == null) continue;
            Material material = Material.valueOf(filler.getString("material", "STAINED_GLASS_PANE"));
            int data = filler.getInt("data", 0);
            ItemStack item = new ItemStack(material, 1, (short) data);
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                meta.setDisplayName(configManager.colorize(filler.getString("name", "")));
                List<String> lore = new ArrayList<>();
                for (String line : filler.getStringList("lore")) {
                    lore.add(configManager.colorize(line));
                }
                meta.setLore(lore);
                item.setItemMeta(meta);
            }
            for (int slot : filler.getIntegerList("slots")) {
                if (slot >= 0 && slot < inv.getSize()) inv.setItem(slot, item);
            }
        }
    }

    private Set<Integer> getOccupiedSlots() {
        ConfigManager configManager = plugin.getAutoSellConfigManager();
        Set<Integer> occupied = new HashSet<>();
        if (configManager.getMenuConfig().getString("filter-item-toggle", "enabled").equalsIgnoreCase("enabled")) {
            occupied.add(getSlot("filter-item.slot", 0));
        }
        if (configManager.getMenuConfig().getString("multiplier-info-item-toggle", "enabled").equalsIgnoreCase("enabled")) {
            occupied.add(getSlot("multiplier-info-item.slot", 4));
        }
        ConfigurationSection fillersSection = configManager.getMenuConfig().getConfigurationSection("fillers");
        if (fillersSection != null) {
            for (String key : fillersSection.getKeys(false)) {
                ConfigurationSection filler = fillersSection.getConfigurationSection(key);
                if (filler != null) occupied.addAll(filler.getIntegerList("slots"));
            }
        }
        if (configManager.getMenuConfig().getString("previous-page-item-toggle", "enabled").equalsIgnoreCase("enabled")) {
            occupied.add(getSlot("previous-page-item.slot", 45));
        }
        if (configManager.getMenuConfig().getString("next-page-item-toggle", "enabled").equalsIgnoreCase("enabled")) {
            occupied.add(getSlot("next-page-item.slot", 53));
        }
        return occupied;
    }

    private int getSlot(String path, int def) {
        return plugin.getAutoSellConfigManager().getMenuConfig().getInt(path, def);
    }

    private void sortReasons(List<MultiplierReason> reasons, Player player) {
        boolean isNewest = filterModes.getOrDefault(player.getUniqueId(), true);
        reasons.sort((r1, r2) -> isNewest
                ? Long.compare(r2.getTimestamp(), r1.getTimestamp())
                : Long.compare(r1.getTimestamp(), r2.getTimestamp()));
    }

    public void toggleFilter(Player player) {
        boolean current = filterModes.getOrDefault(player.getUniqueId(), true);
        filterModes.put(player.getUniqueId(), !current);
        openMenu(player, 0);
    }

    public void nextPage(Player player) {
        int currentPage = currentPages.getOrDefault(player.getUniqueId(), 0);
        openMenu(player, currentPage + 1);
    }

    public void previousPage(Player player) {
        int currentPage = currentPages.getOrDefault(player.getUniqueId(), 0);
        if (currentPage > 0) openMenu(player, currentPage - 1);
    }

    public boolean isMenuInventory(Inventory inv) {
        String title = plugin.getAutoSellConfigManager().colorize(
                plugin.getAutoSellConfigManager().getMenuConfig().getString("menu.title", "&c&lYour Multipliers"));
        return inv != null && inv.getName() != null && inv.getName().equals(title);
    }
}
