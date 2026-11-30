package com.faceless.client;

import com.faceless.Faceless;
import com.faceless.item.FlashlightItem;
import com.faceless.world.RainField;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.io.IOException;
import java.util.Arrays;
import javax.annotation.Nullable;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.extensions.IDimensionSpecialEffectsExtension;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The rain itself. In place of the game's sheets of one sliding picture: thousands of separate drops, each a short
 * streak as long as it is fast, leaning with the wind (client/Wind), thick in a downpour and thin in a drizzle, coming
 * over in gusts, running together into grey sheets further off and lost in the fog; as bright as the light where each
 * one falls (so nearly unseen in the dark, and gold in front of a lit window), white for an instant in lightning, and
 * stopping at roofs. Snow is left exactly as the game draws it.
 *
 * <p>No drop is remembered (see world/RainField): each frame the ones in view are worked out afresh and drawn in one
 * go, after the game's own weather (which goes on drawing its snow; its rain is given a clear picture while this is
 * on: see {@link #hideVanilla}). With a shader pack on (Iris), or if this can't be drawn for any other reason, it's
 * the game's own rain as before.
 */
public final class Rain {
    private Rain() {}

    // ================================================================ what it's drawn with

    @Nullable private static ShaderInstance shader;
    private static final ResourceLocation VANILLA_RAIN = ResourceLocation.withDefaultNamespace("textures/environment/rain.png");
    private static final ResourceLocation VANILLA_SNOW = ResourceLocation.withDefaultNamespace("textures/environment/snow.png");
    /** The game's own rain picture is swapped for a clear one just now. */
    private static boolean hidden;
    /** Ours is being drawn (worked out once a tick). */
    private static boolean drawing;
    /** Another mod draws the rain: then it's left to that one. */
    private static Boolean otherRain;
    @Nullable private static Class<?> effectsClass;
    private static boolean effectsOwn;

    /** Never more streaks than this in one frame: past it, the rain is thinned until it fits. */
    private static final int MAX_QUADS = 3000;

    /** The world's own setting (the server's word, sent on joining and whenever it's changed: see death/DeathSync). */
    private static boolean wanted = true;

    public static void fromServer(boolean rain) {
        wanted = rain;
    }

    public static void onRegisterShaders(RegisterShadersEvent event) {
        shader = null; // (the game closes the old one as the new set comes in)
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), Faceless.id("rain"), DefaultVertexFormat.PARTICLE), loaded -> shader = loaded);
        } catch (IOException e) {
            Faceless.LOGGER.warn("The rain shader didn't load: the game's own rain is used instead", e);
        }
    }

    /** Is it ours to draw, here and now? */
    private static boolean usable(ClientLevel level) {
        if (shader == null || !wanted || ShaderPacks.inUse()) return false;
        if (otherRain == null) {
            ModList mods = ModList.get();
            otherRain = mods.isLoaded("weather2") || mods.isLoaded("pmweather") || mods.isLoaded("particlerain");
        }
        if (otherRain) return false;
        // a dimension that draws its own rain and snow (NeoForge's hook) keeps it
        DimensionSpecialEffects effects = level.effects();
        if (effects.getClass() != effectsClass) {
            effectsClass = effects.getClass();
            try {
                effectsOwn = effectsClass.getMethod("renderSnowAndRain", ClientLevel.class, int.class, float.class, LightTexture.class, double.class, double.class,
                        double.class).getDeclaringClass() != IDimensionSpecialEffectsExtension.class;
            } catch (ReflectiveOperationException | LinkageError e) {
                effectsOwn = true;
            }
        }
        return !effectsOwn;
    }

    /**
     * One clear texel in place of the game's rain picture, for as long as ours is drawn: the game still lays out its
     * columns, but its rain shader throws away anything that faint (particle.fsh: alpha under 0.1), and its snow (a
     * different picture) is untouched. Put back, the picture is read again from whichever pack has it.
     */
    private static void hideVanilla(boolean hide) {
        if (hide == hidden) return;
        hidden = hide;
        Minecraft.getInstance().getTextureManager().register(VANILLA_RAIN, hide ? new DynamicTexture(new NativeImage(1, 1, true)) : new SimpleTexture(VANILLA_RAIN));
        // (the snow too: it's drawn here as well, flake by flake)
        Minecraft.getInstance().getTextureManager().register(VANILLA_SNOW, hide ? new DynamicTexture(new NativeImage(1, 1, true)) : new SimpleTexture(VANILLA_SNOW));
    }

    /** For the mixin, if there is one (see mixin/LevelRendererRainMixin): the game needn't lay out rain columns at all. */
    public static boolean drawing() {
        return drawing;
    }

    // ================================================================ the storm, tick by tick

    /** How hard it's coming down (0..1), eased; how far the streaks lean (the tangent of it); how fast it falls (blocks a tick). */
    private static float intensity, lean, leanO, speed = 0.55f, flash, flashO, breath = 1f;
    /** How far the rain has fallen in all, and how far the wind has carried it (blocks): what every drop's place is worked out from. */
    private static double fall, fallO, driftX, driftXO, driftZ, driftZO;
    private static float windX = 1f, windZ;
    /** The snow's own fall and drift (it comes down slowly, and the wind takes it a long way sideways). */
    private static double snowFall, snowFallO, snowDriftX, snowDriftXO, snowDriftZ, snowDriftZO;
    private static boolean snowing;
    private static int age;
    private static float budget = 1f;
    private static int lastQuads;
    private static long buildNanos;
    private static int builds;

    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        intensity = lean = leanO = flash = flashO = 0f;
        drawing = false;
        Columns.clear();
        Light.clear();
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        drawing = level != null && mc.player != null && usable(level);
        hideVanilla(drawing);
        if (!drawing || mc.isPaused() || !level.tickRateManager().runsNormally()) return;
        age++;
        float rain = level.getRainLevel(1f), thunder = level.getThunderLevel(1f); // (the thunder already has the rain in it)
        intensity += (Mth.clamp(rain * 0.55f + thunder * 0.45f, 0f, 1f) - intensity) * 0.08f;
        if (rain <= 0f && intensity < 0.003f) intensity = 0f;
        // the wind comes round slowly, never in a jump; and it blows in gusts
        Wind.Now wind = Wind.now(level);
        windX += ((float) wind.x() - windX) * 0.05f;
        windZ += ((float) wind.z() - windZ) * 0.05f;
        float n = Mth.sqrt(windX * windX + windZ * windZ);
        if (n < 1e-3f) {
            windX = 1f;
            windZ = 0f;
        } else {
            windX /= n;
            windZ /= n;
        }
        float gust = 0.5f + 0.3f * Mth.sin(age * 0.0171f) + 0.2f * Mth.sin(age * 0.0457f + 1.7f); // 0..1
        breath = 0.88f + 0.24f * gust;
        leanO = lean;
        lean += (Mth.clamp(0.55f * (float) wind.strength() * (0.8f + 0.4f * gust), 0f, 1.2f) - lean) * 0.06f;
        speed += (0.55f + 0.2f * (rain > 0.01f ? Mth.clamp(thunder / rain, 0f, 1f) : 0f) - speed) * 0.05f;
        fallO = fall;
        fall += speed;
        driftXO = driftX;
        driftZO = driftZ;
        driftX += windX * lean * speed;
        driftZ += windZ * lean * speed;
        snowFallO = snowFall;
        snowFall += 0.085;
        snowDriftXO = snowDriftX;
        snowDriftZO = snowDriftZ;
        float blow = 0.015f + 0.11f * (float) Math.min(1.0, wind.strength()) * (0.7f + 0.6f * gust); // (a blizzard drives it nearly flat)
        snowDriftX += windX * blow;
        snowDriftZ += windZ * blow;
        flashO = flash;
        flash = level.getSkyFlashTime() > 0 ? 1f : Math.max(flash * 0.45f, Thunder.flash(1f) * 0.55f); // (far lightning lights the rain too, less)
        // never more than the budget: thinned a little at a time, and let back as slowly
        // (and on a machine that's struggling, fewer drops: a slow game is worse than thinner rain)
        if (lastQuads > MAX_QUADS || Minecraft.getInstance().getFps() < 24) budget = Math.max(0.3f, budget * 0.93f);
        else if (lastQuads < MAX_QUADS * 0.8f) budget = Math.min(1f, budget * 1.03f);
        if (builds >= 200) {
            Faceless.LOGGER.debug("Rain: {} streaks, {} microseconds a frame to lay out", lastQuads, buildNanos / builds / 1000);
            buildNanos = 0;
            builds = 0;
        }
    }

    // ================================================================ a frame

    // (the frame's own numbers, set once and read by layer(): one thread draws, so plain fields will do)
    private static double camX, camY, camZ, fallNow, driftXNow, driftZNow;
    private static float fx, fy, fz, ux, uy, uz, lx, ly, lz, tanH, tanV, pixel;
    private static float velX, velZ, camVX, camVY, camVZ, exposure, fogEnd, strength;
    private static boolean beam;
    private static float beamX, beamY, beamZ, beamOX, beamOY, beamOZ;
    private static int quads;

    public static void onRenderStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_WEATHER || !drawing || shader == null) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        if (level.getRainLevel(partial) <= 0f || intensity <= 0f) { // (as the game: no rain level, no rain)
            lastQuads = 0;
            return;
        }
        long began = System.nanoTime();

        Camera camera = event.getCamera();
        Vec3 cam = camera.getPosition();
        camX = cam.x;
        camY = cam.y;
        camZ = cam.z;
        Vector3f f = camera.getLookVector(), u = camera.getUpVector(), l = camera.getLeftVector();
        fx = f.x; fy = f.y; fz = f.z;
        ux = u.x; uy = u.y; uz = u.z;
        lx = l.x; ly = l.y; lz = l.z;
        Matrix4f projection = event.getProjectionMatrix();
        float m00 = Math.abs(projection.m00()), m11 = Math.abs(projection.m11());
        if (!(m00 > 1e-4f) || !(m11 > 1e-4f)) return;
        tanH = 1.1f / m00; // (a tenth wider than the picture: the view bobs)
        tanV = 1.1f / m11;
        pixel = 2f / (m11 * Math.max(1, mc.getWindow().getHeight())); // how wide one pixel is, a block away
        fallNow = Mth.lerp((double) partial, fallO, fall);
        driftXNow = Mth.lerp((double) partial, driftXO, driftX);
        driftZNow = Mth.lerp((double) partial, driftZO, driftZ);
        float leanNow = Mth.lerp(partial, leanO, lean), flashNow = Mth.lerp(partial, flashO, flash);
        velX = windX * leanNow * speed;
        velZ = windZ * leanNow * speed;
        // the eye's own movement leans the streaks too (run into the rain and it comes at you)
        Entity eye = camera.getEntity();
        camVX = (float) (eye.getX() - eye.xo);
        camVY = (float) (eye.getY() - eye.yo);
        camVZ = (float) (eye.getZ() - eye.zo);
        if (camVX * camVX + camVY * camVY + camVZ * camVZ > 16f) camVX = camVY = camVZ = 0f; // (a jump across the world isn't a speed)
        exposure = 1.25f * (1f - 0.7f * flashNow); // (lightning is over in an instant: it catches the drops nearly still)
        fogEnd = RenderSystem.getShaderFogEnd();
        strength = intensity * breath * budget;
        beam = FlashlightItem.isLit(mc.player.getMainHandItem()) || FlashlightItem.isLit(mc.player.getOffhandItem());
        if (beam) {
            Vec3 look = mc.player.getViewVector(partial), from = mc.player.getEyePosition(partial);
            beamX = (float) look.x; beamY = (float) look.y; beamZ = (float) look.z;
            beamOX = (float) (from.x - camX); beamOY = (float) (from.y - camY); beamOZ = (float) (from.z - camZ);
        }
        Columns.camY = Mth.floor(camY);

        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
        quads = 0;
        boolean fancy = Minecraft.useFancyGraphics();
        layer(buffer, level, RainField.CLOSE, RainField.CLOSE.r1());
        layer(buffer, level, RainField.NEAR, fancy ? RainField.NEAR.r1() : 14f);
        if (fancy) layer(buffer, level, RainField.FAR, RainField.FAR.r1());
        // the snow, where it's snow that falls: the same field of drops, slower, wandering, white
        snowing = true;
        fallNow = Mth.lerp((double) partial, snowFallO, snowFall);
        driftXNow = Mth.lerp((double) partial, snowDriftXO, snowDriftX);
        driftZNow = Mth.lerp((double) partial, snowDriftZO, snowDriftZ);
        layer(buffer, level, RainField.CLOSE, RainField.CLOSE.r1());
        layer(buffer, level, RainField.NEAR, fancy ? RainField.NEAR.r1() : 14f);
        snowing = false;
        lastQuads = quads;
        MeshData mesh = buffer.build(); // (null when there was nothing to draw)
        buildNanos += System.nanoTime() - began;
        builds++;
        if (mesh == null) return;

        LightTexture lightTexture = mc.gameRenderer.lightTexture();
        lightTexture.turnOnLightLayer();
        RenderSystem.enableBlend();
        // (the shader gives colour already times its alpha, and how much of what's behind to hide beside it)
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(Minecraft.useShaderTransparency()); // (as the game's own rain: only "Fabulous" needs its depth)
        RenderSystem.disableCull();
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        ShaderInstance with = shader;
        with.safeGetUniform("RainFlash").set(flashNow);
        with.safeGetUniform("RainFloor").set(0.05f);
        RenderSystem.setShader(() -> with);
        BufferUploader.drawWithShader(mesh);
        RenderSystem.enableCull();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        lightTexture.turnOffLightLayer();
    }

    /** One shell of the rain (see RainField.Layer), out to {@code reach}. */
    private static void layer(BufferBuilder buffer, ClientLevel level, RainField.Layer layer, float reach) {
        final float cell = layer.cell(), r0 = layer.r0(), period = layer.period(), cap = layer.cap();
        final float r1 = Math.min(reach, fogEnd * 1.05f);
        if (r1 <= r0 + 1f) return;
        final int tracks = layer.tracks();
        final int cu = Mth.floor((camX - driftXNow) / cell), cw = Mth.floor((camZ - driftZNow) / cell);
        final int span = Mth.ceil(r1 / cell) + 1;
        final float margin = 1.5f * layer.lenMul(), inner = r0 > 0f ? (r0 - cell) * (r0 - cell) : -1f;
        for (int dw = -span; dw <= span; dw++) {
            for (int du = -span; du <= span; du++) {
                int ci = cu + du, cj = cw + dw;
                // the square's middle, from the eye
                float px = (float) ((ci + 0.5) * cell + driftXNow - camX), pz = (float) ((cj + 0.5) * cell + driftZNow - camZ);
                float d2 = px * px + pz * pz;
                if (d2 > r1 * r1 || d2 < inner) continue;
                // the part of this column of air that's in view: each side of the view cuts it off above or below some height
                float z0 = px * fx + pz * fz, x0 = px * lx + pz * lz, y0 = px * ux + pz * uz;
                float lo = -cap, hi = cap;
                for (int side = 0; side < 4; side++) {
                    float a, b;
                    if (side == 0) {
                        a = x0 - z0 * tanH;
                        b = ly - fy * tanH;
                    } else if (side == 1) {
                        a = -x0 - z0 * tanH;
                        b = -ly - fy * tanH;
                    } else if (side == 2) {
                        a = y0 - z0 * tanV;
                        b = uy - fy * tanV;
                    } else {
                        a = -y0 - z0 * tanV;
                        b = -uy - fy * tanV;
                    }
                    if (b > 1e-5f) hi = Math.min(hi, (margin - a) / b);
                    else if (b < -1e-5f) lo = Math.max(lo, (margin - a) / b);
                    else if (a > margin) hi = -1e9f;
                }
                if (lo >= hi) continue;
                // how much rain there is in this square: the storm, the gust passing over, and thinner further out
                float d = Mth.sqrt(d2);
                float lod = 1f - (1f - layer.lodFar()) * Math.max(0f, (d - r0) / (r1 - r0));
                float q = strength * (0.55f + 0.9f * RainField.noise(ci * (double) cell / 24.0, cj * (double) cell / 24.0)) * lod;
                if (q <= 0.01f) continue;
                float edge = (layer.fadeIn() > 0f ? smooth(r0, r0 + layer.fadeIn(), d) : 1f) * (1f - smooth(r1 * 0.72f, r1, d));
                if (edge <= 0.003f) continue;
                // the lowest thing rain lands on under this square: nothing is looked for below it
                int gx0 = Mth.floor(ci * (double) cell + driftXNow), gz0 = Mth.floor(cj * (double) cell + driftZNow);
                int gx1 = Mth.floor((ci + 1) * (double) cell + driftXNow), gz1 = Mth.floor((cj + 1) * (double) cell + driftZNow);
                boolean far = d > 12f;
                int ground = Math.min(Math.min(Columns.top(level, gx0, gz0, far), Columns.top(level, gx1, gz0, far)),
                        Math.min(Columns.top(level, gx0, gz1, far), Columns.top(level, gx1, gz1, far)));
                if (cell > 1f) ground = Math.min(ground, Columns.top(level, gx0 + gx1 >> 1, gz0 + gz1 >> 1, far));
                double yLo = Math.max(camY + lo, ground), yHi = camY + hi;
                if (yLo >= yHi) continue;
                for (int k = 0; k < tracks; k++) {
                    int track = RainField.track(layer, ci, cj, k);
                    float rank = RainField.rank(track);
                    if (rank >= q) continue;
                    float shown = Math.min(1f, (q - rank) * 12f) * edge; // (a track comes in softly as the rain thickens)
                    float fast = RainField.speed(track);
                    double base = RainField.height(layer, track, fallNow, 0);
                    int n0 = Mth.ceil((yLo - base) / period), n1 = Mth.floor((yHi - base) / period);
                    for (int n = n0; n <= n1; n++) {
                        int word = RainField.drop(track, n);
                        double wx = (ci + (word & 0x3FF) / 1024.0) * cell + driftXNow, wz = (cj + (word >>> 10 & 0x3FF) / 1024.0) * cell + driftZNow;
                        double wy = base + n * (double) period;
                        int bx = Mth.floor(wx), bz = Mth.floor(wz);
                        int column = Columns.at(level, bx, bz, far);
                        if (wy < Columns.top[column] || (snowing ? !Columns.snow[column] : !Columns.rain[column])) continue; // landed, or under a roof; or it's the other kind here, or nothing
                        if (snowing) {
                            // a flake wanders as it falls: each its own way
                            double sway = (word & 0xFF) * 0.0245 + wy * 0.9;
                            wx += Math.sin(sway) * 0.35;
                            wz += Math.cos(sway * 1.3) * 0.35;
                        }
                        float hx = (float) (wx - camX), hy = (float) (wy - camY), hz = (float) (wz - camZ);
                        // which way it's going, to the eye: its fall and its drift, less the eye's own movement
                        float vx = snowing ? -camVX : velX - camVX, vy = (snowing ? -0.085f * fast : -speed * fast) - camVY, vz = snowing ? -camVZ : velZ - camVZ;
                        float vl = Mth.sqrt(vx * vx + vy * vy + vz * vz);
                        if (vl < 1e-3f) continue;
                        float len = snowing ? 0.05f + 0.03f * ((word >>> 12 & 0xF) / 15f) : Math.min(2.6f, vl * exposure) * layer.lenMul();
                        float dx = vx / vl, dy = vy / vl, dz = vz / vl;
                        float zc = hx * fx + hy * fy + hz * fz;
                        if (zc < -len) continue;
                        float xc = hx * lx + hy * ly + hz * lz, yc = hx * ux + hy * uy + hz * uz, m = len + 0.3f;
                        if (Math.abs(xc) - zc * tanH > m || Math.abs(yc) - zc * tanV > m) continue;
                        float dist = Mth.sqrt(hx * hx + hy * hy + hz * hz);
                        float wide = snowing ? len * 1.1f : layer.wMin() + (layer.wMax() - layer.wMin()) * ((word >>> 20 & 0xFF) * (1f / 255f));
                        float least = 2f * pixel * dist; // (never thinner than two pixels: fainter instead, so a far streak doesn't crawl)
                        float alpha = (snowing ? 1.6f : 1f) * layer.alpha() * shown * (0.65f + 0.35f * ((word >>> 28) * (1f / 15f))) * Math.min(1f, wide / least) * smooth(0.5f, 2f, dist);
                        if (alpha < 0.012f) continue;
                        // across the streak and across the line of sight
                        float mx = hx - dx * len * 0.5f, my = hy - dy * len * 0.5f, mz = hz - dz * len * 0.5f;
                        float sx = dy * mz - dz * my, sy = dz * mx - dx * mz, sz = dx * my - dy * mx;
                        float sl = sx * sx + sy * sy + sz * sz;
                        if (sl < 1e-8f) {
                            sx = lx;
                            sy = ly;
                            sz = lz;
                            sl = 1f;
                        }
                        float half = 0.5f * Math.max(wide, least) / Mth.sqrt(sl);
                        sx *= half;
                        sy *= half;
                        sz *= half;
                        float tx = hx - dx * len, ty = hy - dy * len, tz = hz - dz * len;
                        // lit by whatever lamp or window is near (the sky's share is the same for every drop in the open)
                        int block = Light.block(level, bx, Mth.floor(wy), bz);
                        if (beam) {
                            float qx = hx - beamOX, qy = hy - beamOY, qz = hz - beamOZ;
                            float along = qx * beamX + qy * beamY + qz * beamZ;
                            if (along > 0.3f && along < 16f) {
                                float off2 = qx * qx + qy * qy + qz * qz - along * along, wideAt = 0.35f + 0.18f * along;
                                if (off2 < wideAt * wideAt) block = Math.max(block, (int) (15f * (1f - along / 18f) * (1f - off2 / (wideAt * wideAt)) + 0.5f));
                            }
                        }
                        int light = LightTexture.pack(block, 15);
                        int a = (int) (Mth.sqrt(alpha) * 255f); // (the shader squares it: more steps for the faint ones)
                        float uo = (word >>> 3 & 7) * 2f; // (whole turns: which drop it is, for the shader to vary them by)
                        int cr = snowing ? 240 : 205, cg = snowing ? 244 : 220, cb = snowing ? 250 : 235;
                        buffer.addVertex(hx - sx, hy - sy, hz - sz).setUv(uo, 1f).setColor(cr, cg, cb, a).setLight(light);
                        buffer.addVertex(hx + sx, hy + sy, hz + sz).setUv(uo + 1f, 1f).setColor(cr, cg, cb, a).setLight(light);
                        buffer.addVertex(tx + sx, ty + sy, tz + sz).setUv(uo + 1f, 0f).setColor(cr, cg, cb, a).setLight(light);
                        buffer.addVertex(tx - sx, ty - sy, tz - sz).setUv(uo, 0f).setColor(cr, cg, cb, a).setLight(light);
                        if (++quads >= MAX_QUADS * 2) return;
                    }
                }
            }
        }
    }

    private static float smooth(float from, float to, float x) {
        float t = Mth.clamp((x - from) / (to - from), 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    // ================================================================ what the rain lands on, and the light it falls through

    /**
     * For each column of blocks near you: the height rain stops at, and whether what falls there is rain. Looked up
     * as it's asked for and kept a little while (a quarter of a second near you, two seconds further off), so a roof
     * built over your head stops the rain at once and the world isn't searched every frame.
     */
    private static final class Columns {
        private static final int SIZE = 128, MASK = SIZE - 1;
        static final int[] top = new int[SIZE * SIZE];
        static final boolean[] rain = new boolean[SIZE * SIZE], snow = new boolean[SIZE * SIZE];
        private static final int[] keyX = new int[SIZE * SIZE], keyZ = new int[SIZE * SIZE], stamp = new int[SIZE * SIZE];
        private static final BlockPos.MutableBlockPos POS = new BlockPos.MutableBlockPos();
        static int camY;

        static {
            clear();
        }

        static void clear() {
            Arrays.fill(stamp, Integer.MIN_VALUE / 2);
        }

        static int at(ClientLevel level, int x, int z, boolean far) {
            int i = (x & MASK) | (z & MASK) << 7;
            if (keyX[i] != x || keyZ[i] != z || age - stamp[i] > (far ? 40 : 5)) {
                keyX[i] = x;
                keyZ[i] = z;
                stamp[i] = age - (x * 31 + z * 17 & 3); // (not all at once)
                int height = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
                top[i] = height;
                // (judged where the game judges it: at the foot of the column it would draw: LevelRenderer.renderSnowAndRain)
                POS.set(x, Math.max(height, camY - (Minecraft.useFancyGraphics() ? 10 : 5)), z);
                Biome.Precipitation falls = level.getBiome(POS).value().getPrecipitationAt(POS);
                rain[i] = falls == Biome.Precipitation.RAIN;
                snow[i] = falls == Biome.Precipitation.SNOW;
            }
            return i;
        }

        static int top(ClientLevel level, int x, int z, boolean far) {
            return top[at(level, x, z, far)];
        }
    }

    /** How much lamp light there is in each two-block cube of air near you: asked of the world as it's needed, kept under half a second. */
    private static final class Light {
        private static final long[] key = new long[64 * 32 * 64];
        private static final byte[] value = new byte[64 * 32 * 64];
        private static final int[] stamp = new int[64 * 32 * 64];
        private static final BlockPos.MutableBlockPos POS = new BlockPos.MutableBlockPos();

        static {
            clear();
        }

        static void clear() {
            Arrays.fill(stamp, Integer.MIN_VALUE / 2);
        }

        static int block(ClientLevel level, int x, int y, int z) {
            int cx = x >> 1, cy = y >> 1, cz = z >> 1;
            int i = (cx & 63) | (cz & 63) << 6 | (cy & 31) << 12;
            long k = ((long) cx & 0x3FFFFFL) << 42 | ((long) cz & 0x3FFFFFL) << 20 | (cy & 0xFFFFFL);
            if (key[i] != k || age - stamp[i] > 8) {
                key[i] = k;
                stamp[i] = age - (cx + cz & 3);
                value[i] = (byte) level.getBrightness(LightLayer.BLOCK, POS.set(x, y, z)); // (at the drop itself: in the open air, not in a wall)
            }
            return value[i];
        }
    }
}
