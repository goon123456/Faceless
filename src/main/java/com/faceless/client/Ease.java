package com.faceless.client;

import net.minecraft.util.Mth;

/**
 * How things move: slow out of one place and into the next, past where they were going and back, never dead still.
 * Everything here is worked out from the time alone (no state kept), so it looks the same at any frame rate.
 */
public final class Ease {
    private Ease() {}

    /** 0 before {@code from}, 1 after {@code to}, straight between. */
    public static float span(float t, float from, float to) {
        return to <= from ? (t >= to ? 1f : 0f) : Mth.clamp((t - from) / (to - from), 0f, 1f);
    }

    /** Slow away, slow to arrive. */
    public static float smooth(float x) {
        x = Mth.clamp(x, 0f, 1f);
        return x * x * (3f - 2f * x);
    }

    /** Gathering speed: slow away, arriving at full tilt. */
    public static float in(float x) {
        x = Mth.clamp(x, 0f, 1f);
        return x * x * x;
    }

    /** Fast away, slowing to a stop. */
    public static float out(float x) {
        x = 1f - Mth.clamp(x, 0f, 1f);
        return 1f - x * x * x;
    }

    /** Fast away and past the end by {@code over} (0.1: a tenth too far), then back to it. */
    public static float outBack(float x, float over) {
        x = Mth.clamp(x, 0f, 1f) - 1f;
        float s = over * 17f; // (1.7 goes a tenth too far)
        return 1f + x * x * ((s + 1f) * x + s);
    }

    /**
     * Something on a spring, let go at 0 toward 1 at time 0: it gets there fast, goes past, and rings down. {@code t} in
     * ticks; {@code freq} swings per tick (0.12: a quick snap); {@code damp} how fast the ringing dies (0.25: a few swings).
     */
    public static float spring(float t, float freq, float damp) {
        if (t <= 0f) return 0f;
        return 1f - (float) Math.exp(-damp * t) * Mth.cos(Mth.TWO_PI * freq * t);
    }

    /** A knock that dies away: 0 at time 0, a swing either side, then still. For recoils. */
    public static float ring(float t, float freq, float damp) {
        if (t <= 0f) return 0f;
        return (float) Math.exp(-damp * t) * Mth.sin(Mth.TWO_PI * freq * t);
    }

    /** One hump: up from 0 at {@code from} to 1 at {@code peak}, and down to 0 at {@code to}. Smooth both ways. */
    public static float hump(float t, float from, float peak, float to) {
        return t <= peak ? smooth(span(t, from, peak)) : 1f - smooth(span(t, peak, to));
    }

    /** {@code t}, but only moving on every {@code n}th tick (held in between): stop-motion. */
    public static float held(float t, float n) {
        return Mth.floor(t / n) * n;
    }

    // ---- never still: a wandering value, the same every time it's asked for the same moment

    /** -1..1, the same for the same {@code i} and {@code seed}, nothing to do with its neighbours. */
    public static float hash(int i, int seed) {
        int h = i * 374761393 + seed * 668265263;
        h = (h ^ (h >>> 13)) * 1274126177;
        h ^= h >>> 16;
        return (h & 0xFFFFFF) / (float) 0x7FFFFF - 1f;
    }

    /** -1..1, wandering smoothly as {@code t} goes by (about one turn per unit of t). */
    public static float noise(float t, int seed) {
        int i = Mth.floor(t);
        float f = t - i;
        return Mth.lerp(f * f * (3f - 2f * f), hash(i, seed), hash(i + 1, seed));
    }

    /** A shake: slow sway, a quicker rattle and a fine buzz under it, -1..1 or so. {@code t} in ticks. */
    public static float shake(float t, int seed) {
        return 0.55f * noise(t * 0.45f, seed) + 0.33f * noise(t * 1.3f, seed + 17) + 0.12f * noise(t * 3.7f, seed + 41);
    }
}
