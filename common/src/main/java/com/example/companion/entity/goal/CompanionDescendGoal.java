package com.example.companion.entity.goal;

import com.example.companion.entity.CompanionEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

import java.util.EnumSet;

/**
 * When the owner drops down a cliff that has no walkable path, the companion
 * follows by placing a block under each step and lowering itself one block at a time.
 */
public final class CompanionDescendGoal extends Goal {
    private final CompanionEntity companion;
    private int pathCheckCooldown;
    private int stepCooldown;
    private int failedSteps;

    public CompanionDescendGoal(CompanionEntity companion) {
        this.companion = companion;
        setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
    }

    @Override
    public boolean canStart() {
        if (companion.getWorld().isClient || !companion.getWorkMode().follows()
                || companion.getTarget() != null) {
            return false;
        }
        PlayerEntity owner = companion.getOwner();
        if (owner == null || !owner.isAlive()) {
            return false;
        }
        if (companion.getY() - owner.getY() < 3.0
                || companion.squaredDistanceTo(owner) > 32.0 * 32.0) {
            return false;
        }
        if (!companion.isOnGround()
                || companion.getWorld().getBlockState(companion.getBlockPos().down()).isAir()) {
            return false;
        }
        if (pathCheckCooldown > 0) {
            pathCheckCooldown--;
            return false;
        }
        pathCheckCooldown = 30;
        return companion.getNavigation().findPathTo(owner, 2) == null
                || standsAtDropToward(owner);
    }

    private boolean standsAtDropToward(PlayerEntity owner) {
        Direction direction = directionToward(owner);
        BlockPos front = companion.getBlockPos().offset(direction);
        if (!companion.getWorld().getBlockState(front).isAir()
                || !companion.getWorld().getBlockState(front.up()).isAir()) {
            return false;
        }
        for (int drop = 1; drop <= 3; drop++) {
            if (!companion.getWorld().getBlockState(front.down(drop)).isAir()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public boolean shouldContinue() {
        if (!companion.getWorkMode().follows() || companion.getTarget() != null) {
            return false;
        }
        PlayerEntity owner = companion.getOwner();
        return owner != null && owner.isAlive() && companion.getY() - owner.getY() > 1.5;
    }

    @Override
    public void start() {
        stepCooldown = 0;
        failedSteps = 0;
    }

    @Override
    public void tick() {
        PlayerEntity owner = companion.getOwner();
        if (owner == null) {
            return;
        }
        companion.getLookControl().lookAt(owner, 30.0F, 30.0F);
        if (companion.isPerformingPhysicalAction() || --stepCooldown > 0) {
            return;
        }
        stepCooldown = 8;
        Direction main = directionToward(owner);
        if (companion.placeDescentStep(main) || tryStep(main)) {
            failedSteps = 0;
            return;
        }
        stepCooldown = 24;
        if (++failedSteps >= 6) {
            // No support material and no walkable drop: give up this descent and
            // let navigation find a real route instead of snapping to the owner.
            failedSteps = 0;
            companion.getNavigation().startMovingTo(owner, 1.15);
        }
    }

    private boolean tryStep(Direction main) {
        for (Direction direction : new Direction[]{main.rotateYClockwise(),
                main.rotateYCounterclockwise(), main.getOpposite()}) {
            if (companion.placeDescentStep(direction)) {
                return true;
            }
        }
        return false;
    }

    private Direction directionToward(PlayerEntity owner) {
        double dx = owner.getX() - companion.getX();
        double dz = owner.getZ() - companion.getZ();
        if (Math.abs(dx) >= Math.abs(dz)) {
            return dx >= 0 ? Direction.EAST : Direction.WEST;
        }
        return dz >= 0 ? Direction.SOUTH : Direction.NORTH;
    }
}
