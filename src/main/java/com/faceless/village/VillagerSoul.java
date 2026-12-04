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

    /**
     * What they remember people saying (typed to them, or passed on by another villager): who it was about, what they
     * said, who told them ("" if they heard it themselves), and the day. A few at most, the oldest forgotten.
     */
    public record Memory(String player, String said, String from, long day) {}

    public final java.util.List<Memory> memories = new java.util.ArrayList<>();
    public static final int MEMORIES = 12, PER_PLAYER = 4;

    /** Remember (or hear about) something {@code player} said; returns false if they already knew it. */
    public boolean remember(String player, String said, String from, long day) {
        for (Memory m : memories) if (m.player().equals(player) && m.said().equals(said)) return false;
        memories.add(new Memory(player, said, from, day));
        long about = memories.stream().filter(m -> m.player().equals(player)).count();
        if (about > PER_PLAYER) {
            for (int i = 0; i < memories.size(); i++) {
                if (memories.get(i).player().equals(player)) {
                    memories.remove(i);
                    break;
                }
            }
        }
        while (memories.size() > MEMORIES) memories.remove(0);
        return true;
    }

    public java.util.List<Memory> about(String player) {
        return memories.stream().filter(m -> m.player().equals(player)).toList();
    }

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
        net.minecraft.nbt.ListTag mem = new net.minecraft.nbt.ListTag();
        for (Memory m : memories) {
            CompoundTag t = new CompoundTag();
            t.putString("p", m.player());
            t.putString("s", m.said());
            t.putString("f", m.from());
            t.putLong("d", m.day());
            mem.add(t);
        }
        tag.put("memories", mem);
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
        memories.clear();
        for (var e : tag.getList("memories", 10)) {
            CompoundTag t = (CompoundTag) e;
            memories.add(new Memory(t.getString("p"), t.getString("s"), t.getString("f"), t.getLong("d")));
        }
    }
}
