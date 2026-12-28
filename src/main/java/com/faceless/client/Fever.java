package com.faceless.client;

import com.faceless.Faceless;
import com.faceless.registry.ModSounds;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * A fever (his sickness: see haunt/Symptoms, which says how hot it is): the edges of what you see go dark and hot, pulsing
 * and swimming; everything sways a little; and once it's bad, you hear yourself breathe. Someone who's turned the game's
 * distortion effects down gets less of the sway.
 */
public final class Fever {
    private Fever() {}

    private static final ResourceLocation HAZE = Faceless.id("dynamic/fever_haze");
    private static final int W = 128, H = 72;
    private static final RandomSource RAND = RandomSource.create();
    private static DynamicTexture haze;
    /** How hot it is (0..1) as the server last said, and as it's shown (it creeps up on you, and creeps off). */
    private static float told, now, before;
    private static int age, untilBreath = 100;

    public static void set(int heat) {
        told = Mth.clamp(heat, 0, 100) / 100f;
    }

    private static boolean hidden() {
        return HimHud.active() || FootageReplay.playing();
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.isPaused()) return;
        age++;
        before = now;
        now += Mth.clamp(told - now, -0.012f, 0.006f);
        if (now < 0.4f || hidden() || p.isSpectator() || !p.isAlive() || p.isUnderWater()) return;
        if (--untilBreath > 0) return;
        // (now and then, not all the time: one hard breath, sooner the hotter you are)
        untilBreath = Math.round(Mth.lerp((now - 0.4f) / 0.6f, 20 * 22f, 20 * 9f)) + RAND.nextInt(80);
        SoundEvent what = now > 0.7f && RAND.nextInt(3) == 0 ? ModSounds.BREATH_SCARED.get() : ModSounds.BREATH_FAST.get();
        mc.level.playLocalSound(p.getX(), p.getEyeY(), p.getZ(), what, SoundSource.PLAYERS, 0.25f + 0.2f * now, 0.88f + RAND.nextFloat() * 0.08f, false);
    }

    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        told = now = before = 0f;
    }

    private static float sway() {
        return hidden() ? 0f : now * Minecraft.getInstance().options.screenEffectScale().get().floatValue();
    }

    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        float k = sway();
        if (k < 0.02f) return;
        float t = age + (float) event.getPartialTick();
        event.setRoll(event.getRoll() + 1.6f * k * Mth.sin(t * 0.043f) * (0.7f + 0.3f * Mth.sin(t * 0.017f)));
        event.setPitch(event.getPitch() + 0.5f * k * Mth.sin(t * 0.031f + 1f));
    }

    public static void onComputeFov(ViewportEvent.ComputeFov event) {
        float k = sway();
        if (k < 0.02f) return;
        event.setFOV(event.getFOV() * (1.0 + 0.022 * k * Mth.sin((age + (float) event.getPartialTick()) * 0.055f)));
    }

    /** The haze round the edges: two of it, one over the other, each drifting its own way, so it swims; and it throbs with your heart. */
    public static void render(GuiGraphics g, DeltaTracker delta) {
        float partial = delta.getGameTimeDeltaPartialTick(true), k = Mth.lerp(partial, before, now);
        if (k < 0.02f || hidden()) return;
        make();
        float t = age + partial;
        float beat = (float) Math.pow(Math.max(0f, Mth.sin(t * (0.13f + 0.05f * k))), 4);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        layer(g, t, 0f, k * (0.62f + 0.22f * beat), 0.05f + 0.03f * beat, 0.42f, 0.10f, 0.04f);
        layer(g, t, 2.4f, k * 0.5f, 0.10f, 0.16f, 0.03f, 0.03f);
        g.setColor(1f, 1f, 1f, 1f);
        RenderSystem.disableBlend();
    }

    private static void layer(GuiGraphics g, float t, float apart, float alpha, float room, float red, float green, float blue) {
        int w = g.guiWidth(), h = g.guiHeight();
        // (bigger than the screen by {@code room}, so that it can drift without its own edge ever showing)
        int mx = Math.round(w * room), my = Math.round(h * room);
        float dx = mx * 0.9f * Mth.sin(t * 0.037f + apart), dy = my * 0.9f * Mth.sin(t * 0.051f + apart * 1.7f);
        g.setColor(red, green, blue, Mth.clamp(alpha, 0f, 0.9f));
        g.pose().pushPose();
        g.pose().translate(dx, dy, 0f);
        g.blit(HAZE, -mx, -my, w + 2 * mx, h + 2 * my, 0f, 0f, W, H, W, H);
        g.pose().popPose();
    }

    /** Clear in the middle, thick at the edges, and uneven all the way round (made once). */
    private static void make() {
        if (haze != null) return;
        NativeImage img = new NativeImage(W, H, false);
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            double u = (x + 0.5) / W * 2 - 1, v = (y + 0.5) / H * 2 - 1, round = Math.atan2(v, u);
            double r = Math.pow(Math.pow(Math.abs(u), 2.6) + Math.pow(Math.abs(v), 2.6), 1 / 2.6);
            r += 0.05 * Math.sin(round * 5 + 0.7) + 0.035 * Math.sin(round * 9 + 2.1) + 0.02 * Math.sin(round * 17);
            double a = Mth.clamp((r - 0.52) / 0.62, 0, 1);
            img.setPixelRGBA(x, y, (int) (255 * a * a * (3 - 2 * a)) << 24 | 0xFFFFFF);
        }
        haze = new DynamicTexture(img);
        haze.setFilter(true, false); // (stretched over the whole screen: smooth, not blocks)
        Minecraft.getInstance().getTextureManager().register(HAZE, haze);
    }
}
