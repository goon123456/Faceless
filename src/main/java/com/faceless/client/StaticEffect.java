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
    private static final int NOISE_SIZE = 512, VIEW_W = 192, VIEW_H = 108;
    private static final RandomSource RAND = RandomSource.create();

    /** Seconds of staring until the static is at full strength. */
    private static final float SECONDS_TO_FULL = 8f;
    /** Seconds for the built-up static to drain after you look away. */
    private static final float SECONDS_TO_DRAIN = 4f;

    private static float level, prevLevel;
    /** 0..1: how long you have been staring. Builds while looking, drains slowly after. */
    private static float stareProgress;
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
    private static int sickStaticTicks, tremorTicks, tremorAge;
    /** Ticks since the last cough. */
    private static int coughAge = 100;
    /** Ticks until the hiss is tried again, if it couldn't be played (its volume's all the way down). */
    private static int hissWait;

    /** From the sickness packet: 0 a cough, 1 static for {@code ticks}, 2 shaking hands for {@code ticks}, 3 a fever this hot (0..100). */
    public static void sick(int what, int ticks) {
        switch (what) {
            case 0 -> coughAge = 0;
            case 1 -> sickStaticTicks = Math.max(sickStaticTicks, ticks);
            case 2 -> {
                if (tremorTicks <= 0) tremorAge = 0;
                tremorTicks = Math.max(tremorTicks, ticks);
            }
            case 3 -> Fever.set(ticks);
            default -> {}
        }
    }

    /** Called from the jumpscare packet: his face, one way or another (see Jumpscares). */
    public static void jumpscare(int strength) {
        Jumpscares.start(strength);
    }

    /** The static, all at once (his face is on the screen). */
    public static void spike() {
        level = 1f;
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
            return;
        }
        if (mc.isPaused()) return;

        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1f).normalize();
        float target = 0f;
        boolean staring = false;

        // Him, and anyone who has become him.
        java.util.List<net.minecraft.world.entity.Entity> sources = new java.util.ArrayList<>(
                mc.level.getEntitiesOfClass(FacelessEntity.class, player.getBoundingBox().inflate(96), f -> f.scare == null && CamcorderView.canSee(f)));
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
                        mc.getSoundManager().play(SimpleSoundInstance.forUI(ModSounds.SIGHTING_STING.get(), 1.0f, 0.7f));
                    }
                }
            }
            float distFactor = (float) Mth.clamp(1.25 - dist / 70.0, 0.5, 1.0);
            // First glance: a faint crackle. Keep looking and it swallows the screen.
            float stareFactor = 0.12f + 0.88f * stareProgress * stareProgress;
            float seen = lookFactor * distFactor * stareFactor;
            // (waving at you, beckoning, with a child by the hand: he wants you to see; only a crackle, then)
            if (f instanceof FacelessEntity him && him.gesture() != FacelessEntity.Gesture.NONE) seen = Math.min(seen, 0.22f);
            // (with somebody else, and he hasn't noticed you yet)
            if (f instanceof FacelessEntity him && him.elsewhere()) seen = Math.min(seen, 0.05f);
            target = Math.max(target, near + seen);
        }

        if (DevTune.get("nostatic", 0f) > 0f) target = 0f; // (dev only: for pictures of him)
        if (blackoutTicks > 0) blackoutTicks--;
        if (sickStaticTicks > 0) {
            sickStaticTicks--;
            target = Math.max(target, 0.22f + 0.1f * RAND.nextFloat());
        }
        if (tremorTicks > 0) {
            tremorTicks--;
            tremorAge++;
        }
        if (coughAge < 100) coughAge++;
        if (mc.screen instanceof PageScreen) target = Math.max(target, 0.12f); // the page hisses

        stareProgress = staring
                ? Math.min(1f, stareProgress + 1f / (SECONDS_TO_FULL * 20f))
                : Math.max(0f, stareProgress - 1f / (SECONDS_TO_DRAIN * 20f));

        level += (target - level) * (target > level ? 0.25f : 0.1f);
        if (level < 0.004f) level = 0f;

        if (hissWait > 0) hissWait--;
        if (level > 0.02f && hissWait == 0 && (loopSound == null || !mc.getSoundManager().isActive(loopSound))) {
            hissWait = 20;
            loopSound = new StaticLoopSound();
            mc.getSoundManager().play(loopSound);
        }
        if (SPOTTED.size() > 64) SPOTTED.clear();
    }

    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        float partial = (float) event.getPartialTick();
        if (coughAge < 14) event.setPitch(event.getPitch() + coughJolt(coughAge + partial)); // a cough: the head jerks forward
        if (tremorTicks > 0) {
            // hands (and everything) shaking, just a little: a quick, uneven tremble, the same however fast the game's drawn,
            // coming on and dying away
            float t = tremorAge + partial, k = Mth.clamp(t / 6f, 0f, 1f) * Mth.clamp((tremorTicks - partial) / 10f, 0f, 1f);
            event.setYaw(event.getYaw() + tremble(t, 0f) * 0.2f * k);
            event.setPitch(event.getPitch() + tremble(t, 40f) * 0.2f * k);
            event.setRoll(event.getRoll() + tremble(t, 90f) * 0.24f * k);
        }
        float s = level * level;
        if (s < 0.01f) return;
        event.setRoll(event.getRoll() + (RAND.nextFloat() - 0.5f) * 4f * s);
        event.setYaw(event.getYaw() + (RAND.nextFloat() - 0.5f) * 0.8f * s);
        event.setPitch(event.getPitch() + (RAND.nextFloat() - 0.5f) * 0.8f * s);
    }

    /** How far (degrees) a cough throws the head forward, {@code t} ticks after it: at once, then easing back. */
    private static float coughJolt(float t) {
        return 3.5f * (t < 1f ? t * t * (3f - 2f * t) : (float) Math.pow(0.55, t - 1f));
    }

    /** About nine shakes a second, never quite even (-1 .. 1). */
    private static float tremble(float t, float apart) {
        return 0.6f * Mth.sin(t * 2.83f + apart) + 0.4f * Mth.sin(t * 1.91f + apart * 1.7f) * Mth.sin(t * 0.37f + apart);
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
        if (lv <= 0.01f) return;

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        // Vignette closing in.
        int edge = (int) (Mth.clamp(lv, 0f, 1f) * 140) << 24;
        g.fillGradient(0, 0, w, h / 3, edge, 0);
        g.fillGradient(0, h - h / 3, w, h, 0, edge);

        // Static noise. fill() turns blending off after it draws, so it must be switched
        // back on here or the noise is drawn as a solid, opaque layer.
        drawNoise(g, Mth.clamp(lv * 0.8f, 0f, 0.8f));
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
        makeNoise();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.setColor(1f, 1f, 1f, alpha);
        g.blit(NOISE, 0, 0, g.guiWidth(), g.guiHeight(), RAND.nextInt(NOISE_SIZE - VIEW_W), RAND.nextInt(NOISE_SIZE - VIEW_H),
                VIEW_W, VIEW_H, NOISE_SIZE, NOISE_SIZE);
        g.setColor(1f, 1f, 1f, 1f);
    }

    /** The static: one big sheet of it, made once. Every frame shows some other part of it, so it's never the same twice. */
    private static void makeNoise() {
        if (noiseTexture != null) return;
        NativeImage img = new NativeImage(NOISE_SIZE, NOISE_SIZE, false);
        for (int y = 0; y < NOISE_SIZE; y++) {
            int rowBias = RAND.nextInt(8) == 0 ? -60 : 0; // dark scanlines
            for (int x = 0; x < NOISE_SIZE; x++) {
                int v = Mth.clamp(RAND.nextInt(256) + rowBias, 0, 255);
                img.setPixelRGBA(x, y, 0xFF000000 | (v << 16) | (v << 8) | v);
            }
        }
        noiseTexture = new DynamicTexture(img); // (sends it to the graphics card)
        Minecraft.getInstance().getTextureManager().register(NOISE, noiseTexture);
    }
}
