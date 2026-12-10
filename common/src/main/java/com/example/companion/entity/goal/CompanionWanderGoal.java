package com.example.companion.entity.goal;

import com.example.companion.entity.CompanionEntity;
import com.example.companion.entity.CompanionMode;
import net.minecraft.entity.ai.goal.WanderAroundFarGoal;

/**
 * Idle strolling, paused while the owner has ordered the companion to hold its
 * ground. Without this, STAY companions slowly drift out of a line-up.
 */
public final class CompanionWanderGoal extends WanderAroundFarGoal {
    private final CompanionEntity companion;

    public CompanionWanderGoal(CompanionEntity companion, double speed) {
        super(companion, speed);
        this.companion = companion;
    }

    @Override
    public boolean canStart() {
        return !companion.isSitting() && !companion.isSleeping() && !companion.hasTask()
                && companion.getMode() != CompanionMode.AUTO
                && companion.getWorkMode() != CompanionMode.STAY && super.canStart();
    }

    @Override
    public boolean shouldContinue() {
        return !companion.isSitting() && !companion.isSleeping() && !companion.hasTask()
                && companion.getMode() != CompanionMode.AUTO
                && companion.getWorkMode() != CompanionMode.STAY && super.shouldContinue();
    }
}
