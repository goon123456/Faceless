package com.faceless.client;

import com.faceless.Faceless;
import com.faceless.entity.FacelessEntity;
import com.faceless.registry.ModEntities;
import com.faceless.registry.ModSounds;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * His face, on your screen: never the same way twice running.
 *
 * <ul>
 * <li><b>The rush</b>: a beat of nothing, then he comes out of the dark at you and is far too close, shaking.</li>
 * <li><b>Behind you</b>: breathing at your back, and nothing else, until you turn round. (Don't, and he turns you.)</li>
 * <li><b>The grab</b>: his arms come in from the edges of what you can see, close, and wrench you round to face him.</li>
 * <li><b>The fake-out</b>: everything builds, and then stops. Nothing. Then, when you've let your breath out, he's there.</li>
 * </ul>
 *
 * Which of his faces it is changes too (see textures/misc/scare_*.png). The world asks for one with a strength (how
 * long it holds) and, if it cares, which kind (see network/JumpscarePayload); otherwise this side picks.
 */
public final class Jumpscares {
    private Jumpscares() {}

    public static final int ANY = 0, RUSH = 1, BEHIND = 2, GRAB = 3, FAKEOUT = 4;

    private static final ResourceLocation[] FACES = {Faceless.id("textures/misc/scare_blank.png"), Faceless.id("textures/misc/scare_stretched.png"),
            Faceless.id("textures/misc/scare_cracked.png"), Faceless.id("textures/misc/scare_bloody.png")};
    private static final RandomSource R = RandomSource.create();
    private static final int FAKE_ID = -99170;

    private static int kind, last, lastFace = -1;
    /** Ticks into this one; and into its last part (his face), once that's begun (-1 before). */
    private static int t, hit = -1;
    private static int strength, face, hold;
    /** Behind you: which way you faced when it began. The grab / the turn: how far round you're still to be wrenched. */
    private static float startYaw, wrench;
    /** The fake-out: when (in ticks) he comes after all. */
    private static int comesAt;
    private static long seed;
    /** How hard the picture shakes, and how far the view is punched in, just now (both die away). */
    private static float shake, punch;
    private static float shakeX, shakeY, shakeRoll;
    private static Entity fake;

    public static boolean active() {
        return kind != ANY;
    }

    /** From the world: {@code packed} is the strength (1..5 and up), and above that (packed >> 4) which kind, or 0 for any. */
    public static void start(int packed) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        if (mc.screen instanceof PageScreen) mc.setScreen(null); // he doesn't wait for you to finish reading
        end();
        strength = Math.max(1, packed & 15);
        int want = packed >> 4;
        if (want < RUSH || want > FAKEOUT) {
            // the ones that take their time are no good where something else is timed to this (the strong ones: an ending, a death)
            int[] pool = strength >= 5 ? new int[] {RUSH, RUSH, GRAB} : new int[] {RUSH, RUSH, GRAB, GRAB, BEHIND, BEHIND, FAKEOUT, FAKEOUT};
            do want = pool[R.nextInt(pool.length)]; while (want == last && R.nextInt(4) != 0);
        }
        kind = last = want;
        do face = R.nextInt(FACES.length); while (face == lastFace);
        lastFace = face;
        t = 0;
        hit = -1;
        hold = 22 + strength * 5;
        seed = R.nextLong();
        LocalPlayer p = mc.player;
        startYaw = p.getYRot();
        wrench = 0f;
        switch (kind) {
            case BEHIND -> {
                // breathing, right at your back
                Vec3 back = p.position().subtract(p.getViewVector(1f).multiply(1, 0, 1).normalize().scale(1.2)).add(0, 1.5, 0);
                at(ModSounds.BREATH.get(), back, 1.0f, 0.8f);
            }
            case FAKEOUT -> comesAt = 34 + 40 + R.nextInt(70);
            case GRAB -> sound(ModSounds.SIGHTING_STING.get(), 0.7f, 0.5f);
            default -> {}
        }
    }

    private static void end() {
        kind = ANY;
        shake = punch = 0f;
        wrench = 0f;
        if (fake != null) {
            fake.discard();
            fake = null;
        }
    }

    // ================================================================ ticking

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) {
            end();
            return;
        }
        shake *= 0.86f;
        punch *= 0.8f;
        shakeX = (R.nextFloat() - 0.5f) * 2f * shake;
        shakeY = (R.nextFloat() - 0.5f) * 2f * shake;
        shakeRoll = (R.nextFloat() - 0.5f) * 1.4f * shake;
        if (kind == ANY || mc.isPaused()) return;
        t++;
        // being wrenched round: most of what's left, each tick
        if (Math.abs(wrench) > 0.5f) {
            float step = wrench * 0.42f;
            wrench -= step;
            p.setYRot(p.getYRot() + step);
            p.setXRot(Mth.clamp(p.getXRot() * 0.7f, -60f, 60f));
            p.yRotO = p.getYRot();
        }
        switch (kind) {
            case RUSH -> {
                if (t == 3) strike(1f);
            }
            case BEHIND -> behind(mc, p);
            case GRAB -> {
                if (t == 4 || t == 7) sound(ModSounds.FOOTSTEP.get(), 0.9f, 0.5f);
                if (t == 12) {
                    // they close, and you're turned: hard
                    wrench = (new java.util.Random(seed).nextBoolean() ? 1 : -1) * (150f + R.nextFloat() * 40f);
                    shake = 6f;
                    sound(ModSounds.IMPALE_DRAG.get(), 1f, 0.7f);
                }
                if (t == 20) strike(0.9f);
            }
            case FAKEOUT -> {
                // a heart going faster and faster, the picture going bad... and then nothing at all
                if (t < 30 && (t == 1 || t == 9 || t == 15 || t == 20 || t == 24 || t == 27 || t == 29)) sound(ModSounds.HEARTBEAT.get(), 1f, 1f + t * 0.012f);
                if (t == 1) sound(ModSounds.SIGHTING_STING.get(), 0.45f, 0.5f);
                if (t == 30) mc.getSoundManager().stop(ModSounds.SIGHTING_STING.get().getLocation(), null);
                if (t == comesAt) strike(1.15f);
            }
            default -> {}
        }
        if (hit >= 0) {
            hit++;
            if (hit == 6 && fake != null) { // (the one standing there has done its work: now it's his face)
                fake.discard();
                fake = null;
            }
            if (hit > hold) end();
        } else if (t > 20 * 30) end(); // (something's gone wrong: never leave it hanging)
    }

    /** Behind you: nothing, until you've turned round (or been turned), and then he's standing in your face. */
    private static void behind(Minecraft mc, LocalPlayer p) {
        if (hit >= 0) return;
        if (t == 60 || t == 110) {
            Vec3 back = p.position().subtract(p.getViewVector(1f).multiply(1, 0, 1).normalize().scale(1.0)).add(0, 1.5, 0);
            at(ModSounds.BREATH.get(), back, 1.0f, 0.75f);
        }
        float turned = Math.abs(Mth.wrapDegrees(p.getYRot() - startYaw));
        if (t == 150 && turned < 110f) {
            wrench = Mth.wrapDegrees(startYaw + 180f - p.getYRot());
            shake = 5f;
        }
        if (turned >= 110f && Math.abs(wrench) < 20f) {
            // there
            try {
                FacelessEntity him = ModEntities.FACELESS.get().create(mc.level);
                if (him != null) {
                    Vec3 look = p.getViewVector(1f).multiply(1, 0, 1).normalize();
                    Vec3 at = p.position().add(look.scale(1.25));
                    float yaw = (float) (Mth.atan2(-look.z, -look.x) * Mth.RAD_TO_DEG) - 90f;
                    him.setId(FAKE_ID);
                    him.moveTo(at.x, p.getY(), at.z, yaw, 0f);
                    him.setYHeadRot(yaw);
                    him.yBodyRot = him.yBodyRotO = him.yHeadRotO = yaw;
                    him.setNoAi(true);
                    mc.level.addEntity(him);
                    fake = him;
                }
            } catch (RuntimeException e) {
                fake = null; // (his face alone will do)
            }
            strike(1f);
        }
    }

    /** The moment itself: the noise, the jolt, and his face from here on. */
    private static void strike(float force) {
        hit = 0;
        shake = 9f * force;
        punch = 1f;
        float pitch = 0.88f + R.nextFloat() * 0.22f;
        sound(ModSounds.JUMPSCARE.get(), 1f, pitch);
        // (the same scream again, an octave down and a hair late, under it: it lands in the chest)
        sound(ModSounds.JUMPSCARE.get(), 0.9f, pitch * 0.5f);
        sound(ModSounds.SIGHTING_STING.get(), 1f, 0.6f);
        StaticEffect.spike();
    }

    private static void sound(SoundEvent s, float volume, float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(s, pitch, volume));
    }

    private static void at(SoundEvent s, Vec3 pos, float volume, float pitch) {
        Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(s, SoundSource.HOSTILE, volume, pitch, R, pos.x, pos.y, pos.z));
    }

    // ================================================================ the view

    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (shake <= 0.05f) return;
        event.setYaw(event.getYaw() + shakeX);
        event.setPitch(event.getPitch() + shakeY);
        event.setRoll(event.getRoll() + shakeRoll);
    }

    public static void onComputeFov(ViewportEvent.ComputeFov event) {
        if (punch > 0.01f) event.setFOV(event.getFOV() * (1f - 0.22f * punch));
    }

    // ================================================================ drawing

    public static void render(GuiGraphics g, DeltaTracker delta) {
        if (kind == ANY) return;
        float pt = delta.getGameTimeDeltaPartialTick(true);
        int w = g.guiWidth(), h = g.guiHeight();
        float time = t + pt;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        if (hit < 0) {
            switch (kind) {
                case RUSH -> g.fill(0, 0, w, h, 0xFF000000); // the beat of nothing before him
                case GRAB -> {
                    float in = Mth.clamp(time / 11f, 0f, 1f);
                    dark(g, w, h, 0.25f + 0.5f * in);
                    arms(g, w, h, 1f - (1f - in) * (1f - in) * (1f - in), time);
                    if (time > 12f) g.fill(0, 0, w, h, (int) (Mth.clamp((time - 12f) / 7f, 0f, 1f) * 255) << 24);
                }
                case FAKEOUT -> {
                    if (time < 30f) {
                        float up = time / 30f;
                        dark(g, w, h, up * 0.75f);
                        StaticEffect.drawNoise(g, up * 0.45f);
                    }
                }
                case BEHIND -> dark(g, w, h, Math.min(0.3f, time / 200f)); // (it's only a little darker than it was)
                default -> {}
            }
            RenderSystem.disableBlend();
            return;
        }
        // his face
        float th = hit + pt;
        if (fake != null && th < 6f) {
            // (he's standing right there: let them see him, in the jolt, before the dark)
            dark(g, w, h, 0.5f);
            StaticEffect.drawNoise(g, 0.3f);
            RenderSystem.disableBlend();
            return;
        }
        if (th > hold - 5f) { // cut to black, and back
            g.fill(0, 0, w, h, (int) (Mth.clamp((hold - th) / 5f, 0f, 1f) * 255) << 24);
            RenderSystem.disableBlend();
            return;
        }
        g.fill(0, 0, w, h, 0xFF000000);
        float since = fake != null ? th - 6f : th;
        // out of the dark, fast, and then slowly nearer
        float come = 1f - (float) Math.pow(1f - Mth.clamp(since / 4.5f, 0f, 1f), 3);
        float scale = Mth.lerp(come, kind == GRAB ? 0.9f : 0.22f, 1.45f) + Math.max(0f, since - 4.5f) * 0.012f;
        java.util.Random jr = new java.util.Random(seed + hit * 31L);
        float jitter = (1f - Mth.clamp(since / hold, 0f, 0.7f)) * h * 0.03f;
        float jx = (jr.nextFloat() - 0.5f) * 2f * jitter, jy = (jr.nextFloat() - 0.5f) * 2f * jitter;
        float tilt = (kind == GRAB ? 14f : 0f) + (jr.nextFloat() - 0.5f) * 5f;
        ResourceLocation tex = FACES[face];
        if (jr.nextInt(9) == 0) { // a twitch: for a frame, nearer, and wrong
            scale *= 1.25f;
            tilt += (jr.nextBoolean() ? 1 : -1) * 16f;
            tex = FACES[(face + 1 + jr.nextInt(FACES.length - 1)) % FACES.length];
        }
        if (since > 1f) arms(g, w, h, Mth.clamp((since - 1f) / 8f, 0f, 1f) * 0.8f, time); // (reaching past him, round the edges)
        float size = h * scale;
        float cx = w / 2f + jx, cy = h * 0.56f + jy;
        float split = h * 0.012f * (0.4f + jr.nextFloat());
        drawFace(g, tex, cx - split, cy, size, tilt, 1f, 0.15f, 0.15f, 0.55f);
        drawFace(g, tex, cx + split, cy, size, tilt, 0.15f, 1f, 1f, 0.55f);
        drawFace(g, tex, cx, cy, size, tilt, 1f, 1f, 1f, 0.9f);
        // the moment he's there: white, for a frame
        if (since < 1.2f) g.fill(0, 0, w, h, (int) ((1f - since / 1.2f) * 170) << 24 | 0xFFFFFF);
        StaticEffect.drawNoise(g, 0.22f + 0.2f * jr.nextFloat());
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        // the picture tearing
        for (int i = jr.nextInt(4); i > 0; i--) {
            int y = jr.nextInt(h), bh = 1 + jr.nextInt(Math.max(1, h / 40));
            g.fill(0, y, w, y + bh, (jr.nextBoolean() ? 0x70000000 : 0x50DDDDDD));
        }
        dark(g, w, h, 0.55f);
        RenderSystem.disableBlend();
    }

    private static void drawFace(GuiGraphics g, ResourceLocation tex, float cx, float cy, float size, float tilt, float r, float gr, float b, float a) {
        var pose = g.pose();
        pose.pushPose();
        pose.translate(cx, cy, 0f);
        pose.mulPose(Axis.ZP.rotationDegrees(tilt));
        pose.scale(size / 256f, size / 256f, 1f);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.setColor(r, gr, b, a);
        g.blit(tex, -128, -128, 0f, 0f, 256, 256, 256, 256);
        g.setColor(1f, 1f, 1f, 1f);
        pose.popPose();
    }

    /** The edges of what you can see, closing. */
    private static void dark(GuiGraphics g, int w, int h, float amount) {
        int edge = (int) (Mth.clamp(amount, 0f, 1f) * 255) << 24;
        g.fillGradient(0, 0, w, h / 2, edge, 0);
        g.fillGradient(0, h - h / 2, w, h, 0, edge);
    }

    /** His arms, in from the edges of the screen toward the middle: {@code reach} 0 (not yet) .. 1 (closed on you). */
    private static void arms(GuiGraphics g, int w, int h, float reach, float time) {
        if (reach <= 0.01f) return;
        java.util.Random ar = new java.util.Random(seed);
        int count = 8;
        var pose = g.pose();
        for (int i = 0; i < count; i++) {
            // from somewhere round the edge
            float around = (i + ar.nextFloat() * 0.8f) / count * Mth.TWO_PI;
            float ex = w / 2f + Mth.cos(around) * w * 0.75f, ey = h / 2f + Mth.sin(around) * h * 0.85f;
            // to somewhere near the middle (not quite: round your head)
            float tx = w / 2f + Mth.cos(around + 0.5f) * h * 0.16f, ty = h / 2f + Mth.sin(around + 0.5f) * h * 0.14f;
            // bowing out on the way, and never still
            float bend = (ar.nextFloat() - 0.5f) * h * 0.9f + Mth.sin(time * 0.35f + i * 1.7f) * h * 0.05f;
            float mx = (ex + tx) / 2f - Mth.sin(around) * bend, my = (ey + ty) / 2f + Mth.cos(around) * bend;
            float thick = h * (0.06f + ar.nextFloat() * 0.05f);
            int segs = 22;
            float px = ex, py = ey;
            for (int s = 1; s <= segs; s++) {
                float f = s / (float) segs * reach, inv = 1f - f;
                float x = inv * inv * ex + 2f * inv * f * mx + f * f * tx, y = inv * inv * ey + 2f * inv * f * my + f * f * ty;
                float len = Mth.sqrt((x - px) * (x - px) + (y - py) * (y - py));
                float half = Math.max(0.6f, thick * (1f - s / (float) segs * 0.85f) / 2f);
                pose.pushPose();
                pose.translate(px, py, 0f);
                pose.mulPose(Axis.ZP.rotation((float) Mth.atan2(y - py, x - px)));
                pose.scale(len + 0.8f, half, 1f);
                g.fill(0, -1, 1, 1, 0xFF040405);
                pose.popPose();
                px = x;
                py = y;
            }
        }
    }
}
