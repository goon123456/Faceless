package com.faceless.world;

import com.faceless.block.PuddleBlock;
import com.faceless.config.FacelessConfig;
import com.faceless.network.GroundPayload;
import com.faceless.network.Net;
import com.faceless.network.WetPayload;
import com.faceless.registry.ModSounds;
import it.unimi.dsi.fastutil.longs.Long2ByteMap;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * Standing rain water. Each dimension has one figure: how wet its ground is. It climbs while it rains (faster and
 * higher in a thunderstorm) and sinks when it stops (in a few minutes of sun; much more slowly at night or under
 * cloud), and it's saved with the world. Every column of open ground has a figure of its own (world/Ground: hollows
 * low, flat grass high, sand never); where the ground is wetter than the column needs, water stands: a puddle, then a
 * pool, and back again as it dries. So a shower leaves a few puddles in the low spots and on stone, and an hour's
 * storm leaves ponds; and they go the way they came.
 *
 * <p>Columns near players are looked at a couple every tick and put right. Water only ever goes into empty air, on
 * solid ground open to the sky. Where grass or a flower is in the way the plant is left alone: the water is only
 * remembered as lying under it (a "wet spot") and each player's own side draws it there. The thin film of wet that
 * comes before a puddle isn't put in the world at all: every player's side works it out from the same figures
 * (client/PuddleField), so it's the same for everyone.
 */
public final class Puddles {
    private Puddles() {}

    /** How wet the ground gets in steady rain, and in a thunderstorm; how fast it gets there and how fast the sun dries it (a tick). */
    public static final float RAIN_MOST = 1.0f, STORM_MOST = 1.25f;
    private static final float RISE = 1f / (20 * 240), DRY = 1f / (20 * 420);
    /** Columns looked at per player per tick, and how far out. */
    private static final int LOOKS = 2, REACH = 24;
    /** How far out a player is told about water under plants (past where water fades from sight). */
    private static final int SHOWN = 72;

    /** Water lying under plants, by dimension: where, and how deep (1 a puddle, 2 a pool). */
    private static final Map<ResourceKey<Level>, Long2ByteOpenHashMap> WET = new ConcurrentHashMap<>();
    /** What each player was last told (so it's only sent when it changes). */
    private static final Map<UUID, Integer> TOLD = new ConcurrentHashMap<>();
    private static final Map<UUID, Float> TOLD_WETNESS = new ConcurrentHashMap<>();

    // ---------------------------------------------------------------- how wet the ground is

    /** One dimension's figure, kept with the world. */
    private static final class Wetness extends SavedData {
        float now, saved;

        static final Factory<Wetness> FACTORY = new Factory<>(Wetness::new, (tag, registries) -> {
            Wetness w = new Wetness();
            w.now = w.saved = tag.getFloat("wet");
            return w;
        }, null);

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.putFloat("wet", now);
            return tag;
        }
    }

    private static Wetness of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(Wetness.FACTORY, "ambientwoods_ground");
    }

    public static float wetness(ServerLevel level) {
        return level.dimensionType().hasSkyLight() ? of(level).now : 0f;
    }

    /** For tests and the test command: the ground is this wet, now. */
    public static void setWetness(ServerLevel level, float wetness) {
        Wetness w = of(level);
        w.now = Mth.clamp(wetness, 0f, STORM_MOST);
        w.saved = w.now;
        w.setDirty();
    }

    /** One tick of weather on the ground. */
    private static void weather(ServerLevel level) {
        Wetness w = of(level);
        float before = w.now;
        if (level.isRaining()) {
            boolean storm = level.isThundering();
            float most = storm ? STORM_MOST : RAIN_MOST;
            if (w.now < most) w.now = Math.min(most, w.now + RISE * FacelessConfig.pace() * level.getRainLevel(1f) * (storm ? 1.6f : 1f));
            else if (w.now > most) w.now = Math.max(most, w.now - DRY * 0.35f); // (the storm has eased off to rain)
        } else if (w.now > 0f) {
            w.now = Math.max(0f, w.now - DRY * FacelessConfig.pace() * (level.isDay() ? 1f : 0.35f));
        }
        if (w.now != before && Math.abs(w.now - w.saved) > 0.01f) {
            w.saved = w.now;
            w.setDirty();
        }
    }

    // ---------------------------------------------------------------- the water

    public static boolean wet(ServerLevel level, BlockPos pos) {
        Long2ByteOpenHashMap map = WET.get(level.dimension());
        return map != null && map.containsKey(pos.asLong());
    }

    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !level.dimensionType().hasSkyLight()) return;
        if (FacelessConfig.puddles()) {
            weather(level);
            RandomSource r = level.getRandom();
            for (ServerPlayer player : level.players()) {
                if (player.isSpectator()) continue;
                for (int i = 0; i < LOOKS; i++) settle(level, player.getBlockX() + r.nextInt(REACH * 2 + 1) - REACH, player.getBlockZ() + r.nextInt(REACH * 2 + 1) - REACH);
            }
        } else if (of(level).now > 0f) {
            setWetness(level, 0f); // (switched off: it all dries, as the columns are come to)
        }
        wetSpots(level);
        if (level.getGameTime() % 40 == 0) {
            float now = wetness(level);
            for (ServerPlayer p : level.players()) {
                Float told = TOLD_WETNESS.get(p.getUUID());
                if (told != null && Math.abs(told - now) < 0.004f && (now > 0f || told == 0f) && (level.getGameTime() + p.getId()) % 400 != 0) continue;
                TOLD_WETNESS.put(p.getUUID(), now);
                Net.send(p, new GroundPayload(now));
            }
        }
    }

    /**
     * Puts one column right: water where the ground is wet enough for it, as deep as it should be; none where it
     * isn't any more. True if anything changed.
     */
    public static boolean settle(ServerLevel level, int x, int z) {
        BlockPos at = new BlockPos(x, Ground.top(level, x, z), z);
        if (!level.isLoaded(at)) return false;
        float needs = Ground.threshold(level, x, z);
        float over = Float.isNaN(needs) ? -9f : wetness(level) - needs;
        BlockState here = level.getBlockState(at);
        boolean puddle = here.getBlock() instanceof PuddleBlock;
        int depth = puddle ? here.getValue(PuddleBlock.DEPTH) : depth(level, at);
        if (depth > 0) {
            if (over < Ground.PUDDLE - Ground.LINGERS) {
                dry(level, at, puddle);
                return true;
            }
            int should = over >= Ground.POOL ? 2 : over < Ground.POOL - Ground.LINGERS ? 1 : depth;
            if (should == depth) return false;
            if (puddle) level.setBlock(at, here.setValue(PuddleBlock.DEPTH, should), 2);
            else WET.get(level.dimension()).put(at.asLong(), (byte) should);
            return true;
        }
        if (over < Ground.PUDDLE || !Ground.open(level, at)) return false;
        return gather(level, at, over >= Ground.POOL ? 2 : 1);
    }

    /** Water lies here now, if there's room for it: in empty air on solid ground, or (only noted) under a plant. */
    public static boolean gather(ServerLevel level, BlockPos at, int depth) {
        BlockState here = level.getBlockState(at);
        if (!level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP)) return false;
        if (here.isAir()) {
            level.setBlock(at, PuddleBlock.at(level, at).setValue(PuddleBlock.DEPTH, depth), 3);
            return true;
        }
        if (!plant(level, at, here) || wet(level, at)) return false;
        // (the plant stays exactly as it is: the water is only noted as lying under it)
        WET.computeIfAbsent(level.dimension(), k -> new Long2ByteOpenHashMap()).put(at.asLong(), (byte) depth);
        join(level, at);
        return true;
    }

    private static void dry(ServerLevel level, BlockPos at, boolean puddle) {
        if (puddle) {
            level.removeBlock(at, false);
            return;
        }
        Long2ByteOpenHashMap map = WET.get(level.dimension());
        if (map != null) map.remove(at.asLong());
        join(level, at);
    }

    /** How deep the water under a plant here is (0: none). */
    public static int depth(ServerLevel level, BlockPos at) {
        Long2ByteOpenHashMap map = WET.get(level.dimension());
        return map == null ? 0 : map.get(at.asLong());
    }

    /**
     * Is a puddle block here more than the ground is wet enough for (asked by the block itself now and then, so one
     * that the looking-round never gets back to, far from anyone, still goes)? A puddle with something over it now
     * is taken to be drying.
     */
    public static boolean spent(ServerLevel level, BlockPos pos) {
        if (Ground.top(level, pos.getX(), pos.getZ()) != pos.getY()) return !level.isRainingAt(pos);
        float needs = Ground.threshold(level, pos.getX(), pos.getZ());
        return Float.isNaN(needs) || wetness(level) - needs < Ground.PUDDLE - Ground.LINGERS;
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

    /** The water under the plants: it splashes when walked through, goes if its plant does, and everyone near is told where it is. */
    private static void wetSpots(ServerLevel level) {
        Long2ByteOpenHashMap map = WET.get(level.dimension());
        long time = level.getGameTime();
        if (map != null && !map.isEmpty()) {
            for (ServerPlayer p : level.players()) {
                if (p.isSpectator() || p.isShiftKeyDown() || time % 5 != 0 || !map.containsKey(p.blockPosition().asLong())) continue;
                if (p.getDeltaMovement().horizontalDistanceSqr() < 0.0004 && p.xo == p.getX() && p.zo == p.getZ()) continue;
                level.sendParticles(ParticleTypes.SPLASH, p.getX(), p.getY() + 0.1, p.getZ(), 10, 0.25, 0.02, 0.25, 0.3);
                level.playSound(null, p.getX(), p.getY(), p.getZ(), ModSounds.STEP_WET.get(), SoundSource.BLOCKS, 0.7f, 0.9f + level.random.nextFloat() * 0.25f);
            }
            if (time % 20 == 0) {
                List<BlockPos> lost = null;
                // (so dry that nothing anywhere could hold water: it has all gone)
                boolean dry = wetness(level) < 0.04f + Ground.PUDDLE - Ground.LINGERS;
                for (ObjectIterator<Long2ByteMap.Entry> it = map.long2ByteEntrySet().fastIterator(); it.hasNext();) {
                    long key = it.next().getLongKey();
                    int x = BlockPos.getX(key), z = BlockPos.getZ(key);
                    if (!level.hasChunk(x >> 4, z >> 4)) {
                        it.remove(); // (nobody's near: it's noted again, if it's still wet, when somebody is)
                        continue;
                    }
                    BlockPos at = BlockPos.of(key);
                    boolean stays = plant(level, at, level.getBlockState(at)) && level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP);
                    // (its plant's gone, or the ground is; or the ground has dried out from under it: in its own time, like a puddle far from anyone)
                    if (stays && !dry && (level.random.nextInt(16) != 0 || !spent(level, at))) continue;
                    it.remove();
                    if (lost == null) lost = new ArrayList<>();
                    lost.add(at);
                }
                if (lost != null) for (BlockPos at : lost) join(level, at);
            }
        }
        if (time % 20 != 0) return;
        for (ServerPlayer p : level.players()) {
            List<BlockPos> near = new ArrayList<>();
            int hash = level.dimension().hashCode();
            if (map != null) {
                for (ObjectIterator<Long2ByteMap.Entry> it = map.long2ByteEntrySet().fastIterator(); it.hasNext();) {
                    Long2ByteMap.Entry e = it.next();
                    long key = e.getLongKey();
                    if (Math.abs(BlockPos.getX(key) - p.getBlockX()) > SHOWN || Math.abs(BlockPos.getZ(key) - p.getBlockZ()) > SHOWN) continue;
                    near.add(BlockPos.of(key));
                    hash = hash * 31 + Long.hashCode(key) * 3 + e.getByteValue();
                }
            }
            Integer told = TOLD.put(p.getUUID(), hash);
            // (told when it changes; the first time whatever it is, an empty list too, since their side may still hold an old one;
            // and again every ten seconds anyway, in case one was lost as they changed worlds)
            if (told != null && told == hash && (time + p.getId()) % 200 != 0) continue;
            byte[] depths = new byte[near.size()];
            for (int i = 0; i < depths.length; i++) depths[i] = map.get(near.get(i).asLong());
            Net.send(p, new WetPayload(near, depths));
        }
    }

    /** The server has stopped: nothing of this world is carried into the next one opened. */
    public static void onStopped(net.neoforged.neoforge.event.server.ServerStoppedEvent event) {
        WET.clear();
        TOLD.clear();
        TOLD_WETNESS.clear();
    }

    /**
     * A hoe, a shovel or bone meal on ground that has a puddle lying on it: the game wants empty air over the ground
     * for those, and a puddle can't be aimed at to clear it. So the puddle (only ever a puddle: the mod's own block)
     * gets out of the way first.
     */
    public static void onUseOnGround(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock event) {
        BlockPos above = event.getPos().above();
        net.minecraft.world.item.Item held = event.getItemStack().getItem();
        boolean tool = held instanceof net.minecraft.world.item.HoeItem || held instanceof net.minecraft.world.item.ShovelItem || held instanceof net.minecraft.world.item.BoneMealItem;
        if (tool && event.getLevel().getBlockState(above).getBlock() instanceof PuddleBlock) {
            event.getLevel().removeBlock(above, false);
        }
    }

    /** Someone has gone: what they were told is forgotten (so they're told afresh when they come back). */
    public static void forget(UUID player) {
        TOLD.remove(player);
        TOLD_WETNESS.remove(player);
    }
}
