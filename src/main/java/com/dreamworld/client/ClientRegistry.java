package com.dreamworld.client;

import com.dreamworld.DreamWorld;
import com.dreamworld.registry.ModEntities;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterDimensionSpecialEffectsEvent;

/**
 * Client-only mod-bus registrations (entity renderers, model layers, sky effects).
 */
@EventBusSubscriber(modid = DreamWorld.MODID, value = Dist.CLIENT)
public final class ClientRegistry {
    private ClientRegistry() {}

    @SubscribeEvent
    public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.SMILER.get(), SmilerRenderer::new);
        event.registerEntityRenderer(ModEntities.ECHO_PLAYER.get(), EchoPlayerRenderer::new);
    }

    @SubscribeEvent
    public static void onRegisterLayerDefinitions(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(SmilerModel.LAYER, SmilerModel::createBodyLayer);
    }

    @SubscribeEvent
    public static void onRegisterDimensionEffects(RegisterDimensionSpecialEffectsEvent event) {
        event.register(DreamWorld.id("dreamscape"), new DreamDimensionEffects());
    }
}
