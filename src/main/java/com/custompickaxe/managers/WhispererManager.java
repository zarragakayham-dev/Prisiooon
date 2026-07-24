package com.custompickaxe.managers;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.data.PlayerData;
import com.custompickaxe.enchants.CustomEnchant;
import com.custompickaxe.utils.ColorUtil;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Feature 3 — Whisperer zombie manager.
 *
 * Spawns a flying baby zombie at the top-center of a mine zone. The zombie
 * actively flies toward the nearest non-bedrock block inside the zone, faces
 * the block it is mining, breaks it, then searches for the next nearest block.
 * All token/enchant rewards are credited to the owning player.
 *
 * Flight is driven by setting the zombie's velocity toward the target block
 * every tick and rotating its body + head to face the direction of travel,
 * producing smooth animated movement instead of static teleporting.
 *
 * Damage handling: ALL damage to the zombie is cancelled so it survives for
 * its full duration. Suffocation triggers a teleport to the zone center at
 * the zombie's spawn Y.
 *
 * Enchant message override: when the zombie mines a block and triggers an
 * enchantment, the enchant's original activation message is suppressed and
 * replaced with the "enchant-activated" message from enchants/Whisperer.yml.
 *
 * Activation rules (per player):
 *   - activated-when-already-active: if false, a player cannot trigger a new
 *     Whisperer zombie while one is already active for them.
 *   - whisperer-cooldown: after a zombie despawns, the enchantment is on
 *     cooldown for that player for N seconds; during cooldown it cannot roll.
 */
public class WhispererManager implements Listener {
    private final CustomPickaxe plugin;
    private final Random random = new Random();
    private BukkitTask task;

    /** Active zombies keyed by the zombie entity's UUID (runtime lookup). */
    private final ConcurrentHashMap<UUID, ActiveZombie> activeZombies = new ConcurrentHashMap<>();
    /** Owner UUID → the active zombie state for that player (at most one per player). */
    private final ConcurrentHashMap<UUID, ActiveZombie> byOwner = new ConcurrentHashMap<>();
    /** Owner UUID → epoch-millis timestamp when their cooldown expires. */
    private final ConcurrentHashMap<UUID, Long> cooldowns = new ConcurrentHashMap<>();

    private static final double MOVE_SPEED = 0.45;
    private static final double MINE_DISTANCE = 1.5;

    public WhispererManager(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    /**
     * The Whisperer enchant's config is the single source of truth — the same
     * enchants/Whisperer.yml loaded by EnchantManager and assigned to the
     * Whisperer enchant instance. Returns null if enchantments haven't been
     * loaded yet (callers guard against this).
     */
    private FileConfiguration getEnchantConfig() {
        CustomEnchant ench = plugin.getEnchantManager().getEnchant("Whisperer");
        return ench == null ? null : ench.getConfig();
    }

    // ----- Activation gating (called from BlockBreakListener / Whisperer enchant) -----

    /**
     * Whether the Whisperer enchantment may roll its activation chance for the
     * given player right now. Returns false while a zombie is active for them
     * (unless activated-when-already-active is true) or while they are on
     * cooldown after a previous zombie despawned.
     */
    public boolean canActivate(Player player) {
        if (player == null) return false;
        UUID id = player.getUniqueId();

        // Cooldown check.
        Long until = cooldowns.get(id);
        if (until != null) {
            if (System.currentTimeMillis() < until) return false;
            cooldowns.remove(id); // expired
        }

        // Active-zombie check.
        if (!isActivatedWhenAlreadyActive() && byOwner.containsKey(id)) {
            return false;
        }
        return true;
    }

    /** Whether the "activated-when-already-active" option is enabled. */
    public boolean isActivatedWhenAlreadyActive() {
        FileConfiguration cfg = getEnchantConfig();
        return cfg == null ? true : cfg.getBoolean("enchantment-information.activated-when-already-active", true);
    }

    /** Cooldown length in seconds applied after a player's zombie despawns. */
    public long getCooldownSeconds() {
        FileConfiguration cfg = getEnchantConfig();
        String raw = cfg == null ? null : cfg.getString("enchantment-information.whisperer-cooldown", "30");
        try {
            return Long.parseLong((raw == null ? "30" : raw).trim());
        } catch (NumberFormatException e) {
            return 30L;
        }
    }

    // ----- Lifecycle -----

    /** Start the per-tick movement + mining task. */
    public void start() {
        if (task != null) task.cancel();
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    public void stop() {
        if (task != null) { task.cancel(); task = null; }
        for (ActiveZombie az : new ArrayList<>(activeZombies.values())) {
            if (az.entity != null && az.entity.isValid()) az.entity.remove();
        }
        activeZombies.clear();
        byOwner.clear();
        cooldowns.clear();
    }

    /** Clean up all state for a player who has quit (no lingering cooldowns). */
    public void onPlayerQuit(UUID playerId) {
        cooldowns.remove(playerId);
    }

    // ----- Spawning -----

    /** Spawn a Whisperer zombie for the given player inside the given zone. */
    public void spawnZombie(Player player, ZoneManager.Zone zone, int enchantLevel) {
        World world = player.getWorld();
        if (world == null) return;

        int cx = (zone.minX + zone.maxX) / 2;
        int cz = (zone.minZ + zone.maxZ) / 2;
        // Spawn at the top of the zone but in an air pocket so the zombie
        // doesn't suffocate immediately. We search upward from maxY for the
        // first air block; if none exists above, we clear a 1-block space at
        // maxY+1 so the zombie always has room to exist.
        int spawnY = zone.maxY + 1;
        for (int y = zone.maxY + 1; y <= zone.maxY + 3; y++) {
            if (world.getBlockAt(cx, y, cz).getType() == Material.AIR) {
                spawnY = y;
                break;
            }
        }
        // Ensure the spawn location is air so the zombie doesn't suffocate.
        if (world.getBlockAt(cx, spawnY, cz).getType() != Material.AIR) {
            world.getBlockAt(cx, spawnY, cz).setType(Material.AIR);
        }

        Location spawn = new Location(world, cx + 0.5, spawnY, cz + 0.5);
        Zombie zombie = (Zombie) world.spawnEntity(spawn, EntityType.ZOMBIE);
        zombie.setBaby(true);

        // Make the zombie immune to ALL damage so it survives its full duration.
        zombie.addPotionEffect(new PotionEffect(PotionEffectType.DAMAGE_RESISTANCE, Integer.MAX_VALUE, 4, true, false), true);
        zombie.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, Integer.MAX_VALUE, 0, true, false), true);
        zombie.addPotionEffect(new PotionEffect(PotionEffectType.JUMP, Integer.MAX_VALUE, 10, true, false), true);

        FileConfiguration cfg = getEnchantConfig();
        String name = cfg == null ? null : cfg.getString("zombie-name", "&2&lWhisperer Zombie");
        if (name == null) name = "&2&lWhisperer Zombie";
        zombie.setCustomName(ColorUtil.color(name));
        zombie.setCustomNameVisible(true);

        ItemStack playerPickaxe = player.getItemInHand();
        if (playerPickaxe != null && playerPickaxe.getType() != Material.AIR) {
            zombie.getEquipment().setItemInHand(playerPickaxe.clone());
            zombie.getEquipment().setItemInHandDropChance(0f);
        }

        long durationSeconds = Math.max(1, cfg == null ? 30 : cfg.getInt("zombie-duration", 30));
        ActiveZombie az = new ActiveZombie();
        az.entity = zombie;
        az.ownerId = player.getUniqueId();
        az.zone = zone;
        az.enchantLevel = enchantLevel;
        az.spawnY = spawnY;
        az.expireAt = System.currentTimeMillis() + durationSeconds * 1000L;
        activeZombies.put(zombie.getUniqueId(), az);
        byOwner.put(player.getUniqueId(), az);
    }

    // ----- Per-tick AI -----

    /**
     * Per-tick: enforce boundary, expire zombies, find nearest target block,
     * fly toward it while facing it, and break it when close enough.
     */
    private void tick() {
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<UUID, ActiveZombie>> it = activeZombies.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, ActiveZombie> e = it.next();
            ActiveZombie az = e.getValue();
            Zombie z = az.entity;
            if (z == null || !z.isValid() || z.isDead()) { removeZombie(az, it); continue; }
            if (now >= az.expireAt) {
                z.remove();
                removeZombie(az, it);
                continue;
            }

            // Clamp the zombie's X/Z inside the zone bounds, and Y to a
            // reasonable range above the zone (allow flying above maxY so
            // the zombie can descend toward target blocks without being
            // shoved into solid rock).
            Location loc = z.getLocation();
            double x = clamp(loc.getX(), az.zone.minX, az.zone.maxX);
            double y = clamp(loc.getY(), az.zone.minY, az.zone.maxY + 5);
            double zc = clamp(loc.getZ(), az.zone.minZ, az.zone.maxZ);
            if (x != loc.getX() || y != loc.getY() || zc != loc.getZ()) {
                z.teleport(new Location(z.getWorld(), x, y, zc, loc.getYaw(), loc.getPitch()));
            }

            // Find a new target if we don't have one or the current one is gone.
            if (az.targetBlock == null || isInvalidTarget(az.targetBlock)) {
                az.targetBlock = findNearestBlock(az);
                if (az.targetBlock == null) {
                    // No more mineable blocks in the zone — despawn.
                    z.remove();
                    removeZombie(az, it);
                    continue;
                }
            }

            Block target = az.targetBlock;
            Location zombieLoc = z.getLocation();
            Location targetCenter = target.getLocation().add(0.5, 0.5, 0.5);

            double dx = targetCenter.getX() - zombieLoc.getX();
            double dy = targetCenter.getY() - zombieLoc.getY();
            double dz = targetCenter.getZ() - zombieLoc.getZ();
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);

            // Desired facing toward the block being mined.
            float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            double horizontalDist = Math.sqrt(dx * dx + dz * dz);
            float pitch = (float) -Math.toDegrees(Math.atan2(dy, horizontalDist));

            if (dist <= MINE_DISTANCE) {
                // Close enough — mine the block, then search for the next one.
                mineBlock(az, target);
                az.targetBlock = null;
            } else {
                // Fly toward the block via velocity, facing it.
                flyToward(z, dx, dy, dz, dist, yaw, pitch);
            }
        }
    }

    /**
     * Apply smooth flight: set the zombie's velocity toward the target and
     * rotate its body + head to face the direction of travel. Using velocity
     * (instead of teleporting) lets Minecraft interpolate the movement so the
     * body, head and limbs animate naturally between ticks.
     */
    private void flyToward(Zombie z, double dx, double dy, double dz, double dist, float yaw, float pitch) {
        if (dist <= 0) return;
        Vector vel = new Vector(dx / dist, dy / dist, dz / dist).multiply(MOVE_SPEED);
        z.setVelocity(vel);

        // Smoothly rotate the body toward the travel direction. We must NOT
        // teleport to the same location — that cancels the velocity we just
        // set (Bukkit treats teleport as a position reset). Instead we rotate
        // via a relative teleport that only changes yaw/pitch by using the
        // entity's current location, but we must apply velocity AFTER the
        // teleport. Re-apply velocity after rotation.
        Location loc = z.getLocation();
        float smoothed = smoothAngle(loc.getYaw(), yaw);
        float smoothedPitch = smoothAngle(loc.getPitch(), pitch);
        z.teleport(new Location(z.getWorld(), loc.getX(), loc.getY(), loc.getZ(), smoothed, smoothedPitch));
        // Re-apply velocity after teleport, since teleport clears it.
        z.setVelocity(vel);
    }

    /** Shortest-path interpolation between two yaw values (degrees). */
    private static float smoothAngle(float current, float target) {
        float diff = ((target - current + 540) % 360) - 180;
        return current + diff * 0.4f;
    }

    /** Whether a block is air/bedrock (no longer a valid mining target). */
    private boolean isInvalidTarget(Block b) {
        if (b == null) return true;
        Material mat = b.getType();
        return mat == Material.AIR || mat == Material.BEDROCK;
    }

    /**
     * Search the zone layer-by-layer from the highest Y down to the lowest.
     * The first (highest) layer that contains a mineable block wins; within
     * that layer the block closest (3D distance) to the zombie is chosen. If
     * the highest layer is empty, the search drops to the next layer down,
     * and so on until a valid block is found or the zone is exhausted.
     */
    private Block findNearestBlock(ActiveZombie az) {
        Zombie z = az.entity;
        if (z == null || !z.isValid()) return null;
        World world = z.getWorld();
        if (world == null) return null;

        Location zombieLoc = z.getLocation();

        for (int y = az.zone.maxY; y >= az.zone.minY; y--) {
            Block nearest = null;
            double nearestDistSq = Double.MAX_VALUE;

            for (int x = az.zone.minX; x <= az.zone.maxX; x++) {
                for (int zz = az.zone.minZ; zz <= az.zone.maxZ; zz++) {
                    Block b = world.getBlockAt(x, y, zz);
                    Material mat = b.getType();
                    if (mat == Material.AIR || mat == Material.BEDROCK) continue;
                    double dx = x + 0.5 - zombieLoc.getX();
                    double dy = y + 0.5 - zombieLoc.getY();
                    double dz = zz + 0.5 - zombieLoc.getZ();
                    double distSq = dx * dx + dy * dy + dz * dz;
                    if (distSq < nearestDistSq) {
                        nearestDistSq = distSq;
                        nearest = b;
                    }
                }
            }

            if (nearest != null) return nearest;
        }
        return null;
    }

    /** Break a single block, credit the owner, and roll their enchantments. */
    private void mineBlock(ActiveZombie az, Block block) {
        Zombie z = az.entity;
        if (z == null || !z.isValid()) return;

        Player owner = Bukkit.getPlayer(az.ownerId);
        if (owner == null) {
            z.remove();
            activeZombies.remove(z.getUniqueId());
            // Only remove byOwner if it still points to THIS zombie (a newer
            // zombie may have replaced it if activated-when-already-active).
            if (byOwner.get(az.ownerId) == az) {
                byOwner.remove(az.ownerId);
            }
            return;
        }

        PlayerData data = plugin.getPlayerDataManager().getOrLoad(az.ownerId);

        // Route through AutoSell — sells the block and sets it to AIR with no
        // item drops. If AutoSell is disabled or the block has no sell price,
        // still clear the block without drops.
        if (!com.custompickaxe.autosell.listeners.BlockBreakListener.sellBlock(owner, block)) {
            block.setType(Material.AIR);
        }
        data.setBlocksMined(data.getBlocksMined() + 1);

        rollEnchantsForOwner(owner, block, data);

        plugin.getPlayerDataManager().save(az.ownerId);
    }

    /**
     * Roll each of the owner's enchantments for a zombie-mined block, crediting
     * all rewards to the owning player. The enchant's original activation
     * message is suppressed; instead the "enchant-activated" override message
     * is sent so the player knows the zombie triggered it.
     */
    private void rollEnchantsForOwner(Player owner, Block block, PlayerData data) {
        for (CustomEnchant ench : plugin.getEnchantManager().getEnchants()) {
            if (ench.getRawName().equals("Whisperer")) continue;
            int level = data.getEnchantLevel(ench.getRawName());
            if (level <= 0) continue;
            double chance = ench.finalChance(level);
            if (random.nextDouble() < chance) {
                CustomEnchant.setSuppressMessages(true);
                try {
                    int extraBlocks = ench.onActivate(owner, block, level);
                    if (ench.isCountBlocks() && extraBlocks > 0) {
                        data.setBlocksMined(data.getBlocksMined() + extraBlocks);
                    }
                } finally {
                    CustomEnchant.setSuppressMessages(false);
                }
                sendActivatedMessage(owner, ench.getRawName());
            }
        }
    }

    /** Send the "enchant-activated" override message with %Enchant% replaced. */
    private void sendActivatedMessage(Player owner, String enchantName) {
        FileConfiguration cfg = getEnchantConfig();
        if (cfg == null) return;
        ConfigurationSection sec = cfg.getConfigurationSection("messages.enchant-activated");
        if (sec == null || !sec.getBoolean("enabled", false)) return;
        List<String> messages = sec.getStringList("message");
        for (String line : messages) {
            owner.sendMessage(ColorUtil.color(line.replace("%Enchant%", enchantName)));
        }
    }

    /**
     * Send a message block located under the `messages` section to the player
     * if its `enabled` flag is true. Color codes are translated with '&'.
     */
    private void sendMessage(Player player, String key) {
        if (player == null) return;
        FileConfiguration cfg = getEnchantConfig();
        if (cfg == null) return;
        ConfigurationSection sec = cfg.getConfigurationSection("messages." + key);
        if (sec == null || !sec.getBoolean("enabled", false)) return;
        List<String> messages = sec.getStringList("message");
        for (String line : messages) {
            player.sendMessage(ColorUtil.color(line));
        }
    }

    /**
     * Notify a player whose Whisperer activation was blocked. Per the enchant
     * config, NO message is sent while the player is on cooldown — the cooldown
     * block is completely silent. The only notification sent here is the
     * "already-active" message, used when activated-when-already-active is
     * false and a zombie is already active for the player.
     */
    public void notifyBlocked(Player player) {
        if (player == null) return;
        UUID id = player.getUniqueId();
        Long until = cooldowns.get(id);
        if (until != null && System.currentTimeMillis() < until) {
            return;
        }
        if (!isActivatedWhenAlreadyActive() && byOwner.containsKey(id)) {
            sendMessage(player, "activated-when-already-active-message");
        }
    }

    /**
     * Damage handler — cancel ALL damage to Whisperer zombies so they survive
     * their full duration. For suffocation, also teleport to zone center.
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onEntityDamage(EntityDamageEvent event) {
        ActiveZombie az = activeZombies.get(event.getEntity().getUniqueId());
        if (az == null || az.entity == null || !az.entity.isValid()) return;
        event.setCancelled(true);

        if (event.getCause() == EntityDamageEvent.DamageCause.SUFFOCATION) {
            int cx = (az.zone.minX + az.zone.maxX) / 2;
            int cz = (az.zone.minZ + az.zone.maxZ) / 2;
            Location safe = new Location(az.entity.getWorld(), cx + 0.5, az.spawnY, cz + 0.5);
            az.entity.teleport(safe);
            az.targetBlock = null;
        }
    }

    /**
     * Remove a zombie from the active set. Only remove the byOwner entry,
     * send the despawn message, and start cooldown if byOwner still points
     * to THIS zombie. When activated-when-already-active is true, a newer
     * zombie may have already replaced the byOwner entry — in that case the
     * old zombie should exit silently so the player doesn't see a false
     * "DEACTIVATED" message while a newer zombie is still mining.
     */
    private void removeZombie(ActiveZombie az, Iterator<Map.Entry<UUID, ActiveZombie>> it) {
        it.remove();
        ActiveZombie current = byOwner.get(az.ownerId);
        if (current == az) {
            byOwner.remove(az.ownerId);
            Player owner = Bukkit.getPlayer(az.ownerId);
            if (owner != null) {
                sendMessage(owner, "whisperer-despawned");
            }
            startCooldown(az.ownerId);
        }
    }

    /** Start the post-despawn cooldown for a player (no-op if length is 0). */
    private void startCooldown(UUID ownerId) {
        long seconds = getCooldownSeconds();
        if (seconds <= 0) return;
        cooldowns.put(ownerId, System.currentTimeMillis() + seconds * 1000L);
    }

    private static double clamp(double v, int min, int max) {
        if (v < min) return min;
        if (v > max) return max;
        return v;
    }

    /** Runtime state for one active Whisperer zombie. */
    private static class ActiveZombie {
        Zombie entity;
        UUID ownerId;
        ZoneManager.Zone zone;
        int enchantLevel;
        int spawnY;
        Block targetBlock;
        long expireAt;
    }
}
