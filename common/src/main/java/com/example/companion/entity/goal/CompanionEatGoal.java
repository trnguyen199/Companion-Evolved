package com.example.companion.entity.goal;

import com.example.companion.entity.CompanionEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;

import java.util.EnumSet;

/** Stops to chew food from the inventory whenever hunger drops. */
public final class CompanionEatGoal extends Goal {
    private static final int EAT_TICKS = 30;

    private final CompanionEntity companion;
    private int ticks;

    public CompanionEatGoal(CompanionEntity companion) {
        this.companion = companion;
        setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
    }

    @Override
    public boolean canStart() {
        if (companion.isSleeping() || companion.isFleeing() || !companion.hasFood()) {
            return false;
        }
        // In active melee combat, don't freeze in place to eat unless critically hungry;
        // CompanionFleeGoal handles healing retreats when health gets low.
        boolean closeThreat = companion.getTarget() != null && companion.getTarget().isAlive()
                && companion.squaredDistanceTo(companion.getTarget()) < 25.0;
        if (closeThreat && companion.getHunger() > 6) {
            return false;
        }
        if (companion.getHunger() <= 14) {
            return true;
        }
        // Proactive player-like healing out of combat: top hunger up to 18+ to trigger regen.
        return companion.getTarget() == null && companion.getHunger() < 18
                && companion.getHealth() < companion.getMaxHealth() * 0.8F;
    }

    @Override
    public boolean shouldContinue() {
        if (companion.isSleeping() || companion.isFleeing() || !companion.hasFood()) {
            return false;
        }
        boolean closeThreat = companion.getTarget() != null && companion.getTarget().isAlive()
                && companion.squaredDistanceTo(companion.getTarget()) < 16.0;
        if (closeThreat && companion.getHunger() > 6) {
            return false;
        }
        return ticks < EAT_TICKS;
    }

    @Override
    public void start() {
        ticks = 0;
        companion.getNavigation().stop();
        companion.setEating(true);
    }

    @Override
    public void tick() {
        ticks++;
        companion.getNavigation().stop();
        if (ticks % 6 == 0) {
            companion.getWorld().playSound(null, companion.getX(), companion.getY(),
                    companion.getZ(), SoundEvents.ENTITY_GENERIC_EAT, SoundCategory.NEUTRAL,
                    0.5F, 0.9F + companion.getRandom().nextFloat() * 0.2F);
        }
        if (ticks >= EAT_TICKS) {
            companion.eatBestFood();
        }
    }

    @Override
    public void stop() {
        ticks = 0;
        companion.setEating(false);
    }
}
