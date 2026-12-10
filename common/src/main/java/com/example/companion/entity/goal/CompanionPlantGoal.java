package com.example.companion.entity.goal;

import com.example.companion.entity.CompanionEntity;
import com.example.companion.entity.CompanionMode;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

/** In FARM mode the companion fills empty farmland with seeds from its inventory. */
public final class CompanionPlantGoal extends Goal {
    private static final int SEARCH_RADIUS = 16;
    private static final int SEARCH_HEIGHT = 6;

    private final CompanionEntity companion;
    private final Map<BlockPos, Long> skipUntil = new HashMap<>();
    private BlockPos target;
    private int scanCooldown;
    private int repathCooldown;
    private int approachTicks;

    public CompanionPlantGoal(CompanionEntity companion) {
        this.companion = companion;
        setControls(EnumSet.of(Goal.Control.MOVE));
    }

    @Override
    public boolean canStart() {
        if (companion.getWorkMode() != CompanionMode.FARM || !companion.hasAnySeed()
                || companion.hasTask() || !companion.ownerIsNearby()
                || companion.getHazardCooldown() > 0) {
            return false;
        }
        if (scanCooldown > 0) {
            scanCooldown--;
            return false;
        }
        scanCooldown = 20;
        target = findFarmland();
        if (target == null) {
            return false;
        }
        approachTicks = 0;
        return true;
    }

    @Override
    public boolean shouldContinue() {
        if (target == null || companion.getWorkMode() != CompanionMode.FARM
                || !companion.hasAnySeed()) {
            return false;
        }
        BlockState ground = companion.getWorld().getBlockState(target);
        return ground.isOf(Blocks.FARMLAND)
                && companion.getWorld().getBlockState(target.up()).isAir()
                && companion.squaredDistanceTo(Vec3d.ofCenter(target)) < 24.0 * 24.0;
    }

    @Override
    public void tick() {
        if (target == null) {
            return;
        }
        double distanceSquared = companion.squaredDistanceTo(Vec3d.ofCenter(target));
        if (distanceSquared <= 9.0) {
            companion.getNavigation().stop();
            companion.plantCrop(target);
            target = null;
            scanCooldown = 10;
            return;
        }
        if (++approachTicks > 260) {
            skipUntil.put(target, companion.getWorld().getTime() + 220);
            target = null;
            return;
        }
        if (--repathCooldown <= 0) {
            repathCooldown = 10;
            companion.getNavigation().startMovingTo(target.getX() + 0.5, target.getY() + 1.0,
                    target.getZ() + 0.5, 1.15);
        }
    }

    @Override
    public void stop() {
        companion.getNavigation().stop();
        target = null;
    }

    private BlockPos findFarmland() {
        BlockPos origin = companion.getBlockPos();
        long now = companion.getWorld().getTime();
        BlockPos.Mutable cursor = new BlockPos.Mutable();
        BlockPos best = null;
        double bestDistance = (double) SEARCH_RADIUS * SEARCH_RADIUS;
        for (int dx = -SEARCH_RADIUS; dx <= SEARCH_RADIUS; dx++) {
            for (int dz = -SEARCH_RADIUS; dz <= SEARCH_RADIUS; dz++) {
                if (dx * dx + dz * dz > SEARCH_RADIUS * SEARCH_RADIUS) {
                    continue;
                }
                for (int dy = -SEARCH_HEIGHT; dy <= SEARCH_HEIGHT; dy++) {
                    cursor.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
                    Long skip = skipUntil.get(cursor);
                    if (skip != null && skip > now) {
                        continue;
                    }
                    if (!companion.getWorld().getBlockState(cursor).isOf(Blocks.FARMLAND)
                            || !companion.getWorld().getBlockState(cursor.up()).isAir()
                            || CompanionEntity.hasLavaNeighbor(companion.getWorld(), cursor.up())) {
                        continue;
                    }
                    double distance = companion.squaredDistanceTo(Vec3d.ofCenter(cursor));
                    if (distance < bestDistance) {
                        bestDistance = distance;
                        best = cursor.toImmutable();
                    }
                }
            }
        }
        return best;
    }
}
