package com.faceless.death;

import net.minecraft.util.Mth;

/**
 * How a tearing goes, tick by tick (see haunt/Butcher): not one even pull but heaves. He hauls, the body gives a
 * little and holds; he eases off a breath and hauls again, further each time; the last haul doesn't slow, it goes
 * straight through. Worked out from the time alone: the same every time, for everyone.
 */
public final class TearCurve {
    private TearCurve() {}

    public static final int GRAB = 4;    // the halves take the victim's place, held by his tendrils
    public static final int LIFT = 16;   // he lifts them off the ground
    public static final int PULL = 34;   // he starts to pull (until then they fight him)
    public static final int SNAP = 96;   // they come apart
    public static final int GONE = 132;  // and he's gone

    /** When each heave starts, and how far apart (0..1) they are by the end of it. The last one is the one that breaks them. */
    private static final float[] AT = {PULL, 45, 58, 72, 85, SNAP};
    private static final float[] TO = {0f, 0.13f, 0.31f, 0.53f, 0.74f, 1f};
    /** How long a heave takes to land (the rest of the time until the next is the body holding), and how much it gives back. */
    private static final float HAUL = 6f, GIVE = 0.14f;

    public static int heaves() {
        return AT.length - 1;
    }

    /** The tick heave {@code i} starts on. */
    public static int heaveAt(int i) {
        return (int) AT[Mth.clamp(i, 0, AT.length - 1)];
    }

    /** Which heave this is (-1 before the first). */
    public static int heave(float t) {
        if (t < AT[0]) return -1;
        for (int i = AT.length - 2; i >= 0; i--) if (t >= AT[i]) return i;
        return -1;
    }

    /** Ticks since the latest heave began (a long time, before the first). */
    public static float sinceHeave(float t) {
        int i = heave(t);
        return i < 0 ? 1000f : t - AT[i];
    }

    /** Where heave {@code i} leaves from: where the one before got to, less what it gave back. */
    private static float from(int i) {
        return i == 0 ? 0f : TO[i] - GIVE * (TO[i] - TO[i - 1]);
    }

    /** How far apart they've been pulled, 0 (whole) to 1 (the moment they part). */
    public static float stretch(float t) {
        int i = heave(t);
        if (i < 0) return 0f;
        if (t >= SNAP) return 1f;
        float u = t - AT[i], from = from(i), to = TO[i + 1];
        if (i == AT.length - 2) {
            // the last: slow to start, and still speeding up as it goes through
            float x = u / (AT[i + 1] - AT[i]);
            return from + (to - from) * (0.25f * x + 0.75f * x * x * x);
        }
        if (u < HAUL) {
            float x = 1f - u / HAUL;
            return from + (to - from) * (1f - x * x * x);
        }
        float x = Mth.clamp((u - HAUL) / (AT[i + 1] - AT[i] - HAUL), 0f, 1f);
        return to - GIVE * (to - TO[i]) * x * x * (3f - 2f * x);
    }

    /** How hard he's hauling this moment, 0..1: a kick at the start of each heave, easing while the body holds; harder each time. */
    public static float strain(float t) {
        int i = heave(t);
        if (i < 0 || t >= SNAP) return 0f;
        float u = t - AT[i], most = 0.5f + 0.5f * i / (AT.length - 2f);
        float on = Mth.clamp(u / 2f, 0f, 1f);
        if (i == AT.length - 2) return most * on; // (the last one never lets up)
        float off = Mth.clamp((u - HAUL) / (AT[i + 1] - AT[i] - HAUL), 0f, 1f);
        return most * on * (1f - 0.6f * off * off * (3f - 2f * off));
    }

    /** Being lifted off the ground, 0..1: a dip first (he takes the weight), up, a little too far, and settling. */
    public static float lift(float t) {
        float u = t - LIFT;
        if (u <= 0f) return 0f;
        if (u < 3f) return -0.1f * Mth.sin(Mth.PI * u / 3f);
        float x = Mth.clamp((u - 3f) / 13f, 0f, 1f) - 1f;
        return 1f + 2.3f * x * x * x + 1.3f * x * x;
    }
}
