package com.faceless.world;

import com.faceless.Faceless;
import com.faceless.config.FacelessConfig;
import com.faceless.registry.ModBlocks;
import com.mojang.serialization.Codec;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.storage.loot.LootTable;

/**
 * An old radio shack: a hut of grey spruce boards, one window, a door; beside it a tall antenna of iron bars with
 * cross-arms near the top and a rod on the tip. Inside, an old radio set on a desk, a chair, a barrel of what they
 * kept (batteries, flares). The set picks up every walkie-talkie channel; sometimes it reads out numbers (haunt/Radio).
 * Only ever built into empty air, on level ground.
 */
public class RadioShackFeature extends Feature<NoneFeatureConfiguration> {
    public static final ResourceKey<LootTable> LOOT = ResourceKey.create(Registries.LOOT_TABLE, Faceless.id("chests/radio_shack"));

    public RadioShackFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        if (!FacelessConfig.landmarks()) return false;
        return build(ctx.level(), ctx.origin(), ctx.random());
    }

    public static boolean build(WorldGenLevel level, BlockPos origin, RandomSource r) {
        int x0 = origin.getX() - 2, z0 = origin.getZ() - 2;
        int g = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, origin.getX(), origin.getZ());
        // level ground under all of it (the hut, and the antenna's foot beside it)
        for (int a = -1; a <= 6; a++) for (int b = -1; b <= 5; b++) {
            BlockPos under = new BlockPos(x0 + a, g - 1, z0 + b);
            if (level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x0 + a, z0 + b) != g
                    || !level.getBlockState(under).isFaceSturdy(level, under, Direction.UP) || !level.getBlockState(under).getFluidState().isEmpty()) return false;
        }
        Map<BlockPos, BlockState> plan = new LinkedHashMap<>();
        BlockState log = Blocks.SPRUCE_LOG.defaultBlockState(), planks = Blocks.SPRUCE_PLANKS.defaultBlockState();
        // the hut: 5 x 5, three high; the door in the south wall, a window in the west
        for (int a = 0; a <= 4; a++) for (int b = 0; b <= 4; b++) {
            boolean corner = (a == 0 || a == 4) && (b == 0 || b == 4), edge = a == 0 || a == 4 || b == 0 || b == 4;
            if (!edge) continue;
            for (int y = 0; y <= 2; y++) plan.put(new BlockPos(x0 + a, g + y, z0 + b), corner ? log : planks);
        }
        BlockState door = Blocks.SPRUCE_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH);
        plan.put(new BlockPos(x0 + 2, g, z0 + 4), door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        plan.put(new BlockPos(x0 + 2, g + 1, z0 + 4), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        plan.put(new BlockPos(x0, g + 1, z0 + 2), Blocks.GLASS_PANE.defaultBlockState());
        plan.put(new BlockPos(x0 + 4, g + 1, z0 + 2), Blocks.GLASS_PANE.defaultBlockState());
        // a flat roof of slabs, a little over the walls
        for (int a = -1; a <= 5; a++) for (int b = -1; b <= 5; b++) {
            plan.put(new BlockPos(x0 + a, g + 3, z0 + b), Blocks.SPRUCE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM));
        }
        // inside: the set on a desk against the north wall, a chair, a barrel, a lantern long out (a candle), a rug
        BlockPos desk = new BlockPos(x0 + 2, g, z0 + 1);
        plan.put(desk, Blocks.SPRUCE_PLANKS.defaultBlockState());
        plan.put(desk.above(), ModBlocks.RADIO.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.SOUTH));
        plan.put(new BlockPos(x0 + 2, g, z0 + 2), Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH));
        BlockPos barrel = new BlockPos(x0 + 1, g, z0 + 1);
        plan.put(barrel, Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
        plan.put(barrel.above(), Blocks.CANDLE.defaultBlockState());
        plan.put(new BlockPos(x0 + 3, g, z0 + 1), Blocks.SPRUCE_TRAPDOOR.defaultBlockState()
                .setValue(net.minecraft.world.level.block.TrapDoorBlock.HALF, net.minecraft.world.level.block.state.properties.Half.TOP)); // a shelf
        plan.put(new BlockPos(x0 + 1, g, z0 + 3), Blocks.BROWN_CARPET.defaultBlockState());
        plan.put(new BlockPos(x0 + 3, g, z0 + 3), Blocks.BROWN_CARPET.defaultBlockState());
        // the antenna, beside the hut: a log foot, then iron bars up to fourteen high, cross-arms near the top, a rod on the tip
        BlockPos foot = new BlockPos(x0 + 6, g, z0 + 1);
        plan.put(foot, log);
        plan.put(foot.above(), log);
        for (int y = 2; y <= 14; y++) plan.put(foot.above(y), Blocks.IRON_BARS.defaultBlockState());
        for (int y : new int[] {10, 13}) {
            plan.put(foot.above(y).north(), Blocks.IRON_BARS.defaultBlockState());
            plan.put(foot.above(y).south(), Blocks.IRON_BARS.defaultBlockState());
        }
        plan.put(foot.above(15), Blocks.LIGHTNING_ROD.defaultBlockState());
        // the cable from the antenna in over the roof
        plan.put(new BlockPos(x0 + 5, g + 4, z0 + 1), Blocks.CHAIN.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X));

        for (BlockPos p : plan.keySet()) {
            if (!level.isEmptyBlock(p) || !level.getBlockState(p).getFluidState().isEmpty()) return false;
        }
        // (and the room inside left as it was: empty)
        for (int a = 1; a <= 3; a++) for (int b = 1; b <= 3; b++) for (int y = 0; y <= 2; y++) {
            if (!level.isEmptyBlock(new BlockPos(x0 + a, g + y, z0 + b))) return false;
        }
        for (Map.Entry<BlockPos, BlockState> e : plan.entrySet()) level.setBlock(e.getKey(), e.getValue(), 2);
        for (BlockPos p : plan.keySet()) {
            BlockState st = level.getBlockState(p);
            if (st.is(Blocks.IRON_BARS) || st.is(Blocks.GLASS_PANE) || st.is(Blocks.SPRUCE_STAIRS)) {
                level.setBlock(p, Block.updateFromNeighbourShapes(st, level, p), 2);
            }
        }
        RandomizableContainer.setBlockEntityLootTable(level, r, barrel, LOOT);
        return true;
    }
}
