package com.example.companion.entity.goal;

import com.example.companion.entity.CompanionEntity;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

/**
 * Finds open water, walks to the bank, crafts or takes a fishing rod, then casts
 * a small floating bobber and reels a catch into the companion inventory.
 */
public final class CompanionFishGoal extends Goal {
    private static final int SEARCH_RADIUS = 20;
    private static final int SEARCH_DEPTH = 5;
    private static final double STAND_RANGE = 2.2;

    private final CompanionEntity companion;
    private final Map<BlockPos, Long> skipUntil = new HashMap<>();

    @Nullable
    private Spot spot;
    @Nullable
    private ItemEntity bobber;
    private Vec3d bobberPos = Vec3d.ZERO;

    private int scanCooldown;
    private int rescanCooldown;
    private int repathCooldown;
    private int approachTicks;
    private int recastCooldown;
    private int biteTicks;
    private int bobTicks;
    private int messageCooldown;

    public CompanionFishGoal(CompanionEntity companion) {
        this.companion = companion;
        setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
    }

    @Override
    public boolean canStart() {
        if (companion.getWorld().isClient || !companion.getWorkMode().isFishing()
                || companion.hasTask() || companion.getHazardCooldown() > 0
                || companion.getTarget() != null) {
            return false;
        }
        PlayerEntity owner = companion.getOwner();
        if (owner == null || !owner.isAlive() || !companion.ownerIsNearby()) {
            return false;
        }
        if (scanCooldown > 0) {
            scanCooldown--;
            return false;
        }
        scanCooldown = 20;
        spot = findSpot();
        if (spot == null) {
            return false;
        }
        approachTicks = 0;
        return true;
    }

    @Override
    public boolean shouldContinue() {
        if (!companion.getWorkMode().isFishing() || spot == null) {
            return false;
        }
        PlayerEntity owner = companion.getOwner();
        if (owner == null || !owner.isAlive()
                || companion.squaredDistanceTo(owner) > 48.0 * 48.0) {
            return false;
        }
        return isFishableWater(companion.getWorld(), spot.water);
    }

    @Override
    public void start() {
        approachTicks = 0;
        recastCooldown = 0;
        messageCooldown = 0;
        companion.setSwimming(false);
    }

    @Override
    public void tick() {
        if (bobber != null) {
            tickBobber();
            return;
        }
        if (recastCooldown > 0) {
            recastCooldown--;
            return;
        }
        if (messageCooldown > 0) {
            messageCooldown--;
        }
        if (spot == null) {
            if (rescanCooldown > 0) {
                rescanCooldown--;
                return;
            }
            rescanCooldown = 20;
            spot = findSpot();
            if (spot == null) {
                return;
            }
        }
        if (companion.squaredDistanceTo(spot.stand) > STAND_RANGE * STAND_RANGE) {
            walkToBank();
            return;
        }
        companion.getNavigation().stop();
        companion.getLookControl().lookAt(spot.water.getX() + 0.5, spot.water.getY() + 0.7,
                spot.water.getZ() + 0.5, 30.0F, 30.0F);
        if (!companion.ensureFishingRod()) {
            notifyMissingRod();
            return;
        }
        cast();
    }

    private void walkToBank() {
        if (spot == null) {
            return;
        }
        if (++approachTicks > 260) {
            skipUntil.put(spot.water, companion.getWorld().getTime() + 400);
            spot = null;
            approachTicks = 0;
            companion.getNavigation().stop();
            return;
        }
        if (--repathCooldown <= 0) {
            repathCooldown = 10;
            companion.getNavigation().startMovingTo(spot.stand.x, spot.stand.y, spot.stand.z, 1.15);
        }
    }

    private void cast() {
        if (spot == null || !(companion.getWorld() instanceof ServerWorld world)) {
            return;
        }
        Vec3d point = new Vec3d(spot.water.getX() + 0.5, spot.water.getY() + 0.82,
                spot.water.getZ() + 0.5);
        ItemEntity floatEntity = new ItemEntity(world, point.x, point.y, point.z,
                new ItemStack(Items.RED_WOOL));
        floatEntity.setNoGravity(true);
        floatEntity.setPickupDelayInfinite();
        floatEntity.setNeverDespawn();
        floatEntity.setInvulnerable(true);
        floatEntity.setSilent(true);
        world.spawnEntity(floatEntity);
        bobber = floatEntity;
        companion.setActiveBobber(floatEntity);
        bobberPos = point;
        bobTicks = 0;
        biteTicks = 100 + companion.getRandom().nextInt(160);
        world.playSound(null, companion.getX(), companion.getY(), companion.getZ(),
                SoundEvents.ENTITY_FISHING_BOBBER_THROW, SoundCategory.PLAYERS, 0.7F,
                0.9F + companion.getRandom().nextFloat() * 0.2F);
        companion.swingHand(Hand.MAIN_HAND);
    }

    private void tickBobber() {
        if (bobber == null || !(companion.getWorld() instanceof ServerWorld world)) {
            return;
        }
        if (!bobber.isAlive() || bobber.isRemoved()) {
            bobber = null;
            recastCooldown = 30;
            return;
        }
        bobTicks++;
        double bob = Math.sin(bobTicks * 0.22) * 0.06;
        bobber.setPosition(bobberPos.x, bobberPos.y + bob, bobberPos.z);
        bobber.setVelocity(Vec3d.ZERO);
        if (bobTicks % 10 == 0) {
            world.spawnParticles(ParticleTypes.FISHING, bobberPos.x, bobberPos.y,
                    bobberPos.z, 1, 0.08, 0.01, 0.08, 0.0);
        }
        if (--biteTicks > 0) {
            return;
        }
        companion.catchFish();
        world.playSound(null, bobberPos.x, bobberPos.y, bobberPos.z,
                SoundEvents.ENTITY_FISHING_BOBBER_SPLASH, SoundCategory.PLAYERS, 1.0F,
                1.0F + companion.getRandom().nextFloat() * 0.2F);
        world.spawnParticles(ParticleTypes.SPLASH, bobberPos.x, bobberPos.y, bobberPos.z,
                14, 0.25, 0.1, 0.25, 0.05);
        removeBobber();
        recastCooldown = 30 + companion.getRandom().nextInt(40);
    }

    private void notifyMissingRod() {
        companion.equipment().requestRod();
        com.example.companion.entity.CompanionDialogue.askEquipment(companion);
    }

    private void removeBobber() {
        if (bobber != null) {
            bobber.discard();
            bobber = null;
        }
        companion.setActiveBobber(null);
    }

    @Override
    public void stop() {
        removeBobber();
        companion.getNavigation().stop();
        spot = null;
        approachTicks = 0;
        recastCooldown = 0;
    }

    @Nullable
    private Spot findSpot() {
        if (!(companion.getWorld() instanceof ServerWorld world)) {
            return null;
        }
        BlockPos origin = companion.getBlockPos();
        long now = world.getTime();
        BlockPos.Mutable cursor = new BlockPos.Mutable();
        Spot best = null;
        double bestScore = Double.MAX_VALUE;
        for (int dx = -SEARCH_RADIUS; dx <= SEARCH_RADIUS; dx++) {
            for (int dz = -SEARCH_RADIUS; dz <= SEARCH_RADIUS; dz++) {
                if (dx * dx + dz * dz > SEARCH_RADIUS * SEARCH_RADIUS) {
                    continue;
                }
                for (int dy = -SEARCH_DEPTH; dy <= 2; dy++) {
                    cursor.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
                    Long skip = skipUntil.get(cursor);
                    if (skip != null && skip > now) {
                        continue;
                    }
                    if (!companion.withinWorkArea(cursor) || !isFishableWater(world, cursor)
                            || !hasAdjacentDryGround(world, cursor)) {
                        continue;
                    }
                    Vec3d stand = findStand(world, cursor);
                    if (stand == null) {
                        continue;
                    }
                    double score = companion.squaredDistanceTo(stand);
                    if (score < bestScore) {
                        bestScore = score;
                        best = new Spot(cursor.toImmutable(), stand);
                    }
                }
            }
        }
        return best;
    }

    @Nullable
    private Vec3d findStand(ServerWorld world, BlockPos water) {
        Vec3d best = null;
        double bestScore = Double.MAX_VALUE;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                if (dx * dx + dz * dz > 5) {
                    continue;
                }
                for (int dy = -1; dy <= 2; dy++) {
                    BlockPos stand = water.add(dx, dy, dz);
                    BlockState floor = world.getBlockState(stand.down());
                    if (floor.isAir() || !floor.getFluidState().isEmpty()) {
                        continue;
                    }
                    if (!companion.withinWorkArea(stand) || !companion.canStandAt(world, stand)) {
                        continue;
                    }
                    Vec3d center = Vec3d.ofBottomCenter(stand);
                    // Prefer the closest bank tile, then the shortest walk.
                    double score = companion.squaredDistanceTo(center)
                            + 4.0 * (dx * dx + dz * dz);
                    if (score < bestScore) {
                        bestScore = score;
                        best = center;
                    }
                }
            }
        }
        return best;
    }

    private static boolean hasAdjacentDryGround(ServerWorld world, BlockPos water) {
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (Math.abs(dx) <= 1 || Math.abs(dz) <= 1) {
                    BlockState neighbor = world.getBlockState(water.add(dx, 0, dz));
                    if (!neighbor.isAir() && neighbor.getFluidState().isEmpty()) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean isFishableWater(net.minecraft.world.World world, BlockPos pos) {
        BlockState state = world.getBlockState(pos);
        if (!state.isOf(Blocks.WATER) || !state.getFluidState().isIn(FluidTags.WATER)) {
            return false;
        }
        return world.getBlockState(pos.up()).isAir()
                && world.getBlockState(pos.up(2)).isAir()
                && !CompanionEntity.hasLavaNeighbor(world, pos);
    }

    private record Spot(BlockPos water, Vec3d stand) {
    }
}
