package com.faceless.entity;

/**
 * How he's held, this frame, when he's being put somewhere by hand rather than standing as he does: the one in your
 * face (see client/Jumpscares). Plain numbers only: it's filled in on the client, each frame, and read by his model and
 * renderer; the world (the server) never has one.
 *
 * <p>Angles are radians unless they say degrees. Points are in the world.
 */
public final class ScarePose {
    /** Not there at all this frame (between one place and the next). */
    public boolean visible = true;
    /** At least this much light on him (0..15), whatever the dark: caught as if by a flash. */
    public int light = 0;

    // ---- the whole of him, turned about a point this high up him (blocks): tipped forward (+) / back, rolled to his left (+) / right
    public float pivot = 1.6f, pitchDeg, rollDeg;
    /** Drawn out taller (1: as he is). */
    public float stretch = 1f;

    // ---- his body
    /** Bent forward from the hips (+), turned at the waist to his left (+), leant to his left (+). */
    public float bow, twist, lean;
    /** Knees bent this far (each thigh's angle): his hips come down, his feet stay where they were. */
    public float crouch;
    /** His hips lower still, by this much (blocks): for when his legs are put somewhere else (crawling). */
    public float sink;
    /** His legs put where they're told instead ({@link #legs} 0 not at all .. 1 wholly): thigh forward (-) / back, thigh out to its side, knee. */
    public float legs;
    public final float[] thighX = new float[2], thighOut = new float[2], knee = new float[2];

    // ---- his head
    /** 0..1: he's looking at {@link #lookX} (y, z): wherever the rest of him is. */
    public float look;
    public double lookX, lookY, lookZ;
    /** His head on one side (about the way it's facing): + toward his left shoulder. And nodded further (+ down) than looking asks. */
    public float tilt, nod;

    // ---- his hands (0 his right, 1 his left)
    /** 0..1: this hand's put on its point ({@link #handX} y z), the elbow swung toward {@link #elbowX} y z (a direction in the world), the palm turned to face {@link #palmX} y z (the same). */
    public final float[] reach = new float[2];
    public final double[] handX = new double[2], handY = new double[2], handZ = new double[2];
    public final float[] elbowX = new float[2], elbowY = {-0.3f, -0.3f}, elbowZ = new float[2];
    public final float[] palmX = new float[2], palmY = {-1f, -1f}, palmZ = new float[2];
    /**
     * The way the hand itself points, wrist to fingers (a direction in the world): the arm is bent to bring it in that
     * way. All zero: however the arm happens to bring it.
     */
    public final float[] pointX = new float[2], pointY = new float[2], pointZ = new float[2];
    /** Fingers: 0 bent back and wide open .. 1 closed; and how far apart (1: as wide as they go). */
    public final float[] curl = new float[2], spread = {0.6f, 0.6f};
    /** The second elbow, folded further than the reach needs (0 not .. 1 right up): held so, and let go, the hand flicks out. */
    public final float[] kink = new float[2];
    /** His fingers closing one after the other, the little one first (0: all together .. 1: a wave across the hand). */
    public final float[] ripple = new float[2];
    /** How much his fingers feel at the air (1: as they do; 0: dead still). */
    public float feel = 1f;
    /** His hands' size (1: as they are). */
    public float handScale = 1f;

    // ---- what grows from his back
    /** How stirred up (0..1), how near to striking (0..1), how far over his shoulders and at you they curl (0 .. 1 and past it). */
    public float agitation, lash, tendrilCurl;
    /** Their own clock (ticks, but running as fast as they're moving: never jumped). */
    public float tendrilClock;
}
