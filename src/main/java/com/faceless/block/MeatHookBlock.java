package com.faceless.block;

import com.faceless.death.Carrying;
import com.mojang.serialization.MapCodec;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A meat hook on a short chain, hung from a ceiling (or a bracket on a wall). Carrying a body, use the hook and it goes
 * on it; a cauldron under it slowly fills with its blood (see death/BloodWork). Crafted from a chain and an iron ingot.
 */
public class MeatHookBlock extends Block {
    public static final MapCodec<MeatHookBlock> CODEC = simpleCodec(MeatHookBlock::new);
    /** Which way the block holding it up is: up (a ceiling), or a wall's side. */
    public static final DirectionProperty FACING = DirectionProperty.create("facing", d -> d != Direction.DOWN);

    private static final VoxelShape CEILING = Block.box(6, 4, 6, 10, 16, 11);
    private static final Map<Direction, VoxelShape> WALL = Map.of(
            Direction.NORTH, Block.box(6, 4, 0, 10, 16, 11),
            Direction.SOUTH, Block.box(6, 4, 5, 10, 16, 16),
            Direction.WEST, Block.box(0, 4, 6, 11, 16, 10),
            Direction.EAST, Block.box(5, 4, 6, 16, 16, 10));

    public MeatHookBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.UP));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction d = state.getValue(FACING);
        return d == Direction.UP ? CEILING : WALL.get(d);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        // on whatever was clicked, if it can hold it (not a floor: a hook hangs)
        Direction clicked = context.getClickedFace().getOpposite();
        if (clicked != Direction.DOWN) {
            BlockState s = defaultBlockState().setValue(FACING, clicked);
            if (s.canSurvive(level, pos)) return s;
        }
        for (Direction d : context.getNearestLookingDirections()) {
            if (d == Direction.DOWN) continue;
            BlockState s = defaultBlockState().setValue(FACING, d);
            if (s.canSurvive(level, pos)) return s;
        }
        return null;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        Direction d = state.getValue(FACING);
        BlockPos support = pos.relative(d);
        return d == Direction.UP ? Block.canSupportCenter(level, support, Direction.DOWN)
                : level.getBlockState(support).isFaceSturdy(level, support, d.getOpposite());
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level, BlockPos pos,
                                     BlockPos neighborPos) {
        if (direction == state.getValue(FACING) && !state.canSurvive(level, pos)) return Blocks.AIR.defaultBlockState();
        return super.updateShape(state, direction, neighbor, level, pos, neighborPos);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (Carrying.carried(player) == null) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        Carrying.hook((ServerPlayer) player, pos);
        return InteractionResult.CONSUME;
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        Direction d = state.getValue(FACING);
        return d == Direction.UP ? state : state.setValue(FACING, rotation.rotate(d));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        Direction d = state.getValue(FACING);
        return d == Direction.UP ? state : state.setValue(FACING, mirror.mirror(d));
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }
}
