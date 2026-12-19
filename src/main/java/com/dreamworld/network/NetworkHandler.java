package com.dreamworld.network;

import com.dreamworld.DreamWorld;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

@EventBusSubscriber(modid = DreamWorld.MODID)
public final class NetworkHandler {
    private NetworkHandler() {}

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(S2CDreamHudPayload.TYPE, S2CDreamHudPayload.STREAM_CODEC, ClientPayloadHandlers::handleHud);
        registrar.playToClient(S2CToastPayload.TYPE, S2CToastPayload.STREAM_CODEC, ClientPayloadHandlers::handleToast);
    }
}
