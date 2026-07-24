package com.custompickaxe.admin;

import org.bukkit.Location;

import java.util.UUID;

/**
 * Stores the temporary state for one admin's active editor session.
 *
 * A session is created when an admin runs /pmine admineditor create, which
 * pastes a schematic at their current location. The admin then uses the
 * WorldEdit wand to select the mine hole corners and optionally stands at
 * the spawn point and runs /pmine admineditor setspawn. Finally
 * /pmine admineditor done reads the WE selection, computes offsets relative
 * to the paste location, saves them to config.yml, and cleans up the pasted
 * region.
 */
public class AdminSession {

    private final UUID adminUUID;
    private final String schematicName;
    private final Location baseLocation;

    private SpawnOffset spawnOffset;

    public AdminSession(UUID adminUUID, String schematicName, Location baseLocation) {
        this.adminUUID = adminUUID;
        this.schematicName = schematicName;
        this.baseLocation = baseLocation;
    }

    public UUID getAdminUUID() { return adminUUID; }

    public String getSchematicName() { return schematicName; }

    public Location getBaseLocation() { return baseLocation; }

    public SpawnOffset getSpawnOffset() { return spawnOffset; }

    public void setSpawnOffset(SpawnOffset spawnOffset) { this.spawnOffset = spawnOffset; }

    /** Relative spawn offset from the schematic paste location. */
    public static class SpawnOffset {
        private final double x;
        private final double y;
        private final double z;
        private final float yaw;
        private final float pitch;

        public SpawnOffset(double x, double y, double z, float yaw, float pitch) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.pitch = pitch;
        }

        public double getX() { return x; }
        public double getY() { return y; }
        public double getZ() { return z; }
        public float getYaw() { return yaw; }
        public float getPitch() { return pitch; }
    }
}
