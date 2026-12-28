package com.faceless.client;

import com.faceless.entity.CorpseEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.faceless.death.Ragdoll;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Quaternionf;

/**
 * Bodies, drawn the way their ragdoll lies (see death/Ragdoll: the server works out how each body falls and
 * every player is sent the same). A person (a player, or one of the skins) is a player model; anything else is
 * drawn as itself, by its own renderer (its own model, colours, armour and what it held), its limbs laid the way
 * they fell (see RagdollPose). They darken as they rot and go pale once drained. Hanging ones hang from a rope
 * (or a chain, on a hook), turning slowly; impaled ones are folded over the branch through them.
 */
public class CorpseRenderer extends EntityRenderer<CorpseEntity> {
    private final PlayerModel<LivingEntity> wide, slim;
    private final Map<CorpseEntity, Optional<LivingEntity>> puppets = new WeakHashMap<>();
    private ItemStack mask = ItemStack.EMPTY;

    public CorpseRenderer(EntityRendererProvider.Context context) {
        super(context);
        wide = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false);
        slim = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER_SLIM), true);
        shadowRadius = 0.45f;
    }

    @Override
    public ResourceLocation getTextureLocation(CorpseEntity body) {
        return DefaultPlayerSkin.getDefaultTexture();
    }

    @Override
    protected boolean shouldShowName(CorpseEntity body) {
        return false;
    }

    @Override
    public boolean shouldRender(CorpseEntity body, net.minecraft.client.renderer.culling.Frustum frustum, double camX, double camY, double camZ) {
        if (body.carried()) {
            // wherever whoever carries it is
            Entity by = body.carrier();
            return by != null && by.shouldRender(camX, camY, camZ) && frustum.isVisible(by.getBoundingBoxForCulling().inflate(1.6));
        }
        if (FootageReplay.hides(body)) return false;
        // (arms and legs, and the rope, reach past its hitbox)
        return body.shouldRender(camX, camY, camZ) && frustum.isVisible(body.getBoundingBoxForCulling().inflate(1.6));
    }

    /** Darker and greener as it rots; pale once drained. */
    private static int tint(CorpseEntity body) {
        if (body.drained()) return FastColor.ARGB32.color(255, 214, 214, 222);
        if (body.stage() == CorpseEntity.ROTTING) return FastColor.ARGB32.color(255, 150, 162, 128);
        return -1;
    }

    @Override
    public void render(CorpseEntity body, float entityYaw, float partial, PoseStack ps, MultiBufferSource buffers, int light) {
        CorpseEntity.Built info = body.built();
        Ragdoll.Shape shape = info.shape();
        double[][] p;
        List<double[]> holds;
        if (body.carried()) {
            if (!(body.carrier() instanceof LivingEntity by)) return;
            Minecraft mc = Minecraft.getInstance();
            if (by == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson()) return; // (on your own shoulder: out of sight)
            p = carried(body, by, shape, info, partial);
            light = mc.getEntityRenderDispatcher().getPackedLightCoords(by, partial);
            holds = List.of();
        } else {
            p = body.pose(partial);
            if (p == null) return;
            holds = info.holds();
        }
        if (p[0].length != (shape == Ragdoll.Shape.BOX ? 8 : 9)) return;
        // easing from one pose into the next (lifted onto a shoulder, or off one)
        double[][] from = body.blendFrom;
        if (from != null && from[0].length == p[0].length && body.blendLength > 0) {
            double t = Mth.clamp((body.blendAge + partial) / body.blendLength, 0, 1);
            t = t * t * (3 - 2 * t);
            for (int k = 0; k < 3; k++) for (int i = 0; i < p[0].length; i++) p[k][i] = from[k][i] + (p[k][i] - from[k][i]) * t;
        }
        body.lastDrawnCarried = body.carried();
        if (body.lastDrawnCarried) {
            double[][] copy = new double[3][];
            for (int k = 0; k < 3; k++) copy[k] = p[k].clone();
            body.lastDrawn = copy;
            body.lastDrawnTick = body.tickCount;
        }
        // the points are in the world: make them relative to where the body's being drawn
        double ex = Mth.lerp(partial, body.xOld, body.getX()), ey = Mth.lerp(partial, body.yOld, body.getY()), ez = Mth.lerp(partial, body.zOld, body.getZ());
        for (int i = 0; i < p[0].length; i++) {
            p[0][i] -= ex;
            p[1][i] -= ey;
            p[2][i] -= ez;
        }
        boolean impaled = !holds.isEmpty() && body.lie() == CorpseEntity.Lie.IMPALED;
        if (!holds.isEmpty()) {
            double[] top = holds.get(0);
            if (impaled) skewered(p, shape, top[1] - ex, top[2] - ey, top[3] - ez, new Vec3(top[1], top[2], top[3]), body, partial);
            else sway(p, top[1] - ex, top[2] - ey, top[3] - ez, new Vec3(top[1], top[2], top[3]), body, partial);
        }
        double scale = info.scale();
        Ragdoll.Frame f = Ragdoll.frame(shape, p);
        int tint = tint(body);
        boolean hanged = shape.person() && !holds.isEmpty() && (int) holds.get(0)[0] == Ragdoll.HEAD && body.lie() == CorpseEntity.Lie.HANGING;
        if (hanged) {
            // the knot hangs straight under where the rope comes down off the branch
            double[] k = knot(body, shape, scale, f, p);
            double[] t = ropeTop(body, holds.get(0), ex, ey, ez, k[0] + ex, k[2] + ez);
            double dx = t[0] - k[0], dz = t[2] - k[2];
            for (int i = 0; i < p[0].length; i++) {
                p[0][i] += dx;
                p[2][i] += dz;
            }
            f = Ragdoll.frame(shape, p);
        }
        // on a branch: which block of it (sent with it; or, from before that was, where it's held)
        net.minecraft.core.BlockPos branch = !impaled ? null : info.anchor() != null ? info.anchor()
                : net.minecraft.core.BlockPos.containing(holds.get(0)[1], holds.get(0)[2], holds.get(0)[3]);
        if (impaled && shape.person() && body.way() == com.faceless.death.ImpaleWay.THROAT) {
            // their neck right on the tree's limb through it, wherever the tree has it (it's a little off the middle of its block)
            double[] neck = places(shape, scale, p, f).at(com.faceless.death.ImpaleWay.NECK);
            double[][] line = limb(body, branch, com.faceless.death.ImpaleWay.THROAT, f, ex, ey, ez, neck);
            if (line != null) {
                double[] d = {line[1][0] - line[0][0], line[1][1] - line[0][1], line[1][2] - line[0][2]};
                double dl = Math.max(Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]), 1e-6), t = 0;
                for (int k = 0; k < 3; k++) t += (neck[k] - line[0][k]) * d[k] / dl;
                double[] by = new double[3];
                for (int k = 0; k < 3; k++) by[k] = line[0][k] + d[k] / dl * t - neck[k];
                if (by[0] * by[0] + by[1] * by[1] + by[2] * by[2] < 0.3 * 0.3) {
                    for (int i = 0; i < p[0].length; i++) for (int k = 0; k < 3; k++) p[k][i] += by[k];
                    f = Ragdoll.frame(shape, p);
                }
            }
        }
        if (body.person()) person(body, shape, scale, p, f, hanged, ps, buffers, light, tint);
        else creature(body, shape, scale, info, p, f, hanged, partial, ps, tint == -1 ? buffers : new Tinted(buffers, tint), light);
        ropes(body, shape, scale, f, holds, p, ex, ey, ez, ps, buffers, light);
        if (impaled) {
            double[] at = {holds.get(0)[1] - ex, holds.get(0)[2] - ey, holds.get(0)[3] - ez};
            var way = body.way();
            if (!shape.person()) {
                spike(body, shape, scale, info, at, ps, buffers, light);
            } else {
                // the branches through them, round like the trees' limbs (see ImpaleWay)
                SpikeMesh.Body places = places(shape, scale, p, f);
                var spikes = way.spikes(way.count());
                var first = spikes.get(0);
                double k = places.scale();
                double[] back = places.back();
                // where the tree's limb goes into them
                double[] in = switch (way) {
                    case STAKE -> places.at(com.faceless.death.ImpaleWay.CROTCH);
                    case THROAT -> places.at(com.faceless.death.ImpaleWay.NECK);
                    default -> {
                        double[] at0 = places.at(way == com.faceless.death.ImpaleWay.BACK ? com.faceless.death.ImpaleWay.BELLY : com.faceless.death.ImpaleWay.BREAST);
                        yield new double[] {at0[0] + back[0] * 0.15 * k, at0[1] + back[1] * 0.15 * k, at0[2] + back[2] * 0.15 * k};
                    }
                };
                double[][] end = limb(body, branch, way, f, ex, ey, ez, in);
                if (end == null) {
                    SpikeMesh.draw(buffers, ps.last(), places, way, way.count(), light);
                } else {
                    // drawn on from the tree's own limb (as on someone still alive on it: see ImpalePose), so it meets the
                    // tree wherever the wind has turned them
                    VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(SpikeMesh.BARK));
                    switch (way) {
                        case STAKE, BACK -> SpikeMesh.drawBent(vc, ps.last(), end[0], end[1], in, SpikeMesh.pointOf(places, first), end[2][0], first.r() * k, light);
                        case THROAT -> SpikeMesh.drawAlong(vc, ps.last(), end[0], end[1], in, end[2][0] * 1.4, light);
                        default -> SpikeMesh.drawFrom(vc, ps.last(), end[0], end[1], in, SpikeMesh.pointOf(places, first), end[2][0], first.r() * k, light);
                    }
                    for (var sp : spikes.subList(1, spikes.size())) {
                        SpikeMesh.draw(vc, ps.last(), SpikeMesh.baseOf(places, sp), SpikeMesh.pointOf(places, sp), sp.r() * k, sp.blood(), light);
                    }
                }
            }
            if (way == com.faceless.death.ImpaleWay.CHEST || way == com.faceless.death.ImpaleWay.CROWN) wound(body, shape, scale, f, at, ps, buffers, light);
        }
    }

    /** The limb each body on a branch is on: the branch block, what the tree says of it there, and when that was asked. */
    private static final it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<Object[]> LIMBS = new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>();

    /**
     * The tree's limb {@code body} is on {@code way} ({@code anchor}: its block; see SpindlyMesh.impaleLimb), next to
     * where the body's being drawn ({@code ex, ey, ez}): its last middle, its point (through the neck: the next of it on
     * out), and (first of the third) how thick. Null if it can't be found, or isn't anywhere near where it goes into them
     * ({@code in}): then the branch is drawn on its own, as it would be anyway.
     */
    @javax.annotation.Nullable
    private static double[][] limb(CorpseEntity body, net.minecraft.core.BlockPos anchor, com.faceless.death.ImpaleWay way, Ragdoll.Frame f,
                                   double ex, double ey, double ez, double[] in) {
        Object[] known = LIMBS.get(body.getId());
        long now = body.level().getGameTime();
        if (known == null || !anchor.equals(known[0]) || known[3] != way || now - (Long) known[2] > (known[1] == null ? 20 : 100)) {
            if (LIMBS.size() > 256) LIMBS.clear();
            // (which way the branch points: out in front of them, pinned by the neck)
            var out = net.minecraft.core.Direction.getNearest(-f.back()[0], 0, -f.back()[2]);
            known = new Object[] {anchor.immutable(), SpindlyMesh.impaleLimb(body.level(), anchor, way, out), now, way};
            LIMBS.put(body.getId(), known);
        }
        if (!(known[1] instanceof Vec3[] end)) return null;
        double[][] got = new double[3][];
        for (int i = 0; i < 2; i++) got[i] = new double[] {end[i].x - ex, end[i].y - ey, end[i].z - ez};
        double dx = got[0][0] - in[0], dy = got[0][1] - in[1], dz = got[0][2] - in[2];
        if (dx * dx + dy * dy + dz * dz > 1.1 * 1.1) return null;
        got[2] = new double[] {end[2].x * 1.06, 0, 0};
        return got;
    }

    /** Where on a ragdolled person a branch goes in or out (see ImpaleWay), and their right, up and back. */
    private static SpikeMesh.Body places(Ragdoll.Shape shape, double scale, double[][] p, Ragdoll.Frame f) {
        double[] sh = mid(p, Ragdoll.SH_L, Ragdoll.SH_R), hip = mid(p, Ragdoll.HIP_L, Ragdoll.HIP_R), up = f.up();
        double rel = scale / (0.9375 / 16);
        double[][] at = new double[6][];
        at[com.faceless.death.ImpaleWay.NECK] = add(sh, up, 0.07 * rel);
        at[com.faceless.death.ImpaleWay.BREAST] = lerp(sh, hip, 0.27);
        at[com.faceless.death.ImpaleWay.BELLY] = lerp(sh, hip, 0.7);
        at[com.faceless.death.ImpaleWay.CROTCH] = add(hip, up, -0.03 * rel);
        double[] head = {p[0][Ragdoll.HEAD], p[1][Ragdoll.HEAD], p[2][Ragdoll.HEAD]};
        double[] hu = {head[0] - sh[0], head[1] - sh[1], head[2] - sh[2]};
        double hl = Math.sqrt(hu[0] * hu[0] + hu[1] * hu[1] + hu[2] * hu[2]);
        at[com.faceless.death.ImpaleWay.CROWN_OF_HEAD] = hl < 1e-6 ? head : add(head, new double[] {hu[0] / hl, hu[1] / hl, hu[2] / hl}, shape.headR * scale);
        at[com.faceless.death.ImpaleWay.THIGH] = lerp(new double[] {p[0][Ragdoll.HIP_R], p[1][Ragdoll.HIP_R], p[2][Ragdoll.HIP_R]},
                new double[] {p[0][Ragdoll.FOOT_R], p[1][Ragdoll.FOOT_R], p[2][Ragdoll.FOOT_R]}, 0.3);
        return new SpikeMesh.Body() {
            public double[] at(int place) {
                return at[place];
            }

            public double[] right() {
                return f.right();
            }

            public double[] up() {
                return f.up();
            }

            public double[] back() {
                return f.back();
            }

            public double scale() {
                return rel;
            }
        };
    }

    private static double[] mid(double[][] p, int a, int b) {
        return new double[] {(p[0][a] + p[0][b]) / 2, (p[1][a] + p[1][b]) / 2, (p[2][a] + p[2][b]) / 2};
    }

    private static double[] lerp(double[] a, double[] b, double t) {
        return new double[] {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t};
    }

    private static double[] add(double[] a, double[] d, double k) {
        return new double[] {a[0] + d[0] * k, a[1] + d[1] * k, a[2] + d[2] * k};
    }

    /** Over the shoulder of {@code by}: where its points are this frame (in the world), swinging as they walk. */
    private static double[][] carried(CorpseEntity body, LivingEntity by, Ragdoll.Shape shape, CorpseEntity.Built info, float partial) {
        double x = Mth.lerp(partial, by.xo, by.getX()), y = Mth.lerp(partial, by.yo, by.getY()), z = Mth.lerp(partial, by.zo, by.getZ());
        float yaw = Mth.rotLerp(partial, by.yBodyRotO, by.yBodyRot);
        double step = by.walkAnimation.position(partial) * 0.6662, stride = Math.min(1.0, by.walkAnimation.speed(partial));
        double[] size = shape == Ragdoll.Shape.BOX ? new double[] {info.w(), info.h()} : body.size();
        double swingF = Mth.lerp(partial, body.swingFo, body.swingF), swingS = Mth.lerp(partial, body.swingSo, body.swingS);
        return com.faceless.death.Carrying.drape(shape, info.scale(), size[0], size[1], x, y, z, yaw, step, stride, swingF, swingS,
                by.isCrouching(), false);
    }

    /**
     * A hanging body moves on its rope (or its hook), the same for everyone watching: it turns a little, slowly, the
     * rope twisting it round; and out in the wind it's pushed downwind in gusts, more the harder it blows (see Wind:
     * a weather mod's wind, or the game's rain and storms). Indoors, only the slow turn.
     */
    private static void sway(double[][] p, double ax, double ay, double az, Vec3 pivot, CorpseEntity body, float partial) {
        long seed = body.getUUID().getLeastSignificantBits();
        double t = body.level().getGameTime() + partial;
        double phase = (seed & 1023) / 1023.0 * Math.PI * 2, phase2 = ((seed >> 20) & 1023) / 1023.0 * Math.PI * 2;
        Wind.Now wind = Wind.now(body.level());
        double s = Wind.strengthAt(body.level(), wind, pivot);
        if (body.lie() == CorpseEntity.Lie.HOOKED) s *= 0.6; // (a carcass on a hook hangs short, and heavy)
        // the rope twists it slowly round, and back (further in the wind)
        turnAbout(p, ax, ay, az, 0, 1, 0, (0.12 + 0.5 * s) * Math.sin(t * 0.017 + phase) + 0.1 * s * Math.sin(t * 0.07 + phase2));
        // a slow sway about a level line
        double axis = ((seed >> 10) & 1023) / 1023.0 * Math.PI * 2;
        turnAbout(p, ax, ay, az, Math.cos(axis), 0, Math.sin(axis), 0.045 * Math.sin(t * 0.045 + phase) + 0.015 * Math.sin(t * 0.11 + phase * 3));
        if (s < 0.01) return;
        // pushed downwind, in gusts, shuddering when it blows hard
        double gust = 0.6 + 0.4 * Math.sin(t * 0.19 + phase) * Math.sin(t * 0.047 + phase2);
        double lean = Math.min(0.75, s * 0.38 * gust) + s * s * 0.05 * Math.sin(t * (0.35 + 0.4 * s) + phase * 5);
        turnAbout(p, ax, ay, az, -wind.z(), 0, wind.x(), lean);
    }

    /**
     * Run through on a branch, a body can only turn on it, as on an axle: out in the wind the gusts turn it, and its
     * arms and legs swing downwind, each in its own time. On a still day, or under cover, it hardly moves at all.
     */
    private static void skewered(double[][] p, Ragdoll.Shape shape, double ax, double ay, double az, Vec3 pivot, CorpseEntity body, float partial) {
        long seed = body.getUUID().getLeastSignificantBits();
        double t = body.level().getGameTime() + partial;
        double phase = (seed & 1023) / 1023.0 * Math.PI * 2, phase2 = ((seed >> 20) & 1023) / 1023.0 * Math.PI * 2;
        Wind.Now wind = Wind.now(body.level());
        double s = Wind.strengthAt(body.level(), wind, pivot);
        double a = Math.toRadians(body.getYRot());
        double kx = -Math.sin(a), kz = Math.cos(a); // along the branch
        double gust = 0.6 + 0.4 * Math.sin(t * 0.19 + phase) * Math.sin(t * 0.047 + phase2);
        // turned on the branch by the wind across it (its legs blown downwind), and a slow settling either way
        double across = wind.x() * kz - wind.z() * kx;
        double roll = 0.02 * Math.sin(t * 0.031 + phase) + across * Math.min(0.32, s * 0.2 * gust) + s * s * 0.025 * Math.sin(t * (0.3 + 0.3 * s) + phase * 3);
        var way = body.way();
        boolean whole = !shape.person() || way == com.faceless.death.ImpaleWay.CHEST || way == com.faceless.death.ImpaleWay.CROWN;
        if (whole) turnAbout(p, ax, ay, az, kx, 0, kz, roll); // (on a stake, over a branch end, by the neck: they don't turn on it)
        if (!shape.person()) return;
        // arms and legs swing downwind from the shoulder and the hip (or, still, just barely stir)
        double wx = s > 0.01 ? wind.x() : kz, wz = s > 0.01 ? wind.z() : -kx;
        int[][] limbs = {{Ragdoll.FOOT_L, Ragdoll.HIP_L}, {Ragdoll.FOOT_R, Ragdoll.HIP_R}, {Ragdoll.HAND_L, Ragdoll.SH_L}, {Ragdoll.HAND_R, Ragdoll.SH_R}};
        for (int i = 0; i < limbs.length; i++) {
            if (i >= 2 && !shape.arms) break; // (folded arms stay folded)
            int end = limbs[i][0], joint = limbs[i][1];
            double ph = phase + i * 1.7;
            double swing = 0.025 * Math.sin(t * (0.043 + i * 0.006) + ph) + Math.min(0.5, s * (i < 2 ? 0.3 : 0.38) * gust)
                    + s * 0.07 * Math.sin(t * (0.37 + 0.11 * i) + ph * 2);
            turnOne(p, end, p[0][joint], p[1][joint], p[2][joint], -wz, 0, wx, swing);
        }
        // and the head nods on the chest (not with a branch through it, or the neck)
        if (way == com.faceless.death.ImpaleWay.STAKE || way == com.faceless.death.ImpaleWay.THROAT) return;
        double nod = 0.03 * Math.sin(t * 0.027 + phase2) + Math.min(0.2, s * 0.12 * gust);
        turnOne(p, Ragdoll.HEAD, (p[0][Ragdoll.SH_L] + p[0][Ragdoll.SH_R]) / 2, (p[1][Ragdoll.SH_L] + p[1][Ragdoll.SH_R]) / 2,
                (p[2][Ragdoll.SH_L] + p[2][Ragdoll.SH_R]) / 2, -wz, 0, wx, nod);
    }

    /** Turns point {@code i} {@code angle} radians about the line through {@code (ax, ay, az)} along unit {@code (kx, ky, kz)}. */
    private static void turnOne(double[][] p, int i, double ax, double ay, double az, double kx, double ky, double kz, double angle) {
        double l = Math.sqrt(kx * kx + ky * ky + kz * kz);
        if (l < 1e-6) return;
        kx /= l; ky /= l; kz /= l;
        double c = Math.cos(angle), s = Math.sin(angle);
        double vx = p[0][i] - ax, vy = p[1][i] - ay, vz = p[2][i] - az;
        double cx = ky * vz - kz * vy, cy = kz * vx - kx * vz, cz = kx * vy - ky * vx;
        double dot = kx * vx + ky * vy + kz * vz;
        p[0][i] = ax + vx * c + cx * s + kx * dot * (1 - c);
        p[1][i] = ay + vy * c + cy * s + ky * dot * (1 - c);
        p[2][i] = az + vz * c + cz * s + kz * dot * (1 - c);
    }

    private static final ResourceLocation BARK = com.faceless.Faceless.id("textures/block/spindly_bark.png");

    /** Blood: wet and red while it's fresh, going dark and dry over a couple of days. On the wood of a branch, or on clothes. */
    private static int[] blood(CorpseEntity body, boolean wood) {
        double dry = Mth.clamp((body.level().getGameTime() - body.died() - 4000) / 44000.0, 0, 1);
        int[] fresh = wood ? new int[] {176, 18, 12} : new int[] {122, 9, 8};
        int[] old = wood ? new int[] {124, 32, 22} : new int[] {78, 21, 15};
        return new int[] {(int) Mth.lerp(dry, fresh[0], old[0]), (int) Mth.lerp(dry, fresh[1], old[1]), (int) Mth.lerp(dry, fresh[2], old[2])};
    }

    /**
     * The branch's point, out through them: out of a person's chest (a creature's side), a hand's breadth and more,
     * tapering sharp, and red with their blood. {@code at}: where it goes through them (relative to the body).
     */
    private static void spike(CorpseEntity body, Ragdoll.Shape shape, double scale, CorpseEntity.Built info, double[] at, PoseStack ps,
                              MultiBufferSource buffers, int light) {
        double a = Math.toRadians(body.getYRot());
        double[] k = {-Math.sin(a), 0, Math.cos(a)};
        double surface = shape.person() ? shape.torsoR * scale : info.w() / 2.0;
        double from = Math.max(0.04, surface - 0.03), to = surface + 0.42, half = 0.118;
        double[] up = {0, 1, 0}, across = {k[2], 0, -k[0]};
        double[][] sides = {up, across, {0, -1, 0}, {-across[0], 0, -across[2]}};
        double[] base = {at[0] + k[0] * from, at[1], at[2] + k[2] * from};
        double[] tip = {at[0] + k[0] * to, at[1] - 0.012, at[2] + k[2] * to};
        double[][] corner = new double[4][];
        for (int i = 0; i < 4; i++) {
            double[] d1 = sides[i], d2 = sides[(i + 1) % 4];
            corner[i] = new double[] {base[0] + (d1[0] + d2[0]) * half, base[1] + (d1[1] + d2[1]) * half, base[2] + (d1[2] + d2[2]) * half};
        }
        int[] c = blood(body, true);
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(BARK));
        PoseStack.Pose pose = ps.last();
        for (int i = 0; i < 4; i++) {
            double[] p0 = corner[i], p1 = corner[(i + 1) % 4], n = sides[(i + 1) % 4];
            float u0 = 0.375f + i * 0.125f, u1 = u0 + 0.125f;
            vert(vc, pose, p0[0], p0[1], p0[2], c[0], c[1], c[2], u0, 0f, light, (float) n[0], (float) n[1], (float) n[2]);
            vert(vc, pose, p1[0], p1[1], p1[2], c[0], c[1], c[2], u1, 0f, light, (float) n[0], (float) n[1], (float) n[2]);
            vert(vc, pose, tip[0], tip[1], tip[2], c[0], c[1], c[2], (u0 + u1) / 2, 0.45f, light, (float) n[0], (float) n[1], (float) n[2]);
            vert(vc, pose, tip[0], tip[1], tip[2], c[0], c[1], c[2], (u0 + u1) / 2, 0.45f, light, (float) n[0], (float) n[1], (float) n[2]);
        }
    }

    /**
     * Blood from where the branch went through a person: soaked round the wound front and back, and run down the
     * front of their shirt.
     */
    private static void wound(CorpseEntity body, Ragdoll.Shape shape, double scale, Ragdoll.Frame f, double[] at, PoseStack ps,
                              MultiBufferSource buffers, int light) {
        if (shape != Ragdoll.Shape.PERSON && shape != Ragdoll.Shape.HUMANOID) return;
        double[] r = f.right(), u = f.up(), b = f.back();
        double out = (shape.torsoR + 0.25) * scale + 0.004;
        java.util.Random rr = new java.util.Random(body.getUUID().getMostSignificantBits());
        int[] c = blood(body, false);
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE));
        PoseStack.Pose pose = ps.last();
        for (int side = 0; side < 2; side++) {
            double[] n = side == 0 ? new double[] {-b[0], -b[1], -b[2]} : b;
            double[] o = {at[0] + n[0] * out, at[1] + n[1] * out, at[2] + n[2] * out};
            double[] rs = side == 0 ? r : new double[] {-r[0], -r[1], -r[2]}; // (seen from behind, its right is on the left)
            double big = side == 0 ? 1 : 0.7;
            decal(vc, pose, o, rs, u, n, -0.075 * big, 0.065 * big, 0.075 * big, -0.07 * big, c, light);
            for (int i = 0; i < 6; i++) {
                double x = (rr.nextDouble() - 0.5) * 0.17 * big, y = (rr.nextDouble() - 0.5) * 0.13 * big, h = (0.018 + rr.nextDouble() * 0.028) * big;
                decal(vc, pose, o, rs, u, n, x - h, y + h, x + h, y - h, c, light);
            }
            // runs down from it, each ending in a drop
            int runs = side == 0 ? 3 + rr.nextInt(3) : 1 + rr.nextInt(2);
            for (int i = 0; i < runs; i++) {
                double x = (rr.nextDouble() - 0.5) * 0.13 * big, w = 0.011 + rr.nextDouble() * 0.017, len = (0.12 + rr.nextDouble() * 0.27) * big;
                decal(vc, pose, o, rs, u, n, x - w, -0.03, x + w, -len, c, light);
                decal(vc, pose, o, rs, u, n, x - w * 1.5, -len + w * 1.2, x + w * 1.5, -len - w * 1.6, c, light);
            }
        }
    }

    /** A flat patch of colour {@code c} on the plane through {@code o} facing {@code n}: from {@code (x0, y0)} to {@code (x1, y1)} along {@code r}, {@code u}. */
    private static void decal(VertexConsumer vc, PoseStack.Pose pose, double[] o, double[] r, double[] u, double[] n, double x0, double y0,
                              double x1, double y1, int[] c, int light) {
        double[][] q = {{x0, y0}, {x1, y0}, {x1, y1}, {x0, y1}};
        for (double[] xy : q) {
            vert(vc, pose, o[0] + r[0] * xy[0] + u[0] * xy[1], o[1] + r[1] * xy[0] + u[1] * xy[1], o[2] + r[2] * xy[0] + u[2] * xy[1],
                    c[0], c[1], c[2], 0, 0, light, (float) n[0], (float) n[1], (float) n[2]);
        }
    }

    /** Turns every point {@code angle} radians about the line through {@code (ax, ay, az)} along unit {@code (kx, ky, kz)} (Rodrigues). */
    private static void turnAbout(double[][] p, double ax, double ay, double az, double kx, double ky, double kz, double angle) {
        double c = Math.cos(angle), s = Math.sin(angle);
        for (int i = 0; i < p[0].length; i++) {
            double vx = p[0][i] - ax, vy = p[1][i] - ay, vz = p[2][i] - az;
            double cx = ky * vz - kz * vy, cy = kz * vx - kx * vz, cz = kx * vy - ky * vx;
            double dot = kx * vx + ky * vy + kz * vz;
            p[0][i] = ax + vx * c + cx * s + kx * dot * (1 - c);
            p[1][i] = ay + vy * c + cy * s + ky * dot * (1 - c);
            p[2][i] = az + vz * c + cz * s + kz * dot * (1 - c);
        }
    }

    private static Quaternionf rotation(Ragdoll.Frame f) {
        double[] r = f.right(), u = f.up(), b = f.back();
        return new Quaternionf().setFromNormalized(new Matrix3f((float) r[0], (float) r[1], (float) r[2], (float) u[0], (float) u[1], (float) u[2],
                (float) b[0], (float) b[1], (float) b[2]));
    }

    // ================================================================ people

    private record Worn(BodySkins.Skin skin, boolean masked) {}

    /** What it's drawn in: looked up now and then (a player's own skin may still be on its way), not every frame. */
    private static Worn worn(CorpseEntity body) {
        CompoundTag looks = body.looks();
        if (body.worn instanceof Worn w && body.wornFrom == looks && body.tickCount - body.wornAt < 20) return w;
        Worn now = new Worn(BodySkins.of(looks), looks.getBoolean("masked"));
        body.worn = now;
        body.wornFrom = looks;
        body.wornAt = body.tickCount;
        return now;
    }

    private void person(CorpseEntity body, Ragdoll.Shape shape, double scale, double[][] p, Ragdoll.Frame f, boolean hanged, PoseStack ps,
                        MultiBufferSource buffers, int light, int tint) {
        Worn worn = worn(body);
        BodySkins.Skin skin = worn.skin();
        PlayerModel<LivingEntity> model = skin.slim() ? slim : wide;
        model.young = false;
        model.crouching = false;
        model.riding = false;
        RagdollPose.Limbs limbs = RagdollPose.limbs(shape, scale, p, f);
        RagdollPose.apply(model, hanged ? hangedHead(body, limbs) : limbs);
        ps.pushPose();
        ps.translate(f.ox(), f.oy(), f.oz());
        ps.mulPose(rotation(f));
        float s = (float) (scale * 16);
        ps.scale(-s, -s, s);
        ps.translate(0f, (float) (-shape.hipY / 16), 0f); // its hips where the ragdoll's are
        int overlay = OverlayTexture.NO_OVERLAY;
        model.renderToBuffer(ps, buffers.getBuffer(RenderType.entityTranslucent(skin.texture())), light, overlay, tint);
        if (worn.masked()) {
            if (mask.isEmpty()) mask = new ItemStack(com.faceless.registry.ModItems.MASK.get());
            ps.pushPose();
            model.head.translateAndRotate(ps);
            CustomHeadLayer.translateToHead(ps, false);
            Minecraft.getInstance().getItemRenderer().renderStatic(mask, ItemDisplayContext.HEAD, light, overlay, ps, buffers, body.level(), 0);
            ps.popPose();
        }
        ps.popPose();
    }

    /** The rope from the branch they hang from, down to them (a noose, for a person). On a hook, the hook's in them: no rope. */
    private static void ropes(CorpseEntity body, Ragdoll.Shape shape, double scale, Ragdoll.Frame f, List<double[]> holds, double[][] p,
                              double ex, double ey, double ez, PoseStack ps, MultiBufferSource buffers, int light) {
        if (holds.isEmpty() || body.lie() == CorpseEntity.Lie.IMPALED || body.lie() == CorpseEntity.Lie.HOOKED) return;
        double[] top = holds.get(0);
        if (shape.person() && (int) top[0] == Ragdoll.HEAD) {
            noose(body, shape, scale, f, p, top, ex, ey, ez, ps, buffers, light);
            return;
        }
        double sx = 0, sy = 0, sz = 0;
        int k = 0;
        for (double[] h : holds) {
            if (h[1] != top[1] || h[2] != top[2] || h[3] != top[3]) continue;
            int i = (int) h[0];
            if (i < 0 || i >= p[0].length) continue;
            sx += p[0][i]; sy += p[1][i]; sz += p[2][i];
            k++;
        }
        if (k == 0) return;
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE));
        double[] from = tie(body, top, ex, ey, ez, top[1], top[3], vc, ps.last(), light);
        rope(vc, ps.last(), from, new double[] {sx / k, sy / k, sz / k}, 0.03f, 0.07, light);
    }

    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    private static final int ROPE = 0xFF6B5634, ROPE_DARK = 0xFF54432A;

    /** Which side of the head a hanged body's knot is on (+1 its right, -1 its left): the head lolls the other way. */
    private static int knotSide(CorpseEntity body) {
        return (body.getUUID().getMostSignificantBits() & 1) == 0 ? 1 : -1;
    }

    /** A hanged body's head: dropped forward a little, and lolled over to the side away from the knot. */
    private static RagdollPose.Limbs hangedHead(CorpseEntity body, RagdollPose.Limbs limbs) {
        float[] h = limbs.head();
        return new RagdollPose.Limbs(new float[] {h[0] + 0.18f, h[1] - 0.14f * knotSide(body)}, limbs.rightArm(), limbs.leftArm(),
                limbs.rightLeg(), limbs.leftLeg());
    }

    /**
     * Hanged: the loop drawn tight round the neck (just clear of the head), low at the throat and pulled up toward the
     * knot by one ear; the knot's coils; and the rope from there straight up to where it's wound round the branch.
     */
    private static void noose(CorpseEntity body, Ragdoll.Shape shape, double scale, Ragdoll.Frame f, double[][] p, double[] top, double ex, double ey,
                              double ez, PoseStack ps, MultiBufferSource buffers, int light) {
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE));
        PoseStack.Pose pose = ps.last();
        double[] u = f.up(), r = f.right(), b = f.back();
        double rise = (shape.neckY - shape.shY) * scale;
        double[] neck = {(p[0][Ragdoll.SH_L] + p[0][Ragdoll.SH_R]) / 2 + u[0] * rise, (p[1][Ragdoll.SH_L] + p[1][Ragdoll.SH_R]) / 2 + u[1] * rise,
                (p[2][Ragdoll.SH_L] + p[2][Ragdoll.SH_R]) / 2 + u[2] * rise};
        double half = (shape.headR + 0.55) * scale;
        int side = knotSide(body);
        // the knot: just outside the head, by the ear (a little behind it)
        double kr = side, kb = 0.35, kl = Math.sqrt(kr * kr + kb * kb);
        // the loop: squarish (so it stays clear of the head's corners), low at the throat, drawn up toward the knot
        int n = 28;
        double[][] ring = new double[n + 1][];
        for (int i = 0; i <= n; i++) {
            double a = i * Math.PI * 2 / n, cr = Math.cos(a), cb = Math.sin(a);
            double sr = Math.signum(cr) * Math.pow(Math.abs(cr), 0.35), sb = Math.signum(cb) * Math.pow(Math.abs(cb), 0.35);
            double toward = (cr * kr + cb * kb) / kl;
            double lift = half * 0.55 * (toward + 1) / 2;
            ring[i] = add(neck, r, sr * half, b, sb * half, u, lift);
        }
        for (int i = 0; i < n; i++) {
            strip(vc, pose, ring[i][0], ring[i][1], ring[i][2], ring[i + 1][0], ring[i + 1][1], ring[i + 1][2], 0.024f, i % 2 == 0 ? ROPE : ROPE_DARK, light);
        }
        double[] k0 = knot(body, shape, scale, f, p);
        // the rope pulls straight up from the knot: its coils, then the rope to the branch
        double[] k1 = {k0[0], k0[1] + 0.17, k0[2]};
        double[] tie = tie(body, top, ex, ey, ez, k1[0] + ex, k1[2] + ez, vc, pose, light);
        rope(vc, pose, k0, k1, 0.052f, 0.02, light);
        if (tie[1] > k1[1]) rope(vc, pose, k1, tie, 0.03f, 0.07, light);
    }

    /** Where a hanged body's knot is: just outside the head, by one ear (a little behind it). Relative to the body, like {@code p}. */
    private static double[] knot(CorpseEntity body, Ragdoll.Shape shape, double scale, Ragdoll.Frame f, double[][] p) {
        double[] u = f.up(), r = f.right(), b = f.back();
        double rise = (shape.neckY - shape.shY) * scale;
        double[] neck = {(p[0][Ragdoll.SH_L] + p[0][Ragdoll.SH_R]) / 2 + u[0] * rise, (p[1][Ragdoll.SH_L] + p[1][Ragdoll.SH_R]) / 2 + u[1] * rise,
                (p[2][Ragdoll.SH_L] + p[2][Ragdoll.SH_R]) / 2 + u[2] * rise};
        double half = (shape.headR + 0.55) * scale;
        return add(neck, r, knotSide(body) * (half + 0.6 * scale), b, 1.5 * scale, u, half * 0.55 + 0.4 * scale);
    }

    /**
     * Where a rope tied at {@code top} (a hold, in the world) comes down: off a branch lying on its side, from its
     * underside along it as near above {@code (wantX, wantZ)} as it reaches; off anything else, from right under it.
     * Relative to the body.
     */
    private static double[] ropeTop(CorpseEntity body, double[] top, double ex, double ey, double ez, double wantX, double wantZ) {
        BlockPos at = BlockPos.containing(top[1], top[2] + 0.01, top[3]);
        var state = body.level().getBlockState(at);
        double x = Mth.clamp(wantX, at.getX() + 0.12, at.getX() + 0.88), z = Mth.clamp(wantZ, at.getZ() + 0.12, at.getZ() + 0.88);
        if (state.hasProperty(net.minecraft.world.level.block.RotatedPillarBlock.AXIS)) {
            var axis = state.getValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS);
            if (axis == net.minecraft.core.Direction.Axis.X) return new double[] {x - ex, at.getY() - 0.03 - ey, at.getZ() + 0.5 - ez};
            if (axis == net.minecraft.core.Direction.Axis.Z) return new double[] {at.getX() + 0.5 - ex, at.getY() - 0.03 - ey, z - ez};
        }
        return new double[] {top[1] - ex, top[2] - 0.13 - ey, top[3] - ez};
    }

    /** {@code o + a*x + b*y + c*z}. */
    private static double[] add(double[] o, double[] a, double x, double[] b, double y, double[] c, double z) {
        return new double[] {o[0] + a[0] * x + b[0] * y + c[0] * z, o[1] + a[1] * x + b[1] * y + c[1] * z, o[2] + a[2] * x + b[2] * y + c[2] * z};
    }

    /**
     * Where the rope's tied: wound twice round a branch (a log lying on its side), or knotted under whatever else it
     * hangs from; as near above {@code (wantX, wantZ)} (in the world) as the branch reaches. Returns the point (relative
     * to the body) the rope comes down from.
     */
    private static double[] tie(CorpseEntity body, double[] top, double ex, double ey, double ez, double wantX, double wantZ, VertexConsumer vc,
                                PoseStack.Pose pose, int light) {
        BlockPos at = BlockPos.containing(top[1], top[2] + 0.01, top[3]);
        var state = body.level().getBlockState(at);
        double x = Mth.clamp(wantX, at.getX() + 0.12, at.getX() + 0.88), z = Mth.clamp(wantZ, at.getZ() + 0.12, at.getZ() + 0.88);
        if (state.hasProperty(net.minecraft.world.level.block.RotatedPillarBlock.AXIS)) {
            var axis = state.getValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS);
            if (axis != net.minecraft.core.Direction.Axis.Y) {
                double x0 = at.getX() - ex, y0 = at.getY() - ey, z0 = at.getZ() - ez, o = 0.03;
                for (double off : new double[] {-0.06, 0.06}) {
                    double[][] c;
                    if (axis == net.minecraft.core.Direction.Axis.X) {
                        double wx = x - ex + off;
                        c = new double[][] {{wx, y0 - o, z0 - o}, {wx, y0 + 1 + o, z0 - o}, {wx, y0 + 1 + o, z0 + 1 + o}, {wx, y0 - o, z0 + 1 + o}};
                    } else {
                        double wz = z - ez + off;
                        c = new double[][] {{x0 - o, y0 - o, wz}, {x0 - o, y0 + 1 + o, wz}, {x0 + 1 + o, y0 + 1 + o, wz}, {x0 + 1 + o, y0 - o, wz}};
                    }
                    for (int i = 0; i < 4; i++) rope(vc, pose, c[i], c[(i + 1) % 4], 0.03f, 0.07, light);
                }
                // (the rope comes down off the wraps, where it's needed along the branch)
                return ropeTop(body, top, ex, ey, ez, wantX, wantZ);
            }
        }
        // (leaves, or anything else: just a knot under it)
        double[] t1 = ropeTop(body, top, ex, ey, ez, wantX, wantZ);
        rope(vc, pose, new double[] {t1[0], t1[1] + 0.1, t1[2]}, t1, 0.05f, 0.025, light);
        return t1;
    }

    /** Rope from {@code a} to {@code b}, {@code w} thick: its strands twisting round (alternate shades every {@code twist} or so). */
    private static void rope(VertexConsumer vc, PoseStack.Pose pose, double[] a, double[] b, float w, double twist, int light) {
        double dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2];
        double l = Math.sqrt(dx * dx + dy * dy + dz * dz);
        int n = Math.max(1, (int) Math.round(l / twist));
        for (int i = 0; i < n; i++) {
            double t0 = i / (double) n, t1 = (i + 1) / (double) n;
            strip(vc, pose, a[0] + dx * t0, a[1] + dy * t0, a[2] + dz * t0, a[0] + dx * t1, a[1] + dy * t1, a[2] + dz * t1, w,
                    i % 2 == 0 ? ROPE : ROPE_DARK, light);
        }
    }

    /** A thin line of rope from a to b: two narrow strips, crossed. */
    private static void strip(VertexConsumer vc, PoseStack.Pose pose, double ax, double ay, double az, double bx, double by, double bz, float w,
                              int argb, int light) {
        double dx = bx - ax, dy = by - ay, dz = bz - az;
        double l = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (l < 1e-4) return;
        dx /= l; dy /= l; dz /= l;
        // two directions across the rope
        double e1x = dz, e1y = 0, e1z = -dx;
        double e1l = Math.sqrt(e1x * e1x + e1z * e1z);
        if (e1l < 1e-4) { e1x = 1; e1z = 0; e1l = 1; }
        e1x /= e1l; e1z /= e1l;
        double e2x = dy * e1z - dz * e1y, e2y = dz * e1x - dx * e1z, e2z = dx * e1y - dy * e1x;
        int r = (argb >> 16) & 255, g = (argb >> 8) & 255, b = argb & 255;
        for (int side = 0; side < 2; side++) {
            double ox = (side == 0 ? e1x : e2x) * w, oy = (side == 0 ? e1y : e2y) * w, oz = (side == 0 ? e1z : e2z) * w;
            float nx = (float) (side == 0 ? e2x : e1x), ny = (float) (side == 0 ? e2y : e1y), nz = (float) (side == 0 ? e2z : e1z);
            vert(vc, pose, ax - ox, ay - oy, az - oz, r, g, b, 0, 0, light, nx, ny, nz);
            vert(vc, pose, ax + ox, ay + oy, az + oz, r, g, b, 1, 0, light, nx, ny, nz);
            vert(vc, pose, bx + ox, by + oy, bz + oz, r, g, b, 1, 1, light, nx, ny, nz);
            vert(vc, pose, bx - ox, by - oy, bz - oz, r, g, b, 0, 1, light, nx, ny, nz);
        }
    }

    private static void vert(VertexConsumer vc, PoseStack.Pose pose, double x, double y, double z, int r, int g, int b, float u, float v, int light,
                             float nx, float ny, float nz) {
        vc.addVertex(pose, (float) x, (float) y, (float) z).setColor(r, g, b, 255).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(pose, nx, ny, nz);
    }

    // ================================================================ everything else

    private void creature(CorpseEntity body, Ragdoll.Shape shape, double scale, CorpseEntity.Built info, double[][] p, Ragdoll.Frame f, boolean hanged,
                          float partial, PoseStack ps, MultiBufferSource buffers, int light) {
        LivingEntity puppet = puppets.computeIfAbsent(body, CorpseRenderer::makePuppet).orElse(null);
        if (puppet == null) return;
        // drawn standing up, facing north (no turn of its own): the ragdoll's frame turns it
        puppet.setYRot(180f);
        puppet.yRotO = 180f;
        puppet.yBodyRot = 180f;
        puppet.yBodyRotO = 180f;
        puppet.yHeadRot = 180f;
        puppet.yHeadRotO = 180f;
        puppet.setXRot(0f);
        puppet.xRotO = 0f;
        puppet.hurtTime = 0;
        puppet.deathTime = 0;
        puppet.setPos(body.getX(), body.getY(), body.getZ());
        EntityRenderer<? super LivingEntity> renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(puppet);
        ps.pushPose();
        ps.translate(f.ox(), f.oy(), f.oz());
        RagdollPose.Limbs limbs = null;
        double[] down = null;
        RagdollPose.Lying lying = null;
        boolean held = body.lie() == CorpseEntity.Lie.HOOKED || body.lie() == CorpseEntity.Lie.IMPALED || body.carried();
        float w = info.w(), h = info.h();
        long seed = body.getUUID().getLeastSignificantBits();
        float age = (float) (body.level().getGameTime() - body.died()) + partial;
        if (!shape.person() && !held && Ragdoll.onItsBack(shape, w, h) && age >= 0f && age < ROLL_TICKS) {
            // only just dead: it's still going over onto its back (the box is there already; this is the roll to it)
            float k = smooth(age / ROLL_TICKS), a = (1f - k) * Mth.PI * ((seed & 1) == 0 ? 1f : -1f);
            ps.translate(0, h / 2 * (Math.abs(Mth.cos(a)) - 1) + w / 2 * Math.abs(Mth.sin(a)), 0); // (over its edge, not through the ground)
            double[] b = f.back();
            ps.mulPose(new Quaternionf().rotationAxis(a, (float) b[0], (float) b[1], (float) b[2]));
        }
        ps.mulPose(rotation(f));
        if (shape.person()) {
            ps.translate(0, -shape.hipY * scale, 0); // its hips where the ragdoll's are
            limbs = RagdollPose.limbs(shape, scale, p, f);
            if (hanged) limbs = hangedHead(body, limbs);
        } else {
            ps.translate(0, -h / 2f, 0); // its middle where the box's is
            if (held) down = limp(body, f, partial);
            // lying where it fell: its legs go limp as it goes down (from the moment it died)
            else lying = new RagdollPose.Lying(f.toModel(0, -1, 0), smooth(age / LIMP_TICKS), seed, w, h);
        }
        RagdollPose.drawing(puppet, limbs, down, lying);
        try {
            renderer.render(puppet, 180f, partial, ps, buffers, light);
        } catch (RuntimeException ignored) {
            // something about this creature can't be drawn like this; leave it
        } finally {
            RagdollPose.drawing(null, null);
        }
        ps.popPose();
    }

    /** How long a flat creature takes to go over onto its back, and anything to go limp, as it dies (ticks). */
    private static final float ROLL_TICKS = 9f, LIMP_TICKS = 12f;

    private static float smooth(float t) {
        t = Mth.clamp(t, 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    /**
     * Which way an animal's legs hang, in its model's terms: straight down, swinging back and to the side as whoever
     * carries it moves.
     */
    private static double[] limp(CorpseEntity body, Ragdoll.Frame f, float partial) {
        double dx = 0, dy = -1, dz = 0;
        if (body.carried() && body.carrier() instanceof LivingEntity by) {
            double a = Math.toRadians(Mth.rotLerp(partial, by.yBodyRotO, by.yBodyRot));
            double swingF = Mth.lerp(partial, body.swingFo, body.swingF), swingS = Mth.lerp(partial, body.swingSo, body.swingS);
            dx = -Math.sin(a) * swingF * 0.9 - Math.cos(a) * swingS * 0.9;
            dz = Math.cos(a) * swingF * 0.9 - Math.sin(a) * swingS * 0.9;
        } else if (!body.carried()) {
            // hung up out in the wind, they swing downwind
            Wind.Now wind = Wind.now(body.level());
            double s = Wind.strengthAt(body.level(), wind, body.position().add(0, 1, 0));
            long seed = body.getUUID().getLeastSignificantBits();
            double t = body.level().getGameTime() + partial, phase = (seed & 1023) / 1023.0 * Math.PI * 2;
            double lean = Math.min(0.45, s * 0.28 * (0.6 + 0.4 * Math.sin(t * 0.19 + phase))) + s * 0.05 * Math.sin(t * 0.41 + phase * 2);
            dx = wind.x() * lean;
            dz = wind.z() * lean;
        }
        return f.toModel(dx, dy, dz);
    }

    /** A stand-in for what died, made from how it looked (never in the world, only drawn). */
    private static Optional<LivingEntity> makePuppet(CorpseEntity body) {
        try {
            EntityType<?> type = EntityType.byString(body.kind()).orElse(null);
            if (type == null) return Optional.empty();
            Entity e = type.create(body.level());
            if (!(e instanceof LivingEntity living)) return Optional.empty();
            CompoundTag data = body.looks().getCompound("data").copy();
            try {
                living.load(data);
            } catch (RuntimeException ignored) {
                // whatever it could read
            }
            living.setSilent(true);
            living.setNoGravity(true);
            living.walkAnimation.setSpeed(0f);
            return Optional.of(living);
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    // ================================================================ tinting a creature's own drawing

    /** Every buffer, with its colours multiplied by {@code tint}. */
    private record Tinted(MultiBufferSource inner, int tint) implements MultiBufferSource {
        @Override
        public VertexConsumer getBuffer(RenderType type) {
            return new TintedConsumer(inner.getBuffer(type), tint);
        }
    }

    private record TintedConsumer(VertexConsumer inner, int tint) implements VertexConsumer {
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            inner.addVertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            inner.setColor(r * FastColor.ARGB32.red(tint) / 255, g * FastColor.ARGB32.green(tint) / 255,
                    b * FastColor.ARGB32.blue(tint) / 255, a);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            inner.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            inner.setUv1(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            inner.setUv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            inner.setNormal(x, y, z);
            return this;
        }
    }
}
