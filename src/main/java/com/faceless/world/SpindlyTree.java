package com.faceless.world;

import com.faceless.block.SpindlyBranchBlock;
import com.faceless.registry.ModBlocks;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * His spindly tree: a pale trunk twelve to sixteen blocks tall, no leaves; near the top a few long crooked branches
 * reaching out and curling up like fingers; and low down one branch straight out from the trunk, for a body to be run
 * through. It only ever grows into empty air: a branch that would run into anything stops short of it.
 */
public final class SpindlyTree {
    private SpindlyTree() {}

    /** A tree that grew: its foot, the branch a body goes on (and which way that points, out from the trunk), how tall. */
    public record Grown(BlockPos base, BlockPos impale, Direction out, int height, List<BlockPos> blocks) {}

    private enum Part { TRUNK, BRANCH, TWIG }

    /** What's to grow where, and what joins what (only what grew from each other: two branches that pass don't fuse). */
    private static final class Plan {
        final Map<BlockPos, Part> parts = new LinkedHashMap<>();
        final Map<BlockPos, EnumSet<Direction>> links = new HashMap<>();

        boolean has(BlockPos p) {
            return parts.containsKey(p);
        }

        void grow(BlockPos from, BlockPos to, Part part) {
            parts.put(to, part);
            if (from == null) return;
            Direction d = Direction.fromDelta(to.getX() - from.getX(), to.getY() - from.getY(), to.getZ() - from.getZ());
            if (d == null) return;
            links.computeIfAbsent(from, k -> EnumSet.noneOf(Direction.class)).add(d);
            links.computeIfAbsent(to, k -> EnumSet.noneOf(Direction.class)).add(d.getOpposite());
        }
    }

    /**
     * Grows one with its foot at {@code base} (the air just above the ground). On earth only, unless {@code anyGround}
     * (anything solid). Null if it couldn't: the ground's wrong, or there isn't the room (straight up, and for the body).
     */
    @Nullable
    public static Grown grow(LevelAccessor level, BlockPos base, RandomSource r, boolean anyGround) {
        return grow(level, base, r, anyGround, null);
    }

    /** As {@link #grow(LevelAccessor, BlockPos, RandomSource, boolean)}, the body's branch pointing {@code out} (if it isn't null). */
    @Nullable
    public static Grown grow(LevelAccessor level, BlockPos base, RandomSource r, boolean anyGround, @Nullable Direction facing) {
        BlockState ground = level.getBlockState(base.below());
        boolean earth = ground.is(BlockTags.DIRT) || ground.is(BlockTags.SAND) || ground.is(BlockTags.SNOW);
        if (!earth && !(anyGround && ground.isFaceSturdy(level, base.below(), Direction.UP))) return null;
        int total = 12 + r.nextInt(5);
        for (int y = 0; y <= total; y++) if (!level.getBlockState(base.above(y)).isAir()) return null;
        int leader = 2 + r.nextInt(2);
        int trunkHeight = total - leader - 1;
        Plan plan = new Plan();
        List<BlockPos> trunk = new ArrayList<>();
        for (int y = 0; y < trunkHeight; y++) {
            BlockPos p = base.above(y);
            plan.grow(y == 0 ? null : trunk.get(y - 1), p, Part.TRUNK);
            trunk.add(p);
        }

        // low down, one branch straight out: what a body is run through
        BlockPos low = trunk.get(r.nextFloat() < 0.7f ? 2 : 3);
        List<Direction> sides = new ArrayList<>(List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST));
        Util.shuffle(sides, r);
        Direction out = null;
        for (Direction d : facing != null ? List.of(facing) : sides) {
            if (roomForBody(level, low, d)) {
                out = d;
                break;
            }
        }
        if (out == null) return null;
        BlockPos near = low.relative(out), impale = low.relative(out, 2);
        plan.grow(low, near, Part.BRANCH);
        plan.grow(near, impale, Part.BRANCH);

        // the top: the trunk thins to a branch, crooked, and then a twig
        BlockPos top = trunk.get(trunkHeight - 1);
        BlockPos crown = reach(level, plan, top, Direction.UP, leader + 1 + r.nextInt(2), leader, r, true);
        // the fingers: four to six from the top part of the trunk, out and then curling up; a couple more off the crown
        int fingers = 4 + r.nextInt(3);
        int lowest = Math.max(4, (int) (trunkHeight * 0.55));
        int first = r.nextInt(4);
        for (int i = 0; i < fingers; i++) {
            Direction d = sides.get((first + i) % 4);
            for (int attempt = 0; attempt < 3; attempt++) {
                BlockPos from = trunk.get(lowest + r.nextInt(trunkHeight - lowest));
                if (!reach(level, plan, from, d, 6 + r.nextInt(4), 2 + r.nextInt(2), r, false).equals(from)) break;
            }
        }
        // lower down, a stump or two where branches broke off long ago (never over the body)
        int stubs = 1 + r.nextInt(3);
        for (int i = 0; i < stubs && lowest > low.getY() - base.getY() + 3; i++) {
            BlockPos from = trunk.get(low.getY() - base.getY() + 2 + r.nextInt(lowest - (low.getY() - base.getY()) - 2));
            Direction d = sides.get(r.nextInt(4));
            if (d == out) continue;
            BlockPos c = from.relative(d);
            if (free(level, plan, c, from)) plan.grow(from, c, Part.BRANCH);
        }
        List<BlockPos> crooked = new ArrayList<>();
        for (Map.Entry<BlockPos, Part> e : plan.parts.entrySet()) {
            if (e.getValue() == Part.BRANCH && e.getKey().getY() > top.getY()) crooked.add(e.getKey());
        }
        for (int i = 0; i < 2 && !crooked.isEmpty(); i++) {
            reach(level, plan, crooked.get(r.nextInt(crooked.size())), Direction.Plane.HORIZONTAL.getRandomDirection(r), 2 + r.nextInt(2), 0, r, false);
        }
        if (crown.getY() - base.getY() < 10) return null; // (it couldn't get up: something's in the way)

        // into the world, joined up as planned (and left that way: nothing else joins on)
        List<BlockPos> blocks = new ArrayList<>(plan.parts.keySet());
        for (BlockPos p : blocks) level.setBlock(p, state(plan.parts.get(p), p, plan), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        return new Grown(base, impale, out, crown.getY() - base.getY() + 1, blocks);
    }

    /** Room for a body run through the branch {@code out} from {@code low}: the branch, and above, below and in front of where it'll be. */
    private static boolean roomForBody(LevelAccessor level, BlockPos low, Direction out) {
        BlockPos at = low.relative(out, 2);
        for (BlockPos p : new BlockPos[] {low.relative(out), at, at.above(), at.below(), at.relative(out), at.above().relative(out)}) {
            if (!level.getBlockState(p).isAir()) return false;
        }
        return true;
    }

    /**
     * A crooked branch growing from {@code from}, starting {@code first}: thick for {@code thick} blocks, then thin twig.
     * It grows in runs: a finger goes out a way, then up, then out a little more (or crooks aside), then up again,
     * reaching; the crown mostly up, with a jog to one side now and then. Where it'd run into anything (or brush another
     * branch) it turns, or stops. Its end might split into a fingertip or two. Where it ended.
     */
    private static BlockPos reach(LevelAccessor level, Plan plan, BlockPos from, Direction first, int length, int thick, RandomSource r,
                                  boolean crown) {
        BlockPos at = from;
        Direction heading = first.getAxis().isHorizontal() ? first : Direction.Plane.HORIZONTAL.getRandomDirection(r);
        Direction side = r.nextBoolean() ? heading.getClockWise() : heading.getCounterClockWise();
        Direction dir = first;
        int run = crown ? 2 + r.nextInt(2) : 2 + r.nextInt(2);
        for (int i = 0; i < length; i++) {
            BlockPos next = at.relative(dir);
            if (!free(level, plan, next, at)) {
                // blocked: up instead (or, going up, out)
                dir = i == 0 ? dir : dir == Direction.UP ? heading : Direction.UP;
                next = at.relative(dir);
                if (i == 0 || !free(level, plan, next, at)) break;
                run = 1 + r.nextInt(2);
            }
            plan.grow(at, next, i < thick ? Part.BRANCH : Part.TWIG);
            at = next;
            if (--run > 0) continue;
            // the end of a run: turn
            if (crown) {
                dir = dir == Direction.UP ? side : Direction.UP;
                run = dir == Direction.UP ? 2 + r.nextInt(2) : 1;
            } else if (dir == Direction.UP) {
                dir = r.nextFloat() < 0.75f ? heading : side;
                run = 1 + r.nextInt(3);
            } else {
                dir = r.nextFloat() < 0.75f ? Direction.UP : dir == heading ? side : heading;
                run = dir == Direction.UP ? 1 + r.nextInt(2) : 1;
            }
        }
        if (at != from && !crown) {
            for (Direction tip : new Direction[] {Direction.UP, side}) {
                BlockPos c = at.relative(tip);
                if (r.nextFloat() < 0.4f && free(level, plan, c, at)) plan.grow(at, c, Part.TWIG);
            }
        }
        return at;
    }

    /** Empty air, not already planned, and not touching any other part of the tree but {@code from}. */
    private static boolean free(LevelAccessor level, Plan plan, BlockPos c, BlockPos from) {
        if (plan.has(c) || !level.getBlockState(c).isAir()) return false;
        for (Direction d : Direction.values()) {
            BlockPos n = c.relative(d);
            if (!n.equals(from) && plan.has(n)) return false;
        }
        return true;
    }

    private static BlockState state(Part part, BlockPos pos, Plan plan) {
        if (part == Part.TRUNK) return ModBlocks.SPINDLY_TRUNK.get().defaultBlockState();
        BlockState s = (part == Part.BRANCH ? ModBlocks.SPINDLY_BRANCH : ModBlocks.SPINDLY_TWIG).get().defaultBlockState();
        EnumSet<Direction> joined = plan.links.getOrDefault(pos, EnumSet.noneOf(Direction.class));
        for (Direction d : Direction.values()) s = s.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d), joined.contains(d));
        // the side it grows out of something thicker on, where its arm flares (see SpindlyBranchBlock.Root)
        for (Direction d : new Direction[] {Direction.DOWN, Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.UP}) {
            Part n = joined.contains(d) ? plan.parts.get(pos.relative(d)) : null;
            if (n != null && n.ordinal() < part.ordinal()) {
                s = s.setValue(SpindlyBranchBlock.ROOT, SpindlyBranchBlock.Root.of(d));
                break;
            }
        }
        return s;
    }

    /**
     * The foot of the tree that the branch at {@code branch} grows from (back along it to the trunk, then down the
     * trunk), or null if it isn't one of his.
     */
    @Nullable
    public static BlockPos footOf(LevelAccessor level, BlockPos branch) {
        BlockPos at = branch;
        Direction came = null;
        for (int i = 0; i < 8; i++) {
            BlockState s = level.getBlockState(at);
            if (s.is(ModBlocks.SPINDLY_TRUNK.get())) {
                while (level.getBlockState(at.below()).is(ModBlocks.SPINDLY_TRUNK.get())) at = at.below();
                return at;
            }
            if (!(s.getBlock() instanceof SpindlyBranchBlock)) return null;
            Direction next = null;
            for (Direction d : new Direction[] {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.DOWN}) {
                if (d != came && s.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d))) {
                    next = d;
                    break;
                }
            }
            if (next == null) return null;
            at = at.relative(next);
            came = next.getOpposite();
        }
        return null;
    }

    /** Is this one of his spindly tree's blocks? */
    public static boolean part(BlockState state) {
        return SpindlyBranchBlock.joins(state);
    }
}
