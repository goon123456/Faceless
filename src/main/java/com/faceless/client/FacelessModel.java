package com.faceless.client;

import com.faceless.Faceless;
import com.faceless.entity.FacelessEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

/**
 * Roughly 3.4 blocks tall. Thin limbs, arms that hang past the knees,
 * a head tilted just slightly wrong, and tendrils that only unfurl when you are close.
 */
public class FacelessModel extends HierarchicalModel<FacelessEntity> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(Faceless.id("faceless"), "main");

    private static final float DEG = (float) (Math.PI / 180.0);
    private static final int TENDRILS = 6;
    private static final int SEGMENTS = 5;
    private static final float[] TENDRIL_X = {-2.6f, -1.6f, -0.6f, 0.6f, 1.6f, 2.6f};

    private final ModelPart root;
    private final ModelPart head;
    private final ModelPart rightArm;
    private final ModelPart leftArm;
    private final ModelPart rightLeg;
    private final ModelPart leftLeg;
    private final ModelPart[][] tendrils = new ModelPart[TENDRILS][SEGMENTS];

    public FacelessModel(ModelPart root) {
        this.root = root;
        this.head = root.getChild("head");
        this.rightArm = root.getChild("right_arm");
        this.leftArm = root.getChild("left_arm");
        this.rightLeg = root.getChild("right_leg");
        this.leftLeg = root.getChild("left_leg");
        for (int i = 0; i < TENDRILS; i++) {
            ModelPart part = root.getChild("tendril_" + i);
            for (int j = 0; j < SEGMENTS; j++) {
                tendrils[i][j] = part;
                if (j < SEGMENTS - 1) part = part.getChild("seg_" + (j + 1));
            }
        }
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition r = mesh.getRoot();

        // y = 24 is the ground. Everything above is negative.
        r.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 0)
                .addBox(-3f, -7f, -3f, 6, 7, 6), PartPose.offset(0f, -24f, 0f));
        r.addOrReplaceChild("body", CubeListBuilder.create().texOffs(24, 0)
                .addBox(-3.5f, 0f, -1.5f, 7, 18, 3), PartPose.offset(0f, -24f, 0f));
        r.addOrReplaceChild("right_arm", CubeListBuilder.create().texOffs(0, 22)
                .addBox(-1f, 0f, -1f, 2, 34, 2), PartPose.offset(-4.5f, -23.5f, 0f));
        r.addOrReplaceChild("left_arm", CubeListBuilder.create().texOffs(8, 22).mirror()
                .addBox(-1f, 0f, -1f, 2, 34, 2), PartPose.offset(4.5f, -23.5f, 0f));
        r.addOrReplaceChild("right_leg", CubeListBuilder.create().texOffs(16, 22)
                .addBox(-1.5f, 0f, -1.5f, 3, 30, 3), PartPose.offset(-1.8f, -6f, 0f));
        r.addOrReplaceChild("left_leg", CubeListBuilder.create().texOffs(28, 22).mirror()
                .addBox(-1.5f, 0f, -1.5f, 3, 30, 3), PartPose.offset(1.8f, -6f, 0f));

        for (int i = 0; i < TENDRILS; i++) {
            PartDefinition part = r.addOrReplaceChild("tendril_" + i, segment(),
                    PartPose.offset(TENDRIL_X[i], -21f + (i % 2) * 2f, 1.5f));
            for (int j = 1; j < SEGMENTS; j++) {
                part = part.addOrReplaceChild("seg_" + j, segment(), PartPose.offset(0f, 0f, 5.5f));
            }
        }
        return LayerDefinition.create(mesh, 64, 64);
    }

    private static CubeListBuilder segment() {
        return CubeListBuilder.create().texOffs(44, 0).addBox(-0.5f, -0.5f, 0f, 1, 1, 6);
    }

    @Override
    public ModelPart root() {
        return root;
    }

    @Override
    public void setupAnim(FacelessEntity entity, float limbSwing, float limbSwingAmount, float age,
                          float netHeadYaw, float headPitch) {
        pose(netHeadYaw, headPitch, age, agitation(entity), 0f, 0f);
    }

    /**
     * Poses him. {@code agitation} 0..1 unfurls the tendrils; {@code walk}/{@code walkAmount} swing the legs
     * (only used when a player who became Faceless walks; he himself never walks).
     */
    public void pose(float netHeadYaw, float headPitch, float age, float a, float walk, float walkAmount) {
        root.getAllParts().forEach(ModelPart::resetPose);
        rightLeg.xRot = Mth.cos(walk * 0.4f) * 0.7f * walkAmount;
        leftLeg.xRot = -Mth.cos(walk * 0.4f) * 0.7f * walkAmount;

        head.yRot = netHeadYaw * DEG;
        head.xRot = headPitch * DEG;
        head.zRot = 0.16f + Mth.sin(age * 0.031f) * 0.04f;

        rightArm.xRot = Mth.sin(age * 0.045f) * 0.035f;
        leftArm.xRot = -Mth.sin(age * 0.045f) * 0.035f;
        rightArm.zRot = 0.05f;
        leftArm.zRot = -0.05f;

        boolean show = a > 0.12f;
        for (int i = 0; i < TENDRILS; i++) {
            ModelPart base = tendrils[i][0];
            base.visible = show;
            if (!show) continue;

            float side = (i - (TENDRILS - 1) / 2f) / ((TENDRILS - 1) / 2f); // -1 .. 1
            base.yRot = side * (0.45f + 0.9f * a);
            base.xRot = 0.35f + 0.85f * a * (0.6f + 0.4f * Mth.cos(i * 1.7f));
            for (int j = 1; j < SEGMENTS; j++) {
                ModelPart seg = tendrils[i][j];
                seg.xRot = Mth.sin(age * 0.12f + i * 1.3f + j * 0.7f) * (0.12f + 0.38f * a);
                seg.yRot = Mth.cos(age * 0.09f + i * 2.1f + j * 0.9f) * (0.08f + 0.3f * a);
            }
        }
    }

    /** 0 when far away, 1 when you are right up against him. */
    private static float agitation(FacelessEntity entity) {
        Entity camera = Minecraft.getInstance().getCameraEntity();
        float dist = camera == null ? 64f : entity.distanceTo(camera);
        return Mth.clamp((34f - dist) / 20f, 0f, 1f);
    }
}
