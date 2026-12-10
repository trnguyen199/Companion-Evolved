package com.example.companion.entity;

import java.util.Locale;

/** Every order the companion understands, from simple following to full survival work. */
public enum CompanionMode {
    FOLLOW(true, true, false),
    STAY(false, true, false),
    PASSIVE(true, false, false),
    FIGHT(true, true, false),
    WOODCUT(false, true, true),
    MINE_STONE(false, true, true),
    MINE_DIAMOND(false, true, true),
    FARM(false, true, true),
    FISH(false, true, true),
    SHELTER(false, true, true),
    /**
     * Deep iron mining. Appended at the end so existing saved ordinals of the
     * other orders keep pointing at the same modes.
     */
    MINE_IRON(false, true, true),
    AUTO(false, true, true);

    private final boolean follows;
    private final boolean fights;
    private final boolean work;

    CompanionMode(boolean follows, boolean fights, boolean work) {
        this.follows = follows;
        this.fights = fights;
        this.work = work;
    }

    public boolean follows() {
        return follows;
    }

    /** Whether the companion may fight at all. PASSIVE disables every attack. */
    public boolean fights() {
        return fights;
    }

    /** Whether this mode actively hunts hostile mobs without being attacked first. */
    public boolean aggressive() {
        return this == FIGHT;
    }

    public boolean isWorkMode() {
        return work;
    }

    /** Whether this order should dig a staircase down when no target is nearby. */
    public boolean isMining() {
        return this == MINE_STONE || this == MINE_DIAMOND || this == MINE_IRON;
    }

    /** Whether this order walks to water, crafts a rod and fishes. */
    public boolean isFishing() {
        return this == FISH;
    }

    /** Whether this order builds and maintains a small shelter. */
    public boolean isSheltering() {
        return this == SHELTER;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public String translationKey() {
        return "companion.mode." + id();
    }

    public static CompanionMode byId(String id) {
        String normalized = id.toLowerCase(Locale.ROOT).replace('-', '_');
        if ("mine".equals(normalized) || "mining".equals(normalized)) {
            return MINE_STONE;
        }
        for (CompanionMode mode : values()) {
            if (mode.id().equals(normalized)) {
                return mode;
            }
        }
        return FOLLOW;
    }

    /** Modes displayed in the GUI order grid (unifies Stone/Iron/Diamond into a single Mine button). */
    public static CompanionMode[] uiModes() {
        return new CompanionMode[] {
                FOLLOW, STAY, PASSIVE, FIGHT, WOODCUT, MINE_STONE, FARM, FISH, SHELTER, AUTO
        };
    }

    public static CompanionMode byIndex(int index) {
        CompanionMode[] values = values();
        return index >= 0 && index < values.length ? values[index] : FOLLOW;
    }
}
