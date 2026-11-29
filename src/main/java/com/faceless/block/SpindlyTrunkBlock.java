package com.faceless.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The trunk of his spindly tree: pale as bleached bone, and slim (twelve sixteenths of a block across). Mined like a log. */
public class SpindlyTrunkBlock extends RotatedPillarBlock {
    public static final MapCodec<SpindlyTrunkBlock> CODEC = simpleCodec(SpindlyTrunkBlock::new);
    private static final VoxelShape Y = box(2, 0, 2, 14, 16, 14), X = box(0, 2, 2, 16, 14, 14), Z = box(2, 2, 0, 14, 14, 16);

    public SpindlyTrunkBlock(Properties properties) {
        super(properties);
    }

    @Override
    public MapCodec<? extends RotatedPillarBlock> codec() {
        return CODEC;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction.Axis axis = state.getValue(AXIS);
        return axis == Direction.Axis.X ? X : axis == Direction.Axis.Z ? Z : Y;
    }
}
