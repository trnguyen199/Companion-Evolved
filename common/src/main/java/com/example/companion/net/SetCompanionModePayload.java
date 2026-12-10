package com.example.companion.net;

import com.example.companion.CompanionMod;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/** Client sends the order chosen in the companion screen. */
public record SetCompanionModePayload(int entityId, int mode) implements CustomPayload {
    public static final CustomPayload.Id<SetCompanionModePayload> ID =
            new CustomPayload.Id<>(Identifier.of(CompanionMod.MOD_ID, "set_mode"));
    public static final PacketCodec<PacketByteBuf, SetCompanionModePayload> CODEC =
            PacketCodec.tuple(PacketCodecs.VAR_INT, SetCompanionModePayload::entityId,
                    PacketCodecs.VAR_INT, SetCompanionModePayload::mode,
                    SetCompanionModePayload::new);

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
