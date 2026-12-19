package com.dreamworld.effect;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;

/**
 * Marker effect: while present, lying in a bed pulls the player into the dream.
 * No numbers are shown anywhere; the effect simply means "you are ready to dream".
 */
public class DreamReadyEffect extends MobEffect {
    public DreamReadyEffect() {
        super(MobEffectCategory.BENEFICIAL, 0xF5B8D0);
    }
}
