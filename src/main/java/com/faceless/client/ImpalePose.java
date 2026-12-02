package com.faceless.client;

import com.faceless.Faceless;
import com.faceless.death.ImpaleWay;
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

    private static final IntOpenHashSet ON = new IntOpenHashSet();

    /** Players (by entity id) on a branch right now: how (ImpaleWay), and for the crown how many are still through them. */
    private static final it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap WAY = new it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap(),
            LEFT = new it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap();

    public static void set(int entity, boolean on, int way, int left) {
        if (on) {
            ON.add(entity);
            WAY.put(entity, way);
            LEFT.put(entity, left);
        } else {
            ON.remove(entity);
            WAY.remove(entity);
            LEFT.remove(entity);
        }
    }

    public static boolean on(LivingEntity e) {
        return ON.contains(e.getId());
    }

    public static ImpaleWay way(LivingEntity e) {
        return ImpaleWay.of(WAY.getOrDefault(e.getId(), 0));
    }

    private static int left(LivingEntity e) {
        return LEFT.getOrDefault(e.getId(), 1);
    }

    public static void clear() {
        ON.clear();
        WAY.clear();
        LEFT.clear();
    }

    /** Right after the model's posed (LivingEntityRendererMixin): how they hang, by how they're run through. */
    public static void afterSetupAnim(LivingEntity e, Object model) {
        if (!(model instanceof HumanoidModel<?> m) || !on(e)) return;
        float t = e.tickCount;
        float shake = Mth.sin(t * 0.9f) * 0.03f; // (a tremble: they're straining at it)
        switch (way(e)) {
            case CHEST, CROWN -> {
                // hands on the point, as if to push it back out; head bowed over it; legs hanging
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
            }
            case STAKE -> {
                // upright on it, held up by it: arms hanging dead, legs either side of it, the head can't drop
                m.rightArm.xRot = 0.06f;
                m.rightArm.yRot = 0f;
                m.rightArm.zRot = 0.16f;
                m.leftArm.xRot = 0.04f;
                m.leftArm.yRot = 0f;
                m.leftArm.zRot = -0.16f;
                m.head.xRot = 0.04f;
                m.head.yRot = 0f;
                m.rightLeg.xRot = 0.1f;
                m.leftLeg.xRot = 0.06f;
                m.rightLeg.zRot = 0.2f;
                m.leftLeg.zRot = -0.2f;
            }
            case BACK -> {
                // face up over the end of it (the whole of them is turned: see onRenderPlayerPre): arms, head and legs
                // all hanging down toward the ground
                m.rightArm.xRot = 1.35f + shake;
                m.rightArm.yRot = 0f;
                m.rightArm.zRot = 0.25f;
                m.leftArm.xRot = 1.3f - shake;
                m.leftArm.yRot = 0f;
                m.leftArm.zRot = -0.25f;
                m.head.xRot = -0.95f;
                m.head.yRot = 0f;
                m.rightLeg.xRot = 0.75f;
                m.leftLeg.xRot = 0.7f;
                m.rightLeg.zRot = 0.08f;
                m.leftLeg.zRot = -0.08f;
            }
            case THROAT -> {
                // both hands at their throat, clawing at it; head forced back; legs kicking at nothing
                m.rightArm.xRot = -2.05f + shake * 2;
                m.rightArm.yRot = -0.15f;
                m.rightArm.zRot = -0.55f;
                m.leftArm.xRot = -2.05f - shake * 2;
                m.leftArm.yRot = 0.15f;
                m.leftArm.zRot = 0.55f;
                m.head.xRot = -0.3f;
                m.head.yRot = 0f;
                m.rightLeg.xRot = Mth.sin(t * 0.35f) * 0.3f;
                m.leftLeg.xRot = -Mth.sin(t * 0.35f + 0.8f) * 0.3f;
                m.rightLeg.zRot = 0.03f;
                m.leftLeg.zRot = -0.03f;
            }
        }
        m.hat.copyFrom(m.head);
        if (m instanceof PlayerModel<?> pm) {
            pm.rightSleeve.copyFrom(pm.rightArm);
            pm.leftSleeve.copyFrom(pm.leftArm);
            pm.rightPants.copyFrom(pm.rightLeg);
            pm.leftPants.copyFrom(pm.leftLeg);
        }
    }

    /** Face up over a branch end: the whole of them turned onto their back, about their head (where their eyes are). */
    private static void lieBack(PoseStack ps, float yaw) {
        ps.translate(0f, 1.62f, 0f);
        ps.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-yaw));
        ps.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-90f));
        ps.mulPose(com.mojang.math.Axis.YP.rotationDegrees(yaw));
        ps.translate(0f, -1.62f, 0f);
    }

    private static boolean turned;

    public static void onRenderPlayerPre(net.neoforged.neoforge.client.event.RenderPlayerEvent.Pre event) {
        turned = false;
        var p = event.getEntity();
        if (!on(p) || way(p) != ImpaleWay.BACK) return;
        event.getPoseStack().pushPose();
        lieBack(event.getPoseStack(), Mth.rotLerp(event.getPartialTick(), p.yBodyRotO, p.yBodyRot));
        turned = true;
    }

    public static void onRenderPlayerPost(net.neoforged.neoforge.client.event.RenderPlayerEvent.Post event) {
        if (!turned) return;
        turned = false;
        event.getPoseStack().popPose();
    }

    /** A player's body as the model's body part has it (in its own space: x to their left, y down, z back; in blocks). */
    private static final SpikeMesh.Body MODEL = new SpikeMesh.Body() {
        private final double[][] places = {{0, -0.3 / 16, 0}, {0, 4.5 / 16, 0}, {0, 9 / 16, 0}, {0, 12.2 / 16, 0}, {0, -8.3 / 16, 0},
                {-1.9 / 16, 15.5 / 16, 0}};

        public double[] at(int place) {
            return places[place];
        }

        public double[] right() {
            return new double[] {-1, 0, 0};
        }

        public double[] up() {
            return new double[] {0, -1, 0};
        }

        public double[] back() {
            return new double[] {0, 0, 1};
        }

        public double scale() {
            return 1;
        }
    };

    /**
     * In your own eyes, on the branch: look down (or up) and there it is, through you; on the low branch or up in the
     * crown, your own two hands on it (the change-view key is shut off while it lasts: see ImpaleScreen).
     */
    public static void onRenderLevel(net.neoforged.neoforge.client.event.RenderLevelStageEvent event) {
        if (event.getStage() != net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        var mc = net.minecraft.client.Minecraft.getInstance();
        var p = mc.player;
        if (p == null || !on(p) || !mc.options.getCameraType().isFirstPerson() || mc.getCameraEntity() != p) return;
        if (!(mc.getEntityRenderDispatcher().getRenderer(p) instanceof PlayerRenderer renderer)) return;
        PlayerModel<AbstractClientPlayer> m = renderer.getModel();
        ImpaleWay way = way(p);
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var cam = event.getCamera().getPosition();
        PoseStack ps = event.getPoseStack();
        ps.pushPose();
        ps.translate(Mth.lerp(partial, p.xo, p.getX()) - cam.x, Mth.lerp(partial, p.yo, p.getY()) - cam.y, Mth.lerp(partial, p.zo, p.getZ()) - cam.z);
        // (square to where you're looking: you can't turn on it, so body and eyes face the same way)
        p.yBodyRot = p.yBodyRotO = p.getYRot();
        if (way == ImpaleWay.BACK) lieBack(ps, p.getYRot());
        ps.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180f - p.getViewYRot(partial)));
        ps.scale(-1f, -1f, 1f);
        ps.translate(0f, -1.501f, 0f);
        int light = net.minecraft.client.renderer.LevelRenderer.getLightColor(p.level(), p.blockPosition().above());
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        if (way == ImpaleWay.CHEST || way == ImpaleWay.CROWN) {
            // (out of your eyes: a little forward and down, as your own arm sits in first person)
            ps.translate(0f, 0.22f, -0.42f);
            for (ModelPart part : new ModelPart[] {m.rightArm, m.leftArm, m.rightSleeve, m.leftSleeve}) part.resetPose();
            afterSetupAnim(p, m);
            var skin = buffers.getBuffer(RenderType.entityTranslucent(p.getSkin().texture()));
            m.rightArm.render(ps, skin, light, OverlayTexture.NO_OVERLAY);
            m.leftArm.render(ps, skin, light, OverlayTexture.NO_OVERLAY);
            m.rightSleeve.render(ps, skin, light, OverlayTexture.NO_OVERLAY);
            m.leftSleeve.render(ps, skin, light, OverlayTexture.NO_OVERLAY);
        }
        // (out of your eyes a little, so it isn't right up against them: laid back, you look down along yourself;
        // pinned by the neck, it's under your chin)
        if (way == ImpaleWay.BACK || way == ImpaleWay.STAKE) {
            // laid out in front of you (your face is up, your eyes over your chest), or sat on it looking down at your
            // legs either side of it: your own body
            if (way == ImpaleWay.BACK) ps.translate(0f, 0.55f, 0.28f);
            else ps.translate(0f, 0.1f, -0.28f);
            ModelPart[] parts = way == ImpaleWay.BACK ? new ModelPart[] {m.body, m.jacket, m.rightLeg, m.leftLeg, m.rightPants, m.leftPants}
                    : new ModelPart[] {m.rightLeg, m.leftLeg, m.rightPants, m.leftPants};
            for (ModelPart part : parts) part.resetPose();
            afterSetupAnim(p, m);
            var skin = buffers.getBuffer(RenderType.entityTranslucent(p.getSkin().texture()));
            for (ModelPart part : parts) part.render(ps, skin, light, OverlayTexture.NO_OVERLAY);
        }
        if (way == ImpaleWay.THROAT) ps.translate(0f, 0.2f, -0.3f);
        // the branches whole: in through you and out
        m.body.resetPose();
        m.body.translateAndRotate(ps);
        if (way == ImpaleWay.STAKE) {
            // (only up into you: the rest of it goes up through your head, behind your eyes)
            SpikeMesh.draw(buffers.getBuffer(RenderType.entityCutoutNoCull(SpikeMesh.BARK)), ps.last(), new double[] {0, 12.2 / 16 + 0.95, 0},
                    new double[] {0, 12.2 / 16 - 0.35, 0}, 0.095, 0.7f, light);
        } else {
            SpikeMesh.draw(buffers, ps.last(), MODEL, way, left(p), light);
        }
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
    /** The branches through them (see ImpaleWay), on their body. */
    private static final class Point extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
        Point(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack ps, MultiBufferSource buffers, int light, AbstractClientPlayer p, float limb, float limbAmount, float partial,
                           float age, float yaw, float pitch) {
            if (!on(p) || p.isInvisible()) return;
            ps.pushPose();
            getParentModel().body.translateAndRotate(ps);
            SpikeMesh.draw(buffers, ps.last(), MODEL, way(p), left(p), light);
            ps.popPose();
        }
    }
}
