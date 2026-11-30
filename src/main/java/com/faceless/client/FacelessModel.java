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
    private final ModelPart head, torso, leftFlap, rightFlap, tie;
    /** The jacket's tails at his back (his right, his left): they hang over his legs and move in the wind. */
    private final ModelPart[] tail = new ModelPart[2];
    /** The wind on him this frame, in his own frame: from behind (+) or in front (-), and from his left (+) or right (-). Set by setupAnim. */
    private float windBack, windSide, windStrength;
    private final ModelPart[] upperArm = new ModelPart[2], forearm = new ModelPart[2], wrist = new ModelPart[2], hand = new ModelPart[2];
    private final ModelPart[][] finger = new ModelPart[2][FINGERS], fingerMid = new ModelPart[2][FINGERS], fingerTip = new ModelPart[2][FINGERS];
    private final ModelPart[] thumb = new ModelPart[2], thumbTip = new ModelPart[2];
    private final ModelPart[] thigh = new ModelPart[2], shin = new ModelPart[2];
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

    // ---- his hands, talking to you (set by FacelessRenderer before each frame; none otherwise)
    public static final int WAVE = 1, BECKON = 2;
    /** What his right hand is doing (0 nothing, WAVE, BECKON), how long it's been at it (ticks), and how much (0..1). */
    public int gesture;
    public float gestureTime, gestureWeight;
    /** 0..1: he's keeping his hands to himself (luring you: waving, beckoning, a child by the hand), so he doesn't reach for you. */
    public float calm;

    /** Shoulder to the second elbow (the bone that bends), and on to where the hand closes (held straight when he grips). */
    private static final float UPPER_ARM = 12f, FOREARM_TO_GRIP = 23f;
    private static final float[] SHOULDER_X = {-4.5f, 4.5f};
    private static final float SHOULDER_Y = -23.5f;
    /** Where his elbows go when he holds someone: well out to his sides, a little down (mirrored for his right arm). */
    private static final float POLE_OUT = 1f, POLE_DOWN = 0.8f, POLE_BACK = -0.2f;
    /** Which way each hand closes, in model space (+y is down): over their shoulders unless told otherwise. */
    public final org.joml.Vector3f[] squeeze = {new org.joml.Vector3f(0f, 1f, 0f), new org.joml.Vector3f(0f, 1f, 0f)};

    /** Where tendril {@code i} grows from, in model pixels. */
    public static org.joml.Vector3f tendrilRoot(int i) {
        return new org.joml.Vector3f(TENDRIL_X[i], -24f + TENDRIL_Y[i], 1.5f);
    }

    public FacelessModel(ModelPart root) {
        this.root = root;
        this.head = root.getChild("head");
        this.torso = root.getChild("torso");
        this.leftFlap = torso.getChild("left_flap");
        this.rightFlap = torso.getChild("right_flap");
        this.tie = torso.getChild("tie");
        this.tail[0] = torso.getChild("right_tail");
        this.tail[1] = torso.getChild("left_tail");
        String[] sides = {"right", "left"};
        for (int s = 0; s < 2; s++) {
            upperArm[s] = root.getChild(sides[s] + "_arm");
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
        r.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 0).addBox(-3f, -7f, -3f, 6, 7, 6)
                .texOffs(24, 0).addBox(-1f, 0f, -1f, 2, 1, 2), PartPose.offset(0f, -25f, 0f));

        PartDefinition torso = r.addOrReplaceChild("torso", CubeListBuilder.create().texOffs(0, 14)
                .addBox(-3.5f, 0f, -1.5f, 7, 18, 3), PartPose.offset(0f, -24f, 0f));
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
            PartDefinition arm = r.addOrReplaceChild(side + "_arm", CubeListBuilder.create().texOffs(s * 8, 36)
                    .addBox(-1f, 0f, -1f, 2, 12, 2)
                    // the jacket's padded shoulder, square and a little too wide
                    .texOffs(100, 6 + s * 6).addBox(-1.4f, -0.6f, -1.4f, 2.8f, 2.4f, 2.8f), PartPose.offset(x, -23.5f, 0f));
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
        pose(netHeadYaw, headPitch, age, agitation(dist), lash(dist) * (1f - calm), entity.getId(), limbSwing, limbSwingAmount);
        applyGesture();
        applyGrip(age);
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
        for (int s = 0; s < 2; s++) {
            float g = grip * armGrip[s];
            if (g <= 0f) continue;
            float out = s == 0 ? -1f : 1f; // his right arm is at -x
            org.joml.Vector3f dir = new org.joml.Vector3f(gripAt[s]).sub(SHOULDER_X[s], SHOULDER_Y, 0f);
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
            org.joml.Vector3f w = squeeze[s];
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
     * Poses him.
     * @param a       0..1: how close you are. Tendrils curl over his shoulders toward you.
     * @param lash    0..1: he's about to take you. Everything moves faster and reaches for you.
     * @param seed    makes each of him move a little differently (the entity id).
     * @param walk    leg swing, only used when a player who became Faceless walks; he himself never walks.
     */
    public void pose(float netHeadYaw, float headPitch, float age, float a, float lash, int seed, float walk, float walkAmount) {
        root.getAllParts().forEach(ModelPart::resetPose);
        float phase = (seed * 37) % 1000;

        // ---- breathing: the chest swells and settles, the open jacket moves with it
        float breath = Mth.sin(age * 0.05f + phase);
        torso.zScale = 1f + 0.05f * breath;
        torso.xScale = 1f + 0.015f * breath;
        leftFlap.yRot = -0.22f - 0.05f * breath - 0.04f * Mth.sin(age * 0.021f + phase);
        rightFlap.yRot = 0.22f + 0.05f * breath + 0.04f * Mth.sin(age * 0.023f + phase);
        leftFlap.xRot = rightFlap.xRot = -0.04f - 0.02f * breath;
        tie.xRot = -0.05f - 0.03f * breath;
        // the wind in his jacket: the tails lift and ripple, the open front blows back or swings to one side
        float gust = 0.6f + 0.4f * Mth.sin(age * 0.09f + phase) * Mth.sin(age * 0.031f + 1f);
        float flutter = Mth.sin(age * (0.35f + 0.25f * windStrength) + phase) * (0.02f + 0.07f * windStrength + 0.08f * lash);
        for (int s = 0; s < 2; s++) {
            float own = Mth.sin(age * 0.04f + s * 2.2f + phase) * 0.03f; // (hanging, never quite still)
            float lift = Math.max(0f, windBack) * 0.15f + Math.max(0f, -windBack) * 0.55f; // blown back from in front
            tail[s].xRot = 0.1f + own + gust * lift + (s == 0 ? flutter : -flutter) + 0.25f * lash;
            tail[s].zRot = windSide * 0.3f * gust + (s == 0 ? 0.03f : -0.03f);
        }
        float back = Math.max(0f, -windBack) * 0.5f * gust;
        leftFlap.yRot -= back + Math.max(0f, windSide) * 0.25f * gust;
        rightFlap.yRot += back + Math.max(0f, -windSide) * 0.25f * gust;
        tie.zRot = windSide * 0.35f * gust + flutter * 0.5f;
        tie.xRot -= Math.max(0f, -windBack) * 0.3f * gust;

        // ---- the head: tilted wrong, and every so often it snaps further and slowly comes back
        head.yRot = netHeadYaw * Mth.DEG_TO_RAD;
        head.xRot = headPitch * Mth.DEG_TO_RAD;
        float cycle = (age + phase * 3f) % 240f;
        float snap = cycle < 2f ? cycle / 2f : cycle < 70f ? 1f - (cycle - 2f) / 68f : 0f;
        snap = snap * snap * (3f - 2f * snap); // ease out
        float snapSide = (seed & 1) == 0 ? 1f : -1f;
        head.zRot = 0.16f + Mth.sin(age * 0.031f) * 0.04f + snapSide * 0.55f * snap;

        // ---- arms: hanging, elbows soft, reaching forward when he lashes
        for (int s = 0; s < 2; s++) {
            // a slow, long pendulum from the shoulder; each joint below follows a beat later, like something
            // hanging rather than held (and the two arms never quite together)
            float t0 = age * 0.026f + s * 3.1f + phase;
            float sway = Mth.sin(t0) * 0.06f + Mth.sin(t0 * 0.37f + 1.3f) * 0.03f;
            float lag1 = Mth.sin(t0 - 0.9f) * 0.05f, lag2 = Mth.sin(t0 - 1.8f) * 0.06f, lag3 = Mth.sin(t0 - 2.6f) * 0.07f;
            float out = s == 0 ? 1f : -1f;
            upperArm[s].xRot = sway - 1.1f * lash;
            upperArm[s].zRot = out * (0.05f + 0.02f * Mth.sin(t0 * 0.61f)) * (1f + 0.5f * lash);
            forearm[s].xRot = -0.1f + lag1 - 0.25f * lash;
            forearm[s].zRot = out * -0.015f * Mth.sin(t0 * 0.8f - 1f);
            // the second elbow bends a little too, the wrong way now and then
            wrist[s].xRot = -0.08f + lag2 - 0.05f * Mth.sin(age * 0.017f + s * 2.3f + phase) - 0.2f * lash;
            hand[s].xRot = -0.05f + lag3;
            hand[s].zRot = out * 0.04f * Mth.sin(t0 * 1.3f - 2f);
            for (int f = 0; f < FINGERS; f++) {
                // A twitch: a sharp curl that only happens now and then.
                float t = Mth.sin(age * 0.37f + f * 1.9f + s * 4.3f + phase);
                float twitch = (float) Math.pow(Math.max(0f, t), 24);
                float slow = 0.08f * Mth.sin(age * 0.06f + f * 0.8f + s);
                finger[s][f].xRot = -0.1f - slow - 0.7f * twitch - 0.25f * lash;
                fingerMid[s][f].xRot = -0.08f - slow * 0.8f - 0.6f * twitch - 0.25f * lash;
                fingerTip[s][f].xRot = -0.12f - slow - 0.8f * twitch - 0.3f * lash;
                finger[s][f].zRot = -(f - 1.5f) * 0.09f * (1f + lash); // fanned a little
            }
            thumb[s].zRot = (s == 0 ? -1f : 1f) * 0.3f;
            thumb[s].xRot = -0.1f - 0.05f * Mth.sin(age * 0.05f + s);
            thumbTip[s].xRot = -0.15f;
        }

        // ---- legs: still, unless a Faceless player is walking
        for (int s = 0; s < 2; s++) {
            float swing = Mth.cos(walk * 0.4f + s * Mth.PI) * 0.6f * walkAmount;
            thigh[s].xRot = swing;
            shin[s].xRot = Math.max(0f, -swing) * 0.9f;
        }

        // ---- tendrils: always alive. A slow wave runs from root to tip, like seaweed in a current.
        float speed = 1f + 3f * lash;
        for (int i = RISING; i < TENDRILS; i++) hang(i, age, a, lash, speed);
        for (int i = 0; i < RISING; i++) {
            tendrils[i][0].visible = (hiddenTendrils & (1 << i)) == 0;
            float side = (i - (RISING - 1) / 2f) / ((RISING - 1) / 2f); // -1 .. 1
            ModelPart base = tendrils[i][0];
            // Fanned out wide behind him, a little above the shoulders.
            base.yRot = side * (0.85f + 0.25f * a + 0.3f * lash) + Mth.sin(age * 0.017f * speed + i * 1.7f) * 0.12f;
            base.xRot = 0.22f + 0.18f * Mth.sin(age * 0.013f + i) + 0.12f * a + (i % 2) * 0.12f;
            base.zRot = side * 0.35f;
            for (int j = 1; j < SEGMENTS; j++) {
                ModelPart seg = tendrils[i][j];
                // (more, shorter joints than he used to have: the same wave, drawn out smoother)
                float wave = age * 0.05f * speed + i * 1.3f - j * 0.4f;
                float amp = (0.036f + 0.0107f * j) * (1f + 0.6f * a + 1.5f * lash);
                // a second, slower ripple under the first, so no two tendrils, and no two moments, move the same
                float under = Mth.sin(age * 0.019f * speed + i * 2.7f - j * 0.23f) * amp * 0.45f;
                // Curl: each joint bends a little further over his shoulders, toward whoever is close.
                float curl = 0.01f + 0.09f * a + 0.07f * lash;
                seg.xRot = curl + Mth.sin(wave) * amp + under;
                seg.yRot = Mth.cos(wave * 0.8f + i * 2.1f) * amp * 0.8f + under * 0.5f;
            }
        }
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
    private void hang(int i, float age, float a, float lash, float speed) {
        tendrils[i][0].visible = (hiddenTendrils & (1 << i)) == 0;
        float side = (i - RISING - 1f); // -1, 0, 1
        float lift = 0.6f * a + 1.2f * lash; // (0 hanging .. up and out)
        ModelPart base = tendrils[i][0];
        base.yRot = side * (0.35f + 0.25f * a + 0.4f * lash) + Mth.sin(age * 0.013f * speed + i * 2.3f) * 0.15f;
        base.xRot = -0.55f + 0.12f * Mth.sin(age * 0.011f + i) + 0.35f * lift;
        base.zRot = side * 0.2f;
        for (int j = 1; j < SEGMENTS; j++) {
            ModelPart seg = tendrils[i][j];
            float wave = age * 0.04f * speed + i * 1.9f - j * 0.38f;
            float amp = (0.025f + 0.009f * j) * (1f + 0.8f * a + 1.5f * lash);
            // drooping, each joint a little further down, the tip curling back on itself now and then
            float droop = -0.07f * (1f - Math.min(1f, lift)) + 0.04f * lift;
            float coil = j > SEGMENTS - 4 ? 0.12f * Mth.sin(age * 0.023f + i * 3.1f) : 0f;
            seg.xRot = droop + Mth.sin(wave) * amp + coil;
            seg.yRot = Mth.cos(wave * 0.7f + i * 1.7f) * amp * 0.9f;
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
