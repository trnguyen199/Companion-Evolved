package com.example.companion.client;

import com.example.companion.entity.CompanionEntity;
import com.example.companion.entity.CompanionState;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.util.math.MathHelper;

/**
 * Player-shaped model with action-aware animation. Every special pose is
 * blended in and out so the limbs never snap between actions.
 */
public final class CompanionEntityModel extends PlayerEntityModel<CompanionEntity> {
    private static final float BLEND_SPEED = 0.18F;

    private float workBlend;
    private float farmBlend;
    private float eatBlend;
    private float blockBlend;
    private float swimBlend;
    private float sitBlend;
    private float climbBlend;
    private float airBlend;

    public CompanionEntityModel(ModelPart root) {
        super(root, false);
    }

    @Override
    public void setAngles(CompanionEntity entity, float limbAngle, float limbDistance,
                          float animationProgress, float headYaw, float headPitch) {
        super.setAngles(entity, limbAngle, limbDistance, animationProgress, headYaw, headPitch);

        CompanionState state = entity.getState();
        boolean working = state == CompanionState.MINING || state == CompanionState.BUILDING
                || state == CompanionState.CHOPPING;
        boolean farming = state == CompanionState.FARMING;
        boolean eating = state == CompanionState.EATING || entity.isEating();
        boolean blocking = entity.isBlocking();
        boolean swimming = entity.isTouchingWater() && !entity.isOnGround();
        boolean sitting = entity.isSitting();
        boolean climbing = entity.horizontalCollision && !entity.isOnGround() && !swimming;
        boolean airborne = !entity.isOnGround() && !swimming && !climbing
                && entity.getVelocity().y < -0.08;

        workBlend = blend(workBlend, working);
        farmBlend = blend(farmBlend, farming);
        eatBlend = blend(eatBlend, eating);
        blockBlend = blend(blockBlend, blocking);
        swimBlend = blend(swimBlend, swimming);
        sitBlend = blend(sitBlend, sitting);
        climbBlend = blend(climbBlend, climbing);
        airBlend = blend(airBlend, airborne);

        float baseRightPitch = rightArm.pitch;
        float baseLeftPitch = leftArm.pitch;
        float baseRightLeg = rightLeg.pitch;
        float baseLeftLeg = leftLeg.pitch;
        float baseBodyPitch = body.pitch;
        float baseHeadPitch = head.pitch;

        if (workBlend > 0.01F) {
            float swing = -0.85F + MathHelper.sin(animationProgress * 1.55F) * 0.75F;
            rightArm.pitch = MathHelper.lerp(workBlend, baseRightPitch, swing);
            rightArm.yaw = MathHelper.lerp(workBlend, rightArm.yaw, 0.0F);
            leftArm.pitch = MathHelper.lerp(workBlend, baseLeftPitch, 0.22F);
            head.pitch = MathHelper.lerp(workBlend, head.pitch, head.pitch + 0.28F);
            body.pitch = baseBodyPitch + 0.05F * workBlend;
        }

        if (farmBlend > 0.01F) {
            float swing = -0.55F + MathHelper.sin(animationProgress * 1.2F) * 0.55F;
            rightArm.pitch = MathHelper.lerp(farmBlend, rightArm.pitch, swing);
            leftArm.pitch = MathHelper.lerp(farmBlend, leftArm.pitch,
                    -0.45F - MathHelper.sin(animationProgress * 1.2F) * 0.4F);
            head.pitch = MathHelper.lerp(farmBlend, head.pitch, head.pitch + 0.35F);
            body.pitch = baseBodyPitch + 0.14F * farmBlend;
        }

        if (eatBlend > 0.01F) {
            float chew = -1.32F + MathHelper.sin(animationProgress * 0.9F) * 0.12F;
            rightArm.pitch = MathHelper.lerp(eatBlend, rightArm.pitch, chew);
            rightArm.yaw = MathHelper.lerp(eatBlend, rightArm.yaw, -0.38F);
            rightArm.roll = MathHelper.lerp(eatBlend, rightArm.roll, 0.1F);
            head.pitch = MathHelper.lerp(eatBlend, head.pitch, head.pitch - 0.16F);
        }

        if (blockBlend > 0.01F) {
            rightArm.pitch = MathHelper.lerp(blockBlend, rightArm.pitch, -1.15F);
            leftArm.pitch = MathHelper.lerp(blockBlend, leftArm.pitch, -1.15F);
            rightArm.yaw = MathHelper.lerp(blockBlend, rightArm.yaw, -0.42F);
            leftArm.yaw = MathHelper.lerp(blockBlend, leftArm.yaw, 0.42F);
            body.pitch = baseBodyPitch + 0.1F * blockBlend;
        }

        if (swimBlend > 0.01F) {
            body.pitch = MathHelper.lerp(swimBlend, baseBodyPitch, 0.95F);
            head.pitch = MathHelper.lerp(swimBlend, head.pitch, baseHeadPitch - 0.85F);
            float stroke = MathHelper.sin(animationProgress * 0.6F) * 0.65F;
            rightArm.pitch = MathHelper.lerp(swimBlend, rightArm.pitch, -0.6F + stroke);
            leftArm.pitch = MathHelper.lerp(swimBlend, leftArm.pitch, -0.6F - stroke);
            rightArm.yaw = MathHelper.lerp(swimBlend, rightArm.yaw, -0.25F);
            leftArm.yaw = MathHelper.lerp(swimBlend, leftArm.yaw, 0.25F);
            float kick = MathHelper.sin(animationProgress * 0.75F) * 0.5F;
            rightLeg.pitch = MathHelper.lerp(swimBlend, baseRightLeg, kick);
            leftLeg.pitch = MathHelper.lerp(swimBlend, baseLeftLeg, -kick);
        }

        if (sitBlend > 0.01F) {
            rightLeg.pitch = MathHelper.lerp(sitBlend, baseRightLeg, -1.45F);
            leftLeg.pitch = MathHelper.lerp(sitBlend, baseLeftLeg, -1.45F);
            rightLeg.yaw = MathHelper.lerp(sitBlend, rightLeg.yaw, -0.08F);
            leftLeg.yaw = MathHelper.lerp(sitBlend, leftLeg.yaw, 0.08F);
            rightArm.pitch = MathHelper.lerp(sitBlend, rightArm.pitch, -0.12F);
            leftArm.pitch = MathHelper.lerp(sitBlend, leftArm.pitch, -0.12F);
            body.pitch = baseBodyPitch + 0.12F * sitBlend;
        }

        if (climbBlend > 0.01F) {
            float reach = MathHelper.sin(animationProgress * 0.5F) * 0.35F;
            rightArm.pitch = MathHelper.lerp(climbBlend, rightArm.pitch, -2.5F + reach);
            leftArm.pitch = MathHelper.lerp(climbBlend, leftArm.pitch, -2.5F - reach);
            rightLeg.pitch = MathHelper.lerp(climbBlend, baseRightLeg, -0.45F + reach);
            leftLeg.pitch = MathHelper.lerp(climbBlend, baseLeftLeg, -0.45F - reach);
        }

        if (airBlend > 0.01F) {
            float flail = MathHelper.sin(animationProgress * 0.8F) * 0.25F;
            rightArm.pitch = MathHelper.lerp(airBlend, rightArm.pitch, -1.7F + flail);
            leftArm.pitch = MathHelper.lerp(airBlend, leftArm.pitch, -1.7F - flail);
            rightArm.yaw = MathHelper.lerp(airBlend, rightArm.yaw, -0.5F);
            leftArm.yaw = MathHelper.lerp(airBlend, leftArm.yaw, 0.5F);
            rightLeg.pitch = MathHelper.lerp(airBlend, baseRightLeg, 0.35F);
            leftLeg.pitch = MathHelper.lerp(airBlend, baseLeftLeg, -0.2F);
        }

        // A gentle breathing sway whenever the companion is standing still.
        if (limbDistance < 0.05F && swimBlend < 0.1F && sitBlend < 0.1F) {
            float breathe = MathHelper.sin(animationProgress * 0.06F) * 0.025F;
            rightArm.pitch += breathe;
            leftArm.pitch -= breathe;
            head.yaw += MathHelper.sin(animationProgress * 0.03F) * 0.04F;
        }

        // Holding a tool or block raises the right arm just enough to look ready.
        if (!entity.getMainHandStack().isEmpty() && workBlend < 0.2F
                && farmBlend < 0.2F && eatBlend < 0.2F && blockBlend < 0.2F) {
            rightArm.pitch = MathHelper.lerp(0.35F, rightArm.pitch, -0.35F);
            rightArm.yaw = MathHelper.lerp(0.35F, rightArm.yaw, -0.08F);
        }
    }

    private static float blend(float current, boolean active) {
        float target = active ? 1.0F : 0.0F;
        return current + (target - current) * BLEND_SPEED;
    }
}
