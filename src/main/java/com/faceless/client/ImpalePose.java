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

    /** Mod bus: every player gets the layer. */
    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        for (var skin : event.getSkins()) {
            if (event.getSkin(skin) instanceof PlayerRenderer renderer) renderer.addLayer(new Point(renderer));
        }
    }

    /** The branch through them: the pale wood behind, and out of the front of the chest, its point, dark with blood. */
    private static final class Point extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
        private static final ResourceLocation BARK = Faceless.id("textures/block/spindly_bark.png");
        private final ModelPart wood, wet, tip;

        Point(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
            super(parent);
            MeshDefinition mesh = new MeshDefinition();
            // (model space: the body's front is -z; the chest about 4 down from the neck)
            mesh.getRoot().addOrReplaceChild("wood", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5f, 3f, 1.6f, 3, 3, 6), PartPose.ZERO);
            mesh.getRoot().addOrReplaceChild("wet", CubeListBuilder.create().texOffs(8, 8).addBox(-1.5f, 3f, -11f, 3, 3, 9.2f), PartPose.ZERO);
            mesh.getRoot().addOrReplaceChild("tip", CubeListBuilder.create().texOffs(16, 16).addBox(-0.9f, 3.6f, -14f, 1.8f, 1.8f, 3.2f), PartPose.ZERO);
            ModelPart root = LayerDefinition.create(mesh, 32, 32).bakeRoot();
            wood = root.getChild("wood");
            wet = root.getChild("wet");
            tip = root.getChild("tip");
        }

        @Override
        public void render(PoseStack ps, MultiBufferSource buffers, int light, AbstractClientPlayer p, float limb, float limbAmount, float partial,
                           float age, float yaw, float pitch) {
            if (!on(p) || p.isInvisible()) return;
            ps.pushPose();
            getParentModel().body.translateAndRotate(ps);
            var vc = buffers.getBuffer(RenderType.entityCutoutNoCull(BARK));
            wood.render(ps, vc, light, OverlayTexture.NO_OVERLAY);
            wet.render(ps, vc, light, OverlayTexture.NO_OVERLAY, 0xFF8A2A24);
            tip.render(ps, vc, light, OverlayTexture.NO_OVERLAY, 0xFF5E0C0A);
            ps.popPose();
        }
    }
}
