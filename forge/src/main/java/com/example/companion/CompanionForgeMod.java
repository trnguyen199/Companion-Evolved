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
import net.minecraft.util.Identifier;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.SimpleChannel;
import net.minecraftforge.registries.RegisterEvent;

@Mod(CompanionMod.MOD_ID)
public final class CompanionForgeMod {

    public static final SimpleChannel CHANNEL = ChannelBuilder
            .named(Identifier.of(CompanionMod.MOD_ID, "main"))
            .networkProtocolVersion(1)
            .simpleChannel();

    public CompanionForgeMod(FMLJavaModLoadingContext context) {
        var modBus = context.getModEventBus();
        modBus.addListener(this::onRegister);
        modBus.addListener(this::onRegisterAttributes);
        modBus.addListener(this::onCreativeTabs);

        MinecraftForge.EVENT_BUS.addListener(this::onRegisterCommands);

        registerNetworking();

        if (FMLEnvironment.dist == Dist.CLIENT) {
            CompanionForgeClient.init(modBus);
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
            event.accept(() -> ModItems.COMPANION_SPAWN_EGG);
        }
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        CompanionCommand.register(event.getDispatcher());
    }

    private static void registerNetworking() {
        int id = 0;
        CHANNEL.messageBuilder(SetCompanionModePayload.class, id++)
                .codec(SetCompanionModePayload.CODEC)
                .consumerMainThread((payload, ctx) -> {
                    ServerPlayerEntity sp = ctx.getSender();
                    if (sp != null) {
                        CompanionNetworking.handleSetMode(sp, payload);
                    }
                })
                .add();
        CHANNEL.messageBuilder(CompanionSettingsPayload.class, id++)
                .codec(CompanionSettingsPayload.CODEC)
                .consumerMainThread((payload, ctx) -> {
                    ServerPlayerEntity sp = ctx.getSender();
                    if (sp != null) {
                        CompanionNetworking.handleSettings(sp, payload);
                    }
                })
                .add();
        CHANNEL.messageBuilder(CompanionActionPayload.class, id++)
                .codec(CompanionActionPayload.CODEC)
                .consumerMainThread((payload, ctx) -> {
                    ServerPlayerEntity sp = ctx.getSender();
                    if (sp != null) {
                        CompanionNetworking.handleAction(sp, payload);
                    }
                })
                .add();
        CHANNEL.messageBuilder(CompanionMessagePayload.class, id++)
                .codec(CompanionMessagePayload.CODEC)
                .consumerMainThread((payload, ctx) -> {
                    ServerPlayerEntity sp = ctx.getSender();
                    if (sp != null) {
                        CompanionNetworking.handleMessage(sp, payload);
                    }
                })
                .add();
        CHANNEL.messageBuilder(CompanionManagerRequestPayload.class, id++)
                .codec(CompanionManagerRequestPayload.CODEC)
                .consumerMainThread((payload, ctx) -> {
                    ServerPlayerEntity sp = ctx.getSender();
                    if (sp != null) {
                        CompanionNetworking.handleManagerRequest(sp, payload);
                    }
                })
                .add();
        CHANNEL.messageBuilder(CompanionBulkPayload.class, id++)
                .codec(CompanionBulkPayload.CODEC)
                .consumerMainThread((payload, ctx) -> {
                    ServerPlayerEntity sp = ctx.getSender();
                    if (sp != null) {
                        CompanionNetworking.handleBulk(sp, payload);
                    }
                })
                .add();

        CHANNEL.messageBuilder(OpenCompanionScreenPayload.class, id++)
                .codec(OpenCompanionScreenPayload.CODEC)
                .consumerMainThread((payload, ctx) -> CompanionClient.handleOpenScreen(payload))
                .add();
        CHANNEL.messageBuilder(CompanionListPayload.class, id++)
                .codec(CompanionListPayload.CODEC)
                .consumerMainThread((payload, ctx) -> CompanionClient.handleCompanionList(payload))
                .add();
    }
}
