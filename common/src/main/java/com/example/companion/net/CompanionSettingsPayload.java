package com.example.companion.net;

import com.example.companion.CompanionMod;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/** Client applies the name and chat language chosen in the companion screen. */
public record CompanionSettingsPayload(int entityId, String name, int language)
        implements CustomPayload {
    public static final CustomPayload.Id<CompanionSettingsPayload> ID =
            new CustomPayload.Id<>(Identifier.of(CompanionMod.MOD_ID, "settings"));
    public static final PacketCodec<PacketByteBuf, CompanionSettingsPayload> CODEC =
            PacketCodec.tuple(PacketCodecs.VAR_INT, CompanionSettingsPayload::entityId,
                    PacketCodecs.STRING, CompanionSettingsPayload::name,
                    PacketCodecs.VAR_INT, CompanionSettingsPayload::language,
                    CompanionSettingsPayload::new);

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
