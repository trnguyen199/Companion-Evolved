package com.example.companion.entity.goal;

import com.example.companion.entity.CompanionDialogue;
import com.example.companion.entity.CompanionEntity;
import com.example.companion.entity.CompanionStorage;
import com.example.companion.entity.CompanionTask;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.EnumSet;

/** Walks to a remembered chest; never transfers through walls or from a distance. */
public final class CompanionStorageGoal extends Goal {
    private final CompanionEntity companion;
    private BlockPos target;
    private boolean depositing;
    private boolean done;
    private long lastMoved;
    private Vec3d lastPosition;
    private long started;
    private int repath;

    public CompanionStorageGoal(CompanionEntity companion) {
        this.companion = companion;
        setControls(EnumSet.of(Control.MOVE, Control.LOOK));
    }

    @Override public boolean shouldRunEveryTick() { return true; }

    @Override public boolean canStart() {
        if (companion.getWorld().isClient || companion.getTarget() != null || companion.isFleeing()
                || companion.isSleeping() || (companion.hasTask()
                && companion.getTask() != CompanionTask.STORE_RESOURCES)) { return false; }
        CompanionStorage storage = companion.storage();
        target = storage.depositTarget();
        depositing = target != null;
        if (!depositing) {
            if (companion.getWorkMode() == com.example.companion.entity.CompanionMode.STAY) {
                return false;
            }
            if (companion.getHunger() <= 12 && !companion.hasFood()) {
                storage.request(stack -> stack.get(DataComponentTypes.FOOD) != null, 8);
            }
            if (storage.need() == null) { return false; }
            target = storage.findSupply(storage.need());
        }
        return target != null;
    }

    @Override public boolean shouldContinue() {
        return !done && companion.getTarget() == null && !companion.isFleeing()
                && !companion.isSleeping() && (depositing
                ? target.equals(companion.storage().depositTarget())
                : !companion.hasTask() && companion.storage().need() != null);
    }

    @Override public void start() {
        done = false;
        repath = 0;
        started = lastMoved = companion.getWorld().getTime();
        lastPosition = companion.getPos();
        companion.cancelWorkMotion();
    }

    @Override public void stop() { companion.getNavigation().stop(); }

    @Override public void tick() {
        CompanionStorage storage = companion.storage();
        if (companion.getInventoryAt(target) == null || !CompanionStorage.isContainer(
                companion.getWorld().getBlockState(target))) {
            finish();
            CompanionDialogue.say(companion, "The remembered chest was removed or is blocked.");
            return;
        }
        long now = companion.getWorld().getTime();
        if (companion.squaredDistanceTo(lastPosition) > 0.09) {
            lastPosition = companion.getPos();
            lastMoved = now;
        }
        if (companion.squaredDistanceTo(Vec3d.ofCenter(target)) > 9.0) {
            if (now - started > 1200) {
                finish();
                CompanionDialogue.say(companion, "I cannot reach the chest yet. Please clear a route and try again.");
                return;
            }
            if (companion.isPerformingPhysicalAction()) { return; }
            if (--repath <= 0) {
                repath = 20;
                BlockPos stand = standingSpot();
                if (stand != null) {
                    companion.getNavigation().startMovingTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5, 1.15);
                }
            }
            if (now - lastMoved >= 100) {
                Direction forward = directionTo(target);
                for (Direction direction : new Direction[]{forward, forward.rotateYClockwise(), forward.rotateYCounterclockwise()}) {
                    if (companion.minePathBlock(direction) != CompanionEntity.PathMineResult.BLOCKED) { break; }
                }
            }
            return;
        }
        companion.getNavigation().stop();
        companion.getLookControl().lookAt(target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5);
        if (depositing) {
            int count = storage.deposit(target);
            if (count == 0) {
                // The pack has nothing storable left: end the task once instead
                // of looping "stored 0 items" forever (glass-pen freeze bug).
                CompanionDialogue.say(companion, "Balô của tôi không còn gì để cất nữa.",
                        "Nothing left in my pack to store.");
                finish();
                return;
            }
            companion.swingHand(Hand.MAIN_HAND);
            CompanionDialogue.say(companion, "Đã cất " + count + " vật phẩm. Tôi nhớ rương và phần đồ mình đã gửi.",
                    "Stored " + count + " items. I remember this chest and my deposited quantities.");
            finish();
        } else if (storage.need() != null) {
            CompanionStorage.Need need = storage.need();
            int taken = storage.withdraw(target, need.matches(), need.amount());
            if (taken > 0) { companion.swingHand(Hand.MAIN_HAND); }
            if (taken > 0 || companion.isChestDenied(storage.canonical(target))) { finish(); }
            else if (!companion.hasPendingRequest()) { finish(); }
            // A pending question deliberately waits here for the owner's answer.
        }
    }

    private void finish() {
        done = true;
        if (depositing) { companion.storage().finishDeposit(); }
        else { companion.storage().finishNeed(); }
    }

    private BlockPos standingSpot() {
        for (BlockPos pos : BlockPos.iterate(target.add(-2, -1, -2), target.add(2, 1, 2))) {
            if (pos.toBottomCenterPos().squaredDistanceTo(Vec3d.ofCenter(target)) > 4.0) { continue; }
            if (!companion.getWorld().getBlockState(pos.down()).isSolidBlock(companion.getWorld(), pos.down())
                    || !companion.getWorld().getBlockState(pos).isAir()
                    || !companion.getWorld().getBlockState(pos.up()).isAir()
                    || CompanionEntity.hasLavaNeighbor(companion.getWorld(), pos)) { continue; }
            var path = companion.getNavigation().findPathTo(pos, 0);
            if (path != null && path.reachesTarget()) { return pos.toImmutable(); }
        }
        return null;
    }

    private Direction directionTo(BlockPos pos) {
        double dx = pos.getX() + 0.5 - companion.getX();
        double dz = pos.getZ() + 0.5 - companion.getZ();
        return Math.abs(dx) >= Math.abs(dz) ? (dx >= 0 ? Direction.EAST : Direction.WEST)
                : (dz >= 0 ? Direction.SOUTH : Direction.NORTH);
    }
}
