package com.custompickaxe.listeners;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.autosell.managers.SellPriceManager;
import com.custompickaxe.data.PlayerData;
import com.custompickaxe.enchants.TokenHammer;
import com.custompickaxe.managers.BombManager;
import com.custompickaxe.managers.ZoneManager;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Player;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Handles all bomb interactions: right-click throwing, entity launch,
 * landing detection, zone validation, the two-phase explosion animation
 * (blocks levitate upward as FallingBlocks, then vanish), and post-explosion
 * reward distribution (pickaxe levels, TokenHammer, AutoSell).
 */
public class BombListener implements Listener {
    private static final String NBT_KEY = "custompickaxe.bomb";
    private static final String NBT_TYPE_KEY = "custompickaxe.bomb.type";

    private final CustomPickaxe plugin;

    public BombListener(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    // ---------------------------------------------------------------
    // Right-click — throw the bomb
    // ---------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_AIR
                && event.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK) {
            return;
        }

        Player player = event.getPlayer();
        ItemStack hand = player.getItemInHand();
        if (hand == null || hand.getType() == Material.AIR) return;

        BombManager bm = plugin.getBombManager();
        if (bm == null) return;
        String bombId = bm.getBombType(hand);
        if (bombId == null) return;

        BombManager.BombDefinition def = bm.getBomb(bombId);
        if (def == null) return;

        event.setCancelled(true);

        // Deduct 1 bomb from the hand.
        deductBomb(player);

        if (def.sendEntity) {
            launchEntity(player, def);
        } else {
            // No entity — explode instantly at the targeted block (or player loc).
            Location target = getTargetLocation(player, def.explosionRadius);
            handleExplosion(player, def, target);
        }
    }

    private void deductBomb(Player player) {
        PlayerInventory inv = player.getInventory();
        ItemStack hand = inv.getItemInHand();
        if (hand == null) return;
        if (hand.getAmount() > 1) {
            hand.setAmount(hand.getAmount() - 1);
            inv.setItemInHand(hand);
        } else {
            inv.setItemInHand(null);
        }
        player.updateInventory();
    }

    private Location getTargetLocation(Player player, int radius) {
        @SuppressWarnings("unchecked")
        java.util.Set<Material> empty = null;
        Block target = player.getTargetBlock(empty, radius + 5);
        if (target != null && target.getType() != Material.AIR) {
            return target.getLocation();
        }
        return player.getLocation();
    }

    // ---------------------------------------------------------------
    // Entity launch
    // ---------------------------------------------------------------

    /**
     * BUG 3 FIX — Bomb must always launch in the player's look direction.
     *
     * Previously the velocity was applied inconsistently. Now we always
     * use player.getLocation().getDirection() (the body direction, which is
     * the same as the eye direction but more stable for launch purposes)
     * normalized, then multiplied by a fixed force constant. This ensures
     * identical directional behavior whether the player looks at the ground,
     * a wall, or into the air.
     */
    private static final double BOMB_LAUNCH_FORCE = 1.5;

    @SuppressWarnings("deprecation")
    private void launchEntity(Player player, BombManager.BombDefinition def) {
        World world = player.getWorld();
        Location eye = player.getEyeLocation();

        // BUG 3 FIX — Use player.getLocation().getDirection() for consistent
        // direction in all cases (ground, wall, air).
        Vector dir = player.getLocation().getDirection().normalize().multiply(BOMB_LAUNCH_FORCE);

        if (def.material == Material.TNT) {
            TNTPrimed tnt = world.spawn(eye, TNTPrimed.class);
            tnt.setVelocity(dir);
            tnt.setFuseTicks(100); // long fuse — we detonate on landing
            tagEntity(tnt, def, player);
        } else {
            // BUG 2 FIX — Spawn the FallingBlock slightly offset from the eye
            // so it doesn't immediately collide with the player's bounding box
            // (which caused certain materials to fail to appear). We also
            // add a small upward component so the entity is clearly visible.
            Location spawnLoc = eye.clone().add(dir.clone().normalize().multiply(1.5));
            spawnLoc.setY(spawnLoc.getY() + 0.5);

            FallingBlock fb = world.spawnFallingBlock(spawnLoc, def.material, (byte) 0);
            fb.setVelocity(dir);
            fb.setDropItem(false);
            fb.setHurtEntities(false);
            tagEntity(fb, def, player);
        }
    }

    private void tagEntity(Entity ent, BombManager.BombDefinition def, Player player) {
        ent.setMetadata("custompickaxe_bomb_id",
                new FixedMetadataValue(plugin, def.id));
        ent.setMetadata("custompickaxe_bomb_player",
                new FixedMetadataValue(plugin, player.getUniqueId()));
    }

    // ---------------------------------------------------------------
    // Landing / impact detection
    // ---------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFallingBlockLand(EntityChangeBlockEvent event) {
        Entity ent = event.getEntity();
        if (!(ent instanceof FallingBlock)) return;
        if (!ent.hasMetadata("custompickaxe_bomb_id")) return;

        event.setCancelled(true); // don't place the falling block

        String bombId = ent.getMetadata("custompickaxe_bomb_id").get(0).asString();
        BombManager.BombDefinition def = plugin.getBombManager().getBomb(bombId);
        if (def == null) return;

        Player player = findOwner(ent);
        if (player == null) return;

        Location landLoc = ent.getLocation();
        ent.remove();
        handleExplosion(player, def, landLoc);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onTntExplode(EntityExplodeEvent event) {
        Entity ent = event.getEntity();
        if (!(ent instanceof TNTPrimed)) return;
        if (!ent.hasMetadata("custompickaxe_bomb_id")) return;

        // Cancel vanilla explosion — we handle block breaking ourselves.
        event.setCancelled(true);

        String bombId = ent.getMetadata("custompickaxe_bomb_id").get(0).asString();
        BombManager.BombDefinition def = plugin.getBombManager().getBomb(bombId);
        if (def == null) return;

        Player player = findOwner(ent);
        if (player == null) return;

        Location loc = ent.getLocation();
        ent.remove();
        handleExplosion(player, def, loc);
    }

    private Player findOwner(Entity ent) {
        if (!ent.hasMetadata("custompickaxe_bomb_player")) return null;
        UUID ownerUuid = (UUID) ent.getMetadata("custompickaxe_bomb_player").get(0).value();
        return plugin.getServer().getPlayer(ownerUuid);
    }

    // ---------------------------------------------------------------
    // Explosion logic — animation, block break, rewards
    // ---------------------------------------------------------------

    private void handleExplosion(Player player, BombManager.BombDefinition def, Location loc) {
        if (loc == null || loc.getWorld() == null) return;

        // BUG 4 FIX — No longer reject the entire explosion when the origin
        // is outside a zone. Instead, per-block zone validation is done in
        // collectBreakableBlocks(). This allows a bomb landing outside a
        // zone to still break blocks that ARE inside a zone if the radius
        // reaches them.

        if (def.animation) {
            startLevitationAnimation(player, def, loc);
        } else {
            breakBlocksAndReward(player, def, loc);
        }
    }

    // ---------------------------------------------------------------
    // BUG 1 FIX — Phase 1: Block levitation animation
    //
    // Each block that will be broken spawns as a FallingBlock entity that
    // rises upward, hovers briefly, then is removed. The real block is set
    // to AIR at the moment the FallingBlock spawns so the visual is clean.
    // After all FallingBlocks are removed, Phase 2 (rewards) runs.
    // ---------------------------------------------------------------

    private void startLevitationAnimation(final Player player, final BombManager.BombDefinition def, final Location origin) {
        final World world = origin.getWorld();
        if (world == null) return;

        // Collect all breakable blocks first (with per-block zone validation).
        final List<Block> blocksToBreak = collectBreakableBlocks(world, origin, def.explosionRadius);
        if (blocksToBreak.isEmpty()) {
            breakBlocksAndReward(player, def, origin);
            return;
        }

        // Spawn a rising FallingBlock for each affected block and immediately
        // set the real block to AIR.
        final List<FallingBlock> risingBlocks = new ArrayList<>();
        for (Block b : blocksToBreak) {
            @SuppressWarnings("deprecation")
            Material mat = b.getType();
            @SuppressWarnings("deprecation")
            byte data = b.getData();
            Location spawnLoc = b.getLocation().clone().add(0.5, 0, 0.5);

            // Set the real block to AIR so only the entity is visible.
            b.setType(Material.AIR);

            @SuppressWarnings("deprecation")
            FallingBlock fb = world.spawnFallingBlock(spawnLoc, mat, data);
            fb.setDropItem(false);
            fb.setHurtEntities(false);
            // Give it an upward velocity so it visibly levitates.
            fb.setVelocity(new Vector(0, 0.4, 0));
            // Prevent it from turning back into a placed block.
            fb.setMetadata("custompickaxe_bomb_animation",
                    new FixedMetadataValue(plugin, true));
            risingBlocks.add(fb);
        }

        // After a short delay, remove all rising blocks and run rewards.
        final int animationDurationTicks = 20; // 1 second of levitation
        new BukkitRunnable() {
            @Override
            public void run() {
                for (FallingBlock fb : risingBlocks) {
                    if (fb != null && !fb.isDead()) {
                        fb.remove();
                    }
                }
                // Phase 2 — process rewards for all broken blocks.
                processRewards(player, def, blocksToBreak);
            }
        }.runTaskLater(plugin, animationDurationTicks);

        // Also listen for and cancel any EntityChangeBlockEvent from our
        // animation FallingBlocks so they never solidify mid-air.
        // (Handled by onFallingBlockLand — but those are tagged differently,
        // so we add a separate check below.)
    }

    /** Cancel solidification of animation FallingBlocks. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onAnimationBlockLand(EntityChangeBlockEvent event) {
        Entity ent = event.getEntity();
        if (!(ent instanceof FallingBlock)) return;
        if (ent.hasMetadata("custompickaxe_bomb_animation")) {
            event.setCancelled(true);
            ent.remove();
        }
    }

    // ---------------------------------------------------------------
    // Phase 2 — collect breakable blocks with per-block zone validation
    // ---------------------------------------------------------------

    /**
     * BUG 4 FIX — Collect all blocks within the explosion sphere that are
     * inside at least one EnchantWand zone. Blocks outside all zones are
     * never included, even if the bomb origin is inside a zone. Conversely,
     * if the bomb origin is outside a zone but the radius reaches blocks
     * that ARE inside a zone, those blocks are included.
     */
    private List<Block> collectBreakableBlocks(World world, Location origin, int radius) {
        int ox = origin.getBlockX();
        int oy = origin.getBlockY();
        int oz = origin.getBlockZ();
        ZoneManager zoneManager = plugin.getZoneManager();

        List<Block> breakable = new ArrayList<>();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -radius; dy <= radius; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    if (dist > radius) continue;

                    Block b = world.getBlockAt(ox + dx, oy + dy, oz + dz);
                    if (b.getType() == Material.AIR || b.getType() == Material.BEDROCK) continue;

                    // BUG 4 FIX — Per-block zone check: only break blocks
                    // that are inside at least one defined zone.
                    if (zoneManager != null && !zoneManager.isInAnyZone(b.getLocation())) continue;

                    breakable.add(b);
                }
            }
        }
        return breakable;
    }

    // ---------------------------------------------------------------
    // Phase 2 — real block destruction + rewards
    // ---------------------------------------------------------------

    private void breakBlocksAndReward(Player player, BombManager.BombDefinition def, Location origin) {
        World world = origin.getWorld();
        if (world == null) return;

        // BUG 4 FIX — Use per-block zone validation instead of all-or-nothing.
        List<Block> broken = collectBreakableBlocks(world, origin, def.explosionRadius);

        // Break all blocks, collecting material+data for autosell.
        for (Block b : broken) {
            @SuppressWarnings("deprecation")
            Material mat = b.getType();
            @SuppressWarnings("deprecation")
            byte bdata = b.getData();
            b.setType(Material.AIR);

            if (def.affectAutosell) {
                sellBlock(player, mat, bdata);
            }
        }

        processRewards(player, def, broken);
    }

    /** Process pickaxe-level and TokenHammer rewards for a set of broken blocks. */
    private void processRewards(Player player, BombManager.BombDefinition def, List<Block> broken) {
        int blockCount = broken.size();
        if (blockCount == 0) return;

        PlayerData data = plugin.getPlayerDataManager().getOrLoad(player.getUniqueId());

        // Pickaxe levels — increment blocks mined and check level-ups.
        if (def.affectPickaxeLevels) {
            long newCount = data.getBlocksMined() + blockCount;
            data.setBlocksMined(newCount);
            checkPickaxeLevelUp(player, data, newCount);
        }

        // TokenHammer — roll tokens for each block broken.
        if (def.affectTokenhammer) {
            int thLevel = data.getEnchantLevel("TokenHammer");
            if (thLevel > 0) {
                TokenHammer th = (TokenHammer) plugin.getEnchantManager().getEnchant("TokenHammer");
                if (th != null) {
                    th.awardForBlocks(player, thLevel, blockCount);
                }
            }
        }

        plugin.getPlayerDataManager().save(player.getUniqueId());
        plugin.getPickaxeManager().updateHeldPickaxe(player);
        plugin.getXpBarManager().refresh(player);
    }

    /** Check and apply pickaxe level-ups based on cumulative blocks mined. */
    private void checkPickaxeLevelUp(Player player, PlayerData data, long newCount) {
        org.bukkit.configuration.ConfigurationSection levels =
                plugin.getPickaxeLevelsConfig().getConfigurationSection("levels");
        if (levels == null) return;
        java.util.TreeSet<Integer> sorted = new java.util.TreeSet<>();
        for (String key : levels.getKeys(false)) {
            try { sorted.add(Integer.parseInt(key)); } catch (NumberFormatException ignored) {}
        }
        for (int targetLevel : sorted) {
            if (targetLevel <= data.getPickaxeLevel()) continue;
            int required = levels.getInt(String.valueOf(targetLevel) + ".blocks_required", Integer.MAX_VALUE);
            if (newCount < required) break;
            data.setPickaxeLevel(targetLevel);
            String toggle = levels.getString(String.valueOf(targetLevel) + ".rewards-toggle", "enabled");
            if ("enabled".equalsIgnoreCase(toggle)) {
                List<String> cmds = levels.getStringList(String.valueOf(targetLevel) + ".rewards");
                for (String cmd : cmds) {
                    if (cmd == null) continue;
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                            cmd.replace("%player%", player.getName()));
                }
            }
        }
    }

    /** Sell a single block through the AutoSell pipeline (mirrors DrillManager). */
    private void sellBlock(Player player, Material material, byte data) {
        SellPriceManager spm = plugin.getAutoSellSellPriceManager();
        if (spm == null) return;

        Double basePrice = null;
        if (spm.hasSellPrice(material, data)) {
            basePrice = spm.getSellPrice(material, data);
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
}
