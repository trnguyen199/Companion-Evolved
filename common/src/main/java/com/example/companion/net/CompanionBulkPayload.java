package com.example.companion.net;

import com.example.companion.CompanionMod;
import com.example.companion.entity.CompanionGroupOrders;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/** One group order applied to every companion the player owns. */
public record CompanionBulkPayload(int action) implements CustomPayload {
    public static final int FOLLOW = CompanionGroupOrders.FOLLOW;
    public static final int STAY = CompanionGroupOrders.STAY;
    public static final int FIGHT = CompanionGroupOrders.FIGHT;
    public static final int PASSIVE = CompanionGroupOrders.PASSIVE;
    public static final int LINE = CompanionGroupOrders.LINE;
    public static final int SPREAD = CompanionGroupOrders.SPREAD;
    public static final int RECALL = CompanionGroupOrders.RECALL;
    public static final int STORE_RESOURCES = CompanionGroupOrders.STORE_RESOURCES;

    public static final CustomPayload.Id<CompanionBulkPayload> ID =
            new CustomPayload.Id<>(Identifier.of(CompanionMod.MOD_ID, "bulk_order"));
    public static final PacketCodec<PacketByteBuf, CompanionBulkPayload> CODEC =
            PacketCodec.tuple(PacketCodecs.VAR_INT, CompanionBulkPayload::action,
                    CompanionBulkPayload::new);

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
