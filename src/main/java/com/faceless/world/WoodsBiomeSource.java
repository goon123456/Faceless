package com.faceless.world;

import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;

/**
 * The overworld's own biome source, with the Slender Woods laid over it: in patches a few hundred blocks across, what
 * would have been forest or taiga is his woods instead. It's the same kind of thing as the one it replaces (and is saved
 * as that), so a world made with it still loads without this mod: the woods already grown stay, no more appear.
 */
public class WoodsBiomeSource extends MultiNoiseBiomeSource {
    /** How much of the forest is his (the patches are where the noise is above this): about a ninth. */
    public static final double THRESHOLD = 0.72;
    /** His woods, and what they take the place of: forest and taiga become the one; snowy taiga and groves, the frozen one. */
    public record Kind(Holder<Biome> woods, TagKey<Biome> becomes) {}

    private final java.util.List<Kind> kinds;
    private final long seed;

    public WoodsBiomeSource(MultiNoiseBiomeSource original, java.util.List<Kind> kinds, long seed) {
        super(original.parameters);
        this.kinds = java.util.List.copyOf(kinds);
        this.seed = seed;
    }

    public WoodsBiomeSource(MultiNoiseBiomeSource original, Holder<Biome> woods, TagKey<Biome> becomes, long seed) {
        this(original, java.util.List.of(new Kind(woods, becomes)), seed);
    }

    @Override
    protected Stream<Holder<Biome>> collectPossibleBiomes() {
        return Stream.concat(super.collectPossibleBiomes(), kinds.stream().map(Kind::woods));
    }

    @Override
    public Holder<Biome> getNoiseBiome(int x, int y, int z, Climate.Sampler sampler) {
        Holder<Biome> there = super.getNoiseBiome(x, y, z, sampler);
        if (!inPatch(seed, x, z)) return there;
        for (Kind kind : kinds) if (there.is(kind.becomes())) return kind.woods();
        return there;
    }

    /** Is the column at these biome coordinates (blocks / 4) inside one of his patches? */
    public static boolean inPatch(long seed, int x, int z) {
        return noise(seed, x / 110.0, z / 110.0) * 0.75 + noise(seed + 7, x / 37.0, z / 37.0) * 0.25 > THRESHOLD;
    }

    /** Smooth noise, 0 to 1, the same for a seed everywhere it's asked. */
    private static double noise(long seed, double x, double z) {
        long ix = (long) Math.floor(x), iz = (long) Math.floor(z);
        double fx = x - ix, fz = z - iz;
        double sx = fx * fx * (3 - 2 * fx), sz = fz * fz * (3 - 2 * fz);
        double a = hash(seed, ix, iz), b = hash(seed, ix + 1, iz), c = hash(seed, ix, iz + 1), d = hash(seed, ix + 1, iz + 1);
        return (a + (b - a) * sx) * (1 - sz) + (c + (d - c) * sx) * sz;
    }

    private static double hash(long seed, long x, long z) {
        long v = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL);
        v ^= v >>> 30;
        v *= 0xBF58476D1CE4E5B9L;
        v ^= v >>> 27;
        v *= 0x94D049BB133111EBL;
        v ^= v >>> 31;
        return (v >>> 11) / (double) (1L << 53);
    }
}
