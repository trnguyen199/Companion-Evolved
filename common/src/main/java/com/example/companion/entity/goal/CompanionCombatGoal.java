package com.example.companion.entity.goal;

import com.example.companion.entity.CompanionEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.mob.BlazeEntity;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.PillagerEntity;
import net.minecraft.entity.mob.SkeletonEntity;
import net.minecraft.entity.mob.StrayEntity;
import net.minecraft.entity.mob.WitchEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;

import java.util.EnumSet;

/**
 * Tactical player-like melee combat:
 * <ul>
 *   <li>Equips the strongest weapon (sword, or axe fallback) and offhand shield.</li>
 *   <li>Kites swelling creepers (sprints back out of blast radius until they defuse,
 *       then dashes back in to strike).</li>
 *   <li>Strafes laterally while rushing ranged attackers (skeletons, pillagers, blazes).</li>
 *   <li>Uses player-like attack cadence and occasional jump-crits on safe ground.</li>
 * </ul>
 */
public final class CompanionCombatGoal extends Goal {
    private static final double CREEPER_SAFE_DIST = 6.5;
    private static final double CHASE_SPEED = 1.3;
    private static final double KITE_SPEED = 1.4;

    private final CompanionEntity companion;
    private int attackCooldown;
    private int repathCooldown;
    private int strafeTimer;
    private int strafeSign = 1;
    private int gearRefresh;

    public CompanionCombatGoal(CompanionEntity companion) {
        this.companion = companion;
        setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
    }

    @Override
    public boolean shouldRunEveryTick() {
        return true;
    }

    @Override
    public boolean canStart() {
        if (companion.getWorld().isClient || !companion.getWorkMode().fights()
                || companion.isSleeping() || companion.isFleeing() || companion.isPvpEnabled()) {
            return false;
        }
        LivingEntity target = companion.getTarget();
        return isValidTarget(target);
    }

    @Override
    public boolean shouldContinue() {
        if (!companion.getWorkMode().fights() || companion.isSleeping()
                || companion.isFleeing() || companion.isPvpEnabled()) {
            return false;
        }
        LivingEntity target = companion.getTarget();
        return isValidTarget(target) && companion.squaredDistanceTo(target) < 40.0 * 40.0;
    }

    @Override
    public void start() {
        attackCooldown = 0;
        repathCooldown = 0;
        strafeTimer = 10;
        gearRefresh = 0;
        companion.equipBestWeapon();
        companion.equipShieldIfAvailable();
        companion.setAttacking(true);
    }

    @Override
    public void stop() {
        companion.setAttacking(false);
        companion.getNavigation().stop();
    }

    @Override
    public void tick() {
        LivingEntity target = companion.getTarget();
        if (!isValidTarget(target)) {
            companion.setTarget(null);
            return;
        }
        if (attackCooldown > 0) {
            attackCooldown--;
        }
        if (--gearRefresh <= 0) {
            gearRefresh = 20;
            companion.equipBestWeapon();
            companion.equipShieldIfAvailable();
        }

        companion.getLookControl().lookAt(target, 30.0F, 30.0F);
        double distSq = companion.squaredDistanceTo(target);

        // Tactical creeper kiting: back away the instant a creeper starts hissing
        // so it defuses instead of exploding in the companion's face.
        if (target instanceof CreeperEntity creeper && creeper.getFuseSpeed() > 0) {
            kiteCreeper(creeper, distSq);
            return;
        }

        double reach = attackReach(target);
        if (distSq <= reach * reach && companion.canSee(target)) {
            if (attackCooldown <= 0) {
                // Perform a light jump-crit when on safe ground and closing in on non-creepers.
                if (!(target instanceof CreeperEntity) && companion.isOnGround()
                        && !companion.isTouchingWater() && companion.getRandom().nextInt(3) == 0) {
                    companion.getJumpControl().setActive();
                }
                companion.swingHand(Hand.MAIN_HAND);
                companion.tryAttack(target);
                attackCooldown = companion.holdsSword() ? 13 : 16;
                // After landing a hit on a creeper, step back slightly to reset fuse distance.
                if (target instanceof CreeperEntity) {
                    stepBackFrom(target, 0.28);
                }
            }
            // Light strafing in close quarters makes the companion harder to hit.
            if (!(target instanceof CreeperEntity) && distSq < 4.0 && companion.isOnGround()
                    && companion.getHazardCooldown() <= 0) {
                applyStrafe(target, 0.08);
            }
            return;
        }

        // Approach target; zigzag slightly against ranged attackers to dodge arrows.
        if (--repathCooldown <= 0) {
            repathCooldown = distSq > 100.0 ? 12 : 5;
            companion.getNavigation().startMovingTo(target, CHASE_SPEED);
        }
        if (isRangedThreat(target) && distSq > 9.0 && distSq < 256.0
                && companion.isOnGround() && companion.getHazardCooldown() <= 0) {
            applyStrafe(target, 0.065);
        }
    }

    private void kiteCreeper(CreeperEntity creeper, double distSq) {
        if (distSq < CREEPER_SAFE_DIST * CREEPER_SAFE_DIST) {
            Vec3d away = companion.getPos().subtract(creeper.getPos());
            Vec3d flat = new Vec3d(away.x, 0.0, away.z);
            if (flat.lengthSquared() < 1.0E-4) {
                flat = new Vec3d(1.0, 0.0, 0.0);
            } else {
                flat = flat.normalize();
            }
            double destX = companion.getX() + flat.x * 8.0;
            double destZ = companion.getZ() + flat.z * 8.0;
            if (--repathCooldown <= 0) {
                repathCooldown = 4;
                companion.getNavigation().startMovingTo(destX, companion.getY(), destZ, KITE_SPEED);
            }
            // Immediate retreat impulse if dangerously close to blast center.
            if (distSq < 16.0 && companion.isOnGround() && companion.getHazardCooldown() <= 0) {
                Vec3d v = companion.getVelocity();
                companion.setVelocity(flat.x * 0.34, v.y, flat.z * 0.34);
            }
        } else {
            companion.getNavigation().stop();
        }
    }

    private void stepBackFrom(LivingEntity target, double speed) {
        if (!companion.isOnGround() || companion.getHazardCooldown() > 0) {
            return;
        }
        Vec3d away = companion.getPos().subtract(target.getPos());
        Vec3d flat = new Vec3d(away.x, 0.0, away.z);
        if (flat.lengthSquared() > 1.0E-4) {
            flat = flat.normalize();
            Vec3d v = companion.getVelocity();
            companion.setVelocity(flat.x * speed, v.y, flat.z * speed);
        }
    }

    private void applyStrafe(LivingEntity target, double strength) {
        if (--strafeTimer <= 0) {
            strafeTimer = 16 + companion.getRandom().nextInt(16);
            strafeSign = -strafeSign;
        }
        Vec3d toTarget = target.getPos().subtract(companion.getPos());
        Vec3d flat = new Vec3d(toTarget.x, 0.0, toTarget.z);
        if (flat.lengthSquared() < 1.0E-4) {
            return;
        }
        flat = flat.normalize();
        // Perpendicular horizontal vector
        double sx = -flat.z * strafeSign * strength;
        double sz = flat.x * strafeSign * strength;
        companion.setVelocity(companion.getVelocity().add(sx, 0.0, sz));
    }

    private double attackReach(LivingEntity target) {
        return Math.max(2.6, companion.getWidth() * 2.0 + target.getWidth() + 0.9);
    }

    private boolean isValidTarget(LivingEntity target) {
        return target != null && target.isAlive() && !target.isRemoved()
                && target != companion && target != companion.getOwner();
    }

    private static boolean isRangedThreat(LivingEntity target) {
        return target instanceof SkeletonEntity || target instanceof StrayEntity
                || target instanceof PillagerEntity || target instanceof WitchEntity
                || target instanceof BlazeEntity;
    }
}
