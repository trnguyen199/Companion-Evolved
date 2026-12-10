package com.example.companion.entity;

import net.minecraft.item.Item;
import net.minecraft.util.math.BlockPos;
import org.jetbrains.annotations.Nullable;

/**
 * A question the companion is waiting to have answered in chat.
 * The answer arrives through /companion answer &lt;id&gt; &lt;option&gt;, which is
 * what the clickable chat buttons run.
 */
public final class CompanionRequest {
    public enum Kind {
        /** Ask how to obtain the missing shelter blocks. */
        SHELTER_MATERIALS,
        /** Ask permission to borrow items from a chest. */
        CHEST_BORROW,
        EQUIPMENT_MATERIALS,
        /** Ask owner if they have food before hunting/foraging after 10s. */
        FOOD_SUPPLY
    }

    private final int id;
    private final Kind kind;
    private final long createdAt;
    private final int amount;
    @Nullable
    private final Item item;
    @Nullable
    private final BlockPos chest;

    public CompanionRequest(int id, Kind kind, long createdAt, int amount,
                            @Nullable Item item, @Nullable BlockPos chest) {
        this.id = id;
        this.kind = kind;
        this.createdAt = createdAt;
        this.amount = amount;
        this.item = item;
        this.chest = chest;
    }

    public int id() {
        return id;
    }

    public Kind kind() {
        return kind;
    }

    public long createdAt() {
        return createdAt;
    }

    public int amount() {
        return amount;
    }

    @Nullable
    public Item item() {
        return item;
    }

    @Nullable
    public BlockPos chest() {
        return chest;
    }

    public boolean isExpired(long now) {
        if (kind == Kind.FOOD_SUPPLY) {
            return now - createdAt > 200L;
        }
        return now - createdAt > 20L * 60L * 2L;
    }
}
