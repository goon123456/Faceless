package com.faceless.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A blood stain on the ground. It dries and fades away over about ten minutes. */
public class BloodBlock extends Block {
    public static final MapCodec<BloodBlock> CODEC = simpleCodec(BloodBlock::new);
    public static final IntegerProperty SHAPE = IntegerProperty.create("shape", 0, 5);
    public static final IntegerProperty AGE = IntegerProperty.create("age", 0, 3);
    /** Which way the stain runs: an edge faces the middle of its pool, spray faces the way it flew. */
    public static final net.minecraft.world.level.block.state.properties.DirectionProperty FACING =
            net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape OUTLINE = Block.box(0, 0, 0, 16, 0.25, 16);
    /** Each stage of drying lasts about two and a half minutes. */
    public static final int STAGE_TICKS = 3000;

    public BloodBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(SHAPE, 0).setValue(AGE, 0).setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SHAPE, AGE, FACING);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return OUTLINE;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction dir, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        return dir == Direction.DOWN && !canSurvive(state, level, pos) ? Blocks.AIR.defaultBlockState()
                : super.updateShape(state, dir, neighbor, level, pos, neighborPos);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (!level.isClientSide) level.scheduleTick(pos, this, STAGE_TICKS + level.random.nextInt(600));
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        int age = state.getValue(AGE);
        if (age >= 3) {
            level.removeBlock(pos, false);
        } else {
            level.setBlock(pos, state.setValue(AGE, age + 1), Block.UPDATE_CLIENTS);
            level.scheduleTick(pos, this, STAGE_TICKS + random.nextInt(600));
        }
    }

    /** A fresh stain (a pool, or spray) at {@code pos}, only into empty air on solid ground. */
    public static final int EDGE = 0, CORNER = 1, SPRAY = 2, SOAKED = 4;

    /**
     * {@code kind}: {@link #SOAKED} (the middle of a pool), {@link #EDGE} or {@link #CORNER} (its ragged edge, facing
     * the middle) or {@link #SPRAY} (droplets flying the way it faces).
     */
    public static boolean splash(Level level, BlockPos pos, RandomSource random, BlockState blood, int kind, Direction facing) {
        if (!level.getBlockState(pos).isAir()) return false;
        if (!level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) return false;
        int shape = kind == SPRAY || kind == SOAKED ? kind + random.nextInt(2) : kind;
        blood = blood.setValue(FACING, facing);
        return level.setBlock(pos, blood.setValue(SHAPE, shape), Block.UPDATE_ALL);
    }
}
