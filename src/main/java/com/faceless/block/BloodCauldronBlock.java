package com.faceless.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.LayeredCauldronBlock;

/**
 * A cauldron with blood in it (one to three levels, like water). Filled by a body bleeding on a hook above it, or
 * from a bottle or a bucket of blood; emptied the same way. Rain doesn't fill it. See death/BloodWork.
 */
public class BloodCauldronBlock extends LayeredCauldronBlock {
    public static final MapCodec<BloodCauldronBlock> BLOOD_CODEC = simpleCodec(BloodCauldronBlock::new);

    public BloodCauldronBlock(Properties properties) {
        super(Biome.Precipitation.NONE, com.faceless.death.BloodWork.CAULDRON, properties);
    }

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public MapCodec<LayeredCauldronBlock> codec() {
        return (MapCodec) BLOOD_CODEC;
    }
}
