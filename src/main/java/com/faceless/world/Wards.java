package com.faceless.world;

import com.faceless.block.IncenseBurnerBlock;
import com.faceless.block.WardCharmBlock;
import com.faceless.registry.ModBlocks;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

/**
 * What people put round their homes to keep him off: incense smouldering in a burner, salt poured on the ground, a
 * charm of sticks and feathers on the wall. Near one he doesn't stand, his scares mostly don't come, his villagers
 * won't step, and he can't lay hands on you. None of it lasts: each time one turns him away it's a little more used
 * up (the incense burns down anyway, rain washes salt off), and then he's back. Wind chimes keep nothing out; they
 * ring when he's near. Where they all are is kept with the world.
 */
public final class Wards extends SavedData {
    /** How far each reaches (blocks across the ground; a few up and down). */
    public static final double INCENSE = 12, CHARM = 8, SALT = 2.5, CHIMES = 24;
    private static final int MAX = 4096;
    private final List<BlockPos> wards = new ArrayList<>();
    /** Who put each one down (where that's known). */
    private final java.util.Map<BlockPos, java.util.UUID> owners = new java.util.HashMap<>();

    public static Wards get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(Wards::new, Wards::load, null), "faceless_wards");
    }

    private static Wards load(CompoundTag tag, HolderLookup.Provider provider) {
        Wards w = new Wards();
        for (long l : tag.getLongArray("wards")) w.wards.add(BlockPos.of(l));
        var owned = tag.getList("owners", net.minecraft.nbt.Tag.TAG_COMPOUND);
        for (int i = 0; i < owned.size(); i++) {
            CompoundTag o = owned.getCompound(i);
            w.owners.put(BlockPos.of(o.getLong("at")), o.getUUID("by"));
        }
        return w;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        long[] l = new long[wards.size()];
        for (int i = 0; i < l.length; i++) l[i] = wards.get(i).asLong();
        tag.put("wards", new LongArrayTag(l));
        var owned = new net.minecraft.nbt.ListTag();
        owners.forEach((at, by) -> {
            CompoundTag o = new CompoundTag();
            o.putLong("at", at.asLong());
            o.putUUID("by", by);
            owned.add(o);
        });
        tag.put("owners", owned);
        return tag;
    }

    /** One of them was put down at {@code pos}. */
    public static void placed(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel server)) return;
        Wards w = get(server);
        if (w.wards.contains(pos)) return;
        if (w.wards.size() >= MAX) w.owners.remove(w.wards.remove(0));
        w.wards.add(pos.immutable());
        w.setDirty();
    }

    /** ...or taken away. */
    public static void removed(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel server)) return;
        Wards w = get(server);
        w.owners.remove(pos);
        if (w.wards.remove(pos)) w.setDirty();
    }

    /** {@code who} put the one at {@code pos} down. */
    public static void placedBy(Level level, BlockPos pos, @Nullable net.minecraft.world.entity.LivingEntity who) {
        // (if he loves them, every ward they put up is them pushing him away)
        if (who instanceof net.minecraft.server.level.ServerPlayer sp) com.faceless.haunt.Obsession.refuse(sp, 1);
        if (!(level instanceof ServerLevel server) || !(who instanceof net.minecraft.world.entity.player.Player)) return;
        Wards w = get(server);
        w.owners.put(pos.immutable(), who.getUUID());
        w.setDirty();
    }

    /** Is the block at {@code pos} one of these? */
    public static boolean is(BlockState state) {
        return state.is(ModBlocks.INCENSE_BURNER.get()) || state.is(ModBlocks.WARD_CHARM.get()) || state.is(ModBlocks.SALT.get())
                || state.is(ModBlocks.WIND_CHIMES.get());
    }

    /** Who put the one at {@code pos} down, if that's known. */
    @Nullable
    public static java.util.UUID owner(ServerLevel level, BlockPos pos) {
        return get(level).owners.get(pos);
    }

    /** How many of them {@code who} has standing in {@code level}. */
    public static int owned(ServerLevel level, java.util.UUID who) {
        int n = 0;
        for (java.util.UUID by : get(level).owners.values()) if (by.equals(who)) n++;
        return n;
    }

    /** How far the ward that {@code state} is keeps him off (0: it's spent, or it isn't one). */
    private static double reach(BlockState state) {
        if (state.is(ModBlocks.INCENSE_BURNER.get())) return state.getValue(IncenseBurnerBlock.CHARGES) > 0 ? INCENSE : 0;
        if (state.is(ModBlocks.WARD_CHARM.get())) return state.getValue(WardCharmBlock.FLIPPED) ? 0 : CHARM; // (turned over: see WardSigns)
        if (state.is(ModBlocks.SALT.get())) return SALT;
        return 0;
    }

    /** The nearest ward that reaches {@code pos}, or null. (Ones that aren't there any more are forgotten.) */
    @Nullable
    private static BlockPos nearest(ServerLevel level, BlockPos pos) {
        Wards w = get(level);
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        for (int i = w.wards.size() - 1; i >= 0; i--) {
            BlockPos at = w.wards.get(i);
            double dx = at.getX() - pos.getX(), dz = at.getZ() - pos.getZ(), d = dx * dx + dz * dz;
            if (d > INCENSE * INCENSE || Math.abs(at.getY() - pos.getY()) > 6 || !level.isLoaded(at)) continue;
            BlockState state = level.getBlockState(at);
            if (!state.is(ModBlocks.INCENSE_BURNER.get()) && !state.is(ModBlocks.WARD_CHARM.get()) && !state.is(ModBlocks.SALT.get())
                    && !state.is(ModBlocks.WIND_CHIMES.get())) {
                w.owners.remove(w.wards.remove(i));
                w.setDirty();
                continue;
            }
            double r = reach(state);
            if (r > 0 && d <= r * r && d < bestD) {
                bestD = d;
                best = at;
            }
        }
        return best;
    }

    private static final java.util.Map<BlockPos, long[]> SHRINES = new java.util.concurrent.ConcurrentHashMap<>();
    /** What a shrine takes: this much salt in a ring round a lit burner, and this many charms close by. */
    public static final int SHRINE_SALT = 12, SHRINE_CHARMS = 4;

    /**
     * Is the burner at {@code burner} the heart of a shrine: lit, with a ring of salt round it (two to four blocks out,
     * at least {@link #SHRINE_SALT} of it) and at least {@link #SHRINE_CHARMS} charms hung within six blocks?
     */
    public static boolean shrine(ServerLevel level, BlockPos burner) {
        BlockState state = level.getBlockState(burner);
        if (!state.is(ModBlocks.INCENSE_BURNER.get()) || state.getValue(IncenseBurnerBlock.CHARGES) <= 0) return false;
        long now = level.getGameTime();
        long[] known = SHRINES.get(burner);
        if (known != null && now - known[0] < 60) return known[1] == 1;
        int salt = 0, charms = 0;
        for (BlockPos p : BlockPos.betweenClosed(burner.offset(-6, -1, -6), burner.offset(6, 3, 6))) {
            BlockState s = level.getBlockState(p);
            int far = Math.max(Math.abs(p.getX() - burner.getX()), Math.abs(p.getZ() - burner.getZ()));
            if (far >= 2 && far <= 4 && p.getY() <= burner.getY() + 1 && s.is(ModBlocks.SALT.get())) salt++;
            if (s.is(ModBlocks.WARD_CHARM.get()) && !s.getValue(WardCharmBlock.FLIPPED)) charms++;
        }
        boolean whole = salt >= SHRINE_SALT && charms >= SHRINE_CHARMS;
        if (SHRINES.size() > 256) SHRINES.clear();
        SHRINES.put(burner.immutable(), new long[] {now, whole ? 1 : 0});
        return whole;
    }

    /** The burner of the shrine {@code pos} is inside (within four blocks of its heart), or null. */
    @Nullable
    public static BlockPos shrineAt(ServerLevel level, BlockPos pos) {
        for (BlockPos at : get(level).wards) {
            if (Math.abs(at.getX() - pos.getX()) > 4 || Math.abs(at.getZ() - pos.getZ()) > 4 || Math.abs(at.getY() - pos.getY()) > 3) continue;
            if (level.isLoaded(at) && shrine(level, at)) return at;
        }
        return null;
    }

    /** Is {@code pos} inside a shrine: somewhere nothing of his reaches at all, while it's kept burning? */
    public static boolean sanctuary(ServerLevel level, BlockPos pos) {
        return shrineAt(level, pos) != null;
    }

    /** Is {@code pos} somewhere he's kept out of, right now? */
    public static boolean covers(ServerLevel level, BlockPos pos) {
        return nearest(level, pos) != null;
    }

    /**
     * He (or something of his) came for whoever's at {@code pos}. If a ward reaches there it turns him away, and is used
     * up for it: a little ({@code hard} false: a scare), or a lot (he came to kill). True if he was turned away.
     */
    public static boolean turnAway(ServerLevel level, BlockPos pos, boolean hard) {
        // In a shrine it's the fire that pays, and nothing else: a measure of incense when he came to kill, now and then for less.
        BlockPos heart = shrineAt(level, pos);
        if (heart != null) {
            BlockState fire = level.getBlockState(heart);
            if (hard || level.getRandom().nextInt(6) == 0) {
                level.setBlock(heart, fire.setValue(IncenseBurnerBlock.CHARGES, Math.max(0, fire.getValue(IncenseBurnerBlock.CHARGES) - 1)), 3);
                Vec3 c = Vec3.atCenterOf(heart);
                level.sendParticles(ParticleTypes.LARGE_SMOKE, c.x, c.y + 0.3, c.z, hard ? 14 : 5, 0.15, 0.2, 0.15, 0.01);
                level.playSound(null, heart, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.5f, 1.2f);
                SHRINES.remove(heart);
            }
            WardSigns.leave(level, pos, heart, hard);
            return true;
        }
        BlockPos at = nearest(level, pos);
        if (at == null) return false;
        BlockState state = level.getBlockState(at);
        var r = level.getRandom();
        Vec3 c = Vec3.atCenterOf(at);
        if (state.is(ModBlocks.INCENSE_BURNER.get())) {
            if (hard || r.nextInt(4) == 0) {
                int left = state.getValue(IncenseBurnerBlock.CHARGES) - (hard ? 2 : 1);
                level.setBlock(at, state.setValue(IncenseBurnerBlock.CHARGES, Math.max(0, left)), 3);
                level.sendParticles(ParticleTypes.LARGE_SMOKE, c.x, c.y + 0.3, c.z, hard ? 14 : 5, 0.15, 0.2, 0.15, 0.01);
                level.playSound(null, at, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.5f, 1.2f);
            }
        } else if (state.is(ModBlocks.WARD_CHARM.get())) {
            int wear = state.getValue(WardCharmBlock.WEAR) + (hard ? 3 : r.nextInt(3) == 0 ? 1 : 0);
            if (wear > 2) {
                // it comes apart
                level.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
                level.sendParticles(ParticleTypes.POOF, c.x, c.y, c.z, 8, 0.2, 0.2, 0.2, 0.02);
                level.playSound(null, at, SoundEvents.SCAFFOLDING_BREAK, SoundSource.BLOCKS, 0.9f, 0.7f);
            } else if (wear != state.getValue(WardCharmBlock.WEAR)) {
                level.setBlock(at, state.setValue(WardCharmBlock.WEAR, wear), 3);
                level.playSound(null, at, SoundEvents.SCAFFOLDING_HIT, SoundSource.BLOCKS, 0.7f, 0.6f);
            }
        } else if (state.is(ModBlocks.SALT.get())) {
            if (hard || r.nextInt(5) == 0) {
                // scattered: that pinch (and, when he came to kill, what's poured next to it)
                int reach = hard ? 1 : 0;
                for (BlockPos p : BlockPos.betweenClosed(at.offset(-reach, 0, -reach), at.offset(reach, 0, reach))) {
                    if (level.getBlockState(p).is(ModBlocks.SALT.get())) level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
                }
                level.sendParticles(ParticleTypes.WHITE_ASH, c.x, at.getY() + 0.2, c.z, 20, 0.6, 0.1, 0.6, 0.02);
                level.playSound(null, at, SoundEvents.SAND_BREAK, SoundSource.BLOCKS, 0.7f, 1.3f);
            }
        }
        WardSigns.leave(level, pos, at, hard); // and he lets you know he was there
        return true;
    }

    /** He's at {@code where}: any wind chimes near enough ring (softly; more the nearer he is). */
    public static void ring(ServerLevel level, Vec3 where) {
        Wards w = get(level);
        for (BlockPos at : w.wards) {
            double d = at.distToCenterSqr(where);
            if (d > CHIMES * CHIMES || !level.isLoaded(at) || !level.getBlockState(at).is(ModBlocks.WIND_CHIMES.get())) continue;
            float near = (float) (1.0 - Math.sqrt(d) / CHIMES);
            level.playSound(null, at, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.6f + near * 1.4f, 0.7f + level.getRandom().nextFloat() * 0.6f);
            if (near > 0.5f) level.playSound(null, at, SoundEvents.CHAIN_HIT, SoundSource.BLOCKS, 0.3f + near * 0.5f, 1.6f);
        }
    }
}
