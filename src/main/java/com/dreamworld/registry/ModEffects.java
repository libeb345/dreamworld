package com.dreamworld.registry;

import com.dreamworld.DreamWorld;
import com.dreamworld.effect.DreamReadyEffect;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.effect.MobEffect;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModEffects {
    private ModEffects() {}

    public static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(Registries.MOB_EFFECT, DreamWorld.MODID);

    public static final DeferredHolder<MobEffect, DreamReadyEffect> DREAM_READY =
            EFFECTS.register("dream_ready", DreamReadyEffect::new);
}
