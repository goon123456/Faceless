package com.faceless.client;

import com.faceless.haunt.DeadForest;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;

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
        if (mc.player.hasEffect(MobEffects.NIGHT_VISION) || mc.player.hasEffect(MobEffects.CONDUIT_POWER) || FootageReplay.playing()) return;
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

    /** One entry of the table ({@code colour}: as the game packs it, ABGR), darkened. */
    public static int adjust(int block, int sky, int colour) {
        if (!on) return colour;
        float k = keeps(block, sky);
        if (k >= 0.999f) return colour;
        int r = (int) ((colour & 0xFF) * k), g = (int) ((colour >> 8 & 0xFF) * k), b = (int) ((colour >> 16 & 0xFF) * k);
        return (colour & 0xFF000000) | b << 16 | g << 8 | r;
    }
}
