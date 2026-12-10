package com.example.companion.entity;

import java.util.Locale;

/**
 * High-level AI state shown on the HUD, in the order screen and in chat.
 * The state is derived every tick from the current order, task and dangers.
 */
public enum CompanionState {
    IDLE("Nhàn rỗi", "Idle"),
    FOLLOW("Đi theo", "Following"),
    PATROL("Tuần tra", "Patrolling"),
    GUARD("Canh gác", "Guarding"),
    COMBAT("Chiến đấu", "Fighting"),
    FARMING("Trồng trọt", "Farming"),
    MINING("Đào mỏ", "Mining"),
    BUILDING("Xây dựng", "Building"),
    GATHERING("Thu thập", "Gathering"),
    EXPLORING("Khám phá", "Exploring"),
    SLEEPING("Đang ngủ", "Sleeping"),
    EATING("Đang ăn", "Eating"),
    FLEEING("Chạy trốn", "Fleeing"),
    RETURNING_HOME("Về nhà", "Returning home"),
    /** Actively swinging an axe at a tree. */
    CHOPPING("Chặt cây", "Chopping"),
    RANCHING("Chăn nuôi", "Raising animals");

    private final String viName;
    private final String enName;

    CompanionState(String viName, String enName) {
        this.viName = viName;
        this.enName = enName;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public String translationKey() {
        return "companion.state." + id();
    }

    public String label(boolean vietnamese) {
        return vietnamese ? viName : enName;
    }

    public static CompanionState byIndex(int index) {
        CompanionState[] values = values();
        return index >= 0 && index < values.length ? values[index] : IDLE;
    }
}
