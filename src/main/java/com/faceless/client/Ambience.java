package com.faceless.client;

import com.faceless.entity.FacelessEntity;
import com.faceless.registry.ModSounds;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * The mood, on your side of the game. All of it follows how far the haunting has got with you (a number the world
 * sends: nothing on the first day, everything by the end), so it builds.
 *
 * <ul>
 * <li>The game's own cheerful music gives way to his everywhere, once it's well on (see AmbientMusic).</li>
 * <li>Your breathing, when you're frightened (the heartbeat is its own thing: see Heartbeat).</li>
 * <li>In the pitch dark, after a while, things: a drip, something shifting, a step that isn't yours.</li>
 * <li>Fog comes in at night, and closes in round you.</li>
 * <li>When he's close: every light burns low and gutters; your breath shows; frost creeps in at the edges.</li>
 * </ul>
 */
public final class Ambience {
    private Ambience() {}

    private static final RandomSource RAND = RandomSource.create();
    /** How far the haunting has got with you, 0..1. */
    private static float level;
    private static float fog, cold;
    private static int darkFor, untilDark, untilBreath, untilMist;

    public static void level(int percent) {
        level = Mth.clamp(percent / 100f, 0f, 1f);
    }

    public static float level() {
        return level;
    }

    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        level = fog = cold = 0f;
        darkFor = 0;
        Darkness.lightsLow(1f);
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.isPaused()) return;
        double near = 999;
        for (FacelessEntity him : mc.level.getEntitiesOfClass(FacelessEntity.class, player.getBoundingBox().inflate(32), CamcorderView::canSee)) {
            if (him.getId() >= 0) near = Math.min(near, him.distanceTo(player));
        }
        float fear = Heartbeat.fear();

        // ---- your breath: short and quick when you're frightened
        if (fear > 0.35f && --untilBreath <= 0) {
            untilBreath = Math.round(Mth.lerp(fear, 70f, 26f));
            mc.getSoundManager().play(SimpleSoundInstance.forUI(ModSounds.BREATH.get(), 1.1f + 0.25f * fear, 0.15f + 0.4f * fear));
        }

        // ---- every light burns low while he's near, and gutters
        float low = near < 22 ? 0.42f + 0.2f * (float) (near / 22) + (RAND.nextInt(9) == 0 ? -0.18f : 0f) + 0.05f * Mth.sin(player.tickCount * 0.9f) : 1f;
        Darkness.lightsLow(low);

        // ---- the cold that comes with him: your breath shows, and frost at the edges of what you see
        cold += ((near < 14 ? 1f : 0f) - cold) * 0.03f;
        if (cold > 0.25f && --untilMist <= 0) {
            untilMist = 46 + RAND.nextInt(20);
            Vec3 mouth = player.getEyePosition().add(player.getViewVector(1f).scale(0.45)).add(0, -0.18, 0);
            Vec3 out = player.getViewVector(1f).scale(0.03);
            for (int i = 0; i < 4; i++) {
                mc.level.addParticle(ParticleTypes.POOF, mouth.x + (RAND.nextDouble() - 0.5) * 0.08, mouth.y + (RAND.nextDouble() - 0.5) * 0.05,
                        mouth.z + (RAND.nextDouble() - 0.5) * 0.08, out.x, 0.004, out.z);
            }
        }

        // ---- fog, at night, out of doors: thicker the further on it's got
        boolean night = mc.level.getSkyDarken(1f) < 0.5f && mc.level.dimensionType().hasSkyLight();
        boolean outside = mc.level.getBrightness(LightLayer.SKY, BlockPos.containing(player.getEyePosition())) > 4;
        fog += ((night && outside && level > 0.15f ? level : 0f) - fog) * 0.01f;
        if (fog < 0.003f) fog = 0f;

        // ---- in the pitch dark, after a while, you start to hear things
        BlockPos eye = BlockPos.containing(player.getEyePosition());
        boolean black = Darkness.active() && Darkness.keeps(mc.level.getBrightness(LightLayer.BLOCK, eye), mc.level.getBrightness(LightLayer.SKY, eye)) < 0.04f;
        darkFor = black ? darkFor + 1 : 0;
        if (darkFor > 20 * 8 && level > 0.05f && --untilDark <= 0) {
            untilDark = (int) ((20 * 9 + RAND.nextInt(20 * 16)) / (0.5f + level));
            fromTheDark(mc, player);
        }
    }

    private static void fromTheDark(Minecraft mc, LocalPlayer player) {
        Vec3 look = player.getViewVector(1f).multiply(1, 0, 1).normalize();
        Vec3 behind = player.position().subtract(look.scale(3 + RAND.nextInt(4))).add(0, 1, 0);
        Vec3 off = player.position().add(Vec3.directionFromRotation(0, RAND.nextFloat() * 360f).scale(6 + RAND.nextInt(10))).add(0, RAND.nextInt(3), 0);
        switch (RAND.nextInt(7)) {
            case 0 -> at(mc, off, SoundEvents.POINTED_DRIPSTONE_DRIP_WATER, 0.9f, 0.8f);
            case 1 -> at(mc, off, SoundEvents.STONE_STEP, 0.5f, 0.6f);                 // something shifting
            case 2 -> at(mc, off, SoundEvents.GRAVEL_FALL, 0.5f, 0.7f);                // grit coming down
            case 3 -> at(mc, behind, ModSounds.FOOTSTEP.get(), 0.6f, 0.9f);            // a step that isn't yours
            case 4 -> at(mc, off, ModSounds.TWIG.get(), 0.7f, 0.8f);
            case 5 -> at(mc, behind, ModSounds.BREATH.get(), 0.35f, 0.8f);
            default -> at(mc, off, ModSounds.FLOOR_CREAK.get(), 0.5f, 0.8f);
        }
    }

    private static void at(Minecraft mc, Vec3 pos, SoundEvent sound, float volume, float pitch) {
        mc.level.playLocalSound(pos.x, pos.y, pos.z, sound, SoundSource.HOSTILE, volume, pitch + RAND.nextFloat() * 0.15f, false);
    }

    public static void onRenderFog(ViewportEvent.RenderFog event) {
        if (fog <= 0f || event.getMode() != net.minecraft.client.renderer.FogRenderer.FogMode.FOG_TERRAIN) return;
        float reach = Mth.lerp(fog, 150f, 26f), far = event.getFarPlaneDistance();
        if (far <= reach) return;
        event.setFarPlaneDistance(reach);
        event.setNearPlaneDistance(Math.min(event.getNearPlaneDistance(), reach * (1f - 0.8f * fog)));
        event.setCanceled(true);
    }

    /** Frost, creeping in from the edges of the screen. */
    public static void render(GuiGraphics g, DeltaTracker delta) {
        if (cold < 0.05f) return;
        int w = g.guiWidth(), h = g.guiHeight(), bands = 10;
        for (int k = 0; k < bands; k++) {
            float t = (k + 1f) / bands;
            int a = (int) (255 * cold * 0.05f * t * t * 3f);
            int inset = (int) ((1f - t) * Math.min(w, h) * 0.22f);
            int c = Math.min(255, a) << 24 | 0xD8ECF4;
            g.fill(0, 0, w, inset == 0 ? 2 : inset / 3, c);
            g.fill(0, h - (inset == 0 ? 2 : inset / 3), w, h, c);
            g.fill(0, 0, inset == 0 ? 2 : inset / 3, h, c);
            g.fill(w - (inset == 0 ? 2 : inset / 3), 0, w, h, c);
        }
    }
}
