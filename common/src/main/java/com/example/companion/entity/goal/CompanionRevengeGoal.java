package com.example.companion.entity.goal;

import com.example.companion.entity.CompanionEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.TrackTargetGoal;
import net.minecraft.entity.player.PlayerEntity;

/** Retaliates against whoever hurt the companion, but never in PASSIVE mode. */
public final class CompanionRevengeGoal extends TrackTargetGoal {
    private final CompanionEntity companion;

    public CompanionRevengeGoal(CompanionEntity companion) {
        super(companion, false);
        this.companion = companion;
    }

    @Override
    public boolean canStart() {
        if (!companion.getWorkMode().fights()) {
            return false;
        }
        LivingEntity attacker = companion.getAttacker();
        if (attacker == null || !attacker.isAlive() || attacker == companion) {
            return false;
        }
        if (attacker instanceof PlayerEntity player && companion.isOwner(player)) {
            return false;
        }
        if (attacker instanceof CompanionEntity ally
                && (ally.isPvpEnabled() || java.util.Objects.equals(ally.getOwnerUuid(), companion.getOwnerUuid()))) {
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
        return companion.getWorkMode().fights() && target != null && target.isAlive()
                && companion.squaredDistanceTo(target) < 40.0 * 40.0;
    }

    @Override
    public void stop() {
        companion.setTarget(null);
    }
}
