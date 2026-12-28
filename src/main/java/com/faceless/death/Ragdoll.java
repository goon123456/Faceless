package com.faceless.death;

import com.faceless.Faceless;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A body that falls the way a body falls. Points (hips, shoulders, head, hands and feet; or the eight corners of a
 * creature) joined by sticks that keep them apart the way bones do, pulled down by gravity, stopped by the ground
 * and walls, dragging to a stop where they land (Verlet integration: no speeds, only where each point is now and
 * where it was a moment ago). Hanging bodies hang from a rope; impaled ones are held at the hips.
 *
 * It runs on the server, in the body's own tick, and every player is sent the same points (see CorpseEntity): they
 * all see the same fall and the same body. Points are kept relative to an origin near the body (sent with them);
 * once it has settled it sleeps, only checking now and then that the ground is still under it.
 */
public final class Ragdoll {
    /** Mobs (beyond the usual ones) that fall like a person: arms, legs and a head. */
    public static final TagKey<EntityType<?>> PERSON_SHAPED = TagKey.create(Registries.ENTITY_TYPE, Faceless.id("ragdoll_person"));

    /** A person's points. */
    public static final int HIP_L = 0, HIP_R = 1, SH_L = 2, SH_R = 3, HEAD = 4, HAND_L = 5, HAND_R = 6, FOOT_L = 7, FOOT_R = 8;

    /**
     * How a body's built, in its model's pixels (standing: x to its right, y up from its feet): where its hips,
     * shoulders, neck and head are, how long its arms and legs, how thick. {@code height}: head to toe.
     */
    public enum Shape {
        /** A player, or a person with a skin (drawn 15/16 size, like players). */
        PERSON(32, 1.9, 12, 5, 22, 24, 28, 4, 10, 12, 2, 2, true),
        /** Zombies, skeletons, piglins: built like a person. */
        HUMANOID(32, 1.9, 12, 5, 22, 24, 28, 4, 10, 12, 2, 2, true),
        /** Villagers, traders, witches: a big head, and arms folded in front of them. */
        VILLAGER(34, 2, 12, 4, 22, 24, 29, 4.5, 8, 12, 2, 3, false),
        /** Illagers (and zombie villagers): a villager's head, a person's arms. */
        ILLAGER(34, 2, 12, 5, 22, 24, 29, 4.5, 10, 12, 2, 2.5, true),
        /** Endermen: long arms and legs. */
        ENDERMAN(47, 2, 30, 5, 37, 39, 43, 4, 28, 30, 1, 2, true),
        /** Anything else: a box, that tips over. */
        BOX(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, false);

        public final double height, hipHalf, hipY, shHalf, shY, neckY, headY, headR, armLen, legLen, limbR, torsoR;
        public final boolean arms;

        Shape(double height, double hipHalf, double hipY, double shHalf, double shY, double neckY, double headY, double headR, double armLen,
              double legLen, double limbR, double torsoR, boolean arms) {
            this.height = height; this.hipHalf = hipHalf; this.hipY = hipY; this.shHalf = shHalf; this.shY = shY; this.neckY = neckY;
            this.headY = headY; this.headR = headR; this.armLen = armLen; this.legLen = legLen; this.limbR = limbR; this.torsoR = torsoR;
            this.arms = arms;
        }

        public boolean person() {
            return this != BOX;
        }
    }

    /** How something that died is built. */
    public static Shape shapeOf(LivingEntity e) {
        if (e instanceof net.minecraft.world.entity.player.Player) return Shape.PERSON;
        if (e instanceof net.minecraft.world.entity.npc.AbstractVillager || e instanceof net.minecraft.world.entity.monster.Witch) return Shape.VILLAGER;
        if (e instanceof net.minecraft.world.entity.monster.AbstractIllager || e instanceof net.minecraft.world.entity.monster.ZombieVillager) {
            return Shape.ILLAGER;
        }
        if (e instanceof net.minecraft.world.entity.monster.EnderMan) return Shape.ENDERMAN;
        if (e instanceof net.minecraft.world.entity.monster.Zombie || e instanceof net.minecraft.world.entity.monster.AbstractSkeleton
                || e instanceof net.minecraft.world.entity.monster.piglin.AbstractPiglin || e instanceof net.minecraft.world.entity.monster.Giant
                || e.getType().is(PERSON_SHAPED)) {
            return Shape.HUMANOID;
        }
        return Shape.BOX;
    }

    /** Flat creatures (wider than they're tall: a spider, a fish, a turtle) die on their backs, legs in the air. */
    public static boolean onItsBack(Shape shape, double w, double h) {
        return shape == Shape.BOX && h < w * 0.75;
    }

    public final Shape shape;
    /** Blocks per model pixel (a person); a creature's box (blocks). */
    public final double scale, boxW, boxH, boxL;
    public final int n;
    /** Where the points are measured from (moved now and then, so they never get far from it). */
    double ox, oy, oz;
    final double[] x, y, z, px, py, pz;
    private final double[] rad;
    private final boolean[] touching;
    /** Pinned fast (a body run through on a branch): the world doesn't push these about, whatever they're inside. */
    private final boolean[] pinned;
    /** How light each point is (1 / its weight): a hand or a foot is flung about by the body, the chest isn't by a hand. */
    private final double[] light;
    /** How fast each point was falling, just before the ground stopped it (for the bounce). */
    private final double[] falling;

    private int nc;
    private int[] ca = new int[48], cb = new int[48];
    private double[] cmin = new double[48], cmax = new double[48];
    /** Points held by a rope (or pinned, length 0) to a fixed place in the world. */
    private int nh;
    private final int[] hi = new int[8];
    private final double[] hx = new double[8], hy = new double[8], hz = new double[8], hlen = new double[8];

    private boolean asleep;
    /** Ticks in a row it's hardly moved at all, and ticks in a row it's only moved slowly. */
    private int still, slow;
    private int age;
    /** Where the points were when this tick began, and when they were last sent (see {@link #worthSending}). */
    private final double[] sx, sy, sz, tx, ty, tz;
    /** Asleep: the blocks around it as they were when it was last found to be lying still on them, and how many looks ago. */
    @javax.annotation.Nullable private long[] restCells;
    @javax.annotation.Nullable private BlockState[] restStates;
    private int looks;
    private final Long2ObjectOpenHashMap<List<AABB>> shapes = new Long2ObjectOpenHashMap<>();

    private Ragdoll(Shape shape, double scale, double boxW, double boxH, double boxL, double ox, double oy, double oz) {
        this.shape = shape;
        this.scale = scale;
        this.boxW = boxW;
        this.boxH = boxH;
        this.boxL = boxL;
        this.n = shape == Shape.BOX ? 8 : 9;
        this.ox = ox;
        this.oy = oy;
        this.oz = oz;
        x = new double[n]; y = new double[n]; z = new double[n];
        px = new double[n]; py = new double[n]; pz = new double[n];
        rad = new double[n];
        touching = new boolean[n];
        pinned = new boolean[n];
        light = new double[n];
        falling = new double[n];
        sx = new double[n]; sy = new double[n]; sz = new double[n];
        tx = new double[n]; ty = new double[n]; tz = new double[n];
        java.util.Arrays.fill(tx, Double.NaN);
        java.util.Arrays.fill(light, 1);
    }

    // ================================================================ building one

    /** Facing {@code yawDeg}: its right, up and back, in the world. */
    private static double[] basis(double yawDeg) {
        double a = Math.toRadians(yawDeg);
        double s = Math.sin(a), c = Math.cos(a);
        return new double[] {-c, 0, -s, 0, 1, 0, s, 0, -c};
    }

    private void put(int i, double[] b, double lx, double ly, double lz) {
        x[i] = lx * b[0] + ly * b[3] + lz * b[6];
        y[i] = lx * b[1] + ly * b[4] + lz * b[7];
        z[i] = lx * b[2] + ly * b[5] + lz * b[8];
    }

    /**
     * Something {@code height} blocks tall (and {@code width} wide), standing with its feet at {@code (fx, fy, fz)},
     * facing {@code yawDeg}. Upside down: a creature hung by its feet.
     */
    public static Ragdoll standing(Shape shape, double width, double height, double yawDeg, double fx, double fy, double fz, boolean upsideDown) {
        if (shape == Shape.BOX) return box(width, height, yawDeg, fx, fy, fz, upsideDown);
        double k = shape == Shape.PERSON ? 0.9375 / 16 : height / shape.height;
        Ragdoll rd = new Ragdoll(shape, k, 0, 0, 0, fx, fy, fz);
        double[] b = basis(yawDeg);
        if (upsideDown) {
            // hung by the feet: turned over head first (about its own left-right line, so it's still the right way round)
            for (int i = 3; i < 9; i++) b[i] = -b[i];
        }
        Shape s = shape;
        rd.put(HIP_L, b, -s.hipHalf * k, s.hipY * k, 0);
        rd.put(HIP_R, b, s.hipHalf * k, s.hipY * k, 0);
        rd.put(SH_L, b, -s.shHalf * k, s.shY * k, 0);
        rd.put(SH_R, b, s.shHalf * k, s.shY * k, 0);
        rd.put(HEAD, b, 0, s.headY * k, 0);
        if (s.arms) {
            rd.put(HAND_L, b, -s.shHalf * k, (s.shY - s.armLen) * k, 0);
            rd.put(HAND_R, b, s.shHalf * k, (s.shY - s.armLen) * k, 0);
        } else {
            // folded in front of them
            rd.put(HAND_L, b, -2 * k, (s.shY - 5) * k, -4 * k);
            rd.put(HAND_R, b, 2 * k, (s.shY - 5) * k, -4 * k);
        }
        rd.put(FOOT_L, b, -s.hipHalf * k, (s.hipY - s.legLen) * k, 0);
        rd.put(FOOT_R, b, s.hipHalf * k, (s.hipY - s.legLen) * k, 0);
        for (int i = 0; i < 9; i++) {
            rd.rad[i] = (i == HEAD ? s.headR : i <= SH_R ? s.torsoR : s.limbR) * k;
            rd.light[i] = i == HEAD ? 1.6 : i <= SH_R ? 1 : 2.6;
        }
        // the chest and hips: one solid piece
        rd.rigid(HIP_L, HIP_R); rd.rigid(SH_L, SH_R); rd.rigid(HIP_L, SH_L); rd.rigid(HIP_R, SH_R); rd.rigid(HIP_L, SH_R); rd.rigid(HIP_R, SH_L);
        // the head lolls, but not right round
        rd.range(HEAD, SH_L, 0.8, 1.08); rd.range(HEAD, SH_R, 0.8, 1.08); rd.range(HEAD, HIP_L, 0.76, 1.0); rd.range(HEAD, HIP_R, 0.76, 1.0);
        rd.rigid(HAND_L, SH_L); rd.rigid(HAND_R, SH_R);
        if (s.arms) {
            // arms swing from the shoulder, but not through the chest
            rd.range(HAND_L, SH_R, 0.42, 9); rd.range(HAND_R, SH_L, 0.42, 9);
            rd.range(HAND_L, HIP_L, 0.3, 30); rd.range(HAND_R, HIP_R, 0.3, 30);
        } else {
            // folded arms don't move
            rd.rigid(HAND_L, SH_R); rd.rigid(HAND_R, SH_L); rd.rigid(HAND_L, HIP_L); rd.rigid(HAND_R, HIP_R);
        }
        // legs swing from the hip, forward or back (not up through the chest), and don't pass through each other
        rd.rigid(FOOT_L, HIP_L); rd.rigid(FOOT_R, HIP_R);
        rd.range(FOOT_L, SH_L, 0.52, 1.0); rd.range(FOOT_R, SH_R, 0.52, 1.0);
        rd.range(FOOT_L, HIP_R, 0.9, 1.6); rd.range(FOOT_R, HIP_L, 0.9, 1.6);
        rd.range(FOOT_L, FOOT_R, 0.25, 6);
        rd.still();
        return rd;
    }

    /**
     * The corners of a creature's box (as {@link #box} numbers them) with its bottom middle at {@code b} and its right,
     * up and back along the given unit directions: {x[], y[], z[]} in the world.
     */
    public static double[][] boxPoints(double w, double h, double[] b, double[] right, double[] up, double[] back) {
        double[][] p = new double[3][8];
        for (int i = 0; i < 8; i++) {
            double lx = (i & 1) != 0 ? w / 2 : -w / 2, ly = (i & 2) != 0 ? h : 0, lz = (i & 4) != 0 ? w / 2 : -w / 2;
            for (int c = 0; c < 3; c++) p[c][i] = b[c] + right[c] * lx + up[c] * ly + back[c] * lz;
        }
        return p;
    }

    /** A creature's box. Corner bits: 1 its right, 2 its top, 4 its back. */
    private static Ragdoll box(double w, double h, double yawDeg, double fx, double fy, double fz, boolean upsideDown) {
        double len = w;
        Ragdoll rd = new Ragdoll(Shape.BOX, 0, w, h, len, fx, fy, fz);
        double[] b = basis(yawDeg);
        for (int i = 0; i < 8; i++) {
            boolean top = (i & 2) != 0;
            rd.put(i, b, (i & 1) != 0 ? w / 2 : -w / 2, top != upsideDown ? h : 0, (i & 4) != 0 ? len / 2 : -len / 2);
            rd.rad[i] = 0.03;
        }
        for (int i = 0; i < 8; i++) for (int j = i + 1; j < 8; j++) rd.rigid(i, j);
        rd.still();
        return rd;
    }

    private void still() {
        System.arraycopy(x, 0, px, 0, n);
        System.arraycopy(y, 0, py, 0, n);
        System.arraycopy(z, 0, pz, 0, n);
    }

    private void rigid(int a, int b) {
        range(a, b, 1, 1);
    }

    /** Points {@code a} and {@code b} kept between {@code min} and {@code max} times as far apart as they are now. */
    private void range(int a, int b, double min, double max) {
        if (nc == ca.length) {
            ca = java.util.Arrays.copyOf(ca, nc * 2); cb = java.util.Arrays.copyOf(cb, nc * 2);
            cmin = java.util.Arrays.copyOf(cmin, nc * 2); cmax = java.util.Arrays.copyOf(cmax, nc * 2);
        }
        double d = Math.sqrt(sq(x[b] - x[a]) + sq(y[b] - y[a]) + sq(z[b] - z[a]));
        ca[nc] = a; cb[nc] = b; cmin[nc] = d * min; cmax[nc] = d * max;
        nc++;
    }

    // ================================================================ setting it going

    /** Sets point {@code i} moving (blocks per tick). */
    public void push(int i, double vx, double vy, double vz) {
        px[i] = x[i] - vx * STEP;
        py[i] = y[i] - vy * STEP;
        pz[i] = z[i] - vz * STEP;
        wake();
    }

    /** Sets the whole body moving. */
    public void pushAll(double vx, double vy, double vz) {
        for (int i = 0; i < n; i++) push(i, (x[i] - px[i]) / STEP + vx, (y[i] - py[i]) / STEP + vy, (z[i] - pz[i]) / STEP + vz);
    }

    /**
     * How it goes down, the moment it dies: toppling the way {@code dx, dz} points (a unit direction across the ground),
     * its knees giving, arms flung about a little.
     */
    public void collapse(double dx, double dz, RandomSource r) {
        if (shape == Shape.BOX) {
            if (onItsBack(shape, boxW, boxH)) return; // (flat: it went over onto its back as it died; see onItsBack)
            // an animal goes over onto its side: whichever side is nearer the way it was pushed
            double rx = x[1] - x[0], rz = z[1] - z[0];
            double rl = Math.sqrt(rx * rx + rz * rz);
            if (rl < 1e-6) return;
            rx /= rl;
            rz /= rl;
            double side = rx * dx + rz * dz;
            if (Math.abs(side) < 0.05) side = r.nextBoolean() ? 1 : -1;
            dx = rx * Math.signum(side);
            dz = rz * Math.signum(side);
            // just enough to carry its middle over the edge it tips on (a little more, so it goes): it falls, it doesn't roll
            double lift = Math.sqrt(boxW * boxW + boxH * boxH) / 2 - boxH / 2;
            // (a squat, square one, like a pig, has to be shoved harder: it rocks back onto its feet otherwise)
            double squat = Mth.clamp((1.3 - boxH / boxW) / 0.5, 0, 1);
            double spin = Math.sqrt(2 * GRAVITY * lift / ((boxW * boxW + boxH * boxH) / 3)) * (2.2 + 1.1 * squat);
            for (int i = 0; i < 8; i++) {
                double f = (i & 2) != 0 ? spin * boxH : 0;
                push(i, dx * f + (r.nextDouble() - 0.5) * 0.01, 0, dz * f + (r.nextDouble() - 0.5) * 0.01);
            }
            return;
        }
        double k = scale * 16;
        // the knees go, the top pitches over the way it was pushed, a little twist one way or the other, arms flung
        double tw = (r.nextDouble() - 0.5) * 0.08 * k, sx = -dz, sz = dx; // (sideways: the twist)
        push(HEAD, dx * 0.16 * k + sx * tw, -0.02, dz * 0.16 * k + sz * tw);
        push(SH_L, dx * 0.13 * k + sx * tw, -0.01, dz * 0.13 * k + sz * tw);
        push(SH_R, dx * 0.13 * k - sx * tw, -0.01, dz * 0.13 * k - sz * tw);
        push(HIP_L, -dx * 0.03 * k, -0.07 * k, -dz * 0.03 * k);
        push(HIP_R, -dx * 0.03 * k, -0.07 * k, -dz * 0.03 * k);
        for (int i : new int[] {HAND_L, HAND_R}) {
            push(i, dx * 0.1 * k + (r.nextDouble() - 0.5) * 0.25 * k, (r.nextDouble() - 0.2) * 0.14 * k,
                    dz * 0.1 * k + (r.nextDouble() - 0.5) * 0.25 * k);
        }
        for (int i : new int[] {FOOT_L, FOOT_R}) push(i, -dx * 0.05 * k + (r.nextDouble() - 0.5) * 0.06, 0, -dz * 0.05 * k + (r.nextDouble() - 0.5) * 0.06);
    }

    /**
     * A blow (or a shove) at {@code (wx, wy, wz)} in the world, of {@code (vx, vy, vz)}: the part nearest it takes it
     * all, the rest of the body only what's passed on through the joints (so a kick to the leg swings the leg).
     */
    public void hit(double wx, double wy, double wz, double vx, double vy, double vz) {
        double best = Double.MAX_VALUE;
        double[] d2 = new double[n];
        for (int i = 0; i < n; i++) {
            d2[i] = sq(ox + x[i] - wx) + sq(oy + y[i] - wy) + sq(oz + z[i] - wz);
            best = Math.min(best, d2[i]);
        }
        for (int i = 0; i < n; i++) {
            // (from where it's nearest the blow, fading over a foot or two)
            double f = Math.max(0.2, Math.exp(-(d2[i] - best) / 0.3));
            push(i, (x[i] - px[i]) / STEP + vx * f, (y[i] - py[i]) / STEP + vy * f, (z[i] - pz[i]) / STEP + vz * f);
        }
    }

    /** Holds point {@code i} within {@code len} of a fixed place in the world (0: pinned there). */
    public void hold(int i, double wx, double wy, double wz, double len) {
        if (nh == hi.length) return;
        hi[nh] = i; hx[nh] = wx; hy[nh] = wy; hz[nh] = wz; hlen[nh] = len;
        nh++;
        if (len == 0) pinned[i] = true;
        wake();
    }

    /** Holds point {@code i} where it is now. */
    public void pin(int i) {
        hold(i, ox + x[i], oy + y[i], oz + z[i], 0);
    }

    /** Holds point {@code i} by a rope from {@code (wx, wy, wz)}, as long as it is now. */
    public void rope(int i, double wx, double wy, double wz) {
        hold(i, wx, wy, wz, Math.sqrt(sq(ox + x[i] - wx) + sq(oy + y[i] - wy) + sq(oz + z[i] - wz)));
    }

    /** Lets go of everything holding it up (the rope's cut, the branch is gone). */
    public void letGo() {
        nh = 0;
        java.util.Arrays.fill(pinned, false);
        wake();
    }

    public boolean held() {
        return nh > 0;
    }

    /** Where it's held from (the first rope, or pin), or null. */
    public double[] holdPoint() {
        return nh == 0 ? null : new double[] {hx[0], hy[0], hz[0]};
    }

    /** Where its points are now, in the world: {x[], y[], z[]}. */
    public double[][] points() {
        double[][] p = new double[3][n];
        for (int i = 0; i < n; i++) {
            p[0][i] = ox + x[i];
            p[1][i] = oy + y[i];
            p[2][i] = oz + z[i];
        }
        return p;
    }

    /**
     * Puts every point where {@code p} says (in the world: {x[], y[], z[]}), standing still: a body taken off someone's
     * shoulder, just as it lay there. (The same build as this one, or nothing happens.)
     */
    public void place(double[][] p) {
        if (p == null || p.length != 3 || p[0].length != n) return;
        for (int i = 0; i < n; i++) {
            x[i] = p[0][i] - ox;
            y[i] = p[1][i] - oy;
            z[i] = p[2][i] - oz;
        }
        still();
        wake();
    }

    /** Moves the whole body (it's been carried, or set down somewhere else). */
    public void moveTo(double nx, double ny, double nz) {
        ox = nx; oy = ny; oz = nz;
    }

    // ================================================================ moving

    /** Two small steps a tick, each settling the sticks, the ropes and the world eight times over. */
    private static final double STEP = 0.5, GRAVITY = 0.08, DRAG = 0.995, FRICTION = 0.3, BOUNCE = 0.28;
    private static final int ITERATIONS = 8;

    /**
     * The sticks pull against each other a little, enough that some bodies would never quite come to rest (they'd creep
     * round and round on the spot): one that's only moved slowly for this long is eased to a stop, over this long.
     */
    private static final double SLOW = 0.03;
    private static final int SLOW_FOR = 30, EASE = 24;

    private void wake() {
        asleep = false;
        still = slow = 0;
        restCells = null;
    }

    /** One tick. True if it moved (and everyone should see it): false while it lies still. */
    public boolean tick(Level level) {
        age++;
        if (asleep) {
            if (age % 20 != 0) return false;
            // asleep: just a look every second, in case the ground under it has gone (nothing to work out if every block
            // around it is just as it was; and now and then all of it anyway)
            if (restCells != null && ++looks % 15 != 0 && restsAsBefore(level)) return false;
            shapes.clear();
            remember();
            step(level);
            step(level);
            if (moved() > 0.01) {
                wake();
                return true;
            }
            System.arraycopy(sx, 0, x, 0, n); System.arraycopy(sy, 0, y, 0, n); System.arraycopy(sz, 0, z, 0, n);
            still();
            restOn(level);
            return false;
        }
        shapes.clear();
        remember();
        step(level);
        step(level);
        double m = moved();
        rebase();
        still = m < 0.002 ? still + 1 : 0;
        slow = m < SLOW ? slow + 1 : 0;
        if (still >= 12 || slow >= SLOW_FOR + EASE) asleep = true;
        if (asleep && shape == Shape.BOX && nh == 0 && shoves < 3 && !onItsBack(shape, boxW, boxH) && upright() > 0.85) {
            // it rocked back onto its feet (or never went over): over it goes, a little further round
            shoves++;
            double a = level.getRandom().nextDouble() * Math.PI * 2;
            collapse(Math.cos(a), Math.sin(a), level.getRandom());
        }
        return true;
    }

    /** How many times a creature that stayed on its feet has been sent over again. */
    private int shoves;

    /** A creature's box: how straight up it's standing (1 on its feet .. 0 on its side .. -1 on its back). */
    private double upright() {
        double ux = 0, uy = 0, uz = 0;
        for (int i = 0; i < 8; i++) {
            double su = (i & 2) != 0 ? 1 : -1;
            ux += su * x[i];
            uy += su * y[i];
            uz += su * z[i];
        }
        double l = Math.sqrt(ux * ux + uy * uy + uz * uz);
        return l < 1e-9 ? 1 : uy / l;
    }

    /** Settles it at once (a body found long after it fell), up to {@code ticks} ticks. */
    public void settle(Level level, int ticks) {
        for (int t = 0; t < ticks && !asleep; t++) tick(level);
    }

    public boolean asleep() {
        return asleep;
    }

    private void remember() {
        System.arraycopy(x, 0, sx, 0, n); System.arraycopy(y, 0, sy, 0, n); System.arraycopy(z, 0, sz, 0, n);
    }

    /** Remembers every block looked at just now, holding it up (or not in its way). */
    private void restOn(Level level) {
        restCells = shapes.keySet().toLongArray();
        restStates = new BlockState[restCells.length];
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int i = 0; i < restCells.length; i++) restStates[i] = level.getBlockState(at.set(restCells[i]));
    }

    private boolean restsAsBefore(Level level) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int i = 0; i < restCells.length; i++) if (level.getBlockState(at.set(restCells[i])) != restStates[i]) return false;
        return true;
    }

    /**
     * Whether it's moved enough since the last time this said so for anyone to see (a hair's breadth isn't worth telling
     * every player about); always, once, as it comes to rest.
     */
    public boolean worthSending() {
        boolean far = asleep || Double.isNaN(tx[0]);
        for (int i = 0; i < n && !far; i++) {
            far = Math.abs(ox + x[i] - tx[i]) + Math.abs(oy + y[i] - ty[i]) + Math.abs(oz + z[i] - tz[i]) > 0.004;
        }
        if (far) for (int i = 0; i < n; i++) { tx[i] = ox + x[i]; ty[i] = oy + y[i]; tz[i] = oz + z[i]; }
        return far;
    }

    private double moved() {
        double m = 0;
        for (int i = 0; i < n; i++) m = Math.max(m, Math.abs(x[i] - sx[i]) + Math.abs(y[i] - sy[i]) + Math.abs(z[i] - sz[i]));
        return m;
    }

    /** Keeps the points near the origin (so they can be sent small): moves the origin to the body when it's wandered off. */
    private void rebase() {
        double cx = 0, cy = 0, cz = 0;
        for (int i = 0; i < n; i++) { cx += x[i] / n; cy += y[i] / n; cz += z[i] / n; }
        if (Math.abs(cx) < 6 && Math.abs(cy) < 6 && Math.abs(cz) < 6) return;
        for (int i = 0; i < n; i++) {
            x[i] -= cx; y[i] -= cy; z[i] -= cz;
            px[i] -= cx; py[i] -= cy; pz[i] -= cz;
        }
        ox += cx; oy += cy; oz += cz;
    }

    private void step(Level level) {
        double keep = slow <= SLOW_FOR ? DRAG : DRAG * (1 - (slow - SLOW_FOR) / (double) EASE);
        for (int i = 0; i < n; i++) {
            double vx = (x[i] - px[i]) * keep, vy = (y[i] - py[i]) * keep, vz = (z[i] - pz[i]) * keep;
            px[i] = x[i]; py[i] = y[i]; pz[i] = z[i];
            falling[i] = vy;
            x[i] += vx;
            y[i] += vy - GRAVITY * STEP * STEP;
            z[i] += vz;
            touching[i] = false;
        }
        for (int it = 0; it < ITERATIONS; it++) {
            for (int c = 0; c < nc; c++) solve(c);
            for (int h = 0; h < nh; h++) holdOne(h);
            for (int i = 0; i < n; i++) if (!pinned[i]) collide(level, i);
        }
        // what's lying on the ground drags along it
        int down = 0;
        for (int i = 0; i < n; i++) {
            if (!touching[i]) continue;
            down++;
            // came down hard: it bounces a little (a limb more than the body), before it lies still
            if (falling[i] < -0.08 && shape != Shape.BOX) py[i] = y[i] + falling[i] * BOUNCE * Math.min(1.5, light[i]);
            double fr = shape == Shape.BOX ? 0.35 : FRICTION; // (an animal's a dead weight: it thuds and stops)
            px[i] = x[i] - (x[i] - px[i]) * (1 - fr);
            pz[i] = z[i] - (z[i] - pz[i]) * (1 - fr);
        }
        // a creature that's come down flat on the ground (a whole side down, tipped well over) stays down: it thuds, it
        // doesn't roll on (but one still tipping over on an edge falls freely, or it could stop balanced on the edge)
        if (shape == Shape.BOX && down >= 4 && tilt() < 0.5) {
            for (int i = 0; i < n; i++) {
                px[i] = x[i] - (x[i] - px[i]) * 0.8;
                py[i] = y[i] - (y[i] - py[i]) * 0.8;
                pz[i] = z[i] - (z[i] - pz[i]) * 0.8;
            }
        }
    }

    /** How upright a creature's box still is: 1 standing, 0 on its side, -1 upside down. */
    private double tilt() {
        double uy = 0;
        for (int i = 0; i < 8; i++) uy += ((i & 2) != 0 ? 1 : -1) * y[i];
        return Mth.clamp(uy / (4 * boxH), -1, 1);
    }

    private void solve(int c) {
        int a = ca[c], b = cb[c];
        double dx = x[b] - x[a], dy = y[b] - y[a], dz = z[b] - z[a];
        double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (d < 1e-9) return;
        double target = d < cmin[c] ? cmin[c] : d > cmax[c] ? cmax[c] : d;
        if (target == d) return;
        // each end gives way by how light it is (a hand swings round a shoulder; a shoulder barely moves for a hand)
        double wa = pinned[a] ? 0 : light[a], wb = pinned[b] ? 0 : light[b];
        if (wa + wb == 0) return;
        double f = (d - target) / d / (wa + wb);
        x[a] += dx * f * wa; y[a] += dy * f * wa; z[a] += dz * f * wa;
        x[b] -= dx * f * wb; y[b] -= dy * f * wb; z[b] -= dz * f * wb;
    }

    private void holdOne(int h) {
        int i = hi[h];
        double ax = hx[h] - ox, ay = hy[h] - oy, az = hz[h] - oz;
        double dx = x[i] - ax, dy = y[i] - ay, dz = z[i] - az;
        double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (d <= hlen[h]) return;
        if (d < 1e-9 || hlen[h] == 0) { x[i] = ax; y[i] = ay; z[i] = az; return; }
        double f = hlen[h] / d;
        x[i] = ax + dx * f; y[i] = ay + dy * f; z[i] = az + dz * f;
    }

    /** Keeps point {@code i} (a ball of its radius) out of solid blocks. */
    private void collide(Level level, int i) {
        double r = rad[i];
        double wx = ox + x[i], wy = oy + y[i], wz = oz + z[i];
        // where it was a moment ago (outside everything): if it's got right inside a block, it goes back out the way it came
        double qx = ox + px[i], qy = oy + py[i], qz = oz + pz[i];
        int x0 = Mth.floor(wx - r), x1 = Mth.floor(wx + r), y0 = Mth.floor(wy - r), y1 = Mth.floor(wy + r), z0 = Mth.floor(wz - r), z1 = Mth.floor(wz + r);
        for (int bx = x0; bx <= x1; bx++) for (int by = y0; by <= y1; by++) for (int bz = z0; bz <= z1; bz++) {
            List<AABB> boxes = shapes(level, bx, by, bz);
            for (int k = 0; k < boxes.size(); k++) {
                AABB box = boxes.get(k);
                double minX = box.minX + bx, minY = box.minY + by, minZ = box.minZ + bz;
                double maxX = box.maxX + bx, maxY = box.maxY + by, maxZ = box.maxZ + bz;
                double cx = Mth.clamp(wx, minX, maxX), cy = Mth.clamp(wy, minY, maxY), cz = Mth.clamp(wz, minZ, maxZ);
                double dx = wx - cx, dy = wy - cy, dz = wz - cz;
                double d2 = dx * dx + dy * dy + dz * dz;
                if (d2 >= r * r) continue;
                if (d2 > 1e-12) {
                    double d = Math.sqrt(d2), f = (r - d) / d;
                    wx += dx * f; wy += dy * f; wz += dz * f;
                    if (dy > 0.5 * d) touching[i] = true;
                    continue;
                }
                // right inside: out through the side it came in by; or else the nearest side with nothing solid beyond it
                int side = qy >= maxY ? 0 : qy <= minY ? 1 : qx >= maxX ? 2 : qx <= minX ? 3 : qz >= maxZ ? 4 : qz <= minZ ? 5 : -1;
                if (side < 0) {
                    double[] gap = {maxY - wy, wy - minY, maxX - wx, wx - minX, maxZ - wz, wz - minZ};
                    int[][] step = {{0, 1, 0}, {0, -1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}};
                    double best = Double.MAX_VALUE;
                    for (int s = 0; s < 6; s++) {
                        if (!shapes(level, bx + step[s][0], by + step[s][1], bz + step[s][2]).isEmpty()) continue;
                        if (gap[s] < best) { best = gap[s]; side = s; }
                    }
                    if (side < 0) side = 0;
                }
                switch (side) {
                    case 0 -> { wy = maxY + r; touching[i] = true; }
                    case 1 -> wy = minY - r;
                    case 2 -> wx = maxX + r;
                    case 3 -> wx = minX - r;
                    case 4 -> wz = maxZ + r;
                    default -> wz = minZ - r;
                }
            }
        }
        x[i] = wx - ox; y[i] = wy - oy; z[i] = wz - oz;
    }

    private List<AABB> shapes(Level level, int bx, int by, int bz) {
        long key = BlockPos.asLong(bx, by, bz);
        List<AABB> boxes = shapes.get(key);
        if (boxes == null) {
            BlockPos pos = new BlockPos(bx, by, bz);
            boxes = level.isLoaded(pos) ? boxes(level, pos, level.getBlockState(pos)) : List.of();
            shapes.put(key, boxes);
        }
        return boxes;
    }

    private static final List<AABB> WHOLE = Shapes.block().toAabbs();

    /** What of a block is solid (nearly always all of it, or none). */
    private static List<AABB> boxes(Level level, BlockPos pos, BlockState state) {
        if (state.isAir()) return List.of();
        VoxelShape solid = state.getCollisionShape(level, pos, CollisionContext.empty());
        return solid == Shapes.block() ? WHOLE : solid.isEmpty() ? List.of() : solid.toAabbs();
    }

    private static double sq(double v) {
        return v * v;
    }

    // ================================================================ where it is

    /** The middle of the body, and its lowest point (where its hitbox goes). */
    public double[] footprint() {
        double cx = 0, cz = 0, low = Double.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            cx += x[i] / n;
            cz += z[i] / n;
            low = Math.min(low, y[i] - rad[i]);
        }
        return new double[] {ox + cx, oy + low, oz + cz};
    }

    // ================================================================ sending and saving

    /** Points are sent as whole numbers of 1/2048 of a block from the origin (to within a hair, and small). */
    private static final double Q = 2048;

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putByte("shape", (byte) shape.ordinal());
        tag.putDouble("scale", scale);
        if (shape == Shape.BOX) {
            tag.putFloat("w", (float) boxW);
            tag.putFloat("h", (float) boxH);
            tag.putFloat("l", (float) boxL);
        }
        tag.putDouble("ox", ox);
        tag.putDouble("oy", oy);
        tag.putDouble("oz", oz);
        int[] packed = new int[(n * 3 + 1) / 2];
        for (int k = 0; k < n * 3; k++) {
            double v = k % 3 == 0 ? x[k / 3] : k % 3 == 1 ? y[k / 3] : z[k / 3];
            int s = Mth.clamp((int) Math.round(v * Q), Short.MIN_VALUE, Short.MAX_VALUE) & 0xFFFF;
            packed[k / 2] |= (k % 2 == 0) ? s : s << 16;
        }
        tag.putIntArray("p", packed);
        if (nh > 0) {
            ListTag holds = new ListTag();
            for (int h = 0; h < nh; h++) {
                CompoundTag c = new CompoundTag();
                c.putByte("i", (byte) hi[h]);
                c.putDouble("x", hx[h]);
                c.putDouble("y", hy[h]);
                c.putDouble("z", hz[h]);
                c.putDouble("len", hlen[h]);
                holds.add(c);
            }
            tag.put("holds", holds);
        }
        return tag;
    }

    /** What a body's built like (its shape and size) the way a sent ragdoll says it, with no points: for one being carried. */
    public static CompoundTag info(Shape shape, double width, double height) {
        CompoundTag tag = new CompoundTag();
        tag.putByte("shape", (byte) shape.ordinal());
        tag.putDouble("scale", shape == Shape.BOX ? 0 : shape == Shape.PERSON ? 0.9375 / 16 : height / shape.height);
        if (shape == Shape.BOX) {
            tag.putFloat("w", (float) width);
            tag.putFloat("h", (float) height);
            tag.putFloat("l", (float) width);
        }
        return tag;
    }

    /** What's holding a sent (or saved) ragdoll up: {point index, x, y, z} for each rope or pin. */
    public static List<double[]> holds(CompoundTag tag) {
        List<double[]> out = new java.util.ArrayList<>();
        for (Tag t : tag.getList("holds", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            out.add(new double[] {c.getByte("i"), c.getDouble("x"), c.getDouble("y"), c.getDouble("z"), c.getDouble("len")});
        }
        return out;
    }

    /** The points in a sent (or saved) ragdoll, in the world: {x[], y[], z[]}; or null. */
    public static double[][] points(CompoundTag tag) {
        if (!tag.contains("p")) return null;
        Shape shape = Shape.values()[Mth.clamp(tag.getByte("shape"), 0, Shape.values().length - 1)];
        int n = shape == Shape.BOX ? 8 : 9;
        int[] packed = tag.getIntArray("p");
        if (packed.length < (n * 3 + 1) / 2) return null;
        double ox = tag.getDouble("ox"), oy = tag.getDouble("oy"), oz = tag.getDouble("oz");
        double[][] p = new double[3][n];
        for (int k = 0; k < n * 3; k++) {
            int s = (k % 2 == 0) ? packed[k / 2] & 0xFFFF : packed[k / 2] >>> 16;
            double v = (short) s / Q;
            p[k % 3][k / 3] = v + (k % 3 == 0 ? ox : k % 3 == 1 ? oy : oz);
        }
        return p;
    }

    /** A saved ragdoll, ready to go on (asleep, if it had settled: it wakes if it needs to). Null if there's nothing usable. */
    public static Ragdoll load(CompoundTag tag, double yawDeg) {
        double[][] p = points(tag);
        if (p == null) return null;
        Shape shape = Shape.values()[Mth.clamp(tag.getByte("shape"), 0, Shape.values().length - 1)];
        double ox = tag.getDouble("ox"), oy = tag.getDouble("oy"), oz = tag.getDouble("oz");
        // build it the same way (for its sticks), then put its points back where they were
        Ragdoll rd = shape == Shape.BOX ? box(tag.getFloat("w"), tag.getFloat("h"), yawDeg, ox, oy, oz, false)
                : standing(shape, 0, tag.getDouble("scale") * shape.height, yawDeg, ox, oy, oz, false);
        for (int i = 0; i < rd.n; i++) {
            rd.x[i] = p[0][i] - ox;
            rd.y[i] = p[1][i] - oy;
            rd.z[i] = p[2][i] - oz;
        }
        rd.still();
        for (double[] h : holds(tag)) rd.hold((int) h[0], h[1], h[2], h[3], h[4]);
        rd.asleep = true;
        rd.age = 1; // (its first look at the ground comes within a second)
        return rd;
    }

    // ================================================================ reading a body's pose, to draw it

    /** A body's frame: where it is (a person's hips; a creature's middle) and which way are its right, up and back. */
    public record Frame(double ox, double oy, double oz, double[] right, double[] up, double[] back) {
        /** A direction in the world, in a model's own terms (x to its left, y down, z back: how models are drawn). */
        public double[] toModel(double dx, double dy, double dz) {
            double l = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (l < 1e-9) return new double[] {0, 1, 0};
            dx /= l; dy /= l; dz /= l;
            return new double[] {-(right[0] * dx + right[1] * dy + right[2] * dz), -(up[0] * dx + up[1] * dy + up[2] * dz),
                    back[0] * dx + back[1] * dy + back[2] * dz};
        }
    }

    /** The frame of a body whose points are {@code p} (see {@link #points}). */
    public static Frame frame(Shape shape, double[][] p) {
        double ox, oy, oz, rx, ry, rz, ux, uy, uz;
        if (shape.person()) {
            ox = (p[0][HIP_L] + p[0][HIP_R]) / 2; oy = (p[1][HIP_L] + p[1][HIP_R]) / 2; oz = (p[2][HIP_L] + p[2][HIP_R]) / 2;
            ux = (p[0][SH_L] + p[0][SH_R]) / 2 - ox; uy = (p[1][SH_L] + p[1][SH_R]) / 2 - oy; uz = (p[2][SH_L] + p[2][SH_R]) / 2 - oz;
            rx = p[0][HIP_R] - p[0][HIP_L] + p[0][SH_R] - p[0][SH_L];
            ry = p[1][HIP_R] - p[1][HIP_L] + p[1][SH_R] - p[1][SH_L];
            rz = p[2][HIP_R] - p[2][HIP_L] + p[2][SH_R] - p[2][SH_L];
        } else {
            ox = oy = oz = rx = ry = rz = ux = uy = uz = 0;
            for (int i = 0; i < 8; i++) {
                ox += p[0][i] / 8; oy += p[1][i] / 8; oz += p[2][i] / 8;
                double sr = (i & 1) != 0 ? 1 : -1, su = (i & 2) != 0 ? 1 : -1;
                rx += sr * p[0][i]; ry += sr * p[1][i]; rz += sr * p[2][i];
                ux += su * p[0][i]; uy += su * p[1][i]; uz += su * p[2][i];
            }
        }
        double[] up = norm(ux, uy, uz);
        double dot = rx * up[0] + ry * up[1] + rz * up[2];
        double[] right = norm(rx - dot * up[0], ry - dot * up[1], rz - dot * up[2]);
        double[] back = {right[1] * up[2] - right[2] * up[1], right[2] * up[0] - right[0] * up[2], right[0] * up[1] - right[1] * up[0]};
        return new Frame(ox, oy, oz, right, up, back);
    }

    private static double[] norm(double x, double y, double z) {
        double l = Math.sqrt(x * x + y * y + z * z);
        return l < 1e-9 ? new double[] {0, 1, 0} : new double[] {x / l, y / l, z / l};
    }

    /** A limb's turn ({@code xRot, zRot}, as models take them) to hang along model-space direction {@code d} (limbs hang down, +y). */
    public static float[] limb(double[] d) {
        return new float[] {(float) Math.asin(Mth.clamp(d[2], -1, 1)), (float) Math.atan2(-d[0], d[1])};
    }

    /** A head's turn to point its top along model-space direction {@code d} (heads stand up, -y, from the neck). */
    public static float[] head(double[] d) {
        return new float[] {(float) Math.asin(Mth.clamp(-d[2], -1, 1)), (float) Math.atan2(d[0], -d[1])};
    }
}
