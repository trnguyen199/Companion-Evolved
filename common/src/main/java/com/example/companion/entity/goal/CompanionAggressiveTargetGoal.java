package com.example.companion.entity.goal;

import com.example.companion.entity.CompanionEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.TrackTargetGoal;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.EndermanEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.mob.ZombifiedPiglinEntity;
import net.minecraft.entity.player.PlayerEntity;

/**
 * In FIGHT mode the companion hunts nearby hostile monsters (creepers included),
 * avoids provoking neutral Endermen/Zombified Piglins, requires line-of-sight or
 * close range, and prioritizes threats closest to the owner or swelling creepers.
 */
public final class CompanionAggressiveTargetGoal extends TrackTargetGoal {
    private final CompanionEntity companion;

    public CompanionAggressiveTargetGoal(CompanionEntity companion) {
        super(companion, false);
        this.companion = companion;
    }

    @Override
    public boolean canStart() {
        if (!companion.getWorkMode().aggressive() || companion.isSleeping()
                || companion.isFleeing() || companion.isPvpEnabled()) {
            return false;
        }
        LivingEntity current = companion.getTarget();
        if (current != null && current.isAlive()) {
            return false;
        }
        PlayerEntity owner = companion.getOwner();
        LivingEntity bestTarget = null;
        double bestScore = Double.MAX_VALUE;
        for (MobEntity monster : companion.getWorld().getEntitiesByClass(MobEntity.class,
                companion.getBoundingBox().expand(16.0),
                mob -> mob.isAlive() && mob instanceof Monster
                        && !companion.isTeammate(mob) && !isNeutralUnprovoked(mob))) {
            double distanceSq = companion.squaredDistanceTo(monster);
            if (distanceSq > 16.0 * 16.0) {
                continue;
            }
            if (distanceSq > 36.0 && !companion.canSee(monster)) {
                continue;
            }
            double score = distanceSq;
            if (owner != null && monster.getTarget() == owner) {
                score *= 0.45;
            } else if (monster.getTarget() == companion) {
                score *= 0.6;
            }
            if (monster instanceof CreeperEntity) {
                score *= 0.75;
            }
            if (score < bestScore) {
                bestScore = score;
                bestTarget = monster;
            }
        }
        if (bestTarget == null) {
            return false;
        }
        target = bestTarget;
        return true;
    }

    private static boolean isNeutralUnprovoked(MobEntity mob) {
        if (mob instanceof EndermanEntity enderman) {
            return !enderman.isAngry();
        }
        if (mob instanceof ZombifiedPiglinEntity piglin) {
            return !piglin.hasAngerTime();
        }
        return false;
    }

    @Override
    public void start() {
        companion.setTarget(target);
        companion.alertAllies(target);
    }

    @Override
    public boolean shouldContinue() {
        return companion.getWorkMode().aggressive() && !companion.isFleeing()
                && !companion.isSleeping() && target != null && target.isAlive()
                && companion.squaredDistanceTo(target) < 24.0 * 24.0;
    }

    @Override
    public void stop() {
        companion.setTarget(null);
    }
}
