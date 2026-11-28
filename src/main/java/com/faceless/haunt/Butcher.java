package com.faceless.haunt;

import com.faceless.Faceless;
import com.faceless.block.BloodBlock;
import com.faceless.config.FacelessConfig;
import com.faceless.entity.FacelessEntity;
import com.faceless.entity.RemainsEntity;
import com.faceless.network.JumpscarePayload;
import com.faceless.network.Net;
import com.faceless.registry.ModBlocks;
import com.faceless.registry.ModEntities;
import com.faceless.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * What he does to the people he hates. Rarely, at night, if he hates you, he comes up behind you and
 * tears you in half: a wet ripping sound, blood everywhere, and the two halves of you on the ground.
 * He prefers to do it while a friend is nearby, looking the other way.
 */
public final class Butcher {
    private Butcher() {}

    public static final ResourceKey<DamageType> TORN = ResourceKey.create(Registries.DAMAGE_TYPE, Faceless.id("torn"));
    private static final DustParticleOptions BLOOD = new DustParticleOptions(new Vector3f(0.5f, 0f, 0.02f), 2.2f);
    private static final DustParticleOptions DARK_BLOOD = new DustParticleOptions(new Vector3f(0.28f, 0f, 0f), 1.6f);

    /** Blood on the ground at this column (only into air, on something solid). */
    private static void stain(ServerLevel level, int x, double y, int z, RandomSource r, net.minecraft.world.level.block.state.BlockState blood, int kind,
                              net.minecraft.core.Direction facing) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dy = 2; dy >= -3; dy--) {
            p.set(x, (int) Math.floor(y) + dy, z);
            if (level.getBlockState(p).isAir() && !level.getBlockState(p.below()).isAir()) {
                BloodBlock.splash(level, p.immutable(), r, blood, kind, facing);
                return;
            }
        }
    }

    private static boolean in(boolean[][] grid, int dx, int dz) {
        return dx >= -5 && dx <= 5 && dz >= -5 && dz <= 5 && grid[dx + 5][dz + 5];
    }

    /** Every second. */
    public static void tick(ServerPlayer player, HauntData data, int stage, long now) {
        if (Romance.tier(player) != Romance.Tier.HOSTILE || stage < 1) return;
        if (!eligible(player, data, now)) return;
        if (data.nextTear == 0) {
            data.nextTear = now + HauntData.DAY * FacelessConfig.rarity(); // he's only just started hating you
            return;
        }
        if (now < data.nextTear || !player.serverLevel().isNight()) return;
        RandomSource r = player.getRandom();
        boolean witness = witness(player) != null;
        // With a friend nearby looking the other way: soon. Alone: rarely, some time in the night.
        if (r.nextInt(witness ? 30 : 600) != 0) return;
        if (tear(player)) data.nextTear = now + HauntData.DAY * FacelessConfig.rarity() * 2L;
    }

    private static boolean eligible(ServerPlayer player, HauntData data, long now) {
        return player.level().dimension() == Level.OVERWORLD && !player.isCreative() && !player.isSpectator()
                && player.isAlive() && !data.proxy && !data.forest.active && !data.ending.stopsHaunting()
                && !Dread.resting(data, now) && !player.isSleeping();
    }

    /** A friend close by, facing away from you (so they hear it before they see it). */
    static ServerPlayer witness(ServerPlayer victim) {
        for (ServerPlayer other : victim.serverLevel().players()) {
            if (other == victim || other.isSpectator()) continue;
            double d = other.distanceTo(victim);
            if (d < 3 || d > 20) continue;
            Vec3 toVictim = victim.position().subtract(other.position()).normalize();
            if (other.getViewVector(1f).dot(toVictim) < 0.3) return other;
        }
        return null;
    }

    /** He appears behind you, and a moment later you're torn in half (also /faceless tear). */
    public static boolean tear(ServerPlayer victim) {
        ServerLevel level = victim.serverLevel();
        Vec3 back = victim.getViewVector(1f).multiply(1, 0, 1).normalize().scale(-0.9);
        FacelessEntity him = ModEntities.FACELESS.get().create(level);
        if (him == null) return false;
        him.moveTo(victim.getX() + back.x, victim.getY(), victim.getZ() + back.z, victim.getYRot(), 0f);
        him.init(victim, 3);
        him.setExecutioner(true); // everyone sees this one
        level.addFreshEntity(him);
        victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 10, false, false, false));
        Net.send(victim, new JumpscarePayload(5));
        Correspondence.later(victim, 12, Butcher::rip);
        return true;
    }

    private static void rip(ServerPlayer victim) {
        if (!victim.isAlive()) return;
        ServerLevel level = victim.serverLevel();
        gore(level, victim.position(), victim.getYRot(), victim.getUUID(), victim.getRandom());
        victim.setInvisible(true); // no ordinary death: the halves are what's left
        DamageSource torn = new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(TORN));
        victim.hurt(torn, Float.MAX_VALUE);
        if (victim.isAlive()) victim.setInvisible(false);
    }

    /**
     * Op test: the whole thing, staged on a stand-in wearing your skin a few blocks in front of you,
     * so you can watch it the way a friend would. Nobody dies.
     */
    public static boolean demo(ServerPlayer viewer) {
        ServerLevel level = viewer.serverLevel();
        Vec3 look = viewer.getViewVector(1f).multiply(1, 0, 1).normalize();
        Vec3 at = viewer.position().add(look.scale(5));
        var dummy = ModEntities.DOPPELGANGER.get().create(level);
        if (dummy == null) return false;
        float facing = viewer.getYRot() + 180f; // it faces you; he comes up behind it
        dummy.moveTo(at.x, viewer.getY(), at.z, facing, 0f);
        dummy.setYHeadRot(facing);
        dummy.setYBodyRot(facing);
        dummy.init(viewer, viewer);
        dummy.setCustomName(null);
        dummy.setDemo(true);
        level.addFreshEntity(dummy);
        Correspondence.later(viewer, 40, p -> {
            FacelessEntity him = ModEntities.FACELESS.get().create(level);
            if (him == null) return;
            him.moveTo(at.x + look.x * 0.9, viewer.getY(), at.z + look.z * 0.9, facing, 0f);
            him.init(p, 3);
            him.setExecutioner(true);
            level.addFreshEntity(him);
        });
        Correspondence.later(viewer, 52, p -> {
            dummy.discard();
            gore(level, new Vec3(at.x, viewer.getY(), at.z), facing, p.getUUID(), p.getRandom());
        });
        return true;
    }

    /** The sound, the blood and the two halves, at {@code at}, for someone facing {@code yaw}. */
    private static void gore(ServerLevel level, Vec3 at, float yaw, java.util.UUID skin, RandomSource r) {
        Vec3 away = Vec3.directionFromRotation(0f, yaw);

        level.playSound(null, at.x, at.y + 1, at.z, ModSounds.TEAR.get(), SoundSource.HOSTILE, 3.0f, 0.95f + r.nextFloat() * 0.1f);
        level.sendParticles(BLOOD, at.x, at.y + 1.0, at.z, 220, 0.45, 0.6, 0.45, 0.15);
        level.sendParticles(DARK_BLOOD, at.x + away.x * 1.5, at.y + 0.6, at.z + away.z * 1.5, 120, 1.0, 0.4, 1.0, 0.1);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.REDSTONE_BLOCK.defaultBlockState()),
                at.x, at.y + 1.0, at.z, 90, 0.4, 0.5, 0.4, 0.3);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.NETHER_WART_BLOCK.defaultBlockState()),
                at.x, at.y + 0.9, at.z, 60, 0.3, 0.4, 0.3, 0.25);

        // A big pool where it happened (soaked through in the middle, ragged at the edges), then spray thrown forward.
        var blood = ModBlocks.BLOOD.get().defaultBlockState();
        double heading = Math.atan2(away.z, away.x);
        int bx = (int) Math.floor(at.x), bz = (int) Math.floor(at.z);
        double size = 1.6 + r.nextDouble() * 0.7;
        boolean[][] soaked = new boolean[11][11];
        for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -5; dz <= 5; dz++) {
                // stretched the way they were thrown, with a ragged outline
                double along = dx * Math.cos(heading) + dz * Math.sin(heading);
                double across = -dx * Math.sin(heading) + dz * Math.cos(heading);
                double d = Math.sqrt(Math.pow((along - 0.4) / 1.4, 2) + across * across) + r.nextDouble() * 1.1 - 0.3;
                soaked[dx + 5][dz + 5] = d < size;
            }
        }
        for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -5; dz <= 5; dz++) {
                if (soaked[dx + 5][dz + 5]) {
                    stain(level, bx + dx, at.y, bz + dz, r, blood, BloodBlock.SOAKED, net.minecraft.core.Direction.NORTH);
                    continue;
                }
                // An edge faces the pool next to it; a corner faces the pool diagonal to it.
                net.minecraft.core.Direction side = null;
                for (net.minecraft.core.Direction dir : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                    if (in(soaked, dx + dir.getStepX(), dz + dir.getStepZ())) side = dir;
                }
                if (side != null) {
                    stain(level, bx + dx, at.y, bz + dz, r, blood, BloodBlock.EDGE, side);
                    continue;
                }
                // corner pieces: the soaked tile is diagonal; facing names the corner (north = north-west, clockwise)
                if (in(soaked, dx - 1, dz - 1)) stain(level, bx + dx, at.y, bz + dz, r, blood, BloodBlock.CORNER, net.minecraft.core.Direction.NORTH);
                else if (in(soaked, dx + 1, dz - 1)) stain(level, bx + dx, at.y, bz + dz, r, blood, BloodBlock.CORNER, net.minecraft.core.Direction.EAST);
                else if (in(soaked, dx + 1, dz + 1)) stain(level, bx + dx, at.y, bz + dz, r, blood, BloodBlock.CORNER, net.minecraft.core.Direction.SOUTH);
                else if (in(soaked, dx - 1, dz + 1)) stain(level, bx + dx, at.y, bz + dz, r, blood, BloodBlock.CORNER, net.minecraft.core.Direction.WEST);
            }
        }
        net.minecraft.core.Direction flight = net.minecraft.core.Direction.fromYRot(yaw);
        for (int i = 0; i < 12; i++) {
            double d = size * 1.4 + 1.5 + r.nextDouble() * 3.0;
            double a = heading + r.nextGaussian() * 0.6;
            stain(level, (int) Math.floor(at.x + Math.cos(a) * d), at.y, (int) Math.floor(at.z + Math.sin(a) * d), r, blood,
                    BloodBlock.SPRAY, flight);
        }

        // The two halves of you.
        for (boolean top : new boolean[] {true, false}) {
            RemainsEntity half = ModEntities.REMAINS.get().create(level);
            if (half == null) continue;
            half.setup(skin, top);
            // They land in the pool, a body-length apart, each twisted its own way.
            half.moveTo(at.x, at.y + (top ? 0.9 : 0.1), at.z, yaw + (float) r.nextGaussian() * 35f + (top ? 0 : 25), 0f);
            half.setDeltaMovement(top ? away.scale(0.13).add(0, 0.22, 0) : away.scale(-0.05).add(0, 0.04, 0));
            level.addFreshEntity(half);
        }

    }
}
