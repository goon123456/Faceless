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

    /** A killing they saw with their own eyes: who did it, to whom, and the day. */
    public record Saw(String player, String victim, long day) {}

    public final java.util.List<Saw> saw = new java.util.ArrayList<>();
    /** Who has hit them (not to death), and the day it last happened. */
    public final java.util.Map<String, Long> hitBy = new java.util.HashMap<>();
    /** Whether, begging for their life, they've already given you everything they had. */
    public boolean gaveAll;
    /** Who has threatened them (said they'd hurt or kill them), and the day. */
    public final java.util.Map<String, Long> threatenedBy = new java.util.HashMap<>();
    /** How many times each player has insulted them lately, and the day of the last one. */
    public final java.util.Map<String, Integer> insults = new java.util.HashMap<>();
    public final java.util.Map<String, Long> insultDay = new java.util.HashMap<>();

    /** Whose cough they've heard (or heard about), and the day; who they've given something for it, and the day (see Unwell). */
    public final java.util.Map<String, Long> coughs = new java.util.HashMap<>(), helped = new java.util.HashMap<>();

    public void witnessed(String player, String victim, long day) {
        saw.add(new Saw(player, victim, day));
        while (saw.size() > 6) saw.remove(0);
    }

    /** The last killing by {@code player} they saw, or null. */
    @Nullable
    public Saw sawKill(String player) {
        for (int i = saw.size() - 1; i >= 0; i--) if (saw.get(i).player().equals(player)) return saw.get(i);
        return null;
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
        net.minecraft.nbt.ListTag seen = new net.minecraft.nbt.ListTag();
        for (Saw w : saw) {
            CompoundTag t = new CompoundTag();
            t.putString("p", w.player());
            t.putString("v", w.victim());
            t.putLong("d", w.day());
            seen.add(t);
        }
        tag.put("saw", seen);
        CompoundTag hits = new CompoundTag();
        hitBy.forEach(hits::putLong);
        tag.put("hitBy", hits);
        tag.putBoolean("gaveAll", gaveAll);
        CompoundTag threats = new CompoundTag();
        threatenedBy.forEach(threats::putLong);
        tag.put("threatenedBy", threats);
        CompoundTag ins = new CompoundTag();
        insults.forEach(ins::putInt);
        tag.put("insults", ins);
        CompoundTag insD = new CompoundTag();
        insultDay.forEach(insD::putLong);
        tag.put("insultDay", insD);
        CompoundTag ill = new CompoundTag();
        coughs.forEach(ill::putLong);
        tag.put("coughs", ill);
        CompoundTag gave = new CompoundTag();
        helped.forEach(gave::putLong);
        tag.put("helped", gave);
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
        saw.clear();
        for (var e : tag.getList("saw", 10)) {
            CompoundTag t = (CompoundTag) e;
            saw.add(new Saw(t.getString("p"), t.getString("v"), t.getLong("d")));
        }
        hitBy.clear();
        CompoundTag hits = tag.getCompound("hitBy");
        for (String k : hits.getAllKeys()) hitBy.put(k, hits.getLong(k));
        gaveAll = tag.getBoolean("gaveAll");
        threatenedBy.clear();
        CompoundTag threats = tag.getCompound("threatenedBy");
        for (String k : threats.getAllKeys()) threatenedBy.put(k, threats.getLong(k));
        insults.clear();
        CompoundTag ins = tag.getCompound("insults");
        for (String k : ins.getAllKeys()) insults.put(k, ins.getInt(k));
        insultDay.clear();
        CompoundTag insD = tag.getCompound("insultDay");
        for (String k : insD.getAllKeys()) insultDay.put(k, insD.getLong(k));
        coughs.clear();
        CompoundTag ill = tag.getCompound("coughs");
        for (String k : ill.getAllKeys()) coughs.put(k, ill.getLong(k));
        helped.clear();
        CompoundTag gave = tag.getCompound("helped");
        for (String k : gave.getAllKeys()) helped.put(k, gave.getLong(k));
    }
}
