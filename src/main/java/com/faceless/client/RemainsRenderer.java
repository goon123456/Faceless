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

    private static final ResourceLocation SPINE = Faceless.id("textures/entity/spine.png");

    @Override
    public void render(RemainsEntity entity, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        PlayerSkin skin = skin(entity.owner());
        boolean slimSkin = skin.model() == PlayerSkin.Model.SLIM;
        PlayerModel<LivingEntity> model = slimSkin ? slim : wide;
        RemainsEntity.Part part = entity.part();
        model.young = false; // body models start out as babies (half size) unless told otherwise
        model.riding = false;
        model.crouching = false;

        // Held up in his tendrils: bent as he pulls. Let go: it falls the rest of the way.
        float fall, tilt;
        if (entity.isHeld()) {
            fall = 0f;
            tilt = Mth.lerp(partial, entity.tiltO, entity.tiltNow);
        } else {
            int from = Math.max(0, entity.releasedAt);
            fall = Mth.clamp((entity.tickCount - from + partial) / 8f, 0f, 1f);
            tilt = Mth.lerp(fall * fall, entity.releasedTilt, part.fallTo);
        }
        if (entity.isHeld()) joins(entity, part, partial, pose, buffers, light);

        pose.pushPose();
        // Facing the way they faced; bends are negated to match, so every movement keeps its direction in the world.
        pose.mulPose(Axis.YP.rotationDegrees(-entity.getYRot()));
        switch (part) {
            case TOP, BOTTOM -> {
                boolean top = part == RemainsEntity.Part.TOP;
                show(model, top, top, top, !top);
                resetPose(model, entity, top);
                pose.translate(0, 0.13 * fall, 0);
                pose.mulPose(Axis.XP.rotationDegrees(-tilt));
                pose.translate(0, -0.75, 0); // pivot at the waist, where it tore
                modelAndCut(model, skin, pose, buffers, light, -4, 4, -2.1f, 2.1f, 12);
            }
            case BODY -> {
                show(model, false, true, true, true);
                resetPose(model, entity, true);
                pose.translate(0, 0.13 * fall, 0);
                pose.mulPose(Axis.XP.rotationDegrees(-tilt)); // pivot at the feet: it folds over
                modelAndCut(model, skin, pose, buffers, light, -4, 4, -2.1f, 2.1f, 0);
            }
            case HEAD -> {
                show(model, true, false, false, false);
                resetPose(model, entity, false);
                model.head.xRot = model.head.yRot = model.head.zRot = 0;
                model.hat.copyFrom(model.head);
                pose.translate(0, 0.25 * fall, 0);
                pose.mulPose(Axis.XP.rotationDegrees(-tilt));
                if (!entity.isHeld()) {
                    // The spine, still hanging from it.
                    vertebrae(buffers.getBuffer(RenderType.entityCutoutNoCull(SPINE)), pose, java.util.List.of(
                            new net.minecraft.world.phys.Vec3(0, 0, 0), new net.minecraft.world.phys.Vec3(0.03, -0.22, 0.03),
                            new net.minecraft.world.phys.Vec3(-0.02, -0.45, 0.06), new net.minecraft.world.phys.Vec3(0.04, -0.68, 0.04),
                            new net.minecraft.world.phys.Vec3(0.0, -0.86, 0.0)), light);
                }
                pose.translate(0, -1.5, 0); // pivot at the neck
                modelAndCut(model, skin, pose, buffers, light, -4, 4, -4, 4, 0);
            }
            case LEFT, RIGHT -> {
                int side = part == RemainsEntity.Part.LEFT ? 1 : -1;
                pose.translate(0, 0.25 * fall, 0);
                pose.mulPose(Axis.ZP.rotationDegrees(-tilt)); // pivot at the feet: peeling away, then lying on its side
                pose.scale(-1f, -1f, 1f);
                pose.translate(0, -1.501, 0);
                SkinBoxes.half(pose.last(), buffers.getBuffer(RenderType.entityTranslucent(skin.texture())), null, slimSkin, side, light, true);
                SkinBoxes.half(pose.last(), buffers.getBuffer(RenderType.entityTranslucent(OVERLAY)), null, slimSkin, side, light, false);
                SkinBoxes.half(pose.last(), null, buffers.getBuffer(RenderType.entityCutoutNoCull(STUMP)), slimSkin, side, light, false);
            }
        }
        pose.popPose();
        super.render(entity, yaw, partial, pose, buffers, light);
    }

    private static void show(PlayerModel<LivingEntity> model, boolean head, boolean body, boolean arms, boolean legs) {
        model.setAllVisible(true);
        model.head.visible = model.hat.visible = head;
        model.body.visible = model.jacket.visible = body;
        model.leftArm.visible = model.rightArm.visible = model.leftSleeve.visible = model.rightSleeve.visible = arms;
        model.leftLeg.visible = model.rightLeg.visible = model.leftPants.visible = model.rightPants.visible = legs;
    }

    /** The model in their skin, the blood over it, and the raw cut at model height {@code cutY} (pixels). */
    private static void modelAndCut(PlayerModel<LivingEntity> model, PlayerSkin skin, PoseStack pose, MultiBufferSource buffers, int light,
                                    float x0, float x1, float z0, float z1, float cutY) {
        pose.scale(-1f, -1f, 1f);
        pose.translate(0, -1.501, 0);
        // (translucent: a cutout pass with the same skin as a player in view didn't draw at all)
        model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucent(skin.texture())), light, OverlayTexture.NO_OVERLAY, -1);
        model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucent(OVERLAY)), light, OverlayTexture.NO_OVERLAY, -1);
        VertexConsumer v = buffers.getBuffer(RenderType.entityCutoutNoCull(STUMP));
        quad(v, pose, pose.last().pose(), x0 / 16f, x1 / 16f, z0 / 16f, z1 / 16f, cutY / 16f, light);
    }

    /** A spine: bone, bulging at every vertebra. */
    private static void vertebrae(VertexConsumer v, PoseStack pose, java.util.List<net.minecraft.world.phys.Vec3> path, int light) {
        int k = 0;
        for (int i = 0; i + 1 < path.size(); i++) {
            net.minecraft.world.phys.Vec3 a = path.get(i), b = path.get(i + 1);
            int steps = Math.max(1, (int) Math.ceil(a.distanceTo(b) / 0.07));
            for (int s = 0; s < steps; s++, k++) {
                net.minecraft.world.phys.Vec3 p0 = a.lerp(b, s / (double) steps), p1 = a.lerp(b, (s + 1) / (double) steps);
                float w = k % 2 == 0 ? 0.105f : 0.07f;
                Tubes.segment(v, pose.last(), p0, p1, w, w, 0f, 1f, light);
            }
        }
    }

    /** What still joins the two pieces while he pulls: flesh stretching between them, or the spine coming out. */
    private static void joins(RemainsEntity entity, RemainsEntity.Part part, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        RemainsEntity other = entity.partner();
        if (other == null) return;
        net.minecraft.world.phys.Vec3 me = entity.getPosition(partial);
        net.minecraft.world.phys.Vec3 fwd = net.minecraft.world.phys.Vec3.directionFromRotation(0f, entity.getYRot());
        net.minecraft.world.phys.Vec3 right = new net.minecraft.world.phys.Vec3(-fwd.z, 0, fwd.x);
        java.util.Random r = new java.util.Random(entity.getId());
        if (part == RemainsEntity.Part.HEAD) {
            // The spine, pulled up out of the body after the head.
            net.minecraft.world.phys.Vec3 neck = other.getPosition(partial).add(0, 1.5, 0).subtract(me);
            double len = neck.length();
            java.util.List<net.minecraft.world.phys.Vec3> path = new java.util.ArrayList<>();
            for (int i = 0; i <= 6; i++) {
                double t = i / 6.0;
                path.add(neck.scale(t).add(right.scale(Math.sin(t * Math.PI) * 0.06 * Math.min(1, len))));
            }
            vertebrae(buffers.getBuffer(RenderType.entityCutoutNoCull(SPINE)), pose, path, light);
            strands(buffers, pose, r, net.minecraft.world.phys.Vec3.ZERO, neck, right.scale(0.18), fwd.scale(0.12), len, 5, light);
            return;
        }
        net.minecraft.world.phys.Vec3 to = other.getPosition(partial).subtract(me);
        if (part == RemainsEntity.Part.TOP) {
            strands(buffers, pose, r, net.minecraft.world.phys.Vec3.ZERO, to, right.scale(0.42), fwd.scale(0.18), to.length(), 9, light);
        } else if (part == RemainsEntity.Part.LEFT) {
            // Down the whole length of the split: from the crotch to the top of the head.
            VertexConsumer v = buffers.getBuffer(RenderType.entityCutoutNoCull(SINEW));
            double gap = to.length();
            for (int k = 0; k < 14; k++) {
                double breaksAt = 0.3 + r.nextDouble() * 1.0;
                if (gap > breaksAt) continue;
                double h = 0.8 + r.nextDouble() * 1.2;
                net.minecraft.world.phys.Vec3 off = fwd.scale((r.nextDouble() - 0.5) * (h > 1.5 ? 0.45 : 0.22)).add(0, h, 0);
                float width = (float) (0.06 * (1 - gap / breaksAt) + 0.012) * (0.6f + r.nextFloat() * 0.8f);
                net.minecraft.world.phys.Vec3 a = off, b = to.add(off);
                net.minecraft.world.phys.Vec3 mid = a.add(b).scale(0.5).add(0, -0.04 - r.nextDouble() * 0.06, 0);
                Tubes.path(v, pose.last(), java.util.List.of(a, mid, b), width * 1.4f, width * 1.4f, light);
            }
        }
    }

    /** Strands of flesh from around {@code from} to around {@code to}, each snapping at its own point. */
    private static void strands(MultiBufferSource buffers, PoseStack pose, java.util.Random r, net.minecraft.world.phys.Vec3 from,
                                net.minecraft.world.phys.Vec3 to, net.minecraft.world.phys.Vec3 across, net.minecraft.world.phys.Vec3 depth,
                                double gap, int count, int light) {
        if (gap < 0.04) return;
        VertexConsumer v = buffers.getBuffer(RenderType.entityCutoutNoCull(SINEW));
        for (int k = 0; k < count; k++) {
            double breaksAt = 0.3 + r.nextDouble() * 1.1;
            if (gap > breaksAt) continue;
            net.minecraft.world.phys.Vec3 off = across.scale(r.nextDouble() - 0.5).add(depth.scale(r.nextDouble() - 0.5));
            float width = (float) (0.06 * (1 - gap / breaksAt) + 0.012) * (0.6f + r.nextFloat() * 0.8f);
            net.minecraft.world.phys.Vec3 a = from.add(off), b = to.add(off.scale(0.9));
            net.minecraft.world.phys.Vec3 mid = a.add(b).scale(0.5).add(across.normalize().scale((r.nextDouble() - 0.5) * 0.08));
            Tubes.path(v, pose.last(), java.util.List.of(a, mid, b), width * 1.4f, width * 1.4f, light);
        }
    }

    private static final ResourceLocation SINEW = Faceless.id("textures/entity/sinew.png");

    private static void quad(VertexConsumer v, PoseStack pose, Matrix4f m, float x0, float x1, float z0, float z1, float y, int light) {
        var n = pose.last();
        v.addVertex(m, x0, y, z0).setColor(-1).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(n, 0, 1, 0);
        v.addVertex(m, x0, y, z1).setColor(-1).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(n, 0, 1, 0);
        v.addVertex(m, x1, y, z1).setColor(-1).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(n, 0, 1, 0);
        v.addVertex(m, x1, y, z0).setColor(-1).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(n, 0, 1, 0);
    }

    /** Held: hanging, arms down and swaying a little. Dropped: easing into a dead pose, arms limp and splayed. */
    private static void resetPose(PlayerModel<LivingEntity> model, RemainsEntity entity, boolean top) {
        float dead = entity.isHeld() ? 0f : Mth.clamp((entity.tickCount - Math.max(0, entity.releasedAt)) / 10f, 0f, 1f);
        deadPose(model, entity, top);
        float sway = (float) Math.sin(entity.tickCount * 0.35f) * 0.12f;
        model.head.xRot *= dead;
        model.head.yRot *= dead;
        model.rightArm.xRot = Mth.lerp(dead, sway, model.rightArm.xRot);
        model.rightArm.zRot = Mth.lerp(dead, 0.08f, model.rightArm.zRot);
        model.leftArm.xRot = Mth.lerp(dead, -sway, model.leftArm.xRot);
        model.leftArm.zRot = Mth.lerp(dead, -0.08f, model.leftArm.zRot);
        model.rightLeg.xRot = Mth.lerp(dead, -sway * 0.5f, model.rightLeg.xRot);
        model.leftLeg.xRot = Mth.lerp(dead, sway * 0.5f, model.leftLeg.xRot);
        model.rightLeg.zRot *= dead;
        model.leftLeg.zRot *= dead;
        model.hat.copyFrom(model.head);
        model.rightSleeve.copyFrom(model.rightArm);
        model.leftSleeve.copyFrom(model.leftArm);
        model.rightPants.copyFrom(model.rightLeg);
        model.leftPants.copyFrom(model.leftLeg);
    }

    private static void deadPose(PlayerModel<LivingEntity> model, RemainsEntity entity, boolean top) {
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
