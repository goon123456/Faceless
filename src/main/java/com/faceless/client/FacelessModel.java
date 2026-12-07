package com.faceless.client;

import com.faceless.Faceless;
import com.faceless.entity.FacelessEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

/**
 * Roughly 3.4 blocks tall, in a black suit with the jacket hanging open.
 *
 * Arms that hang past the knees, with a joint too many (two elbows), ending in long three-jointed fingers and a
 * thumb, that twitch. They wave, slowly and boneless; they beckon, the long fingers curling; one holds a child's hand.
 * His chest rises and falls. Now and then his head snaps to one side and slowly straightens.
 * When he walks, he walks: long steps, each foot put down and left where it is while he goes over it.
 * The jacket's tails and its open front move in the wind; the shoulders are padded, the collar turned up.
 * Six long tapering tendrils drift behind him like seaweed (and three more hang from the small of his back, down to the ground); they curl over his shoulders toward
 * you as you come closer, and lash when he's about to take you.
 *
 * Texture: textures/entity/faceless.png, 128x128 (made by tools/GenTextures.java).
 */
public class FacelessModel extends HierarchicalModel<FacelessEntity> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(Faceless.id("faceless"), "main");

    /** Six over his shoulders (0..5), and three that hang from the small of his back (6..8), down toward the ground. */
    public static final int TENDRILS = 9, RISING = 6;
    public static final int SEGMENTS = 14;
    private static final float SEGMENT_LENGTH = 2.6f;
    private static final float[] TENDRIL_X = {-2.6f, -1.6f, -0.6f, 0.6f, 1.6f, 2.6f, -1.8f, 0f, 1.8f};
    /** How far down his back each grows from (model pixels below the top of his torso). */
    private static final float[] TENDRIL_Y = {3f, 5f, 3f, 5f, 3f, 5f, 11f, 12f, 11f};
    private static final int FINGERS = 4;
    /** Where each finger grows from across the palm (three pixels wide): apart, so you can count them. */
    private static final float[] FINGER_X = {-1.2f, -0.4f, 0.4f, 1.2f};
    /** Each finger's three bones, counting from the thumb: index, middle (the longest), ring, little. */
    private static final float[][] FINGER_BONES = {{2.5f, 2.2f, 2.0f}, {2.8f, 2.4f, 2.15f}, {2.6f, 2.25f, 2.0f}, {2.1f, 1.85f, 1.65f}};
    /** How thick each bone is: thinner toward the tip. */
    private static final float[] BONE_WIDTH = {0.56f, 0.5f, 0.44f};

    private final ModelPart root;
    /** Everything above his hips (it turns about them: see {@link #applyScare}); his legs hang from the root. */
    private final ModelPart upper;
    private final ModelPart head, torso, leftFlap, rightFlap, tie;
    /** The jacket's tails at his back (his right, his left): they hang over his legs and move in the wind. */
    private final ModelPart[] tail = new ModelPart[2];
    /** The wind on him this frame, in his own frame: from behind (+) or in front (-), and from his left (+) or right (-). Set by setupAnim. */
    private float windBack, windSide, windStrength;
    private final ModelPart[] upperArm = new ModelPart[2], forearm = new ModelPart[2], wrist = new ModelPart[2], hand = new ModelPart[2];
    private final ModelPart[][] finger = new ModelPart[2][FINGERS], fingerMid = new ModelPart[2][FINGERS], fingerTip = new ModelPart[2][FINGERS];
    private final ModelPart[] thumb = new ModelPart[2], thumbTip = new ModelPart[2];
    private final ModelPart[] thigh = new ModelPart[2], shin = new ModelPart[2], shoe = new ModelPart[2];
    private final ModelPart[][] tendrils = new ModelPart[TENDRILS][SEGMENTS];

    // ---- holding someone (set by FacelessRenderer before each frame; zero otherwise)
    /** 0..1: how firmly his hands are on them. */
    public float grip;
    /** Where each hand (0 = his right, 1 = his left) grips, in model pixels. */
    public final org.joml.Vector3f[] gripAt = {new org.joml.Vector3f(), new org.joml.Vector3f()};
    /** Tendrils (bit i) that are busy holding them: drawn by the renderer instead, reaching from the same root. */
    public int hiddenTendrils;
    /** Each arm's share of {@link #grip} (his right, his left): one hand can hold something while the other doesn't. */
    public final float[] armGrip = {1f, 1f};
    /** Whether he looks down at what he's holding (prey does; a child's hand doesn't). */
    public boolean lookAtHeld = true;
    /** Tearing someone: how hard he's hauling this frame (0..1), and the kick back through him when they give (-1..1, dying away). */
    public float haul, recoil;

    // ---- his hands, talking to you (set by FacelessRenderer before each frame; none otherwise)
    public static final int WAVE = 1, BECKON = 2;
    /** What his right hand is doing (0 nothing, WAVE, BECKON), how long it's been at it (ticks), and how much (0..1). */
    public int gesture;
    public float gestureTime, gestureWeight;
    /** 0..1: he's keeping his hands to himself (luring you: waving, beckoning, a child by the hand), so he doesn't reach for you. */
    public float calm;

    // ---- walking (set before each frame by whoever draws him: setupAnim for him, FacelessPlayers for a player as him)
    /** How far through his stride he is, in whole strides (two steps); and how long one step is, in model pixels. */
    public float gait, stepLength = 19f;
    /** 0..1 each: walking; turning on the spot (his feet shuffle round); off the ground (his legs hang). */
    public float walking, shuffling, dangling;
    /** How fast he's going (blocks a tick), and how fast he's turning (degrees a tick, + to his right). */
    public float pace, turning;

    /** Shoulder to the second elbow (the bone that bends), and on to where the hand closes (held straight when he grips). */
    private static final float UPPER_ARM = 12f, FOREARM_TO_GRIP = 23f;
    /** The lower arm's two bones: elbow to the second elbow, and on to where the hand closes. */
    private static final float LOWER_ARM = 10f, WRIST_TO_GRIP = 13f;
    private static final float[] SHOULDER_X = {-4.5f, 4.5f};
    private static final float SHOULDER_Y = -23.5f;
    /** Where his hips are (model pixels: the ground is 24), and how long each half of a leg is. */
    private static final float HIP_Y = -6f, LEG_BONE = 14f;
    /** Where his elbows go when he holds someone: well out to his sides, a little down (mirrored for his right arm). */
    private static final float POLE_OUT = 1f, POLE_DOWN = 0.8f, POLE_BACK = -0.2f;
    // ---- put somewhere by hand (the one in your face: set by FacelessRenderer before each frame; null otherwise)
    @javax.annotation.Nullable public com.faceless.entity.ScarePose scare;
    /** Where his hands go, which way his elbows swing, which way his palms face, and what he's looking at: in model pixels / model directions, as he stands (before he bends). */
    public final org.joml.Vector3f[] scareHand = {new org.joml.Vector3f(), new org.joml.Vector3f()}, scareElbow = {new org.joml.Vector3f(), new org.joml.Vector3f()},
            scarePalm = {new org.joml.Vector3f(), new org.joml.Vector3f()}, scarePoint = {new org.joml.Vector3f(), new org.joml.Vector3f()};
    public final org.joml.Vector3f scareLook = new org.joml.Vector3f();
    /** His tendrils' clock when it isn't just his age (NaN: it is), and how much further they curl over at you. */
    private float tendrilClock = Float.NaN, extraCurl;

    /** Which way each hand closes, in model space (+y is down): over their shoulders unless told otherwise. */
    public final org.joml.Vector3f[] squeeze = {new org.joml.Vector3f(0f, 1f, 0f), new org.joml.Vector3f(0f, 1f, 0f)};

    /** Where tendril {@code i} grows from, in model pixels. */
    public static org.joml.Vector3f tendrilRoot(int i) {
        return new org.joml.Vector3f(TENDRIL_X[i], -24f + TENDRIL_Y[i], 1.5f);
    }

    public FacelessModel(ModelPart root) {
        this.root = root;
        this.upper = root.getChild("upper");
        this.head = upper.getChild("head");
        this.torso = upper.getChild("torso");
        this.leftFlap = torso.getChild("left_flap");
        this.rightFlap = torso.getChild("right_flap");
        this.tie = torso.getChild("tie");
        this.tail[0] = torso.getChild("right_tail");
        this.tail[1] = torso.getChild("left_tail");
        String[] sides = {"right", "left"};
        for (int s = 0; s < 2; s++) {
            upperArm[s] = upper.getChild(sides[s] + "_arm");
            forearm[s] = upperArm[s].getChild("forearm");
            wrist[s] = forearm[s].getChild("wrist");
            hand[s] = wrist[s].getChild("hand");
            for (int f = 0; f < FINGERS; f++) {
                finger[s][f] = hand[s].getChild("finger_" + f);
                fingerMid[s][f] = finger[s][f].getChild("mid");
                fingerTip[s][f] = fingerMid[s][f].getChild("tip");
            }
            thumb[s] = hand[s].getChild("thumb");
            thumbTip[s] = thumb[s].getChild("tip");
            thigh[s] = root.getChild(sides[s] + "_leg");
            shin[s] = thigh[s].getChild("shin");
            shoe[s] = shin[s].getChild("shoe");
        }
        for (int i = 0; i < TENDRILS; i++) {
            ModelPart part = torso.getChild("tendril_" + i);
            for (int j = 0; j < SEGMENTS; j++) {
                tendrils[i][j] = part;
                if (j < SEGMENTS - 1) part = part.getChild("seg_" + (j + 1));
            }
        }
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition r = mesh.getRoot();

        // y = 24 is the ground. Everything above is negative. The front of him faces -z.
        // (his hips: head, body and arms all hang off this, so he can bend there; nothing of its own to draw)
        PartDefinition up = r.addOrReplaceChild("upper", CubeListBuilder.create(), PartPose.offset(0f, HIP_Y, 0f));
        up.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 0).addBox(-3f, -7f, -3f, 6, 7, 6)
                .texOffs(24, 0).addBox(-1f, 0f, -1f, 2, 1, 2), PartPose.offset(0f, -25f - HIP_Y, 0f));

        PartDefinition torso = up.addOrReplaceChild("torso", CubeListBuilder.create().texOffs(0, 14)
                .addBox(-3.5f, 0f, -1.5f, 7, 18, 3), PartPose.offset(0f, -24f - HIP_Y, 0f));
        // The jacket hangs open: the white shirt and red tie show down the middle.
        torso.addOrReplaceChild("right_flap", CubeListBuilder.create().texOffs(24, 6)
                .addBox(0f, 0f, -0.5f, 2, 17, 1), PartPose.offset(-3.7f, 0.3f, -1.6f));
        torso.addOrReplaceChild("left_flap", CubeListBuilder.create().texOffs(36, 6).mirror()
                .addBox(-2f, 0f, -0.5f, 2, 17, 1), PartPose.offset(3.7f, 0.3f, -1.6f));
        torso.addOrReplaceChild("tie", CubeListBuilder.create().texOffs(48, 6)
                .addBox(-0.5f, 0f, -0.5f, 1, 8, 1), PartPose.offset(0f, 1f, -1.9f));
        // the shirt collar, turned up either side of his neck
        torso.addOrReplaceChild("collar", CubeListBuilder.create().texOffs(100, 0)
                .addBox(-2.2f, -1f, -1.9f, 1, 2, 1).texOffs(100, 0).mirror().addBox(1.2f, -1f, -1.9f, 1, 2, 1), PartPose.ZERO);
        // the jacket's tails, split up the back, hanging from his waist over his legs
        torso.addOrReplaceChild("right_tail", CubeListBuilder.create().texOffs(80, 0)
                .addBox(-3.6f, 0f, 0f, 3.5f, 9, 0.6f), PartPose.offset(0f, 13f, 1.25f));
        torso.addOrReplaceChild("left_tail", CubeListBuilder.create().texOffs(92, 0).mirror()
                .addBox(0.1f, 0f, 0f, 3.5f, 9, 0.6f), PartPose.offset(0f, 13f, 1.25f));

        for (int s = 0; s < 2; s++) {
            String side = s == 0 ? "right" : "left";
            float x = s == 0 ? -4.5f : 4.5f;
            // shoulder, elbow, and a second elbow further down the long forearm (a joint too many), then the wrist
            PartDefinition arm = up.addOrReplaceChild(side + "_arm", CubeListBuilder.create().texOffs(s * 8, 36)
                    .addBox(-1f, 0f, -1f, 2, 12, 2)
                    // the jacket's padded shoulder, square and a little too wide
                    .texOffs(100, 6 + s * 6).addBox(-1.4f, -0.6f, -1.4f, 2.8f, 2.4f, 2.8f), PartPose.offset(x, -23.5f - HIP_Y, 0f));
            PartDefinition fore = arm.addOrReplaceChild("forearm", CubeListBuilder.create().texOffs(16 + s * 8, 36)
                    .addBox(-1f, 0f, -1f, 2, 10, 2, new CubeDeformation(-0.05f)), PartPose.offset(0f, 12f, 0f));
            PartDefinition low = fore.addOrReplaceChild("wrist", CubeListBuilder.create().texOffs(56 + s * 8, 36)
                    .addBox(-1f, 0f, -1f, 2, 9, 2, new CubeDeformation(-0.1f)), PartPose.offset(0f, 10f, 0f));
            // the hand: a long palm, wider than the wrist
            PartDefinition hand = low.addOrReplaceChild("hand", CubeListBuilder.create().texOffs(32 + s * 8, 36)
                    .addBox(-1.5f, 0f, -0.5f, 3, 4, 1), PartPose.offset(0f, 9f, 0f));
            // four long fingers, apart, three joints each (the middle one longest); a thumb on the palm's side
            float in = s == 0 ? 1f : -1f; // toward his middle: the thumb's side
            for (int f = 0; f < FINGERS; f++) {
                float[] bones = FINGER_BONES[fromThumb(s, f)];
                PartDefinition finger = hand.addOrReplaceChild("finger_" + f, bone(48, bones[0], BONE_WIDTH[0]),
                        PartPose.offset(FINGER_X[f], 3.7f, 0f));
                PartDefinition mid = finger.addOrReplaceChild("mid", bone(48, bones[1], BONE_WIDTH[1]), PartPose.offset(0f, bones[0] - 0.1f, 0f));
                mid.addOrReplaceChild("tip", bone(52, bones[2], BONE_WIDTH[2]), PartPose.offset(0f, bones[1] - 0.1f, 0f));
            }
            PartDefinition thumb = hand.addOrReplaceChild("thumb", bone(48, 2.2f, 0.6f), PartPose.offset(in * 1.25f, 0.9f, 0.2f));
            thumb.addOrReplaceChild("tip", bone(52, 2f, 0.48f), PartPose.offset(0f, 2.1f, 0f));

            PartDefinition leg = r.addOrReplaceChild(side + "_leg", CubeListBuilder.create().texOffs(s * 12, 56)
                    .addBox(-1.5f, 0f, -1.5f, 3, 14, 3), PartPose.offset(s == 0 ? -1.8f : 1.8f, -6f, 0f));
            PartDefinition shin = leg.addOrReplaceChild("shin", CubeListBuilder.create().texOffs(24 + s * 12, 56)
                    .addBox(-1.5f, 0f, -1.5f, 3, 14, 3, new CubeDeformation(-0.08f)), PartPose.offset(0f, 14f, 0f));
            shin.addOrReplaceChild("shoe", CubeListBuilder.create().texOffs(48, 56)
                    .addBox(-1.5f, 0f, -3.5f, 3, 2, 5), PartPose.offset(0f, 14f, 0f));
        }

        // Tendrils grow from between his shoulder blades: ten segments each, thinner toward the tips.
        for (int i = 0; i < TENDRILS; i++) {
            PartDefinition part = torso.addOrReplaceChild("tendril_" + i, segment(0),
                    PartPose.offset(TENDRIL_X[i], TENDRIL_Y[i], 1.5f));
            for (int j = 1; j < SEGMENTS; j++) {
                part = part.addOrReplaceChild("seg_" + j, segment(j), PartPose.offset(0f, 0f, SEGMENT_LENGTH));
            }
        }
        return LayerDefinition.create(mesh, 128, 128);
    }

    /** Width of tendril segment {@code j}: thick at the root, a thread at the tip. */
    public static float segmentWidth(int j) {
        return 1.8f - j * (1.4f / (SEGMENTS - 1));
    }

    private static CubeListBuilder segment(int j) {
        float w = segmentWidth(j);
        // Slightly longer than the gap to the next one, so the joints never show daylight.
        return CubeListBuilder.create().texOffs(64, 0).addBox(-w / 2f, -w / 2f, 0f, w, w, SEGMENT_LENGTH + 0.3f);
    }

    /** Which finger {@code f} of hand {@code s} is, counting from the thumb (0 the index finger, 3 the little one). */
    private static int fromThumb(int s, int f) {
        return s == 0 ? FINGERS - 1 - f : f;
    }

    /** One bone of a finger, {@code length} long from its knuckle, reaching a little back into the bone before it (so a bent joint shows no gap). */
    private static CubeListBuilder bone(int u, float length, float width) {
        float h = width / 2f;
        return CubeListBuilder.create().texOffs(u, 36).addBox(-h, -0.2f, -h, width, length + 0.2f, width);
    }

    @Override
    public ModelPart root() {
        return root;
    }

    @Override
    public void setupAnim(FacelessEntity entity, float limbSwing, float limbSwingAmount, float age,
                          float netHeadYaw, float headPitch) {
        feelWind(entity);
        float dist = distanceToCamera(entity);
        com.faceless.entity.ScarePose sp = scare;
        float lashNow = sp != null ? sp.lash : lash(dist) * (1f - calm);
        // (his tendrils' own time runs faster the nearer he is to striking: counted up as it goes, so it never jumps)
        tendrilClock = sp != null ? sp.tendrilClock : flow(entity, age, 1f + 3f * lashNow);
        extraCurl = sp != null ? sp.tendrilCurl : 0f;
        // how he's walking, from the ground he's covered (see FacelessEntity.clientMotion); put somewhere by hand, he isn't
        float pt = Mth.clamp(age - entity.tickCount, 0f, 1f);
        gait = Mth.lerp(pt, entity.gaitO, entity.gait);
        walking = sp != null ? 0f : Mth.lerp(pt, entity.walkingO, entity.walking);
        shuffling = sp != null ? 0f : Mth.lerp(pt, entity.shufflingO, entity.shuffling);
        pace = Mth.lerp(pt, entity.paceO, entity.pace);
        turning = sp != null ? 0f : Mth.lerp(pt, entity.turningO, entity.turning);
        stepLength = FacelessEntity.stepLength(pace) * 16f;
        dangling = 0f;
        pose(netHeadYaw, headPitch, age, sp != null ? sp.agitation : agitation(dist), lashNow, entity.getId());
        tendrilClock = Float.NaN;
        extraCurl = 0f;
        applyGesture();
        if (haul != 0f || recoil != 0f) {
            // He puts his back into it: leaning away from them on every heave, shuddering with it; and rocked back when they part.
            upper.xRot += -0.13f * haul - 0.2f * recoil;
            upper.zRot += 0.02f * haul * Ease.shake(age * 1.4f, entity.getId() + 77);
        }
        applyGrip(age);
        if (grip > 0f && lookAtHeld) {
            // (looking down at what he's doing, his head tipping slowly to one side and the other, as if it interested him)
            head.zRot += grip * (0.2f * Mth.sin(age * 0.045f) + 0.05f * haul);
        }
        if (sp != null) applyScare(sp, age);
    }

    // ================================================================ put somewhere by hand

    /**
     * Him as he's told to be this frame (see {@link com.faceless.entity.ScarePose}): bent at the hips, down on his
     * knees, each hand on its point, his head turned to what he's looking at and tipped over. Over whatever he was
     * doing anyway (breathing, his jacket, his tendrils), which goes on.
     */
    private void applyScare(com.faceless.entity.ScarePose sp, float age) {
        // ---- legs: knees bent, his hips coming down over his feet; or put where they're told
        float c = sp.crouch;
        float drop = LEG_BONE * 2f * (1f - Mth.cos(c)) + sp.sink * 16f;
        for (int s = 0; s < 2; s++) {
            float out = s == 0 ? 1f : -1f;
            thigh[s].xRot += -c;
            shin[s].xRot += 2f * c;
            if (sp.legs > 0f) {
                thigh[s].xRot = Mth.lerp(sp.legs, thigh[s].xRot, sp.thighX[s]);
                thigh[s].zRot = Mth.lerp(sp.legs, thigh[s].zRot, out * sp.thighOut[s]);
                shin[s].xRot = Mth.lerp(sp.legs, shin[s].xRot, sp.knee[s]);
            }
            thigh[s].y += drop;
        }
        // ---- everything above his hips, about them
        upper.y += drop;
        upper.xRot = sp.bow;
        upper.yRot = sp.twist;
        upper.zRot = sp.lean;
        // (from where things are as he stands, to where they are in his bent body's own frame)
        org.joml.Matrix4f inv = new org.joml.Matrix4f().translate(0f, HIP_Y + drop, 0f).rotateZYX(sp.lean, sp.twist, sp.bow)
                .translate(0f, -HIP_Y, 0f).invert();

        // ---- his hands, each on its point
        for (int s = 0; s < 2; s++) {
            float w = sp.reach[s];
            if (w <= 0f) continue;
            org.joml.Vector3f target = inv.transformPosition(new org.joml.Vector3f(scareHand[s]));
            org.joml.Vector3f pole = inv.transformDirection(new org.joml.Vector3f(scareElbow[s]));
            org.joml.Vector3f palm = inv.transformDirection(new org.joml.Vector3f(scarePalm[s]));
            org.joml.Vector3f point = scarePoint[s].lengthSquared() < 1e-6f ? null : inv.transformDirection(new org.joml.Vector3f(scarePoint[s])).normalize();
            if (point != null) handTo(s, target, point, pole, palm, w, sp.kink[s]);
            else armTo(s, target, pole, palm, w, sp.kink[s]);
            float wide = sp.spread[s];
            for (int f = 0; f < FINGERS; f++) {
                int order = fromThumb(s, f);
                // (closing one after the other, the little finger first: a wave across the hand, not a fist made all at once)
                float curl = Mth.clamp(sp.curl[s] * 1.5f - (3 - order) * 0.166f * sp.ripple[s], 0f, 1f);
                if (sp.ripple[s] <= 0f) curl = sp.curl[s];
                // never quite still: each finger feeling at the air, one after the other (less, the tighter they're closed)
                float feel = sp.feel * (1f - 0.7f * curl) * 0.09f * Mth.sin(age * 0.8f + order * 1.1f + s * 2f);
                finger[s][f].xRot = Mth.lerp(w, finger[s][f].xRot, Mth.lerp(curl, -0.3f, 0.9f) + feel);
                fingerMid[s][f].xRot = Mth.lerp(w, fingerMid[s][f].xRot, Mth.lerp(curl, -0.12f, 0.85f) + feel * 0.8f);
                fingerTip[s][f].xRot = Mth.lerp(w, fingerTip[s][f].xRot, Mth.lerp(curl, -0.18f, 0.95f) + feel * 0.6f);
                finger[s][f].zRot = Mth.lerp(w, finger[s][f].zRot, -(f - 1.5f) * 0.26f * wide * (1f - 0.6f * curl));
            }
            float curl = sp.curl[s];
            thumb[s].zRot = Mth.lerp(w, thumb[s].zRot, (s == 0 ? -1f : 1f) * Mth.lerp(curl, 0.95f, 0.25f));
            thumb[s].xRot = Mth.lerp(w, thumb[s].xRot, Mth.lerp(curl, -0.1f, 0.9f));
            thumbTip[s].xRot = Mth.lerp(w, thumbTip[s].xRot, Mth.lerp(curl, -0.1f, 0.6f));
            float big = Mth.lerp(w, 1f, sp.handScale);
            hand[s].xScale = hand[s].yScale = hand[s].zScale = big;
        }

        // ---- his head: at what he's looking at, wherever the rest of him is; and over on one side
        if (sp.look > 0f) {
            org.joml.Vector3f d = inv.transformPosition(new org.joml.Vector3f(scareLook)).sub(0f, -28.5f, 0f);
            if (d.lengthSquared() > 1e-4f) {
                d.normalize();
                // Its face that way; and the top of it as a neck would have it (straight up his spine: then right back,
                // toward his own shoulder blades; chin on his chest: forward). Worked out as three directions, not as
                // "turn, then nod": that way has no answer when he's looking straight up his own back.
                org.joml.Vector3f top = new org.joml.Vector3f(0f, -1f, -d.y);
                top.fma(-top.dot(d), d);
                if (top.lengthSquared() < 1e-5f) top.set(0f, -1f, 0f).fma(d.y, d);
                top.normalize();
                org.joml.Vector3f back = new org.joml.Vector3f(d).negate(), down = new org.joml.Vector3f(top).negate();
                org.joml.Matrix3f m = new org.joml.Matrix3f(new org.joml.Vector3f(down).cross(back), down, back).rotateX(sp.nod).rotateZ(sp.tilt);
                // (as the three turns a model part takes: about z, then y, then x)
                float ey = (float) Math.asin(Mth.clamp(-m.m02(), -1f, 1f));
                float ez = (float) Math.atan2(m.m01(), m.m00()), ex = (float) Math.atan2(m.m12(), m.m22());
                head.xRot = head.xRot + sp.look * Mth.wrapDegrees((ex - head.xRot) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
                head.yRot = head.yRot + sp.look * Mth.wrapDegrees((ey - head.yRot) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
                head.zRot = head.zRot + sp.look * Mth.wrapDegrees((ez - head.zRot) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
            }
        } else {
            head.zRot += sp.tilt;
            head.xRot += sp.nod;
        }
        // (turned about its middle, not where it joins his neck: craned right back it would sink into his shoulders, and
        // what grows from them show through his face; over on one side it would swing out from where it's meant to be)
        org.joml.Vector3f up = new org.joml.Quaternionf().rotationZYX(head.zRot, head.yRot, head.xRot).transform(new org.joml.Vector3f(0f, -3.5f, 0f));
        head.x += -up.x;
        head.y += -3.5f - up.y;
        head.z += -up.z;
    }

    /**
     * Arm {@code s} bent so the hand lands on {@code target} pointing the way it's told ({@code point}: wrist to
     * fingers), its palm facing {@code palm}: the wrist is put where that needs it, the shoulder and first elbow bent to
     * get it there (that elbow swung toward {@code pole}), and the second elbow turned whichever way is left. Blended in
     * by {@code g}; {@code fold} (0..1) holds the hand folded back off its point (let go, it flicks onto it). All in the
     * frame of his upper body.
     */
    private void handTo(int s, org.joml.Vector3f target, org.joml.Vector3f point, org.joml.Vector3f pole, org.joml.Vector3f palm, float g, float fold) {
        org.joml.Vector3f dir = new org.joml.Vector3f(target).fma(-WRIST_TO_GRIP, point).sub(SHOULDER_X[s], SHOULDER_Y, 0f);
        float d = dir.length();
        if (d < 1e-3f) return;
        dir.div(d);
        float dc = Mth.clamp(d, Math.abs(UPPER_ARM - LOWER_ARM) + 0.5f, UPPER_ARM + LOWER_ARM - 0.2f);
        float alpha = (float) Math.acos(Mth.clamp((UPPER_ARM * UPPER_ARM + dc * dc - LOWER_ARM * LOWER_ARM) / (2f * UPPER_ARM * dc), -1f, 1f));
        org.joml.Vector3f perp = new org.joml.Vector3f(pole).fma(-pole.dot(dir), dir);
        if (perp.lengthSquared() < 1e-6f) perp.set(0f, 0f, 1f).fma(-dir.z, dir);
        perp.normalize();
        org.joml.Vector3f ay = new org.joml.Vector3f(dir).mul(Mth.cos(alpha)).fma(Mth.sin(alpha), perp); // shoulder to elbow
        org.joml.Vector3f ax = new org.joml.Vector3f(dir).cross(perp).normalize();                       // the elbow's hinge
        org.joml.Vector3f az = new org.joml.Vector3f(ax).cross(ay);
        org.joml.Vector3f toWrist = new org.joml.Vector3f(dir).mul(dc).fma(-UPPER_ARM, ay);
        float fore = (float) Math.atan2(toWrist.dot(az), toWrist.dot(ay));
        float cf = Mth.cos(fore), sf = Mth.sin(fore);
        org.joml.Vector3f fy = new org.joml.Vector3f(ay).mul(cf).fma(sf, az);
        org.joml.Vector3f fz = new org.joml.Vector3f(az).mul(cf).fma(-sf, ay);
        // the hand's own three directions, as the lower arm sees them: along it, out of its palm, and across
        org.joml.Vector3f hz = new org.joml.Vector3f(palm).fma(-palm.dot(point), point);
        if (hz.lengthSquared() < 1e-5f) hz.set(fz).fma(-fz.dot(point), point);
        if (hz.lengthSquared() < 1e-5f) hz.set(ax).fma(-ax.dot(point), point);
        hz.normalize();
        org.joml.Vector3f hx = new org.joml.Vector3f(point).cross(hz);
        org.joml.Matrix3f m = new org.joml.Matrix3f(
                new org.joml.Vector3f(hx.dot(ax), hx.dot(fy), hx.dot(fz)),
                new org.joml.Vector3f(point.dot(ax), point.dot(fy), point.dot(fz)),
                new org.joml.Vector3f(hz.dot(ax), hz.dot(fy), hz.dot(fz))).rotateX(Mth.clamp(fold, 0f, 1f) * 1.3f);
        upperArm[s].xRot = Mth.lerp(g, upperArm[s].xRot, (float) Math.atan2(ay.z, az.z));
        upperArm[s].yRot = Mth.lerp(g, upperArm[s].yRot, (float) Math.asin(Mth.clamp(-ax.z, -1f, 1f)));
        upperArm[s].zRot = Mth.lerp(g, upperArm[s].zRot, (float) Math.atan2(ax.y, ax.x));
        forearm[s].xRot = Mth.lerp(g, forearm[s].xRot, fore);
        forearm[s].yRot = Mth.lerp(g, forearm[s].yRot, 0f);
        forearm[s].zRot = Mth.lerp(g, forearm[s].zRot, 0f);
        wrist[s].xRot = Mth.lerp(g, wrist[s].xRot, (float) Math.atan2(m.m12(), m.m22()));
        wrist[s].yRot = Mth.lerp(g, wrist[s].yRot, (float) Math.asin(Mth.clamp(-m.m02(), -1f, 1f)));
        wrist[s].zRot = Mth.lerp(g, wrist[s].zRot, (float) Math.atan2(m.m01(), m.m00()));
        hand[s].xRot = Mth.lerp(g, hand[s].xRot, 0f);
        hand[s].yRot = Mth.lerp(g, hand[s].yRot, 0f);
        hand[s].zRot = Mth.lerp(g, hand[s].zRot, 0f);
    }

    /**
     * Arm {@code s} bent at the shoulder and both elbows so the hand lands on {@code target} (the first elbow swung
     * toward {@code pole}), the hand turned so its palm faces {@code palm}. Blended in by {@code g}. All in the frame of
     * his upper body.
     *
     * <p>The long lower arm is held straight when what he's reaching for is far enough off; nearer than that (his own
     * arm's too long to put a hand by his own head) its second elbow folds, the same way round as the first, so the arm
     * comes out, over and back in on itself and the hand arrives from outside. {@code fold} (0..1) folds it further than
     * it needs: held like that, and let go, the hand flicks out.
     */
    private void armTo(int s, org.joml.Vector3f target, org.joml.Vector3f pole, org.joml.Vector3f palm, float g, float fold) {
        org.joml.Vector3f dir = new org.joml.Vector3f(target).sub(SHOULDER_X[s], SHOULDER_Y, 0f);
        float d = dir.length();
        if (d < 1e-3f) return;
        dir.div(d);
        // elbow to the hand's grip, as the crow flies: all of the lower arm, or less (the second elbow bent to make it so)
        float reach = Math.min(d + 3f, Mth.lerp(Mth.clamp(fold, 0f, 1f), FOREARM_TO_GRIP, LOWER_ARM));
        reach = Math.min(FOREARM_TO_GRIP, Math.max(reach, Math.max(Math.abs(d - UPPER_ARM) + 0.6f, 5f)));
        float bend = (float) Math.acos(Mth.clamp((reach * reach - LOWER_ARM * LOWER_ARM - WRIST_TO_GRIP * WRIST_TO_GRIP) / (2f * LOWER_ARM * WRIST_TO_GRIP), -1f, 1f));
        float off = (float) Math.atan2(WRIST_TO_GRIP * Mth.sin(bend), LOWER_ARM + WRIST_TO_GRIP * Mth.cos(bend)); // (how far the first bone points off the straight line to the hand)
        float dc = Mth.clamp(d, Math.abs(UPPER_ARM - reach) + 0.5f, UPPER_ARM + reach - 0.2f);
        float alpha = (float) Math.acos(Mth.clamp((UPPER_ARM * UPPER_ARM + dc * dc - reach * reach) / (2f * UPPER_ARM * dc), -1f, 1f));
        org.joml.Vector3f perp = new org.joml.Vector3f(pole).fma(-pole.dot(dir), dir);
        if (perp.lengthSquared() < 1e-6f) perp.set(0f, 0f, 1f).fma(-dir.z, dir);
        perp.normalize();
        org.joml.Vector3f ay = new org.joml.Vector3f(dir).mul(Mth.cos(alpha)).fma(Mth.sin(alpha), perp); // shoulder to elbow
        org.joml.Vector3f ax = new org.joml.Vector3f(dir).cross(perp).normalize();                       // the elbow's hinge
        org.joml.Vector3f az = new org.joml.Vector3f(ax).cross(ay);
        float ux = (float) Math.atan2(ay.z, az.z);
        float uy = (float) Math.asin(Mth.clamp(-ax.z, -1f, 1f));
        float uz = (float) Math.atan2(ax.y, ax.x);
        org.joml.Vector3f toHand = new org.joml.Vector3f(dir).mul(dc).fma(-UPPER_ARM, ay);
        float straight = (float) Math.atan2(toHand.dot(az), toHand.dot(ay));
        float fore = straight + off, last = fore - bend; // (the way the last bone, and so the hand, ends up pointing)
        float cf = Mth.cos(last), sf = Mth.sin(last);
        org.joml.Vector3f fy = new org.joml.Vector3f(ay).mul(cf).fma(sf, az);
        org.joml.Vector3f fz = new org.joml.Vector3f(az).mul(cf).fma(-sf, ay);
        float twist = Math.abs(palm.dot(fy)) > 0.999f ? 0f : (float) Math.atan2(palm.dot(ax), palm.dot(fz));
        upperArm[s].xRot = Mth.lerp(g, upperArm[s].xRot, ux);
        upperArm[s].yRot = Mth.lerp(g, upperArm[s].yRot, uy);
        upperArm[s].zRot = Mth.lerp(g, upperArm[s].zRot, uz);
        forearm[s].xRot = Mth.lerp(g, forearm[s].xRot, fore);
        forearm[s].yRot = Mth.lerp(g, forearm[s].yRot, 0f);
        forearm[s].zRot = Mth.lerp(g, forearm[s].zRot, 0f);
        wrist[s].xRot = Mth.lerp(g, wrist[s].xRot, -bend);
        wrist[s].yRot = Mth.lerp(g, wrist[s].yRot, 0f);
        wrist[s].zRot = Mth.lerp(g, wrist[s].zRot, 0f);
        hand[s].yRot = Mth.lerp(g, hand[s].yRot, twist);
        hand[s].xRot = Mth.lerp(g, hand[s].xRot, -0.2f);
        hand[s].zRot = Mth.lerp(g, hand[s].zRot, 0f);
    }

    // ================================================================ talking with his hands

    /** His right hand: a slow wave, or beckoning you over. Blended in by {@link #gestureWeight}. */
    private void applyGesture() {
        float w = gestureWeight;
        if (w <= 0f || gesture == 0) return;
        if (gesture == WAVE) wave(0, gestureTime, w);
        else if (gesture == BECKON) beckon(0, gestureTime, w);
    }

    /**
     * A wave, at you: the long arm up high, out to his side and the forearm straight up, the open hand (palm to you, the
     * long fingers spread wide, wriggling) swishing side to side from the second elbow, the hand a beat behind. His head
     * tips toward it. Blended in by {@code w}.
     */
    private void wave(int s, float t, float w) {
        float out = s == 0 ? 1f : -1f; // the way this arm turns to swing out from his side
        float swing = Mth.sin(t * 0.3f), late = Mth.sin(t * 0.3f - 0.7f);
        upperArm[s].xRot = Mth.lerp(w, upperArm[s].xRot, -0.25f);
        upperArm[s].yRot = Mth.lerp(w, upperArm[s].yRot, 0f);
        upperArm[s].zRot = Mth.lerp(w, upperArm[s].zRot, out * 2.5f);
        forearm[s].xRot = Mth.lerp(w, forearm[s].xRot, -0.15f);
        forearm[s].yRot = Mth.lerp(w, forearm[s].yRot, 0f);
        forearm[s].zRot = Mth.lerp(w, forearm[s].zRot, out * 0.5f);
        wrist[s].xRot = Mth.lerp(w, wrist[s].xRot, -0.1f);
        wrist[s].zRot = Mth.lerp(w, wrist[s].zRot, out * 0.34f * swing);
        // the hand turned round, so it's his palm you see, not the back of it
        hand[s].yRot = Mth.lerp(w, hand[s].yRot, Mth.PI);
        hand[s].xRot = Mth.lerp(w, hand[s].xRot, 0.12f);
        hand[s].zRot = Mth.lerp(w, hand[s].zRot, out * 0.42f * late);
        float big = Mth.lerp(w, 1f, 1.3f);
        hand[s].xScale = hand[s].yScale = hand[s].zScale = big;
        for (int f = 0; f < FINGERS; f++) {
            finger[s][f].zRot = Mth.lerp(w, finger[s][f].zRot, -(f - 1.5f) * 0.22f); // spread wide
            float wriggle = 0.12f * Mth.sin(t * 0.55f + f * 1.3f);
            finger[s][f].xRot = Mth.lerp(w, finger[s][f].xRot, 0.06f + wriggle);
            fingerMid[s][f].xRot = Mth.lerp(w, fingerMid[s][f].xRot, 0.08f + wriggle * 0.8f);
            fingerTip[s][f].xRot = Mth.lerp(w, fingerTip[s][f].xRot, 0.08f + wriggle * 0.6f);
        }
        thumb[s].zRot = Mth.lerp(w, thumb[s].zRot, (s == 0 ? -1f : 1f) * 0.95f);
        thumb[s].xRot = Mth.lerp(w, thumb[s].xRot, 0.05f);
        head.zRot = Mth.lerp(w * 0.5f, head.zRot, head.zRot + out * -0.25f); // his head tips toward the hand
    }

    /**
     * Beckoning: the long arm reaches out to his side, the open hand to you; then it sweeps in, flat across, to his
     * chest, the long fingers curling in after it (come here), and out again. Slow, over and over. It's mostly sideways,
     * so it reads from the front and from across a clearing.
     */
    private void beckon(int s, float t, float w) {
        float out = s == 0 ? 1f : -1f; // (mirrored for his left arm: x is his left)
        float fold = beckonFold(t); // 0 reaching out .. 1 drawn in
        // where the second elbow goes, and which way the long lower arm points from it (round from his front, and up)
        org.joml.Vector3f elbow2 = new org.joml.Vector3f(-out * Mth.lerp(fold, 14f, 11f), Mth.lerp(fold, -14f, -12f), Mth.lerp(fold, -11f, -9f));
        float round = Mth.lerp(fold, 65f, -80f), up = Mth.lerp(fold, -12f, 2f); // (in to his chest, not his face)
        org.joml.Vector3f lower = aim(out * round, up);
        org.joml.Vector3f palm = aim(out * (round - 90f), 0f); // the palm leads the sweep: to you, then in to him
        reachTo(s, elbow2, lower, new org.joml.Vector3f(-out, 0.7f, 0.2f), palm, w);
        hand[s].xRot = Mth.lerp(w, hand[s].xRot, Mth.lerp(fold, -0.1f, 0.5f));
        float big = Mth.lerp(w, 1f, 1.25f);
        hand[s].xScale = hand[s].yScale = hand[s].zScale = big;
        for (int f = 0; f < FINGERS; f++) {
            // they curl one after another, the first finger first
            float c = Mth.clamp(fold * 1.25f - fromThumb(s, f) * 0.06f, 0f, 1f);
            finger[s][f].zRot = Mth.lerp(w, finger[s][f].zRot, -(f - 1.5f) * Mth.lerp(fold, 0.2f, 0.05f));
            finger[s][f].xRot = Mth.lerp(w, finger[s][f].xRot, Mth.lerp(c, 0.1f, 1f));
            fingerMid[s][f].xRot = Mth.lerp(w, fingerMid[s][f].xRot, Mth.lerp(c, 0.1f, 1f));
            fingerTip[s][f].xRot = Mth.lerp(w, fingerTip[s][f].xRot, Mth.lerp(c, 0.1f, 0.9f));
        }
        thumb[s].zRot = Mth.lerp(w, thumb[s].zRot, -out * (0.2f + 0.7f * (1f - fold)));
        thumb[s].xRot = Mth.lerp(w, thumb[s].xRot, Mth.lerp(fold, 0.1f, 0.8f));
        head.zRot = Mth.lerp(w, head.zRot, head.zRot + out * -0.3f); // his head on one side: come here
    }

    /** The beckon's rhythm, every 44 ticks: drawn in (16), held (6), out again (14), held (8). 0 out .. 1 in. */
    private static float beckonFold(float t) {
        float c = t % 44f;
        float k = c < 16f ? c / 16f : c < 22f ? 1f : c < 36f ? 1f - (c - 22f) / 14f : 0f;
        return k * k * (3f - 2f * k);
    }

    /** A direction in his model space: {@code round} degrees round from his front toward his right, {@code up} degrees up. */
    private static org.joml.Vector3f aim(float round, float up) {
        float r = round * Mth.DEG_TO_RAD, u = up * Mth.DEG_TO_RAD;
        return new org.joml.Vector3f(-Mth.sin(r) * Mth.cos(u), -Mth.sin(u), -Mth.cos(r) * Mth.cos(u));
    }

    /** Shoulder to elbow, and elbow to the second elbow (the bones {@link #reachTo} bends). */
    private static final float FOREARM = 10f;

    /**
     * Arm {@code s} posed by where things go: shoulder and elbow bend so the second elbow lands on {@code elbow2} (the
     * elbow toward {@code pole}); the long lower arm points along {@code lower} from there; the hand turns its palm to
     * {@code palm}. Blended in by {@code w}.
     */
    private void reachTo(int s, org.joml.Vector3f elbow2, org.joml.Vector3f lower, org.joml.Vector3f pole, org.joml.Vector3f palm, float w) {
        org.joml.Vector3f dir = new org.joml.Vector3f(elbow2).sub(SHOULDER_X[s], SHOULDER_Y, 0f);
        float d = dir.length();
        if (d < 1e-3f) return;
        dir.div(d);
        float dc = Mth.clamp(d, Math.abs(UPPER_ARM - FOREARM) + 0.5f, UPPER_ARM + FOREARM - 0.2f);
        float alpha = (float) Math.acos(Mth.clamp((UPPER_ARM * UPPER_ARM + dc * dc - FOREARM * FOREARM) / (2f * UPPER_ARM * dc), -1f, 1f));
        org.joml.Vector3f perp = new org.joml.Vector3f(pole).fma(-pole.dot(dir), dir);
        if (perp.lengthSquared() < 1e-6f) perp.set(0f, 0f, 1f).fma(-dir.z, dir);
        perp.normalize();
        org.joml.Vector3f ay = new org.joml.Vector3f(dir).mul(Mth.cos(alpha)).fma(Mth.sin(alpha), perp); // shoulder to elbow
        org.joml.Vector3f ax = new org.joml.Vector3f(dir).cross(perp).normalize();                       // the elbow's hinge
        org.joml.Vector3f az = new org.joml.Vector3f(ax).cross(ay);
        float ux = (float) Math.atan2(ay.z, az.z);
        float uy = (float) Math.asin(Mth.clamp(-ax.z, -1f, 1f));
        float uz = (float) Math.atan2(ax.y, ax.x);
        org.joml.Vector3f toElbow2 = new org.joml.Vector3f(dir).mul(dc).fma(-UPPER_ARM, ay);
        float fore = (float) Math.atan2(toElbow2.dot(az), toElbow2.dot(ay));
        float cf = Mth.cos(fore), sf = Mth.sin(fore);
        org.joml.Vector3f fy = new org.joml.Vector3f(ay).mul(cf).fma(sf, az); // the forearm's own axes (its x is the hinge)
        org.joml.Vector3f fz = new org.joml.Vector3f(az).mul(cf).fma(-sf, ay);
        // the second elbow: turned so the lower arm points along `lower` (Rz * Rx, in the forearm's frame)
        org.joml.Vector3f l = new org.joml.Vector3f(lower).normalize();
        float lx = l.dot(ax), ly = l.dot(fy), lz = l.dot(fz);
        float wx = (float) Math.asin(Mth.clamp(lz, -1f, 1f)), wz = (float) Math.atan2(-lx, ly);
        float swx = Mth.sin(wx), cwx = Mth.cos(wx), swz = Mth.sin(wz), cwz = Mth.cos(wz);
        org.joml.Vector3f wxAxis = new org.joml.Vector3f(ax).mul(cwz).fma(swz, fy);
        org.joml.Vector3f wzAxis = new org.joml.Vector3f(ax).mul(swz * swx).fma(-cwz * swx, fy).fma(cwx, fz);
        // the hand turns about the lower arm so its palm faces `palm`
        float twist = (float) Math.atan2(palm.dot(wxAxis), palm.dot(wzAxis));

        upperArm[s].xRot = Mth.lerp(w, upperArm[s].xRot, ux);
        upperArm[s].yRot = Mth.lerp(w, upperArm[s].yRot, uy);
        upperArm[s].zRot = Mth.lerp(w, upperArm[s].zRot, uz);
        forearm[s].xRot = Mth.lerp(w, forearm[s].xRot, fore);
        forearm[s].yRot = Mth.lerp(w, forearm[s].yRot, 0f);
        forearm[s].zRot = Mth.lerp(w, forearm[s].zRot, 0f);
        wrist[s].xRot = Mth.lerp(w, wrist[s].xRot, wx);
        wrist[s].yRot = Mth.lerp(w, wrist[s].yRot, 0f);
        wrist[s].zRot = Mth.lerp(w, wrist[s].zRot, wz);
        hand[s].yRot = Mth.lerp(w, hand[s].yRot, twist);
        hand[s].zRot = Mth.lerp(w, hand[s].zRot, 0f);
    }

    /**
     * His hands on them: each arm bends at shoulder and elbow so the long fingers land on the point
     * (two-bone reach: the elbow swings out to his side and a little down, like something holding
     * prey), the wrist turns so the fingers close the right way, and they dig in.
     * Blended in by {@link #grip}.
     */
    private void applyGrip(float age) {
        if (grip <= 0f) return;
        // (where things are as he stands, in the frame of his upper body as it is now: leaning into a walk, swaying)
        org.joml.Matrix4f inv = new org.joml.Matrix4f().translate(upper.x, upper.y, upper.z).rotateZYX(upper.zRot, upper.yRot, upper.xRot)
                .translate(0f, -HIP_Y, 0f).invert();
        for (int s = 0; s < 2; s++) {
            float g = grip * armGrip[s];
            if (g <= 0f) continue;
            float out = s == 0 ? -1f : 1f; // his right arm is at -x
            org.joml.Vector3f dir = inv.transformPosition(new org.joml.Vector3f(gripAt[s])).sub(SHOULDER_X[s], SHOULDER_Y, 0f);
            float d = dir.length();
            if (d < 1e-3f) continue;
            dir.div(d);
            float dc = Mth.clamp(d, Math.abs(UPPER_ARM - FOREARM_TO_GRIP) + 0.5f, UPPER_ARM + FOREARM_TO_GRIP - 0.2f);
            float alpha = (float) Math.acos(Mth.clamp((UPPER_ARM * UPPER_ARM + dc * dc - FOREARM_TO_GRIP * FOREARM_TO_GRIP)
                    / (2f * UPPER_ARM * dc), -1f, 1f));
            // The elbow goes toward the pole, as far as it has to for the arm to fold onto the point.
            org.joml.Vector3f perp = new org.joml.Vector3f(out * POLE_OUT, POLE_DOWN, POLE_BACK);
            perp.fma(-perp.dot(dir), dir);
            if (perp.lengthSquared() < 1e-6f) perp.set(0f, 0f, 1f).fma(-dir.z, dir);
            perp.normalize();
            org.joml.Vector3f ay = new org.joml.Vector3f(dir).mul(Mth.cos(alpha)).fma(Mth.sin(alpha), perp); // shoulder to elbow
            org.joml.Vector3f ax = new org.joml.Vector3f(dir).cross(perp).normalize();                       // the elbow's hinge
            org.joml.Vector3f az = new org.joml.Vector3f(ax).cross(ay);
            // ModelPart turns a part by Rz * Ry * Rx; its columns are these three axes.
            float ux = (float) Math.atan2(ay.z, az.z);
            float uy = (float) Math.asin(Mth.clamp(-ax.z, -1f, 1f));
            float uz = (float) Math.atan2(ax.y, ax.x);
            // The forearm folds about the hinge, from the elbow to the point.
            org.joml.Vector3f toGrip = new org.joml.Vector3f(dir).mul(dc).fma(-UPPER_ARM, ay);
            float fore = (float) Math.atan2(toGrip.dot(az), toGrip.dot(ay));
            // The wrist turns so the fingers close toward squeeze[s] (over the shoulder, or in on the head).
            float cf = Mth.cos(fore), sf = Mth.sin(fore);
            org.joml.Vector3f fy = new org.joml.Vector3f(ay).mul(cf).fma(sf, az);  // the forearm's own axes
            org.joml.Vector3f fz = new org.joml.Vector3f(az).mul(cf).fma(-sf, ay);
            org.joml.Vector3f w = inv.transformDirection(new org.joml.Vector3f(squeeze[s]));
            float twist = (float) Math.atan2(w.dot(ax), w.dot(fz));
            if (Math.abs(w.dot(fy)) > 0.999f) twist = 0f;

            upperArm[s].xRot = Mth.lerp(g, upperArm[s].xRot, ux);
            upperArm[s].yRot = Mth.lerp(g, upperArm[s].yRot, uy);
            upperArm[s].zRot = Mth.lerp(g, upperArm[s].zRot, uz);
            forearm[s].xRot = Mth.lerp(g, forearm[s].xRot, fore);
            forearm[s].yRot = Mth.lerp(g, forearm[s].yRot, 0f);
            forearm[s].zRot = Mth.lerp(g, forearm[s].zRot, 0f);
            wrist[s].xRot = Mth.lerp(g, wrist[s].xRot, 0f); // (held straight: elbow to hand, one long bone)
            wrist[s].yRot = Mth.lerp(g, wrist[s].yRot, 0f);
            wrist[s].zRot = Mth.lerp(g, wrist[s].zRot, 0f);
            hand[s].yRot = Mth.lerp(g, hand[s].yRot, twist);
            hand[s].xRot = Mth.lerp(g, hand[s].xRot, -0.3f); // knuckles arched back
            hand[s].zRot = Mth.lerp(g, hand[s].zRot, 0f);
            for (int f = 0; f < FINGERS; f++) {
                // closed tight, the knuckles working
                float knead = 0.08f * Mth.sin(age * 0.7f + f * 1.3f + s * 2f);
                finger[s][f].xRot = Mth.lerp(g, finger[s][f].xRot, 0.85f + knead);
                fingerMid[s][f].xRot = Mth.lerp(g, fingerMid[s][f].xRot, 0.8f + knead);
                fingerTip[s][f].xRot = Mth.lerp(g, fingerTip[s][f].xRot, 0.9f + knead);
                finger[s][f].zRot = Mth.lerp(g, finger[s][f].zRot, (f - 1.5f) * 0.12f);
            }
            thumb[s].xRot = Mth.lerp(g, thumb[s].xRot, 0.9f);
            thumbTip[s].xRot = Mth.lerp(g, thumbTip[s].xRot, 0.6f);
        }
        // He looks down at what he's holding.
        if (lookAtHeld) {
            float g = grip * Math.max(armGrip[0], armGrip[1]);
            head.xRot = Mth.lerp(g, head.xRot, 0.65f);
            head.yRot = Mth.lerp(g, head.yRot, 0f);
        }
    }

    /**
     * Tendril {@code i} as it's posed this frame: its root and the end of each segment, in model
     * pixels. Valid after {@link #setupAnim} (hidden or not), so the renderer can take it over seamlessly.
     */
    public java.util.List<org.joml.Vector3f> tendrilJoints(int i) {
        com.mojang.blaze3d.vertex.PoseStack ps = new com.mojang.blaze3d.vertex.PoseStack();
        root.translateAndRotate(ps);
        upper.translateAndRotate(ps);
        torso.translateAndRotate(ps); // breathing and all
        java.util.List<org.joml.Vector3f> out = new java.util.ArrayList<>(SEGMENTS + 1);
        for (int j = 0; j < SEGMENTS; j++) {
            tendrils[i][j].translateAndRotate(ps);
            if (j == 0) out.add(ps.last().pose().transformPosition(new org.joml.Vector3f()).mul(16f));
            out.add(ps.last().pose().transformPosition(new org.joml.Vector3f(0f, 0f, SEGMENT_LENGTH / 16f)).mul(16f));
        }
        return out;
    }

    /**
     * Poses him. How he's walking comes from {@link #gait}, {@link #walking} and the rest, set beforehand.
     * @param a       0..1: how close you are. Tendrils curl over his shoulders toward you.
     * @param lash    0..1: he's about to take you. Everything moves faster and reaches for you.
     * @param seed    makes each of him move a little differently (the entity id).
     */
    public void pose(float netHeadYaw, float headPitch, float age, float a, float lash, int seed) {
        root.getAllParts().forEach(ModelPart::resetPose);
        float phase = (seed * 37) % 1000;
        float w = Mth.clamp(walking, 0f, 1f), round = Mth.clamp(shuffling, 0f, 1f) * (1f - w);
        float stride = Mth.TWO_PI * gait;

        // ---- breathing: in, held a moment, out slower, then nothing for a while. The chest swells and settles, the
        // open jacket moves with it, his shoulders rise.
        float breath = breath(age + phase);
        torso.zScale = 1f + 0.05f * breath;
        torso.xScale = 1f + 0.015f * breath;
        leftFlap.yRot = -0.22f - 0.05f * breath - 0.04f * Mth.sin(age * 0.021f + phase);
        rightFlap.yRot = 0.22f + 0.05f * breath + 0.04f * Mth.sin(age * 0.023f + phase);
        leftFlap.xRot = rightFlap.xRot = -0.04f - 0.02f * breath;
        tie.xRot = -0.05f - 0.03f * breath;
        // the wind in his jacket: the tails lift and ripple, the open front blows back or swings to one side (walking
        // makes its own wind, from in front)
        float ahead = windBack - 3.5f * pace * w;
        float gust = 0.6f + 0.4f * Mth.sin(age * 0.09f + phase) * Mth.sin(age * 0.031f + 1f);
        float flutter = Mth.sin(age * (0.35f + 0.25f * windStrength) + phase) * (0.02f + 0.07f * windStrength + 0.08f * lash + 0.05f * w);
        for (int s = 0; s < 2; s++) {
            float own = Mth.sin(age * 0.04f + s * 2.2f + phase) * 0.03f; // (hanging, never quite still)
            float lift = Math.max(0f, ahead) * 0.15f + Math.max(0f, -ahead) * 0.55f; // blown back from in front
            // (and they swing off the backs of his legs as he walks)
            float kick = 0.1f * w * Math.max(0f, Mth.cos(stride + (s == 0 ? Mth.PI : 0f) - 0.6f));
            tail[s].xRot = 0.1f + own + gust * lift + (s == 0 ? flutter : -flutter) + 0.25f * lash + kick;
            tail[s].zRot = windSide * 0.3f * gust + (s == 0 ? 0.03f : -0.03f);
        }
        float back = Math.max(0f, -ahead) * 0.5f * gust;
        leftFlap.yRot -= back + Math.max(0f, windSide) * 0.25f * gust;
        rightFlap.yRot += back + Math.max(0f, -windSide) * 0.25f * gust;
        tie.zRot = windSide * 0.35f * gust + flutter * 0.5f;
        tie.xRot -= Math.max(0f, -ahead) * 0.3f * gust;

        // ---- legs: standing, they're still. Walking, each foot is put down ahead of him, stays where it's put while he
        // goes over it, and is picked up behind and carried through, the knee bending to do it; his hips rise over the
        // standing leg and sink between steps. Turning on the spot, his feet pick up and come down where they are.
        float reachHalf = 0.6f * stepLength * w;                                 // how far ahead of his hips, and behind, a foot gets
        float legReach = 2f * LEG_BONE - 0.4f * w;
        float low = (float) Math.sqrt(Math.max(1f, legReach * legReach - reachHalf * reachHalf)); // hips to ankle, both feet down
        float high = Math.min(2f * LEG_BONE - 0.7f * w, low + 2.4f);                             // and over the standing leg
        float between = 0.5f + 0.5f * Mth.cos(2f * (stride - Mth.TWO_PI * 0.05f));               // 1 between steps, 0 over a leg
        float hipHeight = high - (high - low) * between - 0.5f * round;
        float drop = 2f * LEG_BONE - hipHeight;
        for (int s = 0; s < 2; s++) {
            float f = gait + s * 0.5f;
            f -= Mth.floor(f);
            float z, lift, pitch;
            if (f < 0.6f) {
                // on the ground: heel first, flat, then up onto the toe as it's left behind
                float u = f / 0.6f;
                z = -reachHalf + 2f * reachHalf * u;
                lift = 0f;
                pitch = -0.3f * (1f - Ease.smooth(u / 0.2f)) + 0.55f * Ease.smooth(Ease.span(u, 0.7f, 1f));
            } else {
                // carried through: off the toe, the knee leading, the toe coming up to meet the ground
                float u = (f - 0.6f) / 0.4f;
                z = reachHalf - 2f * reachHalf * Ease.smooth(u);
                lift = (float) Math.pow(Mth.sin(Mth.PI * u), 0.8) * ((1.6f + 0.2f * reachHalf) * w + 2.4f * round);
                pitch = Mth.lerp(Ease.smooth(u), 0.55f, -0.3f);
            }
            pitch *= Math.max(w, 0.5f * round);
            // (the ankle rides up as the foot tips onto its toe or its heel: whichever's down stays on the ground)
            lift += pitch > 0f ? 3.2f * Mth.sin(pitch) : 1.5f * Mth.sin(-pitch);
            float y = hipHeight - lift;
            float d = Math.min((float) Math.sqrt(y * y + z * z), 2f * LEG_BONE);
            float toFoot = (float) Math.atan2(z, y), bend = (float) Math.acos(Mth.clamp(d / (2f * LEG_BONE), -1f, 1f));
            thigh[s].xRot = toFoot - bend;
            shin[s].xRot = 2f * bend;
            shoe[s].xRot = pitch - toFoot - bend;
            thigh[s].y += drop;
            // off the ground (a player as him, in the air): they hang, one a little ahead of the other, toes down
            if (dangling > 0f) {
                float sway = 0.05f * Mth.sin(age * 0.11f + s * 2.4f);
                thigh[s].xRot = Mth.lerp(dangling, thigh[s].xRot, (s == 0 ? -0.28f : 0.06f) + sway);
                shin[s].xRot = Mth.lerp(dangling, shin[s].xRot, (s == 0 ? 0.5f : 0.3f) - sway);
                shoe[s].xRot = Mth.lerp(dangling, shoe[s].xRot, 0.6f);
            }
        }

        // ---- everything above his hips: never quite still (a slow sway, his feet staying where they are); walking, it
        // leans into it, rolls over the leg he's standing on, and turns against his stride
        float lean = (0.035f + 0.5f * pace) * w;
        float twist = (0.09f + 0.45f * pace) * w * Mth.cos(stride);
        float roll = -0.035f * w * Mth.sin(stride - Mth.TWO_PI * 0.05f);
        upper.y += drop;
        upper.xRot = Mth.sin(age * 0.019f + seed * 1.7f) * 0.009f + lean;
        upper.zRot = Mth.sin(age * 0.027f + seed) * 0.012f + roll;
        upper.yRot = twist;

        // ---- the head: tilted wrong. Every so often (never on a beat) it draws a little the other way, snaps over,
        // shivers, is held there, and comes slowly upright. It stays level while the rest of him walks.
        float snap = headSnap(age, seed);
        float snapSide = (seed & 1) == 0 ? 1f : -1f;
        head.yRot = netHeadYaw * Mth.DEG_TO_RAD - 0.9f * twist;
        head.xRot = headPitch * Mth.DEG_TO_RAD - 0.8f * lean + 0.06f * Math.abs(snap);
        head.zRot = 0.16f + Mth.sin(age * 0.031f) * 0.04f + snapSide * snap - 0.7f * roll;
        head.y -= 0.12f * (breath + 1f);
        if (scare == null && lash > 0f) {
            // about to take you: it won't hold still (too fast to follow)
            float fit = lash * lash;
            head.zRot += Ease.shake(age * 2.6f, seed) * 0.3f * fit;
            head.yRot += Ease.shake(age * 3.1f, seed + 5) * 0.2f * fit;
            head.xRot += Ease.shake(age * 2.2f, seed + 9) * 0.1f * fit;
        }

        // ---- arms: hanging, elbows soft, reaching forward when he lashes; walking, they swing against his legs, long
        // and late, each joint behind the one above
        float armSwing = (0.14f + 1.3f * pace) * w;
        for (int s = 0; s < 2; s++) {
            // a slow, long pendulum from the shoulder; each joint below follows a beat later, like something
            // hanging rather than held (and the two arms never quite together)
            float t0 = age * 0.026f + s * 3.1f + phase;
            float sway = Mth.sin(t0) * 0.06f + Mth.sin(t0 * 0.37f + 1.3f) * 0.03f;
            float lag1 = Mth.sin(t0 - 0.9f) * 0.05f, lag2 = Mth.sin(t0 - 1.8f) * 0.06f, lag3 = Mth.sin(t0 - 2.6f) * 0.07f;
            float out = s == 0 ? 1f : -1f;
            float with = s == 0 ? 0f : Mth.PI; // (his right arm goes forward with his left leg)
            upperArm[s].y -= 0.3f * (breath + 1f);
            upperArm[s].xRot = sway - 1.1f * lash + armSwing * Mth.cos(stride + with - 0.25f);
            upperArm[s].zRot = out * (0.05f + 0.02f * Mth.sin(t0 * 0.61f)) * (1f + 0.5f * lash) + out * 0.03f * w;
            // (turning, they're left behind a little)
            upperArm[s].zRot += Mth.clamp(turning * 0.012f, -0.12f, 0.12f) * (1f - w);
            forearm[s].xRot = -0.1f + lag1 - 0.25f * lash - armSwing * (0.5f - 0.5f * Mth.cos(stride + with - 0.85f));
            forearm[s].zRot = out * -0.015f * Mth.sin(t0 * 0.8f - 1f);
            // the second elbow bends a little too, the wrong way now and then
            wrist[s].xRot = -0.08f + lag2 - 0.05f * Mth.sin(age * 0.017f + s * 2.3f + phase) - 0.2f * lash
                    - armSwing * (0.3f - 0.3f * Mth.cos(stride + with - 1.5f));
            hand[s].xRot = -0.05f + lag3 + armSwing * 0.4f * Mth.cos(stride + with - 2.2f);
            hand[s].zRot = out * 0.04f * Mth.sin(t0 * 1.3f - 2f);
            for (int f = 0; f < FINGERS; f++) {
                int order = fromThumb(s, f);
                // Hanging a little curled, never still. Now and then the fingers of one hand close one after another,
                // the little finger first, and open again; now and then one jerks on its own.
                float drum = drum(age + phase, seed + s * 31, order);
                float t = Mth.sin(age * 0.37f + f * 1.9f + s * 4.3f + phase);
                float twitch = (float) Math.pow(Math.max(0f, t), 24);
                float slow = 0.07f * Mth.sin(age * 0.06f + f * 0.8f + s);
                float curl = 0.14f + slow + 0.75f * drum + 0.35f * twitch;
                finger[s][f].xRot = curl * 0.8f - 0.4f * lash;
                fingerMid[s][f].xRot = curl - 0.35f * lash;
                fingerTip[s][f].xRot = curl * 0.9f - 0.4f * lash;
                finger[s][f].zRot = -(f - 1.5f) * 0.09f * (1f + lash) * (1f - 0.6f * drum); // fanned a little
            }
            thumb[s].zRot = (s == 0 ? -1f : 1f) * 0.3f;
            thumb[s].xRot = 0.05f - 0.05f * Mth.sin(age * 0.05f + s);
            thumbTip[s].xRot = 0.1f;
        }

        // ---- tendrils: always alive. A slow wave runs from root to tip, like seaweed in a current.
        float speed = 1f + 3f * lash;
        // (their own time: his age, run faster the nearer he is to striking; or a clock that's kept for him, which never jumps)
        float flow = Float.isNaN(tendrilClock) ? age * speed : tendrilClock;
        // left behind as he turns, streaming back as he walks, and jolted by each step
        float drag = Mth.clamp(turning * 0.02f, -0.3f, 0.3f);
        for (int i = RISING; i < TENDRILS; i++) hang(i, age, a, lash, flow, drag, w, stride);
        for (int i = 0; i < RISING; i++) {
            tendrils[i][0].visible = (hiddenTendrils & (1 << i)) == 0;
            float side = (i - (RISING - 1) / 2f) / ((RISING - 1) / 2f); // -1 .. 1
            ModelPart base = tendrils[i][0];
            // Fanned out wide behind him, a little above the shoulders.
            base.yRot = side * (0.85f + 0.25f * a + 0.3f * lash) * (1f - 0.3f * w) + Mth.sin(flow * 0.017f + i * 1.7f) * 0.12f + drag;
            base.xRot = 0.22f + 0.18f * Mth.sin(age * 0.013f + i) + 0.12f * a + (i % 2) * 0.12f - 0.1f * w;
            base.zRot = side * 0.35f;
            for (int j = 1; j < SEGMENTS; j++) {
                ModelPart seg = tendrils[i][j];
                // (more, shorter joints than he used to have: the same wave, drawn out smoother)
                float wave = flow * 0.05f + i * 1.3f - j * 0.4f;
                float amp = (0.036f + 0.0107f * j) * (1f + 0.6f * a + 1.5f * lash);
                // a second, slower ripple under the first, so no two tendrils, and no two moments, move the same
                float under = Mth.sin(flow * 0.019f + i * 2.7f - j * 0.23f) * amp * 0.45f;
                // Curl: each joint bends a little further over his shoulders, toward whoever is close.
                float curl = 0.01f + 0.09f * a + 0.07f * lash + 0.06f * extraCurl - 0.012f * w;
                float jolt = 0.02f * w * Mth.sin(2f * stride - j * 0.55f + i);
                seg.xRot = curl + Mth.sin(wave) * amp + under + jolt;
                seg.yRot = Mth.cos(wave * 0.8f + i * 2.1f) * amp * 0.8f + under * 0.5f + drag * 0.12f;
            }
        }
    }

    /** His breath at {@code t} ticks, -1 (out) .. 1 (in): in, held, out slower, and a while with nothing before the next. */
    private static float breath(float t) {
        float c = t % 126f;
        if (c < 0f) c += 126f;
        float x = c < 44f ? Ease.smooth(c / 44f) : c < 54f ? 1f : c < 106f ? 1f - Ease.smooth((c - 54f) / 52f) : 0f;
        return 2f * x - 1f;
    }

    /**
     * How far over his head's gone (radians, before it's given a side): nothing, most of the time. Then it draws back a
     * little, snaps over past where it's going, shivers, is held there a while, and comes slowly upright. When, how far,
     * how long and which way are different every time, and for each of him.
     */
    private static float headSnap(float age, int seed) {
        float t = age + ((seed * 37) % 1000) * 3f;
        int slot = Mth.floor(t / 130f);
        float out = 0f;
        for (int k = slot - 1; k <= slot; k++) { // (the last one may still be coming upright)
            if (Ease.hash(k, seed + 7) < -0.25f) continue;
            float u = t - (k * 130f + (Ease.hash(k, seed + 11) * 0.5f + 0.5f) * 70f);
            if (u < 0f || u > 112f) continue;
            float side = Ease.hash(k, seed + 13) > -0.45f ? 1f : -1f; // (mostly his usual side)
            float size = 0.34f + 0.3f * (Ease.hash(k, seed + 17) * 0.5f + 0.5f);
            float hold = 8f + 30f * (Ease.hash(k, seed + 19) * 0.5f + 0.5f);
            float x;
            if (u < 4f) x = -0.12f * Ease.smooth(u / 4f);
            else if (u < 4f + hold) x = -0.12f + 1.12f * Ease.spring(u - 4f, 0.22f, 0.5f);
            else x = (-0.12f + 1.12f * Ease.spring(hold, 0.22f, 0.5f)) * (1f - Ease.smooth((u - 4f - hold) / 66f));
            out += side * size * x;
        }
        return out;
    }

    /** 0..1: how far closed finger {@code order} (0 the first finger .. 3 the little one) is, drumming: the little finger goes first. */
    private static float drum(float t, int seed, int order) {
        int slot = Mth.floor(t / 58f);
        if (Ease.hash(slot, seed + 23) < 0.05f) return 0f;
        float u = t - (slot * 58f + (Ease.hash(slot, seed + 29) * 0.5f + 0.5f) * 24f) - (3 - order) * 2.3f;
        return Ease.hump(u, 0f, 2.6f, 10f);
    }

    private static final java.util.WeakHashMap<Entity, float[]> FLOW = new java.util.WeakHashMap<>();

    /** A clock that runs at {@code speed} (1: with his age), counted up from one drawing of him to the next: it never jumps when the speed changes. */
    private static float flow(Entity entity, float age, float speed) {
        float[] f = FLOW.computeIfAbsent(entity, e -> new float[] {age, age});
        float dt = age - f[0];
        if (dt < 0f || dt > 40f) dt = 0f; // (the first time, or not drawn for a while)
        f[0] = age;
        f[1] += dt * speed;
        return f[1];
    }

    /** The wind where he stands, turned into his own frame (for his jacket). */
    public void feelWind(Entity entity) {
        windBack = windSide = windStrength = 0f;
        if (entity.level() == null) return;
        var w = Wind.now(entity.level());
        float yaw = (entity instanceof net.minecraft.world.entity.LivingEntity l ? l.yBodyRot : entity.getYRot()) * Mth.DEG_TO_RAD;
        // which way he faces, and his left
        float fx = -Mth.sin(yaw), fz = Mth.cos(yaw);
        windStrength = (float) w.strength();
        windBack = (float) (w.x() * fx + w.z() * fz) * windStrength;
        windSide = (float) (w.x() * fz - w.z() * fx) * windStrength;
    }

    /**
     * One of the tendrils from the small of his back: hanging, heavy, down behind his legs nearly to the ground,
     * swaying and coiling a little at the tip. Close to you they lift off the ground and feel toward you; about to
     * take you, they whip out with the rest.
     */
    private void hang(int i, float age, float a, float lash, float flow, float drag, float w, float stride) {
        tendrils[i][0].visible = (hiddenTendrils & (1 << i)) == 0;
        float side = (i - RISING - 1f); // -1, 0, 1
        float lift = 0.6f * a + 1.2f * lash; // (0 hanging .. up and out)
        ModelPart base = tendrils[i][0];
        base.yRot = side * (0.35f + 0.25f * a + 0.4f * lash) + Mth.sin(flow * 0.013f + i * 2.3f) * 0.15f + drag;
        // (walking, they trail out behind him off the ground)
        base.xRot = -0.55f + 0.12f * Mth.sin(age * 0.011f + i) + 0.35f * lift + 0.22f * w;
        base.zRot = side * 0.2f;
        for (int j = 1; j < SEGMENTS; j++) {
            ModelPart seg = tendrils[i][j];
            float wave = flow * 0.04f + i * 1.9f - j * 0.38f;
            float amp = (0.025f + 0.009f * j) * (1f + 0.8f * a + 1.5f * lash);
            // drooping, each joint a little further down, the tip curling back on itself now and then
            float droop = -0.07f * (1f - Math.min(1f, lift)) + 0.04f * lift;
            float coil = j > SEGMENTS - 4 ? 0.12f * Mth.sin(age * 0.023f + i * 3.1f) : 0f;
            seg.xRot = droop * (1f - 0.5f * w) + Mth.sin(wave) * amp + coil + 0.02f * w * Mth.sin(2f * stride - j * 0.55f + i);
            seg.yRot = Mth.cos(wave * 0.7f + i * 1.7f) * amp * 0.9f + drag * 0.12f;
        }
    }

    private static float distanceToCamera(Entity entity) {
        Entity camera = Minecraft.getInstance().getCameraEntity();
        return camera == null ? 64f : entity.distanceTo(camera);
    }

    /** 0 when far away, 1 when you are close enough to touch. */
    public static float agitation(float dist) {
        return Mth.clamp((34f - dist) / 26f, 0f, 1f);
    }

    /** He's about to take you: very close, or you've stared until the static is swallowing the screen. */
    public static float lash(float dist) {
        float near = Mth.clamp((7f - dist) / 4f, 0f, 1f);
        float stare = Mth.clamp((StaticEffect.level() - 0.55f) / 0.35f, 0f, 1f);
        return Math.max(near, stare);
    }
}
