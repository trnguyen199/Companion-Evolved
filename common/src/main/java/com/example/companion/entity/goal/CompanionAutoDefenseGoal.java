package com.example.companion.entity.goal;

import com.example.companion.entity.CompanionEntity;
import com.example.companion.entity.CompanionMode;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.TrackTargetGoal;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.EndermanEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.ZombifiedPiglinEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Box;

import java.util.Comparator;

/**
 * Switches the companion into combat the moment a monster starts closing in,
 * without waiting for a hit. This is what makes a zombie that walks towards the
 * owner or the companion get answered within a tick or two even while the
 * companion is busy farming, mining or standing still. Creepers are included
 * now that the owner asked for full protection. PASSIVE keeps ignoring
 * everything.
 */
public final class CompanionAutoDefenseGoal extends TrackTargetGoal {
    /** How far a monster may be from the companion before it gets engaged. */
    private static final double SELF_RADIUS = 12.0;
    /** A companion holding position only answers threats at its own doorstep. */
    private static final double STAY_RADIUS = 7.0;
    /** A monster this close to the owner is a threat even before it lands a hit. */
    private static final double OWNER_RADIUS = 9.0;
    /** How far the companion may be from its owner and still guard the owner's area. */
    private static final double OWNER_LEASH = 12.0;

    private final CompanionEntity companion;

    public CompanionAutoDefenseGoal(CompanionEntity companion) {
        super(companion, false);
        this.companion = companion;
    }

    @Override
    public boolean canStart() {
        if (!companion.getWorkMode().fights() || companion.isSleeping()
                || companion.isFleeing() || companion.isEating()
                || companion.getTarget() != null) {
            return false;
        }
        LivingEntity threat = findThreat();
        if (threat == null) {
            return false;
        }
        target = threat;
        return true;
    }

    @Override
    public void start() {
        companion.setTarget(target);
        companion.alertAllies(target);
    }

    @Override
    public boolean shouldContinue() {
        return companion.getWorkMode().fights() && !companion.isFleeing()
                && target != null && target.isAlive()
                && companion.squaredDistanceTo(target) < 24.0 * 24.0;
    }

    @Override
    public void stop() {
        companion.setTarget(null);
    }

    private LivingEntity findThreat() {
        double selfRange = companion.getWorkMode() == CompanionMode.STAY ? STAY_RADIUS : SELF_RADIUS;
        double selfRangeSq = selfRange * selfRange;
        double ownerRangeSq = OWNER_RADIUS * OWNER_RADIUS;
        Box scan = companion.getBoundingBox().expand(selfRange);
        PlayerEntity owner = companion.getOwner();
        // Holding position means guarding that spot, not running to the owner.
        boolean guardOwner = companion.getWorkMode() != CompanionMode.STAY
                && owner != null && owner.isAlive()
                && companion.squaredDistanceTo(owner) <= OWNER_LEASH * OWNER_LEASH;
        if (guardOwner) {
            scan = scan.union(owner.getBoundingBox().expand(OWNER_RADIUS));
        }
        PlayerEntity guardedOwner = guardOwner ? owner : null;
        // Two cheap distance filters first, then one line-of-sight ray per candidate
        // in order of danger. No expensive raycast runs when nothing is close.
        return companion.getWorld().getEntitiesByClass(HostileEntity.class, scan,
                        mob -> mob.isAlive() && !companion.isTeammate(mob) && !isNeutralUnprovoked(mob))
                .stream()
                .filter(mob -> companion.squaredDistanceTo(mob) <= selfRangeSq
                        || (guardedOwner != null
                        && guardedOwner.squaredDistanceTo(mob) <= ownerRangeSq))
                .sorted(Comparator.comparingDouble(mob -> threatPriority(mob, guardedOwner)))
                .filter(companion::canSee)
                .findFirst()
                .orElse(null);
    }

    private static boolean isNeutralUnprovoked(HostileEntity mob) {
        if (mob instanceof EndermanEntity enderman) {
            return !enderman.isAngry();
        }
        if (mob instanceof ZombifiedPiglinEntity piglin) {
            return !piglin.hasAngerTime();
        }
        return false;
    }

    /** Lower score = higher priority: urgent attackers of owner/self and creepers first. */
    private double threatPriority(HostileEntity mob, PlayerEntity guardedOwner) {
        double score = dangerDistance(mob, guardedOwner);
        if (guardedOwner != null && mob.getTarget() == guardedOwner) {
            score *= 0.45;
        } else if (mob.getTarget() == companion) {
            score *= 0.6;
        }
        if (mob instanceof CreeperEntity) {
            score *= 0.7;
        }
        return score;
    }

    /** Squared distance to whichever of the companion and the owner is in danger. */
    private double dangerDistance(LivingEntity mob, PlayerEntity guardedOwner) {
        double toSelf = companion.squaredDistanceTo(mob);
        if (guardedOwner == null) {
            return toSelf;
        }
        return Math.min(toSelf, guardedOwner.squaredDistanceTo(mob));
    }
}
