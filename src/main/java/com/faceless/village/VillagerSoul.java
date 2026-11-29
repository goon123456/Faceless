package com.faceless.village;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.common.util.INBTSerializable;

/**
 * What a villager is, beyond their trades: the name they go by, a seed for their little habits of
 * speech, and whether they are secretly one of his. Saved with the villager.
 */
public class VillagerSoul implements INBTSerializable<CompoundTag> {
    public static final byte UNDECIDED = 0, ORDINARY = 1, HIS = 2;

    public String name = "";
    public int seed;
    public byte kind = UNDECIDED;
    /** At night: standing watch at the edge of the village, in his mask. */
    public boolean masked;
    /** Where they stand watch (worked out once). */
    @Nullable public BlockPos edge;
    /** Where they were before going out to stand watch. */
    @Nullable public BlockPos dayPos;

    public boolean decided() {
        return kind != UNDECIDED;
    }

    public boolean his() {
        return kind == HIS;
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider provider) {
        CompoundTag tag = new CompoundTag();
        tag.putString("name", name);
        tag.putInt("seed", seed);
        tag.putByte("kind", kind);
        tag.putBoolean("masked", masked);
        if (edge != null) tag.putLong("edge", edge.asLong());
        if (dayPos != null) tag.putLong("dayPos", dayPos.asLong());
        return tag;
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag) {
        name = tag.getString("name");
        seed = tag.getInt("seed");
        kind = tag.getByte("kind");
        masked = tag.getBoolean("masked");
        edge = tag.contains("edge") ? BlockPos.of(tag.getLong("edge")) : null;
        dayPos = tag.contains("dayPos") ? BlockPos.of(tag.getLong("dayPos")) : null;
    }
}
