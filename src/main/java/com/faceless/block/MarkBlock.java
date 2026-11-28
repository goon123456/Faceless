package com.faceless.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/** His mark, in charcoal, on a tree or a wall. Comes in several designs (see {@link MarkDesign}). */
public class MarkBlock extends WallDecalBlock {
    public static final MapCodec<MarkBlock> CODEC = simpleCodec(MarkBlock::new);
    public static final EnumProperty<MarkDesign> DESIGN = EnumProperty.create("design", MarkDesign.class);

    public MarkBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(DESIGN, MarkDesign.CIRCLE));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(DESIGN);
    }

    public static BlockState of(Block block, Direction facing, MarkDesign design) {
        return block.defaultBlockState().setValue(FACING, facing).setValue(DESIGN, design);
    }
}
