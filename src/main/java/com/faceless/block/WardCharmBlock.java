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
    /** He turned it upside down (see world/WardSigns): it does nothing until someone sets it right. */
    public static final net.minecraft.world.level.block.state.properties.BooleanProperty FLIPPED =
            net.minecraft.world.level.block.state.properties.BooleanProperty.create("flipped");

    public WardCharmBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(WEAR, 0).setValue(FLIPPED, false));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(WEAR, FLIPPED);
    }

    @Override
    protected net.minecraft.world.InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
            net.minecraft.world.entity.player.Player player, net.minecraft.world.phys.BlockHitResult hit) {
        if (!state.getValue(FLIPPED)) return net.minecraft.world.InteractionResult.PASS;
        if (!level.isClientSide) {
            level.setBlock(pos, state.setValue(FLIPPED, false), 3);
            level.playSound(null, pos, net.minecraft.sounds.SoundEvents.SCAFFOLDING_PLACE, net.minecraft.sounds.SoundSource.BLOCKS, 0.7f, 1.1f);
            player.displayClientMessage(net.minecraft.network.chat.Component.literal("You set it right again.")
                    .withStyle(net.minecraft.ChatFormatting.GRAY), true);
        }
        return net.minecraft.world.InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @javax.annotation.Nullable net.minecraft.world.entity.LivingEntity placer,
                            net.minecraft.world.item.ItemStack stack) {
        Wards.placedBy(level, pos, placer);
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
