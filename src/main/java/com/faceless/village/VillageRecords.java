package com.faceless.village;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * What the villages remember: who went missing (he took them), and which of his villagers were
 * found out and killed, and by whom. Kept with the world, so the villagers can keep talking about it.
 */
public final class VillageRecords extends SavedData {
    private static final int MAX = 64;

    /** Someone he took: their name and job, where they lived, and when. */
    public record Missing(String name, String job, BlockPos at, long when) {}

    /** One of his, killed: their name, who did it, where, and when. */
    public record Freed(String name, UUID by, String byName, BlockPos at, long when) {}

    private final List<Missing> missing = new ArrayList<>();
    private final List<Freed> freed = new ArrayList<>();

    public static VillageRecords get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(VillageRecords::new, VillageRecords::load, null), "faceless_villages");
    }

    private static VillageRecords load(CompoundTag tag, HolderLookup.Provider provider) {
        VillageRecords r = new VillageRecords();
        for (Tag t : tag.getList("missing", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            r.missing.add(new Missing(c.getString("name"), c.getString("job"), BlockPos.of(c.getLong("at")), c.getLong("when")));
        }
        for (Tag t : tag.getList("freed", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            r.freed.add(new Freed(c.getString("name"), c.getUUID("by"), c.getString("byName"), BlockPos.of(c.getLong("at")), c.getLong("when")));
        }
        return r;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        ListTag m = new ListTag();
        for (Missing x : missing) {
            CompoundTag c = new CompoundTag();
            c.putString("name", x.name());
            c.putString("job", x.job());
            c.putLong("at", x.at().asLong());
            c.putLong("when", x.when());
            m.add(c);
        }
        tag.put("missing", m);
        ListTag f = new ListTag();
        for (Freed x : freed) {
            CompoundTag c = new CompoundTag();
            c.putString("name", x.name());
            c.putUUID("by", x.by());
            c.putString("byName", x.byName());
            c.putLong("at", x.at().asLong());
            c.putLong("when", x.when());
            f.add(c);
        }
        tag.put("freed", f);
        return tag;
    }

    public void addMissing(Missing m) {
        missing.add(m);
        while (missing.size() > MAX) missing.remove(0);
        setDirty();
    }

    public void addFreed(Freed f) {
        freed.add(f);
        while (freed.size() > MAX) freed.remove(0);
        setDirty();
    }

    /** The most recent person taken from near {@code pos} (within {@code range} blocks), or null. */
    @Nullable
    public Missing missingNear(BlockPos pos, int range) {
        for (int i = missing.size() - 1; i >= 0; i--) {
            if (missing.get(i).at().distSqr(pos) <= (long) range * range) return missing.get(i);
        }
        return null;
    }

    /** How many have gone missing near {@code pos}. */
    public int missingCountNear(BlockPos pos, int range) {
        int n = 0;
        for (Missing m : missing) if (m.at().distSqr(pos) <= (long) range * range) n++;
        return n;
    }

    /** The most recent of his villagers killed near {@code pos}, or null. */
    @Nullable
    public Freed freedNear(BlockPos pos, int range) {
        for (int i = freed.size() - 1; i >= 0; i--) {
            if (freed.get(i).at().distSqr(pos) <= (long) range * range) return freed.get(i);
        }
        return null;
    }
}
