package com.faceless.world;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The sums behind the falling rain (drawn by client/Rain). No drop is remembered from one moment to the next: where
 * each one is follows from which square of air it's in, how far the rain has fallen so far and how far the wind has
 * carried it, so the same drop is found again every frame. Kept here, clear of anything only a client has, so the
 * tests can ask it things.
 *
 * <p>The air is cut into squares (in a frame that drifts with the wind). Each square has a few "tracks"; down each
 * track comes a train of drops, one every {@code period} blocks, each at its own spot in the square.
 */
public final class RainField {
    private RainField() {}

    /**
     * One shell of rain round the eye. {@code cell}: the square's side. {@code r0..r1}: how near and how far it's
     * drawn ({@code fadeIn}: over how many blocks it comes in from r0). {@code tracks}: trains per square, at the
     * heaviest. {@code period}: blocks between the drops of a train. {@code cap}: how far above and below the eye.
     * {@code wMin..wMax}: a streak's width; {@code lenMul}: its length, times the plain one; {@code alpha}: how solid;
     * {@code lodFar}: how much of it is left at r1.
     */
    public record Layer(float cell, float r0, float r1, float fadeIn, int tracks, float period, float cap, float wMin, float wMax, float lenMul,
                        float alpha, float lodFar, int salt) {}

    /** Right round you: single drops, thick enough to fill the view at arm's length. */
    public static final Layer CLOSE = new Layer(1f, 0f, 8f, 0f, 6, 6f, 16f, 0.008f, 0.018f, 1f, 0.50f, 0.8f, 1);
    /** The body of it: single drops out to twenty blocks. */
    public static final Layer NEAR = new Layer(1f, 5f, 20f, 3f, 8, 12f, 16f, 0.010f, 0.022f, 1f, 0.50f, 0.4f, 3);
    /** Beyond: long faint strands, each standing for many drops, that run together into sheets and are lost in the fog. */
    public static final Layer FAR = new Layer(3f, 14f, 48f, 7f, 5, 24f, 32f, 0.09f, 0.20f, 3.5f, 0.11f, 0.6f, 2);

    public static int hash(int a, int b, int c) {
        int h = a * 0x9E3779B1 ^ Integer.rotateLeft(b * 0x85EBCA77, 13) ^ c * 0xC2B2AE3D;
        h ^= h >>> 15;
        h *= 0x2C1B3C6D;
        h ^= h >>> 12;
        h *= 0x297A2D39;
        h ^= h >>> 15;
        return h;
    }

    private static final float[] NOISE = new float[64 * 64];

    static {
        for (int i = 0; i < NOISE.length; i++) NOISE[i] = (hash(i & 63, i >> 6, 77) >>> 8) * (1f / 16777216f);
    }

    /** Soft blotches, 0..1, one to a unit (the same again every 64): where the rain is thick and where it's thin. */
    public static float noise(double x, double z) {
        double bx = Math.floor(x), bz = Math.floor(z);
        float fx = (float) (x - bx), fz = (float) (z - bz);
        fx = fx * fx * (3f - 2f * fx);
        fz = fz * fz * (3f - 2f * fz);
        int ix = (int) (long) bx, iz = (int) (long) bz;
        int x0 = ix & 63, x1 = ix + 1 & 63, z0 = (iz & 63) << 6, z1 = (iz + 1 & 63) << 6;
        float a = NOISE[x0 | z0], b = NOISE[x1 | z0], c = NOISE[x0 | z1], d = NOISE[x1 | z1];
        return a + (b - a) * fx + (c - a) * fz + (a - b - c + d) * fx * fz;
    }

    /** A track's own word: everything about it comes out of this. */
    public static int track(Layer layer, int cellX, int cellZ, int k) {
        return hash(cellX, cellZ, k * 31 + layer.salt());
    }

    /** 0..1: the lighter the rain, the fewer tracks run (those with the low numbers). */
    public static float rank(int track) {
        return (track & 0xFFF) * (1f / 4096f);
    }

    /** How fast this track's drops fall, against the rain's own speed (0.8..1.2: big drops and small). */
    public static float speed(int track) {
        return 0.8f + 0.4f * ((track >>> 12 & 0x3FF) * (1f / 1024f));
    }

    /** The height of the track's drop number {@code n}, once the rain has fallen {@code fall} blocks in all. */
    public static double height(Layer layer, int track, double fall, int n) {
        return (track >>> 22) * (1f / 1024f) * layer.period() - speed(track) * fall + n * (double) layer.period();
    }

    /** A drop's own word (where in its square, how wide, how bright). */
    public static int drop(int track, int n) {
        return hash(track, n, 0x51ED);
    }

    /**
     * Can a raindrop be at this spot: above everything that would stop it (the same test the game's own rain uses:
     * LevelRenderer.renderSnowAndRain), in a biome and at a height where what falls is rain, not snow.
     */
    public static boolean falls(Level level, BlockPos.MutableBlockPos scratch, double x, double y, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
        if (y < top) return false;
        scratch.set(bx, Math.max(top, (int) Math.floor(y)), bz);
        return level.getBiome(scratch).value().getPrecipitationAt(scratch) == Biome.Precipitation.RAIN;
    }
}
