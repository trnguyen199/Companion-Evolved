package com.example.companion;

import com.example.companion.client.CompanionHud;
import com.example.companion.client.CompanionMinimapHud;
import com.example.companion.client.CompanionRenderer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.common.NeoForge;

public final class CompanionNeoForgeClient {

    public static void init(IEventBus modBus) {
        modBus.addListener((EntityRenderersEvent.RegisterRenderers event) ->
                event.registerEntityRenderer(ModEntities.COMPANION, CompanionRenderer::new));

        modBus.addListener((RegisterKeyMappingsEvent event) -> {
            event.register(CompanionClient.MANAGE_KEY);
            event.register(CompanionClient.MINIMAP_KEY);
        });

        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) ->
                CompanionClient.onClientTick(MinecraftClient.getInstance(), KeyBinding::getKey));

        NeoForge.EVENT_BUS.addListener((RenderGuiEvent.Post event) -> {
            CompanionHud.render(event.getGuiGraphics(), event.getPartialTick());
            CompanionMinimapHud.render(event.getGuiGraphics(), event.getPartialTick());
        });
    }

    private CompanionNeoForgeClient() {
    }
}
