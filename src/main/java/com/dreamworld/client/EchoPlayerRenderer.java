package com.dreamworld.client;

import com.dreamworld.entity.EchoPlayerEntity;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/**
 * Renders the hallucination "另一个你" using the player's own skin, slightly translucent.
 */
public class EchoPlayerRenderer extends LivingEntityRenderer<EchoPlayerEntity, PlayerModel<EchoPlayerEntity>> {
    public EchoPlayerRenderer(EntityRendererProvider.Context context) {
        super(context, new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false), 0.5F);
    }

    @Override
    public ResourceLocation getTextureLocation(EchoPlayerEntity entity) {
        UUID owner = entity.getOwnerUuid().orElse(null);
        if (owner != null) {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.getConnection() != null) {
                PlayerInfo info = minecraft.getConnection().getPlayerInfo(owner);
                if (info != null) {
                    return info.getSkin().texture();
                }
            }
            return DefaultPlayerSkin.get(owner).texture();
        }
        return DefaultPlayerSkin.getDefaultTexture();
    }

    @Nullable
    @Override
    protected RenderType getRenderType(EchoPlayerEntity entity, boolean bodyVisible, boolean translucent, boolean glowing) {
        ResourceLocation texture = this.getTextureLocation(entity);
        if (translucent) {
            return RenderType.itemEntityTranslucentCull(texture);
        }
        if (bodyVisible) {
            return RenderType.entityTranslucent(texture);
        }
        return glowing ? RenderType.outline(texture) : null;
    }

    @Override
    protected boolean shouldShowName(EchoPlayerEntity entity) {
        return false;
    }
}
