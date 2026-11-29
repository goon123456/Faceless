package com.faceless.world;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Where his spindly trees stand (their feet), kept with the world: the ones grown for him, and the ones found out in
 * the woods (each remembered the first time its body is there in a loaded world). Somewhere he can lead you.
 */
public final class SpindlyTrees extends SavedData {
    private static final int MAX = 512;
    private final List<BlockPos> trees = new ArrayList<>();

    public static SpindlyTrees get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(SpindlyTrees::new, SpindlyTrees::load, null), "faceless_spindly_trees");
    }

    private static SpindlyTrees load(CompoundTag tag, HolderLookup.Provider provider) {
        SpindlyTrees t = new SpindlyTrees();
        for (long l : tag.getLongArray("trees")) t.trees.add(BlockPos.of(l));
        return t;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        long[] l = new long[trees.size()];
        for (int i = 0; i < l.length; i++) l[i] = trees.get(i).asLong();
        tag.put("trees", new LongArrayTag(l));
        return tag;
    }

    /** Remembers a tree standing at {@code base} (in the overworld). */
    public static void remember(ServerLevel level, BlockPos base) {
        if (level != level.getServer().overworld()) return;
        SpindlyTrees t = get(level);
        for (BlockPos b : t.trees) if (b.distManhattan(base) < 4) return;
        if (t.trees.size() >= MAX) t.trees.remove(0);
        t.trees.add(base.immutable());
        t.setDirty();
    }

    /** Forgets the tree at {@code base} (it's been cut down). */
    public static void forget(ServerLevel level, BlockPos base) {
        SpindlyTrees t = get(level);
        if (t.trees.removeIf(b -> b.distManhattan(base) < 4)) t.setDirty();
    }

    /** The nearest tree to {@code from} within {@code range} blocks (across the ground), or null. */
    @Nullable
    public static BlockPos nearest(ServerLevel level, BlockPos from, double range) {
        BlockPos best = null;
        double bestD = range * range;
        for (BlockPos b : get(level).trees) {
            double dx = b.getX() - from.getX(), dz = b.getZ() - from.getZ(), d = dx * dx + dz * dz;
            if (d < bestD) {
                bestD = d;
                best = b;
            }
        }
        return best;
    }

    public static List<BlockPos> all(ServerLevel level) {
        return Collections.unmodifiableList(get(level).trees);
    }
}
