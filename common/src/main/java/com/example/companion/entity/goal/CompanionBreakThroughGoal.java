package com.example.companion.entity.goal;

import com.example.companion.entity.CompanionEntity;
import com.example.companion.entity.CompanionEntity.PathMineResult;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

import java.util.EnumSet;

/**
 * When the owner is walled off and no walkable route exists, the companion
 * simply digs through: it mines the feet and head blocks in the way with the
 * correct tool (axe, pickaxe or shovel, crafted on the spot if needed) instead
 * of staring at the wall. Unbreakable or protected blocks make it step aside so
 * the traverse goal can pillar over them.
 */
public final class CompanionBreakThroughGoal extends Goal {
    private static final int CHECK_INTERVAL = 15;
    private static final int MAX_TICKS = 600;
    private static final int MAX_FAILURES = 8;
    private static final double MIN_DISTANCE = 2.0;
    private static final double MAX_DISTANCE = 40.0;

    private final CompanionEntity companion;
    private Direction direction;
    private int checkCooldown;
    private int retryCooldown;
    private int ticks;
    private int failures;
    private int airborneTicks;
    private boolean finished;

    public CompanionBreakThroughGoal(CompanionEntity companion) {
        this.companion = companion;
        setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
    }

    @Override
    public boolean canStart() {
        if (retryCooldown > 0) {
            retryCooldown--;
            return false;
        }
        if (companion.getWorld().isClient || !companion.canFollowOwner()
                || companion.getTarget() != null || companion.isSleeping()
                || companion.isTouchingWater() || !companion.isOnGround()) {
            return false;
        }
        PlayerEntity owner = companion.getOwner();
        if (owner == null || !owner.isAlive() || owner.isTouchingWater()) {
            return false;
        }
        double distanceSq = companion.squaredDistanceTo(owner);
        double dy = owner.getY() - companion.getY();
        // Rising ground is the traverse goal's job (steps and pillars); this
        // goal only clears obstacles on roughly the same level.
        if (distanceSq < MIN_DISTANCE * MIN_DISTANCE
                || distanceSq > MAX_DISTANCE * MAX_DISTANCE
                || dy >= 1.2 || dy < -2.0) {
            return false;
        }
        if (--checkCooldown > 0) {
            return false;
        }
        checkCooldown = CHECK_INTERVAL;

        Direction candidate = buildDirection(owner);
        boolean stepUp = companion.canStepUpAhead(candidate);
        boolean breakable = companion.hasBreakableBlockAhead(candidate);
        // A partial path stops at the wall; only a path that actually reaches
        // the owner means there is a way around worth walking.
        var path = companion.getNavigation().findPathTo(owner, 1);
        boolean reachable = path != null && path.reachesTarget();
        // A one-block ledge is stepped onto, not demolished.
        // A one-block ledge is stepped onto, not demolished.
        if (stepUp || !breakable) {
            return false;
        }
        // Only tunnel when there is genuinely no way around; otherwise the
        // companion walks the path like a player would.
        if (reachable) {
            return false;
        }
        direction = candidate;
        return true;
    }

    @Override
    public boolean shouldContinue() {
        if (finished || ticks > MAX_TICKS || !companion.canFollowOwner()
                || companion.getTarget() != null || companion.isTouchingWater()) {
            return false;
        }
        PlayerEntity owner = companion.getOwner();
        if (owner == null || !owner.isAlive()) {
            return false;
        }
        if (companion.squaredDistanceTo(owner) > (MAX_DISTANCE + 4.0) * (MAX_DISTANCE + 4.0)) {
            return false;
        }
        double dy = owner.getY() - companion.getY();
        if (dy > 1.5 || dy < -3.0) {
            return false;
        }
        if (!companion.isOnGround()) {
            if (++airborneTicks > 6) {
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
        finished = false;
        PlayerEntity owner = companion.getOwner();
        if (owner != null) {
            direction = buildDirection(owner);
            companion.getLookControl().lookAt(owner, 30.0F, 30.0F);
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
        if (ticks % 10 == 0) {
            direction = buildDirection(owner);
        }
        BlockPos target = companion.blockingBlockAhead(direction);
        if (target == null) {
            // The way is open again; hand control back to follow/traverse.
            finished = true;
            companion.getNavigation().startMovingTo(owner, 1.15);
            return;
        }
        companion.getLookControl().lookAt(target.getX() + 0.5, target.getY() + 0.5,
                target.getZ() + 0.5);
        PathMineResult result = companion.minePathBlock(direction);
        switch (result) {
            case MINING -> failures = 0;
            case CLEARED -> {
                failures = 0;
                companion.getNavigation().startMovingTo(owner, 1.15);
            }
            case BLOCKED -> {
                if (++failures >= MAX_FAILURES) {
                    // The material is out of reach (bedrock, obsidian without a
                    // diamond pickaxe, a chest...). Let traverse pillar instead.
                    finished = true;
                    retryCooldown = 100;
                    companion.resetMiningProgress();
                    companion.getNavigation().startMovingTo(owner, 1.1);
                }
            }
        }
    }

    @Override
    public void stop() {
        companion.getNavigation().stop();
        companion.resetMiningProgress();
    }

    private Direction buildDirection(PlayerEntity owner) {
        // Only the wall directly between the companion and its owner is worth
        // digging. Mining a side wall while the way ahead is open would carve
        // pointless tunnels through the owner's house.
        return horizontalDirectionToward(owner);
    }

    private Direction horizontalDirectionToward(PlayerEntity owner) {
        double dx = owner.getX() - companion.getX();
        double dz = owner.getZ() - companion.getZ();
        if (Math.abs(dx) >= Math.abs(dz)) {
            return dx >= 0 ? Direction.EAST : Direction.WEST;
        }
        return dz >= 0 ? Direction.SOUTH : Direction.NORTH;
    }
}
