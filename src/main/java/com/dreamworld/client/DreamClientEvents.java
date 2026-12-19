package com.dreamworld.client;

import com.dreamworld.DreamWorld;
import com.mojang.blaze3d.shaders.FogShape;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * Client-side atmosphere:
 *  - locks the gamma option to 0 while inside the dream and restores it on wake/logout
 *  - Silent Hill style fog: dense grey fog in the surface world, close dark-red rust fog in the otherworld
 *  - draws the dream HUD (layer, objective, found password digits, puzzle/keypad prompt, signal lamp)
 *  - draws a pulsing dark-red vignette when the hidden sanity value is low
 *  - draws the full-screen flash of a surface <-> otherworld shift
 *  - never shows sanity as a number
 */
@EventBusSubscriber(modid = DreamWorld.MODID, value = Dist.CLIENT)
public final class DreamClientEvents {
    private DreamClientEvents() {}

    private static boolean gammaLocked;
    private static double savedGamma = 1.0D;

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (ClientDreamState.isActive()) {
            if (!gammaLocked) {
                savedGamma = minecraft.options.gamma().get();
                gammaLocked = true;
            }
            if (minecraft.options.gamma().get() != 0.0D) {
                minecraft.options.gamma().set(0.0D);
            }
        } else if (gammaLocked) {
            restoreGamma(minecraft);
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        restoreGamma(Minecraft.getInstance());
        ClientDreamState.reset();
    }

    private static void restoreGamma(Minecraft minecraft) {
        if (gammaLocked) {
            minecraft.options.gamma().set(savedGamma);
            gammaLocked = false;
        }
    }

    /** Fog distance: thick grey fog on the surface, even thicker rust-red fog in the otherworld. */
    @SubscribeEvent
    public static void onRenderFog(ViewportEvent.RenderFog event) {
        if (!ClientDreamState.isActive()) {
            return;
        }
        if (event.getMode() != FogRenderer.FogMode.FOG_TERRAIN) {
            return;
        }
        if (ClientDreamState.otherworld()) {
            event.setNearPlaneDistance(1.0F);
            event.setFarPlaneDistance(21.0F);
        } else {
            event.setNearPlaneDistance(5.0F);
            event.setFarPlaneDistance(33.0F);
        }
        event.setFogShape(FogShape.SPHERE);
        event.setCanceled(true);
    }

    /** Fog colour: pale grey (surface fog) or dark rust red (otherworld). */
    @SubscribeEvent
    public static void onComputeFogColor(ViewportEvent.ComputeFogColor event) {
        if (!ClientDreamState.isActive()) {
            return;
        }
        if (ClientDreamState.otherworld()) {
            event.setRed(0.17F);
            event.setGreen(0.055F);
            event.setBlue(0.05F);
        } else {
            event.setRed(0.79F);
            event.setGreen(0.80F);
            event.setBlue(0.82F);
        }
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        if (!ClientDreamState.isActive()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.options.hideGui) {
            return;
        }
        GuiGraphics gui = event.getGuiGraphics();
        int screenW = gui.guiWidth();
        int screenH = gui.guiHeight();

        // World-shift flash (white-grey when the fog returns, blood red when entering the otherworld).
        float flash = ClientDreamState.shiftFlash();
        if (flash > 0.01F) {
            int rgb = ClientDreamState.shiftTarget() == 1 ? 0x6A0E08 : 0xE8E4DE;
            int alpha = (int) Mth.clamp(flash * 185.0F, 0.0F, 185.0F);
            gui.fill(0, 0, screenW, screenH, (alpha << 24) | rgb);
        }

        // Low sanity vignette (environmental feedback only, no numbers).
        if (ClientDreamState.isHudVisible() && ClientDreamState.sanity() < 0.55F) {
            float intensity = (0.55F - ClientDreamState.sanity()) / 0.55F;
            float pulse = 0.78F + 0.22F * Mth.sin((System.currentTimeMillis() % 100000L) / 170.0F);
            int alpha = (int) Mth.clamp(intensity * 155.0F * pulse, 0.0F, 175.0F);
            int edgeColor = (alpha << 24) | 0x2A0006;
            int clear = 0x002A0006;
            int edge = 46 + (int) (intensity * 46.0F);
            gui.fillGradient(0, 0, screenW, edge, edgeColor, clear);
            gui.fillGradient(0, screenH - edge, screenW, screenH, clear, edgeColor);
            gui.fillGradient(0, edge, edge, screenH - edge, edgeColor, clear);
            gui.fillGradient(screenW - edge, edge, screenW, screenH - edge, clear, edgeColor);
        }

        if (!ClientDreamState.isHudVisible()) {
            return;
        }

        boolean otherworld = ClientDreamState.otherworld();
        int accent = otherworld ? 0xFFFF8A5C : 0xFFFFD3E5;
        int accentFade = otherworld ? 0x55FF8A5C : 0x55FFD3E5;

        int x = 8;
        int y = 8;
        int width = 250;
        int pad = 7;
        int textWidth = width - pad * 2;
        List<FormattedCharSequence> objectiveLines = minecraft.font.split(Component.literal(ClientDreamState.objective()), textWidth);
        boolean hasFooter = ClientDreamState.isPrompt() || ClientDreamState.puzzleSlot() >= 0 || ClientDreamState.signal() >= 0;
        int height = pad + 11 + 2 + objectiveLines.size() * 10 + 3 + 11 + (hasFooter ? 11 : 0) + pad;

        gui.fill(x, y, x + width, y + height, 0xA8000000);
        gui.fill(x, y, x + 2, y + height, accent);
        gui.fill(x + 2, y, x + width, y + 1, accentFade);

        int cursorY = y + pad;
        gui.drawString(minecraft.font, "§f§l" + ClientDreamState.title(), x + pad, cursorY, 0xFFFFFFFF, true);
        cursorY += 13;
        for (FormattedCharSequence line : objectiveLines) {
            gui.drawString(minecraft.font, line, x + pad, cursorY, 0xFFEDE4EA, true);
            cursorY += 10;
        }
        cursorY += 3;

        gui.drawString(minecraft.font, fragmentsLine(), x + pad, cursorY, 0xFFFFFFFF, true);
        cursorY += 11;
        if (ClientDreamState.puzzleSlot() >= 0) {
            gui.drawString(minecraft.font, "§e▶ 在聊天栏输入第 " + (ClientDreamState.puzzleSlot() + 1)
                    + " 位密码的答案（hint 重看 · cancel 取消）", x + pad, cursorY, 0xFFFFFFFF, true);
        } else if (ClientDreamState.isPrompt()) {
            gui.drawString(minecraft.font, "§b▶ 在聊天栏输入三位密码（cancel 取消）", x + pad, cursorY, 0xFFFFFFFF, true);
        } else if (ClientDreamState.signal() >= 0) {
            gui.drawString(minecraft.font, signalLine(), x + pad, cursorY, 0xFFFFFFFF, true);
        }
    }

    private static String fragmentsLine() {
        return "§7病历 " + fragmentText(0) + "  §8|  §7抓痕 " + fragmentText(1) + "  §8|  §7录音 " + fragmentText(2);
    }

    private static String fragmentText(int index) {
        int value = ClientDreamState.fragment(index);
        return value >= 0 ? "§e§l" + value : "§8?";
    }

    private static String signalLine() {
        return switch (ClientDreamState.signal()) {
            case 0 -> "§7信号灯：§a绿灯行";
            case 1 -> "§7信号灯：§e黄灯等";
            case 2 -> "§7信号灯：§c红灯停";
            default -> "";
        };
    }
}
