package com.faceless.client;

import com.faceless.Faceless;
import com.faceless.entity.RemainsEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix4f;

/** One half of a torn body, in the victim's own skin, with blood over it and a raw, red cut. */
public class RemainsRenderer extends EntityRenderer<RemainsEntity> {
    private static final ResourceLocation OVERLAY = Faceless.id("textures/entity/gore_overlay.png");
    private static final ResourceLocation STUMP = Faceless.id("textures/entity/gore_stump.png");
    private final PlayerModel<LivingEntity> wide;
    private final PlayerModel<LivingEntity> slim;

    public RemainsRenderer(EntityRendererProvider.Context context) {
        super(context);
        wide = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false);
        slim = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER_SLIM), true);
        shadowRadius = 0.4f;
    }

    private static PlayerSkin skin(UUID id) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (id != null && connection != null) {
            PlayerInfo info = connection.getPlayerInfo(id);
            if (info != null) return info.getSkin();
        }
        return DefaultPlayerSkin.get(id != null ? id : UUID.randomUUID());
    }

    @Override
    public ResourceLocation getTextureLocation(RemainsEntity entity) {
        return skin(entity.owner()).texture();
    }

    @Override
    public void render(RemainsEntity entity, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        PlayerSkin skin = skin(entity.owner());
        PlayerModel<LivingEntity> model = skin.model() == PlayerSkin.Model.SLIM ? slim : wide;
        boolean top = entity.isTop();
        model.setAllVisible(true);
        model.head.visible = model.hat.visible = top;
        model.body.visible = model.jacket.visible = top;
        model.leftArm.visible = model.rightArm.visible = model.leftSleeve.visible = model.rightSleeve.visible = top;
        model.leftLeg.visible = model.rightLeg.visible = model.leftPants.visible = model.rightPants.visible = !top;
        resetPose(model, entity, top);

        // Held up in his tendrils: upright, bent as he pulls. Let go: falling over, the top half backwards, the legs the other way.
        float fall, tilt;
        if (entity.isHeld()) {
            fall = 0f;
            tilt = entity.getTilt();
        } else {
            int from = Math.max(0, entity.releasedAt);
            fall = Mth.clamp((entity.tickCount - from + partial) / 8f, 0f, 1f);
            tilt = Mth.lerp(fall * fall, entity.releasedTilt, top ? 90f : -90f);
        }
        if (top && entity.isHeld()) sinew(entity, partial, pose, buffers, light);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180f - entity.getYRot()));
        pose.translate(0, 0.13 * fall, 0);
        pose.mulPose(Axis.XP.rotationDegrees(tilt));
        pose.translate(0, -0.75, 0); // pivot at the waist, where it tore
        pose.scale(-1f, -1f, 1f);
        pose.translate(0, -1.501, 0);
        model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(skin.texture())), light, OverlayTexture.NO_OVERLAY, -1);
        model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucent(OVERLAY)), light, OverlayTexture.NO_OVERLAY, -1);
        // The cut: a raw red cap where the halves came apart (waist level, 12 pixels down from the neck).
        VertexConsumer v = buffers.getBuffer(RenderType.entityCutoutNoCull(STUMP));
        Matrix4f m = pose.last().pose();
        quad(v, pose, m, -4f / 16f, 4f / 16f, -2.1f / 16f, 2.1f / 16f, 12f / 16f, light);
        pose.popPose();
        super.render(entity, yaw, partial, pose, buffers, light);
    }

    private static final ResourceLocation SINEW = Faceless.id("textures/entity/sinew.png");

    /** What still joins the two halves while they're being pulled apart: stretching, thinning, snapping one by one. */
    private static void sinew(RemainsEntity top, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        RemainsEntity bottom = top.partner();
        if (bottom == null) return;
        net.minecraft.world.phys.Vec3 me = top.getPosition(partial);
        net.minecraft.world.phys.Vec3 other = bottom.getPosition(partial).subtract(me);
        double gap = other.length();
        if (gap < 0.04) return;
        net.minecraft.world.phys.Vec3 fwd = net.minecraft.world.phys.Vec3.directionFromRotation(0f, top.getYRot());
        net.minecraft.world.phys.Vec3 right = new net.minecraft.world.phys.Vec3(-fwd.z, 0, fwd.x);
        VertexConsumer v = buffers.getBuffer(RenderType.entityCutoutNoCull(SINEW));
        java.util.Random r = new java.util.Random(top.getId());
        for (int k = 0; k < 9; k++) {
            double breaksAt = 0.3 + r.nextDouble() * 1.1; // each strand snaps at its own point
            if (gap > breaksAt) continue;
            net.minecraft.world.phys.Vec3 off = right.scale((r.nextDouble() - 0.5) * 0.42).add(fwd.scale((r.nextDouble() - 0.5) * 0.18));
            float width = (float) (0.06 * (1 - gap / breaksAt) + 0.012) * (0.6f + r.nextFloat() * 0.8f);
            net.minecraft.world.phys.Vec3 a = off, b = other.add(off.scale(0.9));
            net.minecraft.world.phys.Vec3 mid = a.add(b).scale(0.5).add(right.scale((r.nextDouble() - 0.5) * 0.08));
            java.util.List<net.minecraft.world.phys.Vec3> pts = java.util.List.of(a, mid, b);
            Tubes.path(v, pose.last(), pts, width * 1.4f, width * 1.4f, light);
        }
    }

    private static void quad(VertexConsumer v, PoseStack pose, Matrix4f m, float x0, float x1, float z0, float z1, float y, int light) {
        var n = pose.last();
        v.addVertex(m, x0, y, z0).setColor(-1).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(n, 0, 1, 0);
        v.addVertex(m, x0, y, z1).setColor(-1).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(n, 0, 1, 0);
        v.addVertex(m, x1, y, z1).setColor(-1).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(n, 0, 1, 0);
        v.addVertex(m, x1, y, z0).setColor(-1).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(n, 0, 1, 0);
    }

    /** A dead pose: arms limp and splayed, legs a little apart. */
    private static void resetPose(PlayerModel<LivingEntity> model, RemainsEntity entity, boolean top) {
        model.head.xRot = top ? 0.5f : 0f;
        model.head.yRot = (entity.getId() % 5 - 2) * 0.25f;
        model.head.zRot = 0;
        model.body.xRot = model.body.yRot = model.body.zRot = 0;
        model.rightArm.xRot = -0.3f;
        model.rightArm.zRot = 0.9f;
        model.leftArm.xRot = 0.2f;
        model.leftArm.zRot = -0.6f;
        model.rightArm.yRot = model.leftArm.yRot = 0;
        model.rightLeg.xRot = 0.15f;
        model.leftLeg.xRot = -0.1f;
        model.rightLeg.zRot = 0.12f;
        model.leftLeg.zRot = -0.18f;
        model.rightLeg.yRot = model.leftLeg.yRot = 0;
        model.hat.copyFrom(model.head);
        model.jacket.copyFrom(model.body);
        model.rightSleeve.copyFrom(model.rightArm);
        model.leftSleeve.copyFrom(model.leftArm);
        model.rightPants.copyFrom(model.rightLeg);
        model.leftPants.copyFrom(model.leftLeg);
    }
}
