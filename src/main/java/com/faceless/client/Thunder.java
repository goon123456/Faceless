package com.faceless.client;

import com.faceless.registry.ModSounds;
import com.faceless.world.Storms;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import org.joml.Matrix4f;

/**
 * Thunder and far lightning. A stroke of lightning a long way off (the server says where: world/Storms) is first a
 * flicker in that part of the sky, which lights the fog and the rain and throws whatever stands between into
 * silhouette; and then, when the sound has had time to get here (it goes 343 metres a second: seventeen blocks a
 * tick), the thunder: a crack and a boom from a couple of hundred blocks, a boom that rolls from further, only a long
 * low rumble from a mile off, each quieter the further it has come. The game's own bolts keep their look and their
 * flash, but their thunder is this one too (the game's is the same roar at any distance, at the instant of the flash).
 */
public final class Thunder {
    private Thunder() {}

    /** Blocks sound travels in a tick. */
    private static final float SOUND = 17.15f;
    private static final ResourceLocation GAME_THUNDER = SoundEvents.LIGHTNING_BOLT_THUNDER.getLocation();
    private static final RandomSource RAND = RandomSource.create();

    /** One stroke of lightning: where, how far off it was when it struck, its flickers, and when its thunder gets here. */
    private static final class Stroke {
        double x, z;
        float far;
        /** Ticks since it struck; the tick its thunder arrives. */
        int age, heardAt;
        /** One of the game's own bolts (it has its own flash and its own bolt: only the thunder is ours). */
        boolean bolt;
        /** Each flicker: the tick it starts, how long it lasts, how bright (0..1). */
        final float[] start = new float[4], length = new float[4], bright = new float[4];
        int flickers;

        float glow(float partial) {
            if (bolt) return 0f;
            float t = age + partial, most = 0f;
            for (int i = 0; i < flickers; i++) {
                float in = (t - start[i]) / length[i];
                if (in >= 0f && in < 1f) most = Math.max(most, bright[i] * (1f - in * in));
            }
            return most;
        }
    }

    private static final List<Stroke> STROKES = new ArrayList<>();
    /** The world's own setting (the server's word). */
    private static boolean wanted = true;
    /** How bright the sky is lit by far lightning just now (0..1, and last tick's), and which way the brightest of it lies. */
    private static float flash, flashO, towardX, towardZ;
    @javax.annotation.Nullable private static ClientLevel world;

    public static void fromServer(boolean thunder) {
        wanted = thunder;
    }

    /** How much far lightning is lighting things up just now, 0..1. */
    public static float flash(float partial) {
        return Mth.lerp(partial, flashO, flash);
    }

    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        STROKES.clear();
        flash = flashO = 0f;
    }

    /** Lightning has struck far off, there (the server's word). */
    public static void strike(double x, double z, int seed) {
        add(x, z, seed, false);
    }

    /** False if it can't be taken on (too many at once, too far off to matter). */
    private static boolean add(double x, double z, int seed, boolean bolt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || STROKES.size() > 24) return false;
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        double dx = x - eye.x, dz = z - eye.z;
        float far = (float) Math.sqrt(dx * dx + dz * dz);
        if (far > Storms.REACH) return false;
        Stroke s = new Stroke();
        s.x = x;
        s.z = z;
        s.far = far;
        s.bolt = bolt;
        s.heardAt = Math.max(1, Math.round(far / SOUND));
        // its flickers: one hard, then one to three more, quick, weaker or not (the same for everyone: from the server's seed)
        RandomSource r = RandomSource.create(seed);
        float fades = Mth.clamp(1.12f - far / 2600f * 0.85f, 0.22f, 1f); // (dimmer for being further off)
        s.flickers = 2 + r.nextInt(3);
        float at = 0f;
        for (int i = 0; i < s.flickers; i++) {
            s.start[i] = at;
            s.length[i] = 2f + r.nextFloat() * (i == 0 ? 2.5f : 4f);
            s.bright[i] = fades * (i == 0 ? 1f : 0.35f + r.nextFloat() * 0.65f);
            at += s.length[i] * (0.5f + r.nextFloat() * 0.5f) + r.nextInt(5);
        }
        STROKES.add(s);
        return true;
    }

    /** The game's own thunder is about to be heard (one of its bolts has struck): not yet, and not that roar. */
    public static void onPlaySound(PlaySoundEvent event) {
        SoundInstance sound = event.getSound();
        if (!wanted || sound == null || !GAME_THUNDER.equals(sound.getLocation())) return;
        // (only a bolt's own thunder: the same sound played on purpose, by a command or a map or another mod, is left alone)
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || sound.getSource() != SoundSource.WEATHER || sound.isRelative()) return;
        net.minecraft.world.phys.AABB by = new net.minecraft.world.phys.AABB(sound.getX() - 1.5, sound.getY() - 3, sound.getZ() - 1.5, sound.getX() + 1.5, sound.getY() + 3, sound.getZ() + 1.5);
        if (mc.level.getEntitiesOfClass(net.minecraft.world.entity.LightningBolt.class, by).isEmpty()) return;
        if (add(sound.getX(), sound.getZ(), RAND.nextInt(), true)) event.setSound(null);
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) {
            STROKES.clear();
            flash = flashO = 0f;
            return;
        }
        if (level != world) { // (somewhere else now: that storm's lightning didn't come along)
            world = level;
            STROKES.clear();
            flash = flashO = 0f;
        }
        if (mc.isPaused()) return;
        flashO = flash;
        float most = 0f;
        for (int i = STROKES.size() - 1; i >= 0; i--) {
            Stroke s = STROKES.get(i);
            s.age++;
            float glow = s.glow(0f);
            if (glow > most) {
                most = glow;
                Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
                double dx = s.x - eye.x, dz = s.z - eye.z, d = Math.max(1.0, Math.sqrt(dx * dx + dz * dz));
                towardX = (float) (dx / d);
                towardZ = (float) (dz / d);
            }
            // one near enough lights the whole sky, as the game's own does (and the world with it)
            if (!s.bolt && s.far < 340f && !mc.options.hideLightningFlash().get()) {
                for (int k = 0; k < s.flickers; k++) if (s.age == Math.round(s.start[k]) + 1 && s.bright[k] > 0.5f) level.setSkyFlashTime(2);
            }
            if (s.age == s.heardAt) heard(mc, s);
            if (s.age > s.heardAt && s.age > 40) STROKES.remove(i);
        }
        // (no flickering at all for those who've asked the game for none; and none where there's no sky to see it in)
        flash = mc.options.hideLightningFlash().get() || !seen(mc) ? 0f : most;
    }

    /** Can lightning be seen from where the camera is: under a sky, not in lava or snow or struck blind, not in a tape or a nightmare. */
    private static boolean seen(Minecraft mc) {
        ClientLevel level = mc.level;
        if (level == null || mc.player == null || !level.dimensionType().hasSkyLight() || level.dimensionType().hasCeiling()) return false;
        if (FootageReplay.playing() || NightmareClient.active() || com.faceless.haunt.DeadForest.isForest(level)) return false;
        if (mc.player.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS) || mc.player.hasEffect(net.minecraft.world.effect.MobEffects.DARKNESS)) return false;
        net.minecraft.world.level.material.FogType in = mc.gameRenderer.getMainCamera().getFluidInCamera();
        return in == net.minecraft.world.level.material.FogType.NONE || in == net.minecraft.world.level.material.FogType.WATER;
    }

    /** Its thunder gets here: what kind, and how loud, by how far it has come. */
    private static void heard(Minecraft mc, Stroke s) {
        SoundEvent what;
        float volume, pitch;
        if (s.far < 220f) {
            what = ModSounds.THUNDER_CLOSE.get();
            volume = 1f;
            pitch = 0.94f + RAND.nextFloat() * 0.1f;
        } else if (s.far < 800f) {
            what = ModSounds.THUNDER_MID.get();
            volume = Mth.lerp((s.far - 220f) / 580f, 0.95f, 0.6f);
            pitch = 0.9f + RAND.nextFloat() * 0.12f;
        } else {
            what = ModSounds.THUNDER_FAR.get();
            volume = Mth.lerp(Mth.clamp((s.far - 800f) / 1800f, 0f, 1f), 0.6f, 0.2f);
            pitch = 0.84f + RAND.nextFloat() * 0.14f;
        }
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        // under a roof it comes through the walls: duller (and Sound Physics does the rest, by where it's played from)
        if (mc.level != null && !mc.level.canSeeSky(BlockPos.containing(eye))) volume *= 0.75f;
        // from its own direction, a little way off and overhead (its loudness is worked out here, not by how far that is)
        double dx = s.x - eye.x, dz = s.z - eye.z, d = Math.max(1.0, Math.sqrt(dx * dx + dz * dz));
        double out = Math.min(d, 28.0);
        mc.getSoundManager().play(new Roll(what, volume, pitch, dx / d * out, 14, dz / d * out));
    }

    /** A roll of thunder: it stays the same way off from you however you move while it lasts (it's a mile away, not a spot beside you). */
    private static final class Roll extends net.minecraft.client.resources.sounds.AbstractTickableSoundInstance {
        private final double offX, offY, offZ;

        Roll(SoundEvent what, float volume, float pitch, double offX, double offY, double offZ) {
            super(what, SoundSource.WEATHER, RAND);
            this.volume = volume;
            this.pitch = pitch;
            this.attenuation = SoundInstance.Attenuation.NONE;
            this.offX = offX;
            this.offY = offY;
            this.offZ = offZ;
            tick();
        }

        @Override
        public void tick() {
            Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            x = eye.x + offX;
            y = eye.y + offY;
            z = eye.z + offZ;
        }
    }

    // ================================================================ the light of it

    /** The fog lights up with it: most of all the way the lightning lies, so whatever stands that way is a black shape against it. */
    public static void onFogColor(ViewportEvent.ComputeFogColor event) {
        float now = flash((float) event.getPartialTick());
        if (now <= 0.01f) return;
        Vec3 look = new Vec3(event.getCamera().getLookVector());
        float facing = Mth.clamp((float) (look.x * towardX + look.z * towardZ) * 0.5f + 0.5f, 0f, 1f);
        Minecraft mc = Minecraft.getInstance();
        // (down a cave no sky gets in, and no lightning either)
        float sky = mc.level == null ? 0f : mc.level.getBrightness(net.minecraft.world.level.LightLayer.SKY, event.getCamera().getBlockPosition()) / 15f;
        float k = now * sky * (0.18f + 0.5f * facing * facing);
        event.setRed(Mth.lerp(k, event.getRed(), 0.74f));
        event.setGreen(Mth.lerp(k, event.getGreen(), 0.79f));
        event.setBlue(Mth.lerp(k, event.getBlue(), 0.92f));
    }

    /** The glow itself, on the sky that way: drawn straight after the sky, so the land and everything on it stands in front of it. */
    public static void onRenderStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY || STROKES.isEmpty() || flash <= 0f && flashO <= 0f) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 eye = event.getCamera().getPosition();
        Matrix4f turn = event.getModelViewMatrix();
        BufferBuilder buffer = null;
        for (Stroke s : STROKES) {
            float glow = s.glow(partial);
            if (glow <= 0.01f) continue;
            double dx = s.x - eye.x, dz = s.z - eye.z, d = Math.max(1.0, Math.sqrt(dx * dx + dz * dz));
            float ax = (float) (dx / d), az = (float) (dz / d);
            // a wide low bloom on the horizon that way (wider and higher the nearer it is), as triangles from its heart out to nothing
            float wide = Mth.lerp(Mth.clamp(s.far / 2600f, 0f, 1f), 95f, 55f), high = wide * 0.55f, lift = Mth.lerp(Mth.clamp(s.far / 2600f, 0f, 1f), 26f, 9f);
            float cx = ax * 100f, cy = lift, cz = az * 100f;
            if (buffer == null) buffer = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
            float a = Math.min(1f, glow) * 0.55f;
            int rim = 14;
            for (int i = 0; i < rim; i++) {
                float t0 = (float) (i * Math.PI * 2 / rim), t1 = (float) ((i + 1) * Math.PI * 2 / rim);
                buffer.addVertex(turn, cx, cy, cz).setColor(0.80f, 0.86f, 1f, a);
                // (across is at right angles to the way it lies: -az, ax)
                buffer.addVertex(turn, cx - az * Mth.cos(t0) * wide, cy + Mth.sin(t0) * high, cz + ax * Mth.cos(t0) * wide).setColor(0.62f, 0.70f, 1f, 0f);
                buffer.addVertex(turn, cx - az * Mth.cos(t1) * wide, cy + Mth.sin(t1) * high, cz + ax * Mth.cos(t1) * wide).setColor(0.62f, 0.70f, 1f, 0f);
            }
        }
        if (buffer == null) return;
        MeshData mesh = buffer.build();
        if (mesh == null) return;
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        RenderSystem.depthMask(false); // (the sky has left nothing in front of it: the land, drawn next, will stand over it)
        RenderSystem.disableCull();
        BufferUploader.drawWithShader(mesh);
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }
}
