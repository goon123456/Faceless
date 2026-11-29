package com.faceless.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.pathfinder.PathComputationType;

/**
 * A branch (or a thin twig) of his spindly tree: pale wood that joins up with the trunk, and with other branches and
 * twigs, on any side, so a branch can wander out and up like a crooked finger. Breaking one drops sticks.
 */
public class SpindlyBranchBlock extends PipeBlock {
    public static final MapCodec<SpindlyBranchBlock> BRANCH_CODEC = simpleCodec(p -> new SpindlyBranchBlock(0.125f, p));
    public static final MapCodec<SpindlyBranchBlock> TWIG_CODEC = simpleCodec(p -> new SpindlyBranchBlock(0.0625f, p));

    private final float apothem;

    public SpindlyBranchBlock(float apothem, Properties properties) {
        super(apothem, properties);
        this.apothem = apothem;
        registerDefaultState(stateDefinition.any().setValue(NORTH, false).setValue(EAST, false).setValue(SOUTH, false).setValue(WEST, false)
                .setValue(UP, false).setValue(DOWN, false));
    }

    @Override
    protected MapCodec<? extends PipeBlock> codec() {
        return apothem > 0.1f ? BRANCH_CODEC : TWIG_CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(NORTH, EAST, SOUTH, WEST, UP, DOWN);
    }

    /** What a branch joins: the spindly trunk, and other branches and twigs. */
    public static boolean joins(BlockState state) {
        return state.getBlock() instanceof SpindlyBranchBlock || state.getBlock() instanceof SpindlyTrunkBlock;
    }

    /** {@code state} joined up with whatever's around {@code pos}. */
    public BlockState joined(BlockGetter level, BlockPos pos, BlockState state) {
        for (Direction d : Direction.values()) {
            state = state.setValue(PROPERTY_BY_DIRECTION.get(d), joins(level.getBlockState(pos.relative(d))));
        }
        return state;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return joined(context.getLevel(), context.getClickedPos(), defaultBlockState());
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        return state.setValue(PROPERTY_BY_DIRECTION.get(direction), joins(neighbor));
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }
}
