package com.faceless.registry;

import com.faceless.Faceless;
import com.faceless.block.CreakyFloorBlock;
import com.faceless.block.StaticTvBlock;
import com.faceless.block.StickTotemBlock;
import com.faceless.block.WallDecalBlock;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.block.state.properties.WoodType;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Building blocks: the dead wood of his forest, the rot of abandoned cabins, dark stone with his
 * mark scratched in, and the things proxies leave behind.
 */
public final class ModBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Faceless.MODID);
    /** Every block that has an item, in creative-tab order. */
    public static final List<DeferredBlock<? extends Block>> WITH_ITEMS = new ArrayList<>();

    private static BlockBehaviour.Properties wood() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GRAY).instrument(NoteBlockInstrument.BASS)
                .strength(2f, 3f).sound(SoundType.WOOD).ignitedByLava();
    }

    private static BlockBehaviour.Properties stone() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.DEEPSLATE).instrument(NoteBlockInstrument.BASEDRUM)
                .requiresCorrectToolForDrops().strength(1.8f, 6f).sound(SoundType.DEEPSLATE_BRICKS);
    }

    // ---------------------------------------------------------------- dead wood
    public static final DeferredBlock<RotatedPillarBlock> DEAD_LOG = block("dead_log", () -> new RotatedPillarBlock(wood()));
    public static final DeferredBlock<Block> DEAD_PLANKS = block("dead_planks", () -> new Block(wood()));
    public static final DeferredBlock<StairBlock> DEAD_STAIRS = block("dead_stairs",
            () -> new StairBlock(DEAD_PLANKS.get().defaultBlockState(), wood()));
    public static final DeferredBlock<SlabBlock> DEAD_SLAB = block("dead_slab", () -> new SlabBlock(wood()));
    public static final DeferredBlock<FenceBlock> DEAD_FENCE = block("dead_fence", () -> new FenceBlock(wood()));
    public static final DeferredBlock<FenceGateBlock> DEAD_FENCE_GATE = block("dead_fence_gate",
            () -> new FenceGateBlock(WoodType.DARK_OAK, wood()));
    public static final DeferredBlock<DoorBlock> DEAD_DOOR = block("dead_door",
            () -> new DoorBlock(BlockSetType.DARK_OAK, wood().strength(3f).noOcclusion().pushReaction(PushReaction.DESTROY)));

    // ---------------------------------------------------------------- his spindly tree: pale as bone, no leaves
    public static final DeferredBlock<com.faceless.block.SpindlyTrunkBlock> SPINDLY_TRUNK = block("spindly_trunk",
            () -> new com.faceless.block.SpindlyTrunkBlock(wood().mapColor(MapColor.SNOW).noOcclusion()));
    public static final DeferredBlock<com.faceless.block.SpindlyBranchBlock> SPINDLY_BRANCH = block("spindly_branch",
            () -> new com.faceless.block.SpindlyBranchBlock(0.125f, wood().mapColor(MapColor.SNOW).strength(1f, 2f).noOcclusion()));
    public static final DeferredBlock<com.faceless.block.SpindlyBranchBlock> SPINDLY_TWIG = block("spindly_twig",
            () -> new com.faceless.block.SpindlyBranchBlock(0.0625f, wood().mapColor(MapColor.SNOW).strength(0.4f, 1f).noOcclusion()));

    // ---------------------------------------------------------------- abandoned house
    public static final DeferredBlock<Block> ROTTEN_PLANKS = block("rotten_planks", () -> new Block(wood().strength(1.5f, 2f)));
    public static final DeferredBlock<StairBlock> ROTTEN_STAIRS = block("rotten_stairs",
            () -> new StairBlock(ROTTEN_PLANKS.get().defaultBlockState(), wood().strength(1.5f, 2f)));
    public static final DeferredBlock<SlabBlock> ROTTEN_SLAB = block("rotten_slab", () -> new SlabBlock(wood().strength(1.5f, 2f)));
    public static final DeferredBlock<CreakyFloorBlock> CREAKY_FLOOR = block("creaky_floor",
            () -> new CreakyFloorBlock(wood().strength(1.5f, 2f)));
    public static final DeferredBlock<Block> PEELING_WALLPAPER = block("peeling_wallpaper",
            () -> new Block(wood().mapColor(MapColor.TERRACOTTA_BROWN).strength(1.2f)));
    public static final DeferredBlock<Block> BOARDED_WINDOW = block("boarded_window",
            () -> new Block(wood().noOcclusion().isViewBlocking((s, l, p) -> false).isSuffocating((s, l, p) -> false)));

    // ---------------------------------------------------------------- marked stone
    public static final DeferredBlock<Block> DARK_STONE_BRICKS = block("dark_stone_bricks", () -> new Block(stone()));
    public static final DeferredBlock<Block> CRACKED_DARK_STONE_BRICKS = block("cracked_dark_stone_bricks", () -> new Block(stone()));
    public static final DeferredBlock<Block> MARKED_STONE_BRICKS = block("marked_stone_bricks", () -> new Block(stone()));
    public static final DeferredBlock<StairBlock> DARK_STONE_BRICK_STAIRS = block("dark_stone_brick_stairs",
            () -> new StairBlock(DARK_STONE_BRICKS.get().defaultBlockState(), stone()));
    public static final DeferredBlock<SlabBlock> DARK_STONE_BRICK_SLAB = block("dark_stone_brick_slab", () -> new SlabBlock(stone()));

    // ---------------------------------------------------------------- decorations
    public static final DeferredBlock<StaticTvBlock> STATIC_TV = block("static_tv", () -> new StaticTvBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(1.5f).sound(SoundType.METAL).lightLevel(s -> 6)));
    public static final DeferredBlock<WallDecalBlock> MASK_HANGING = block("mask_hanging", () -> new WallDecalBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).noCollission().instabreak().sound(SoundType.BONE_BLOCK)));
    public static final DeferredBlock<WallDecalBlock> NAILED_PAGES = block("nailed_pages", () -> new WallDecalBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.SAND).noCollission().instabreak().sound(new net.neoforged.neoforge.common.util.DeferredSoundType(1f, 1f,
                    () -> net.minecraft.sounds.SoundEvents.GRASS_BREAK, () -> net.minecraft.sounds.SoundEvents.GRASS_STEP, () -> ModSounds.HAMMER.get(),
                    () -> net.minecraft.sounds.SoundEvents.GRASS_HIT, () -> net.minecraft.sounds.SoundEvents.GRASS_FALL))));
    /** An old radio set, in the radio shacks (see haunt/Radio). */
    public static final DeferredBlock<com.faceless.block.RadioBlock> RADIO = block("radio", () -> new com.faceless.block.RadioBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BROWN).strength(1.5f).sound(SoundType.WOOD).noOcclusion()));
    /** A bright ribbon tied on a tree, to find your way back (see haunt/Ribbons). */
    public static final DeferredBlock<WallDecalBlock> TRAIL_RIBBON = block("trail_ribbon", () -> new WallDecalBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_ORANGE).noCollission().instabreak().sound(SoundType.WOOL)));
    public static final DeferredBlock<StickTotemBlock> STICK_TOTEM = block("stick_totem", () -> new StickTotemBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).noCollission().instabreak().sound(SoundType.SCAFFOLDING)
                    .noOcclusion()));

    /** What's left of the leaves on the dead-wood trees of his woods: thin, grey, mostly gaps. */
    public static final DeferredBlock<net.minecraft.world.level.block.LeavesBlock> DEAD_LEAVES = block("dead_leaves",
            () -> new net.minecraft.world.level.block.LeavesBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GRAY).strength(0.2f)
                    .randomTicks().sound(SoundType.GRASS).noOcclusion().isValidSpawn((s, l, p, e) -> false).isSuffocating((s, l, p) -> false)
                    .isViewBlocking((s, l, p) -> false).ignitedByLava().pushReaction(PushReaction.DESTROY).isRedstoneConductor((s, l, p) -> false)));

    // ---- keeping him off (see world/Wards)
    public static final DeferredBlock<com.faceless.block.IncenseBurnerBlock> INCENSE_BURNER = block("incense_burner",
            () -> new com.faceless.block.IncenseBurnerBlock(BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_BROWN).strength(0.4f)
                    .sound(SoundType.DECORATED_POT).noOcclusion().pushReaction(PushReaction.DESTROY)
                    .lightLevel(st -> st.getValue(com.faceless.block.IncenseBurnerBlock.CHARGES) > 0 ? 4 : 0)));
    public static final DeferredBlock<com.faceless.block.SaltBlock> SALT = block("salt", () -> new com.faceless.block.SaltBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).noCollission().instabreak().sound(SoundType.SAND).randomTicks()
                    .noOcclusion().pushReaction(PushReaction.DESTROY)));
    public static final DeferredBlock<com.faceless.block.WardCharmBlock> WARD_CHARM = block("ward_charm", () -> new com.faceless.block.WardCharmBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).noCollission().instabreak().sound(SoundType.SCAFFOLDING)
                    .pushReaction(PushReaction.DESTROY)));
    public static final DeferredBlock<com.faceless.block.WindChimesBlock> WIND_CHIMES = block("wind_chimes", () -> new com.faceless.block.WindChimesBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).noCollission().instabreak().sound(SoundType.CHAIN).noOcclusion()
                    .pushReaction(PushReaction.DESTROY)));

    /** A puddle of rain on the ground (see block/PuddleBlock, world/Puddles). No item. */
    public static final DeferredBlock<com.faceless.block.PuddleBlock> PUDDLE = BLOCKS.register("puddle",
            () -> new com.faceless.block.PuddleBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WATER).noCollission().instabreak().replaceable()
                    .sound(SoundType.WET_GRASS).noLootTable().randomTicks().noOcclusion().pushReaction(PushReaction.DESTROY)));

    /** Muddy boot prints he leaves to point at someone (see haunt/Framing). No item. */
    public static final DeferredBlock<com.faceless.block.FootprintsBlock> FOOTPRINTS = BLOCKS.register("footprints",
            () -> new com.faceless.block.FootprintsBlock(BlockBehaviour.Properties.of().mapColor(MapColor.DIRT).noCollission().instabreak()
                    .sound(SoundType.GRAVEL).noLootTable().randomTicks().noOcclusion().pushReaction(PushReaction.DESTROY)));

    /** Gouges he leaves in a wall when he's been turned away (see world/WardSigns). No item. */
    public static final DeferredBlock<com.faceless.block.WallDecalBlock> CLAW_MARKS = BLOCKS.register("claw_marks",
            () -> new com.faceless.block.WallDecalBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).noCollission().instabreak()
                    .sound(SoundType.WOOD).noLootTable().pushReaction(PushReaction.DESTROY)));

    /** A meat hook on a short chain: hang a body on it (see death/Carrying), and a cauldron under it fills with blood. */
    public static final DeferredBlock<com.faceless.block.MeatHookBlock> MEAT_HOOK = block("meat_hook", () -> new com.faceless.block.MeatHookBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).noCollission().strength(1.5f, 3f).sound(SoundType.CHAIN)
                    .noOcclusion().pushReaction(PushReaction.DESTROY)));

    /** A cauldron with blood in it. No item of its own (it's a cauldron). */
    public static final DeferredBlock<com.faceless.block.BloodCauldronBlock> BLOOD_CAULDRON = BLOCKS.register("blood_cauldron",
            () -> new com.faceless.block.BloodCauldronBlock(BlockBehaviour.Properties.ofLegacyCopy(net.minecraft.world.level.block.Blocks.CAULDRON)));

    /** His mark, painted with charcoal. No item: only charcoal makes it. */
    public static final DeferredBlock<com.faceless.block.MarkBlock> HIS_MARK = BLOCKS.register("his_mark", () -> new com.faceless.block.MarkBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).noCollission().instabreak().sound(SoundType.GRAVEL)
                    .pushReaction(PushReaction.DESTROY)));

    /** A missing person's poster. No item: they only appear when someone goes missing. */
    public static final DeferredBlock<com.faceless.block.MissingPosterBlock> MISSING_POSTER = BLOCKS.register("missing_poster",
            () -> new com.faceless.block.MissingPosterBlock(BlockBehaviour.Properties.of().mapColor(MapColor.SNOW)
                    .noCollission().instabreak().sound(SoundType.GRASS).pushReaction(PushReaction.DESTROY)));

    /** Blood on the ground (or a wall). No item, no outline, no colour on maps: only something you see. */
    public static final DeferredBlock<com.faceless.block.BloodBlock> BLOOD = BLOCKS.register("blood", () -> new com.faceless.block.BloodBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.NONE).noCollission().instabreak().sound(SoundType.SLIME_BLOCK)
                    .noOcclusion().noLootTable().pushReaction(PushReaction.DESTROY).replaceable().isViewBlocking((s, l, p) -> false)
                    .isSuffocating((s, l, p) -> false)));

    public static final DeferredRegister<net.minecraft.world.level.block.entity.BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(net.minecraft.core.registries.Registries.BLOCK_ENTITY_TYPE, Faceless.MODID);
    @SuppressWarnings("DataFlowIssue")
    public static final net.neoforged.neoforge.registries.DeferredHolder<net.minecraft.world.level.block.entity.BlockEntityType<?>,
            net.minecraft.world.level.block.entity.BlockEntityType<com.faceless.block.MissingPosterBlockEntity>> MISSING_POSTER_ENTITY =
            BLOCK_ENTITIES.register("missing_poster", () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder
                    .of(com.faceless.block.MissingPosterBlockEntity::new, MISSING_POSTER.get()).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final net.neoforged.neoforge.registries.DeferredHolder<net.minecraft.world.level.block.entity.BlockEntityType<?>,
            net.minecraft.world.level.block.entity.BlockEntityType<com.faceless.block.BloodBlockEntity>> BLOOD_ENTITY =
            BLOCK_ENTITIES.register("blood", () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder
                    .of(com.faceless.block.BloodBlockEntity::new, BLOOD.get()).build(null));

    private static <B extends Block> DeferredBlock<B> block(String name, Supplier<B> factory) {
        DeferredBlock<B> block = BLOCKS.register(name, factory);
        WITH_ITEMS.add(block);
        ModItems.ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties()));
        return block;
    }

    private ModBlocks() {}
}
