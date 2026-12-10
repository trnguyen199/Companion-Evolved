package com.example.companion.entity.goal;

import com.example.companion.entity.CompanionEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Direction;

import java.util.EnumSet;

/**
 * A player-like "put a block down" reflex. When the route to the owner is
 * blocked by a gap or a wall, the companion spends blocks from its pack
 * (turning logs into planks first if needed) to bridge the gap or pillar up a
 * ledge instead of standing still until the emergency teleport fires.
 */
public final class CompanionTraverseGoal extends Goal {
    private static final int CHECK_INTERVAL = 20;
    private static final int ACTION_INTERVAL = 7;
    private static final int MAX_TICKS = 240;
    private static final int MAX_FAILURES = 4;
    private static final int STALLED_CHECKS = 3;
    private static final double MIN_DISTANCE = 4.0;
    private static final double MAX_DISTANCE = 40.0;
    private static final double MAX_UP = 6.0;
    private static final double MAX_DOWN = -2.5;

    private final CompanionEntity companion;
    private int checkCooldown;
    private int actionCooldown;
    private int ticks;
    private int failures;
    private double lastDistanceSq = Double.MAX_VALUE;
    private int stalledChecks;
    private int airborneTicks;
    private boolean finished;

    public CompanionTraverseGoal(CompanionEntity companion) {
        this.companion = companion;
        setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
    }

    @Override
    public boolean canStart() {
        if (companion.getWorld().isClient || !companion.canFollowOwner()
                || companion.getTarget() != null || companion.isSleeping()
                || companion.isTouchingWater() || !companion.isOnGround()
                || companion.isPerformingPhysicalAction()
                || !companion.hasCraftableBuildingBlock()) {
            return false;
        }
        PlayerEntity owner = companion.getOwner();
        if (owner == null || !owner.isAlive() || owner.isTouchingWater()) {
            return false;
        }
        double distanceSq = companion.squaredDistanceTo(owner);
        double dy = owner.getY() - companion.getY();
        // The owner standing right above a ledge is still a reason to step up,
        // even though it is inside the usual follow radius.
        boolean ownerAbove = dy >= 1.0;
        if ((distanceSq < MIN_DISTANCE * MIN_DISTANCE && !ownerAbove)
                || distanceSq > MAX_DISTANCE * MAX_DISTANCE
                || dy < MAX_DOWN || dy > MAX_UP) {
            return false;
        }
        if (--checkCooldown > 0) {
            return false;
        }
        checkCooldown = CHECK_INTERVAL;

        boolean improved = distanceSq < lastDistanceSq - 1.0;
        stalledChecks = improved ? 0 : stalledChecks + 1;
        lastDistanceSq = distanceSq;

        Direction direction = buildDirection(owner);
        if (!isObstacle(direction)) {
            return false;
        }
        var path = companion.getNavigation().findPathTo(owner, 1);
        boolean pathless = path == null || !path.reachesTarget();
        // A breakable wall on the same level with no route around belongs to
        // the break-through goal, which digs it with the right tool.
        if (pathless && !ownerAbove && !companion.hasGapAhead(direction)
                && !companion.canStepUpAhead(direction)
                && companion.canBreakThrough(direction)) {
            return false;
        }
        // A gap straight ahead is worth bridging right away, even when a long
        // detour exists. Walls wait until pathfinding has actually given up.
        return companion.hasGapAhead(direction) || pathless
                || stalledChecks >= STALLED_CHECKS
                || (ownerAbove && companion.canStepUpAhead(direction));
    }

    @Override
    public boolean shouldContinue() {
        if (finished || ticks > MAX_TICKS || !companion.canFollowOwner()
                || companion.getTarget() != null || companion.isTouchingWater()) {
            return false;
        }
        if (!companion.isOnGround() && !companion.isPerformingPhysicalAction()) {
            // Stepping onto a freshly placed block leaves the entity in the air
            // for a moment; only a real fall should end the climb.
            if (++airborneTicks > 6) {
                return false;
            }
        } else if (companion.isOnGround()) {
            airborneTicks = 0;
        }
        PlayerEntity owner = companion.getOwner();
        if (owner == null || !owner.isAlive()) {
            return false;
        }
        double dy = owner.getY() - companion.getY();
        if (dy < MAX_DOWN || dy > MAX_UP + 2.0
                || (dy < 0.5 && companion.squaredDistanceTo(owner) < 4.0)) {
            return false;
        }
        return true;
    }

    @Override
    public void start() {
        ticks = 0;
        failures = 0;
        finished = false;
        checkCooldown = CHECK_INTERVAL;
        actionCooldown = 0;
        stalledChecks = 0;
        airborneTicks = 0;
        PlayerEntity owner = companion.getOwner();
        lastDistanceSq = owner == null ? Double.MAX_VALUE : companion.squaredDistanceTo(owner);
        companion.ensureBuildingBlocks(4);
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
        companion.getLookControl().lookAt(owner, 30.0F, 30.0F);
        if (companion.isPerformingPhysicalAction()) {
            return;
        }
        if (--actionCooldown > 0) {
            return;
        }
        actionCooldown = ACTION_INTERVAL;

        Direction direction = buildDirection(owner);
        double dy = owner.getY() - companion.getY();
        boolean acted;
        if (dy >= 1.5) {
            acted = companion.pillarStep();
        } else if (companion.hasGapAhead(direction)) {
            acted = companion.bridgeStep(direction);
        } else if (companion.canStepUpAhead(direction)) {
            acted = companion.stepUpAhead(direction);
        } else if (companion.isFrontBlocked(direction)) {
            acted = companion.pillarStep();
        } else {
            acted = false;
        }

        if (acted) {
            failures = 0;
            airborneTicks = 0;
            companion.getNavigation().startMovingTo(owner, 1.1);
            return;
        }
        if (++failures >= MAX_FAILURES) {
            // Give up gracefully; the follow goal and its teleport fallback take over.
            finished = true;
            companion.getNavigation().startMovingTo(owner, 1.15);
        }
    }

    @Override
    public void stop() {
        companion.getNavigation().stop();
    }

    private boolean isObstacle(Direction direction) {
        return companion.hasGapAhead(direction) || companion.isFrontBlocked(direction);
    }

    private Direction buildDirection(PlayerEntity owner) {
        Direction main = horizontalDirectionToward(owner);
        if (isObstacle(main)) {
            return main;
        }
        Direction side = perpendicularToward(owner);
        return isObstacle(side) ? side : main;
    }

    private Direction horizontalDirectionToward(PlayerEntity owner) {
        double dx = owner.getX() - companion.getX();
        double dz = owner.getZ() - companion.getZ();
        if (Math.abs(dx) >= Math.abs(dz)) {
            return dx >= 0 ? Direction.EAST : Direction.WEST;
        }
        return dz >= 0 ? Direction.SOUTH : Direction.NORTH;
    }

    private Direction perpendicularToward(PlayerEntity owner) {
        double dx = owner.getX() - companion.getX();
        double dz = owner.getZ() - companion.getZ();
        if (Math.abs(dx) >= Math.abs(dz)) {
            return dz >= 0 ? Direction.SOUTH : Direction.NORTH;
        }
        return dx >= 0 ? Direction.EAST : Direction.WEST;
    }
}
