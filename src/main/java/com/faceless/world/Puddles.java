package com.faceless.world;

import com.faceless.block.PuddleBlock;
import com.faceless.config.FacelessConfig;
import com.faceless.network.Net;
import com.faceless.network.WetPayload;
import com.faceless.registry.ModSounds;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.state.BlockState;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * Puddles gather when it rains a lot. Once it's been raining for a minute, water starts to stand on open ground near
 * people: in the low spots, more of them the longer it rains and faster in a thunderstorm. They go on their own once
 * it's dry (see PuddleBlock). Only ever into empty air, on solid ground, where the rain actually falls.
 *
 * <p>Where grass or a flower is in the way the plant is left alone: the water is only remembered as lying under it (a
 * "wet spot"), and each player's own side draws it there (client/WetGround). Those splash and dry just the same. They
 * aren't saved: after a restart the ground under the plants is dry until it rains again.
 */
public final class Puddles {
    private Puddles() {}

    /** How long it has to have been raining before any gather (ticks). */
    public static final int AFTER = 20 * 60;
    private static final Map<ResourceKey<Level>, Integer> RAINED = new ConcurrentHashMap<>();

    /** Water lying under plants, by dimension. */
    private static final Map<ResourceKey<Level>, LongOpenHashSet> WET = new ConcurrentHashMap<>();
    /** What each player was last told (so it's only sent when it changes). */
    private static final Map<UUID, Integer> TOLD = new ConcurrentHashMap<>();
    private static final int SHOWN = 48;

    public static boolean wet(ServerLevel level, BlockPos pos) {
        LongOpenHashSet set = WET.get(level.dimension());
        return set != null && set.contains(pos.asLong());
    }

    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        wetSpots(level);
        if (!FacelessConfig.puddles()) return;
        if (!level.isRaining()) {
            RAINED.remove(level.dimension());
            return;
        }
        int rained = RAINED.merge(level.dimension(), 1, Integer::sum);
        if (rained < AFTER || rained % 10 != 0) return;
        RandomSource r = level.getRandom();
        int tries = level.isThundering() ? 12 : 6;
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator()) continue;
            for (int i = 0; i < tries; i++) rain(level, player.getBlockX() + r.nextInt(49) - 24, player.getBlockZ() + r.nextInt(49) - 24, r);
        }
    }

    /** No new pool starts within this many blocks of water that's already lying. */
    private static final int APART = 9;
    /** A pool stops spreading once this much of the ground around a spot (11 by 11) is under water. */
    private static final int FULL = 22;

    /**
     * Rain on one column. Where there's already water next to it, the pool may spread to here (readily if it fills a
     * gap, less so if it would be a finger sticking out); where there's none for a good way, a new pool may start.
     * So a long rain makes a few big uneven pools rather than a puddle on every block.
     */
    public static boolean rain(ServerLevel level, int x, int z, RandomSource r) {
        BlockPos at = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
        if (!level.isLoaded(at) || PuddleBlock.water(level, at)) return false;
        int beside = Integer.bitCount(PuddleBlock.mask(level, at));
        if (beside > 0) {
            if (beside == 1 && r.nextInt(3) != 0) return false;
            if (count(level, at, 5) >= FULL) return false;
        } else if (r.nextInt(4) != 0 || count(level, at, APART) > 0) {
            return false;
        }
        return gather(level, x, z, r);
    }

    /** How many blocks within {@code reach} (on this level or one up or down) have water lying on them. */
    private static int count(ServerLevel level, BlockPos at, int reach) {
        int n = 0;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                for (int dy = -1; dy <= 1; dy++) {
                    if (PuddleBlock.water(level, p.set(at.getX() + dx, at.getY() + dy, at.getZ() + dz))) {
                        n++;
                        break;
                    }
                }
            }
        }
        return n;
    }

    /** Water stands at this column, if it would: open to the rain, on solid ground, in a dip (nothing next to it lower). */
    public static boolean gather(ServerLevel level, int x, int z, RandomSource r) {
        BlockPos at = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
        if (!level.isLoaded(at) || !level.isRainingAt(at)) return false;
        BlockState here = level.getBlockState(at);
        boolean plant = plant(level, at, here);
        if (!here.isAir() && !plant) return false;
        if (plant && wet(level, at)) return false;
        if (!level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP)) return false;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos side = at.relative(d);
            // (it would run off that way)
            if (level.getBlockState(side.below()).isAir() || !level.getFluidState(side.below()).isEmpty()) return false;
        }
        if (plant) {
            // (the plant stays exactly as it is: the water is only noted as lying under it)
            WET.computeIfAbsent(level.dimension(), k -> new LongOpenHashSet()).add(at.asLong());
            join(level, at);
            return true;
        }
        level.setBlock(at, PuddleBlock.at(level, at), 3);
        return true;
    }

    /** Water under a plant came or went here: the puddles beside it join up with it, or draw back. */
    private static void join(ServerLevel level, BlockPos at) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos side = at.relative(d);
            BlockState there = level.getBlockState(side);
            if (!(there.getBlock() instanceof PuddleBlock)) continue;
            int mask = PuddleBlock.mask(level, side);
            if (there.getValue(PuddleBlock.MASK) != mask) level.setBlock(side, there.setValue(PuddleBlock.MASK, mask), 2);
        }
    }

    /** Grass, a flower, a fern: something growing that water can lie under (nothing you could stand on, nothing in water). */
    private static boolean plant(ServerLevel level, BlockPos at, BlockState state) {
        return state.getBlock() instanceof BushBlock && state.getFluidState().isEmpty() && state.getCollisionShape(level, at).isEmpty();
    }

    /** The water under the plants: it dries like any puddle, splashes when walked through, and everyone near is told where it is. */
    private static void wetSpots(ServerLevel level) {
        LongOpenHashSet set = WET.get(level.dimension());
        long time = level.getGameTime();
        if (set != null && !set.isEmpty()) {
            for (ServerPlayer p : level.players()) {
                if (p.isSpectator() || p.isShiftKeyDown() || time % 5 != 0 || !set.contains(p.blockPosition().asLong())) continue;
                if (p.getDeltaMovement().horizontalDistanceSqr() < 0.0004 && p.xo == p.getX() && p.zo == p.getZ()) continue;
                level.sendParticles(ParticleTypes.SPLASH, p.getX(), p.getY() + 0.1, p.getZ(), 10, 0.25, 0.02, 0.25, 0.3);
                level.playSound(null, p.getX(), p.getY(), p.getZ(), ModSounds.STEP_WET.get(), SoundSource.BLOCKS, 0.7f, 0.9f + level.random.nextFloat() * 0.25f);
            }
            if (time % 20 == 0) {
                RandomSource r = level.getRandom();
                for (LongIterator it = set.iterator(); it.hasNext();) {
                    BlockPos at = BlockPos.of(it.nextLong());
                    if (!level.isLoaded(at)) continue;
                    if (!plant(level, at, level.getBlockState(at)) || !level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP)) {
                        it.remove(); // (the plant's gone, or the ground is)
                        join(level, at);
                    } else if (PuddleBlock.mask(level, at) != 15 && dries(level, at, r)) {
                        it.remove();
                        join(level, at);
                    }
                }
            }
        }
        if (time % 20 != 0) return;
        for (ServerPlayer p : level.players()) {
            List<BlockPos> near = new ArrayList<>();
            if (set != null) {
                for (LongIterator it = set.iterator(); it.hasNext();) {
                    BlockPos at = BlockPos.of(it.nextLong());
                    if (Math.abs(at.getX() - p.getBlockX()) <= SHOWN && Math.abs(at.getZ() - p.getBlockZ()) <= SHOWN) near.add(at);
                }
            }
            int hash = near.hashCode() * 31 + level.dimension().hashCode();
            Integer told = TOLD.put(p.getUUID(), hash);
            if (told == null ? !near.isEmpty() : told != hash) Net.send(p, new WetPayload(near));
        }
    }

    /**
     * One second's chance of a wet spot drying: the same pace as a puddle block (which the game looks at about once
     * every 68 seconds): a few minutes in the sun, half an hour in shade or at night, never while it rains on it.
     */
    private static boolean dries(ServerLevel level, BlockPos at, RandomSource r) {
        if (level.isRainingAt(at.above()) || level.isRainingAt(at)) return false;
        boolean sun = level.isDay() && !level.isRaining() && level.canSeeSky(at.above());
        return r.nextInt(68 * (sun ? 3 : 24)) == 0;
    }

    /** For tests: the water under a plant here, given {@code seconds} of drying weather. */
    public static boolean driesWithin(ServerLevel level, BlockPos at, int seconds) {
        LongOpenHashSet set = WET.get(level.dimension());
        for (int i = 0; i < seconds && set != null && set.contains(at.asLong()); i++) {
            if (dries(level, at, level.getRandom())) {
                set.remove(at.asLong());
                join(level, at);
            }
        }
        return !wet(level, at);
    }
}
