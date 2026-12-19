package com.dreamworld.client;

import com.dreamworld.DreamWorld;
import com.dreamworld.entity.SmilerEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

/**
 * Renders the Smiler full-bright (so its yellow body and black grin stay visible in the dark tunnel).
 * Cloud watchers use the same model at 3x scale.
 */
public class SmilerRenderer extends LivingEntityRenderer<SmilerEntity, SmilerModel> {
    private static final ResourceLocation TEXTURE = DreamWorld.id("textures/entity/smiler.png");

    public SmilerRenderer(EntityRendererProvider.Context context) {
        super(context, new SmilerModel(context.bakeLayer(SmilerModel.LAYER)), 0.45F);
    }

    @Override
    public ResourceLocation getTextureLocation(SmilerEntity entity) {
        return TEXTURE;
    }

    @Override
    protected int getBlockLightLevel(SmilerEntity entity, BlockPos pos) {
        return 15;
    }

    @Override
    protected void scale(SmilerEntity entity, PoseStack poseStack, float partialTick) {
        float scale = entity.getRenderScale();
        poseStack.scale(scale, scale, scale);
    }

    @Override
    protected boolean shouldShowName(SmilerEntity entity) {
        return false;
    }
}
