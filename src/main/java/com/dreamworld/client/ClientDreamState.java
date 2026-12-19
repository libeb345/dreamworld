package com.dreamworld.client;

import com.dreamworld.network.S2CDreamHudPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.network.chat.Component;

/**
 * Client-side mirror of the dream HUD state, fed by S2CDreamHudPayload.
 */
public final class ClientDreamState {
    private ClientDreamState() {}

    private static boolean active;
    private static boolean hudVisible;
    private static String title = "";
    private static String objective = "";
    private static final int[] fragments = {-1, -1, -1};
    private static boolean prompt;
    private static int signal = -1;
    private static float sanity = 1.0F;
    private static int layer = 0;
    private static int puzzleSlot = -1;
    private static float shiftFlash = 0.0F;
    private static int shiftTarget = -1;

    public static void update(S2CDreamHudPayload payload) {
        active = payload.active();
        hudVisible = payload.hudVisible();
        title = payload.title();
        objective = payload.objective();
        fragments[0] = payload.f0();
        fragments[1] = payload.f1();
        fragments[2] = payload.f2();
        prompt = payload.prompt();
        signal = payload.signal();
        sanity = payload.sanity();
        layer = payload.layer();
        puzzleSlot = payload.puzzleSlot();
        shiftFlash = payload.shiftFlash();
        shiftTarget = payload.shiftTarget();
    }

    public static void reset() {
        update(S2CDreamHudPayload.inactive());
    }

    public static void showToast(String toastTitle, String message) {
        Minecraft minecraft = Minecraft.getInstance();
        SystemToast.add(minecraft.getToasts(), SystemToast.SystemToastId.NARRATOR_TOGGLE,
                Component.literal(toastTitle), Component.literal(message));
    }

    public static boolean isActive() {
        return active;
    }

    public static boolean isHudVisible() {
        return active && hudVisible;
    }

    public static String title() {
        return title;
    }

    public static String objective() {
        return objective;
    }

    public static int fragment(int index) {
        return fragments[index];
    }

    public static boolean isPrompt() {
        return prompt;
    }

    public static int signal() {
        return signal;
    }

    public static float sanity() {
        return sanity;
    }

    public static int layer() {
        return layer;
    }

    public static boolean otherworld() {
        return layer == 1;
    }

    public static int puzzleSlot() {
        return puzzleSlot;
    }

    public static float shiftFlash() {
        return shiftFlash;
    }

    public static int shiftTarget() {
        return shiftTarget;
    }
}
