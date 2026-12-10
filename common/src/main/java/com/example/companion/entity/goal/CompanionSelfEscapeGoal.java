package com.example.companion.entity.goal;

import com.example.companion.entity.CompanionEntity;
import com.example.companion.entity.CompanionMode;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.EnumSet;

/**
 * Gets the companion out of the two classic traps:
 *
 * <ul>
 *   <li><b>Holes.</b> Standing in a vertical pit with walls on every side, it
 *   first tries to climb a ready one-block step. If there is none it digs the
 *   head-height block that turns the wall into a step, or towers up by placing
 *   a block under its own feet when the pack has one.</li>
 *   <li><b>Water.</b> When it is stuck in deep water while its owner waits on
 *   land, it climbs onto a reachable bank. If the bank is too high it places a
 *   block beneath itself to rise out of the water, then steps onto the shore.</li>
 * </ul>
 *
 * Runs above the swim and follow goals so a trapped companion is never left
 * bobbing against a wall or staring at the rim of a pit.
 */
public final class CompanionSelfEscapeGoal extends Goal {
    private enum EscapeMode {
        PIT,
        WATER
    }

    private static final int ACTION_INTERVAL = 6;
    private static final int MAX_TICKS = 300;
    private static final int MAX_FAILURES = 24;
    private static final int RETRY_COOLDOWN = 80;
    /** After this many fruitless escape ticks, teleport to the rim instead. */
    private static final int TELEPORT_AFTER_TICKS = 280;
    private static final int AIRBORNE_GRACE = 20;
    private static final int WATER_SAMPLE_TICKS = 20;
    private static final int WATER_STUCK_TICKS = 40;
    private static final int LOW_AIR = 100;
    private static final double NEAR_BANK_DISTANCE = 8.0;

    private final CompanionEntity companion;
    private EscapeMode mode = EscapeMode.PIT;
    private int cooldown;
    private int actionCooldown;
    private int ticks;
    private int failures;
    private int airborneTicks;
    private int targetY;
    private int directionOffset;
    private boolean finished;

    private int waterSampleTimer;
    private int waterStuckTicks;
    private Vec3d lastWaterPos = Vec3d.ZERO;
    private boolean waterStuck;
    private Direction bankDirection;
    private BlockPos bankTarget;

    private int pitCheckCooldown;
    private boolean pitDetected;

    public CompanionSelfEscapeGoal(CompanionEntity companion) {
        this.companion = companion;
        setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
    }

    @Override
    public boolean shouldRunEveryTick() {
        return true;
    }

    @Override
    public boolean canStart() {
        if (companion.getWorld().isClient || companion.getTarget() != null
                || companion.isSleeping() || companion.isFleeing()) {
            return false;
        }
        if (cooldown > 0) {
            cooldown--;
            return false;
        }
        CompanionMode mode = companion.getWorkMode();
        if (!escapeAllowed(mode)) {
            resetWaterTracking();
            return false;
        }
        PlayerEntity owner = companion.getOwner();
        if (owner == null || !owner.isAlive()) {
            resetWaterTracking();
            return false;
        }
        // Pathfinding only matters for deciding whether a depression is a real
        // trap, so sample it every half second instead of every tick.
        if (--pitCheckCooldown <= 0) {
            pitCheckCooldown = 10;
            // An ordered mine tunnel is intentional. Escaping it would cancel
            // the timed break and send the miner back up after every step.
            pitDetected = (!mode.isMining() || !companion.ownerIsNearby())
                    && companion.isTrappedInPit() && cannotReachOwner(owner);
        }
        if (pitDetected) {
            this.mode = EscapeMode.PIT;
            return true;
        }
        if (detectWaterStuck(owner)) {
            this.mode = EscapeMode.WATER;
            return true;
        }
        return false;
    }

    /**
     * STAY also breaks out of a hole or out of deep water: standing still is
     * an order about walking, not permission to remain trapped.
     */
    private boolean escapeAllowed(CompanionMode mode) {
        return mode.follows() || mode.isWorkMode() || mode == CompanionMode.STAY;
    }

    /**
     * True when normal navigation cannot get the companion to its owner. A
     * companion standing next to a two-high ledge keeps its route and must not
     * treat every wall as a pit.
     */
    private boolean cannotReachOwner(PlayerEntity owner) {
        var path = companion.getNavigation().findPathTo(owner, 1);
        return path == null || !path.reachesTarget();
    }

    @Override
    public boolean shouldContinue() {
        if (finished || ticks > MAX_TICKS || companion.getTarget() != null
                || companion.isSleeping() || companion.isFleeing()) {
            return false;
        }
        CompanionMode mode = companion.getWorkMode();
        if (!escapeAllowed(mode)) {
            return false;
        }
        PlayerEntity owner = companion.getOwner();
        if (owner == null || !owner.isAlive()) {
            return false;
        }
        // A jump or bridge that is already in flight must be allowed to land;
        // cancelling it mid-air would drop the companion back where it started.
        if (companion.isPerformingPhysicalAction()) {
            return true;
        }
        if (this.mode == EscapeMode.WATER) {
            return waterEscapeNeeded(owner);
        }
        if (companion.isTouchingWater()) {
            return false;
        }
        if (companion.getBlockY() >= targetY) {
            return false;
        }
        if (!companion.isOnGround()) {
            if (++airborneTicks > AIRBORNE_GRACE) {
                return false;
            }
        } else {
            airborneTicks = 0;
        }
        return true;
    }

    @Override
    public void start() {
        ticks = 0;
        failures = 0;
        airborneTicks = 0;
        actionCooldown = ACTION_INTERVAL;
        directionOffset = 0;
        finished = false;
        pitDetected = false;
        pitCheckCooldown = 0;
        bankDirection = null;
        bankTarget = null;
        PlayerEntity owner = companion.getOwner();
        if (mode == EscapeMode.PIT) {
            targetY = companion.escapeTargetY();
        } else {
            lastWaterPos = companion.getPos();
            waterStuckTicks = 0;
            companion.setSwimming(true);
            if (owner != null) {
                bankDirection = bankDirection(owner);
                if (bankDirection != null) {
                    bankTarget = companion.bankLanding(bankDirection);
                }
            }
        }
        companion.getNavigation().stop();
    }

    @Override
    public void tick() {
        ticks++;
        PlayerEntity owner = companion.getOwner();
        if (owner == null) {
            finished = true;
            return;
        }
        if (mode == EscapeMode.WATER) {
            tickWaterEscape(owner);
        } else {
            tickPitEscape(owner);
        }
        // Stuck far longer than the dig/step/pillar routine can solve: lift the
        // companion out so it never stands frozen at the bottom of a pit.
        if (!finished && ticks >= TELEPORT_AFTER_TICKS && mode == EscapeMode.PIT
                && !companion.isPerformingPhysicalAction()) {
            teleportToRim(owner);
        }
    }

    @Override
    public void stop() {
        companion.resetMiningProgress();
        companion.getNavigation().stop();
        companion.setSwimming(false);
        // Re-check the ground from scratch before another escape can start.
        pitDetected = false;
        pitCheckCooldown = 0;
    }

    // ------------------------------------------------------------------
    // Pit escape
    // ------------------------------------------------------------------

    private void tickPitEscape(PlayerEntity owner) {
        if (companion.isPerformingPhysicalAction() || --actionCooldown > 0) {
            return;
        }
        Direction[] directions = orderedDirections(owner);

        // A ready step is free: just hop onto it.
        for (Direction direction : directions) {
            if (companion.canStepUpAhead(direction)) {
                if (companion.stepUpAhead(direction)) {
                    failures = 0;
                    actionCooldown = ACTION_INTERVAL;
                }
                return;
            }
        }

        // Otherwise dig the head-height block that turns the wall into a step.
        for (Direction direction : directions) {
            if (companion.stepBlockAhead(direction) == null) {
                continue;
            }
            lookAtStepBlock(direction);
            CompanionEntity.PathMineResult result = companion.mineStepBlock(direction);
            if (result == CompanionEntity.PathMineResult.MINING) {
                return;
            }
            if (result == CompanionEntity.PathMineResult.CLEARED) {
                failures = 0;
                actionCooldown = 1;
                return;
            }
            // No suitable tool for this material; try the next direction.
            directionOffset = (directionOffset + 1) % directions.length;
        }

        // Last resort: tower up by jumping and placing a block under the feet.
        if (companion.pillarStep()) {
            failures = 0;
            actionCooldown = ACTION_INTERVAL;
            return;
        }
        if (++failures >= MAX_FAILURES) {
            // No free step, no diggable wall and no block to place. End this
            // attempt and retry later; the companion must never be relocated by
            // an AI teleport just because the escape failed.
            finished = true;
            cooldown = RETRY_COOLDOWN;
        }
    }

    /**
     * Safety valve: when the escape routine has run too long without results
     * (roughly five seconds of stuck), lift the companion straight to the pit
     * rim it was trying to reach. Only ever used as a last resort — the goal
     * first exhausts stepping, digging and pillaring on its own.
     */
    private void teleportToRim(PlayerEntity owner) {
        if (!(companion.getWorld() instanceof net.minecraft.server.world.ServerWorld world)) {
            finished = true;
            return;
        }
        int rimY = companion.escapeTargetY();
        if (rimY == Integer.MAX_VALUE || rimY <= companion.getBlockY()) {
            // No reachable rim: fall back to standing next to the owner.
            companion.teleportNearOwner();
            finished = true;
            cooldown = RETRY_COOLDOWN;
            return;
        }
        // Find a safe standing column at or above the rim height.
        BlockPos base = companion.getBlockPos();
        for (Direction direction : Direction.Type.HORIZONTAL) {
            for (int distance = 1; distance <= 3; distance++) {
                BlockPos column = base.offset(direction, distance);
                for (int y = rimY; y <= rimY + 6; y++) {
                    BlockPos candidate = new BlockPos(column.getX(), y, column.getZ());
                    BlockPos floor = candidate.down();
                    if (!world.getBlockState(floor).isSolidBlock(world, floor)
                            || world.getBlockState(floor).getFluidState().isEmpty() == false
                            || !world.getBlockState(candidate).isAir()
                            || !world.getBlockState(candidate.up()).isAir()
                            || CompanionEntity.hasLavaNeighbor(world, candidate)) {
                        continue;
                    }
                    world.getChunk(candidate.getX() >> 4, candidate.getZ() >> 4);
                    companion.teleport(world, candidate.getX() + 0.5, candidate.getY(),
                            candidate.getZ() + 0.5, java.util.Set.<net.minecraft.network.packet.s2c.play.PositionFlag>of(),
                            companion.getYaw(), companion.getPitch());
                    companion.getNavigation().stop();
                    companion.resetMiningProgress();
                    finished = true;
                    cooldown = RETRY_COOLDOWN;
                    return;
                }
            }
        }
        // Rim columns were all blocked: bail out via the owner teleport.
        companion.teleportNearOwner();
        finished = true;
        cooldown = RETRY_COOLDOWN;
    }

    private void lookAtStepBlock(Direction direction) {
        BlockPos target = companion.stepBlockAhead(direction);
        if (target != null) {
            companion.getLookControl().lookAt(target.getX() + 0.5, target.getY() + 0.5,
                    target.getZ() + 0.5);
        }
    }

    // ------------------------------------------------------------------
    // Water escape
    // ------------------------------------------------------------------

    private void tickWaterEscape(PlayerEntity owner) {
        companion.setSwimming(true);
        int feet = companion.getBlockY();
        if (bankTarget != null && feet >= bankTarget.getY()) {
            finished = true;
            return;
        }
        if (companion.isPerformingPhysicalAction() || --actionCooldown > 0) {
            return;
        }

        if (bankTarget != null) {
            double hx = bankTarget.getX() + 0.5 - companion.getX();
            double hz = bankTarget.getZ() + 0.5 - companion.getZ();
            double horizontal = Math.sqrt(hx * hx + hz * hz);
            // Swim up to the shore first: a hop only carries about one and a
            // half blocks, and a pool usually leaves a water column in between.
            if (horizontal <= 1.75 && withinBankReach(feet)
                    && companion.hopOntoBank(bankTarget)) {
                failures = 0;
                actionCooldown = ACTION_INTERVAL;
                return;
            }
            // Too high: pillar out of the water, one block at a time (converting logs to planks if needed).
            if (horizontal <= 2.2 && companion.ensureBuildingBlocks(1)) {
                boolean raised = companion.isTouchingWater()
                        ? companion.pillarStepInWater() : companion.pillarStep();
                if (raised) {
                    failures = 0;
                    actionCooldown = 4;
                    return;
                }
            }
        } else if (bankDirection == null) {
            // Maybe the bank was out of reach from the depths; look again.
            bankDirection = bankDirection(owner);
            if (bankDirection != null) {
                bankTarget = companion.bankLanding(bankDirection);
            }
        }

        // Also check adjacent banks: jump onto a 1-block step, dig a blocking bank block, or pillar up from water.
        Direction[] directions = orderedDirections(owner);
        for (Direction direction : directions) {
            if (companion.canStepUpAhead(direction) && companion.stepUpAhead(direction)) {
                failures = 0;
                actionCooldown = ACTION_INTERVAL;
                return;
            }
        }
        if (companion.ensureBuildingBlocks(1)) {
            boolean raised = companion.isTouchingWater()
                    ? companion.pillarStepInWater() : companion.pillarStep();
            if (raised) {
                failures = 0;
                actionCooldown = 4;
                return;
            }
        }
        for (Direction direction : directions) {
            if (companion.stepBlockAhead(direction) != null) {
                lookAtStepBlock(direction);
                CompanionEntity.PathMineResult result = companion.mineStepBlock(direction);
                if (result == CompanionEntity.PathMineResult.MINING) {
                    return;
                }
                if (result == CompanionEntity.PathMineResult.CLEARED) {
                    failures = 0;
                    actionCooldown = 1;
                    bankDirection = direction;
                    bankTarget = companion.bankLanding(direction);
                    return;
                }
            }
        }

        // Keep paddling toward the owner and stay on the surface while the
        // bank search and the air supply decide whether to give up.
        Vec3d velocity = companion.getVelocity();
        double aimX = bankTarget != null ? bankTarget.getX() + 0.5 : owner.getX();
        double aimZ = bankTarget != null ? bankTarget.getZ() + 0.5 : owner.getZ();
        double dx = aimX - companion.getX();
        double dz = aimZ - companion.getZ();
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        if (horizontal > 0.1) {
            // A diving companion has no downward buoyancy from the swim goal,
            // so paddle firmly enough to actually reach the bank.
            velocity = velocity.add(dx / horizontal * 0.06, 0.0, dz / horizontal * 0.06);
        }
        double rise;
        if (companion.isSubmergedInWater()) {
            // Surface first: a companion at the bottom of a pool must swim up
            // before it can look over the rim.
            rise = Math.max(velocity.y, 0.10);
        } else if (companion.getAir() < LOW_AIR) {
            rise = Math.max(velocity.y, 0.06);
        } else {
            rise = Math.max(0.0, velocity.y * 0.5);
        }
        companion.setVelocity(velocity.x, rise, velocity.z);
        actionCooldown = 2;
        if (++failures >= MAX_FAILURES) {
            finished = true;
            cooldown = RETRY_COOLDOWN;
        }
    }

    private boolean withinBankReach(int feet) {
        if (bankTarget == null) {
            return false;
        }
        return (companion.canHopOntoBank(bankTarget) || bankTarget.getY() <= feet + 1)
                && companion.getY() >= bankTarget.getY() - 1.35;
    }

    private boolean waterEscapeNeeded(PlayerEntity owner) {
        if (finished || ticks > MAX_TICKS) {
            return false;
        }
        boolean ownerInWater = owner.isTouchingWater() || owner.isSubmergedInWater();
        if (ownerInWater && companion.getAir() >= LOW_AIR) {
            return false;
        }
        if (bankTarget != null) {
            if (companion.getBlockY() >= bankTarget.getY()) {
                return false;
            }
            return true;
        }
        return companion.isTouchingWater() || companion.isSubmergedInWater();
    }

    private boolean detectWaterStuck(PlayerEntity owner) {
        if (!companion.isTouchingWater()) {
            resetWaterTracking();
            return false;
        }
        boolean deep = isDeepWater();
        boolean ownerInWater = owner.isTouchingWater() || owner.isSubmergedInWater();
        if (ownerInWater) {
            waterStuck = companion.getAir() < LOW_AIR;
            return waterStuck;
        }
        // A bank next to a nearby owner is a reason to climb out right away;
        // swimming cannot do it and only wastes air.
        if (deep && squaredHorizontalDistance(owner) <= NEAR_BANK_DISTANCE * NEAR_BANK_DISTANCE
                && bankDirection(owner) != null) {
            waterStuck = true;
            return true;
        }
        if (companion.getAir() < LOW_AIR) {
            waterStuck = true;
            return true;
        }
        if (--waterSampleTimer > 0) {
            return waterStuck;
        }
        waterSampleTimer = WATER_SAMPLE_TICKS;
        if (companion.squaredDistanceTo(lastWaterPos) < 0.25) {
            waterStuckTicks += WATER_SAMPLE_TICKS;
        } else {
            waterStuckTicks = 0;
            lastWaterPos = companion.getPos();
        }
        waterStuck = waterStuckTicks >= WATER_STUCK_TICKS;
        return waterStuck;
    }

    private boolean isDeepWater() {
        if (companion.isSubmergedInWater()) {
            return true;
        }
        BlockPos feet = companion.getBlockPos();
        World world = companion.getWorld();
        return world.getFluidState(feet).isIn(FluidTags.WATER)
                && world.getFluidState(feet.up()).isIn(FluidTags.WATER);
    }

    private void resetWaterTracking() {
        waterSampleTimer = 0;
        waterStuckTicks = 0;
        waterStuck = false;
    }

    // ------------------------------------------------------------------
    // Direction helpers
    // ------------------------------------------------------------------

    private Direction bankDirection(PlayerEntity owner) {
        Direction toward = horizontalToward(owner);
        if (companion.bankLanding(toward) != null) {
            return toward;
        }
        for (Direction direction : CompanionEntity.HORIZONTAL_DIRECTIONS) {
            if (companion.bankLanding(direction) != null) {
                return direction;
            }
        }
        return null;
    }

    private double squaredHorizontalDistance(PlayerEntity owner) {
        double dx = owner.getX() - companion.getX();
        double dz = owner.getZ() - companion.getZ();
        return dx * dx + dz * dz;
    }

    private Direction[] orderedDirections(PlayerEntity owner) {
        Direction toward = horizontalToward(owner);
        Direction[] all = CompanionEntity.HORIZONTAL_DIRECTIONS;
        int start = 0;
        for (int i = 0; i < all.length; i++) {
            if (all[i] == toward) {
                start = i;
                break;
            }
        }
        Direction[] ordered = new Direction[all.length];
        for (int i = 0; i < all.length; i++) {
            ordered[i] = all[(start + directionOffset + i) % all.length];
        }
        return ordered;
    }

    private Direction horizontalToward(PlayerEntity owner) {
        double dx = owner.getX() - companion.getX();
        double dz = owner.getZ() - companion.getZ();
        if (Math.abs(dx) >= Math.abs(dz)) {
            return dx >= 0 ? Direction.EAST : Direction.WEST;
        }
        return dz >= 0 ? Direction.SOUTH : Direction.NORTH;
    }
}
