package com.example.companion.entity.goal;

import com.example.companion.entity.CompanionDialogue;
import com.example.companion.entity.CompanionEntity;
import com.example.companion.entity.CompanionMode;
import com.example.companion.entity.CompanionTask;
import net.minecraft.block.BedBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.enums.BedPart;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.EnumSet;

/** Finds a bed near home (or the owner) and sleeps through the night. */
public final class CompanionSleepGoal extends Goal {
    private final CompanionEntity companion;
    private BlockPos bed;
    private int repathCooldown;
    private int healTimer;
    private int scanCooldown;
    private boolean warned;
    private boolean requested;

    public CompanionSleepGoal(CompanionEntity companion) {
        this.companion = companion;
        setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
    }

    @Override
    public boolean canStart() {
        if (companion.getWorld().isClient || companion.getTarget() != null
                || companion.isPvpEnabled() || companion.getHealth() <= 0.0F) {
            return false;
        }
        boolean requested = companion.getTask() == CompanionTask.SLEEP;
        if (!requested) {
            if (!companion.getWorld().isNight() || companion.getWorkMode() != CompanionMode.STAY
                    || companion.hasTask() || companion.isSitting()) {
                return false;
            }
            PlayerEntity owner = companion.getOwner();
            if (owner == null || !owner.isAlive()
                    || companion.squaredDistanceTo(owner) > 16.0 * 16.0) {
                return false;
            }
        }
        if (scanCooldown > 0) {
            scanCooldown--;
            return false;
        }
        scanCooldown = 40;
        bed = findBed();
        if (bed == null) {
            if (requested) {
                if (!warned) {
                    warned = true;
                    CompanionDialogue.say(companion, "I cannot find a bed nearby. Place one or build a shelter first.");
                }
                companion.clearTask();
                warned = false;
            }
            return false;
        }
        return true;
    }

    @Override
    public boolean shouldContinue() {
        if (companion.getTarget() != null || companion.isFleeing() || companion.hurtTime > 0) {
            return false;
        }
        if (requested) {
            return companion.getTask() == CompanionTask.SLEEP && (companion.isSleeping() || bed != null);
        }
        return companion.getWorld().isNight() && (companion.isSleeping() || bed != null);
    }

    @Override
    public void start() {
        repathCooldown = 0;
        healTimer = 0;
        warned = false;
        requested = companion.getTask() == CompanionTask.SLEEP;
    }

    @Override
    public void tick() {
        if (companion.isSleeping()) {
            companion.getNavigation().stop();
            if (--healTimer <= 0) {
                healTimer = 80;
                if (companion.getHealth() < companion.getMaxHealth()) {
                    companion.heal(1.0F);
                }
            }
            if (requested && companion.getTask() != CompanionTask.SLEEP) {
                wakeUp(false);
            } else if (!companion.getWorld().isNight()) {
                wakeUp(true);
            } else if (companion.getWorld().isNight()
                    && companion.getWorld().getTime() % 100L == 0L
                    && companion.getHealth() < companion.getMaxHealth()) {
                companion.heal(1.0F);
            }
            return;
        }
        if (bed == null) {
            return;
        }
        BlockState state = companion.getWorld().getBlockState(bed);
        if (!state.isIn(BlockTags.BEDS)) {
            bed = null;
            companion.clearTask();
            return;
        }
        if (companion.squaredDistanceTo(Vec3d.ofCenter(bed)) < 2.6) {
            companion.getNavigation().stop();
            companion.getLookControl().lookAt(bed.getX() + 0.5, bed.getY() + 0.5,
                    bed.getZ() + 0.5);
            companion.sleep(bed);
            return;
        }
        if (--repathCooldown <= 0) {
            repathCooldown = 20;
            companion.getNavigation().startMovingTo(bed.getX() + 0.5, bed.getY(),
                    bed.getZ() + 0.5, 1.05);
        }
    }

    private void wakeUp(boolean morning) {
        companion.wakeUp();
        companion.clearTask();
        if (morning) {
            CompanionDialogue.say(companion, "Good morning! That was a good sleep.");
        }
    }

    @Override
    public void stop() {
        if (companion.isSleeping()) {
            companion.wakeUp();
        }
        companion.getNavigation().stop();
        bed = null;
    }

    private BlockPos findBed() {
        if (!(companion.getWorld() instanceof ServerWorld world)) {
            return null;
        }
        BlockPos anchor = companion.getHomePos() != null
                ? companion.getHomePos() : companion.getBlockPos();
        BlockPos best = null;
        double bestDistance = 16.0 * 16.0;
        for (BlockPos pos : BlockPos.iterate(anchor.add(-16, -6, -16), anchor.add(16, 6, 16))) {
            BlockState state = world.getBlockState(pos);
            if (!state.isIn(BlockTags.BEDS)) {
                continue;
            }
            if (state.contains(BedBlock.OCCUPIED) && state.get(BedBlock.OCCUPIED)) {
                continue;
            }
            if (state.contains(BedBlock.PART) && state.get(BedBlock.PART) != BedPart.HEAD) {
                continue;
            }
            double distance = companion.squaredDistanceTo(Vec3d.ofCenter(pos));
            if (distance < bestDistance) {
                bestDistance = distance;
                best = pos.toImmutable();
            }
        }
        return best;
    }
}
