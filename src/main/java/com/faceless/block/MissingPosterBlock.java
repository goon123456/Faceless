package com.faceless.block;

import com.mojang.serialization.MapCodec;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** A "MISSING" poster nailed to a tree or a wall. The name on it is kept in its block entity. */
public class MissingPosterBlock extends WallDecalBlock implements EntityBlock {
    public static final MapCodec<MissingPosterBlock> CODEC = simpleCodec(MissingPosterBlock::new);

    public MissingPosterBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return CODEC;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new MissingPosterBlockEntity(pos, state);
    }
}
