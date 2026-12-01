package com.faceless.entity;

import com.faceless.registry.ModEntities;
import com.faceless.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * A lit flare, thrown. It lands and lies there burning red for a minute, hissing and smoking, lighting everything
 * round it; and while it burns he can't come near it: anywhere within {@link #REACH} blocks of it, he's gone.
 */
public class FlareEntity extends ThrowableItemProjectile {
    public static final int BURNS = 20 * 60;
    public static final double REACH = 24;
    private static final DustParticleOptions RED = new DustParticleOptions(new Vector3f(1f, 0.15f, 0.1f), 1.4f);
    private int burning;
    private boolean landed;
    private BlockPos lit;

    public FlareEntity(EntityType<? extends FlareEntity> type, Level level) {
        super(type, level);
    }

    public FlareEntity(Level level, LivingEntity thrower) {
        super(ModEntities.FLARE.get(), thrower, level);
    }

    @Override
    protected Item getDefaultItem() {
        return ModItems.FLARE.get();
    }

    @Override
    protected double getDefaultGravity() {
        return landed ? 0 : 0.04;
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        // (it bounces off and keeps going)
        setDeltaMovement(getDeltaMovement().scale(-0.2));
    }

    @Override
    protected void onHitBlock(BlockHitResult hit) {
        super.onHitBlock(hit);
        if (landed) return;
        landed = true;
        Vec3 at = hit.getLocation();
        setPos(at.x, at.y + (hit.getDirection() == net.minecraft.core.Direction.UP ? 0.02 : 0), at.z);
        setDeltaMovement(Vec3.ZERO);
        setNoGravity(true);
    }

    @Override
    public void tick() {
        if (!landed) {
            super.tick();
        } else {
            // lying where it landed (the base class would carry on moving it)
            baseTick();
        }
        burning++;
        Level level = level();
        if (level.isClientSide) {
            for (int i = 0; i < 2; i++) level.addParticle(RED, getX() + (random.nextDouble() - 0.5) * 0.2, getY() + 0.15, getZ() + (random.nextDouble() - 0.5) * 0.2, 0, 0, 0);
            if (random.nextInt(2) == 0) level.addParticle(ParticleTypes.SMOKE, getX(), getY() + 0.2, getZ(), (random.nextDouble() - 0.5) * 0.02, 0.05, (random.nextDouble() - 0.5) * 0.02);
            if (random.nextInt(4) == 0) level.addParticle(ParticleTypes.LAVA, getX(), getY() + 0.1, getZ(), 0, 0, 0);
            return;
        }
        if (burning >= BURNS) {
            out();
            return;
        }
        if (burning % 30 == 1) level.playSound(null, getX(), getY(), getZ(), SoundEvents.FIRE_AMBIENT, SoundSource.BLOCKS, 0.9f, 1.6f);
        // light round it (an invisible light, only ever in open air, moved as it goes)
        BlockPos here = blockPosition();
        if (!here.equals(lit)) {
            clearLight();
            if (level.getBlockState(here).isAir()) {
                level.setBlock(here, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 15), 3);
                lit = here;
            }
        }
        // and he keeps away from it
        if (burning % 5 == 0 && level instanceof ServerLevel server) {
            for (FacelessEntity him : server.getEntitiesOfClass(FacelessEntity.class, getBoundingBox().inflate(REACH))) him.discard();
        }
    }

    /** Is a flare burning within reach of {@code at}? (He won't be put there.) */
    public static boolean near(Level level, Vec3 at) {
        return !level.getEntitiesOfClass(FlareEntity.class, new net.minecraft.world.phys.AABB(at, at).inflate(REACH)).isEmpty();
    }

    private void clearLight() {
        if (lit != null && level().getBlockState(lit).is(Blocks.LIGHT)) level().setBlock(lit, Blocks.AIR.defaultBlockState(), 3);
        lit = null;
    }

    private void out() {
        clearLight();
        level().playSound(null, getX(), getY(), getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.6f, 1.2f);
        discard();
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!level().isClientSide) clearLight();
        super.remove(reason);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("burning", burning);
        tag.putBoolean("landed", landed);
        if (lit != null) tag.putLong("lit", lit.asLong());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        burning = tag.getInt("burning");
        landed = tag.getBoolean("landed");
        if (tag.contains("lit")) lit = BlockPos.of(tag.getLong("lit"));
        if (landed) setNoGravity(true);
    }
}
