package com.example.companion.entity.goal;

import com.example.companion.entity.CompanionEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.TrackTargetGoal;
import net.minecraft.entity.player.PlayerEntity;

/** Attacks whatever is currently hitting the owner. */
public final class CompanionOwnerDefendGoal extends TrackTargetGoal {
    private final CompanionEntity companion;

    public CompanionOwnerDefendGoal(CompanionEntity companion) {
        super(companion, false);
        this.companion = companion;
    }

    @Override
    public boolean canStart() {
        if (!companion.getWorkMode().fights()) {
            return false;
        }
        PlayerEntity owner = companion.getOwner();
        if (owner == null || !owner.isAlive()) {
            return false;
        }
        LivingEntity attacker = owner.getAttacker();
        if (attacker == null || !attacker.isAlive() || attacker == owner || attacker == companion) {
            return false;
        }
        if (attacker instanceof CompanionEntity ally
                && (ally.isPvpEnabled() || java.util.Objects.equals(ally.getOwnerUuid(), companion.getOwnerUuid()))) {
            return false;
        }
        if (companion.squaredDistanceTo(attacker) > 32.0 * 32.0) {
            return false;
        }
        target = attacker;
        return true;
    }

    @Override
    public void start() {
        companion.setTarget(target);
        companion.alertAllies(target);
    }

    @Override
    public boolean shouldContinue() {
        if (target == companion || (target instanceof CompanionEntity ally
                && (ally.isPvpEnabled() || java.util.Objects.equals(ally.getOwnerUuid(), companion.getOwnerUuid())))) {
            return false;
        }
        return companion.getWorkMode().fights() && target != null && target.isAlive()
                && companion.squaredDistanceTo(target) < 40.0 * 40.0;
    }

    @Override
    public void stop() {
        companion.setTarget(null);
    }
}
