package com.dreamworld.network;

import com.dreamworld.DreamWorld;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server -> client HUD state. The sanity value is only used for a vignette on the client;
 * it is never rendered as a number.
 *
 * layer: 0 = surface (表世界), 1 = otherworld (里世界). puzzleSlot: -1 or the fragment slot
 * whose riddle is waiting for a chat answer. shiftFlash: 0..1 intensity of the world-shift
 * screen flash; shiftTarget: -1, 0 (surface) or 1 (otherworld) tells the flash which colour to use.
 */
public record S2CDreamHudPayload(
        boolean active,
        boolean hudVisible,
        String title,
        String objective,
        int f0,
        int f1,
        int f2,
        boolean prompt,
        int signal,
        float sanity,
        int layer,
        int puzzleSlot,
        float shiftFlash,
        int shiftTarget
) implements CustomPacketPayload {
    public static final Type<S2CDreamHudPayload> TYPE = new Type<>(DreamWorld.id("dream_hud"));

    public static final StreamCodec<RegistryFriendlyByteBuf, S2CDreamHudPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeBoolean(payload.active);
                buf.writeBoolean(payload.hudVisible);
                buf.writeUtf(payload.title, 64);
                buf.writeUtf(payload.objective, 256);
                buf.writeVarInt(payload.f0);
                buf.writeVarInt(payload.f1);
                buf.writeVarInt(payload.f2);
                buf.writeBoolean(payload.prompt);
                buf.writeVarInt(payload.signal);
                buf.writeFloat(payload.sanity);
                buf.writeVarInt(payload.layer);
                buf.writeVarInt(payload.puzzleSlot);
                buf.writeFloat(payload.shiftFlash);
                buf.writeVarInt(payload.shiftTarget);
            },
            buf -> new S2CDreamHudPayload(
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readUtf(64),
                    buf.readUtf(256),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readBoolean(),
                    buf.readVarInt(),
                    buf.readFloat(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readFloat(),
                    buf.readVarInt()
            )
    );

    public static S2CDreamHudPayload inactive() {
        return new S2CDreamHudPayload(false, false, "", "", -1, -1, -1, false, -1, 1.0F, 0, -1, 0.0F, -1);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
