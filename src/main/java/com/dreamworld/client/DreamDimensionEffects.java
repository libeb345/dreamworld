package com.dreamworld.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Layer-aware sky tint: pale fog grey in the surface world, dark rust red in the otherworld.
 * The colour switches as soon as the S2C HUD payload reports a new layer.
 */
public class DreamDimensionEffects extends DimensionSpecialEffects {
    public DreamDimensionEffects() {
        super(128.0F, true, SkyType.NORMAL, false, false);
    }

    @Override
    public Vec3 getBrightnessDependentFogColor(Vec3 fogColor, float brightness) {
        float b = Math.max(brightness, 0.08F);
        if (ClientDreamState.otherworld()) {
            return new Vec3(0.24F * b, 0.07F * b, 0.06F * b);
        }
        return new Vec3(0.84F * b, 0.84F * b, 0.86F * b);
    }

    /**
     * Vanilla's LevelRenderer.renderSky expects either null or exactly 4 floats (r, g, b, alpha)
     * and unconditionally reads afloat[3] for the alpha component. Returning null disables the
     * sunrise/sunset fan in the dream while keeping the fog/sky tint. (A 3-element array here
     * crashed the client with ArrayIndexOutOfBoundsException as soon as the dream sky rendered.)
     */
    @Override
    public float[] getSunriseColor(float timeOfDay, float partialTicks) {
        return null;
    }

    @Override
    public boolean isFoggyAt(int x, int y) {
        return false;
    }

    @Override
    public void adjustLightmapColors(ClientLevel level, float partialTicks, float skyDarken, float blockLightRedFlicker,
                                     float skyLight, int blockLightIndex, int skyLightIndex, Vector3f colors) {
        float skyBase = LightTexture.getBrightness(level.dimensionType(), skyLightIndex);
        if (skyBase <= 0.0F) {
            return;
        }
        if (ClientDreamState.otherworld()) {
            // The otherworld swallows most of the sky light and drains the blue/green channels.
            colors.mul(skyBase * 0.55F + 0.45F, skyBase * 0.62F + 0.38F, skyBase * 0.58F + 0.42F);
        } else {
            // Faint cool fog tint on sky-lit surfaces; dark rooms stay dark.
            float add = skyBase * 0.04F;
            colors.add(add, add, add * 1.06F);
        }
    }
}
