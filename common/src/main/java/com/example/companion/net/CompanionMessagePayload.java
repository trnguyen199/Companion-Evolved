package com.example.companion.net;

import com.example.companion.CompanionMod;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/** A free-text sentence typed in the companion's "More" tab. */
public record CompanionMessagePayload(int entityId, String message) implements CustomPayload {
    public static final CustomPayload.Id<CompanionMessagePayload> ID =
            new CustomPayload.Id<>(Identifier.of(CompanionMod.MOD_ID, "message"));
    public static final PacketCodec<PacketByteBuf, CompanionMessagePayload> CODEC =
            PacketCodec.tuple(PacketCodecs.VAR_INT, CompanionMessagePayload::entityId,
                    PacketCodecs.STRING, CompanionMessagePayload::message,
                    CompanionMessagePayload::new);

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
