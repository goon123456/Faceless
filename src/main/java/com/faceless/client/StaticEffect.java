package com.faceless.client;

import com.faceless.Faceless;
import com.faceless.entity.FacelessEntity;
import com.faceless.registry.ModSounds;
import com.mojang.blaze3d.platform.NativeImage;
import java.util.HashSet;
import java.util.Set;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * The static. Looking at him fills your screen with noise, shakes the camera
 * and narrows your vision - and the longer you stare, the worse it gets.
 */
public final class StaticEffect {
    private static final ResourceLocation NOISE = Faceless.id("dynamic/static_noise");
    private static final ResourceLocation FACE = Faceless.id("textures/misc/jumpscare_face.png");
    private static final int NOISE_W = 224, NOISE_H = 140, VIEW_W = 192, VIEW_H = 108;
    private static final RandomSource RAND = RandomSource.create();

    /** Seconds of staring until the static is at full strength. */
    private static final float SECONDS_TO_FULL = 8f;
    /** Seconds for the built-up static to drain after you look away. */
    private static final float SECONDS_TO_DRAIN = 4f;

    private static float level, prevLevel;
    /** 0..1: how long you have been staring. Builds while looking, drains slowly after. */
    private static float stareProgress;
    private static int jumpscareTicks;
    private static DynamicTexture noiseTexture;

    private StaticEffect() {}

    private static StaticLoopSound loopSound;
    private static final Set<Integer> SPOTTED = new HashSet<>();

    public static float level() {
        return level;
    }

    /** 0..1: how long you've been staring at him (fills up over a few seconds of looking). */
    public static float stare() {
        return stareProgress;
    }

    private static int blackoutTicks;
    /** The sickness: static for a while; a cough's jolt (degrees, dying away); shaking hands for a while. */
    private static int sickStaticTicks, tremorTicks;
    private static float coughKick;

    /** From the sickness packet: 0 a cough, 1 static for {@code ticks}, 2 shaking hands for {@code ticks}. */
    public static void sick(int what, int ticks) {
        switch (what) {
            case 0 -> coughKick = 3.5f;
            case 1 -> sickStaticTicks = Math.max(sickStaticTicks, ticks);
            case 2 -> tremorTicks = Math.max(tremorTicks, ticks);
            default -> {}
        }
    }

    /** Called from the jumpscare packet. */
    public static void jumpscare(int strength) {
        jumpscareTicks = 20 + strength * 6;
        level = 1f;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof PageScreen) mc.setScreen(null); // he doesn't wait for you to finish reading
        mc.getSoundManager().play(SimpleSoundInstance.forUI(ModSounds.JUMPSCARE.get(), 1.0f, 1.0f));
    }

    /** Called from the blackout packet. */
    public static void blackout(int ticks) {
        blackoutTicks = ticks;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof PageScreen) mc.setScreen(null);
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        prevLevel = level;
        if (player == null || mc.level == null) {
            level = 0f;
            stareProgress = 0f;
            PageCounter.update(0, false); // left the world
            jumpscareTicks = 0;
            return;
        }
        if (mc.isPaused()) return;

        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1f).normalize();
        float target = 0f;
        boolean staring = false;

        // Him, and anyone who has become him.
        java.util.List<net.minecraft.world.entity.Entity> sources = new java.util.ArrayList<>(
                mc.level.getEntitiesOfClass(FacelessEntity.class, player.getBoundingBox().inflate(96), CamcorderView::canSee));
        for (net.minecraft.world.entity.player.Player other : mc.level.players()) {
            if (other != player && !other.isSpectator() && FacelessPlayers.contains(other.getUUID())
                    && other.distanceToSqr(player) < 96 * 96) {
                sources.add(other);
            }
        }
        for (net.minecraft.world.entity.Entity f : sources) {
            Vec3 to = new Vec3(f.getX(), f.getY() + 2.2, f.getZ()).subtract(eye);
            double dist = to.length();
            double dot = to.normalize().dot(look);

            float near = dist < 28 ? 0.04f : 0f; // a faint crackle just from being near
            if (ForestClient.inForest() && dist < 30) {
                near = (float) (1.0 - dist / 30.0) * 0.4f; // in the forest, his nearness alone fills the air with static
            }
            float lookFactor = 0f;
            if (dot > 0.85 && player.hasLineOfSight(f)) {
                lookFactor = (float) ((dot - 0.85) / 0.15);
                if (dot > 0.95) {
                    staring = true;
                    if (SPOTTED.add(f.getId())) {
                        // The moment you first notice him.
                        mc.getSoundManager().play(SimpleSoundInstance.forUI(ModSounds.SIGHTING_STING.get(), 1.0f, 0.8f));
                    }
                }
            }
            float distFactor = (float) Mth.clamp(1.25 - dist / 70.0, 0.5, 1.0);
            // First glance: a faint crackle. Keep looking and it swallows the screen.
            float stareFactor = 0.12f + 0.88f * stareProgress * stareProgress;
            float seen = lookFactor * distFactor * stareFactor;
            // (waving at you, beckoning, with a child by the hand: he wants you to see; only a crackle, then)
            if (f instanceof FacelessEntity him && him.gesture() != FacelessEntity.Gesture.NONE) seen = Math.min(seen, 0.22f);
            target = Math.max(target, near + seen);
        }

        if (DevTune.get("nostatic", 0f) > 0f) target = 0f; // (dev only: for pictures of him)
        if (blackoutTicks > 0) blackoutTicks--;
        if (sickStaticTicks > 0) {
            sickStaticTicks--;
            target = Math.max(target, 0.22f + 0.1f * RAND.nextFloat());
        }
        if (tremorTicks > 0) tremorTicks--;
        coughKick *= 0.55f;
        if (coughKick < 0.05f) coughKick = 0f;
        if (mc.screen instanceof PageScreen) target = Math.max(target, 0.12f); // the page hisses

        stareProgress = staring
                ? Math.min(1f, stareProgress + 1f / (SECONDS_TO_FULL * 20f))
                : Math.max(0f, stareProgress - 1f / (SECONDS_TO_DRAIN * 20f));
        if (jumpscareTicks > 0) {
            jumpscareTicks--;
            target = 1f;
        }

        level += (target - level) * (target > level ? 0.25f : 0.1f);
        if (level < 0.004f) level = 0f;

        if (level > 0.02f && (loopSound == null || !mc.getSoundManager().isActive(loopSound))) {
            loopSound = new StaticLoopSound();
            mc.getSoundManager().play(loopSound);
        }
        if (SPOTTED.size() > 64) SPOTTED.clear();
    }

    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (coughKick > 0f) event.setPitch(event.getPitch() + coughKick); // a cough: the head jerks forward
        if (tremorTicks > 0) {
            // hands (and everything) shaking, just a little
            event.setYaw(event.getYaw() + (RAND.nextFloat() - 0.5f) * 0.5f);
            event.setPitch(event.getPitch() + (RAND.nextFloat() - 0.5f) * 0.5f);
            event.setRoll(event.getRoll() + (RAND.nextFloat() - 0.5f) * 0.6f);
        }
        float s = level * level;
        if (s < 0.01f) return;
        event.setRoll(event.getRoll() + (RAND.nextFloat() - 0.5f) * 4f * s);
        event.setYaw(event.getYaw() + (RAND.nextFloat() - 0.5f) * 0.8f * s);
        event.setPitch(event.getPitch() + (RAND.nextFloat() - 0.5f) * 0.8f * s);
    }

    public static void onComputeFov(ViewportEvent.ComputeFov event) {
        if (level > 0.02f) event.setFOV(event.getFOV() * (1.0 - 0.14 * level));
    }

    public static void render(GuiGraphics g, DeltaTracker delta) {
        int w = g.guiWidth(), h = g.guiHeight();
        if (blackoutTicks > 0) {
            int a = blackoutTicks > 40 ? 255 : (int) (255 * blackoutTicks / 40f);
            g.fill(0, 0, w, h, a << 24);
            if (blackoutTicks > 40) return;
        }

        float lv = Mth.lerp(delta.getGameTimeDeltaPartialTick(true), prevLevel, level);
        if (lv <= 0.01f && jumpscareTicks <= 0) return;

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        // Vignette closing in.
        int edge = (int) (Mth.clamp(lv, 0f, 1f) * 140) << 24;
        g.fillGradient(0, 0, w, h / 3, edge, 0);
        g.fillGradient(0, h - h / 3, w, h, 0, edge);

        // Jumpscare face.
        if (jumpscareTicks > 0 && RAND.nextFloat() < 0.85f) {
            int size = (int) (h * (1.05f + RAND.nextFloat() * 0.12f));
            int x = (w - size) / 2 + RAND.nextInt(9) - 4;
            int y = (h - size) / 2 + RAND.nextInt(9) - 4;
            g.fill(0, 0, w, h, 0xFF000000);
            g.blit(FACE, x, y, size, size, 0f, 0f, 128, 128, 128, 128);
        }

        // Static noise. fill() turns blending off after it draws, so it must be switched
        // back on here or the noise is drawn as a solid, opaque layer.
        drawNoise(g, Mth.clamp(lv * 0.8f, 0f, jumpscareTicks > 0 ? 0.35f : 0.8f));
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        // Signal tearing.
        if (lv > 0.4f && RAND.nextInt(3) == 0) {
            int bars = 1 + RAND.nextInt(1 + (int) (lv * 3));
            for (int i = 0; i < bars; i++) {
                int y = RAND.nextInt(h);
                int bh = 1 + RAND.nextInt(1 + (int) (lv * 3));
                int shade = RAND.nextBoolean() ? 0x000000 : 0xDDDDDD;
                g.fill(0, y, w, y + bh, ((int) (lv * 80) << 24) | shade);
            }
        }
        RenderSystem.disableBlend();
    }

    /** Full-screen static at the given opacity. Also used by the page screen. */
    public static void drawNoise(GuiGraphics g, float alpha) {
        if (alpha <= 0f) return;
        updateNoise();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.setColor(1f, 1f, 1f, alpha);
        g.blit(NOISE, 0, 0, g.guiWidth(), g.guiHeight(), RAND.nextInt(NOISE_W - VIEW_W), RAND.nextInt(NOISE_H - VIEW_H),
                VIEW_W, VIEW_H, NOISE_W, NOISE_H);
        g.setColor(1f, 1f, 1f, 1f);
    }

    private static void updateNoise() {
        if (noiseTexture == null) {
            noiseTexture = new DynamicTexture(NOISE_W, NOISE_H, false);
            Minecraft.getInstance().getTextureManager().register(NOISE, noiseTexture);
        }
        NativeImage img = noiseTexture.getPixels();
        if (img == null) return;
        for (int y = 0; y < NOISE_H; y++) {
            int rowBias = RAND.nextInt(8) == 0 ? -60 : 0; // dark scanlines
            for (int x = 0; x < NOISE_W; x++) {
                int v = Mth.clamp(RAND.nextInt(256) + rowBias, 0, 255);
                img.setPixelRGBA(x, y, 0xFF000000 | (v << 16) | (v << 8) | v);
            }
        }
        noiseTexture.upload();
    }
}
