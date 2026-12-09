package com.faceless.death;

import java.util.List;

/**
 * The ways he leaves someone on one of his trees (a player he's taken, or the bodies already there):
 * <ul>
 * <li>{@link #CHEST}: run through on the low branch, in at the back and out of the chest.</li>
 * <li>{@link #CROWN}: up high in the crown, run through by three at once: the chest, the belly from below, a thigh.</li>
 * <li>{@link #STAKE}: sat down onto the low branch's upturned point, in between the legs and out of the top of the head.</li>
 * <li>{@link #BACK}: laid face up over the low branch's end, its point up through the back and out of the belly, head,
 * arms and legs hanging.</li>
 * <li>{@link #THROAT}: pinned against the trunk by a branch through the neck, feet off the ground.</li>
 * </ul>
 *
 * <p>The branches through them are described here once, for both: from where on the body, to where, in the body's own
 * terms (see {@link Spike}), and drawn by whatever's drawing it (client/ImpalePose for a player, client/CorpseRenderer
 * for a body).
 */
public enum ImpaleWay {
    CHEST, CROWN, STAKE, BACK, THROAT;

    public static ImpaleWay of(int i) {
        ImpaleWay[] all = values();
        return i >= 0 && i < all.length ? all[i] : CHEST;
    }

    /** Places on a body that a branch goes in or out at. */
    public static final int NECK = 0, BREAST = 1, BELLY = 2, CROTCH = 3, CROWN_OF_HEAD = 4, THIGH = 5;

    /**
     * A branch through someone: from the place {@code from} on them, moved {@code fr, fu, fb} along their right, up and
     * back (in blocks, for a person of a player's size), to the place {@code to} moved {@code tr, tu, tb}; {@code r}
     * thick; bloody from {@code blood} of the way along (where it goes into them) on to its point.
     */
    public record Spike(int from, double fr, double fu, double fb, int to, double tr, double tu, double tb, double r, float blood) {}

    private static final Spike THROUGH_CHEST = new Spike(BREAST, 0, 0, 0.5, BREAST, 0, 0.03, -0.62, 0.1, 0.36f);
    private static final Spike THROUGH_BELLY = new Spike(BELLY, 0, -0.55, 0.5, BELLY, 0, 0.14, -0.5, 0.085, 0.47f);
    private static final Spike THROUGH_THIGH = new Spike(THIGH, 0, -0.7, 0.12, THIGH, 0, 0.34, -0.24, 0.07, 0.55f);
    private static final Spike UP_THROUGH = new Spike(CROTCH, 0, -0.95, 0.02, CROWN_OF_HEAD, 0, 0.42, -0.03, 0.095, 0.38f);
    private static final Spike UP_FROM_BACK = new Spike(BELLY, 0, 0, 0.85, BELLY, 0, 0, -0.52, 0.1, 0.55f);
    private static final Spike NECK_THROUGH = new Spike(NECK, 0, 0, 0.6, NECK, 0, 0.02, -0.48, 0.085, 0.5f);

    /** The branches through them; for the crown, the first {@code left} of the three (they come out last first). */
    public List<Spike> spikes(int left) {
        return switch (this) {
            case CHEST -> List.of(THROUGH_CHEST);
            case CROWN -> List.of(THROUGH_CHEST, THROUGH_BELLY, THROUGH_THIGH).subList(0, Math.max(1, Math.min(3, left)));
            case STAKE -> List.of(UP_THROUGH);
            case BACK -> List.of(UP_FROM_BACK);
            case THROAT -> List.of(NECK_THROUGH);
        };
    }

    /**
     * Where someone on a branch this way stands (their feet), out along the branch from the middle of its block (see
     * haunt/Impaling; client/ImpalePose finds the branch again from it). Sat on the upturned point: their crotch half a
     * block over the limb's end and a little past it, so it bends up into them. Laid face up: their back just over the
     * limb, their belly past its point, their eyes (which they're turned about) the rest of the way out. Pinned by the
     * neck: far enough out from the trunk that their head (forced back) doesn't go into it.
     */
    public double feetOut() {
        return switch (this) {
            case CHEST, CROWN, STAKE -> 0.55;
            case BACK -> 0.7 + 0.74;
            case THROAT -> -0.15;
        };
    }

    /** ...and up from the bottom of its block (see feetOut). */
    public double feetUp() {
        return switch (this) {
            case CHEST, CROWN -> -0.8;
            case STAKE -> 1.0 - 0.69;
            case BACK -> 0.74 - 1.62;
            case THROAT -> 0.5 - 1.424;
        };
    }

    /** How many branches are through them at first. */
    public int count() {
        return this == CROWN ? 3 : 1;
    }

    /** Pulling yourself free of it (see haunt/Impaling): how many tries; how wide the mark (times the usual); null if there's no getting off. */
    public int tries() {
        return this == THROAT ? 3 : this == STAKE ? 0 : 4;
    }

    public float zoneScale() {
        return this == BACK ? 0.6f : this == THROAT ? 0.75f : 1f;
    }
}
