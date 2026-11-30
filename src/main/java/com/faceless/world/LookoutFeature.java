package com.faceless.world;

import com.faceless.Faceless;
import com.faceless.config.FacelessConfig;
import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.network.Filterable;
import net.minecraft.util.RandomSource;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.storage.loot.LootTable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * An old fire lookout: four tall spruce legs braced twice on the way up, a ladder up the middle, and at the top a
 * little cabin with windows all round. Up there, the lookout's log lies open on its stand (what they saw, the last few
 * weeks they were up there), and a barrel of what they kept. From the windows you can see over the woods. Sometimes
 * someone's standing down there, looking up (see haunt/Landmarks).
 *
 * <p>Built only into empty air, all of it, on ground level enough for its legs; if a tree or anything at all is in the
 * way, it isn't built.
 */
public class LookoutFeature extends Feature<NoneFeatureConfiguration> {
    public static final ResourceKey<LootTable> LOOT = ResourceKey.create(Registries.LOOT_TABLE, Faceless.id("chests/lookout"));
    /** How high the cabin floor is over the ground. */
    public static final int FLOOR = 12;

    public LookoutFeature(Codec<NoneFeatureConfiguration> codec) {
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
        // its legs stand on the ground: each corner's ground no more than a block off
        int[] cornerGround = new int[4];
        int[][] corners = {{0, 0}, {4, 0}, {0, 4}, {4, 4}};
        for (int i = 0; i < 4; i++) {
            int h = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x0 + corners[i][0], z0 + corners[i][1]);
            BlockPos under = new BlockPos(x0 + corners[i][0], h - 1, z0 + corners[i][1]);
            if (Math.abs(h - g) > 1 || !level.getBlockState(under).isFaceSturdy(level, under, Direction.UP)
                    || !level.getBlockState(under).getFluidState().isEmpty()) return false;
            cornerGround[i] = h;
        }
        BlockPos spineBase = new BlockPos(x0 + 2, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x0 + 2, z0 + 2), z0 + 2);
        if (Math.abs(spineBase.getY() - g) > 1 || !level.getBlockState(spineBase.below()).isFaceSturdy(level, spineBase.below(), Direction.UP)) return false;
        int floor = g + FLOOR;

        Map<BlockPos, BlockState> plan = new LinkedHashMap<>();
        BlockState up = Blocks.SPRUCE_LOG.defaultBlockState();
        BlockState planks = Blocks.SPRUCE_PLANKS.defaultBlockState();
        // the legs, ground to roof
        for (int i = 0; i < 4; i++) {
            for (int y = cornerGround[i]; y <= floor + 3; y++) plan.put(new BlockPos(x0 + corners[i][0], y, z0 + corners[i][1]), up);
        }
        // braced twice on the way up
        for (int y : new int[] {g + 4, g + 8}) {
            for (int a = 1; a <= 3; a++) {
                BlockState alongX = up.setValue(RotatedPillarBlock.AXIS, Direction.Axis.X), alongZ = up.setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z);
                plan.put(new BlockPos(x0 + a, y, z0), alongX);
                plan.put(new BlockPos(x0 + a, y, z0 + 4), alongX);
                plan.put(new BlockPos(x0, y, z0 + a), alongZ);
                plan.put(new BlockPos(x0 + 4, y, z0 + a), alongZ);
            }
        }
        // the spine up the middle, with the ladder on its north side, up through a hole in the floor
        for (int y = spineBase.getY(); y < floor; y++) plan.put(new BlockPos(x0 + 2, y, z0 + 2), up);
        BlockState ladder = Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.NORTH);
        for (int y = spineBase.getY(); y <= floor; y++) plan.put(new BlockPos(x0 + 2, y, z0 + 1), ladder);
        // the cabin: a floor, a wall to the waist, windows all round, a wall over them, a roof that overhangs
        for (int a = 0; a <= 4; a++) for (int b = 0; b <= 4; b++) {
            boolean corner = (a == 0 || a == 4) && (b == 0 || b == 4), edge = a == 0 || a == 4 || b == 0 || b == 4;
            if (corner) continue;
            BlockPos at = new BlockPos(x0 + a, floor, z0 + b);
            if (!(a == 2 && b == 1)) plan.put(at, planks);
            if (edge) {
                plan.put(at.above(1), planks);
                plan.put(at.above(2), Blocks.GLASS.defaultBlockState());
                plan.put(at.above(3), planks);
            }
        }
        for (int a = -1; a <= 5; a++) for (int b = -1; b <= 5; b++) {
            plan.put(new BlockPos(x0 + a, floor + 4, z0 + b), Blocks.SPRUCE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, net.minecraft.world.level.block.state.properties.SlabType.BOTTOM));
        }
        // inside: the log on its stand, a barrel, a candle long out
        BlockPos stand = new BlockPos(x0 + 3, floor + 1, z0 + 3), barrel = new BlockPos(x0 + 1, floor + 1, z0 + 3);
        plan.put(stand, Blocks.LECTERN.defaultBlockState().setValue(LecternBlock.FACING, Direction.NORTH).setValue(LecternBlock.HAS_BOOK, true));
        plan.put(barrel, Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
        plan.put(barrel.above(), Blocks.CANDLE.defaultBlockState());
        plan.put(new BlockPos(x0 + 1, floor + 1, z0 + 1), Blocks.SPRUCE_STAIRS.defaultBlockState()
                .setValue(net.minecraft.world.level.block.StairBlock.FACING, Direction.WEST)); // a seat by the window

        // all of it into empty air, or none of it
        for (BlockPos p : plan.keySet()) {
            if (!level.isEmptyBlock(p) || !level.getBlockState(p).getFluidState().isEmpty()) return false;
        }
        for (Map.Entry<BlockPos, BlockState> e : plan.entrySet()) level.setBlock(e.getKey(), e.getValue(), 2);
        if (level.getBlockEntity(stand) instanceof LecternBlockEntity lectern) lectern.setBook(log(r));
        RandomizableContainer.setBlockEntityLootTable(level, r, barrel, LOOT);
        return true;
    }

    /** The lookout's log: the last weeks they were up there. */
    public static ItemStack log(RandomSource r) {
        String[] who = {"R. Hale", "J. Ostrander", "M. Kessler", "D. Pruitt", "A. Lindqvist"};
        String name = who[r.nextInt(who.length)];
        List<String> pages = new ArrayList<>(List.of(
                "LOOKOUT LOG\n\nStation 14\n\nObserver: " + name + "\n\nVisibility good. No smoke. Logged the usual: wind NW, light. Elk in the burn scar at dawn.",
                "Day 9\n\nNo smoke.\n\nSomeone standing at the treeline south of the tower around dusk. Too far to wave. Didn't move while I watched. Gone when I came back with the glasses.",
                "Day 12\n\nSouth treeline again. Same spot. He's tall. Taller than he should be at that distance, I keep checking the scale against the pines.\n\nNo one's supposed to be out here.",
                "Day 15\n\nRadio's been bad. Static every time I try the base. Twice I heard something in it that wasn't static.\n\nHe's closer. North side now.",
                "Day 17\n\nHe was at the foot of the tower this morning. Right at the bottom of the ladder. Looking up.\n\nHe doesn't have a\n\nI've pulled the ladder hatch shut. I'm not going down.",
                "Day ?\n\nHe doesn't climb. He doesn't need to. Every time I look out he's in a different window.\n\nIf you're reading this don't stay after dark.\n\nDon't look down."));
        List<Filterable<Component>> out = new ArrayList<>();
        for (String p : pages) out.add(Filterable.passThrough(Component.literal(p).withStyle(Style.EMPTY)));
        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("Lookout Log"), name, 1, out, true));
        return book;
    }
}
