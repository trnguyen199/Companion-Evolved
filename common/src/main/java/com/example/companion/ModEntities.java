package com.example.companion;

import com.example.companion.entity.CompanionEntity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.util.Identifier;

public final class ModEntities {
    public static final Identifier COMPANION_ID = Identifier.of(CompanionMod.MOD_ID, "companion");

    public static final EntityType<CompanionEntity> COMPANION = EntityType.Builder
            .create(CompanionEntity::new, SpawnGroup.CREATURE)
            .dimensions(0.6F, 1.8F)
            .eyeHeight(1.62F)
            .maxTrackingRange(10)
            .build(COMPANION_ID.toString());

    private ModEntities() {
    }
}
