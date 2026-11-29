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

    public static Wards get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(Wards::new, Wards::load, null), "faceless_wards");
    }

    private static Wards load(CompoundTag tag, HolderLookup.Provider provider) {
        Wards w = new Wards();
        for (long l : tag.getLongArray("wards")) w.wards.add(BlockPos.of(l));
        return w;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        long[] l = new long[wards.size()];
        for (int i = 0; i < l.length; i++) l[i] = wards.get(i).asLong();
        tag.put("wards", new LongArrayTag(l));
        return tag;
    }

    /** One of them was put down at {@code pos}. */
    public static void placed(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel server)) return;
        Wards w = get(server);
        if (w.wards.contains(pos)) return;
        if (w.wards.size() >= MAX) w.wards.remove(0);
        w.wards.add(pos.immutable());
        w.setDirty();
    }

    /** ...or taken away. */
    public static void removed(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel server)) return;
        Wards w = get(server);
        if (w.wards.remove(pos)) w.setDirty();
    }

    /** How far the ward that {@code state} is keeps him off (0: it's spent, or it isn't one). */
    private static double reach(BlockState state) {
        if (state.is(ModBlocks.INCENSE_BURNER.get())) return state.getValue(IncenseBurnerBlock.CHARGES) > 0 ? INCENSE : 0;
        if (state.is(ModBlocks.WARD_CHARM.get())) return CHARM;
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
                w.wards.remove(i);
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

    /** Is {@code pos} somewhere he's kept out of, right now? */
    public static boolean covers(ServerLevel level, BlockPos pos) {
        return nearest(level, pos) != null;
    }

    /**
     * He (or something of his) came for whoever's at {@code pos}. If a ward reaches there it turns him away, and is used
     * up for it: a little ({@code hard} false: a scare), or a lot (he came to kill). True if he was turned away.
     */
    public static boolean turnAway(ServerLevel level, BlockPos pos, boolean hard) {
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
