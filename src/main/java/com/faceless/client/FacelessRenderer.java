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
    /** His tendrils that do the holding: two from each side, a high one (chest) and a low one (legs). */
    private static final int[] HOLDING = {0, 1, 4, 5}; // right high (y -21), right low (y -19), left high, left low
    private static final int HOLDING_MASK = (1 << 0) | (1 << 1) | (1 << 4) | (1 << 5);
    /** His own tendrils' thickness at the root and the tip (blocks), so the drawn ones take over without a seam. */
    private static final float ROOT_WIDTH = FacelessModel.segmentWidth(0) / 16f, TIP_WIDTH = FacelessModel.segmentWidth(FacelessModel.SEGMENTS - 1) / 16f;

    private final HisChild child;

    public FacelessRenderer(EntityRendererProvider.Context context) {
        super(context, new FacelessModel(context.bakeLayer(FacelessModel.LAYER)), 0.35f);
        child = new HisChild(context);
    }

    @Override
    public ResourceLocation getTextureLocation(FacelessEntity entity) {
        return TEXTURE;
    }

    /** Some of him only show up on camera. */
    @Override
    public boolean shouldRender(FacelessEntity entity, net.minecraft.client.renderer.culling.Frustum frustum, double x, double y, double z) {
        // (bent over you, reaching round you: far outside the box he stands in, so never left out for being "off screen")
        if (entity.scare != null) return entity.scare.visible;
        return CamcorderView.canSee(entity) && super.shouldRender(entity, frustum, x, y, z);
    }

    /** The one in your face is lit as if by a flash, whatever the dark. */
    @Override
    protected int getBlockLightLevel(FacelessEntity entity, net.minecraft.core.BlockPos pos) {
        int light = super.getBlockLightLevel(entity, pos);
        return entity.scare != null ? Math.max(light, entity.scare.light) : light;
    }

    /** The whole of him tipped or rolled about a point up his body, when he's put somewhere by hand (hanging over you, falling on you). */
    @Override
    protected void setupRotations(FacelessEntity entity, PoseStack pose, float bob, float bodyYaw, float partial, float scale) {
        super.setupRotations(entity, pose, bob, bodyYaw, partial, scale);
        com.faceless.entity.ScarePose sp = entity.scare;
        if (sp != null && (sp.pitchDeg != 0f || sp.rollDeg != 0f)) {
            pose.translate(0f, sp.pivot, 0f);
            pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(sp.pitchDeg));
            pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(sp.rollDeg));
            pose.translate(0f, -sp.pivot, 0f);
        }
    }

    /** From the world (a point relative to where he stands, or a direction) into his model's own space, as he's held this frame. */
    private static org.joml.Matrix4f scareInverse(com.faceless.entity.ScarePose sp, float bodyYaw) {
        return new org.joml.Matrix4f().scale(1f, sp.stretch, 1f).rotateY((float) Math.toRadians(180f - bodyYaw))
                .translate(0f, sp.pivot, 0f).rotateX((float) Math.toRadians(sp.pitchDeg)).rotateZ((float) Math.toRadians(sp.rollDeg))
                .translate(0f, -sp.pivot, 0f).invert();
    }

    private void prepareScare(FacelessEntity entity, com.faceless.entity.ScarePose sp, float partial) {
        FacelessModel m = getModel();
        float bodyYaw = Mth.rotLerp(partial, entity.yBodyRotO, entity.yBodyRot);
        Vec3 me = entity.getPosition(partial);
        org.joml.Matrix4f inv = scareInverse(sp, bodyYaw);
        for (int s = 0; s < 2; s++) {
            Vector3f p = inv.transformPosition(new Vector3f((float) (sp.handX[s] - me.x), (float) (sp.handY[s] - me.y), (float) (sp.handZ[s] - me.z)));
            m.scareHand[s].set(-p.x * 16f, (1.501f - p.y) * 16f, p.z * 16f);
            Vector3f e = inv.transformDirection(new Vector3f(sp.elbowX[s], sp.elbowY[s], sp.elbowZ[s]));
            m.scareElbow[s].set(-e.x, -e.y, e.z);
            Vector3f q = inv.transformDirection(new Vector3f(sp.palmX[s], sp.palmY[s], sp.palmZ[s]));
            m.scarePalm[s].set(-q.x, -q.y, q.z);
            Vector3f t = inv.transformDirection(new Vector3f(sp.pointX[s], sp.pointY[s], sp.pointZ[s]));
            m.scarePoint[s].set(-t.x, -t.y, t.z);
        }
        Vector3f l = inv.transformPosition(new Vector3f((float) (sp.lookX - me.x), (float) (sp.lookY - me.y), (float) (sp.lookZ - me.z)));
        m.scareLook.set(-l.x * 16f, (1.501f - l.y) * 16f, l.z * 16f);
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
        // He doesn't walk into view: he's suddenly there, the picture of him catching like a bad signal (there, not
        // there, a little to one side, drawn out too tall; then it holds). When he goes it's the same, the other way:
        // what's left of him tears, thins and is pulled up into nothing.
        float now = entity.tickCount + partial, since = now - entity.arrivedAt;
        com.faceless.entity.ScarePose sp = entity.scare;
        getModel().scare = sp;
        if (sp != null) {
            // (put there by hand: no catching, no swaying; exactly as he's told)
            if (!sp.visible) return;
            prepareScare(entity, sp, partial);
            pose.pushPose();
            pose.scale(1f, sp.stretch, 1f);
            try {
                draw(entity, yaw, partial, pose, buffers, light);
            } finally {
                pose.popPose();
                getModel().scare = null;
            }
            return;
        }
        int id = entity.getId(), frame = Mth.floor(now * 2f); // (the picture changes twice a tick)
        float fade = entity.fadingFrom < 0 ? 0f : Mth.clamp((now - entity.fadingFrom) / FacelessEntity.FADE_TICKS, 0f, 1f);
        float tall = 1f, thin = 1f, slip = 0f;
        if (entity.grabbedAt < 0) {
            if (fade > 0f) {
                if (Ease.hash(frame, id + 3) * 0.5f + 0.5f < 0.12f + 0.8f * fade) return;
                tall += 0.9f * fade * fade;
                thin -= 0.8f * fade * fade;
                slip = Ease.hash(frame, id + 1) * 0.3f * fade;
            } else if (since < 16f) {
                float catching = 1f - since / 11f;
                // (not for the first moment at all: he's still being put where he's to stand)
                if (since < 1.5f || (catching > 0f && Ease.hash(frame, id) * 0.5f + 0.5f < 0.6f * catching)) return;
                tall += 0.2f * (float) Math.exp(-0.3f * since) * Mth.cos(Mth.TWO_PI * 0.09f * since);
                thin = 1f / (float) Math.sqrt(tall);
                float loose = Mth.clamp(1f - since / 8f, 0f, 1f);
                slip = Ease.hash(frame, id + 1) * 0.3f * loose * loose;
            }
        }
        pose.pushPose();
        if (slip != 0f) {
            float side = Mth.rotLerp(partial, entity.yBodyRotO, entity.yBodyRot) * Mth.DEG_TO_RAD;
            pose.translate(Mth.cos(side) * slip, 0f, Mth.sin(side) * slip);
        }
        pose.scale(thin, tall, thin);
        try {
            draw(entity, yaw, partial, pose, buffers, light);
        } finally {
            pose.popPose();
        }
    }

    private void draw(FacelessEntity entity, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        FacelessModel m = getModel();
        m.grip = 0f;
        m.hiddenTendrils = 0;
        m.squeeze[0].set(0f, 1f, 0f);
        m.squeeze[1].set(0f, 1f, 0f);
        m.armGrip[0] = m.armGrip[1] = 1f;
        m.lookAtHeld = true;
        m.haul = m.recoil = 0f;
        // his right hand: waving, or beckoning (raised over a moment, lowered again when he turns away)
        int hand = entity.handGesture();
        float now = entity.tickCount + partial;
        m.gesture = hand;
        m.gestureWeight = 0f;
        m.calm = entity.gesture() != FacelessEntity.Gesture.NONE ? 1f : 0f; // (luring you, he doesn't reach for you)
        if (hand != 0 && entity.gestureFrom >= 0) {
            float t = now - entity.gestureFrom;
            float w = smooth(Mth.clamp(t / 14f, 0f, 1f));
            if (entity.gestureTo >= 0) w *= 1f - smooth(Mth.clamp((now - entity.gestureTo) / 10f, 0f, 1f));
            m.gestureTime = t;
            m.gestureWeight = w;
        }
        // his left hand: holding a child's
        net.minecraft.nbt.CompoundTag kid = entity.child();
        float bodyYawNow = Mth.rotLerp(partial, entity.yBodyRotO, entity.yBodyRot);
        if (!kid.isEmpty()) {
            m.gripAt[1].set(toModel(bodyYawNow, child.hand(entity, kid, bodyYawNow, partial)));
            m.armGrip[0] = 0f;
            m.armGrip[1] = 1f;
            m.grip = 1f;
            m.lookAtHeld = false;
        }
        RemainsEntity top = entity.heldTopId >= 0 && entity.level().getEntity(entity.heldTopId) instanceof RemainsEntity a ? a : null;
        RemainsEntity bottom = entity.heldBottomId >= 0 && entity.level().getEntity(entity.heldBottomId) instanceof RemainsEntity b ? b : null;
        if (entity.grabbedAt < 0 || top == null || bottom == null) {
            super.render(entity, yaw, partial, pose, buffers, light);
            if (!kid.isEmpty()) child.draw(entity, kid, bodyYawNow, partial, pose, buffers, light);
            return;
        }

        float time = entity.tickCount + partial;
        float reach, grip;
        if (entity.letGoAt < 0) {
            reach = smooth(Mth.clamp((time - entity.grabbedAt) / 9f, 0f, 1f));         // the tendrils lash out
            grip = smooth(Mth.clamp((time - entity.grabbedAt - 3f) / 10f, 0f, 1f)); // and the hands follow
        } else {
            float since = time - entity.letGoAt;
            // (they're torn out of his hands, and out of his tendrils: nothing of his follows them down)
            reach = 1f - smooth(Mth.clamp(since / 6f, 0f, 1f));
            grip = 1f - smooth(Mth.clamp(since / 3f, 0f, 1f));
        }

        m.haul = top.strain(partial) * grip;
        if (entity.letGoAt >= 0) m.recoil = Ease.ring(time - entity.letGoAt, 0.055f, 0.13f);

        Vec3 me = entity.getPosition(partial);
        float bodyYaw = Mth.rotLerp(partial, entity.yBodyRotO, entity.yBodyRot);

        // ---- his hands: on their shoulders from behind, or on either side of their head
        List<Vec3> holds = new ArrayList<>();
        Vec3 headCentre = null;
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
                headCentre = RemainsPose.point(top, partial, 0f, -4f, 0f);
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
                if (headCentre != null) m.squeeze[s].set(toModelDir(bodyYaw, headCentre.subtract(target))); // in on the head
            }
            m.grip = grip;
        }
        boolean holding = reach > 0.001f;
        if (holding) m.hiddenTendrils = HOLDING_MASK;

        super.render(entity, yaw, partial, pose, buffers, light);
        if (!holding) return;

        // ---- his tendrils: off his back, up over his shoulders, down onto them, coiling tight
        List<Coil> high = new ArrayList<>(), low = new ArrayList<>();
        switch (top.part()) {
            case TOP -> { // round the lower ribs (below their arms), and round the thighs
                high.add(new Coil(top, 0, 10, 0, 4.9f, 3.0f));
                high.add(new Coil(top, 0, 10, 0, 4.9f, 3.0f));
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
                high.add(new Coil(bottom, 0, 10, 0, 4.9f, 3.0f));
                high.add(new Coil(bottom, 0, 10, 0, 4.9f, 3.0f));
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
                int slot = right ? rightSlot : leftSlot, tendril = HOLDING[slot];
                Coil c = right == straight ? a : b;
                Vec3 over = toWorld(bodyYaw, right ? -5.5f : 5.5f, -28.5f, 0.5f); // above his shoulder, clear of his head and arm
                List<Vec3> path = path(c, partial, me, right ? rightRoot : leftRoot, over, fwd, right ? 1 : -1, slot, time);
                // From his own tendril's shape into the hold (and back again): no jump when one stands in for the other.
                List<Vec3> own = new ArrayList<>();
                for (Vector3f j : m.tendrilJoints(tendril)) own.add(toWorld(bodyYaw, j.x, j.y, j.z));
                List<Vec3> drawn = blend(own, path, reach);
                Tubes.path(v, pose.last(), drawn, Mth.lerp(reach, ROOT_WIDTH, 0.115f), Mth.lerp(reach, TIP_WIDTH, 0.05f), light);
            }
        }
    }

    private static Vec3 root(float bodyYaw, int tendril) {
        Vector3f px = FacelessModel.tendrilRoot(tendril);
        return toWorld(bodyYaw, px.x, px.y, px.z);
    }

    /** One tendril's whole length: up off his back and over his shoulder, forward and down onto them, then the coil. */
    private static List<Vec3> path(Coil c, float partial, Vec3 me, Vec3 root, Vec3 over, Vec3 fwd, int side,
                                   int slot, float time) {
        List<Vec3> coil = new ArrayList<>();
        int turns = 20;
        double start = Math.PI / 2; // starting at their back, the side facing him
        float hSpan = 4f;
        float strain = c.piece().strain(partial), tight = 1f - 0.09f * strain; // (biting in, every time he hauls)
        for (int k = 0; k <= turns; k++) {
            double ang = start + side * (k / (double) turns) * Math.PI * 2 * 1.3;
            float px = c.cx() + c.rx() * tight * (float) Math.cos(ang);
            float pz = c.cz() + c.rz() * tight * (float) Math.sin(ang);
            float py = c.cy() + hSpan * (k / (float) turns - 0.5f) * side;
            coil.add(RemainsPose.point(c.piece(), partial, px, py, pz).subtract(me));
        }
        Vec3 end = coil.get(0);
        Vec3 up = new Vec3(0, 1, 0);
        Vec3 lateral = new Vec3(-fwd.z, 0, fwd.x).scale(side); // out to his own side
        Vec3 back = fwd.scale(-1 / 16.0);                       // one of his pixels toward his back
        List<Vec3> pts = new ArrayList<>();
        // up off his back and over the top of his shoulder...
        cubic(pts, root, root.add(lateral.scale(1 / 16.0)).add(up.scale(4 / 16.0)).add(back.scale(4)), over.add(back.scale(3)), over, 8);
        // ...then forward and down onto them, arriving from above and behind
        cubic(pts, over, over.add(fwd.scale(0.55)), end.add(up.scale(0.5)).add(fwd.scale(-0.35)), end, 14);
        // alive: a slow writhe along its length, still at both ends
        for (int k = 0; k < pts.size(); k++) {
            double t = k / (double) pts.size();
            double w = Math.sin(Math.PI * t) * (0.06 - 0.035 * strain) * Math.sin(time * 0.3 + slot * 1.7 + t * 5); // (pulled taut)
            pts.set(k, pts.get(k).add(lateral.scale(w)).add(0, w * 0.6, 0));
        }
        pts.addAll(coil);
        return pts;
    }

    /** Points along a cubic Bezier from a to d (a included, d left for whatever follows). */
    private static void cubic(List<Vec3> out, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int n) {
        for (int k = 0; k < n; k++) {
            double t = k / (double) n, u = 1 - t;
            out.add(a.scale(u * u * u).add(b.scale(3 * u * u * t)).add(c.scale(3 * u * t * t)).add(d.scale(t * t * t)));
        }
    }

    /** {@code to}'s points, each moved {@code f} of the way from the same fraction along {@code from}. */
    private static List<Vec3> blend(List<Vec3> from, List<Vec3> to, float f) {
        if (f >= 1f) return to;
        double[] at = new double[from.size()];
        for (int i = 1; i < from.size(); i++) at[i] = at[i - 1] + from.get(i).distanceTo(from.get(i - 1));
        double total = Math.max(1e-6, at[from.size() - 1]);
        List<Vec3> out = new ArrayList<>(to.size());
        int seg = 1;
        for (int k = 0; k < to.size(); k++) {
            double want = total * k / (to.size() - 1);
            while (seg < from.size() - 1 && at[seg] < want) seg++;
            double len = at[seg] - at[seg - 1];
            Vec3 p = from.get(seg - 1).lerp(from.get(seg), len < 1e-9 ? 0 : Mth.clamp((want - at[seg - 1]) / len, 0, 1));
            out.add(p.lerp(to.get(k), f));
        }
        return out;
    }

    private static float smooth(float x) {
        return x * x * (3f - 2f * x);
    }

    /** His model pixels to the world, relative to his position (as LivingEntityRenderer draws him). */
    static Vec3 toWorld(float bodyYaw, float px, float py, float pz) {
        Vector3f v = new Vector3f(-px / 16f, 1.501f - py / 16f, pz / 16f);
        new Quaternionf().rotationY((float) Math.toRadians(180f - bodyYaw)).transform(v);
        return new Vec3(v.x, v.y, v.z);
    }

    /** A direction in the world, in his model's axes (x: his left, y: down, z: his back). */
    private static Vector3f toModelDir(float bodyYaw, Vec3 dir) {
        Vector3f v = new Vector3f((float) dir.x, (float) dir.y, (float) dir.z);
        new Quaternionf().rotationY((float) Math.toRadians(-(180f - bodyYaw))).transform(v);
        return new Vector3f(-v.x, -v.y, v.z).normalize();
    }

    /** The other way: a point relative to his position, in his model pixels. */
    static Vector3f toModel(float bodyYaw, Vec3 rel) {
        Vector3f v = new Vector3f((float) rel.x, (float) rel.y, (float) rel.z);
        new Quaternionf().rotationY((float) Math.toRadians(-(180f - bodyYaw))).transform(v);
        return new Vector3f(-v.x * 16f, (1.501f - v.y) * 16f, v.z * 16f);
    }
}
