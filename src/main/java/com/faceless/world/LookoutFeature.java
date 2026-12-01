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
 * An old fire lookout, forty-one blocks tall: four straight spruce legs, each face braced with an X in three stages;
 * one-wide stairs winding round the outside of the legs from the ground, up through the deck; at the top a deck
 * on joists over the legs with a one-block walkway round the cabin, railed all round, and a cabin in the middle of it with windows all
 * round, a door out to the deck, and a hipped roof. Up there, the lookout's log lies open on its stand (what they saw, the last few
 * weeks they were up there), and a barrel of what they kept. From the windows you can see over the woods. Sometimes
 * someone's standing down there, looking up (see haunt/Landmarks).
 *
 * <p>Built only into empty air, all of it, on ground level enough for its legs; if a tree or anything at all is in the
 * way, it isn't built.
 */
public class LookoutFeature extends Feature<NoneFeatureConfiguration> {
    public static final ResourceKey<LootTable> LOOT = ResourceKey.create(Registries.LOOT_TABLE, Faceless.id("chests/lookout"));
    /** How high the cabin floor is over the ground. */
    public static final int FLOOR = 31;

    public LookoutFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        if (!FacelessConfig.landmarks()) return false;
        return build(ctx.level(), ctx.origin(), ctx.random());
    }

    /** How wide the deck is either side of the middle (13 across: a walkway one block wide round the cabin, then the railing), and the legs at each stage on the way up (straight up, 13 across). */
    private static final int DECK = 6;
    private static final int[] LEG = {6, 6, 6};
    /** Each stage of the legs is this tall; the deck is on top of the third. */
    private static final int STAGE = 10;
    /** The stairs wind round the outside of the legs, this far out from the middle; the cabin is this far out (9 across). */
    private static final int RING = 7, CABIN = 4;

    public static boolean build(WorldGenLevel level, BlockPos origin, RandomSource r) {
        int cx = origin.getX(), cz = origin.getZ();
        int g = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cx, cz);
        int floor = g + FLOOR;
        // its legs stand on the ground: each foot's ground no more than a block off
        int[][] feet = {{-1, -1}, {1, -1}, {-1, 1}, {1, 1}};
        int[] footGround = new int[4];
        for (int i = 0; i < 4; i++) {
            int x = cx + feet[i][0] * LEG[0], z = cz + feet[i][1] * LEG[0];
            int h = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            BlockPos under = new BlockPos(x, h - 1, z);
            if (Math.abs(h - g) > 1 || !level.getBlockState(under).isFaceSturdy(level, under, Direction.UP)
                    || !level.getBlockState(under).getFluidState().isEmpty()) return false;
            footGround[i] = h;
        }

        Map<BlockPos, BlockState> plan = new LinkedHashMap<>();
        BlockState log = Blocks.SPRUCE_LOG.defaultBlockState(), planks = Blocks.SPRUCE_PLANKS.defaultBlockState(), fence = Blocks.SPRUCE_FENCE.defaultBlockState();
        BlockState beamX = log.setValue(RotatedPillarBlock.AXIS, Direction.Axis.X), beamZ = log.setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z);
        // ---- the legs: three stages, each a little narrower, braced across every face with a thin X
        for (int k = 0; k < 3; k++) {
            int h = LEG[k], y0 = g + k * STAGE + 1, y1 = g + (k + 1) * STAGE; // (the stage's beams at its top)
            for (int[] f : feet) {
                int fromY = k == 0 ? footGround[java.util.Arrays.asList(feet).indexOf(f)] : y0;
                for (int y = fromY; y <= y1; y++) plan.put(new BlockPos(cx + f[0] * h, y, cz + f[1] * h), log);
                // (where it steps in, a block to carry it over)
                if (k > 0) plan.put(new BlockPos(cx + f[0] * h, y0 - 1, cz + f[1] * h), log);
            }
            for (int a = -h + 1; a <= h - 1; a++) {
                plan.put(new BlockPos(cx + a, y1, cz - h), beamX);
                plan.put(new BlockPos(cx + a, y1, cz + h), beamX);
                plan.put(new BlockPos(cx - h, y1, cz + a), beamZ);
                plan.put(new BlockPos(cx + h, y1, cz + a), beamZ);
            }
            // the X on each face: two diagonal beams, corner to corner, a block to each column (a clean line)
            int cols = 2 * h - 1, rows = y1 - y0;
            for (int side = 0; side < 4; side++) {
                BlockState beam = side < 2 ? beamX : beamZ;
                for (int i = 0; i < cols; i++) {
                    int a = -h + 1 + i, y = y0 + Math.round(i * (rows - 1) / (float) (cols - 1));
                    plan.putIfAbsent(face(cx, cz, side, h, a, y), beam);
                    plan.putIfAbsent(face(cx, cz, side, h, -a, y), beam);
                }
            }
        }
        // ---- the deck: joists out past the legs, planks over them, a railing round the edge
        for (int a = -DECK; a <= DECK; a++) {
            for (int b = -DECK; b <= DECK; b++) {
                if (a % 2 == 0) plan.putIfAbsent(new BlockPos(cx + a, floor - 1, cz + b), beamZ);
                BlockPos at = new BlockPos(cx + a, floor, cz + b);
                plan.put(at, planks);
                if (Math.abs(a) == DECK || Math.abs(b) == DECK) plan.put(at.above(), fence);
            }
        }
        // ---- the cabin: 7 across, a wall to the waist, windows all round, a door out to the deck on the south side
        int c = CABIN;
        for (int a = -c; a <= c; a++) for (int b = -c; b <= c; b++) {
            boolean corner = Math.abs(a) == c && Math.abs(b) == c, edge = Math.abs(a) == c || Math.abs(b) == c;
            if (!edge) continue;
            for (int y = 1; y <= 3; y++) {
                BlockPos at = new BlockPos(cx + a, floor + y, cz + b);
                plan.put(at, corner ? log : y == 1 ? planks : Blocks.GLASS_PANE.defaultBlockState());
            }
        }
        BlockState door = Blocks.SPRUCE_DOOR.defaultBlockState().setValue(net.minecraft.world.level.block.DoorBlock.FACING, Direction.SOUTH);
        plan.put(new BlockPos(cx, floor + 1, cz + c), door.setValue(net.minecraft.world.level.block.DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER));
        plan.put(new BlockPos(cx, floor + 2, cz + c), door.setValue(net.minecraft.world.level.block.DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        // ---- the roof: a ceiling, then a hipped roof stepping in from an overhang to a point, a lightning rod on top
        for (int ring = c + 1, y = floor + 4; ring >= 0; ring--, y++) {
            for (int a = -ring; a <= ring; a++) for (int b = -ring; b <= ring; b++) {
                BlockPos at = new BlockPos(cx + a, y, cz + b);
                if (ring == 0 || (Math.abs(a) < ring && Math.abs(b) < ring)) {
                    plan.put(at, planks);
                    continue;
                }
                Direction in = Math.abs(b) == ring && Math.abs(b) >= Math.abs(a) ? (b < 0 ? Direction.SOUTH : Direction.NORTH) : (a < 0 ? Direction.EAST : Direction.WEST);
                plan.put(at, Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(net.minecraft.world.level.block.StairBlock.FACING, in));
            }
        }
        plan.put(new BlockPos(cx, floor + 4 + c + 2, cz), Blocks.LIGHTNING_ROD.defaultBlockState());
        // ---- inside: someone lived up here. A bed against the west wall; an icebox (iron, its iron door shut) in the
        // north-east corner and a stove beside it; a sink; the log on its stand; a table and chair; a barrel of what
        // they kept with a candle on it; a rug; a lantern hanging from the ceiling; their coat on a stand; a clock on
        // the wall.
        int y1 = floor + 1, w = c - 1; // (the room is -w..w each way)
        BlockState bed = Blocks.BROWN_BED.defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.FACING, Direction.NORTH);
        plan.put(new BlockPos(cx - w, y1, cz - w), bed.setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.HEAD));
        plan.put(new BlockPos(cx - w, y1, cz - w + 1), bed.setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.FOOT));
        plan.put(new BlockPos(cx + w, y1, cz - w), Blocks.IRON_BLOCK.defaultBlockState());
        plan.put(new BlockPos(cx + w, y1 + 1, cz - w), Blocks.IRON_BLOCK.defaultBlockState());
        BlockState iron = Blocks.IRON_DOOR.defaultBlockState().setValue(net.minecraft.world.level.block.DoorBlock.FACING, Direction.SOUTH)
                .setValue(net.minecraft.world.level.block.DoorBlock.HINGE, net.minecraft.world.level.block.state.properties.DoorHingeSide.RIGHT);
        plan.put(new BlockPos(cx + w, y1, cz - w + 1), iron.setValue(net.minecraft.world.level.block.DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER));
        plan.put(new BlockPos(cx + w, y1 + 1, cz - w + 1), iron.setValue(net.minecraft.world.level.block.DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        plan.put(new BlockPos(cx + w, y1, cz - w + 2), Blocks.SMOKER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST));
        BlockPos stand = new BlockPos(cx + w, y1, cz + 1), barrel = new BlockPos(cx - w, y1, cz + w);
        plan.put(stand, Blocks.LECTERN.defaultBlockState().setValue(LecternBlock.FACING, Direction.WEST).setValue(LecternBlock.HAS_BOOK, true));
        plan.put(new BlockPos(cx + w, y1, cz + w), Blocks.WATER_CAULDRON.defaultBlockState().setValue(net.minecraft.world.level.block.LayeredCauldronBlock.LEVEL, 1));
        plan.put(new BlockPos(cx + w - 1, y1, cz + w), Blocks.CRAFTING_TABLE.defaultBlockState());
        plan.put(barrel, Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
        plan.put(barrel.above(), Blocks.CANDLE.defaultBlockState());
        plan.put(new BlockPos(cx - w, y1, cz + 1), Blocks.SPRUCE_STAIRS.defaultBlockState()
                .setValue(net.minecraft.world.level.block.StairBlock.FACING, Direction.WEST)); // the chair, back to the wall
        plan.put(new BlockPos(cx - w + 1, y1, cz + 1), Blocks.SPRUCE_FENCE.defaultBlockState());   // the table
        plan.put(new BlockPos(cx - w + 1, y1 + 1, cz + 1), Blocks.SPRUCE_PRESSURE_PLATE.defaultBlockState());
        plan.put(new BlockPos(cx - w + 1, y1, cz - w), Blocks.RED_CARPET.defaultBlockState());     // the rug by the bed
        plan.put(new BlockPos(cx - w + 1, y1, cz - w + 1), Blocks.RED_CARPET.defaultBlockState());
        plan.put(new BlockPos(cx - 1, y1, cz - w), Blocks.BOOKSHELF.defaultBlockState());
        plan.put(new BlockPos(cx + 1, y1, cz - w), Blocks.CHEST.defaultBlockState().setValue(net.minecraft.world.level.block.ChestBlock.FACING, Direction.SOUTH));
        plan.put(new BlockPos(cx, floor + 3, cz), Blocks.LANTERN.defaultBlockState().setValue(net.minecraft.world.level.block.LanternBlock.HANGING, true));
        BlockPos coat = new BlockPos(cx + w - 1, y1, cz - w + 2), clock = new BlockPos(cx, y1 + 1, cz - w);

        // ---- the stairs: one block wide, round and round the outside of the legs from the ground up to the deck,
        // a step up and then a landing, all the way; they come up through the deck outside the cabin, by its door
        java.util.List<int[]> ring = new java.util.ArrayList<>();
        for (int a = -RING; a < RING; a++) ring.add(new int[] {a, -RING});
        for (int b = -RING; b < RING; b++) ring.add(new int[] {RING, b});
        for (int a = RING; a > -RING; a--) ring.add(new int[] {a, RING});
        for (int b = RING; b > -RING; b--) ring.add(new int[] {-RING, b});
        int cells = 2 * (FLOOR + 1), n = ring.size();
        int end = 2 * RING + 2 * RING + RING; // (the middle of the south side, by the door)
        java.util.Set<BlockPos> clear = new java.util.HashSet<>();
        java.util.List<BlockPos> steps = new java.util.ArrayList<>();
        for (int i = 0; i < cells; i++) {
            int[] at = ring.get(Math.floorMod(end - (cells - 1) + i, n)), next = ring.get(Math.floorMod(end - (cells - 1) + i + 1, n));
            int y = g + i / 2;
            BlockPos p = new BlockPos(cx + at[0], y, cz + at[1]);
            if (y <= g + 1 && !level.isEmptyBlock(p)) continue; // (the first step or two, where the ground's a little higher)
            Direction up = Direction.fromDelta(next[0] - at[0], 0, next[1] - at[1]);
            plan.put(p, i % 2 == 0 && up != null
                    ? Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(net.minecraft.world.level.block.StairBlock.FACING, up)
                    : Blocks.SPRUCE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, net.minecraft.world.level.block.state.properties.SlabType.TOP));
            steps.add(p);
        }
        // a gap in the railing where they come up, by the cabin door
        plan.remove(new BlockPos(cx, floor + 1, cz + DECK));
        // headroom over every step (through the deck, near the top), kept clear
        for (BlockPos p : steps) {
            for (int up = 1; up <= 3; up++) {
                BlockPos q = p.above(up);
                if (steps.contains(q)) continue;
                plan.remove(q);
                clear.add(q);
            }
        }

        // all of it into empty air, or none of it
        for (BlockPos p : plan.keySet()) {
            if (!level.isEmptyBlock(p) || !level.getBlockState(p).getFluidState().isEmpty()) return false;
        }
        for (BlockPos p : clear) if (!level.isEmptyBlock(p)) return false;
        for (Map.Entry<BlockPos, BlockState> e : plan.entrySet()) level.setBlock(e.getKey(), e.getValue(), 2);
        // fences, windows and the roof's stairs joined up to what's round them
        for (BlockPos p : plan.keySet()) {
            BlockState st = level.getBlockState(p);
            if (st.is(Blocks.SPRUCE_FENCE) || st.is(Blocks.GLASS_PANE) || st.is(Blocks.SPRUCE_STAIRS)) {
                level.setBlock(p, net.minecraft.world.level.block.Block.updateFromNeighbourShapes(st, level, p), 2);
            }
        }
        if (level.getBlockEntity(stand) instanceof LecternBlockEntity lectern) lectern.setBook(log(r));
        RandomizableContainer.setBlockEntityLootTable(level, r, barrel, LOOT);
        // their coat and hat on a stand by the icebox; a clock on the north wall
        net.minecraft.world.entity.decoration.ArmorStand stand2 = new net.minecraft.world.entity.decoration.ArmorStand(level.getLevel(),
                coat.getX() + 0.5, coat.getY(), coat.getZ() + 0.5);
        stand2.setYRot(180f);
        ItemStack jacket = new ItemStack(Items.LEATHER_CHESTPLATE), hat = new ItemStack(Items.LEATHER_HELMET);
        jacket.set(DataComponents.DYED_COLOR, new net.minecraft.world.item.component.DyedItemColor(0x5a4a2e, false));
        hat.set(DataComponents.DYED_COLOR, new net.minecraft.world.item.component.DyedItemColor(0x4a5a34, false));
        stand2.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, jacket);
        stand2.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, hat);
        level.addFreshEntity(stand2);
        net.minecraft.world.entity.decoration.ItemFrame frame = new net.minecraft.world.entity.decoration.ItemFrame(level.getLevel(), clock, Direction.SOUTH);
        frame.setItem(new ItemStack(Items.CLOCK), false);
        level.addFreshEntity(frame);
        return true;
    }

    /** A spot on face {@code side} (0 north, 1 south, 2 west, 3 east) of a stage {@code h} out from the middle: {@code a} along it, at height {@code y}. */
    private static BlockPos face(int cx, int cz, int side, int h, int a, int y) {
        return switch (side) {
            case 0 -> new BlockPos(cx + a, y, cz - h);
            case 1 -> new BlockPos(cx + a, y, cz + h);
            case 2 -> new BlockPos(cx - h, y, cz + a);
            default -> new BlockPos(cx + h, y, cz + a);
        };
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
                "Day 17\n\nHe was at the foot of the tower this morning. Right at the bottom of the stairs. Looking up.\n\nHe doesn't have a\n\nI've wedged the door. I'm not going down.",
                "Day ?\n\nHe doesn't climb. He doesn't need to. Every time I look out he's in a different window.\n\nIf you're reading this don't stay after dark.\n\nDon't look down."));
        List<Filterable<Component>> out = new ArrayList<>();
        for (String p : pages) out.add(Filterable.passThrough(Component.literal(p).withStyle(Style.EMPTY)));
        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("Lookout Log"), name, 1, out, true));
        return book;
    }
}
