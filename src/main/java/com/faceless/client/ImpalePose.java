package com.faceless.client;

import com.faceless.Faceless;
import com.mojang.blaze3d.vertex.PoseStack;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/**
 * A player run through on one of his branches (haunt/Impaling), as everyone sees them: the branch's bloody point
 * standing out of their chest; both hands gripping it, as if to push it back out; head bowed over it; legs hanging.
 */
public final class ImpalePose {
    private ImpalePose() {}

    /** Players (by entity id) on a branch right now. */
    private static final IntOpenHashSet ON = new IntOpenHashSet();

    public static void set(int entity, boolean on) {
        if (on) ON.add(entity);
        else ON.remove(entity);
    }

    public static boolean on(LivingEntity e) {
        return ON.contains(e.getId());
    }

    public static void clear() {
        ON.clear();
    }

    /** Right after the model's posed (LivingEntityRendererMixin): hands on the point, head down, legs hanging. */
    public static void afterSetupAnim(LivingEntity e, Object model) {
        if (!(model instanceof HumanoidModel<?> m) || !on(e)) return;
        float t = e.tickCount;
        float shake = Mth.sin(t * 0.9f) * 0.03f; // (a tremble: they're straining at it)
        m.rightArm.xRot = -1.05f + shake;
        m.rightArm.yRot = -0.30f;
        m.rightArm.zRot = 0.08f;
        m.leftArm.xRot = -1.05f - shake;
        m.leftArm.yRot = 0.30f;
        m.leftArm.zRot = -0.08f;
        m.head.xRot = 0.55f;
        m.head.yRot = 0f;
        m.rightLeg.xRot = 0.12f + Mth.sin(t * 0.05f) * 0.06f;
        m.leftLeg.xRot = -0.08f - Mth.sin(t * 0.05f + 1f) * 0.06f;
        m.rightLeg.zRot = 0.04f;
        m.leftLeg.zRot = -0.04f;
        m.hat.copyFrom(m.head);
        if (m instanceof PlayerModel<?> pm) {
            pm.rightSleeve.copyFrom(pm.rightArm);
            pm.leftSleeve.copyFrom(pm.leftArm);
            pm.rightPants.copyFrom(pm.rightLeg);
            pm.leftPants.copyFrom(pm.leftLeg);
        }
    }

    /**
     * In your own eyes, on the branch: look down and there it is, the point standing out of your chest, your own two
     * hands on it (the change-view key is shut off while it lasts: see ImpaleScreen).
     */
    public static void onRenderLevel(net.neoforged.neoforge.client.event.RenderLevelStageEvent event) {
        if (event.getStage() != net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        var mc = net.minecraft.client.Minecraft.getInstance();
        var p = mc.player;
        if (p == null || !on(p) || !mc.options.getCameraType().isFirstPerson() || mc.getCameraEntity() != p) return;
        if (!(mc.getEntityRenderDispatcher().getRenderer(p) instanceof PlayerRenderer renderer)) return;
        PlayerModel<AbstractClientPlayer> m = renderer.getModel();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var cam = event.getCamera().getPosition();
        PoseStack ps = event.getPoseStack();
        ps.pushPose();
        ps.translate(Mth.lerp(partial, p.xo, p.getX()) - cam.x, Mth.lerp(partial, p.yo, p.getY()) - cam.y, Mth.lerp(partial, p.zo, p.getZ()) - cam.z);
        // (square to where you're looking: you can't turn on it, so body and eyes face the same way)
        p.yBodyRot = p.yBodyRotO = p.getYRot();
        ps.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180f - p.getViewYRot(partial)));
        ps.scale(-1f, -1f, 1f);
        ps.translate(0f, -1.501f, 0f);
        // (out of your eyes: a little forward and down, as your own arm sits in first person)
        ps.translate(0f, 0.22f, -0.42f);
        for (ModelPart part : new ModelPart[] {m.rightArm, m.leftArm, m.rightSleeve, m.leftSleeve}) part.resetPose();
        afterSetupAnim(p, m);
        int light = net.minecraft.client.renderer.LevelRenderer.getLightColor(p.level(), p.blockPosition().above());
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        var skin = buffers.getBuffer(RenderType.entityTranslucent(p.getSkin().texture()));
        m.rightArm.render(ps, skin, light, OverlayTexture.NO_OVERLAY);
        m.leftArm.render(ps, skin, light, OverlayTexture.NO_OVERLAY);
        m.rightSleeve.render(ps, skin, light, OverlayTexture.NO_OVERLAY);
        m.leftSleeve.render(ps, skin, light, OverlayTexture.NO_OVERLAY);
        // the branch whole: up from under you, through where your chest is, out to the point
        m.body.translateAndRotate(ps);
        Point.drawPoint(ps, buffers, light);
        buffers.endBatch();
        ps.popPose();
    }

    /** Mod bus: every player gets the layer. */
    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        for (var skin : event.getSkins()) {
            if (event.getSkin(skin) instanceof PlayerRenderer renderer) renderer.addLayer(new Point(renderer));
        }
    }

    /** The branch through them: the pale wood behind, and out of the front of the chest, its point, dark with blood. */
    /**
     * The branch through them, drawn the way the trees are now (see SpindlyMesh): one round limb of pale bark, in
     * through the back, out of the chest (a swollen, torn ring of red where it comes out), tapering, dark with blood,
     * to a needle point a hand's length in front of them, curving a little up as the tree's limbs do.
     */
    private static final class Point extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
        private static final ResourceLocation BARK = Faceless.id("textures/block/spindly_bark.png");
        private static final int SIDES = 10, STEPS = 22;
        /** Along the limb (in model pixels: +z behind them, -z out in front; y down from the neck). */
        private static final float BACK = 8.5f, FRONT = -14.5f;

        Point(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
            super(parent);
        }

        private static float radius(float z) {
            float r;
            if (z > 2f) r = 1.75f;                                    // the branch behind them
            else if (z > -2.6f) r = 1.7f;                             // in them
            else if (z > -9f) r = Mth.lerp((-2.6f - z) / 6.4f, 1.6f, 1.05f);
            else r = Mth.lerp((-9f - z) / (-9f - FRONT), 1.05f, 0.06f); // to the point
            // the wound: torn and swollen where it comes out of the chest
            float wound = Math.max(0f, 1f - Math.abs(z + 2.4f) / 1.1f);
            return r + wound * 0.55f;
        }

        private static int colour(float z) {
            // pale bark behind; dark blood through the chest; wet red along the point; nearly black at the tip
            if (z > 2.6f) return 0xFFFFFFFF;
            if (z > 1.2f) return lerpColour((z - 1.2f) / 1.4f, 0xFF6A1E1A, 0xFFFFFFFF);
            if (z > -2.6f) return 0xFF6A1E1A;
            if (z > -9f) return lerpColour((-2.6f - z) / 6.4f, 0xFF8A2A24, 0xFF73201C);
            return lerpColour((-9f - z) / (-9f - FRONT), 0xFF73201C, 0xFF4A0907);
        }

        private static int lerpColour(float t, int a, int b) {
            t = Mth.clamp(t, 0f, 1f);
            int r = (int) Mth.lerp(t, (a >> 16) & 255, (b >> 16) & 255), g = (int) Mth.lerp(t, (a >> 8) & 255, (b >> 8) & 255),
                    bl = (int) Mth.lerp(t, a & 255, b & 255);
            return 0xFF000000 | r << 16 | g << 8 | bl;
        }

        /** The point, at the body's own place (the pose stack already there). */
        static void drawPoint(PoseStack ps, MultiBufferSource buffers, int light) {
            var vc = buffers.getBuffer(RenderType.entityCutoutNoCull(BARK));
            PoseStack.Pose pose = ps.last();
            float[][] cx = new float[STEPS + 1][], cr = new float[STEPS + 1][];
            for (int i = 0; i <= STEPS; i++) {
                float s = i / (float) STEPS, z = Mth.lerp(s, BACK, FRONT);
                float out = Math.max(0f, (2f - z) / (2f - FRONT));
                // centre: a slight lift toward the point, and a little crook
                cx[i] = new float[] {Mth.sin(s * 4.2f) * 0.18f, 4.5f - out * out * 1.1f, z};
                cr[i] = new float[] {radius(z), colour(z)};
            }
            for (int i = 0; i < STEPS; i++) {
                for (int k = 0; k < SIDES; k++) {
                    double a0 = Math.PI * 2 * k / SIDES, a1 = Math.PI * 2 * (k + 1) / SIDES;
                    vertex(vc, pose, cx[i], cr[i], a0, k / (float) SIDES, light);
                    vertex(vc, pose, cx[i], cr[i], a1, (k + 1) / (float) SIDES, light);
                    vertex(vc, pose, cx[i + 1], cr[i + 1], a1, (k + 1) / (float) SIDES, light);
                    vertex(vc, pose, cx[i + 1], cr[i + 1], a0, k / (float) SIDES, light);
                }
            }
        }

        private static void vertex(com.mojang.blaze3d.vertex.VertexConsumer vc, PoseStack.Pose pose, float[] c, float[] rc, double a,
                                   float u, int light) {
            float nx = (float) Math.cos(a), ny = (float) Math.sin(a), r = rc[0];
            float x = (c[0] + nx * r) / 16f, y = (c[1] + ny * r) / 16f, z = c[2] / 16f;
            vc.addVertex(pose, x, y, z).setColor((int) rc[1]).setUv(u, ((c[2] / 16f) % 1f + 1f) % 1f)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, 0f);
        }

        @Override
        public void render(PoseStack ps, MultiBufferSource buffers, int light, AbstractClientPlayer p, float limb, float limbAmount, float partial,
                           float age, float yaw, float pitch) {
            if (!on(p) || p.isInvisible()) return;
            ps.pushPose();
            getParentModel().body.translateAndRotate(ps);
            drawPoint(ps, buffers, light);
            ps.popPose();
        }
    }
}
