package com.faceless.client;

import com.faceless.block.SpindlyBranchBlock;
import com.faceless.block.SpindlyTrunkBlock;
import com.faceless.registry.ModBlocks;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.IDynamicBakedModel;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;

/**
 * His spindly tree drawn as one smooth thing instead of boxes: round limbs that taper (thick at the foot of the trunk,
 * down to needle points at the fingertips), bending smoothly where a branch turns instead of meeting at a right angle,
 * wandering a little off the block grid so nothing runs dead straight, roots spreading into the ground at the foot.
 *
 * <p>The blocks are still blocks (what you hit, what you stand on, what breaks): only the look changes. Each block
 * draws its own piece, worked out from the tree around it, so the pieces meet exactly at the faces between blocks.
 *
 * <p>How: every block of the tree is a node, placed near its block's middle (nudged off it a little by its position,
 * so the same every time). A limb runs from node to node; each block draws from halfway to its parent, through its
 * own node, to halfway to its main child, as one smooth curve, and short limbs from halfway to any other child back
 * into its middle (buried in the thicker one). How thick: the trunk by how much trunk is above it, a branch by how
 * long the longest reach beyond it is.
 */
public final class SpindlyMesh implements IDynamicBakedModel {
    private static final ModelProperty<List<BakedQuad>> QUADS = new ModelProperty<>();
    private static final int SIDES = 8;

    private final BakedModel original;

    private SpindlyMesh(BakedModel original) {
        this.original = original;
    }

    /** Mod bus: the three tree blocks get the mesh (in place of their box models; items keep theirs). */
    public static void onModifyBakingResult(ModelEvent.ModifyBakingResult event) {
        Map<ModelResourceLocation, BakedModel> models = event.getModels();
        for (Block block : new Block[] {ModBlocks.SPINDLY_TRUNK.get(), ModBlocks.SPINDLY_BRANCH.get(), ModBlocks.SPINDLY_TWIG.get()}) {
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                ModelResourceLocation at = BlockModelShaper.stateToModelLocation(state);
                BakedModel was = models.get(at);
                if (was != null && !(was instanceof SpindlyMesh)) models.put(at, new SpindlyMesh(was));
            }
        }
    }

    // ================================================================ the model

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand, ModelData data, @Nullable RenderType renderType) {
        List<BakedQuad> quads = data.get(QUADS);
        if (quads != null) return side == null ? quads : List.of();
        return original.getQuads(state, side, rand, data, renderType); // (no world to read: a falling block, say)
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData modelData) {
        try {
            return ModelData.builder().with(QUADS, build(level, pos, getParticleIcon())).build();
        } catch (RuntimeException e) {
            return modelData; // (never break the chunk over a tree: the old boxes instead)
        }
    }

    @Override
    public boolean useAmbientOcclusion() {
        return true;
    }

    @Override
    public boolean isGui3d() {
        return original.isGui3d();
    }

    @Override
    public boolean usesBlockLight() {
        return original.usesBlockLight();
    }

    @Override
    public boolean isCustomRenderer() {
        return false;
    }

    @Override
    public TextureAtlasSprite getParticleIcon() {
        return original.getParticleIcon();
    }

    @Override
    public ItemOverrides getOverrides() {
        return original.getOverrides();
    }

    @Override
    public ItemTransforms getTransforms() {
        return original.getTransforms();
    }

    @Override
    public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource rand, ModelData data) {
        return original.getRenderTypes(state, rand, data);
    }

    // ================================================================ the tree around a block

    private static final class Node {
        final BlockPos pos;
        final int girth; // 2 trunk, 1 branch, 0 twig
        final List<Node> links = new ArrayList<>(6);
        final List<Node> kids = new ArrayList<>(4);
        Node parent, main;
        int dist = -1, depth = -1, leaves = -1;
        Vec3 at;
        double r;

        Node(BlockPos pos, int girth) {
            this.pos = pos;
            this.girth = girth;
        }
    }

    /** Whether {@code s} at a block reaches out toward {@code d}, to {@code n} there. */
    private static boolean half(BlockState s, Direction d, BlockState n) {
        if (!SpindlyBranchBlock.joins(n)) return false;
        if (s.getBlock() instanceof SpindlyBranchBlock) return s.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d));
        // the trunk: up and down to more trunk; to a branch wherever the branch reaches back
        return n.getBlock() instanceof SpindlyBranchBlock || d.getAxis() == Direction.Axis.Y;
    }

    /** The tree this block is part of (as much as is near enough to matter), worked out. */
    private static Node tree(BlockAndTintGetter level, BlockPos start) {
        Map<BlockPos, Node> nodes = new HashMap<>();
        Map<BlockPos, BlockState> states = new HashMap<>();
        ArrayDeque<Node> queue = new ArrayDeque<>();
        BlockState s0 = level.getBlockState(start);
        Node first = new Node(start, SpindlyBranchBlock.girth(s0));
        nodes.put(start, first);
        states.put(start, s0);
        queue.add(first);
        while (!queue.isEmpty() && nodes.size() < 320) {
            Node n = queue.poll();
            BlockState s = states.get(n.pos);
            for (Direction d : Direction.values()) {
                BlockPos p = n.pos.relative(d);
                // (only so far sideways: further than that may be past what the chunk builder can see)
                if (Math.abs(p.getX() - start.getX()) > 15 || Math.abs(p.getZ() - start.getZ()) > 15) continue;
                BlockState ns = states.computeIfAbsent(p, level::getBlockState);
                if (!half(s, d, ns) || !half(ns, d.getOpposite(), s)) continue;
                Node m = nodes.get(p);
                if (m == null) {
                    m = new Node(p.immutable(), SpindlyBranchBlock.girth(ns));
                    nodes.put(m.pos, m);
                    queue.add(m);
                }
                n.links.add(m);
            }
        }
        // how far each is from the trunk (from the lowest block, if it's a piece with no trunk)
        ArrayDeque<Node> q = new ArrayDeque<>();
        Node lowest = first;
        for (Node n : nodes.values()) {
            if (n.girth == 2) {
                n.dist = 0;
                q.add(n);
            }
            if (n.pos.getY() < lowest.pos.getY() || (n.pos.getY() == lowest.pos.getY() && n.pos.asLong() < lowest.pos.asLong())) lowest = n;
        }
        if (q.isEmpty()) {
            lowest.dist = 0;
            q.add(lowest);
        }
        while (!q.isEmpty()) {
            Node n = q.poll();
            for (Node m : n.links) {
                if (m.dist < 0) {
                    m.dist = n.dist + 1;
                    q.add(m);
                }
            }
        }
        // who grew from whom
        for (Node n : nodes.values()) {
            if (n.girth == 2) {
                for (Node m : n.links) if (m.girth == 2 && m.pos.getY() < n.pos.getY()) n.parent = m;
            } else if (n.dist > 0) {
                for (Direction d : new Direction[] {Direction.DOWN, Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.UP}) {
                    for (Node m : n.links) {
                        if (n.parent == null && m.dist == n.dist - 1 && m.pos.equals(n.pos.relative(d))) n.parent = m;
                    }
                }
            }
            if (n.parent != null) n.parent.kids.add(n);
        }
        for (Node n : nodes.values()) depth(n, 0);
        for (Node n : nodes.values()) leaves(n, 0);
        for (Node n : nodes.values()) {
            // the one it carries on into (up the trunk; the longest reach)
            for (Node k : n.kids) {
                if (n.main == null || score(n, k) > score(n, n.main)) n.main = k;
            }
            n.at = place(n);
            n.r = radius(n);
        }
        // straighten the limbs: a limb climbing in steps (out, up, out, up) runs as one straight slant, as wood does;
        // only the real turns stay
        for (int pass = 0; pass < 4; pass++) {
            Map<Node, Vec3> next = new HashMap<>();
            for (Node n : nodes.values()) {
                if (n.girth == 2 || n.parent == null || n.main == null) continue;
                next.put(n, n.at.scale(0.4).add(n.parent.at.add(n.main.at).scale(0.3)));
            }
            next.forEach((n, v) -> n.at = v);
        }
        return first;
    }

    private static int depth(Node n, int guard) {
        if (n.depth >= 0) return n.depth;
        int d = 0;
        if (guard < 64) for (Node k : n.kids) d = Math.max(d, depth(k, guard + 1) + 1);
        return n.depth = d;
    }

    /** How many twig ends it carries (what a limb's thickness really goes by: thick where much hangs off it). */
    private static int leaves(Node n, int guard) {
        if (n.leaves >= 0) return n.leaves;
        int l = 0;
        if (guard < 64) for (Node k : n.kids) l += leaves(k, guard + 1);
        return n.leaves = Math.max(1, l);
    }

    private static int score(Node n, Node k) {
        int s = k.leaves * 4 + (k.girth == n.girth ? 40 : 0) + (k.girth == 2 ? 100 : 0);
        if (k.pos.getY() > n.pos.getY()) s += n.girth == 2 ? 60 : 2; // (rather up: the trunk always carries on up into the crown)
        if (n.parent != null && k.pos.subtract(n.pos).equals(n.pos.subtract(n.parent.pos))) s += 3; // (rather straight on)
        return s;
    }

    /** Where its limb passes: near the middle of its block, nudged off it by where it is (the same every time). */
    private static Vec3 place(Node n) {
        long h = Mth.getSeed(n.pos.getX(), n.pos.getY(), n.pos.getZ());
        double jx = ((h & 0xFF) / 255.0 - 0.5) * 2, jy = (((h >> 8) & 0xFF) / 255.0 - 0.5) * 2, jz = (((h >> 16) & 0xFF) / 255.0 - 0.5) * 2;
        if (n.girth == 2) {
            // the trunk: a slow lean and wobble, never far
            double lean = Math.sin(n.pos.getY() * 0.45 + ((h >> 24) & 7)) * 0.04;
            return Vec3.atCenterOf(n.pos).add(jx * 0.05 + lean, 0, jz * 0.05 - lean * 0.6);
        }
        double a = n.girth == 1 ? 0.07 : 0.1;
        return Vec3.atCenterOf(n.pos).add(jx * a, jy * a, jz * a);
    }

    private static double radius(Node n) {
        if (n.girth == 2) {
            int above = 0;
            for (Node t = n.main; t != null && t.girth == 2 && above < 12; t = t.main) above++;
            return Mth.clamp(0.085 * Math.sqrt(n.leaves), 0.34, 0.5) + (n.parent == null ? 0.06 : 0);
        }
        if (n.girth == 1) return Mth.clamp(0.01 + 0.06 * Math.sqrt(n.leaves), 0.055, 0.3);
        return 0.032 + 0.01 * Math.min(n.depth, 2);
    }

    /** How thick the limb is where it crosses from {@code parent}'s block to {@code kid}'s. */
    private static double edgeRadius(Node parent, Node kid) {
        return parent.main == kid ? (parent.r + kid.r) / 2 : kid.r * 1.1;
    }

    // ================================================================ the shape

    /** Where a fingertip's point is: on past its middle, lifting a little. */
    private static Vec3 point(Node n) {
        Vec3 dir = n.at.subtract(n.parent.at).normalize();
        long h = Mth.getSeed(n.pos.getX(), n.pos.getY(), n.pos.getZ());
        return n.at.add(dir.scale(0.36)).add(0, 0.06 + ((h >> 28) & 7) * 0.012, 0);
    }

    /**
     * The end of the limb in the block at {@code pos}, as it's drawn: where it passes through that block, where its
     * point is (the same place, if it carries on into more of the tree), and (x of the third) how thick it is there.
     * Null if that's no limb of his trees. (For whatever has to meet it exactly: the branch through someone, see
     * ImpalePose.)
     */
    @Nullable
    public static Vec3[] limbEnd(BlockAndTintGetter level, BlockPos pos) {
        try {
            if (!SpindlyBranchBlock.joins(level.getBlockState(pos))) return null;
            Node n = tree(level, pos);
            if (n.parent == null || n.girth == 2) return null;
            return new Vec3[] {n.at, n.main == null ? point(n) : n.at, new Vec3(n.r, 0, 0)};
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * The tree's limb someone's on {@code way} at {@code pos} (its block; {@code out}: which way the branch points):
     * as limbEnd says, except through the neck, where it goes on past them: then the middle of it there, the middle of
     * the next of it out along (or a little out, if there's no more), and its thickness. Null if it isn't there.
     */
    public static Vec3[] impaleLimb(BlockAndTintGetter level, BlockPos pos, com.faceless.death.ImpaleWay way, net.minecraft.core.Direction out) {
        Vec3[] end = limbEnd(level, pos);
        if (end == null || way != com.faceless.death.ImpaleWay.THROAT) return end;
        Vec3[] next = limbEnd(level, pos.relative(out));
        Vec3 on = next != null && next[0].distanceTo(end[0]) > 0.3 ? next[0] : end[0].add(Vec3.atLowerCornerOf(out.getNormal()));
        return new Vec3[] {end[0], on, end[2]};
    }

    private static List<BakedQuad> build(BlockAndTintGetter level, BlockPos pos, TextureAtlasSprite bark) {
        Node n = tree(level, pos);
        Mesh mesh = new Mesh(pos, bark);
        Vec3 c = n.at;
        if (n.parent != null) {
            Vec3 m0 = mid(n, n.parent);
            double r0 = edgeRadius(n.parent, n);
            if (n.main != null) {
                mesh.curve(m0, c, mid(n, n.main), r0, n.r, edgeRadius(n, n.main), true);
            } else {
                // a fingertip: on past the middle to a point
                mesh.curve(m0, c, point(n), r0, n.r, 0.006, false);
            }
        } else if (n.main != null) {
            // the foot: up out of the ground, flaring, with roots
            Vec3 foot = new Vec3(c.x, pos.getY() - 0.12, c.z);
            mesh.curve(foot, new Vec3(c.x, pos.getY() + 0.3, c.z), mid(n, n.main), n.r * 1.35, n.r * 1.12, edgeRadius(n, n.main), true);
            if (n.girth == 2) roots(mesh, n, pos);
        } else {
            mesh.curve(c.add(0, -0.4, 0), c, c.add(0, 0.4, 0), n.r, n.r, n.r * 0.5, false);
        }
        // the fine stuff: out of each limb's end a spray of twigs, forking and forking again (and smaller ones along
        // the limbs); not off the low stumps and the body's branch
        if (n.girth < 2 && n.dist > 2) {
            java.util.SplittableRandom rnd = new java.util.SplittableRandom(Mth.getSeed(pos.getX(), pos.getY(), pos.getZ()));
            Vec3 along = n.parent != null ? c.subtract(n.parent.at).normalize() : new Vec3(0, 1, 0);
            if (n.kids.isEmpty()) {
                int sprays = 3 + rnd.nextInt(2);
                for (int i = 0; i < sprays; i++) {
                    Vec3 d = turn(along.add(0, 0.45, 0).normalize(), rnd, 0.25 + rnd.nextDouble() * 0.45);
                    spray(mesh, c, d, 0.75 + rnd.nextDouble() * 0.35, Math.max(0.022, n.r * 0.75), 3, rnd);
                }
            } else if (rnd.nextInt(5) != 0) {
                Vec3 d = turn(along.add(0, 0.6, 0).normalize(), rnd, 0.7 + rnd.nextDouble() * 0.5);
                spray(mesh, c, d, 0.5 + rnd.nextDouble() * 0.3, Math.max(0.02, n.r * 0.45), 2, rnd);
            }
        }
        for (Node k : n.kids) {
            if (k == n.main) continue;
            // a limb off to the side: from the face back into the middle, flaring into the thicker one
            Vec3 m = mid(n, k);
            double r = edgeRadius(n, k);
            mesh.curve(m, m.add(c).scale(0.5), c, r, r * 1.2, r * 1.4, false);
        }
        return mesh.quads;
    }

    /** A twig, and the twigs off its end, and theirs: each shorter and finer, fanning out and reaching up. */
    private static void spray(Mesh mesh, Vec3 from, Vec3 dir, double len, double r, int level, java.util.SplittableRandom rnd) {
        Vec3 bend = from.add(dir.scale(len * 0.5)).add((rnd.nextDouble() - 0.5) * len * 0.15, (rnd.nextDouble() - 0.3) * len * 0.12, (rnd.nextDouble() - 0.5) * len * 0.15);
        Vec3 to = from.add(dir.scale(len)).add(0, len * 0.06, 0);
        mesh.sides = r < 0.018 ? 3 : 4;
        mesh.maxSteps = 2;
        mesh.curve(from, bend, to, r, r * 0.85, level == 0 ? r * 0.25 : r * 0.7, false);
        mesh.sides = SIDES;
        mesh.maxSteps = 8;
        if (level == 0) return;
        int kids = 2 + (rnd.nextInt(3) == 0 ? 1 : 0);
        Vec3 out = to.subtract(bend).normalize();
        for (int i = 0; i < kids; i++) {
            Vec3 d = turn(out, rnd, 0.3 + rnd.nextDouble() * 0.45).add(0, 0.22, 0).normalize();
            Vec3 at = i == 0 ? to : from.add(to.subtract(from).scale(0.55 + rnd.nextDouble() * 0.4));
            spray(mesh, at, d, len * (0.62 + rnd.nextDouble() * 0.2), r * 0.66, level - 1, rnd);
        }
    }

    /** {@code dir} turned {@code angle} away from itself, some random way round. */
    private static Vec3 turn(Vec3 dir, java.util.SplittableRandom rnd, double angle) {
        Vec3 perp = Mesh.canonicalNormal(dir);
        perp = Mesh.rotate(perp, dir, rnd.nextDouble() * Math.PI * 2);
        return Mesh.rotate(dir, perp, angle).normalize();
    }

    private static Vec3 mid(Node a, Node b) {
        return a.at.add(b.at).scale(0.5);
    }

    private static void roots(Mesh mesh, Node n, BlockPos pos) {
        long h = Mth.getSeed(pos.getX(), pos.getY(), pos.getZ());
        int count = 4 + (int) ((h >>> 33) & 1);
        double turn = ((h >>> 40) & 0xFF) / 255.0 * Math.PI * 2;
        for (int i = 0; i < count; i++) {
            double a = turn + i * Math.PI * 2 / count + (((h >>> (i * 5)) & 7) - 3.5) * 0.08;
            double out = 0.5 + ((h >>> (i * 3 + 7)) & 3) * 0.06;
            Vec3 from = new Vec3(n.at.x, pos.getY() + 0.32, n.at.z);
            Vec3 bend = new Vec3(n.at.x + Math.cos(a) * n.r * 1.1, pos.getY() + 0.02, n.at.z + Math.sin(a) * n.r * 1.1);
            Vec3 to = new Vec3(n.at.x + Math.cos(a) * (n.r + out), pos.getY() - 0.16, n.at.z + Math.sin(a) * (n.r + out));
            mesh.curve(from, bend, to, n.r * 0.55, n.r * 0.32, 0.025, false);
        }
    }

    // ================================================================ tubes into quads

    private static final class Mesh {
        final List<BakedQuad> quads = new ArrayList<>();
        final BlockPos origin;
        final TextureAtlasSprite sprite;
        int sides = SIDES, maxSteps = 8;

        Mesh(BlockPos origin, TextureAtlasSprite sprite) {
            this.origin = origin;
            this.sprite = sprite;
        }

        /** The ring at a face between two blocks always sits the same way round, whichever block draws it. */
        private static Vec3 canonicalNormal(Vec3 t) {
            Vec3 ref = Math.abs(t.y) < 0.95 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
            return ref.subtract(t.scale(ref.dot(t))).normalize();
        }

        /**
         * A round limb along the curve from {@code a} (bent toward {@code b}) to {@code c}, {@code ra} thick at the
         * start, {@code rb} by the middle, {@code rc} at the end. Its first ring sits the canonical way; if
         * {@code endsOnFace}, so does its last (it's twisted evenly along the way to fit).
         */
        void curve(Vec3 a, Vec3 b, Vec3 c, double ra, double rb, double rc, boolean endsOnFace) {
            double length = a.distanceTo(b) + b.distanceTo(c);
            int steps = Math.max(2, Math.min(maxSteps, (int) Math.ceil(length / 0.16)));
            Vec3[] p = new Vec3[steps + 1], t = new Vec3[steps + 1], nn = new Vec3[steps + 1];
            double[] r = new double[steps + 1];
            for (int i = 0; i <= steps; i++) {
                double s = i / (double) steps, u = 1 - s;
                p[i] = a.scale(u * u).add(b.scale(2 * u * s)).add(c.scale(s * s));
                Vec3 d = b.subtract(a).scale(2 * u).add(c.subtract(b).scale(2 * s));
                if (d.lengthSqr() < 1e-9) d = c.subtract(a);
                t[i] = d.normalize();
                r[i] = s < 0.5 ? Mth.lerp(s * 2, ra, rb) : Mth.lerp((s - 0.5) * 2, rb, rc);
            }
            nn[0] = canonicalNormal(t[0]);
            for (int i = 1; i <= steps; i++) {
                Vec3 v = nn[i - 1].subtract(t[i].scale(nn[i - 1].dot(t[i])));
                nn[i] = v.lengthSqr() < 1e-9 ? canonicalNormal(t[i]) : v.normalize();
            }
            if (endsOnFace) {
                // turn it evenly so the last ring lands as the next block's first (any of its SIDES turns will do)
                Vec3 want = canonicalNormal(t[steps]);
                Vec3 bn = t[steps].cross(nn[steps]);
                double phi = Math.atan2(want.dot(bn), want.dot(nn[steps]));
                double step = Math.PI * 2 / sides;
                phi -= Math.round(phi / step) * step;
                for (int i = 1; i <= steps; i++) nn[i] = rotate(nn[i], t[i], phi * i / steps);
            }
            Vec3[][] ring = new Vec3[steps + 1][sides + 1];
            for (int i = 0; i <= steps; i++) {
                Vec3 bn = t[i].cross(nn[i]);
                for (int k = 0; k <= sides; k++) {
                    double th = Math.PI * 2 * k / sides;
                    ring[i][k] = nn[i].scale(Math.cos(th)).add(bn.scale(Math.sin(th)));
                }
            }
            double along = 0;
            for (int i = 0; i < steps; i++) {
                double seg = p[i].distanceTo(p[i + 1]);
                double v0 = along - Math.floor(along), v1 = v0 + seg;
                if (v1 > 1) {
                    v0 -= v1 - 1;
                    v1 = 1;
                }
                along += seg;
                double around = Math.min(1, Math.PI * 2 * (r[i] + r[i + 1]) / 2);
                for (int k = 0; k < sides; k++) {
                    double u0 = around * k / sides, u1 = around * (k + 1) / sides;
                    quad(p[i], ring[i][k], r[i], u0, v0,
                            p[i], ring[i][k + 1], r[i], u1, v0,
                            p[i + 1], ring[i + 1][k + 1], r[i + 1], u1, v1,
                            p[i + 1], ring[i + 1][k], r[i + 1], u0, v1);
                }
            }
        }

        static Vec3 rotate(Vec3 v, Vec3 axis, double angle) {
            double cos = Math.cos(angle), sin = Math.sin(angle);
            return v.scale(cos).add(axis.cross(v).scale(sin)).add(axis.scale(axis.dot(v) * (1 - cos)));
        }

        private void quad(Vec3 c0, Vec3 n0, double r0, double u0, double v0, Vec3 c1, Vec3 n1, double r1, double u1, double v1,
                          Vec3 c2, Vec3 n2, double r2, double u2, double v2, Vec3 c3, Vec3 n3, double r3, double u3, double v3) {
            Vec3 a = c0.add(n0.scale(r0)), b = c1.add(n1.scale(r1)), c = c2.add(n2.scale(r2)), d = c3.add(n3.scale(r3));
            Vec3 face = n0.add(n1).add(n2).add(n3);
            Vec3 cross = b.subtract(a).cross(d.subtract(a)).add(d.subtract(c).cross(b.subtract(c)));
            int[] data = new int[32];
            if (cross.dot(face) >= 0) {
                vertex(data, 0, a, n0, u0, v0);
                vertex(data, 1, b, n1, u1, v1);
                vertex(data, 2, c, n2, u2, v2);
                vertex(data, 3, d, n3, u3, v3);
            } else {
                vertex(data, 0, a, n0, u0, v0);
                vertex(data, 1, d, n3, u3, v3);
                vertex(data, 2, c, n2, u2, v2);
                vertex(data, 3, b, n1, u1, v1);
            }
            Direction facing = Direction.getNearest(face.x, face.y, face.z);
            quads.add(new BakedQuad(data, -1, facing, sprite, false, true));
        }

        private void vertex(int[] data, int i, Vec3 p, Vec3 n, double u, double v) {
            int o = i * 8;
            data[o] = Float.floatToRawIntBits((float) (p.x - origin.getX()));
            data[o + 1] = Float.floatToRawIntBits((float) (p.y - origin.getY()));
            data[o + 2] = Float.floatToRawIntBits((float) (p.z - origin.getZ()));
            // its own soft shading by which way it faces (lit from above, as blocks are), smooth round the limb
            double shade = n.x * n.x * 0.6 + n.z * n.z * 0.8 + n.y * n.y * (n.y > 0 ? 1.0 : 0.5);
            int g = Mth.clamp((int) (shade * 255), 0, 255);
            data[o + 3] = 0xFF000000 | g << 16 | g << 8 | g;
            data[o + 4] = Float.floatToRawIntBits(sprite.getU((float) u));
            data[o + 5] = Float.floatToRawIntBits(sprite.getV((float) v));
            data[o + 6] = 0;
            data[o + 7] = ((int) (n.x * 127) & 0xFF) | ((int) (n.y * 127) & 0xFF) << 8 | ((int) (n.z * 127) & 0xFF) << 16;
        }
    }
}
