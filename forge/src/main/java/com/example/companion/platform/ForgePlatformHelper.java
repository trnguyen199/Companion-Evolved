package com.example.companion.platform;

import com.example.companion.CompanionForgeMod;
import com.example.companion.platform.services.IPlatformHelper;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLLoader;
import net.minecraftforge.network.PacketDistributor;

public final class ForgePlatformHelper implements IPlatformHelper {

    @Override
    public String getPlatformName() {
        return "Forge";
    }

    @Override
    public boolean isModLoaded(String modId) {
        return ModList.get().isLoaded(modId);
    }

    @Override
    public boolean isDevelopmentEnvironment() {
        return !FMLLoader.isProduction();
    }

    @Override
    public void sendToPlayer(ServerPlayerEntity player, CustomPayload payload) {
        CompanionForgeMod.CHANNEL.send(payload, PacketDistributor.PLAYER.with(player));
    }

    @Override
    public void sendToServer(CustomPayload payload) {
        CompanionForgeMod.CHANNEL.send(payload, PacketDistributor.SERVER.noArg());
    }
}
