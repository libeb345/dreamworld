package com.dreamworld.network;

import com.dreamworld.DreamWorld;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server -> client: show a system toast (used for the waking-up message).
 */
public record S2CToastPayload(String title, String message) implements CustomPacketPayload {
    public static final Type<S2CToastPayload> TYPE = new Type<>(DreamWorld.id("toast"));

    public static final StreamCodec<RegistryFriendlyByteBuf, S2CToastPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeUtf(payload.title, 128);
                buf.writeUtf(payload.message, 256);
            },
            buf -> new S2CToastPayload(buf.readUtf(128), buf.readUtf(256))
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
