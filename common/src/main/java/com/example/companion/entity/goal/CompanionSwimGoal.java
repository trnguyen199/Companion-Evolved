package com.example.companion.entity.goal;

import com.example.companion.entity.CompanionEntity;
import com.example.companion.entity.CompanionMode;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.EnumSet;

/**
 * Player-like swimming. When the companion enters water it uses the swimming
 * pose, paddles toward the owner and steers up or down to match the owner's
 * depth, so it dives under the surface instead of bobbing on top of it.
 */
public final class CompanionSwimGoal extends Goal {
    private static final double MAX_SWIM_SPEED = 0.16;
    private static final double PADDLE_ACCELERATION = 0.028;
    private static final double DIVE_SPEED = 0.07;
    private static final double RISE_SPEED = 0.055;

    private final CompanionEntity companion;
    private int bubbleCooldown;

    public CompanionSwimGoal(CompanionEntity companion) {
        this.companion = companion;
        setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
    }

    @Override
    public boolean canStart() {
        if (companion.getWorld().isClient || companion.getTarget() != null
                || !needsSwimming()) {
            return false;
        }
        CompanionMode mode = companion.getWorkMode();
        if (!mode.follows() && !mode.isWorkMode()) {
            return false;
        }
        PlayerEntity owner = companion.getOwner();
        return owner != null && owner.isAlive();
    }

    @Override
    public boolean shouldContinue() {
        if (companion.getTarget() != null || !needsSwimming()) {
            return false;
        }
        CompanionMode mode = companion.getWorkMode();
        if (!mode.follows() && !mode.isWorkMode()) {
            return false;
        }
        PlayerEntity owner = companion.getOwner();
        return owner != null && owner.isAlive();
    }

    /**
     * Players wade through shallow water on foot; the swimming pose and steering
     * only take over in water at least two blocks deep or when the owner dives.
     * Otherwise this goal would steal {@link Goal.Control#MOVE} from fishing,
     * farming and walking goals on a flooded floor.
     */
    private boolean needsSwimming() {
        if (!companion.isTouchingWater()) {
            return false;
        }
        if (companion.isSubmergedInWater()) {
            return true;
        }
        PlayerEntity owner = companion.getOwner();
        if (owner != null && owner.isSubmergedInWater()) {
            return true;
        }
        BlockPos feet = companion.getBlockPos();
        return companion.getWorld().getFluidState(feet).isIn(FluidTags.WATER)
                && companion.getWorld().getFluidState(feet.up()).isIn(FluidTags.WATER);
    }

    @Override
    public void start() {
        companion.getNavigation().stop();
        bubbleCooldown = 0;
        companion.setSwimming(true);
    }

    @Override
    public void tick() {
        PlayerEntity owner = companion.getOwner();
        if (owner == null) {
            return;
        }
        companion.setSwimming(true);
        companion.getLookControl().lookAt(owner, 30.0F, 30.0F);

        Vec3d velocity = companion.getVelocity();
        double dx = owner.getX() - companion.getX();
        double dz = owner.getZ() - companion.getZ();
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        if (horizontal > 0.8) {
            double accel = Math.min(PADDLE_ACCELERATION, horizontal * 0.01);
            velocity = velocity.add(dx / horizontal * accel, 0.0, dz / horizontal * accel);
        } else {
            velocity = velocity.multiply(0.86, 1.0, 0.86);
        }

        boolean ownerInWater = owner.isTouchingWater() || owner.isSubmergedInWater();
        double vertical;
        if (ownerInWater) {
            // Follow the owner's depth: dive when they are below, rise when they surface.
            double targetY = owner.getY() + 0.9;
            double dy = targetY - (companion.getY() + 0.8);
            if (dy < -0.45) {
                vertical = -DIVE_SPEED;
            } else if (dy > 0.45) {
                vertical = RISE_SPEED;
            } else {
                vertical = 0.0;
            }
        } else {
            // Owner is on land: tread near the surface and swim toward the shore.
            vertical = companion.isSubmergedInWater() ? RISE_SPEED * 0.6 : 0.02;
        }
        if (companion.getAir() < 60) {
            vertical = Math.max(vertical, RISE_SPEED);
        }

        Vec3d horizontalVelocity = new Vec3d(velocity.x, 0.0, velocity.z);
        if (horizontalVelocity.length() > MAX_SWIM_SPEED) {
            horizontalVelocity = horizontalVelocity.normalize().multiply(MAX_SWIM_SPEED);
        }
        companion.setVelocity(horizontalVelocity.x,
                MathHelper.clamp(vertical, -0.12, 0.14), horizontalVelocity.z);

        if (--bubbleCooldown <= 0) {
            bubbleCooldown = 14;
            spawnBubbles();
        }
    }

    private void spawnBubbles() {
        if (!(companion.getWorld() instanceof ServerWorld world)) {
            return;
        }
        world.spawnParticles(companion.isSubmergedInWater()
                        ? ParticleTypes.BUBBLE : ParticleTypes.SPLASH,
                companion.getX(), companion.getY() + 0.9, companion.getZ(),
                3, 0.3, 0.15, 0.3, 0.02);
        world.playSound(null, companion.getX(), companion.getY(), companion.getZ(),
                SoundEvents.ENTITY_GENERIC_SPLASH, companion.getSoundCategory(),
                0.12F, 1.1F + companion.getRandom().nextFloat() * 0.2F);
    }

    @Override
    public void stop() {
        companion.setSwimming(false);
        companion.getNavigation().stop();
    }
}
