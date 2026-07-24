package com.custompickaxe.utils;

import org.bukkit.inventory.ItemStack;

import java.lang.reflect.Method;

/**
 * NMS-based NBT utility for Spigot 1.8.9.
 *
 * On 1.8.9, Bukkit ItemStacks are backed by CraftItemStack wrapping an
 * NMS ItemStack. The NMS ItemStack carries an NBTTagCompound accessible
 * via getTag()/setTag(). We use this to mark our custom pickaxe with a
 * boolean flag so it is never confused with a regular diamond pickaxe.
 *
 * Reflection is used so the plugin compiles against the Spigot API alone
 * (the spigot-api artifact does not expose net.minecraft.server classes
 * at compile time, but they are present on the server at runtime).
 */
public final class NBTUtil {
    private static final String NBT_KEY = "custompickaxe.pickaxe";

    // Reflection caches
    private static Class<?> nmsItemStackClass;
    private static Class<?> nbtTagCompoundClass;
    private static Class<?> craftItemStackClass;
    private static Method getTagMethod;
    private static Method setTagMethod;
    private static Method setBooleanMethod;
    private static Method getBooleanMethod;
    private static Method asNMSCopyMethod;
    private static Method asBukkitCopyMethod;
    private static boolean initialized = false;
    private static boolean available = false;

    private NBTUtil() {}

    private static void init() throws Exception {
        if (initialized) return;
        initialized = true;
        try {
            String pkg = "org.bukkit.craftbukkit." + getCraftVersion() + ".";
            craftItemStackClass = Class.forName(pkg + "inventory.CraftItemStack");
            nmsItemStackClass = Class.forName("net.minecraft.server." + getCraftVersion() + ".ItemStack");
            nbtTagCompoundClass = Class.forName("net.minecraft.server." + getCraftVersion() + ".NBTTagCompound");

            getTagMethod = nmsItemStackClass.getMethod("getTag");
            setTagMethod = nmsItemStackClass.getMethod("setTag", nbtTagCompoundClass);
            setBooleanMethod = nbtTagCompoundClass.getMethod("setBoolean", String.class, boolean.class);
            getBooleanMethod = nbtTagCompoundClass.getMethod("getBoolean", String.class);
            asNMSCopyMethod = craftItemStackClass.getMethod("asNMSCopy", ItemStack.class);
            asBukkitCopyMethod = craftItemStackClass.getMethod("asBukkitCopy", nmsItemStackClass);
            available = true;
        } catch (Throwable t) {
            // NMS not available — plugin will still run but pickaxe identification falls back to lore check.
            available = false;
        }
    }

    /** Resolve the CraftBukkit package version (e.g. v1_8_R3). */
    private static String getCraftVersion() throws Exception {
        Class<?> server = Class.forName("org.bukkit.Bukkit");
        Method getServer = server.getMethod("getServer");
        Object craftServer = getServer.invoke(null);
        Method getServerName = craftServer.getClass().getMethod("getServerName");
        // Try package-based detection instead.
        Package pkg = craftServer.getClass().getPackage();
        if (pkg != null && pkg.getName().contains("v")) {
            String name = pkg.getName();
            return name.substring(name.lastIndexOf('.') + 1);
        }
        // Fallback for 1.8.9
        return "v1_8_R3";
    }

    /** Mark the given item as a custom pickaxe. Returns a new ItemStack with the tag applied. */
    public static ItemStack markCustomPickaxe(ItemStack item) {
        try {
            init();
            if (!available || item == null) return item;
            Object nmsItem = asNMSCopyMethod.invoke(null, item);
            Object tag = getTagMethod.invoke(nmsItem);
            if (tag == null) {
                tag = nbtTagCompoundClass.newInstance();
                setTagMethod.invoke(nmsItem, tag);
            }
            setBooleanMethod.invoke(tag, NBT_KEY, true);
            // setTag already called above when tag was null; if it existed, it's the same object reference.
            return (ItemStack) asBukkitCopyMethod.invoke(null, nmsItem);
        } catch (Throwable t) {
            return item;
        }
    }

    private static Method setStringMethod;
    private static Method getStringMethod;

    /**
     * Set a String NBT value on an ItemStack. Returns a new ItemStack with
     * the tag applied (the original is not modified). Used by the drill
     * system to mark items with their drill type.
     */
    public static ItemStack setStringNBT(ItemStack item, String key, String value) {
        try {
            init();
            if (!available || item == null) return item;
            if (setStringMethod == null) {
                setStringMethod = nbtTagCompoundClass.getMethod("setString", String.class, String.class);
            }
            Object nmsItem = asNMSCopyMethod.invoke(null, item);
            Object tag = getTagMethod.invoke(nmsItem);
            if (tag == null) {
                tag = nbtTagCompoundClass.newInstance();
                setTagMethod.invoke(nmsItem, tag);
            }
            setStringMethod.invoke(tag, key, value);
            return (ItemStack) asBukkitCopyMethod.invoke(null, nmsItem);
        } catch (Throwable t) {
            return item;
        }
    }

    /**
     * Read a String NBT value from an ItemStack, or null if the key is
n     * absent or NMS is unavailable.
     */
    public static String getStringNBT(ItemStack item, String key) {
        try {
            init();
            if (!available || item == null) return null;
            if (getStringMethod == null) {
                getStringMethod = nbtTagCompoundClass.getMethod("getString", String.class);
            }
            Object nmsItem = asNMSCopyMethod.invoke(null, item);
            Object tag = getTagMethod.invoke(nmsItem);
            if (tag == null) return null;
            String result = (String) getStringMethod.invoke(tag, key);
            return (result == null || result.isEmpty()) ? null : result;
        } catch (Throwable t) {
            return null;
        }
    }

    /** Check whether the given item carries the custom pickaxe NBT flag. */
    public static boolean isCustomPickaxe(ItemStack item) {
        try {
            init();
            if (!available || item == null) return false;
            Object nmsItem = asNMSCopyMethod.invoke(null, item);
            Object tag = getTagMethod.invoke(nmsItem);
            if (tag == null) return false;
            return (boolean) getBooleanMethod.invoke(tag, NBT_KEY);
        } catch (Throwable t) {
            return false;
        }
    }

    /** The NBT key used to identify the custom pickaxe. */
    public static String getKey() {
        return NBT_KEY;
    }
}
