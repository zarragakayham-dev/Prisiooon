package com.custompickaxe.autosell.models;

/**
 * Data model for a single multiplier entry: the multiplier value added to
 * a player's total, the reason it was granted, and the timestamp it was
 * granted at. Instances are immutable.
 */
public class MultiplierReason {

    private final double multiplier;
    private final String reason;
    private final long timestamp;

    public MultiplierReason(double multiplier, String reason, long timestamp) {
        this.multiplier = multiplier;
        this.reason = reason;
        this.timestamp = timestamp;
    }

    public double getMultiplier() {
        return multiplier;
    }

    public String getReason() {
        return reason;
    }

    public long getTimestamp() {
        return timestamp;
    }
}
