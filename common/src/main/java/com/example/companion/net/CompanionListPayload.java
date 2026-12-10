package com.example.companion.net;

import com.example.companion.CompanionMod;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;

/** Server snapshot of every owned companion, shown in the C-key manager. */
public record CompanionListPayload(List<Entry> entries) implements CustomPayload {
    public static final int MAX_ENTRIES = 64;

    /** One row: identity, current orders and vitals. */
    public record Entry(int id, String name, int state, int mode, int task, float health,
                        float maxHealth, int hunger, int language, int distance) {
    }

    public static final CustomPayload.Id<CompanionListPayload> ID =
            new CustomPayload.Id<>(Identifier.of(CompanionMod.MOD_ID, "manager_list"));

    public static final PacketCodec<PacketByteBuf, Entry> ENTRY_CODEC = new PacketCodec<>() {
        @Override
        public Entry decode(PacketByteBuf buf) {
            return new Entry(buf.readVarInt(), buf.readString(32), buf.readVarInt(),
                    buf.readVarInt(), buf.readVarInt(), buf.readFloat(), buf.readFloat(),
                    buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
        }

        @Override
        public void encode(PacketByteBuf buf, Entry entry) {
            buf.writeVarInt(entry.id());
            buf.writeString(entry.name(), 32);
            buf.writeVarInt(entry.state());
            buf.writeVarInt(entry.mode());
            buf.writeVarInt(entry.task());
            buf.writeFloat(entry.health());
            buf.writeFloat(entry.maxHealth());
            buf.writeVarInt(entry.hunger());
            buf.writeVarInt(entry.language());
            buf.writeVarInt(entry.distance());
        }
    };

    public static final PacketCodec<PacketByteBuf, CompanionListPayload> CODEC =
            new PacketCodec<>() {
                @Override
                public CompanionListPayload decode(PacketByteBuf buf) {
                    int count = Math.min(buf.readVarInt(), MAX_ENTRIES);
                    List<Entry> entries = new ArrayList<>(count);
                    for (int index = 0; index < count; index++) {
                        entries.add(ENTRY_CODEC.decode(buf));
                    }
                    return new CompanionListPayload(List.copyOf(entries));
                }

                @Override
                public void encode(PacketByteBuf buf, CompanionListPayload payload) {
                    List<Entry> entries = payload.entries();
                    buf.writeVarInt(entries.size());
                    for (Entry entry : entries) {
                        ENTRY_CODEC.encode(buf, entry);
                    }
                }
            };

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
