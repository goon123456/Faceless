package com.faceless.world;

import com.faceless.Faceless;
import com.faceless.config.FacelessConfig;
import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.decoration.ItemFrame;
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
 * Someone's camp, left as it was: a small tent with a bedroll in it, a fire that's been cold a long time, a log to sit
 * on, a barrel of what they brought, and (sometimes) their camcorder lying by the fire with a tape still in it. Nobody
 * there. Only ever built into empty air, on ground that's level enough.
 */
public class CampFeature extends Feature<NoneFeatureConfiguration> {
    public static final ResourceKey<LootTable> LOOT = ResourceKey.create(Registries.LOOT_TABLE, Faceless.id("chests/camp"));

    public CampFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        if (!FacelessConfig.camps()) return false;
        WorldGenLevel level = ctx.level();
        RandomSource r = ctx.random();
        BlockPos fire = new BlockPos(ctx.origin().getX(), level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, ctx.origin().getX(), ctx.origin().getZ()),
                ctx.origin().getZ());
        Direction side = Direction.Plane.HORIZONTAL.getRandomDirection(r), along = side.getClockWise();
        // level ground under all of it (earth, not water or a treetop)
        for (int a = -2; a <= 5; a++) for (int b = -2; b <= 2; b++) {
            BlockPos p = fire.relative(side, a).relative(along, b);
            if (!level.getBlockState(p.below()).is(BlockTags.DIRT) || !level.getBlockState(p).canBeReplaced() || !level.getBlockState(p).getFluidState().isEmpty()
                    || !level.getBlockState(p.above()).isAir() || !level.getBlockState(p.above(2)).isAir()) return false;
        }
        put(level, fire, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false));
        // the tent: a ridge of wool three long, open toward the fire, with a bedroll in it
        BlockState canvas = (r.nextBoolean() ? Blocks.GRAY_WOOL : Blocks.BROWN_WOOL).defaultBlockState();
        for (int a = 3; a <= 5; a++) {
            BlockPos mid = fire.relative(side, a);
            put(level, mid.relative(along, 1), canvas);
            put(level, mid.relative(along, -1), canvas);
            put(level, mid.above(), canvas);
            if (a > 3) put(level, mid, Blocks.RED_CARPET.defaultBlockState());
        }
        put(level, fire.relative(side, 6), canvas);
        // a log to sit on, and what they brought
        BlockPos seat = fire.relative(side, -2);
        put(level, seat, Blocks.SPRUCE_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, along.getAxis()));
        put(level, seat.relative(along, 1), Blocks.SPRUCE_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, along.getAxis()));
        BlockPos barrel = fire.relative(along, 2).relative(side, 1);
        if (put(level, barrel, Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP))) {
            RandomizableContainer.setBlockEntityLootTable(level, r, barrel, LOOT);
        }
        // their camcorder, where it was dropped (two camps in three)
        BlockPos dropped = fire.relative(along, -2);
        if (r.nextInt(3) != 0 && level.getBlockState(dropped).isAir()) {
            ItemFrame frame = new ItemFrame(level.getLevel(), dropped, Direction.UP);
            frame.setInvisible(true);
            frame.setSilent(true);
            frame.setItem(SpindlyVictim.camcorder(fire), false);
            frame.setSilent(false);
            // (turned some way round, without touching the world: see SpindlyVictim.dropped)
            CompoundTag saved = new CompoundTag();
            frame.addAdditionalSaveData(saved);
            saved.putByte("ItemRotation", (byte) r.nextInt(8));
            frame.readAdditionalSaveData(saved);
            level.addFreshEntity(frame);
        }
        return true;
    }

    /** Only ever into empty air (or grass and flowers left standing: it goes beside them, not through them). */
    private static boolean put(WorldGenLevel level, BlockPos pos, BlockState state) {
        if (!level.getBlockState(pos).isAir()) return false;
        level.setBlock(pos, state, 2);
        return true;
    }
}
