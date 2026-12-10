package com.example.companion;

import com.example.companion.client.CompanionHud;
import com.example.companion.client.CompanionMinimapHud;
import com.example.companion.client.CompanionRenderer;
import com.example.companion.net.CompanionListPayload;
import com.example.companion.net.OpenCompanionScreenPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;

public final class CompanionFabricClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(ModEntities.COMPANION, CompanionRenderer::new);
        HudRenderCallback.EVENT.register(CompanionHud::render);
        HudRenderCallback.EVENT.register(CompanionMinimapHud::render);

        KeyBindingHelper.registerKeyBinding(CompanionClient.MANAGE_KEY);
        KeyBindingHelper.registerKeyBinding(CompanionClient.MINIMAP_KEY);

        ClientTickEvents.END_CLIENT_TICK.register(client ->
                CompanionClient.onClientTick(client, KeyBindingHelper::getBoundKeyOf));

        ClientPlayNetworking.registerGlobalReceiver(OpenCompanionScreenPayload.ID,
                (payload, context) -> CompanionClient.handleOpenScreen(payload));
        ClientPlayNetworking.registerGlobalReceiver(CompanionListPayload.ID,
                (payload, context) -> CompanionClient.handleCompanionList(payload));
    }
}
