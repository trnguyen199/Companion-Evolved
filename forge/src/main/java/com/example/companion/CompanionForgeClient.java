package com.example.companion;

import com.example.companion.client.CompanionHud;
import com.example.companion.client.CompanionMinimapHud;
import com.example.companion.client.CompanionRenderer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraftforge.client.event.CustomizeGuiOverlayEvent;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.IEventBus;

public final class CompanionForgeClient {

    public static void init(IEventBus modBus) {
        modBus.addListener((EntityRenderersEvent.RegisterRenderers event) ->
                event.registerEntityRenderer(ModEntities.COMPANION, CompanionRenderer::new));

        modBus.addListener((RegisterKeyMappingsEvent event) -> {
            event.register(CompanionClient.MANAGE_KEY);
            event.register(CompanionClient.MINIMAP_KEY);
        });

        MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent.Post event) ->
                CompanionClient.onClientTick(MinecraftClient.getInstance(), KeyBinding::getKey));

        MinecraftForge.EVENT_BUS.addListener((CustomizeGuiOverlayEvent.Chat event) -> {
            RenderTickCounter tickCounter = MinecraftClient.getInstance().getRenderTickCounter();
            CompanionHud.render(event.getGuiGraphics(), tickCounter);
            CompanionMinimapHud.render(event.getGuiGraphics(), tickCounter);
        });
    }

    private CompanionForgeClient() {
    }
}
