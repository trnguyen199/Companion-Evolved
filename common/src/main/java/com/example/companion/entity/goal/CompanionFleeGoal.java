package com.example.companion.entity.goal;

import com.example.companion.entity.CompanionEntity;
import net.minecraft.block.BlockState;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.EnumSet;

/**
 * A wounded companion breaks off the fight: it sprints away from the threat,
 * eats to recover health once it is clear, then rejoins the battle.
 */
public final class CompanionFleeGoal extends Goal {
    private static final double START_HEALTH_RATIO = 0.4;
    private static final double RECOVERED_HEALTH_RATIO = 0.7;
    private static final double SAFE_DISTANCE = 14.0;
    private static final int CHECK_INTERVAL = 8;
    private static final int EAT_INTERVAL = 30;
    private static final int STUCK_CHECKS = 20;
    private static final int MAX_TICKS = 600;

    private enum Phase {
        RUNNING,
        HEALING
    }

    private final CompanionEntity companion;
    private Phase phase = Phase.RUNNING;
    private int ticks;
    private int repathCooldown;
    private int eatCooldown;
    private int stuckChecks;
    private boolean jumpedClear;
    private Vec3d lastPosition = Vec3d.ZERO;

    public CompanionFleeGoal(CompanionEntity companion) {
        this.companion = companion;
        setControls(EnumSet.of(Goal.Control.MOVE));
    }

    @Override
    public boolean canStart() {
        if (companion.getWorld().isClient || companion.isSleeping()
                || companion.isPvpEnabled()) {
            return false;
        }
        if (companion.getHealth() > companion.getMaxHealth() * START_HEALTH_RATIO) {
            return false;
        }
        return threat() != null;
    }

    @Override
    public boolean shouldContinue() {
        if (ticks > MAX_TICKS) {
            return false;
        }
        // If safe and unable to heal (no food and too hungry to regen), don't freeze forever.
        if (phase == Phase.HEALING && !companion.hasFood() && companion.getHunger() < 18) {
            LivingEntity danger = threat();
            if (danger == null || companion.squaredDistanceTo(danger) >= SAFE_DISTANCE * SAFE_DISTANCE) {
                return false;
            }
        }
        return companion.getHealth() < companion.getMaxHealth() * RECOVERED_HEALTH_RATIO;
    }

    @Override
    public void start() {
        ticks = 0;
        repathCooldown = 0;
        eatCooldown = 0;
        stuckChecks = 0;
        jumpedClear = false;
        phase = Phase.RUNNING;
        lastPosition = companion.getPos();
        companion.getNavigation().stop();
        companion.setEating(false);
        companion.setFleeing(true);
        companion.announceFleeing();
    }

    @Override
    public void tick() {
        ticks++;
        LivingEntity threat = threat();
        if (phase == Phase.RUNNING) {
            tickRunning(threat);
        } else {
            tickHealing(threat);
        }
    }

    /** Runs away until the threat is far enough behind, then starts eating. */
    private void tickRunning(LivingEntity threat) {
        if (threat == null
                || companion.squaredDistanceTo(threat) >= SAFE_DISTANCE * SAFE_DISTANCE) {
            phase = Phase.HEALING;
            eatCooldown = 0;
            companion.getNavigation().stop();
            companion.setEating(companion.hasFood());
            return;
        }
        if (--repathCooldown <= 0) {
            repathCooldown = CHECK_INTERVAL;
            moveToSafety(threat);
        }
        if (++stuckChecks >= STUCK_CHECKS) {
            stuckChecks = 0;
            boolean stuck = lastPosition.squaredDistanceTo(companion.getPos()) < 1.0;
            lastPosition = companion.getPos();
            if (stuck && !jumpedClear) {
                // Pathfinding gave up (cornered or boxed in): jump clear in the
                // escape direction, exactly like a player trying to break away.
                companion.jumpToward(awayFrom(threat));
                jumpedClear = true;
            }
        }
    }

    private void moveToSafety(LivingEntity threat) {
        Vec3d spot = findRetreatSpot(threat);
        if (spot != null) {
            companion.getNavigation().startMovingTo(spot.x, spot.y, spot.z, 1.45);
            return;
        }
        Vec3d away = awayFrom(threat).multiply(10.0);
        companion.getNavigation().startMovingTo(companion.getX() + away.x,
                companion.getY(), companion.getZ() + away.z, 1.45);
    }

    /** Chews food until healthy again; a threat stepping closer restarts the run. */
    private void tickHealing(LivingEntity threat) {
        companion.getNavigation().stop();
        boolean hasFood = companion.hasFood();
        companion.setEating(hasFood);
        if (threat != null && companion.squaredDistanceTo(threat) < 7.0 * 7.0) {
            phase = Phase.RUNNING;
            repathCooldown = 0;
            stuckChecks = 0;
            companion.setEating(false);
            return;
        }
        if (hasFood) {
            if (--eatCooldown <= 0) {
                eatCooldown = EAT_INTERVAL;
                companion.eatBestFood(true);
            }
            if (ticks % 6 == 0) {
                companion.getWorld().playSound(null, companion.getX(), companion.getY(),
                        companion.getZ(), SoundEvents.ENTITY_GENERIC_EAT, SoundCategory.NEUTRAL,
                        0.5F, 0.9F + companion.getRandom().nextFloat() * 0.2F);
            }
        }
    }

    @Override
    public void stop() {
        companion.setFleeing(false);
        companion.setEating(false);
        companion.getNavigation().stop();
        // The current target is kept, so the melee goal resumes where it left off.
    }

    /** Closest living danger: the current target, another nearby monster, or null. */
    private LivingEntity threat() {
        LivingEntity target = companion.getTarget();
        HostileEntity nearest = companion.nearestHostile(16.0);
        if (target != null && target.isAlive()
                && companion.squaredDistanceTo(target) < 24.0 * 24.0) {
            if (nearest == null
                    || companion.squaredDistanceTo(target) <= companion.squaredDistanceTo(nearest)) {
                return target;
            }
        }
        return nearest;
    }

    /**
     * Picks a standable spot about a dozen blocks away from the threat, fanning
     * the search around the straight-away direction so a wall does not trap it.
     */
    private Vec3d findRetreatSpot(LivingEntity threat) {
        if (!(companion.getWorld() instanceof ServerWorld world)) {
            return null;
        }
        Vec3d away = awayFrom(threat);
        Vec3d best = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (int step = -3; step <= 3; step++) {
            double angle = Math.toRadians(step * 22.5);
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            Vec3d direction = new Vec3d(away.x * cos - away.z * sin, 0.0,
                    away.x * sin + away.z * cos);
            for (double distance : new double[] {14.0, 18.0}) {
                BlockPos base = BlockPos.ofFloored(companion.getX() + direction.x * distance,
                        companion.getY(), companion.getZ() + direction.z * distance);
                BlockPos stand = findStandingSpot(world, base);
                if (stand == null) {
                    continue;
                }
                double threatDistance = Math.sqrt(stand.getSquaredDistance(threat.getBlockPos()));
                if (threatDistance < 10.0) {
                    continue;
                }
                double score = threatDistance
                        - stand.getManhattanDistance(companion.getBlockPos()) * 0.2;
                // Prefer retreating toward owner or home when that is also safely away from the threat.
                var owner = companion.getOwner();
                BlockPos safetyAnchor = owner != null && owner.isAlive()
                        ? owner.getBlockPos() : companion.getHomePos();
                if (safetyAnchor != null
                        && safetyAnchor.getSquaredDistance(threat.getBlockPos()) > 10.0 * 10.0) {
                    score -= Math.sqrt(stand.getSquaredDistance(safetyAnchor)) * 0.12;
                }
                if (score > bestScore) {
                    bestScore = score;
                    best = Vec3d.ofBottomCenter(stand);
                }
            }
        }
        return best;
    }

    private Vec3d awayFrom(LivingEntity threat) {
        Vec3d away = companion.getPos().subtract(threat.getPos());
        away = new Vec3d(away.x, 0.0, away.z);
        if (away.lengthSquared() < 1.0E-4) {
            return new Vec3d(1.0, 0.0, 0.0);
        }
        return away.normalize();
    }

    /** Finds a two-block-tall standing space with solid ground near the column. */
    private static BlockPos findStandingSpot(ServerWorld world, BlockPos base) {
        for (int dy = 3; dy >= -4; dy--) {
            BlockPos pos = base.up(dy);
            if (!world.getBlockState(pos).isAir()
                    || !world.getBlockState(pos.up()).isAir()) {
                continue;
            }
            BlockPos below = pos.down();
            BlockState support = world.getBlockState(below);
            if (!support.isSolidBlock(world, below)) {
                continue;
            }
            if (hasLavaNear(world, pos)) {
                continue;
            }
            return pos;
        }
        return null;
    }

    private static boolean hasLavaNear(ServerWorld world, BlockPos pos) {
        for (BlockPos neighbour : new BlockPos[] {pos, pos.down(), pos.up(),
                pos.north(), pos.south(), pos.east(), pos.west()}) {
            if (!world.getFluidState(neighbour).isEmpty()
                    && world.getFluidState(neighbour).isIn(net.minecraft.registry.tag.FluidTags.LAVA)) {
                return true;
            }
        }
        return false;
    }
}
