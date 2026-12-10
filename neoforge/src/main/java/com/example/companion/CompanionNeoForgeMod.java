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
import net.minecraft.item.ItemGroups;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import net.neoforged.neoforge.registries.RegisterEvent;

@Mod(CompanionMod.MOD_ID)
public final class CompanionNeoForgeMod {

    public CompanionNeoForgeMod(IEventBus modBus) {
        modBus.addListener(this::onRegister);
        modBus.addListener(this::onRegisterAttributes);
        modBus.addListener(this::onCreativeTabs);
        modBus.addListener(this::onRegisterPayloads);

        NeoForge.EVENT_BUS.addListener(this::onRegisterCommands);

        if (FMLEnvironment.dist == Dist.CLIENT) {
            CompanionNeoForgeClient.init(modBus);
        }

        CompanionMod.init();
    }

    private void onRegister(RegisterEvent event) {
        event.register(Registries.ENTITY_TYPE.getKey(), helper ->
                helper.register(ModEntities.COMPANION_ID, ModEntities.COMPANION));
        event.register(Registries.ITEM.getKey(), helper ->
                helper.register(ModItems.COMPANION_SPAWN_EGG_ID, ModItems.COMPANION_SPAWN_EGG));
    }

    private void onRegisterAttributes(EntityAttributeCreationEvent event) {
        event.put(ModEntities.COMPANION, CompanionEntity.createAttributes().build());
    }

    private void onCreativeTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey().equals(ItemGroups.SPAWN_EGGS)) {
            event.add(ModItems.COMPANION_SPAWN_EGG);
        }
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        CompanionCommand.register(event.getDispatcher());
    }

    private void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToServer(SetCompanionModePayload.ID, SetCompanionModePayload.CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayerEntity sp) {
                        CompanionNetworking.handleSetMode(sp, payload);
                    }
                }));
        registrar.playToServer(CompanionSettingsPayload.ID, CompanionSettingsPayload.CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayerEntity sp) {
                        CompanionNetworking.handleSettings(sp, payload);
                    }
                }));
        registrar.playToServer(CompanionActionPayload.ID, CompanionActionPayload.CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayerEntity sp) {
                        CompanionNetworking.handleAction(sp, payload);
                    }
                }));
        registrar.playToServer(CompanionMessagePayload.ID, CompanionMessagePayload.CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayerEntity sp) {
                        CompanionNetworking.handleMessage(sp, payload);
                    }
                }));
        registrar.playToServer(CompanionManagerRequestPayload.ID, CompanionManagerRequestPayload.CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayerEntity sp) {
                        CompanionNetworking.handleManagerRequest(sp, payload);
                    }
                }));
        registrar.playToServer(CompanionBulkPayload.ID, CompanionBulkPayload.CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayerEntity sp) {
                        CompanionNetworking.handleBulk(sp, payload);
                    }
                }));

        registrar.playToClient(OpenCompanionScreenPayload.ID, OpenCompanionScreenPayload.CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> CompanionClient.handleOpenScreen(payload)));
        registrar.playToClient(CompanionListPayload.ID, CompanionListPayload.CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> CompanionClient.handleCompanionList(payload)));
    }
}
