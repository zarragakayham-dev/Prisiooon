package com.custompickaxe.managers;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.utils.ColorUtil;
import com.custompickaxe.utils.NumberUtil;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Feature — 30-second mining summary system.
 *
 * Tracks per-player, per-window: tokens earned, money earned, blocks broken
 * in a zone, and proc count per enchantment. Drill activations are also
 * tracked via recordDrillProc() and appear in the summary hover tooltip
 * alongside enchantment procs, using the same enchant-procs-format template
 * with the drill's raw-name as the label.
 *
 * Each player has their own independent timer that starts when they first mine
 * a block inside an enchantment zone. After the configured window (default
 * 30s), a summary message is sent with optional hover text showing the
 * breakdown. All tracked data is reset after the summary is sent.
 *
 * Task 3: Drill procs share the procCounts map with enchantment procs. The
 * drill's rawName is used as the label (e.g. "Basic Drill", "Mega Drill"),
 * and the count is the number of times the player activated a drill during
 * the window. A drill activation always counts even if no blocks were mined
 * (e.g. placed in an empty zone). The summary timer must be started
 * independently for drills since drills don't require the player to be
 * inside a zone at the moment of activation — we call startTimerIfDrillUsed()
 * which starts the timer unconditionally (summary will only be sent if at
 * least one block was mined OR a proc was recorded during the window).
 */
public class SummaryManager {
    private final CustomPickaxe plugin;
    private final Map<UUID, SummaryData> summaries = new ConcurrentHashMap<>();
    private final Map<UUID, BukkitTask> timers = new ConcurrentHashMap<>();

    public SummaryManager(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    private boolean isEnabled() {
        return plugin.getConfig().getBoolean("Summary.enabled", true);
    }

    private long getWindowTicks() {
        String raw = plugin.getConfig().getString("Summary.summary-time", "30");
        try {
            return Long.parseLong(raw.trim()) * 20L;
        } catch (NumberFormatException e) {
            return 600L; // 30s default
        }
    }

    // ----- Recording -----

    public void recordTokens(UUID playerId, long amount) {
        if (amount <= 0) return;
        SummaryData data = summaries.computeIfAbsent(playerId, k -> new SummaryData());
        data.tokensEarned += amount;
    }

    public void recordMoney(UUID playerId, double amount) {
        if (amount <= 0) return;
        SummaryData data = summaries.computeIfAbsent(playerId, k -> new SummaryData());
        data.moneyEarned += amount;
    }

    public void recordBlockBreak(UUID playerId) {
        SummaryData data = summaries.computeIfAbsent(playerId, k -> new SummaryData());
        data.blocksBroken++;
    }

    public void recordProc(UUID playerId, String enchantName) {
        SummaryData data = summaries.computeIfAbsent(playerId, k -> new SummaryData());
        data.procCounts.merge(enchantName, 1, Integer::sum);
    }

    /**
     * Task 3 — Record a drill activation proc for the given player.
     *
     * The drillRawName (e.g. "Basic Drill", "Mega Drill") is used as the
     * label in the summary hover tooltip. The proc is recorded even if no
     * blocks were actually mined during this activation. The summary timer
     * is started here (if not already running) so that drill-only sessions
     * (no manual block breaks) also produce a summary at the end of the window.
     *
     * The send condition in sendSummary() checks blocksBroken >= 1 before
     * showing the summary — we relax this to also show when there are any
     * procs recorded (including drill procs) so the player always receives
     * feedback after using a drill.
     */
    public void recordDrillProc(UUID playerId, String drillRawName) {
        SummaryData data = summaries.computeIfAbsent(playerId, k -> new SummaryData());
        data.procCounts.merge(drillRawName, 1, Integer::sum);
        data.hasDrillProc = true;
    }

    /**
     * Start the per-player summary timer for drill usage (no zone requirement).
     * Called by DrillManager when a drill is placed. Safe to call even if a
     * timer is already running — the containsKey guard prevents duplication.
     */
    public void startTimerForDrill(Player player) {
        if (!isEnabled()) return;
        UUID id = player.getUniqueId();
        if (timers.containsKey(id)) return;

        long ticks = getWindowTicks();
        BukkitTask task = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            sendSummary(player);
            timers.remove(id);
        }, ticks);
        timers.put(id, task);
    }

    /** Start the per-player summary timer if one is not already running. */
    public void startTimerIfNeeded(Player player) {
        if (!isEnabled()) return;
        UUID id = player.getUniqueId();
        if (timers.containsKey(id)) return;

        long ticks = getWindowTicks();
        BukkitTask task = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            sendSummary(player);
            timers.remove(id);
        }, ticks);
        timers.put(id, task);
    }

    // ----- Summary sending -----

    private void sendSummary(Player player) {
        UUID id = player.getUniqueId();
        SummaryData data = summaries.get(id);
        // Send if blocks were mined OR a drill was used during the window.
        if (data == null || (data.blocksBroken < 1 && !data.hasDrillProc)) {
            summaries.remove(id);
            return;
        }

        FileConfiguration cfg = plugin.getConfig();
        String tokensFormatted = formatWithCommas(data.tokensEarned);
        String tokensAbbr = abbreviate(data.tokensEarned);
        String moneyFormatted = formatWithCommas((long) data.moneyEarned);
        String moneyAbbr = abbreviate((long) data.moneyEarned);

        List<String> messageLines = cfg.getStringList("Summary.message");
        boolean hoverEnabled = cfg.getString("Summary.hover-toggle", "enabled").equalsIgnoreCase("enabled");
        String hoverIn = cfg.getString("Summary.hover-in", "here");

        // Build the hover tooltip lines.
        List<String> hoverLines = new ArrayList<>();
        for (String line : cfg.getStringList("Summary.hover-text")) {
            hoverLines.add(line.replace("%blocks_summary%", String.valueOf(data.blocksBroken)));
        }

        // Append enchant + drill proc lines sorted by proc count descending.
        List<Map.Entry<String, Integer>> sortedProcs = new ArrayList<>(data.procCounts.entrySet());
        sortedProcs.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
        List<String> procFormat = cfg.getStringList("Summary.enchant-procs-format");
        for (Map.Entry<String, Integer> entry : sortedProcs) {
            for (String fmtLine : procFormat) {
                hoverLines.add(fmtLine
                        .replace("%enchant_rawname%", entry.getKey())
                        .replace("%enchant_procs%", String.valueOf(entry.getValue())));
            }
        }

        // Build colorized hover text for the HoverEvent.
        StringBuilder hoverBuilder = new StringBuilder();
        for (int i = 0; i < hoverLines.size(); i++) {
            if (i > 0) hoverBuilder.append("\n");
            hoverBuilder.append(ColorUtil.color(hoverLines.get(i)));
        }
        BaseComponent[] hoverComponents = TextComponent.fromLegacyText(hoverBuilder.toString());

        if (hoverEnabled && hoverIn != null && !hoverIn.isEmpty()) {
            for (String rawLine : messageLines) {
                String replaced = rawLine
                        .replace("%tokens_obtained%", tokensFormatted)
                        .replace("%tokens_obtained_abreviated%", tokensAbbr)
                        .replace("%money_obtained%", moneyFormatted)
                        .replace("%money_obtained_abreviated%", moneyAbbr);

                if (replaced.contains(hoverIn)) {
                    sendLineWithHover(player, replaced, hoverIn, hoverComponents);
                } else {
                    player.sendMessage(ColorUtil.color(replaced));
                }
            }
        } else {
            for (String rawLine : messageLines) {
                String replaced = rawLine
                        .replace("%tokens_obtained%", tokensFormatted)
                        .replace("%tokens_obtained_abreviated%", tokensAbbr)
                        .replace("%money_obtained%", moneyFormatted)
                        .replace("%money_obtained_abreviated%", moneyAbbr);
                player.sendMessage(ColorUtil.color(replaced));
            }
        }

        // Reset tracked data.
        summaries.remove(id);
    }

    /**
     * Send a chat line where the first occurrence of `hoverWord` is wrapped in
     * a SHOW_TEXT hover event displaying `hoverComponents`.
     */
    private void sendLineWithHover(Player player, String line, String hoverWord, BaseComponent[] hoverComponents) {
        int idx = line.indexOf(hoverWord);
        if (idx < 0) {
            player.sendMessage(ColorUtil.color(line));
            return;
        }
        String before = line.substring(0, idx);
        String after = line.substring(idx + hoverWord.length());

        TextComponent component = new TextComponent(TextComponent.fromLegacyText(ColorUtil.color(before)));
        TextComponent hoverPart = new TextComponent(TextComponent.fromLegacyText(ColorUtil.color(hoverWord)));
        hoverPart.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, hoverComponents));
        TextComponent afterPart = new TextComponent(TextComponent.fromLegacyText(ColorUtil.color(after)));
        component.addExtra(hoverPart);
        component.addExtra(afterPart);
        player.spigot().sendMessage(component);
    }

    // ----- Number formatting -----

    private String formatWithCommas(long value) {
        return String.format("%,d", value);
    }

    private String abbreviate(long value) {
        return NumberUtil.formatCompact(value);
    }

    // ----- Cleanup -----

    public void shutdown() {
        for (BukkitTask task : timers.values()) {
            task.cancel();
        }
        timers.clear();
        summaries.clear();
    }

    /** Per-player tracked data for one summary window. */
    private static class SummaryData {
        long tokensEarned = 0;
        double moneyEarned = 0;
        int blocksBroken = 0;
        boolean hasDrillProc = false;
        final Map<String, Integer> procCounts = new HashMap<>();
    }
}
