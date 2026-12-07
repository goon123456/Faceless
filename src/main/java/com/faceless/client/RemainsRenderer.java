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
    private static final float[] BLOOD_AT = {0f, 0.08f, 0.4f, 0.8f};

    private static int bloodStage(float b) {
        return b < BLOOD_AT[1] ? 0 : b < BLOOD_AT[2] ? 1 : b < BLOOD_AT[3] ? 2 : 3;
    }

    private static ResourceLocation blood(RemainsEntity e, int stage) {
        return stage <= 0 || stage > 3 ? null : Faceless.id("textures/entity/gore/" + e.part().cut() + "_" + stage + ".png");
    }

    /** The next stage, coming through over the one that's there (so it soaks in, and never jumps): how far it's come, as a tint. */
    private static int bloodComing(float b) {
        int stage = bloodStage(b);
        if (stage >= 3) return 0;
        float through = Ease.smooth(Mth.clamp((b - BLOOD_AT[stage]) / (BLOOD_AT[stage + 1] - BLOOD_AT[stage]), 0f, 1f));
        return (Math.round(255f * through) << 24) | 0xFFFFFF;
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
        int stage = bloodStage(entity.blood()), comingTint = bloodComing(entity.blood());
        ResourceLocation blood = blood(entity, stage), coming = comingTint >>> 24 < 4 ? null : blood(entity, stage + 1);

        if (entity.isHeld()) joins(entity, part, partial, pose, buffers, light);

        pose.pushPose();
        RemainsPose.apply(pose, entity, partial);
        switch (part) {
            case TOP, BOTTOM -> {
                boolean top = part == RemainsEntity.Part.TOP;
                show(model, top, top, top, !top);
                animate(model, entity, partial);
                draw(model, skin, blood, coming, comingTint, pose, buffers, light, -4, 4, -2.1f, 2.1f, 12);
            }
            case BODY -> {
                show(model, false, true, true, true);
                animate(model, entity, partial);
                draw(model, skin, blood, coming, comingTint, pose, buffers, light, -4, 4, -2.1f, 2.1f, 0);
            }
            case HEAD -> {
                show(model, true, false, false, false);
                model.head.resetPose();
                if (entity.isHeld()) {
                    // In his hands: it can't turn far, but it tries, until there's nothing left in it.
                    Life l = life(entity, partial);
                    float t = entity.tickCount + partial;
                    int seed = entity.getId() * 7 + 3;
                    model.head.yRot = 0.13f * l.fight * l.fits * Ease.noise(t * 1.1f, seed + 1) + 0.04f * l.rigid * Ease.shake(t * 1.5f, seed + 3);
                    model.head.zRot = 0.08f * l.fight * Ease.noise(t * 0.9f, seed + 4) + 0.05f * l.jerk;
                    model.head.xRot = -0.1f * l.rigid;
                }
                model.hat.copyFrom(model.head);
                if (!entity.isHeld()) {
                    // The spine, still hanging from it (model space: down is +y), swinging from being let go and from landing.
                    float d = entity.sinceRelease(partial);
                    float swing = 0.45f * Ease.ring(d, 0.07f, 0.06f) + 0.25f * Ease.ring(entity.sinceLanding(partial), 0.11f, 0.14f);
                    List<Vec3> spine = new ArrayList<>();
                    double[][] at = {{0, 0, 0.06}, {0.03, 0.22, 0.09}, {-0.02, 0.45, 0.12}, {0.04, 0.68, 0.10}, {0.0, 0.86, 0.06}};
                    for (double[] q : at) spine.add(new Vec3(q[0] + swing * q[1] * q[1], q[1], q[2] + 0.5 * swing * q[1] * q[1]));
                    vertebrae(buffers.getBuffer(RenderType.entityCutoutNoCull(SPINE)), pose, spine, light);
                }
                draw(model, skin, blood, coming, comingTint, pose, buffers, light, -4, 4, -4, 4, 0);
            }
            case LEFT, RIGHT -> {
                int side = RemainsPose.splitSide(entity);
                SkinBoxes.Limbs limbs = limbs(entity, partial, side);
                SkinBoxes.half(pose.last(), buffers.getBuffer(RenderType.entityTranslucent(skin.texture())), null, slimSkin, side, light, true, limbs);
                if (blood != null) {
                    // on the outer layer too (hat, jacket, sleeves, trousers), or the skin's own outer layer hides it
                    SkinBoxes.half(pose.last(), buffers.getBuffer(RenderType.entityTranslucent(blood)), null, slimSkin, side, light, true, limbs);
                }
                if (coming != null) {
                    SkinBoxes.tint = comingTint;
                    SkinBoxes.half(pose.last(), buffers.getBuffer(RenderType.entityTranslucent(coming)), null, slimSkin, side, light, true, limbs);
                    SkinBoxes.tint = -1;
                }
                SkinBoxes.half(pose.last(), null, buffers.getBuffer(RenderType.entityCutoutNoCull(STUMP)), slimSkin, side, light, false, limbs);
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
    private static void draw(PlayerModel<LivingEntity> model, PlayerSkin skin, ResourceLocation blood, ResourceLocation coming, int comingTint,
                             PoseStack pose, MultiBufferSource buffers, int light, float x0, float x1, float z0, float z1, float cutY) {
        // (translucent, the way players themselves are drawn)
        model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucent(skin.texture())), light, OverlayTexture.NO_OVERLAY, -1);
        if (blood != null) model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucent(blood)), light, OverlayTexture.NO_OVERLAY, -1);
        if (coming != null) model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucent(coming)), light, OverlayTexture.NO_OVERLAY, comingTint);
        VertexConsumer v = buffers.getBuffer(RenderType.entityCutoutNoCull(STUMP));
        quad(v, pose, pose.last().pose(), x0 / 16f, x1 / 16f, z0 / 16f, z1 / 16f, cutY / 16f, light);
    }

    // ================================================================ alive, then not

    /**
     * How there is in them this frame. Held: they fight him, in fits (weaker as the blood goes); every time he hauls
     * they go rigid; with nothing left they hang, and twitch. Dropped: everything flops to where it will lie, past it
     * and back, and twitches once or twice more.
     */
    private record Life(float fight, float rigid, float limp, float fits, float jerk, float flop, float twitch) {}

    private static Life life(RemainsEntity e, float partial) {
        float t = e.tickCount + partial;
        int seed = e.getId() * 7 + 3;
        if (!e.isHeld()) {
            float d = e.sinceRelease(partial);
            return new Life(0f, 0f, 1f, 0f, 0f, Ease.spring(d, 0.055f, 0.17f),
                    0.3f * Ease.hump(d, 15f, 17f, 21f) + 0.16f * Ease.hump(d, 31f, 32.5f, 36f));
        }
        float left = Mth.clamp(1f - e.blood() * 1.7f, 0f, 1f);                       // how much fight is left in them
        float fits = Ease.smooth(Ease.span(Ease.noise(t * 0.12f, seed), -0.35f, 0.25f)); // it comes and goes
        float startle = Ease.outBack(Mth.clamp(t / 5f, 0f, 1f), 0.25f);               // (taken hold of: not all at once)
        float rigid = e.strain(partial);
        float limp = (1f - left) * (1f - rigid);
        float n = Math.max(0f, Ease.noise(t * 0.8f, seed + 9));
        return new Life(Math.max(0f, 1f - rigid - limp) * startle, rigid, limp, 0.3f + 0.7f * fits, (1f - left) * n * n * n * 1.6f, 0f, 0f);
    }

    /** One joint: what fighting, going rigid and hanging limp each want of it, by how much of each there is; then where it lies. */
    private static float joint(Life l, float fight, float rigid, float limp, float lying) {
        return Mth.lerp(l.flop, l.fight * fight + l.rigid * rigid + l.limp * limp, lying);
    }

    private static void animate(PlayerModel<LivingEntity> model, RemainsEntity e, float partial) {
        float t = e.tickCount + partial;
        int seed = e.getId() * 7 + 3;
        Life l = life(e, partial);
        float buzz = Ease.shake(t * 1.5f, seed + 3);
        // the head: thrown about; back and locked when he hauls; dropped forward when there's nothing left
        model.head.xRot = joint(l, -0.35f * (0.5f + 0.5f * Ease.noise(t * 0.4f, seed + 10)), -0.6f, 0.45f, 0.5f) + 0.3f * l.jerk;
        model.head.yRot = joint(l, l.fits * (0.7f * Ease.noise(t * 0.5f, seed + 1) + 0.2f * Ease.noise(t * 1.6f, seed + 2)), 0.12f * buzz,
                0.15f * Ease.hash(1, seed), 0.5f * Ease.hash(2, seed));
        model.head.zRot = joint(l, 0.3f * Ease.noise(t * 0.45f, seed + 4), 0.08f * Ease.shake(t * 1.5f, seed + 5), 0.2f * Ease.hash(3, seed),
                0.2f * Ease.hash(4, seed));
        model.body.xRot = model.body.yRot = model.body.zRot = 0;
        // the arms: clawing up at what has them; flung out stiff; hanging
        float rUp = l.fits * (0.5f + 0.5f * Ease.noise(t * 0.7f, seed + 6)), lUp = l.fits * (0.5f + 0.5f * Ease.noise(t * 0.7f, seed + 7));
        model.rightArm.xRot = joint(l, -1.2f - 1.4f * rUp, -0.35f + 0.1f * buzz, 0.08f, -0.3f + 0.6f * Ease.hash(5, seed)) + 0.45f * l.jerk - l.twitch;
        model.leftArm.xRot = joint(l, -1.2f - 1.4f * lUp, -0.35f - 0.1f * buzz, 0.08f, 0.2f + 0.6f * Ease.hash(6, seed)) + 0.35f * l.jerk;
        model.rightArm.zRot = joint(l, 0.25f + 0.5f * (0.5f + 0.5f * Ease.noise(t * 0.6f, seed + 11)), 0.95f + 0.08f * buzz, 0.1f,
                0.9f + 0.4f * Ease.hash(7, seed));
        model.leftArm.zRot = -joint(l, 0.25f + 0.5f * (0.5f + 0.5f * Ease.noise(t * 0.6f, seed + 12)), 0.95f - 0.08f * buzz, 0.1f,
                0.6f + 0.4f * Ease.hash(8, seed));
        model.rightArm.yRot = model.leftArm.yRot = 0;
        // the legs: kicking; locked straight and shaking; hanging
        model.rightLeg.xRot = joint(l, 0.95f * l.fits * Ease.noise(t * 0.85f, seed + 13), 0.12f + 0.06f * buzz, 0.05f, 0.15f + 0.3f * Ease.hash(9, seed))
                + 0.25f * l.jerk;
        model.leftLeg.xRot = joint(l, 0.95f * l.fits * Ease.noise(t * 0.85f, seed + 14), 0.1f - 0.06f * buzz, 0.03f, -0.1f + 0.3f * Ease.hash(10, seed))
                - 0.2f * l.jerk + 0.6f * l.twitch;
        model.rightLeg.zRot = joint(l, 0.06f, 0.1f, 0.04f, 0.12f + 0.1f * Ease.hash(11, seed));
        model.leftLeg.zRot = -joint(l, 0.06f, 0.1f, 0.04f, 0.18f + 0.1f * Ease.hash(12, seed));
        model.rightLeg.yRot = model.leftLeg.yRot = 0;
        model.hat.copyFrom(model.head);
        model.jacket.copyFrom(model.body);
        model.rightSleeve.copyFrom(model.rightArm);
        model.leftSleeve.copyFrom(model.leftArm);
        model.rightPants.copyFrom(model.rightLeg);
        model.leftPants.copyFrom(model.leftLeg);
    }

    /** The same for one half of someone split down the middle: its one arm, its one leg (the legs go first, so they kick hardest). */
    private static SkinBoxes.Limbs limbs(RemainsEntity e, float partial, int side) {
        float t = e.tickCount + partial;
        int seed = e.getId() * 7 + 3;
        Life l = life(e, partial);
        float buzz = Ease.shake(t * 1.5f, seed + 3), out = -side; // (a ModelPart's zRot: positive swings a right arm out)
        float up = l.fits * (0.5f + 0.5f * Ease.noise(t * 0.7f, seed + 6));
        float armX = joint(l, -1.1f - 1.3f * up, -0.3f + 0.1f * buzz, 0.08f, -0.3f + 0.6f * Ease.hash(5, seed)) + 0.4f * l.jerk - l.twitch;
        float armZ = out * joint(l, 0.3f + 0.4f * (0.5f + 0.5f * Ease.noise(t * 0.6f, seed + 11)), 0.9f + 0.08f * buzz, 0.1f, 0.8f + 0.3f * Ease.hash(7, seed));
        float legX = joint(l, 1.0f * l.fits * Ease.noise(t * 0.9f, seed + 13), 0.1f + 0.07f * buzz, 0.05f, 0.1f + 0.3f * Ease.hash(9, seed)) + 0.3f * l.jerk;
        float legZ = out * joint(l, 0.05f, 0.12f, 0.03f, 0.15f);
        return new SkinBoxes.Limbs(armX, armZ, legX, legZ);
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
        float t = e.tickCount + partial, strain = e.strain(partial);
        for (int k = 0; k < strands.size(); k++) {
            Vec3 a = strands.get(k)[0].subtract(me), b = strands.get(k)[1].subtract(me);
            double gap = a.distanceTo(b), breaksAt = breaks.get(k);
            if (gap < 0.03) continue;
            if (gap > breaksAt) {
                // Just gone: its two ends left hanging, shrivelling back.
                double over = (gap - breaksAt) / 0.16;
                if (over >= 1) continue;
                double len = (1 - over) * 0.45 * breaksAt;
                float width = 0.022f * widths.get(k);
                Vec3 along = b.subtract(a).normalize();
                Tubes.path(v, pose.last(), List.of(a, a.add(along.scale(len * 0.6)).add(0, -len * 0.4, 0), a.add(along.scale(len * 0.75)).add(0, -len, 0)),
                        width * 1.4f, width * 0.5f, light);
                Tubes.path(v, pose.last(), List.of(b, b.add(along.scale(-len * 0.6)).add(0, -len * 0.4, 0), b.add(along.scale(-len * 0.75)).add(0, -len, 0)),
                        width * 1.4f, width * 0.5f, light);
                continue;
            }
            float left = (float) (1 - gap / breaksAt);
            float width = (0.055f * left + 0.012f) * widths.get(k);
            float neck = width * (0.3f + 0.7f * left); // drawn thin in the middle, thinner the nearer it is to going
            double sag = -0.03 - 0.08 * gap;           // under its own weight
            double quiver = 0.012 * strain * Ease.noise(t * 1.3f, k * 5 + e.getId());
            Vec3 mid = a.add(b).scale(0.5).add(quiver, sag, -quiver);
            Tubes.path(v, pose.last(), List.of(a, a.lerp(mid, 0.5).add(0, sag * 0.35, 0), mid), width * 1.4f, neck, light);
            Tubes.path(v, pose.last(), List.of(b, b.lerp(mid, 0.5).add(0, sag * 0.35, 0), mid), width * 1.1f, neck, light);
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
