package com.example.companion.item;

import com.example.companion.ModEntities;
import com.example.companion.entity.CompanionEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.item.SpawnEggItem;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.math.Box;

/** Spawn egg that immediately adopts the player who placed it. */
public final class CompanionSpawnEggItem extends SpawnEggItem {
    public CompanionSpawnEggItem(Settings settings) {
        super(ModEntities.COMPANION, 0x2E7D32, 0xFFC107, settings);
    }

    @Override
    public ActionResult useOnBlock(ItemUsageContext context) {
        ActionResult result = super.useOnBlock(context);
        PlayerEntity player = context.getPlayer();
        if (!result.isAccepted() || player == null
                || !(context.getWorld() instanceof ServerWorld serverWorld)) {
            return result;
        }
        Box area = new Box(context.getBlockPos()).expand(3.0);
        CompanionEntity nearest = null;
        double best = Double.MAX_VALUE;
        for (CompanionEntity candidate : serverWorld.getEntitiesByClass(CompanionEntity.class, area,
                entity -> entity.getOwnerUuid() == null)) {
            double distance = candidate.squaredDistanceTo(context.getHitPos());
            if (distance < best) {
                best = distance;
                nearest = candidate;
            }
        }
        if (nearest != null) {
            nearest.setOwner(player);
            nearest.setPersistent();
            player.sendMessage(Text.translatable("message.companion.adopted",
                    nearest.getCompanionName()), true);
        }
        return result;
    }
}
