package com.faceless.world;

import com.faceless.config.FacelessConfig;
import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * An old well in the trees: a ring of mossy stones, two posts and a little roof over it, a chain hanging down into the
 * dark, and far down, black water. Looking down it you hear things, and now and then something looks back up (see
 * haunt/Landmarks).
 *
 * <p>The one thing in the mod that digs: the shaft goes down through earth and stone, and only those (never through
 * a plant, an ore, water, a cave or anything built), and only where its sides stay whole all the way down. Everything
 * above the ground goes only into empty air.
 */
public class WellFeature extends Feature<NoneFeatureConfiguration> {
    public WellFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        if (!FacelessConfig.landmarks()) return false;
        return build(ctx.level(), ctx.origin(), ctx.random());
    }

    /** What the shaft may go through. */
    static boolean diggable(BlockState s) {
        return s.is(BlockTags.DIRT) || s.is(BlockTags.BASE_STONE_OVERWORLD);
    }

    public static boolean build(WorldGenLevel level, BlockPos origin, RandomSource r) {
        int g = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, origin.getX(), origin.getZ());
        BlockPos c = new BlockPos(origin.getX(), g, origin.getZ());
        // level, solid ground all round, and open air over it
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
            BlockPos under = c.offset(a, -1, b);
            if (!diggable(level.getBlockState(under)) || !level.getBlockState(under).isFaceSturdy(level, under, Direction.UP)) return false;
            for (int y = 0; y <= 3; y++) if (!level.isEmptyBlock(c.offset(a, y, b))) return false;
        }
        int depth = 10 + r.nextInt(4);
        // the shaft: earth and stone only, its sides whole, solid under the bottom
        for (int d = 1; d <= depth; d++) {
            BlockPos p = c.below(d);
            if (!diggable(level.getBlockState(p))) return false;
            for (Direction side : Direction.Plane.HORIZONTAL) if (!sideWhole(level, p.relative(side))) return false;
        }
        if (!level.getBlockState(c.below(depth + 1)).isFaceSturdy(level, c.below(depth + 1), Direction.UP)) return false;

        Map<BlockPos, BlockState> plan = new LinkedHashMap<>();
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
            if (a == 0 && b == 0) continue;
            plan.put(c.offset(a, 0, b), (r.nextInt(3) == 0 ? Blocks.COBBLESTONE : Blocks.MOSSY_COBBLESTONE).defaultBlockState());
        }
        boolean alongX = r.nextBoolean();
        BlockPos postA = alongX ? c.west() : c.north(), postB = alongX ? c.east() : c.south();
        for (int y = 1; y <= 2; y++) {
            plan.put(postA.above(y), Blocks.SPRUCE_FENCE.defaultBlockState());
            plan.put(postB.above(y), Blocks.SPRUCE_FENCE.defaultBlockState());
        }
        BlockState slab = Blocks.SPRUCE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        plan.put(postA.above(3), slab);
        plan.put(c.above(3), slab);
        plan.put(postB.above(3), slab);
        plan.put(c.above(2), Blocks.CHAIN.defaultBlockState());

        // dig: air down the shaft, black water at the bottom
        for (int d = 1; d <= depth; d++) {
            level.setBlock(c.below(d), d >= depth - 1 ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
        }
        for (Map.Entry<BlockPos, BlockState> e : plan.entrySet()) level.setBlock(e.getKey(), e.getValue(), 2);
        return true;
    }

    /** A wall of the shaft: something solid (not air, a cave, water or a plant's roots in the open). */
    private static boolean sideWhole(BlockGetter level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        return !s.isAir() && s.getFluidState().isEmpty() && s.isSolidRender(level, p);
    }

    /**
     * Is {@code c} the open middle of a well (at the height of its ring)? Its four sides stone, and under it a clear
     * drop to water. Returns how far down the water is, or -1.
     */
    public static int wellDepth(BlockGetter level, BlockPos c) {
        if (!level.getBlockState(c).isAir()) return -1;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockState s = level.getBlockState(c.relative(side));
            if (!s.is(Blocks.COBBLESTONE) && !s.is(Blocks.MOSSY_COBBLESTONE)) return -1;
        }
        for (int d = 1; d <= 20; d++) {
            BlockState s = level.getBlockState(c.below(d));
            if (s.is(Blocks.WATER)) return d >= 5 ? d : -1;
            if (!s.isAir()) return -1;
        }
        return -1;
    }
}
