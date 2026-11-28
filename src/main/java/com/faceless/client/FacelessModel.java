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
 * Jointed arms that hang past the knees and end in long two-jointed fingers that twitch.
 * His chest rises and falls. Now and then his head snaps to one side and slowly straightens.
 * Six long tapering tendrils drift behind him like seaweed; they curl over his shoulders toward
 * you as you come closer, and lash when he's about to take you.
 *
 * Texture: textures/entity/faceless.png, 128x128 (made by tools/GenTextures.java).
 */
public class FacelessModel extends HierarchicalModel<FacelessEntity> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(Faceless.id("faceless"), "main");

    public static final int TENDRILS = 6;
    public static final int SEGMENTS = 10;
    private static final float SEGMENT_LENGTH = 3.6f;
    private static final float[] TENDRIL_X = {-2.6f, -1.6f, -0.6f, 0.6f, 1.6f, 2.6f};
    private static final int FINGERS = 4;
    private static final float[] FINGER_X = {-0.75f, -0.25f, 0.25f, 0.75f};

    private final ModelPart root;
    private final ModelPart head, torso, leftFlap, rightFlap, tie;
    private final ModelPart[] upperArm = new ModelPart[2], forearm = new ModelPart[2], hand = new ModelPart[2];
    private final ModelPart[][] finger = new ModelPart[2][FINGERS], fingerTip = new ModelPart[2][FINGERS];
    private final ModelPart[] thigh = new ModelPart[2], shin = new ModelPart[2];
    private final ModelPart[][] tendrils = new ModelPart[TENDRILS][SEGMENTS];

    // ---- holding someone (set by FacelessRenderer before each frame; zero otherwise)
    /** 0..1: how firmly his hands are on them. */
    public float grip;
    /** Where each hand (0 = his right, 1 = his left) grips, in model pixels. */
    public final org.joml.Vector3f[] gripAt = {new org.joml.Vector3f(), new org.joml.Vector3f()};
    /** Tendrils (bit i) that are busy holding them: drawn by the renderer instead, reaching from the same root. */
    public int hiddenTendrils;
    private static final float UPPER_ARM = 15f, FOREARM_TO_GRIP = 19f;
    private static final float[] SHOULDER_X = {-4.5f, 4.5f};
    private static final float SHOULDER_Y = -23.5f;
    /** Where his elbows go when he holds someone: well out to his sides, a little down (mirrored for his right arm). */
    private static final float POLE_OUT = 1f, POLE_DOWN = 0.8f, POLE_BACK = -0.2f;
    /** Which way each hand closes, in model space (+y is down): over their shoulders unless told otherwise. */
    public final org.joml.Vector3f[] squeeze = {new org.joml.Vector3f(0f, 1f, 0f), new org.joml.Vector3f(0f, 1f, 0f)};

    /** Where tendril {@code i} grows from, in model pixels. */
    public static org.joml.Vector3f tendrilRoot(int i) {
        return new org.joml.Vector3f(TENDRIL_X[i], -24f + 3f + (i % 2) * 2f, 1.5f);
    }

    public FacelessModel(ModelPart root) {
        this.root = root;
        this.head = root.getChild("head");
        this.torso = root.getChild("torso");
        this.leftFlap = torso.getChild("left_flap");
        this.rightFlap = torso.getChild("right_flap");
        this.tie = torso.getChild("tie");
        String[] sides = {"right", "left"};
        for (int s = 0; s < 2; s++) {
            upperArm[s] = root.getChild(sides[s] + "_arm");
            forearm[s] = upperArm[s].getChild("forearm");
            hand[s] = forearm[s].getChild("hand");
            for (int f = 0; f < FINGERS; f++) {
                finger[s][f] = hand[s].getChild("finger_" + f);
                fingerTip[s][f] = finger[s][f].getChild("tip");
            }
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

        for (int s = 0; s < 2; s++) {
            String side = s == 0 ? "right" : "left";
            float x = s == 0 ? -4.5f : 4.5f;
            PartDefinition arm = r.addOrReplaceChild(side + "_arm", CubeListBuilder.create().texOffs(s * 8, 36)
                    .addBox(-1f, 0f, -1f, 2, 15, 2), PartPose.offset(x, -23.5f, 0f));
            PartDefinition fore = arm.addOrReplaceChild("forearm", CubeListBuilder.create().texOffs(16 + s * 8, 36)
                    .addBox(-1f, 0f, -1f, 2, 14, 2, new CubeDeformation(-0.05f)), PartPose.offset(0f, 15f, 0f));
            PartDefinition hand = fore.addOrReplaceChild("hand", CubeListBuilder.create().texOffs(32 + s * 6, 36)
                    .addBox(-1f, 0f, -0.5f, 2, 4, 1), PartPose.offset(0f, 14f, 0f));
            for (int f = 0; f < FINGERS; f++) {
                PartDefinition finger = hand.addOrReplaceChild("finger_" + f, CubeListBuilder.create().texOffs(48, 36)
                        .addBox(-0.5f, 0f, -0.5f, 1, 3, 1, new CubeDeformation(-0.25f)), PartPose.offset(FINGER_X[f], 3.6f, 0f));
                finger.addOrReplaceChild("tip", CubeListBuilder.create().texOffs(52, 36)
                        .addBox(-0.5f, 0f, -0.5f, 1, 3, 1, new CubeDeformation(-0.28f)), PartPose.offset(0f, 2.6f, 0f));
            }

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
                    PartPose.offset(TENDRIL_X[i], 3f + (i % 2) * 2f, 1.5f));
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

    @Override
    public ModelPart root() {
        return root;
    }

    @Override
    public void setupAnim(FacelessEntity entity, float limbSwing, float limbSwingAmount, float age,
                          float netHeadYaw, float headPitch) {
        float dist = distanceToCamera(entity);
        pose(netHeadYaw, headPitch, age, agitation(dist), lash(dist), entity.getId(), 0f, 0f);
        applyGrip(age);
    }

    /**
     * His hands on them: each arm bends at shoulder and elbow so the long fingers land on the point
     * (two-bone reach: the elbow swings out to his side and a little down, like something holding
     * prey), the wrist turns so the fingers close the right way, and they dig in.
     * Blended in by {@link #grip}.
     */
    private void applyGrip(float age) {
        if (grip <= 0f) return;
        float g = grip;
        for (int s = 0; s < 2; s++) {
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
            hand[s].yRot = Mth.lerp(g, hand[s].yRot, twist);
            hand[s].xRot = Mth.lerp(g, hand[s].xRot, -0.3f); // knuckles arched back
            hand[s].zRot = Mth.lerp(g, hand[s].zRot, 0f);
            for (int f = 0; f < FINGERS; f++) {
                // closed tight, the knuckles working
                float knead = 0.08f * Mth.sin(age * 0.7f + f * 1.3f + s * 2f);
                finger[s][f].xRot = Mth.lerp(g, finger[s][f].xRot, 1.05f + knead);
                fingerTip[s][f].xRot = Mth.lerp(g, fingerTip[s][f].xRot, 1.3f + knead);
                finger[s][f].zRot = Mth.lerp(g, finger[s][f].zRot, (f - 1.5f) * 0.12f);
            }
        }
        // He looks down at what he's holding.
        head.xRot = Mth.lerp(g, head.xRot, 0.65f);
        head.yRot = Mth.lerp(g, head.yRot, 0f);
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
            float sway = Mth.sin(age * 0.045f + s * 3.1f) * 0.035f;
            upperArm[s].xRot = sway - 1.1f * lash;
            upperArm[s].zRot = (s == 0 ? 0.05f : -0.05f) * (1f + 0.5f * lash);
            forearm[s].xRot = -0.14f - 0.05f * Mth.sin(age * 0.03f + s) - 0.35f * lash;
            hand[s].xRot = -0.05f;
            for (int f = 0; f < FINGERS; f++) {
                // A twitch: a sharp curl that only happens now and then.
                float t = Mth.sin(age * 0.37f + f * 1.9f + s * 4.3f + phase);
                float twitch = (float) Math.pow(Math.max(0f, t), 24);
                float slow = 0.08f * Mth.sin(age * 0.06f + f * 0.8f + s);
                finger[s][f].xRot = -0.12f - slow - 0.9f * twitch - 0.3f * lash;
                fingerTip[s][f].xRot = -0.18f - slow - 1.0f * twitch - 0.4f * lash;
                finger[s][f].zRot = (f - 1.5f) * 0.06f * (1f + lash);
            }
        }

        // ---- legs: still, unless a Faceless player is walking
        for (int s = 0; s < 2; s++) {
            float swing = Mth.cos(walk * 0.4f + s * Mth.PI) * 0.6f * walkAmount;
            thigh[s].xRot = swing;
            shin[s].xRot = Math.max(0f, -swing) * 0.9f;
        }

        // ---- tendrils: always alive. A slow wave runs from root to tip, like seaweed in a current.
        float speed = 1f + 3f * lash;
        for (int i = 0; i < TENDRILS; i++) {
            tendrils[i][0].visible = (hiddenTendrils & (1 << i)) == 0;
            float side = (i - (TENDRILS - 1) / 2f) / ((TENDRILS - 1) / 2f); // -1 .. 1
            ModelPart base = tendrils[i][0];
            // Fanned out wide behind him, a little above the shoulders.
            base.yRot = side * (0.85f + 0.25f * a + 0.3f * lash) + Mth.sin(age * 0.017f * speed + i * 1.7f) * 0.12f;
            base.xRot = 0.22f + 0.18f * Mth.sin(age * 0.013f + i) + 0.12f * a + (i % 2) * 0.12f;
            base.zRot = side * 0.35f;
            for (int j = 1; j < SEGMENTS; j++) {
                ModelPart seg = tendrils[i][j];
                float wave = age * 0.055f * speed + i * 1.3f - j * 0.55f;
                float amp = (0.05f + 0.022f * j) * (1f + 0.6f * a + 1.5f * lash);
                // Curl: each joint bends a little further over his shoulders, toward whoever is close.
                float curl = 0.015f + 0.13f * a + 0.1f * lash;
                seg.xRot = curl + Mth.sin(wave) * amp;
                seg.yRot = Mth.cos(wave * 0.8f + i * 2.1f) * amp * 0.8f;
            }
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
