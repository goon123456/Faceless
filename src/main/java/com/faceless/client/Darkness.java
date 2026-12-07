package com.faceless.client;

import com.faceless.haunt.DeadForest;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;

/**
 * The dark is dark. The game keeps a little light everywhere, so you can always see; this takes it away. Where there's
 * no light at all (a cave, a shut room, deep under the trees at night) it's black. Outside at night it follows the
 * moon: under an open sky you can make out shapes at the full moon and almost nothing at the new, less in rain. Light
 * you bring (a torch, a lantern, a flashlight: see haunt/CarriedLight) or find works as it always did.
 *
 * <p>Done by darkening the game's table of "this much block light and this much sky light is this bright" each time
 * it's worked out (see mixin/LightTextureMixin). Only in worlds with a sky; not for anyone who can see in the dark.
 */
public final class Darkness {
    private Darkness() {}

    private static boolean on;
    /** Whether this world has the dark turned on: the world says (as you join, and when it's changed), not your own config file. */
    private static boolean world;

    /** How much of their light lamps and torches give just now (1: all of it; less while he's near: see Ambience). */
    private static float lights = 1f;

    public static void lightsLow(float keep) {
        lights = Mth.clamp(keep, 0.2f, 1f);
    }

    /** And how much of that's left again while something's about to happen to you (see Jumpscares): 1 all of it. */
    private static float dread = 1f;

    public static void dread(float keep) {
        dread = Mth.clamp(keep, 0.2f, 1f);
    }

    public static void fromServer(boolean darkness) {
        world = darkness;
    }

    /** How much of the night sky's light is left (0..1), and how far into day it is (0 night .. 1 day). */
    private static float night, day;

    /** Before the table's worked out: what kind of dark it is just now. */
    public static void prepare() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        on = false;
        if (level == null || mc.player == null || !world || !level.dimensionType().hasSkyLight() || DeadForest.isForest(level)) return;
        // (who can really see in the dark is the world's to say: a game can be made to think it has night vision)
        if (sees || FootageReplay.playing() || HimHud.active()) return; // (and he sees in the dark: playing as him, so do you)
        on = true;
        day = Mth.clamp((level.getSkyDarken(1f) - 0.2f) / 0.8f, 0f, 1f);
        float moon = level.getMoonBrightness(); // 1 full .. 0 new
        night = (0.03f + 0.22f * moon) * (1f - 0.6f * level.getRainLevel(1f));
        // Lightning: for the instant of a flash, everything under the open sky stands out as if by day (a stroke
        // near enough to light the whole sky: the game's own flash), or part of the way (far lightning, by how
        // bright its flicker is). The dark is back the moment it's over.
        float lightning = level.getSkyFlashTime() > 0 ? 0.9f : Thunder.flash(1f) * 0.4f;
        if (lightning > day) day = lightning;
    }

    /** How much of its brightness a spot with this much block light and sky light (0..15 each) keeps. */
    public static float keeps(int block, int sky) {
        // (light falls away fast: right by a torch it's bright, a few blocks off it's dim, and past seven or eight
        // blocks it's as good as black)
        float b = block / 15f;
        float fromBlock = Mth.clamp(b * b * b * 2.4f, 0f, 1f) * lights * dread;
        float open = Mth.clamp(sky / 7f, 0f, 1f); // (how much of the sky reaches here at all)
        float s = sky / 15f;
        float fromSky = open * open * Mth.lerp(day, night * s * s, 1f);
        return Math.max(fromBlock, fromSky);
    }

    public static boolean active() {
        return on;
    }

    /**
     * The brightest a spot with this much light could honestly be (0..1), at the game's own brightest setting: what the
     * table is capped to, so that turning the brightness up past what the game allows (a "gamma" hack, a fullbright
     * mod) gains nothing.
     */
    public static float honest(int block, int sky) {
        float b = block / 15f, s = sky / 15f;
        float fromBlock = Math.min(1f, b / (4f - 3f * b) * 1.5f);
        float fromSky = s / (4f - 3f * s) * (0.05f + 0.95f * Mth.lerp(day, 0.2f, 1f));
        float v = Math.max(fromBlock, fromSky), inv = 1f - v;
        return Math.min(1f, (1f - inv * inv * inv * inv) * 1.1f + 0.04f); // (as bright as "Brightness: Bright" makes it, and a little)
    }

    /** One entry of the table ({@code colour}: as the game packs it, ABGR), darkened, and never brighter than it honestly could be. */
    public static int adjust(int block, int sky, int colour) {
        if (!on) return colour;
        float k = keeps(block, sky);
        int cap = (int) (255 * k * honest(block, sky));
        int r = Math.min(cap, (int) ((colour & 0xFF) * k)), g = Math.min(cap, (int) ((colour >> 8 & 0xFF) * k)), b = Math.min(cap, (int) ((colour >> 16 & 0xFF) * k));
        return (colour & 0xFF000000) | b << 16 | g << 8 | r;
    }

    // ================================================================ no cheating it

    /** What's been noticed about this game (told to the world: see network/TamperPayload). */
    public static final int BRIGHT = 1, SHADERS = 4;
    /**
     * How bright the game was about to draw somewhere with no light at all (0..1), before the dark was put on it: read
     * straight out of the game's own table each time it's worked out. Honestly it's about 0.12 at the brightest
     * setting; anything that lets you see in the dark (the brightness pushed past its maximum, a mod that rewrites the
     * table, a faked night vision) shows up here as a big number, whatever it's called and however it does it.
     */
    private static float measured;
    /** Above this, somewhere with no light is being drawn as if it had some. */
    public static final float TOO_BRIGHT = 0.3f;
    private static int told = -1, checkIn, brightFor;
    private static float shut;
    /** Can they really see in the dark (a potion, his mask)? The world says: a game can be made to believe it has night vision. */
    private static boolean sees;

    public static void seesInDark(boolean really) {
        sees = really;
    }

    /** The table's entry for "no light at all", as the game (and whatever else) left it. */
    public static void measure(int colour) {
        measured = Math.max(colour & 0xFF, Math.max(colour >> 8 & 0xFF, colour >> 16 & 0xFF)) / 255f;
    }

    /** Is what was measured more than the dark honestly allows? ({@code canSee}: they really can see in the dark.) */
    public static boolean tooBright(float measured, boolean canSee) {
        return !canSee && measured > TOO_BRIGHT;
    }

    /** What there is about this game just now: drawing the dark too bright (for two seconds running: not a potion just drunk), or a shader pack. */
    public static int signs() {
        int flags = 0;
        brightFor = on && tooBright(measured, sees) ? brightFor + 1 : 0;
        if (brightFor >= 4) flags |= BRIGHT;
        if (shaders()) flags |= SHADERS;
        return flags;
    }

    /** Is a shader pack drawing the world (Iris / Oculus)? Then the game's own table of brightness isn't what's used. */
    private static boolean shaders() {
        try {
            Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            Object iris = api.getMethod("getInstance").invoke(null);
            return (Boolean) api.getMethod("isShaderPackInUse").invoke(iris);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            return false;
        }
    }

    /** Twice a second: anything that's changed about this game is told to the world; and how dark it is right where you stand is kept up. */
    public static void onClientTick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            told = -1;
            shut = 0f;
            return;
        }
        if (--checkIn <= 0) {
            checkIn = 10;
            int flags = world ? signs() : 0;
            if (flags != told) {
                told = flags;
                net.neoforged.neoforge.network.PacketDistributor.sendToServer(new com.faceless.network.TamperPayload(flags));
            }
        }
        // With a shader pack drawing the world the table isn't used (the pack works out its own light), so the dark is
        // put over the picture instead: as dark as it honestly is where you are, and where you're looking (so a torch
        // ahead of you, a lit window, your own flashlight's beam still show you something). Cruder than the table, but
        // it can't be seen through.
        float want = 0f;
        if (world && ShaderPacks.inUse()) {
            prepare(); // (the pack may not have the game work out its table at all: the kind of dark is worked out here)
            if (on) want = 1f - Mth.clamp(seen(mc), 0f, 1f);
            // (he's put in front of you to be seen: the dark over the picture opens for him, at once)
            if (Jumpscares.showing()) {
                want = Math.min(want, 0.4f);
                shut = Math.min(shut, want);
            }
        }
        // (quick to go dark, a moment to come back: eyes adjusting)
        shut += (want - shut) * (want > shut ? 0.25f : 0.1f);
        if (shut < 0.004f) shut = 0f;
    }

    /** How much you can see, 0 (nothing) .. 1: the light where you stand, or (a little less) the light where you're looking. */
    private static float seen(Minecraft mc) {
        var level = mc.level;
        var eye = mc.player.getEyePosition();
        var look = mc.player.getViewVector(1f);
        float best = here(level, net.minecraft.core.BlockPos.containing(eye));
        net.minecraft.core.BlockPos.MutableBlockPos at = new net.minecraft.core.BlockPos.MutableBlockPos();
        // (only as far as you can see: up to the first wall in the way)
        var end = eye.add(look.scale(24));
        var hit = level.clip(new net.minecraft.world.level.ClipContext(eye, end, net.minecraft.world.level.ClipContext.Block.VISUAL,
                net.minecraft.world.level.ClipContext.Fluid.NONE, mc.player));
        double far = hit.getLocation().distanceTo(eye) - 0.3;
        for (double d = 1.5; d <= far; d += d < 6 ? 1.5 : 3) {
            at.set(eye.x + look.x * d, eye.y + look.y * d, eye.z + look.z * d);
            best = Math.max(best, here(level, at) * (d < 6 ? 0.9f : 0.75f));
        }
        // and the face of whatever's there (a lit wall, the ground under a lamp)
        if (hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
            var face = ((net.minecraft.world.phys.BlockHitResult) hit).getBlockPos().relative(((net.minecraft.world.phys.BlockHitResult) hit).getDirection());
            best = Math.max(best, here(level, face) * (far < 6 ? 0.9f : 0.75f));
        }
        // how the eye takes it: a little light goes a little further than it would (a pack draws its own moonlight as well)
        return (float) Math.pow(best, 0.85);
    }

    private static float here(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos at) {
        return keeps(level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, at), level.getBrightness(net.minecraft.world.level.LightLayer.SKY, at));
    }

    /** (Only when a shader pack is in the way: see above.) */
    public static void render(net.minecraft.client.gui.GuiGraphics g, net.minecraft.client.DeltaTracker delta) {
        if (shut <= 0f) return;
        g.fill(0, 0, g.guiWidth(), g.guiHeight(), (int) (shut * 255) << 24);
    }
}
