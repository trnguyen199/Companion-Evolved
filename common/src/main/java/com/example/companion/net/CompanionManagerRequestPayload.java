package com.example.companion.net;

import com.example.companion.CompanionMod;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/** Client asks for a fresh snapshot of all its companions for the F-key manager. */
public record CompanionManagerRequestPayload() implements CustomPayload {
    public static final CompanionManagerRequestPayload INSTANCE =
            new CompanionManagerRequestPayload();

    public static final CustomPayload.Id<CompanionManagerRequestPayload> ID =
            new CustomPayload.Id<>(Identifier.of(CompanionMod.MOD_ID, "manager_request"));
    public static final PacketCodec<PacketByteBuf, CompanionManagerRequestPayload> CODEC =
            PacketCodec.unit(INSTANCE);

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
