package com.faceless.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Where rain water lies. Every column of open ground has a figure: how wet the ground has to be before water stands
 * on it. It comes from the lie of the land round it (a hollow fills first, a spot at the foot of a wall soon after,
 * flat ground later, a spot beside a drop never), from what the ground is made of (stone, clay, planks and worn paths
 * hold water; grass and earth soak a good deal of it up; sand and gravel soak up all of it) and from a slow unevenness
 * too fine for blocks to show. The wetter the ground gets (world/Puddles keeps that figure, one for each dimension),
 * the more columns are over theirs: first a film of wet, then a puddle, then a pool; and as it dries they go back the
 * way they came, the deepest last.
 *
 * <p>Nothing is remembered and nothing is random: the same ground gives the same figure to the server and to every
 * player, so the wet film (which only each player's own side draws: client/PuddleField) lies in the same places for
 * everyone, and joins up with the puddles the server puts down.
 */
public final class Ground {
    private Ground() {}

    public static final int NEVER = 0, SOAKS = 1, HOLDS = 2;
    /** How far over its figure a column is before it's a puddle, then a pool; and how far a puddle falls back before it's gone (it lingers). */
    public static final float PUDDLE = 0.12f, POOL = 0.30f, LINGERS = 0.05f;
    /** How far a column looks for a rim or a drop (blocks). */
    private static final int LOOK = 6;
    // the four straight ways first (north, east, south, west), then the diagonals (NE, SE, SW, NW): each one's opposite is two on
    private static final int[] DX = {0, 1, 0, -1, 1, 1, -1, -1}, DZ = {-1, 0, 1, 0, -1, 1, 1, -1};
    /** What a rim is worth by how far off it is, and what a drop costs. */
    private static final float[] RIM = {0f, 1.00f, 0.85f, 0.70f, 0.55f, 0.42f, 0.30f}, DROP = {0f, 1.00f, 1.00f, 0.60f, 0.35f, 0.20f, 0.10f};
    // on flat ground the figure is base + spread * unevenness (-0.5..0.5); in a full hollow it's low whatever the ground
    private static final float[] FLAT_BASE = {9f, 1.62f, 1.25f}, FLAT_SPREAD = {0f, 2.9f, 2.6f}, HOLLOW_BASE = {9f, 0.30f, 0.10f};

    /** What the ground is like for holding water. */
    public static int material(BlockState ground) {
        if (ground.is(Blocks.MUD) || ground.is(Blocks.PACKED_MUD) || ground.is(Blocks.CLAY) || ground.is(Blocks.DIRT_PATH)) return HOLDS;
        if (ground.is(BlockTags.SAND) || ground.is(Blocks.GRAVEL) || ground.is(Blocks.SUSPICIOUS_GRAVEL) || ground.is(Blocks.SUSPICIOUS_SAND)
                || ground.is(BlockTags.SNOW) || ground.is(Blocks.POWDER_SNOW) || ground.is(BlockTags.ICE) || ground.is(BlockTags.LEAVES)
                || ground.is(BlockTags.WOOL) || ground.is(Blocks.SPONGE) || ground.is(Blocks.WET_SPONGE) || ground.is(Blocks.SOUL_SAND)
                || ground.is(Blocks.SOUL_SOIL) || ground.is(Blocks.MAGMA_BLOCK) || ground.is(Blocks.HAY_BLOCK) || !ground.getFluidState().isEmpty()) {
            return NEVER;
        }
        return ground.is(BlockTags.DIRT) ? SOAKS : HOLDS;
    }

    /** Where water would lie in this column: the space just over the highest thing that would stop a raindrop. */
    public static int top(Level level, int x, int z) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
    }

    /** Is this a spot the rain gets to (open sky straight above, and a place where what falls is rain)? Whether it's raining now or not. */
    public static boolean open(Level level, BlockPos at) {
        return level.canSeeSky(at) && top(level, at.getX(), at.getZ()) <= at.getY()
                && level.getBiome(at).value().getPrecipitationAt(at) == Biome.Precipitation.RAIN;
    }

    /**
     * How wet the ground has to be (0.04 .. 2.5) before water stands on the column at x, z; NaN if it never will
     * (nothing to stand on, ground that soaks it all up, or a drop right beside it for it to run off down).
     */
    public static float threshold(Level level, int x, int z) {
        int top = top(level, x, z);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, top - 1, z);
        if (!level.isLoaded(pos)) return Float.NaN;
        BlockState ground = level.getBlockState(pos);
        int material = material(ground);
        if (material == NEVER) return Float.NaN;
        // (a worn path is a shade lower than a block and still holds water; anything else needs a whole top to lie on)
        if (!ground.is(Blocks.DIRT_PATH) && !ground.isFaceSturdy(level, pos, Direction.UP)) return Float.NaN;

        float r0 = 0, r1 = 0, r2 = 0, r3 = 0, r4 = 0, r5 = 0, r6 = 0, r7 = 0, drop = 0f;
        for (int k = 0; k < 8; k++) {
            float rim = 0f;
            for (int i = 1; i <= LOOK; i++) {
                int d = top(level, x + DX[k] * i, z + DZ[k] * i) - top;
                if (d >= 1) {
                    rim = RIM[i];
                    break;
                }
                if (d <= -1) {
                    if (i == 1 && k < 4) return Float.NaN; // (it would run off that way)
                    drop += DROP[i];
                    break;
                }
            }
            switch (k) {
                case 0 -> r0 = rim;
                case 1 -> r1 = rim;
                case 2 -> r2 = rim;
                case 3 -> r3 = rim;
                case 4 -> r4 = rim;
                case 5 -> r5 = rim;
                case 6 -> r6 = rim;
                default -> r7 = rim;
            }
        }
        // hemmed in: higher ground on BOTH sides, each way across (a pit counts four times, a trench once, the foot
        // of a single step not at all: or every terrace on a hillside would wear a ring of water)
        float hemmed = (Math.min(r0, r2) + Math.min(r1, r3) + Math.min(r4, r6) + Math.min(r5, r7)) * 0.25f;
        hemmed = hemmed * hemmed * (3f - 2f * hemmed);
        float foot = (r0 + r1 + r2 + r3 + r4 + r5 + r6 + r7) * 0.125f; // (but water does find the foot of a wall a little sooner)
        float uneven = noise(x, z);
        float flat = FLAT_BASE[material] + FLAT_SPREAD[material] * uneven;
        float hollow = HOLLOW_BASE[material] + 0.30f * uneven;
        float t = flat + (hollow - flat) * hemmed + 0.30f * Math.min(drop, 2.5f) - 0.12f * foot;
        return Math.max(0.04f, Math.min(2.5f, t));
    }

    // ---------------------------------------------------------------- the lie of the ground too fine for blocks to show

    private static int hash(int x, int z, int salt) {
        int h = (x * 0x27D4EB2D) ^ (z * 0x165667B1) ^ (salt * 0x9E3779B9);
        h ^= h >>> 15;
        h *= 0x85EBCA6B;
        h ^= h >>> 13;
        h *= 0xC2B2AE35;
        h ^= h >>> 16;
        return h;
    }

    private static float lattice(int x, int z, int salt) {
        return (hash(x, z, salt) >>> 8) * (1f / 16777216f) - 0.5f;
    }

    private static float value(float x, float z, int salt) {
        int x0 = (int) Math.floor(x), z0 = (int) Math.floor(z);
        float fx = x - x0, fz = z - z0;
        fx = fx * fx * (3f - 2f * fx);
        fz = fz * fz * (3f - 2f * fz);
        float a = lattice(x0, z0, salt), b = lattice(x0 + 1, z0, salt), c = lattice(x0, z0 + 1, salt), d = lattice(x0 + 1, z0 + 1, salt);
        float north = a + (b - a) * fx, south = c + (d - c) * fx;
        return north + (south - north) * fz;
    }

    /** About -0.5 (a dip) to 0.5 (a rise): broad swells eleven blocks or so across, smaller ones on them, the same for everyone, everywhere. */
    public static float noise(int x, int z) {
        return 0.60f * value(x / 11f, z / 11f, 1) + 0.32f * value(x / 4.3f, z / 4.3f, 2) + 0.08f * lattice(x, z, 3);
    }
}
