package com.faceless.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Vector3f;

/**
 * A player body split down the middle: every box of the player model (head, body, arms, legs and
 * their outer layers), cut at x = 0 with the skin mapped exactly as Minecraft maps it, and a raw red
 * face wherever a box was cut through. Coordinates are model pixels, like a ModelPart.
 */
final class SkinBoxes {
    private SkinBoxes() {}

    private record V(float x, float y, float z, float u, float v) {}

    /** What everything drawn here is tinted with (ARGB; -1: as it is). Set it, draw, set it back. */
    static int tint = -1;

    /** How a half's own arm and leg are turned (radians, as a ModelPart's xRot and zRot: about the shoulder, about the hip). */
    record Limbs(float armX, float armZ, float legX, float legZ) {
        static final Limbs STILL = new Limbs(0f, 0f, 0f, 0f);
    }

    /** Draws one half of a player. {@code side} +1 keeps the player's left (x >= 0), -1 their right. */
    static void half(PoseStack.Pose pose, VertexConsumer skin, VertexConsumer stump, boolean slim, int side, int light, boolean layers) {
        half(pose, skin, stump, slim, side, light, layers, Limbs.STILL);
    }

    /** The same, its arm and leg turned (each half has one of each, whole). */
    static void half(PoseStack.Pose pose, VertexConsumer skin, VertexConsumer stump, boolean slim, int side, int light, boolean layers, Limbs limbs) {
        float arm = slim ? 3 : 4;
        PoseStack.Pose rightArm = turned(pose, -5, 2, 0, limbs.armX(), limbs.armZ()), leftArm = turned(pose, 5, 2, 0, limbs.armX(), limbs.armZ());
        PoseStack.Pose rightLeg = turned(pose, -1.9f, 12, 0, limbs.legX(), limbs.legZ()), leftLeg = turned(pose, 1.9f, 12, 0, limbs.legX(), limbs.legZ());
        // base layer
        box(pose, skin, stump, -4, -8, -4, 8, 8, 8, 0, 0, 0, side, light);              // head
        box(pose, skin, stump, -4, 0, -2, 8, 12, 4, 0, 16, 16, side, light);            // body
        box(rightArm, skin, stump, -4 - arm, 0, -2, arm, 12, 4, 0, 40, 16, side, light);    // right arm
        box(leftArm, skin, stump, 4, 0, -2, arm, 12, 4, 0, 32, 48, side, light);           // left arm
        box(rightLeg, skin, stump, -3.9f, 12, -2, 4, 12, 4, 0, 0, 16, side, light);         // right leg
        box(leftLeg, skin, stump, -0.1f, 12, -2, 4, 12, 4, 0, 16, 48, side, light);        // left leg
        if (!layers || skin == null) return;
        box(pose, skin, null, -4, -8, -4, 8, 8, 8, 0.5f, 32, 0, side, light);           // hat
        box(pose, skin, null, -4, 0, -2, 8, 12, 4, 0.25f, 16, 32, side, light);         // jacket
        box(rightArm, skin, null, -4 - arm, 0, -2, arm, 12, 4, 0.25f, 40, 32, side, light); // right sleeve
        box(leftArm, skin, null, 4, 0, -2, arm, 12, 4, 0.25f, 48, 48, side, light);        // left sleeve
        box(rightLeg, skin, null, -3.9f, 12, -2, 4, 12, 4, 0.25f, 0, 32, side, light);      // right pants
        box(leftLeg, skin, null, -0.1f, 12, -2, 4, 12, 4, 0.25f, 0, 48, side, light);      // left pants
    }

    /** {@code pose}, turned about a point of the body (model pixels). */
    private static PoseStack.Pose turned(PoseStack.Pose pose, float px, float py, float pz, float xRot, float zRot) {
        if (xRot == 0f && zRot == 0f) return pose;
        PoseStack.Pose out = pose.copy();
        out.pose().translate(px / 16f, py / 16f, pz / 16f).rotateZYX(zRot, 0f, xRot).translate(-px / 16f, -py / 16f, -pz / 16f);
        out.normal().rotateZYX(zRot, 0f, xRot);
        return out;
    }

    /** One box, mapped like ModelPart.Cube, clipped to one side of x = 0. */
    static void box(PoseStack.Pose pose, VertexConsumer vc, VertexConsumer stump, float x0, float y0, float z0,
                    float w, float h, float d, float g, int u, int v, int side, int light) {
        float minX = x0 - g, minY = y0 - g, minZ = z0 - g, maxX = x0 + w + g, maxY = y0 + h + g, maxZ = z0 + d + g;
        if ((side > 0 && maxX <= 0) || (side < 0 && minX >= 0)) return; // entirely on the other side
        float[][] p = {
                {minX, minY, minZ}, {maxX, minY, minZ}, {maxX, maxY, minZ}, {minX, maxY, minZ},
                {minX, minY, maxZ}, {maxX, minY, maxZ}, {maxX, maxY, maxZ}, {minX, maxY, maxZ}};
        float f4 = u, f5 = u + d, f6 = u + d + w, f7 = u + d + w + w, f8 = u + d + w + d, f9 = u + d + w + d + w;
        float f10 = v, f11 = v + d, f12 = v + d + h;
        if (vc != null) {
            face(pose, vc, p, new int[] {5, 4, 0, 1}, f5, f10, f6, f11, side, light);
            face(pose, vc, p, new int[] {2, 3, 7, 6}, f6, f11, f7, f10, side, light);
            face(pose, vc, p, new int[] {0, 4, 7, 3}, f4, f11, f5, f12, side, light);
            face(pose, vc, p, new int[] {1, 0, 3, 2}, f5, f11, f6, f12, side, light);
            face(pose, vc, p, new int[] {5, 1, 2, 6}, f6, f11, f8, f12, side, light);
            face(pose, vc, p, new int[] {4, 5, 6, 7}, f8, f11, f9, f12, side, light);
        }
        if (stump != null && minX < 0 && maxX > 0) {
            // The cut itself: raw and red.
            List<V> cut = List.of(new V(0, minY, minZ, 0, 0), new V(0, maxY, minZ, 0, 1), new V(0, maxY, maxZ, 1, 1), new V(0, minY, maxZ, 1, 0));
            emit(pose, stump, cut, new Vector3f(-side, 0, 0), light, 1, 1);
        }
    }

    private static void face(PoseStack.Pose pose, VertexConsumer vc, float[][] p, int[] idx, float u1, float v1, float u2, float v2, int side, int light) {
        // Polygon UV order: vertex 0 -> (u2, v1), 1 -> (u1, v1), 2 -> (u1, v2), 3 -> (u2, v2)
        float[][] uv = {{u2, v1}, {u1, v1}, {u1, v2}, {u2, v2}};
        List<V> poly = new ArrayList<>(4);
        float cx = 0, cy = 0, cz = 0;
        for (int k = 0; k < 4; k++) {
            float[] q = p[idx[k]];
            poly.add(new V(q[0], q[1], q[2], uv[k][0], uv[k][1]));
            cx += q[0] / 4;
            cy += q[1] / 4;
            cz += q[2] / 4;
        }
        // outward normal of this face
        float bx = (p[0][0] + p[6][0]) / 2, by = (p[0][1] + p[6][1]) / 2, bz = (p[0][2] + p[6][2]) / 2;
        Vector3f n = new Vector3f(cx - bx, cy - by, cz - bz);
        float ax = Math.abs(n.x), ay = Math.abs(n.y), az = Math.abs(n.z);
        n.set(ax >= ay && ax >= az ? Math.signum(n.x) : 0, ay > ax && ay >= az ? Math.signum(n.y) : 0, az > ax && az > ay ? Math.signum(n.z) : 0);
        List<V> kept = clip(poly, side);
        if (kept.size() >= 3) emit(pose, vc, kept, n, light, 64, 64);
    }

    /** Keeps the part of a polygon on one side of x = 0 (Sutherland-Hodgman), interpolating the UVs. */
    private static List<V> clip(List<V> in, int side) {
        List<V> out = new ArrayList<>();
        for (int i = 0; i < in.size(); i++) {
            V a = in.get(i), b = in.get((i + 1) % in.size());
            boolean ina = side * a.x() >= 0, inb = side * b.x() >= 0;
            if (ina) out.add(a);
            if (ina != inb) {
                float t = a.x() / (a.x() - b.x());
                out.add(new V(0, a.y() + (b.y() - a.y()) * t, a.z() + (b.z() - a.z()) * t,
                        a.u() + (b.u() - a.u()) * t, a.v() + (b.v() - a.v()) * t));
            }
        }
        return out;
    }

    private static void emit(PoseStack.Pose pose, VertexConsumer vc, List<V> poly, Vector3f n, int light, float texW, float texH) {
        // as quads: a fan, the last quad of an odd fan repeating a vertex
        for (int i = 1; i + 1 < poly.size(); i += 2) {
            V a = poly.get(0), b = poly.get(i), c = poly.get(i + 1), e = i + 2 < poly.size() ? poly.get(i + 2) : poly.get(i + 1);
            for (V q : new V[] {a, b, c, e}) {
                vc.addVertex(pose, q.x() / 16f, q.y() / 16f, q.z() / 16f).setColor(tint).setUv(q.u() / texW, q.v() / texH)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, n.x, n.y, n.z);
            }
        }
    }
}
