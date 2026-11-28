package com.faceless.client;

import com.faceless.Faceless;
import com.faceless.entity.RemainsEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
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
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * A piece of someone he tore apart, in their own skin. While he holds them they struggle, then
 * spasm; the blood spreads out from the cut only as it opens; what still joins the pieces stretches
 * and snaps (flesh, or the spine being drawn out). Once dropped, they go limp and fall.
 */
public class RemainsRenderer extends EntityRenderer<RemainsEntity> {
    private static final ResourceLocation STUMP = Faceless.id("textures/entity/gore_stump.png");
    private static final ResourceLocation SPINE = Faceless.id("textures/entity/spine.png");
    private static final ResourceLocation SINEW = Faceless.id("textures/entity/sinew.png");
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

    /** The blood soaked into them so far: spreading out from the cut in three stages (none at first). */
    private static ResourceLocation blood(RemainsEntity e) {
        float b = e.blood();
        int stage = b < 0.08f ? 0 : b < 0.4f ? 1 : b < 0.8f ? 2 : 3;
        return stage == 0 ? null : Faceless.id("textures/entity/gore/" + e.part().cut() + "_" + stage + ".png");
    }

    @Override
    public void render(RemainsEntity entity, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        PlayerSkin skin = skin(entity.owner());
        boolean slimSkin = skin.model() == PlayerSkin.Model.SLIM;
        PlayerModel<LivingEntity> model = slimSkin ? slim : wide;
        model.young = false; // body models start out as babies (half size) unless told otherwise
        model.riding = false;
        model.crouching = false;
        RemainsEntity.Part part = entity.part();
        ResourceLocation blood = blood(entity);

        if (entity.isHeld()) joins(entity, part, partial, pose, buffers, light);

        pose.pushPose();
        RemainsPose.apply(pose, entity, partial);
        switch (part) {
            case TOP, BOTTOM -> {
                boolean top = part == RemainsEntity.Part.TOP;
                show(model, top, top, top, !top);
                animate(model, entity, partial);
                draw(model, skin, blood, pose, buffers, light, -4, 4, -2.1f, 2.1f, 12);
            }
            case BODY -> {
                show(model, false, true, true, true);
                animate(model, entity, partial);
                draw(model, skin, blood, pose, buffers, light, -4, 4, -2.1f, 2.1f, 0);
            }
            case HEAD -> {
                show(model, true, false, false, false);
                model.head.resetPose();
                model.hat.copyFrom(model.head);
                if (!entity.isHeld()) {
                    // The spine, still hanging from it (model space: down is +y).
                    vertebrae(buffers.getBuffer(RenderType.entityCutoutNoCull(SPINE)), pose, List.of(
                            new Vec3(0, 0, 0.06), new Vec3(0.03, 0.22, 0.09), new Vec3(-0.02, 0.45, 0.12),
                            new Vec3(0.04, 0.68, 0.10), new Vec3(0.0, 0.86, 0.06)), light);
                }
                draw(model, skin, blood, pose, buffers, light, -4, 4, -4, 4, 0);
            }
            case LEFT, RIGHT -> {
                int side = RemainsPose.splitSide(entity);
                SkinBoxes.half(pose.last(), buffers.getBuffer(RenderType.entityTranslucent(skin.texture())), null, slimSkin, side, light, true);
                if (blood != null) {
                    // on the outer layer too (hat, jacket, sleeves, trousers), or the skin's own outer layer hides it
                    SkinBoxes.half(pose.last(), buffers.getBuffer(RenderType.entityTranslucent(blood)), null, slimSkin, side, light, true);
                }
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
    private static void draw(PlayerModel<LivingEntity> model, PlayerSkin skin, ResourceLocation blood, PoseStack pose,
                             MultiBufferSource buffers, int light, float x0, float x1, float z0, float z1, float cutY) {
        // (translucent, the way players themselves are drawn)
        model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucent(skin.texture())), light, OverlayTexture.NO_OVERLAY, -1);
        if (blood != null) model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucent(blood)), light, OverlayTexture.NO_OVERLAY, -1);
        VertexConsumer v = buffers.getBuffer(RenderType.entityCutoutNoCull(STUMP));
        quad(v, pose, pose.last().pose(), x0 / 16f, x1 / 16f, z0 / 16f, z1 / 16f, cutY / 16f, light);
    }

    // ================================================================ alive, then not

    /**
     * Held: fighting him (arms clawing, legs kicking, head thrashing) until the tearing takes hold;
     * then only spasms. Dropped: easing into a limp, dead sprawl.
     */
    private static void animate(PlayerModel<LivingEntity> model, RemainsEntity e, float partial) {
        float t = e.tickCount + partial;
        float dead = Mth.clamp(e.sinceRelease(partial) / 10f, 0f, 1f);
        float fight = e.isHeld() ? Mth.clamp(1f - e.blood() * 2.4f, 0f, 1f) : 0f;
        float spasm = e.isHeld() ? (1f - fight) : 0f;
        float jerk = spasm * (float) Math.pow(Math.max(0f, Mth.sin(t * 0.9f)), 6); // a sudden twitch now and then

        float headX = -0.3f * fight + 0.25f * jerk;
        float headY = 0.55f * fight * Mth.sin(t * 0.47f);
        float headZ = 0.12f * spasm * Mth.sin(t * 1.3f);
        float rArmX = -0.5f - 1.0f * fight * (0.5f + 0.5f * Mth.sin(t * 0.8f)) + 0.35f * jerk;
        float lArmX = -0.5f - 1.0f * fight * (0.5f + 0.5f * Mth.sin(t * 0.8f + 2.3f)) + 0.35f * jerk;
        float rArmZ = 0.2f + 0.5f * fight * (0.5f + 0.5f * Mth.sin(t * 0.63f + 1f)) + 0.15f * spasm;
        float lArmZ = -(0.2f + 0.5f * fight * (0.5f + 0.5f * Mth.sin(t * 0.63f + 3f)) + 0.15f * spasm);
        float rLegX = 0.65f * fight * Mth.sin(t * 0.95f) + 0.2f * jerk;
        float lLegX = -0.65f * fight * Mth.sin(t * 0.95f) - 0.15f * jerk;

        // dead sprawl
        float dHeadX = 0.5f, dHeadY = (e.getId() % 5 - 2) * 0.25f;
        model.head.xRot = Mth.lerp(dead, headX, dHeadX);
        model.head.yRot = Mth.lerp(dead, headY, dHeadY);
        model.head.zRot = Mth.lerp(dead, headZ, 0f);
        model.body.xRot = model.body.yRot = model.body.zRot = 0;
        model.rightArm.xRot = Mth.lerp(dead, rArmX, -0.3f);
        model.rightArm.zRot = Mth.lerp(dead, rArmZ, 0.9f);
        model.leftArm.xRot = Mth.lerp(dead, lArmX, 0.2f);
        model.leftArm.zRot = Mth.lerp(dead, lArmZ, -0.6f);
        model.rightArm.yRot = model.leftArm.yRot = 0;
        model.rightLeg.xRot = Mth.lerp(dead, rLegX, 0.15f);
        model.leftLeg.xRot = Mth.lerp(dead, lLegX, -0.1f);
        model.rightLeg.zRot = Mth.lerp(dead, 0.04f, 0.12f);
        model.leftLeg.zRot = Mth.lerp(dead, -0.04f, -0.18f);
        model.rightLeg.yRot = model.leftLeg.yRot = 0;
        model.hat.copyFrom(model.head);
        model.jacket.copyFrom(model.body);
        model.rightSleeve.copyFrom(model.rightArm);
        model.leftSleeve.copyFrom(model.leftArm);
        model.rightPants.copyFrom(model.rightLeg);
        model.leftPants.copyFrom(model.leftLeg);
    }

    // ================================================================ what still joins them

    /** Flesh stretching between the pieces while he pulls (or the spine being drawn out), snapping strand by strand. */
    private static void joins(RemainsEntity e, RemainsEntity.Part part, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        RemainsEntity other = e.partner();
        if (other == null) return;
        Vec3 me = e.getPosition(partial);
        Random r = new Random(e.getId() * 31L + 7);
        List<Vec3[]> strands = new ArrayList<>();
        List<Double> breaks = new ArrayList<>();
        List<Float> widths = new ArrayList<>(); // drawn up front: the same strand keeps the same thickness whichever others have snapped
        switch (part) {
            case TOP -> { // across the waist
                for (int k = 0; k < 11; k++) {
                    float px = (r.nextFloat() - 0.5f) * 7.6f, pz = (r.nextFloat() - 0.5f) * 3.6f;
                    strands.add(new Vec3[] {RemainsPose.point(e, partial, px, 12, pz), RemainsPose.point(other, partial, px, 12, pz)});
                    breaks.add(0.15 + r.nextDouble() * 0.85);
                    widths.add(0.6f + r.nextFloat() * 0.8f);
                }
            }
            case LEFT -> { // all along the split, from the crotch up; the gap opens from below, so they snap from below
                for (int k = 0; k < 22; k++) {
                    float py = -7.5f + r.nextFloat() * 21f;
                    float pz = (r.nextFloat() - 0.5f) * (py < 0 ? 7f : 3.6f);
                    strands.add(new Vec3[] {RemainsPose.point(e, partial, 0, py, pz), RemainsPose.point(other, partial, 0, py, pz)});
                    breaks.add(0.12 + r.nextDouble() * 0.4);
                    widths.add(0.6f + r.nextFloat() * 0.8f);
                }
            }
            case HEAD -> { // the neck, and the spine being pulled up out of the body
                Vec3 top = RemainsPose.point(e, partial, 0, 0, 1.0f), base = RemainsPose.point(other, partial, 0, 0, 1.0f);
                Vec3 along = base.subtract(top);
                double len = along.length();
                Vec3 sideways = Vec3.directionFromRotation(0f, e.getYRot() + 90f);
                List<Vec3> spine = new ArrayList<>();
                for (int i = 0; i <= 8; i++) {
                    double s = i / 8.0;
                    spine.add(top.add(along.scale(s)).add(sideways.scale(Math.sin(s * Math.PI) * 0.05 * Math.min(1, len))).subtract(me));
                }
                vertebrae(buffers.getBuffer(RenderType.entityCutoutNoCull(SPINE)), pose, spine, light);
                for (int k = 0; k < 9; k++) {
                    float px = (r.nextFloat() - 0.5f) * 7f, pz = (r.nextFloat() - 0.5f) * 3.6f;
                    strands.add(new Vec3[] {RemainsPose.point(e, partial, px, 0, pz), RemainsPose.point(other, partial, px, 0, pz)});
                    breaks.add(0.1 + r.nextDouble() * 0.6);
                    widths.add(0.6f + r.nextFloat() * 0.8f);
                }
            }
            default -> {
                return;
            }
        }
        VertexConsumer v = buffers.getBuffer(RenderType.entityCutoutNoCull(SINEW));
        for (int k = 0; k < strands.size(); k++) {
            Vec3 a = strands.get(k)[0].subtract(me), b = strands.get(k)[1].subtract(me);
            double gap = a.distanceTo(b), breaksAt = breaks.get(k);
            if (gap < 0.03 || gap > breaksAt) continue;
            float width = (float) (0.055 * (1 - gap / breaksAt) + 0.012) * widths.get(k);
            Vec3 mid = a.add(b).scale(0.5).add(0, -0.03 - 0.08 * gap, 0); // sagging under their own weight
            Tubes.path(v, pose.last(), List.of(a, mid, b), width * 1.4f, width * 1.1f, light);
        }
    }

    /** A spine: bone, bulging at every vertebra. */
    private static void vertebrae(VertexConsumer v, PoseStack pose, List<Vec3> path, int light) {
        int k = 0;
        for (int i = 0; i + 1 < path.size(); i++) {
            Vec3 a = path.get(i), b = path.get(i + 1);
            int steps = Math.max(1, (int) Math.ceil(a.distanceTo(b) / 0.07));
            for (int s = 0; s < steps; s++, k++) {
                Vec3 p0 = a.lerp(b, s / (double) steps), p1 = a.lerp(b, (s + 1) / (double) steps);
                float w = k % 2 == 0 ? 0.105f : 0.07f;
                Tubes.segment(v, pose.last(), p0, p1, w, w, 0f, 1f, light);
            }
        }
    }

    private static void quad(VertexConsumer v, PoseStack pose, Matrix4f m, float x0, float x1, float z0, float z1, float y, int light) {
        var n = pose.last();
        v.addVertex(m, x0, y, z0).setColor(-1).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(n, 0, 1, 0);
        v.addVertex(m, x0, y, z1).setColor(-1).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(n, 0, 1, 0);
        v.addVertex(m, x1, y, z1).setColor(-1).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(n, 0, 1, 0);
        v.addVertex(m, x1, y, z0).setColor(-1).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(n, 0, 1, 0);
    }
}
