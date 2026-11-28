package com.faceless.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;

/** Draws square tubes along a path: tendrils, and the flesh stretching between two halves. */
final class Tubes {
    private Tubes() {}

    /** A tube through {@code points}, {@code from} wide at the start and {@code to} wide at the end. */
    static void path(VertexConsumer v, PoseStack.Pose pose, List<Vec3> points, float from, float to, int light) {
        for (int i = 0; i + 1 < points.size(); i++) {
            float t0 = i / (float) (points.size() - 1), t1 = (i + 1) / (float) (points.size() - 1);
            segment(v, pose, points.get(i), points.get(i + 1), from + (to - from) * t0, from + (to - from) * t1, t0, t1, light);
        }
    }

    static void segment(VertexConsumer v, PoseStack.Pose pose, Vec3 a, Vec3 b, float wa, float wb, float va, float vb, int light) {
        Vec3 d = b.subtract(a);
        if (d.lengthSqr() < 1e-8) return;
        d = d.normalize();
        Vec3 ref = Math.abs(d.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 u = d.cross(ref).normalize();
        Vec3 w = d.cross(u).normalize();
        Vec3[] ca = corners(a, u, w, wa / 2);
        Vec3[] cb = corners(b, u, w, wb / 2);
        for (int k = 0; k < 4; k++) {
            int n = (k + 1) % 4;
            Vec3 normal = ca[k].add(ca[n]).scale(0.5).subtract(a).normalize();
            vertex(v, pose, ca[k], k / 4f, va, normal, light);
            vertex(v, pose, cb[k], k / 4f, vb, normal, light);
            vertex(v, pose, cb[n], (k + 1) / 4f, vb, normal, light);
            vertex(v, pose, ca[n], (k + 1) / 4f, va, normal, light);
        }
    }

    private static Vec3[] corners(Vec3 c, Vec3 u, Vec3 w, float r) {
        return new Vec3[] {c.add(u.scale(r)).add(w.scale(r)), c.add(u.scale(-r)).add(w.scale(r)),
                c.add(u.scale(-r)).add(w.scale(-r)), c.add(u.scale(r)).add(w.scale(-r))};
    }

    private static void vertex(VertexConsumer v, PoseStack.Pose pose, Vec3 p, float u, float vv, Vec3 n, int light) {
        v.addVertex(pose, (float) p.x, (float) p.y, (float) p.z).setColor(-1).setUv(u, vv).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(pose, (float) n.x, (float) n.y, (float) n.z);
    }
}
