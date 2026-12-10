package com.example.companion.client;

import com.example.companion.entity.CompanionEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.entity.Entity;
import net.minecraft.text.Text;

/** Small always-visible status line for the nearest companion. */
public final class CompanionHud {
    private static final int HUD_COLOR = 0xFFF3E5B5;

    public static void render(DrawContext context, RenderTickCounter tickCounter) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null || client.player == null || client.options.hudHidden
                || client.currentScreen != null) {
            return;
        }
        CompanionEntity nearest = null;
        double best = 24.0 * 24.0;
        for (CompanionEntity companion : client.world.getEntitiesByClass(CompanionEntity.class,
                client.player.getBoundingBox().expand(24.0), entity -> entity.isAlive())) {
            double distance = companion.squaredDistanceTo(client.player);
            if (distance < best) {
                best = distance;
                nearest = companion;
            }
        }
        if (nearest == null) {
            return;
        }
        Text line = Text.translatable("hud.companion.status",
                nearest.getCompanionName(),
                Text.translatable(nearest.getState().translationKey()),
                Text.translatable(nearest.getMode().translationKey()),
                nearest.getHunger(),
                CompanionEntity.MAX_HUNGER,
                Math.round(nearest.getHealth()),
                Math.round(nearest.getMaxHealth()));
        context.drawTextWithShadow(client.textRenderer, line, 6, 6, HUD_COLOR);
    }

    private CompanionHud() {
    }
}
