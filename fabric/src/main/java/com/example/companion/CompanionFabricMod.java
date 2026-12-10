package com.example.companion;

import com.example.companion.command.CompanionCommand;
import com.example.companion.entity.CompanionEntity;
import com.example.companion.net.CompanionActionPayload;
import com.example.companion.net.CompanionBulkPayload;
import com.example.companion.net.CompanionListPayload;
import com.example.companion.net.CompanionManagerRequestPayload;
import com.example.companion.net.CompanionMessagePayload;
import com.example.companion.net.CompanionNetworking;
import com.example.companion.net.CompanionSettingsPayload;
import com.example.companion.net.OpenCompanionScreenPayload;
import com.example.companion.net.SetCompanionModePayload;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.item.ItemGroups;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;

public final class CompanionFabricMod implements ModInitializer {

    @Override
    public void onInitialize() {
        Registry.register(Registries.ENTITY_TYPE, ModEntities.COMPANION_ID, ModEntities.COMPANION);
        FabricDefaultAttributeRegistry.register(ModEntities.COMPANION, CompanionEntity.createAttributes());
        Registry.register(Registries.ITEM, ModItems.COMPANION_SPAWN_EGG_ID, ModItems.COMPANION_SPAWN_EGG);

        ItemGroupEvents.modifyEntriesEvent(ItemGroups.SPAWN_EGGS)
                .register(entries -> entries.add(ModItems.COMPANION_SPAWN_EGG));
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                CompanionCommand.register(dispatcher));

        registerNetworking();
        CompanionMod.init();
    }

    private static void registerNetworking() {
        PayloadTypeRegistry.playC2S().register(SetCompanionModePayload.ID, SetCompanionModePayload.CODEC);
        PayloadTypeRegistry.playC2S().register(CompanionSettingsPayload.ID, CompanionSettingsPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(CompanionActionPayload.ID, CompanionActionPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(CompanionMessagePayload.ID, CompanionMessagePayload.CODEC);
        PayloadTypeRegistry.playC2S().register(CompanionManagerRequestPayload.ID, CompanionManagerRequestPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(CompanionBulkPayload.ID, CompanionBulkPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(OpenCompanionScreenPayload.ID, OpenCompanionScreenPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(CompanionListPayload.ID, CompanionListPayload.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(SetCompanionModePayload.ID, (payload, context) ->
                context.server().execute(() -> CompanionNetworking.handleSetMode(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(CompanionSettingsPayload.ID, (payload, context) ->
                context.server().execute(() -> CompanionNetworking.handleSettings(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(CompanionActionPayload.ID, (payload, context) ->
                context.server().execute(() -> CompanionNetworking.handleAction(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(CompanionManagerRequestPayload.ID, (payload, context) ->
                context.server().execute(() -> CompanionNetworking.handleManagerRequest(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(CompanionBulkPayload.ID, (payload, context) ->
                context.server().execute(() -> CompanionNetworking.handleBulk(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(CompanionMessagePayload.ID, (payload, context) ->
                context.server().execute(() -> CompanionNetworking.handleMessage(context.player(), payload)));
    }
}
