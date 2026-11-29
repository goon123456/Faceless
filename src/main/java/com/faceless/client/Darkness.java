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
        if (sees || FootageReplay.playing()) return;
        on = true;
        day = Mth.clamp((level.getSkyDarken(1f) - 0.2f) / 0.8f, 0f, 1f);
        float moon = level.getMoonBrightness(); // 1 full .. 0 new
        night = (0.10f + 0.50f * moon) * (1f - 0.55f * level.getRainLevel(1f));
    }

    /** How much of its brightness a spot with this much block light and sky light (0..15 each) keeps. */
    public static float keeps(int block, int sky) {
        // (the first few steps of light count for little: at the very edge of a torch's reach it's still nearly black)
        float b = block / 15f;
        float fromBlock = Mth.clamp(b * b * 3.2f, 0f, 1f);
        float open = Mth.clamp(sky / 7f, 0f, 1f); // (how much of the sky reaches here at all)
        float fromSky = open * open * Mth.lerp(day, night * (sky / 15f), 1f);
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

    /** What's been noticed about this game that could be used to see in the dark (told to the world: see network/TamperPayload). */
    public static final int GAMMA = 1, MOD = 2, SHADERS = 4;
    private static final String[] BRIGHT_MODS = {"fullbright", "fullbrightnesstoggle", "gammautils", "gamma_utils", "boostedbrightness", "boosted_brightness",
            "gammabright", "brightness", "nofog", "truedarknessbypass", "luminous", "betterbrightness", "simplefullbright", "fullbrightmod"};
    private static int told = -1, checkIn;
    private static float shut;
    /** Can they really see in the dark (a potion, his mask)? The world says: a game can be made to believe it has night vision. */
    private static boolean sees;

    public static void seesInDark(boolean really) {
        sees = really;
    }

    /** What there is about this game that might be used to see in the dark. */
    public static int signs() {
        Minecraft mc = Minecraft.getInstance();
        int flags = 0;
        if (mc.options.gamma().get() > 1.0001) flags |= GAMMA;
        for (String id : BRIGHT_MODS) if (net.neoforged.fml.ModList.get().isLoaded(id)) flags |= MOD;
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
        // With a shader pack drawing the world the table isn't used, so the dark is put over the picture instead: as
        // dark as it honestly is where you're standing. Cruder (a lit room far off goes dark too), but it can't be seen through.
        float want = 0f;
        if (on && (told & SHADERS) != 0) {
            var eye = net.minecraft.core.BlockPos.containing(mc.player.getEyePosition());
            int block = mc.level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, eye), sky = mc.level.getBrightness(net.minecraft.world.level.LightLayer.SKY, eye);
            want = 1f - Mth.clamp(keeps(block, sky) * 1.4f, 0f, 1f);
        }
        shut += (want - shut) * 0.15f;
        if (shut < 0.004f) shut = 0f;
    }

    /** (Only when a shader pack is in the way: see above.) */
    public static void render(net.minecraft.client.gui.GuiGraphics g, net.minecraft.client.DeltaTracker delta) {
        if (shut <= 0f) return;
        g.fill(0, 0, g.guiWidth(), g.guiHeight(), (int) (shut * 255) << 24);
    }
}
