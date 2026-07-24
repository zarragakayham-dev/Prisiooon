package com.custompickaxe.utils;

/**
 * Compact number formatting for token amounts and other large numbers.
 *
 *   1,000           → "1k"
 *   500,000         → "500k"
 *   12,503,239      → "12.50M"
 *   1,000,000,000   → "1B"
 *
 * Used for all token-related placeholders so costs are readable at a glance.
 */
public final class NumberUtil {

    private NumberUtil() {}

    /**
     * Format a number using compact notation:
     *   - Under 1,000: plain number (no decimals)
     *   - 1,000 to 999,999: "Nk" (e.g. "1k", "500k")
     *   - 1,000,000 to 999,999,999: "N.NNM" (e.g. "12.50M")
     *   - 1,000,000,000+: "N.NNB" (e.g. "1B", "2.50B")
     */
    public static String formatCompact(long value) {
        if (value < 0) return "0";
        if (value < 1_000L) {
            return String.valueOf(value);
        }
        if (value < 1_000_000L) {
            // 1k to 999k
            if (value < 10_000L) {
                // e.g. 1,000 -> "1k", 9,999 -> "9.99k"
                double k = value / 1_000.0;
                return String.format("%.2fk", k);
            }
            return (value / 1_000L) + "k";
        }
        if (value < 1_000_000_000L) {
            // 1M to 999M — two decimal places
            double m = value / 1_000_000.0;
            return String.format("%.2fM", m);
        }
        // 1B+
        double b = value / 1_000_000_000.0;
        if (b < 10) {
            return String.format("%.2fB", b);
        }
        return String.format("%.1fB", b);
    }
}
