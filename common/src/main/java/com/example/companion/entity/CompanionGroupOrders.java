package com.example.companion.entity;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.network.packet.s2c.play.PositionFlag;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Group orders for every companion the player owns: bulk modes, a neat line-up
 * and a spread-out ring, all placed on safe ground and facing the owner.
 */
public final class CompanionGroupOrders {
    public static final int FOLLOW = 0;
    public static final int STAY = 1;
    public static final int FIGHT = 2;
    public static final int PASSIVE = 3;
    public static final int LINE = 4;
    public static final int SPREAD = 5;
    public static final int RECALL = 6;
    public static final int STORE_RESOURCES = 7;
    public static final int COLUMNS = 5;

    /** Same reach as the single-companion order panel. */
    public static final double MAX_DISTANCE = 512.0;
    /** Upper bound on companions returned by {@link #owned}; also caps the GUI list. */
    public static final int MAX_LISTED = 32;

    private static final double LINE_DISTANCE = 3.0;
    private static final double LINE_SPACING = 1.8;
    private static final double ROW_SPACING = 2.0;
    private static final double RING_RADIUS = 4.5;

    /** Alive companions whose owner is {@code owner}, nearest first. */
    public static List<CompanionEntity> owned(ServerWorld world, PlayerEntity owner) {
        // Query around the owner's position rather than their collision box: a
        // freshly spawned player may not have had its box recalculated yet,
        // which would make the roster come back empty.
        Box search = Box.of(owner.getPos(), MAX_DISTANCE * 2.0, MAX_DISTANCE * 2.0,
                MAX_DISTANCE * 2.0);
        return world.getEntitiesByClass(CompanionEntity.class, search,
                        companion -> companion.isAlive() && !companion.isRemoved()
                                && companion.isOwner(owner)
                                && companion.squaredDistanceTo(owner)
                                <= MAX_DISTANCE * MAX_DISTANCE)
                .stream()
                .sorted(Comparator.comparingDouble(companion -> companion.squaredDistanceTo(owner)))
                .limit(MAX_LISTED)
                .toList();
    }

    /** Applies a group order to every owned companion and returns how many were reached. */
    public static int applyBulk(ServerWorld world, PlayerEntity owner, int action) {
        List<CompanionEntity> companions = owned(world, owner);
        if (companions.isEmpty()) {
            return 0;
        }
        switch (action) {
            case FOLLOW -> companions.forEach(companion -> companion.setMode(CompanionMode.FOLLOW));
            case STAY -> companions.forEach(companion -> companion.setMode(CompanionMode.STAY));
            case FIGHT -> companions.forEach(companion -> companion.setMode(CompanionMode.FIGHT));
            case PASSIVE -> companions.forEach(companion -> companion.setMode(CompanionMode.PASSIVE));
            case LINE -> lineUp(world, companions, owner);
            case SPREAD -> spread(world, companions, owner);
            case RECALL -> companions.forEach(companion -> {
                companion.setMode(CompanionMode.FOLLOW);
                companion.teleportNearOwner();
            });
            case STORE_RESOURCES -> {
                int ordered = 0;
                for (CompanionEntity companion : companions) {
                    if (companion.storage().orderDeposit(owner)) { ordered++; }
                }
                return ordered;
            }
            default -> {
                return 0;
            }
        }
        return companions.size();
    }

    /** Places companions in a single horizontal row in front of the owner, facing them. */
    public static void lineUp(ServerWorld world, List<CompanionEntity> companions,
                              PlayerEntity owner) {
        if (companions.isEmpty()) {
            return;
        }
        double yaw = Math.toRadians(owner.getYaw());
        double forwardX = -Math.sin(yaw);
        double forwardZ = Math.cos(yaw);
        double rightX = -Math.cos(yaw);
        double rightZ = -Math.sin(yaw);
        double centerX = owner.getX() + forwardX * LINE_DISTANCE;
        double centerZ = owner.getZ() + forwardZ * LINE_DISTANCE;
        int size = companions.size();
        // Move the whole row past a hole rather than recalling one unsafe slot
        // beside the owner and breaking the row (for example after mining).
        for (int shift = 0; shift <= 8; shift++) {
            boolean safe = true;
            for (int index = 0; index < size; index++) {
                double offset = (index - (size - 1) / 2.0) * LINE_SPACING;
                BlockPos spot = safeSpot(world, centerX + rightX * offset + forwardX * shift,
                        centerZ + rightZ * offset + forwardZ * shift, owner.getBlockY());
                if (spot == null || spot.getY() != owner.getBlockY()) {
                    safe = false;
                    break;
                }
            }
            if (safe) {
                centerX += forwardX * shift;
                centerZ += forwardZ * shift;
                break;
            }
        }
        for (int index = 0; index < size; index++) {
            double offset = (index - (size - 1) / 2.0) * LINE_SPACING;
            double x = centerX + rightX * offset;
            double z = centerZ + rightZ * offset;
            placeAndHold(world, companions.get(index), owner, x, z);
        }
    }

    /** Spaces the companions evenly on a ring around the owner, facing them. */
    public static void spread(ServerWorld world, List<CompanionEntity> companions,
                              PlayerEntity owner) {
        int size = companions.size();
        if (size == 0) {
            return;
        }
        double start = Math.toRadians(owner.getYaw());
        for (int index = 0; index < size; index++) {
            double angle = start + Math.PI * 2.0 * index / size;
            // Start opposite the owner's facing so the first slot lands behind them,
            // keeping the view in front of the player clear.
            double x = owner.getX() - Math.cos(angle) * RING_RADIUS;
            double z = owner.getZ() - Math.sin(angle) * RING_RADIUS;
            placeAndHold(world, companions.get(index), owner, x, z);
        }
    }

    private static void placeAndHold(ServerWorld world, CompanionEntity companion,
                                     PlayerEntity owner, double x, double z) {
        companion.setMode(CompanionMode.STAY);
        BlockPos base = BlockPos.ofFloored(x, owner.getBlockY(), z);
        BlockPos target = isSafeStandingSpot(world, base) ? base
                : safeSpot(world, x, z, owner.getBlockY());
        if (target != null) {
            float yaw = yawTowards(x, z, owner);
            companion.getNavigation().stop();
            companion.teleport(world, x, target.getY(), z, Set.<PositionFlag>of(), yaw, 0.0F);
        } else {
            companion.teleportNearOwner();
        }
        companion.getNavigation().stop();
        companion.setVelocity(Vec3d.ZERO);
    }

    /** Finds the nearest standable column around the wanted spot, scanning down first. */
    private static BlockPos safeSpot(ServerWorld world, double x, double z, double anchorY) {
        BlockPos base = BlockPos.ofFloored(x, anchorY, z);
        for (int drop = 3; drop >= -5; drop--) {
            BlockPos candidate = base.up(drop);
            if (isSafeStandingSpot(world, candidate)) {
                return candidate;
            }
        }
        return null;
    }

    private static boolean isSafeStandingSpot(ServerWorld world, BlockPos pos) {
        BlockState feet = world.getBlockState(pos);
        BlockState head = world.getBlockState(pos.up());
        BlockState floor = world.getBlockState(pos.down());
        if (!feet.isAir() || !head.isAir()) {
            return false;
        }
        if (!floor.isSolidBlock(world, pos.down()) || !floor.getFluidState().isEmpty()) {
            return false;
        }
        return !isDangerous(feet) && !isDangerous(head) && !isDangerous(floor);
    }

    private static boolean isDangerous(BlockState state) {
        return state.isOf(Blocks.LAVA) || state.isOf(Blocks.FIRE)
                || state.isOf(Blocks.SOUL_FIRE) || state.isOf(Blocks.MAGMA_BLOCK);
    }

    private static float yawTowards(double x, double z, PlayerEntity owner) {
        Vec3d eye = owner.getEyePos();
        double dx = eye.x - x;
        double dz = eye.z - z;
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    private CompanionGroupOrders() {
    }
}
