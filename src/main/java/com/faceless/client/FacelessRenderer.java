package com.faceless.client;

import com.faceless.Faceless;
import com.faceless.entity.FacelessEntity;
import com.faceless.entity.RemainsEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public class FacelessRenderer extends MobRenderer<FacelessEntity, FacelessModel> {
    private static final ResourceLocation TEXTURE = Faceless.id("textures/entity/faceless.png");
    private static final ResourceLocation TENDRIL = Faceless.id("textures/entity/tendril.png");
    /** His tendrils that do the holding: two from each side, a high one and a low one. */
    private static final int[] HOLDING = {1, 0, 4, 5}; // right high, right low, left high, left low
    private static final int HOLDING_MASK = (1 << 0) | (1 << 1) | (1 << 4) | (1 << 5);

    public FacelessRenderer(EntityRendererProvider.Context context) {
        super(context, new FacelessModel(context.bakeLayer(FacelessModel.LAYER)), 0.35f);
    }

    @Override
    public ResourceLocation getTextureLocation(FacelessEntity entity) {
        return TEXTURE;
    }

    /** Some of him only show up on camera. */
    @Override
    public boolean shouldRender(FacelessEntity entity, net.minecraft.client.renderer.culling.Frustum frustum, double x, double y, double z) {
        return CamcorderView.canSee(entity) && super.shouldRender(entity, frustum, x, y, z);
    }

    @Override
    protected boolean shouldShowName(FacelessEntity entity) {
        return false;
    }

    // ================================================================ holding someone

    /** One tendril's hold: which piece, the centre of the coil (model pixels of that piece) and its radii. */
    private record Coil(RemainsEntity piece, float cx, float cy, float cz, float rx, float rz) {}

    @Override
    public void render(FacelessEntity entity, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        FacelessModel m = getModel();
        m.grip = 0f;
        m.hiddenTendrils = 0;
        RemainsEntity top = entity.heldTopId >= 0 && entity.level().getEntity(entity.heldTopId) instanceof RemainsEntity a ? a : null;
        RemainsEntity bottom = entity.heldBottomId >= 0 && entity.level().getEntity(entity.heldBottomId) instanceof RemainsEntity b ? b : null;
        if (entity.grabbedAt < 0 || top == null || bottom == null) {
            super.render(entity, yaw, partial, pose, buffers, light);
            return;
        }

        float time = entity.tickCount + partial;
        float reach, grip;
        if (entity.letGoAt < 0) {
            reach = Mth.clamp((time - entity.grabbedAt) / 9f, 0f, 1f);        // the tendrils lash out
            grip = smooth(Mth.clamp((time - entity.grabbedAt - 3f) / 10f, 0f, 1f)); // and the hands follow
        } else {
            float since = time - entity.letGoAt;
            reach = 1f - Mth.clamp(since / 8f, 0f, 1f);                     // drawing back from where they fell
            grip = 1f - smooth(Mth.clamp((since - 3f) / 10f, 0f, 1f));       // the hands open a moment later
        }

        Vec3 me = entity.getPosition(partial);
        float bodyYaw = Mth.rotLerp(partial, entity.yBodyRotO, entity.yBodyRot);

        // ---- his hands: on their shoulders from behind, or on either side of their head
        List<Vec3> holds = new ArrayList<>();
        switch (top.part()) {
            case TOP -> {
                holds.add(RemainsPose.point(top, partial, -6.2f, 0.6f, 2.6f));
                holds.add(RemainsPose.point(top, partial, 6.2f, 0.6f, 2.6f));
            }
            case LEFT -> {
                holds.add(RemainsPose.point(top, partial, 6.2f, 0.6f, 2.6f));     // the left half's shoulder
                holds.add(RemainsPose.point(bottom, partial, -6.2f, 0.6f, 2.6f)); // the right half's
            }
            case HEAD -> {
                holds.add(RemainsPose.point(top, partial, -4.7f, -4.5f, 1.0f));
                holds.add(RemainsPose.point(top, partial, 4.7f, -4.5f, 1.0f));
            }
            default -> {
            }
        }
        if (holds.size() == 2 && grip > 0f) {
            Vec3 rightShoulder = me.add(toWorld(bodyYaw, -4.5f, -23.5f, 0f));
            boolean swap = holds.get(1).distanceToSqr(rightShoulder) < holds.get(0).distanceToSqr(rightShoulder);
            for (int s = 0; s < 2; s++) {
                Vec3 target = holds.get(swap ? 1 - s : s);
                m.gripAt[s].set(toModel(bodyYaw, target.subtract(me)));
            }
            m.grip = grip;
        }
        if (reach > 0.02f) m.hiddenTendrils = HOLDING_MASK;

        super.render(entity, yaw, partial, pose, buffers, light);
        if (reach <= 0.02f) return;

        // ---- his tendrils: out of his back, up, over and down onto them, coiling tight
        List<Coil> high = new ArrayList<>(), low = new ArrayList<>();
        switch (top.part()) {
            case TOP -> {
                high.add(new Coil(top, 0, 5, 0, 5.2f, 3.2f));
                high.add(new Coil(top, 0, 5, 0, 5.2f, 3.2f));
                low.add(new Coil(bottom, 0, 16, 0, 5.2f, 3.2f));
                low.add(new Coil(bottom, 0, 16, 0, 5.2f, 3.2f));
            }
            case LEFT -> { // each half: around its side of the chest, and around its leg (the legs are pulled apart first)
                high.add(new Coil(top, 2, 7, 0, 2.9f, 2.9f));
                high.add(new Coil(bottom, -2, 7, 0, 2.9f, 2.9f));
                low.add(new Coil(top, 1.9f, 18, 0, 2.7f, 2.7f));
                low.add(new Coil(bottom, -1.9f, 18, 0, 2.7f, 2.7f));
            }
            case HEAD -> { // the body, held down while his hands take the head
                high.add(new Coil(bottom, 0, 5, 0, 5.2f, 3.2f));
                high.add(new Coil(bottom, 0, 5, 0, 5.2f, 3.2f));
                low.add(new Coil(bottom, 0, 16, 0, 5.2f, 3.2f));
                low.add(new Coil(bottom, 0, 16, 0, 5.2f, 3.2f));
            }
            default -> {
                return;
            }
        }
        Vec3 fwd = Vec3.directionFromRotation(0f, bodyYaw);
        var v = buffers.getBuffer(RenderType.entityCutoutNoCull(TENDRIL));
        for (int pairIndex = 0; pairIndex < 2; pairIndex++) {
            List<Coil> pair = pairIndex == 0 ? high : low;
            int rightSlot = pairIndex, leftSlot = pairIndex + 2; // HOLDING: right high, right low, left high, left low
            Vec3 rightRoot = root(bodyYaw, HOLDING[rightSlot]), leftRoot = root(bodyYaw, HOLDING[leftSlot]);
            Coil a = pair.get(0), b = pair.get(1);
            Vec3 ca = RemainsPose.point(a.piece(), partial, a.cx(), a.cy(), a.cz()).subtract(me);
            Vec3 cb = RemainsPose.point(b.piece(), partial, b.cx(), b.cy(), b.cz()).subtract(me);
            // each tendril takes the coil on its own side (whichever pairing reaches less far)
            boolean straight = ca.distanceTo(rightRoot) + cb.distanceTo(leftRoot) <= cb.distanceTo(rightRoot) + ca.distanceTo(leftRoot);
            for (int k = 0; k < 2; k++) {
                boolean right = k == 0;
                int slot = right ? rightSlot : leftSlot;
                Coil c = right == straight ? a : b;
                List<Vec3> path = path(c, partial, me, right ? rightRoot : leftRoot, fwd, right ? 1 : -1, slot, time);
                int shown = Math.max(2, Math.round(path.size() * reach));
                Tubes.path(v, pose.last(), path.subList(0, shown), 0.115f, 0.115f - 0.065f * shown / path.size(), light);
            }
        }
    }

    private static Vec3 root(float bodyYaw, int tendril) {
        Vector3f px = FacelessModel.tendrilRoot(tendril);
        return toWorld(bodyYaw, px.x, px.y, px.z);
    }

    /** One tendril's whole length: rising off his back, arcing over, coming down from behind them, then the coil. */
    private static List<Vec3> path(Coil c, float partial, Vec3 me, Vec3 root, Vec3 fwd, int side,
                                   int slot, float time) {
        List<Vec3> coil = new ArrayList<>();
        int turns = 20;
        double start = Math.PI / 2; // starting at their back, the side facing him
        float hSpan = 4f;
        for (int k = 0; k <= turns; k++) {
            double ang = start + side * (k / (double) turns) * Math.PI * 2 * 1.3;
            float px = c.cx() + c.rx() * (float) Math.cos(ang);
            float pz = c.cz() + c.rz() * (float) Math.sin(ang);
            float py = c.cy() + hSpan * (k / (float) turns - 0.5f) * side;
            coil.add(RemainsPose.point(c.piece(), partial, px, py, pz).subtract(me));
        }
        Vec3 end = coil.get(0);
        Vec3 up = new Vec3(0, 1, 0);
        Vec3 lateral = new Vec3(-fwd.z, 0, fwd.x).scale(side); // out to his own side
        Vec3 p1 = root.add(fwd.scale(-0.35)).add(up.scale(0.55)).add(lateral.scale(0.3));
        Vec3 p2 = end.add(up.scale(0.5)).add(fwd.scale(-0.35));
        List<Vec3> pts = new ArrayList<>();
        int n = 20;
        for (int k = 0; k < n; k++) {
            double t = k / (double) n, u = 1 - t;
            Vec3 p = root.scale(u * u * u).add(p1.scale(3 * u * u * t)).add(p2.scale(3 * u * t * t)).add(end.scale(t * t * t));
            // alive: a slow writhe along its length, still at both ends
            double w = Math.sin(Math.PI * t) * 0.07 * Math.sin(time * 0.3 + slot * 1.7 + t * 5);
            pts.add(p.add(lateral.scale(w)).add(0, w * 0.6, 0));
        }
        pts.addAll(coil);
        return pts;
    }

    private static float smooth(float x) {
        return x * x * (3f - 2f * x);
    }

    /** His model pixels to the world, relative to his position (as LivingEntityRenderer draws him). */
    private static Vec3 toWorld(float bodyYaw, float px, float py, float pz) {
        Vector3f v = new Vector3f(-px / 16f, 1.501f - py / 16f, pz / 16f);
        new Quaternionf().rotationY((float) Math.toRadians(180f - bodyYaw)).transform(v);
        return new Vec3(v.x, v.y, v.z);
    }

    /** The other way: a point relative to his position, in his model pixels. */
    private static Vector3f toModel(float bodyYaw, Vec3 rel) {
        Vector3f v = new Vector3f((float) rel.x, (float) rel.y, (float) rel.z);
        new Quaternionf().rotationY((float) Math.toRadians(-(180f - bodyYaw))).transform(v);
        return new Vector3f(-v.x * 16f, (1.501f - v.y) * 16f, v.z * 16f);
    }
}
