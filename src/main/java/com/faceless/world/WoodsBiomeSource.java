package com.faceless.world;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;

/**
 * The overworld's own biome source, with the Slender Woods laid over it. The world is ruled off into big squares, and
 * each one that has a good stretch of forest somewhere in it gets one patch of his woods there, a few hundred blocks
 * across: the forest and taiga in it, and the open grass between the trees, are his woods instead (rivers, shores,
 * mountains and the rest stay what they were). Where there's only a scrap of forest there's no patch at all, so his
 * woods are never just a few trees. It's the same kind of thing as the one it replaces (and is saved as that), so a
 * world made with it still loads without this mod: the woods already grown stay, no more appear.
 */
public class WoodsBiomeSource extends MultiNoiseBiomeSource {
    /** How big the squares are, and how far out a patch reaches from its middle (less or more, and then its edge wanders): all in biome steps, four blocks each. */
    public static final int SQUARE = 272, SMALLEST = 46, BIGGEST = 66;
    /** How far in and out the edge wanders, against how far it reaches. */
    private static final double WANDER = 0.16;
    /** How much of a patch has to be his woods in the end, and how much of it forest to begin with. */
    private static final double SOLID = 0.72, FOREST = 0.4;
    /** About the height of the ground, in biome steps. */
    private static final int GROUND = 17;

    /** His woods; what they take the place of; and what else they take in, where it's inside a patch. Forest, taiga and grass become the one; snowy taiga, groves and snowy plains, the frozen one. */
    public record Kind(Holder<Biome> woods, TagKey<Biome> becomes, TagKey<Biome> takesIn) {
        boolean takes(Holder<Biome> there) {
            return there.is(becomes) || there.is(takesIn);
        }
    }

    /** ({@code whole}: which bits of it, {@link #BIT} across, are joined up to the rest; what a river or a hill cuts off isn't his.) */
    private record Patch(int x, int z, double reach, @javax.annotation.Nullable boolean[][] whole) {}

    private static final int BIT = 4;

    private final List<Kind> kinds;
    private final long seed;
    private final ConcurrentHashMap<Long, Optional<Patch>> patches = new ConcurrentHashMap<>();

    public WoodsBiomeSource(MultiNoiseBiomeSource original, List<Kind> kinds, long seed) {
        super(original.parameters);
        this.kinds = List.copyOf(kinds);
        this.seed = seed;
    }

    @Override
    protected Stream<Holder<Biome>> collectPossibleBiomes() {
        return Stream.concat(super.collectPossibleBiomes(), kinds.stream().map(Kind::woods));
    }

    @Override
    public Holder<Biome> getNoiseBiome(int x, int y, int z, Climate.Sampler sampler) {
        Holder<Biome> there = super.getNoiseBiome(x, y, z, sampler);
        for (Kind kind : kinds) if (kind.takes(there)) return inPatch(x, z, sampler) ? kind.woods() : there;
        return there;
    }

    /** Is the column at these biome coordinates (blocks / 4) inside one of his patches? */
    public boolean inPatch(int x, int z, Climate.Sampler sampler) {
        int cx = Math.floorDiv(x, SQUARE), cz = Math.floorDiv(z, SQUARE);
        long key = (long) cx << 32 ^ cz & 0xFFFFFFFFL;
        Optional<Patch> patch = patches.get(key);
        if (patch == null) {
            patch = Optional.ofNullable(choose(cx, cz, sampler));
            patches.put(key, patch); // (two at once would work out the same one)
        }
        return patch.isPresent() && inside(patch.get(), x, z);
    }

    private boolean inside(Patch p, int x, int z) {
        double dx = x - p.x, dz = z - p.z, d2 = dx * dx + dz * dz;
        double least = p.reach * (1 - WANDER), most = p.reach * (1 + WANDER);
        if (d2 >= most * most) return false;
        if (d2 > least * least) {
            double edge = p.reach * (1 + WANDER * (noise(seed + 7, x / 14.0, z / 14.0) * 2 - 1));
            if (d2 >= edge * edge) return false;
        }
        if (p.whole == null) return true;
        int half = p.whole.length / 2, i = Math.floorDiv(x - p.x, BIT) + half, j = Math.floorDiv(z - p.z, BIT) + half;
        return i >= 0 && j >= 0 && i < p.whole.length && j < p.whole.length && p.whole[i][j];
    }

    /** Where in this square his woods are, if there's anywhere good enough: the most wooded of a few places in it. */
    @javax.annotation.Nullable
    private Patch choose(int cx, int cz, Climate.Sampler sampler) {
        double reach = SMALLEST + (BIGGEST - SMALLEST) * hash(seed + 31, cx, cz);
        int room = (int) Math.ceil(reach * (1 + WANDER)) + 2;
        Patch best = null;
        double most = 0;
        for (int i = 0; i < 16; i++) {
            int x = cx * SQUARE + room + (int) (hash(seed + 101 + i, cx, cz) * (SQUARE - 2 * room));
            int z = cz * SQUARE + room + (int) (hash(seed + 211 + i, cx, cz) * (SQUARE - 2 * room));
            Patch p = new Patch(x, z, reach, null);
            double score = score(p, sampler);
            if (score > most) {
                most = score;
                best = p;
            }
        }
        return best == null ? null : new Patch(best.x, best.z, reach, whole(best, sampler));
    }

    /** The biggest piece of it that's all joined up (and a bit's width round it, so its edges follow the forest's own). */
    private boolean[][] whole(Patch p, Climate.Sampler sampler) {
        int half = (int) Math.ceil(p.reach * (1 + WANDER) / BIT) + 1, n = half * 2 + 1;
        int[][] piece = new int[n][n]; // 0: not his; -1: his, not looked at yet; else which piece
        for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) {
            int x = p.x + (i - half) * BIT + BIT / 2, z = p.z + (j - half) * BIT + BIT / 2;
            if (!inside(p, x, z)) continue;
            Holder<Biome> there = super.getNoiseBiome(x, GROUND, z, sampler);
            for (Kind kind : kinds) if (kind.takes(there)) piece[i][j] = -1;
        }
        int pieces = 0, biggest = 0, size = 0;
        java.util.ArrayDeque<int[]> todo = new java.util.ArrayDeque<>();
        for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) {
            if (piece[i][j] != -1) continue;
            int which = ++pieces, count = 0;
            piece[i][j] = which;
            todo.add(new int[]{i, j});
            while (!todo.isEmpty()) {
                int[] c = todo.poll();
                count++;
                for (int d = 0; d < 4; d++) {
                    int a = c[0] + (d == 0 ? 1 : d == 1 ? -1 : 0), b = c[1] + (d == 2 ? 1 : d == 3 ? -1 : 0);
                    if (a < 0 || b < 0 || a >= n || b >= n || piece[a][b] != -1) continue;
                    piece[a][b] = which;
                    todo.add(new int[]{a, b});
                }
            }
            if (count > size) {
                size = count;
                biggest = which;
            }
        }
        boolean[][] whole = new boolean[n][n];
        for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) {
            for (int a = Math.max(0, i - 1); a <= Math.min(n - 1, i + 1) && !whole[i][j]; a++) {
                for (int b = Math.max(0, j - 1); b <= Math.min(n - 1, j + 1); b++) whole[i][j] |= biggest > 0 && piece[a][b] == biggest;
            }
        }
        return whole;
    }

    /** How good a place this would be (0: no good), going by what's there, at forty-odd spots spread evenly over it. */
    private double score(Patch p, Climate.Sampler sampler) {
        int all = 0, forest = 0, taken = 0;
        double step = p.reach / 3.5;
        for (int a = -3; a <= 3; a++) for (int b = -3; b <= 3; b++) {
            if (a * a + b * b > 11) continue;
            all++;
            Holder<Biome> there = super.getNoiseBiome(p.x + (int) (a * step), GROUND, p.z + (int) (b * step), sampler);
            for (Kind kind : kinds) {
                if (there.is(kind.becomes())) forest++;
                if (kind.takes(there)) {
                    taken++;
                    break;
                }
            }
        }
        double wooded = (double) forest / all, solid = (double) taken / all;
        return solid < SOLID || wooded < FOREST ? 0 : wooded + solid;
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
