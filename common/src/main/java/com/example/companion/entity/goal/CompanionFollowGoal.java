package com.example.companion.entity.goal;

import com.example.companion.entity.CompanionEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.player.PlayerEntity;

import java.util.EnumSet;

/** Keeps a player-like distance from the owner, with teleport fallback in CompanionEntity. */
public final class CompanionFollowGoal extends Goal {
    private final CompanionEntity companion;
    private int repathCooldown;

    public CompanionFollowGoal(CompanionEntity companion) {
        this.companion = companion;
        setControls(EnumSet.of(Goal.Control.MOVE));
    }

    @Override
    public boolean canStart() {
        if (!companion.canFollowOwner() || companion.getHazardCooldown() > 0) {
            return false;
        }
        PlayerEntity owner = companion.getOwner();
        if (owner == null || !owner.isAlive()) {
            return false;
        }
        if (companion.getTarget() != null) {
            return false;
        }
        return companion.squaredDistanceTo(owner) > 36.0;
    }

    @Override
    public boolean shouldContinue() {
        if (!companion.canFollowOwner()) {
            return false;
        }
        PlayerEntity owner = companion.getOwner();
        if (owner == null || !owner.isAlive() || companion.getTarget() != null) {
            return false;
        }
        return companion.squaredDistanceTo(owner) > 16.0;
    }

    @Override
    public void start() {
        repathCooldown = 0;
    }

    @Override
    public void tick() {
        PlayerEntity owner = companion.getOwner();
        if (owner == null) {
            return;
        }
        if (--repathCooldown <= 0) {
            repathCooldown = 10;
            companion.getNavigation().startMovingTo(owner,
                    companion.isTouchingWater() ? 1.5 : 1.15);
        }
    }

    @Override
    public void stop() {
        companion.getNavigation().stop();
    }
}
