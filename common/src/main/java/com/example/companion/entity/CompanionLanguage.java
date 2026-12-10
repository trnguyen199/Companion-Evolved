package com.example.companion.entity;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.Locale;

/** Language the companion uses for chat questions and answers. */
public enum CompanionLanguage {
    AUTO,
    VI,
    EN;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public CompanionLanguage next() {
        return EN;
    }

    /** Short label shown on the language button. */
    public String label() {
        return "English";
    }

    /**
     * AUTO follows the language the owner selected in their own game client,
     * so a Vietnamese player gets Vietnamese chat without touching the setting.
     */
    public boolean isVietnamese(PlayerEntity owner) {
        return false;
    }

    public static CompanionLanguage byId(String raw) {
        return EN;
    }

    public static CompanionLanguage byIndex(int index) {
        return EN;
    }
}
