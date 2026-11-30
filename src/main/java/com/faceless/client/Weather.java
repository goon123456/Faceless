package com.faceless.client;

import com.faceless.registry.ModParticles;
import com.faceless.registry.ModSounds;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;

/**
 * Weather you can feel. Fog that looks like fog: the far end of everything fades into the colour of the air (grey by
 * day in rain, near black at night), thicker and thinner by turns, with wisps of mist lying on the ground and sliding
 * past. Rain brings its own fog, by day too, and when you're out in it the drops land on your view and run down it.
 * Wind you can hear when you're out in the open. And a foot sounds like what it's stepping on.
 */
public final class Weather {
    private Weather() {}

    private static final RandomSource RAND = RandomSource.create();
    /** How thick the fog is just now, 0..1 (eased), and how much of that is rain. */
    private static float fog, rain;
    /** Whether you're out in the rain (it lands on you), eased. */
    private static float wetting;
    /** How much light there is where you stand, 0..1 (eased): the drops on your eye are seen by it. */
    private static float lit = 1f;
    private static float windX = 0.02f, windZ = 0.008f;
    private static WindSound wind;

    /** A drop on the glass of your eye: where it is (0..1 of the screen), how long its trail, how fast, how much is left of it. */
    private static final class Drop {
        float x, y, speed, trail, life, wobble;
        int rest;
    }

    private static final List<Drop> DROPS = new ArrayList<>();

    public static float fog() {
        return fog;
    }

    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        fog = rain = wetting = 0f;
        DROPS.clear();
        wind = null;
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.isPaused()) return;
        var level = mc.level;
        BlockPos eye = BlockPos.containing(player.getEyePosition());
        boolean sky = level.dimensionType().hasSkyLight() && !com.faceless.haunt.DeadForest.isForest(level);
        float open = sky ? Mth.clamp(level.getBrightness(LightLayer.SKY, eye) / 12f, 0f, 1f) : 0f; // (how much of outdoors reaches here)
        boolean night = level.getSkyDarken(1f) < 0.5f;
        float raining = sky && level.getBiome(eye).value().hasPrecipitation() ? level.getRainLevel(1f) : 0f;

        // ---- how thick: the haunting's own night fog, and the rain's (by day too), and a little before dawn anyway
        float haunt = night ? Ambience.level() : 0f;
        // (snow driven by a storm is thicker than any rain: a blizzard hides everything past a few blocks, him included)
        boolean snow = raining > 0f && level.getBiome(eye).value().getPrecipitationAt(eye) == net.minecraft.world.level.biome.Biome.Precipitation.SNOW;
        float thick = snow ? 0.8f + 0.2f * level.getThunderLevel(1f) : 0.72f + 0.2f * level.getThunderLevel(1f);
        float want = open * Math.max(Math.max(haunt, raining * thick), night ? 0.12f : 0f);
        fog += (want - fog) * 0.012f;
        rain += (raining - rain) * 0.05f;
        if (fog < 0.003f) fog = 0f;

        // ---- wisps of it on the ground, drifting with the air
        if (player.tickCount % 200 == 0) { // (the air shifts, slowly)
            float turn = (RAND.nextFloat() - 0.5f) * 0.8f;
            float nx = windX * Mth.cos(turn) - windZ * Mth.sin(turn), nz = windX * Mth.sin(turn) + windZ * Mth.cos(turn);
            windX = nx;
            windZ = nz;
        }
        if (fog > 0.1f) {
            int many = fog > 0.5f ? 2 : player.tickCount % 2;
            for (int i = 0; i < many; i++) {
                double a = RAND.nextDouble() * Math.PI * 2, d = 5 + RAND.nextDouble() * 20;
                int x = Mth.floor(player.getX() + Math.cos(a) * d), z = Mth.floor(player.getZ() + Math.sin(a) * d);
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
                if (Math.abs(y - player.getY()) > 10) continue;
                BlockPos at = new BlockPos(x, y, z);
                double light = Math.max(level.getBrightness(LightLayer.BLOCK, at) / 15.0, level.getBrightness(LightLayer.SKY, at) / 15.0 * level.getSkyDarken(1f));
                level.addParticle(ModParticles.MIST.get(), x + RAND.nextDouble(), y + 0.5 + RAND.nextDouble() * 1.2, z + RAND.nextDouble(), windX, light, windZ);
            }
        }

        // ---- rain on your face: drops land on what you see, and run
        // (a drop on the eye has no light of its own: it shows as much as there is light round you to catch)
        lit += (Mth.clamp(level.getMaxLocalRawBrightness(eye) / 15f, 0.12f, 1f) - lit) * 0.1f;
        boolean out = raining > 0.2f && level.isRainingAt(eye.above()) && !player.isUnderWater();
        wetting += ((out ? 1f : 0f) - wetting) * 0.08f;
        if (out) {
            float looking = Mth.clamp((20f - player.getXRot()) / 60f, 0.25f, 1.3f); // (more when you look up into it)
            if (RAND.nextFloat() < 0.3f * raining * looking && DROPS.size() < 60) {
                Drop d = new Drop();
                d.x = RAND.nextFloat();
                d.y = RAND.nextFloat() * 0.7f;
                d.speed = 0.002f + RAND.nextFloat() * 0.006f;
                d.trail = 0.02f + RAND.nextFloat() * 0.07f;
                d.life = 1f;
                d.rest = RAND.nextInt(30);
                DROPS.add(d);
            }
        }
        for (int i = DROPS.size() - 1; i >= 0; i--) {
            Drop d = DROPS.get(i);
            if (d.rest > 0) {
                d.rest--; // (it sits a moment, gathering)
            } else {
                d.speed = Math.min(0.03f, d.speed * 1.03f);
                d.y += d.speed;
                d.wobble += (RAND.nextFloat() - 0.5f) * 0.0008f;
                d.x += d.wobble;
                if (RAND.nextInt(90) == 0) d.rest = 4 + RAND.nextInt(16);
            }
            d.life -= out ? 0.004f : 0.02f;
            if (d.y > 1.05f || d.life <= 0f) DROPS.remove(i);
        }

        // ---- wind, out in the open: more in rain, more up high
        if (wind == null || wind.isStopped()) {
            wind = new WindSound(ModSounds.WIND.get());
            mc.getSoundManager().play(wind);
        }
        float high = Mth.clamp((float) (player.getY() - level.getSeaLevel()) / 70f, 0f, 1f);
        wind.want = open * (0.10f + 0.45f * raining + 0.3f * high + 0.15f * fog);
    }

    /** The wind: one sound that goes on, louder or quieter as you come out into it or go in. */
    private static final class WindSound extends AbstractTickableSoundInstance {
        float want;

        WindSound(SoundEvent sound) {
            super(sound, SoundSource.WEATHER, SoundInstance.createUnseededRandom());
            this.looping = true;
            this.delay = 0;
            this.volume = 0.001f;
            this.relative = true;
        }

        @Override
        public void tick() {
            if (Minecraft.getInstance().player == null) {
                stop();
                return;
            }
            volume = Math.max(0.001f, volume + (want - volume) * 0.03f);
            pitch = 0.9f + want * 0.25f;
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }
    }

    /** What a foot adds, by what's under it: laid over the game's own step sound. */
    public static void onPlaySound(PlaySoundEvent event) {
        SoundInstance sound = event.getSound();
        Minecraft mc = Minecraft.getInstance();
        if (sound == null || mc.level == null || mc.player == null) return;
        var id = sound.getLocation();
        String path = id.getPath();
        if (!id.getNamespace().equals("minecraft") || !path.startsWith("block.") || !path.endsWith(".step")) return;
        String what = path.substring(6, path.length() - 5);
        SoundEvent layer = what.contains("grass") || what.contains("moss") || what.contains("leaves") || what.contains("azalea") || what.contains("vine")
                || what.contains("roots") || what.contains("crop") || what.contains("sprouts") ? ModSounds.STEP_GRASS.get()
                : what.contains("gravel") || what.contains("sand") || what.contains("soul") || what.contains("dirt") || what.contains("mud")
                || what.contains("snow") || what.contains("powder") ? ModSounds.STEP_GRAVEL.get()
                : what.contains("wood") || what.contains("bamboo") || what.contains("ladder") || what.contains("scaffolding") || what.contains("stem")
                || what.contains("hanging_sign") ? ModSounds.STEP_WOOD.get()
                : ModSounds.STEP_STONE.get();
        double x = sound.getX(), y = sound.getY(), z = sound.getZ();
        float volume = 0.55f + RAND.nextFloat() * 0.25f, pitch = 0.88f + RAND.nextFloat() * 0.24f;
        // (in the world, where the step was: so walls and caves do to it what they do to everything)
        mc.level.playLocalSound(x, y, z, layer, sound.getSource(), volume, pitch, false);
        BlockPos at = BlockPos.containing(x, y + 0.5, z);
        if (mc.level.isRainingAt(at.above())) mc.level.playLocalSound(x, y, z, ModSounds.STEP_WET.get(), sound.getSource(), 0.5f, 0.9f + RAND.nextFloat() * 0.2f, false);
    }

    // ================================================================ fog

    public static void onRenderFog(ViewportEvent.RenderFog event) {
        if (fog <= 0f || event.getMode() != net.minecraft.client.renderer.FogRenderer.FogMode.FOG_TERRAIN) return;
        Minecraft mc = Minecraft.getInstance();
        // it thickens and thins, slowly; and it starts right at your feet, so nothing has a hard edge
        float breathing = 0.9f + 0.1f * Mth.sin((mc.level == null ? 0 : mc.level.getGameTime()) * 0.011f);
        float thick = Mth.clamp(fog * breathing, 0f, 1f);
        float reach = Mth.lerp(thick * thick * (3f - 2f * thick), 190f, 24f), far = event.getFarPlaneDistance();
        if (far <= reach) return;
        event.setFarPlaneDistance(reach);
        event.setNearPlaneDistance(Math.min(event.getNearPlaneDistance(), reach * Mth.lerp(thick, 0.35f, 0.02f)));
        event.setCanceled(true);
    }

    /** Fog is the colour of the air it's made of: grey in daylight rain, a dark blue-grey under the moon, black on a moonless night. */
    public static void onFogColor(ViewportEvent.ComputeFogColor event) {
        if (fog <= 0.02f) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || FootageReplay.playing() || com.faceless.haunt.DeadForest.isForest(mc.level)) return;
        float day = Mth.clamp((mc.level.getSkyDarken(1f) - 0.2f) / 0.8f, 0f, 1f);
        float moon = mc.level.getMoonBrightness();
        float lit = Mth.lerp(day, 0.035f + 0.07f * moon, 0.62f - 0.18f * rain);
        float k = Mth.clamp(fog * 1.25f, 0f, 1f);
        event.setRed(Mth.lerp(k, event.getRed(), lit * 0.94f));
        event.setGreen(Mth.lerp(k, event.getGreen(), lit * 0.97f));
        event.setBlue(Mth.lerp(k, event.getBlue(), lit * 1.04f));
    }

    // ================================================================ rain on the glass

    public static void render(GuiGraphics g, DeltaTracker delta) {
        if (DROPS.isEmpty()) return;
        int w = g.guiWidth(), h = g.guiHeight();
        for (Drop d : DROPS) {
            int x = (int) (d.x * w), y = (int) (d.y * h);
            float a = Mth.clamp(d.life, 0f, 1f) * lit;
            // the trail it leaves: thin, fading back up the way it came
            int len = (int) (d.trail * h * Mth.clamp(d.speed / 0.012f, 0.2f, 1.6f));
            for (int i = 0; i < len; i += 2) {
                float t = 1f - i / (float) len;
                g.fill(x, y - i - 2, x + 2, y - i, ((int) (a * t * t * 85) << 24) | 0xC8D8E4);
            }
            // the drop itself: a bead, light along its top edge and dark under it (it bends what's behind it)
            g.fill(x - 2, y, x + 3, y + 5, ((int) (a * 62) << 24) | 0xCFE0EC);
            g.fill(x - 1, y - 1, x + 2, y, ((int) (a * 62) << 24) | 0xCFE0EC);
            g.fill(x - 1, y + 5, x + 2, y + 6, ((int) (a * 120) << 24) | 0x0C141C);
            g.fill(x - 2, y + 4, x + 3, y + 5, ((int) (a * 70) << 24) | 0x0C141C);
            g.fill(x - 1, y, x + 1, y + 2, ((int) (a * 120) << 24) | 0xFFFFFF);
        }
    }
}
