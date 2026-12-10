package com.example.companion;

import com.example.companion.item.CompanionSpawnEggItem;
import net.minecraft.item.Item;
import net.minecraft.util.Identifier;

public final class ModItems {
    public static final Identifier COMPANION_SPAWN_EGG_ID =
            Identifier.of(CompanionMod.MOD_ID, "companion_spawn_egg");
    public static final Item COMPANION_SPAWN_EGG =
            new CompanionSpawnEggItem(new Item.Settings());

    private ModItems() {
    }
}
