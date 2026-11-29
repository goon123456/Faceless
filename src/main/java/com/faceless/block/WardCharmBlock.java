package com.faceless.block;

import com.faceless.world.Wards;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * A charm of sticks, string and a feather, hung on a wall: it keeps him out of the room it's in (see Wards). Each time
 * it turns him away it frays a little; the third time, or the first time he comes to kill, it comes apart.
 */
public class WardCharmBlock extends WallDecalBlock {
    public static final MapCodec<WardCharmBlock> CODEC = simpleCodec(WardCharmBlock::new);
    public static final IntegerProperty WEAR = IntegerProperty.create("wear", 0, 2);

    public WardCharmBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(WEAR, 0));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(WEAR);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        if (!oldState.is(this)) Wards.placed(level, pos);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!newState.is(this)) Wards.removed(level, pos);
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
