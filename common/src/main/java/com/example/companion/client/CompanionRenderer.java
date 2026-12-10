package com.example.companion.client;

import com.example.companion.CompanionMod;
import com.example.companion.entity.CompanionEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.MobEntityRenderer;
import net.minecraft.client.render.entity.feature.ArmorFeatureRenderer;
import net.minecraft.client.render.entity.feature.HeldItemFeatureRenderer;
import net.minecraft.client.render.entity.model.ArmorEntityModel;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;

/** Renders the companion with a player-shaped model and action animations. */
public final class CompanionRenderer
        extends MobEntityRenderer<CompanionEntity, CompanionEntityModel> {
    private static final Identifier TEXTURE =
            Identifier.of(CompanionMod.MOD_ID, "textures/entity/companion.png");

    public CompanionRenderer(EntityRendererFactory.Context context) {
        super(context, new CompanionEntityModel(context.getPart(EntityModelLayers.PLAYER)), 0.5F);
        // Without this feature the companion held a tool server-side but looked empty-handed.
        addFeature(new HeldItemFeatureRenderer<>(this, context.getHeldItemRenderer()));
        // Worn armor is real equipment, so draw the vanilla armor layers on top.
        addFeature(new ArmorFeatureRenderer<>(this,
                new ArmorEntityModel<>(context.getPart(EntityModelLayers.PLAYER_INNER_ARMOR)),
                new ArmorEntityModel<>(context.getPart(EntityModelLayers.PLAYER_OUTER_ARMOR)),
                context.getModelManager()));
    }

    @Override
    public Identifier getTexture(CompanionEntity entity) {
        return TEXTURE;
    }

    @Override
    protected void setupTransforms(CompanionEntity entity, MatrixStack matrices,
                                   float animationProgress, float bodyYaw, float tickDelta,
                                   float scale) {
        super.setupTransforms(entity, matrices, animationProgress, bodyYaw, tickDelta, scale);
        if (entity.isSitting()) {
            matrices.translate(0.0, -0.55, 0.0);
        } else if (entity.isSleeping()) {
            matrices.translate(0.0, 0.0, 0.0);
        }
        // A tiny lean into sprints and away from damage sells the effort.
        if (entity.isSprinting() && entity.isOnGround()) {
            matrices.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_X
                    .rotationDegrees(-4.0F));
        }
        if (entity.hurtTime > 0) {
            float tilt = MathHelper.sin((entity.hurtTime - tickDelta) * 0.6F) * 4.0F;
            matrices.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_Z
                    .rotationDegrees(tilt));
        }
    }

    @Override
    protected boolean hasLabel(CompanionEntity entity) {
        MinecraftClient client = MinecraftClient.getInstance();
        return client.player != null && entity.squaredDistanceTo(client.player) < 256.0;
    }
}
