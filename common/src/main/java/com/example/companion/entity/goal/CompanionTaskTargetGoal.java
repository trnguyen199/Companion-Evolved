package com.example.companion.entity.goal;

import com.example.companion.entity.CompanionEntity;
import com.example.companion.entity.CompanionTask;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.mob.HostileEntity;

import java.util.EnumSet;

/** Guards and patrols actively engage nearby monsters instead of only reacting. */
public final class CompanionTaskTargetGoal extends Goal {
    private final CompanionEntity companion;

    public CompanionTaskTargetGoal(CompanionEntity companion) {
        this.companion = companion;
        setControls(EnumSet.of(Goal.Control.TARGET));
    }

    @Override
    public boolean canStart() {
        if (!companion.getWorkMode().fights() || companion.isSleeping()
                || companion.getTarget() != null) {
            return false;
        }
        CompanionTask task = companion.getTask();
        if (task != CompanionTask.GUARD && task != CompanionTask.PATROL
                && task != CompanionTask.EXPLORE) {
            return false;
        }
        HostileEntity hostile = companion.nearestHostile(16.0);
        if (hostile == null) {
            return false;
        }
        companion.setTarget(hostile);
        companion.alertAllies(hostile);
        return true;
    }

    @Override
    public boolean shouldContinue() {
        return companion.getTarget() instanceof HostileEntity monster
                && monster.isAlive()
                && companion.squaredDistanceTo(monster) < 32.0 * 32.0;
    }
}
