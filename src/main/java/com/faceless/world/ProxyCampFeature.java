package com.faceless.world;

import com.faceless.Faceless;
import com.faceless.block.MarkBlock;
import com.faceless.block.MarkDesign;
import com.faceless.config.FacelessConfig;
import com.faceless.entity.ProxyEntity;
import com.faceless.registry.ModBlocks;
import com.mojang.serialization.Codec;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.storage.loot.LootTable;

/**
 * One of his encampments: a ring of tents and lean-tos round a fire that's still burning, crates of what they've
 * taken, stick totems at its edge, his mark cut into the trees round about, and in the middle of it one of his spindly
 * trees. Three to five of his people live here (entity/ProxyEntity). Only ever built into empty air.
 */
public class ProxyCampFeature extends Feature<NoneFeatureConfiguration> {
    public static final ResourceKey<LootTable> LOOT = ResourceKey.create(Registries.LOOT_TABLE, Faceless.id("chests/proxy_camp"));
    /** How far out the ring of tents is from the fire. */
    private static final int RING = 6;

    public ProxyCampFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        if (!FacelessConfig.landmarks()) return false;
        return build(ctx.level(), ctx.origin(), ctx.random());
    }

    /** Why the last camp couldn't be built (for tests). */
    public static String why = "";

    public static boolean build(WorldGenLevel level, BlockPos origin, RandomSource r) {
        int g = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, origin.getX(), origin.getZ());
        BlockPos fire = new BlockPos(origin.getX(), g, origin.getZ());
        // level enough ground round the fire, out to the tents
        for (int a = -RING - 2; a <= RING + 2; a += 2) for (int b = -RING - 2; b <= RING + 2; b += 2) {
            int h = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, fire.getX() + a, fire.getZ() + b);
            BlockPos under = new BlockPos(fire.getX() + a, h - 1, fire.getZ() + b);
            if (Math.abs(h - g) > 1 || !level.getBlockState(under).getFluidState().isEmpty()) {
                why = "uneven ground at " + under;
                return false;
            }
        }
        Map<BlockPos, BlockState> plan = new LinkedHashMap<>();
        // the fire, ringed with stones, a log or two to sit on
        plan.put(fire, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, true));
        for (Direction d : Direction.Plane.HORIZONTAL) {
            plan.put(onGround(level, fire.relative(d, 2).relative(d.getClockWise())), Blocks.COBBLESTONE_WALL.defaultBlockState());
        }
        plan.put(onGround(level, fire.east(3)), Blocks.SPRUCE_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z));
        plan.put(onGround(level, fire.west(3)), Blocks.SPRUCE_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z));
        // tents and lean-tos round it: four, at the four quarters, each open toward the fire
        int k = 0;
        for (Direction out : Direction.Plane.HORIZONTAL) {
            BlockPos mouth = onGround(level, fire.relative(out, RING));
            Direction along = out.getClockWise();
            BlockState canvas = (k % 2 == 0 ? Blocks.BLACK_WOOL : Blocks.GRAY_WOOL).defaultBlockState();
            if (k == 1 || k == 3) {
                // a lean-to: a sloped roof of planks on two posts
                for (int s = -1; s <= 1; s++) {
                    BlockPos q = mouth.relative(along, s);
                    plan.put(q.relative(out).above(), Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(net.minecraft.world.level.block.StairBlock.FACING, out.getOpposite()));
                    plan.put(q.above(2), Blocks.SPRUCE_SLAB.defaultBlockState());
                }
                plan.put(mouth.relative(along, -1).above(), Blocks.SPRUCE_FENCE.defaultBlockState());
                plan.put(mouth.relative(along, 1).above(), Blocks.SPRUCE_FENCE.defaultBlockState());
                plan.put(mouth.relative(out), Blocks.BROWN_CARPET.defaultBlockState());
            } else {
                // a tent: a ridge of dark wool, a bedroll inside
                for (int d = 0; d <= 2; d++) {
                    BlockPos mid = mouth.relative(out, d);
                    plan.put(mid.relative(along, 1), canvas);
                    plan.put(mid.relative(along, -1), canvas);
                    plan.put(mid.above(), canvas);
                    if (d > 0) plan.put(mid, Blocks.GRAY_CARPET.defaultBlockState());
                }
                plan.put(mouth.relative(out, 3), canvas);
            }
            k++;
        }
        // crates of what they've taken, by the fire
        BlockPos crate1 = onGround(level, fire.north(3).east(3)), crate2 = onGround(level, fire.south(3).west(3));
        plan.put(crate1, Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
        plan.put(crate2, Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
        plan.put(crate1.above(), Blocks.CANDLE.defaultBlockState());
        // sometimes someone they've taken, in a cage of fence posts by the fire (see village/Captives)
        BlockPos cage = r.nextInt(2) == 0 ? onGround(level, fire.offset(-4, 0, -4)) : null;
        if (cage != null) {
            for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
                if (a == 0 && b == 0) continue;
                BlockPos q = new BlockPos(cage.getX() + a, cage.getY(), cage.getZ() + b);
                plan.put(q, Blocks.SPRUCE_FENCE.defaultBlockState());
                plan.put(q.above(), Blocks.SPRUCE_FENCE.defaultBlockState());
            }
            plan.put(cage.above(2), Blocks.SPRUCE_SLAB.defaultBlockState());
            plan.put(cage.above(), Blocks.AIR.defaultBlockState());
            plan.put(cage, Blocks.AIR.defaultBlockState());
        }
        // stick totems at the edge of it
        for (int i = 0; i < 4; i++) {
            double a = i * Math.PI / 2 + Math.PI / 4;
            plan.put(onGround(level, fire.offset((int) Math.round(Math.cos(a) * (RING + 3)), 0, (int) Math.round(Math.sin(a) * (RING + 3)))),
                    ModBlocks.STICK_TOTEM.get().defaultBlockState());
        }
        for (BlockPos p : plan.keySet()) {
            if (!level.isEmptyBlock(p) || !level.getBlockState(p).getFluidState().isEmpty()) {
                why = "not empty at " + p + ": " + level.getBlockState(p);
                return false;
            }
        }
        for (Map.Entry<BlockPos, BlockState> e : plan.entrySet()) if (!e.getValue().isAir()) level.setBlock(e.getKey(), e.getValue(), 2);
        for (BlockPos p : plan.keySet()) {
            BlockState st = level.getBlockState(p);
            if (st.is(Blocks.SPRUCE_FENCE) || st.is(Blocks.SPRUCE_STAIRS) || st.is(Blocks.COBBLESTONE_WALL)) {
                level.setBlock(p, net.minecraft.world.level.block.Block.updateFromNeighbourShapes(st, level, p), 2);
            }
        }
        RandomizableContainer.setBlockEntityLootTable(level, r, crate1, LOOT);
        RandomizableContainer.setBlockEntityLootTable(level, r, crate2, LOOT);
        // his mark cut into the trees round about (on the open side of a trunk, into the air beside it)
        int marks = 0;
        for (int tries = 0; tries < 80 && marks < 5; tries++) {
            BlockPos t = fire.offset(r.nextInt(31) - 15, r.nextInt(4) + 1, r.nextInt(31) - 15);
            if (!level.getBlockState(t).is(BlockTags.LOGS)) continue;
            Direction side = Direction.Plane.HORIZONTAL.getRandomDirection(r);
            BlockPos on = t.relative(side);
            BlockState mark = MarkBlock.of(ModBlocks.HIS_MARK.get(), side, MarkDesign.values()[r.nextInt(MarkDesign.values().length)]);
            if (!level.isEmptyBlock(on) || !mark.canSurvive(level, on)) continue;
            level.setBlock(on, mark, 2);
            marks++;
        }
        // one of his trees, a little way off from the fire, if there's room for it
        for (int tries = 0; tries < 6; tries++) {
            double a = r.nextDouble() * Math.PI * 2;
            BlockPos base = onGround(level, fire.offset((int) (Math.cos(a) * 3), 0, (int) (Math.sin(a) * 3)));
            if (plan.containsKey(base) || SpindlyTree.grow(level, base, r, false) != null) break;
        }
        if (cage != null) {
            var v = com.faceless.village.Captives.make(level.getLevel(), cage);
            if (v != null) level.addFreshEntity(v);
        }
        // and the people who live here
        int people = 3 + r.nextInt(3);
        for (int i = 0; i < people; i++) {
            double a = r.nextDouble() * Math.PI * 2;
            BlockPos at = onGround(level, fire.offset((int) (Math.cos(a) * 4), 0, (int) (Math.sin(a) * 4)));
            // (not up on a tent or a crate: on the ground, with room to stand)
            if (Math.abs(at.getY() - fire.getY()) > 1 || !level.isEmptyBlock(at) || !level.isEmptyBlock(at.above())) at = fire.offset(i % 2 == 0 ? 2 : -2, 0, i < 2 ? 1 : -1);
            ProxyEntity e = ProxyEntity.make(level.getLevel(), at, fire);
            if (e != null) level.addFreshEntity(e);
        }
        return true;
    }

    /** The air just over the ground at that spot (the ground may be a block up or down from the fire's). */
    private static BlockPos onGround(WorldGenLevel level, BlockPos p) {
        int h = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ());
        return new BlockPos(p.getX(), h, p.getZ());
    }
}
