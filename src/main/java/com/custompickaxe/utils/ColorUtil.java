package com.custompickaxe.utils;

import org.bukkit.ChatColor;

import java.util.ArrayList;
import java.util.List;

/**
 * Utility for translating & color codes and replacing placeholders in
 * strings and lists of strings.
 */
public final class ColorUtil {
    private ColorUtil() {}

    /** Translate & color codes in a single string. */
    public static String color(String input) {
        if (input == null) return "";
        return ChatColor.translateAlternateColorCodes('&', input);
    }

    /** Translate & color codes for an entire list. Returns a new list. */
    public static List<String> color(List<String> input) {
        List<String> out = new ArrayList<>();
        if (input == null) return out;
        for (String s : input) out.add(color(s));
        return out;
    }

    /** Strip color codes from a string. */
    public static String strip(String input) {
        if (input == null) return "";
        return ChatColor.stripColor(input);
    }
}
