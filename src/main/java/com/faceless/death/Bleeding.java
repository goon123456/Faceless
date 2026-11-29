package com.faceless.death;

import com.faceless.Faceless;
import com.faceless.block.BloodBlock;
import com.faceless.block.BloodBlockEntity;
import com.faceless.config.FacelessConfig;
import com.faceless.registry.ModBlocks;
import com.faceless.registry.ModParticles;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import org.joml.Vector3f;

/**
 * Getting hit bleeds: a spray from the wound (a mist, and droplets that fall), and splatters on the
 * ground the way the blood flew, which dry and fade over about a day (faster in the rain). Things
 * with no blood in them (skeletons, golems, slimes, blazes, him) don't.
 */
public final class Bleeding {
    private Bleeding() {}

    public static final TagKey<EntityType<?>> BLOODLESS = TagKey.create(Registries.ENTITY_TYPE, Faceless.id("bloodless"));
    public static final DustParticleOptions MIST = new DustParticleOptions(new Vector3f(0.52f, 0.02f, 0.03f), 0.9f);

    public static boolean bleeds(LivingEntity e) {
        return !e.getType().is(BLOODLESS);
    }

    public static void onDamage(LivingDamageEvent.Post event) {
        if (!FacelessConfig.blood()) return;
        LivingEntity e = event.getEntity();
        float damage = event.getNewDamage();
        if (damage < 0.5f || !(e.level() instanceof ServerLevel level) || !bleeds(e)) return;
        RandomSource r = e.getRandom();
        Vec3 wound = e.position().add(0, e.getBbHeight() * 0.62, 0);
        Vec3 from = event.getSource().getSourcePosition();
        Vec3 away = from == null ? Vec3.directionFromRotation(0, r.nextFloat() * 360f) : wound.subtract(from).multiply(1, 0, 1);
        if (away.lengthSqr() < 1e-4) away = Vec3.directionFromRotation(0, r.nextFloat() * 360f);
        away = away.normalize();
        spray(level, wound, away, Mth.clamp((int) (damage * 3), 4, 24), r);
        float size = Mth.clamp(0.75f + damage * 0.07f, 0.75f, 1.7f);
        // splatters on the ground, the way it flew (more for a harder hit)
        int stains = damage >= 6 ? 2 : r.nextFloat() < damage / 6f ? 1 : 0;
        for (int i = 0; i < stains; i++) {
            Vec3 at = e.position().add(away.scale(0.4 + r.nextDouble() * 1.2)).add((r.nextDouble() - 0.5) * 0.6, 0, (r.nextDouble() - 0.5) * 0.6);
            BlockPos ground = ground(level, BlockPos.containing(at));
            if (ground == null) continue;
            float rot = (float) Math.atan2(away.z, away.x) + Mth.HALF_PI + (float) r.nextGaussian() * 0.3f;
            BloodBlock.floor(level, ground, r, BloodBlockEntity.SPRAY, (float) (at.x - ground.getX()), (float) (at.z - ground.getZ()), rot,
                    size * (0.85f + r.nextFloat() * 0.3f), r.nextBoolean() ? BloodBlockEntity.MIRROR : BloodBlockEntity.AS_IS);
        }
        // and up the wall, if there's one close behind them
        if (damage >= 2 && r.nextFloat() < 0.7f) wall(level, e, wound, away, size, r);
    }

    /** Blood flung from {@code wound} along {@code away}: onto a wall, if one is close enough. */
    private static void wall(ServerLevel level, LivingEntity e, Vec3 wound, Vec3 away, float size, RandomSource r) {
        Vec3 end = wound.add(away.scale(2.4)).add(r.nextGaussian() * 0.25, -0.2 + r.nextGaussian() * 0.35, r.nextGaussian() * 0.25);
        BlockHitResult hit = level.clip(new ClipContext(wound, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e));
        if (hit.getType() != HitResult.Type.BLOCK || !hit.getDirection().getAxis().isHorizontal()) return;
        Direction face = hit.getDirection();
        BlockPos in = hit.getBlockPos().relative(face);
        Vec3 p = hit.getLocation();
        Direction right = face.getCounterClockWise();
        double along = right.getAxis() == Direction.Axis.X ? p.x - in.getX() : p.z - in.getZ();
        if (right.getAxisDirection() == Direction.AxisDirection.NEGATIVE) along = 1 - along;
        BloodBlock.wall(level, in, face, r, BloodBlockEntity.WALL, (float) along, (float) (in.getY() + 1 - p.y), size * (0.7f + r.nextFloat() * 0.3f),
                r.nextBoolean() ? BloodBlockEntity.MIRROR : BloodBlockEntity.AS_IS);
    }

    /** A burst of blood at {@code at}, mostly toward {@code way}: a red mist, and drops that fly and fall. */
    public static void spray(ServerLevel level, Vec3 at, Vec3 way, int count, RandomSource r) {
        for (int i = 0; i < count; i++) {
            // (dust slows its own speed to a tenth: give it ten times as much)
            Vec3 v = way.scale(0.15 + r.nextDouble() * 0.3).add((r.nextDouble() - 0.5) * 0.2, 0.05 + r.nextDouble() * 0.2,
                    (r.nextDouble() - 0.5) * 0.2);
            level.sendParticles(MIST, at.x, at.y, at.z, 0, v.x * 10, v.y * 10, v.z * 10, 1.0);
            if (i % 2 == 0) level.sendParticles(ModParticles.BLOOD_DROP.get(), at.x, at.y, at.z, 0, v.x * 1.4, v.y + 0.12, v.z * 1.4, 1.0);
        }
    }

    /** A dead body leaves a pool under it, spreading out from them (bigger the bigger they were). */
    public static void pool(ServerLevel level, LivingEntity dead) {
        if (!FacelessConfig.blood() || !bleeds(dead)) return;
        RandomSource r = dead.getRandom();
        BlockPos at = ground(level, dead.blockPosition());
        if (at == null) return;
        float size = Mth.clamp(0.2f + dead.getBbWidth() * 0.8f + (float) Math.sqrt(dead.getMaxHealth()) * 0.55f, 1f, 4.2f) * (0.85f + r.nextFloat() * 0.3f);
        BloodBlock.floor(level, at, r, BloodBlockEntity.POOL, (float) (dead.getX() - at.getX()), (float) (dead.getZ() - at.getZ()),
                r.nextFloat() * Mth.TWO_PI, size, r.nextBoolean() ? BloodBlockEntity.MIRROR : BloodBlockEntity.AS_IS);
    }

    /** A drip from something hanging at {@code from}: it lands on the ground below and leaves a small puddle. */
    public static void drip(ServerLevel level, Vec3 from, RandomSource r) {
        if (!FacelessConfig.blood()) return;
        BlockPos.MutableBlockPos p = BlockPos.containing(from).mutable();
        for (int i = 0; i < 12 && level.getBlockState(p).isAir(); i++) p.move(Direction.DOWN);
        BlockPos at = ground(level, p.immutable());
        if (at == null || Math.abs(at.getY() - from.y) > 13) return;
        BloodBlock.floor(level, at, r, BloodBlockEntity.POOL, (float) (from.x - at.getX()) + (r.nextFloat() - 0.5f) * 0.3f,
                (float) (from.z - at.getZ()) + (r.nextFloat() - 0.5f) * 0.3f, r.nextFloat() * Mth.TWO_PI, 0.45f + r.nextFloat() * 0.4f,
                r.nextBoolean() ? BloodBlockEntity.MIRROR : BloodBlockEntity.AS_IS);
    }

    /** The empty space (or blood already) on solid ground at or just below {@code pos} (or null: no ground, or something already there). */
    @Nullable
    public static BlockPos ground(ServerLevel level, BlockPos pos) {
        for (int dy = 1; dy >= -3; dy--) {
            BlockPos p = pos.above(dy);
            if (!level.isLoaded(p)) return null;
            var here = level.getBlockState(p);
            if ((here.isAir() || here.is(ModBlocks.BLOOD.get())) && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) return p;
        }
        return null;
    }
}
