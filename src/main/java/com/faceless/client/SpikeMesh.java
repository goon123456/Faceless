package com.faceless.client;

import com.faceless.Faceless;
import com.faceless.death.ImpaleWay;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * A branch through someone, drawn like his trees' limbs (see SpindlyMesh): round, pale bark up to where it goes into
 * them, then dark with their blood, a swollen torn ring where it comes out, tapering to a needle point.
 */
public final class SpikeMesh {
    private SpikeMesh() {}

    static final ResourceLocation BARK = Faceless.id("textures/block/spindly_bark.png");
    private static final int SIDES = 10, STEPS = 18;

    /** Where a body's places are and which way is its right, up and back, in whatever space it's being drawn in. */
    public interface Body {
        double[] at(int place);

        double[] right();

        double[] up();

        double[] back();

        /** How big they are next to a player (1). */
        double scale();
    }

    /** Every branch through a body that's {@code way}, the first {@code left} of them. */
    public static void draw(MultiBufferSource buffers, PoseStack.Pose pose, Body body, ImpaleWay way, int left, int light) {
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(BARK));
        for (ImpaleWay.Spike s : way.spikes(left)) {
            double[] a = place(body, s.from(), s.fr(), s.fu(), s.fb()), b = place(body, s.to(), s.tr(), s.tu(), s.tb());
            draw(vc, pose, a, b, s.r() * body.scale(), s.blood(), light);
        }
    }

    /** Where a branch through {@code body} starts, behind them. */
    static double[] baseOf(Body body, ImpaleWay.Spike s) {
        return place(body, s.from(), s.fr(), s.fu(), s.fb());
    }

    /** Where a branch through {@code body} ends: its point. */
    static double[] pointOf(Body body, ImpaleWay.Spike s) {
        return place(body, s.to(), s.tr(), s.tu(), s.tb());
    }

    /**
     * One branch that's the end of a real limb of one of his trees: from {@code a} (the limb's last middle, {@code r0}
     * thick there, as the tree draws it) on through {@code via} (where the tree's own point is: it's inside this) and
     * through them to {@code b}, its point; {@code r} thick where it goes through them; into them nearest {@code in}.
     */
    public static void drawFrom(VertexConsumer vc, PoseStack.Pose pose, double[] a, double[] via, double[] in, double[] b, double r0, double r, int light) {
        int steps = 26;
        // a curve from a to b that passes through via (if there's a via to speak of)
        double la = dist(a, via), lb = dist(via, b);
        double[] c;
        if (la < 0.02 || lb < 0.02) {
            c = new double[] {(a[0] + b[0]) / 2, (a[1] + b[1]) / 2, (a[2] + b[2]) / 2};
        } else {
            double t = la / (la + lb), k = 2 * t * (1 - t);
            c = new double[3];
            for (int i = 0; i < 3; i++) c[i] = (via[i] - (1 - t) * (1 - t) * a[i] - t * t * b[i]) / k;
        }
        double[][] at = new double[steps + 1][3];
        for (int i = 0; i <= steps; i++) {
            double s = i / (double) steps, u = 1 - s;
            for (int j = 0; j < 3; j++) at[i][j] = u * u * a[j] + 2 * u * s * c[j] + s * s * b[j];
        }
        tube(vc, pose, at, in, r0, r, light);
    }

    /**
     * One branch that's the end of a real limb of one of his trees, turned up into someone: on from {@code a} (the
     * limb's last middle, {@code r0} thick there) the way the limb points ({@code toward}, its own point), bending round
     * into them at {@code in}, and straight on through them to {@code b}, its point; {@code r} thick through them.
     */
    public static void drawBent(VertexConsumer vc, PoseStack.Pose pose, double[] a, double[] toward, double[] in, double[] b, double r0, double r, int light) {
        // (round from the limb into them, meeting them at in already going their way; then straight on through)
        double reach = dist(a, in), on = dist(in, b);
        double[] d0 = unit(dist(a, toward) < 0.02 ? new double[] {in[0] - a[0], in[1] - a[1], in[2] - a[2]}
                : new double[] {toward[0] - a[0], toward[1] - a[1], toward[2] - a[2]});
        double[] d1 = unit(new double[] {b[0] - in[0], b[1] - in[1], b[2] - in[2]});
        double[] c0 = new double[3], c1 = new double[3];
        for (int j = 0; j < 3; j++) {
            c0[j] = a[j] + d0[j] * reach * 0.45;
            c1[j] = in[j] - d1[j] * reach * 0.45;
        }
        int bend = 22, straight = Math.max(4, (int) Math.round(22 * on / Math.max(reach * 1.3, 0.05)));
        straight = Math.min(straight, 30);
        double[][] at = new double[bend + straight + 1][3];
        for (int i = 0; i <= bend; i++) {
            double s = i / (double) bend, u = 1 - s;
            for (int j = 0; j < 3; j++) at[i][j] = u * u * u * a[j] + 3 * u * u * s * c0[j] + 3 * u * s * s * c1[j] + s * s * s * in[j];
        }
        for (int i = 1; i <= straight; i++) {
            double s = i / (double) straight;
            for (int j = 0; j < 3; j++) at[bend + i][j] = in[j] + (b[j] - in[j]) * s;
        }
        tube(vc, pose, at, in, r0, r, light);
    }

    /**
     * Where a real limb of his trees (the line through {@code a} and {@code b}, {@code r} thick) goes right through
     * someone, at {@code in}: that stretch of it, as wet with them as any.
     */
    public static void drawAlong(VertexConsumer vc, PoseStack.Pose pose, double[] a, double[] b, double[] in, double r, int light) {
        double[] d = unit(new double[] {b[0] - a[0], b[1] - a[1], b[2] - a[2]});
        double t = (in[0] - a[0]) * d[0] + (in[1] - a[1]) * d[1] + (in[2] - a[2]) * d[2];
        double[] q = {a[0] + d[0] * t, a[1] + d[1] * t, a[2] + d[2] * t};
        double[] from = new double[3], to = new double[3];
        for (int j = 0; j < 3; j++) {
            from[j] = q[j] - d[j] * 0.22;
            to[j] = q[j] + d[j] * 0.7;
        }
        drawFrom(vc, pose, from, q, in, to, r, r, light);
    }

    /** Its middle through {@code at}, bloody from nearest {@code in} on; {@code r0} thick at the start, growing to {@code r}. */
    private static void tube(VertexConsumer vc, PoseStack.Pose pose, double[][] at, double[] in, double r0, double r, int light) {
        int steps = at.length - 1;
        float blood = 0.4f;
        double nearest = Double.MAX_VALUE, len = 0;
        for (int i = 0; i <= steps; i++) {
            double d = dist(at[i], in);
            if (d < nearest) {
                nearest = d;
                blood = i / (float) steps;
            }
            if (i > 0) len += dist(at[i], at[i - 1]);
        }
        blood = Mth.clamp(blood, 0.15f, 0.8f);
        float[][] ring = new float[steps + 1][];
        double[][] ns = new double[steps + 1][], ms = new double[steps + 1][];
        double[] n = null;
        for (int i = 0; i <= steps; i++) {
            float s = i / (float) steps;
            double[] p0 = at[Math.max(i - 1, 0)], p1 = at[Math.min(i + 1, steps)];
            double tl = Math.max(dist(p0, p1), 1e-6);
            double[] t = {(p1[0] - p0[0]) / tl, (p1[1] - p0[1]) / tl, (p1[2] - p0[2]) / tl};
            // (each ring turned on from the last, so a bend doesn't twist it)
            double[] ref = n != null ? n : Math.abs(t[1]) < 0.9 ? new double[] {0, 1, 0} : new double[] {1, 0, 0};
            double d = ref[0] * t[0] + ref[1] * t[1] + ref[2] * t[2];
            n = new double[] {ref[0] - t[0] * d, ref[1] - t[1] * d, ref[2] - t[2] * d};
            double nl = Math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]);
            if (nl < 1e-6) {
                ref = Math.abs(t[1]) < 0.9 ? new double[] {0, 1, 0} : new double[] {1, 0, 0};
                d = ref[0] * t[0] + ref[1] * t[1] + ref[2] * t[2];
                n = new double[] {ref[0] - t[0] * d, ref[1] - t[1] * d, ref[2] - t[2] * d};
                nl = Math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]);
            }
            n[0] /= nl; n[1] /= nl; n[2] /= nl;
            ns[i] = n;
            ms[i] = new double[] {t[1] * n[2] - t[2] * n[1], t[2] * n[0] - t[0] * n[2], t[0] * n[1] - t[1] * n[0]};
            // as thick as the limb where it leaves it; its own thickness by the time it's into them
            double grown = Mth.clamp(s / (blood * 0.8f), 0f, 1f);
            grown = grown * grown * (3 - 2 * grown);
            ring[i] = new float[] {(float) at[i][0], (float) at[i][1], (float) at[i][2], (float) (radius(s, blood) * (r0 + (r - r0) * grown)), colour(s, blood)};
        }
        for (int i = 0; i < steps; i++) {
            for (int k = 0; k < SIDES; k++) {
                double a0 = Math.PI * 2 * k / SIDES, a1 = Math.PI * 2 * (k + 1) / SIDES;
                float v0 = (float) (i * len / steps % 1.0), v1 = v0 + (float) (len / steps);
                vertex(vc, pose, ring[i], ns[i], ms[i], a0, k / (float) SIDES, v0, light);
                vertex(vc, pose, ring[i], ns[i], ms[i], a1, (k + 1) / (float) SIDES, v0, light);
                vertex(vc, pose, ring[i + 1], ns[i + 1], ms[i + 1], a1, (k + 1) / (float) SIDES, v1, light);
                vertex(vc, pose, ring[i + 1], ns[i + 1], ms[i + 1], a0, k / (float) SIDES, v1, light);
            }
        }
    }

    private static double[] unit(double[] v) {
        double l = Math.max(Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]), 1e-9);
        return new double[] {v[0] / l, v[1] / l, v[2] / l};
    }

    private static double dist(double[] a, double[] b) {
        double x = a[0] - b[0], y = a[1] - b[1], z = a[2] - b[2];
        return Math.sqrt(x * x + y * y + z * z);
    }

    private static double[] place(Body body, int at, double r, double u, double b) {
        double[] p = body.at(at), R = body.right(), U = body.up(), B = body.back();
        double k = body.scale();
        return new double[] {p[0] + (R[0] * r + U[0] * u + B[0] * b) * k, p[1] + (R[1] * r + U[1] * u + B[1] * b) * k,
                p[2] + (R[2] * r + U[2] * u + B[2] * b) * k};
    }

    /** One branch, from {@code a} (its base, behind) to {@code b} (its point), {@code r} thick, bloody from {@code blood} of the way along. */
    public static void draw(VertexConsumer vc, PoseStack.Pose pose, double[] a, double[] b, double r, float blood, int light) {
        double dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2];
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-4) return;
        double[] t = {dx / len, dy / len, dz / len};
        double[] ref = Math.abs(t[1]) < 0.9 ? new double[] {0, 1, 0} : new double[] {1, 0, 0};
        double d = ref[0] * t[0] + ref[1] * t[1] + ref[2] * t[2];
        double[] n = {ref[0] - t[0] * d, ref[1] - t[1] * d, ref[2] - t[2] * d};
        double nl = Math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]);
        n[0] /= nl; n[1] /= nl; n[2] /= nl;
        double[] m = {t[1] * n[2] - t[2] * n[1], t[2] * n[0] - t[0] * n[2], t[0] * n[1] - t[1] * n[0]};
        // (a slight crook, as wood has: bowed a little up off its line)
        float[][] ring = new float[STEPS + 1][];
        for (int i = 0; i <= STEPS; i++) {
            float s = i / (float) STEPS;
            double bow = Math.sin(s * Math.PI) * len * 0.035;
            ring[i] = new float[] {(float) (a[0] + dx * s + n[0] * bow), (float) (a[1] + dy * s + n[1] * bow), (float) (a[2] + dz * s + n[2] * bow),
                    (float) (radius(s, blood) * r), colour(s, blood)};
        }
        for (int i = 0; i < STEPS; i++) {
            for (int k = 0; k < SIDES; k++) {
                double a0 = Math.PI * 2 * k / SIDES, a1 = Math.PI * 2 * (k + 1) / SIDES;
                float v0 = (float) (i * len / STEPS % 1.0), v1 = v0 + (float) (len / STEPS);
                vertex(vc, pose, ring[i], n, m, a0, k / (float) SIDES, v0, light);
                vertex(vc, pose, ring[i], n, m, a1, (k + 1) / (float) SIDES, v0, light);
                vertex(vc, pose, ring[i + 1], n, m, a1, (k + 1) / (float) SIDES, v1, light);
                vertex(vc, pose, ring[i + 1], n, m, a0, k / (float) SIDES, v1, light);
            }
        }
    }

    /** Its thickness along it (1 the full width): whole to the body, swollen where it tears out of them, then to a point. */
    private static double radius(float s, float blood) {
        float out = blood + (1 - blood) * 0.28f; // (about where it comes out the far side)
        double r = s < out ? 1 : 1 - (s - out) / (1 - out) * 0.97;
        double wound = Math.max(0, 1 - Math.abs(s - out) / 0.05);
        return r + wound * 0.35;
    }

    private static float colour(float s, float blood) {
        int c;
        if (s < blood - 0.06f) c = 0xFFFFFFFF;
        else if (s < blood) c = lerp((s - (blood - 0.06f)) / 0.06f, 0xFFFFFFFF, 0xFF6A1E1A);
        else c = lerp((s - blood) / (1 - blood), 0xFF8A2A24, 0xFF4A0907);
        return Float.intBitsToFloat(c);
    }

    private static int lerp(float t, int a, int b) {
        t = Mth.clamp(t, 0f, 1f);
        int r = (int) Mth.lerp(t, (a >> 16) & 255, (b >> 16) & 255), g = (int) Mth.lerp(t, (a >> 8) & 255, (b >> 8) & 255),
                bl = (int) Mth.lerp(t, a & 255, b & 255);
        return 0xFF000000 | r << 16 | g << 8 | bl;
    }

    private static void vertex(VertexConsumer vc, PoseStack.Pose pose, float[] c, double[] n, double[] m, double a, float u, float v, int light) {
        double cs = Math.cos(a), sn = Math.sin(a);
        float nx = (float) (n[0] * cs + m[0] * sn), ny = (float) (n[1] * cs + m[1] * sn), nz = (float) (n[2] * cs + m[2] * sn);
        vc.addVertex(pose, c[0] + nx * c[3], c[1] + ny * c[3], c[2] + nz * c[3]).setColor(Float.floatToRawIntBits(c[4])).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
    }
}
