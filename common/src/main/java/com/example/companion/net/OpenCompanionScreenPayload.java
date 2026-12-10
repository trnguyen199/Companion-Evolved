package com.example.companion.net;

import com.example.companion.CompanionMod;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/** Server asks the owning client to open the order screen for a companion. */
public record OpenCompanionScreenPayload(int entityId) implements CustomPayload {
    public static final CustomPayload.Id<OpenCompanionScreenPayload> ID =
            new CustomPayload.Id<>(Identifier.of(CompanionMod.MOD_ID, "open_screen"));
    public static final PacketCodec<PacketByteBuf, OpenCompanionScreenPayload> CODEC =
            PacketCodec.tuple(PacketCodecs.VAR_INT, OpenCompanionScreenPayload::entityId,
                    OpenCompanionScreenPayload::new);

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
