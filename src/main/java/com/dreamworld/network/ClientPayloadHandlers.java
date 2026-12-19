package com.dreamworld.network;

import com.dreamworld.client.ClientDreamState;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Registered on both sides, only invoked on the physical client for playToClient payloads.
 */
public final class ClientPayloadHandlers {
    private ClientPayloadHandlers() {}

    public static void handleHud(S2CDreamHudPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientDreamState.update(payload));
    }

    public static void handleToast(S2CToastPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientDreamState.showToast(payload.title(), payload.message()));
    }
}
