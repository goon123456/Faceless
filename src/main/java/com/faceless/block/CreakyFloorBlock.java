package com.faceless.block;

import com.faceless.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Old floorboards. Walk on them and, every few steps, they groan. Sneaking keeps them quiet. */
public class CreakyFloorBlock extends Block {
    public CreakyFloorBlock(Properties properties) {
        super(properties);
    }

    @Override
    public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
        if (!level.isClientSide && !entity.isSteppingCarefully() && entity.getDeltaMovement().horizontalDistanceSqr() > 0.0004
                && level.random.nextInt(18) == 0) {
            level.playSound(null, pos, ModSounds.FLOOR_CREAK.get(), SoundSource.BLOCKS, 0.7f, 0.8f + level.random.nextFloat() * 0.3f);
        }
        super.stepOn(level, pos, state, entity);
    }
}
