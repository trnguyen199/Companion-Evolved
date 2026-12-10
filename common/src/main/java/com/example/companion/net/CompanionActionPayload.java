package com.example.companion.net;

import com.example.companion.CompanionMod;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/** One-off orders such as "come here" or "take my held item". */
public record CompanionActionPayload(int entityId, int action) implements CustomPayload {
    public static final int RECALL = 0;
    public static final int GIVE_HELD = 1;
    public static final int DISMISS = 2;
    public static final int OPEN_STORAGE = 3;
    /** Manager row orders: stand in the line-up, hold still, or follow again. */
    public static final int LINE_UP = 4;
    public static final int STAY = 5;
    public static final int FOLLOW = 6;
    public static final int STORE_RESOURCES = 7;
    /** Teleport the player to the companion. */
    public static final int TP_TO_COMPANION = 8;

    public static final CustomPayload.Id<CompanionActionPayload> ID =
            new CustomPayload.Id<>(Identifier.of(CompanionMod.MOD_ID, "action"));
    public static final PacketCodec<PacketByteBuf, CompanionActionPayload> CODEC =
            PacketCodec.tuple(PacketCodecs.VAR_INT, CompanionActionPayload::entityId,
                    PacketCodecs.VAR_INT, CompanionActionPayload::action,
                    CompanionActionPayload::new);

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
