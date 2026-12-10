package com.example.companion.entity;

import java.util.Locale;

/** Extra jobs that sit on top of the ten orders: patrol, seek, sleep, chests and furnaces. */
public enum CompanionTask {
    NONE("Không", "None"),
    PATROL("Tuần tra", "Patrol"),
    GUARD("Canh gác", "Guard"),
    EXPLORE("Khám phá", "Explore"),
    SEEK("Tìm vật phẩm", "Seek"),
    SLEEP("Đi ngủ", "Sleep"),
    RETURN_HOME("Về nhà", "Return home"),
    CHEST("Quản lý rương", "Manage chest"),
    FURNACE("Dùng lò nung", "Use furnace"),
    STORE_RESOURCES("Cất tài nguyên", "Store resources"),
    RANCH("Chăn nuôi", "Raise animals");

    private final String viName;
    private final String enName;

    CompanionTask(String viName, String enName) {
        this.viName = viName;
        this.enName = enName;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public String label(boolean vietnamese) {
        return vietnamese ? viName : enName;
    }

    public String translationKey() {
        return "companion.task." + id();
    }

    public static CompanionTask byId(String id) {
        String normalized = id.toLowerCase(Locale.ROOT).replace('-', '_');
        for (CompanionTask task : values()) {
            if (task.id().equals(normalized)) {
                return task;
            }
        }
        return NONE;
    }

    public static CompanionTask byIndex(int index) {
        CompanionTask[] values = values();
        return index >= 0 && index < values.length ? values[index] : NONE;
    }
}
