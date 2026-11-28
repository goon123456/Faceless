package com.faceless.entity;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Half of someone he tore apart: wearing their skin, soaked in blood. Lies there for about a minute. */
public class RemainsEntity extends Entity {
    private static final EntityDataAccessor<Optional<UUID>> OWNER = SynchedEntityData.defineId(RemainsEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Boolean> TOP = SynchedEntityData.defineId(RemainsEntity.class, EntityDataSerializers.BOOLEAN);
    public static final int LIFE = 20 * 60;
    private static final DustParticleOptions BLOOD = new DustParticleOptions(new Vector3f(0.45f, 0f, 0.01f), 1.1f);

    public RemainsEntity(EntityType<? extends RemainsEntity> type, Level level) {
        super(type, level);
    }

    public void setup(UUID owner, boolean top) {
        entityData.set(OWNER, Optional.of(owner));
        entityData.set(TOP, top);
    }

    public UUID owner() {
        return entityData.get(OWNER).orElse(null);
    }

    public boolean isTop() {
        return entityData.get(TOP);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(OWNER, Optional.empty());
        builder.define(TOP, true);
    }

    @Override
    public void tick() {
        super.tick();
        setDeltaMovement(getDeltaMovement().add(0, -0.04, 0));
        move(MoverType.SELF, getDeltaMovement());
        Vec3 v = getDeltaMovement();
        setDeltaMovement(onGround() ? v.multiply(0.5, 0, 0.5) : v.scale(0.98));
        if (level().isClientSide) {
            // Still bleeding, for a while.
            if (tickCount < 300 && random.nextFloat() < (tickCount < 60 ? 0.9f : 0.25f)) {
                level().addParticle(BLOOD, getX() + random.nextGaussian() * 0.25, getY() + 0.2, getZ() + random.nextGaussian() * 0.25, 0, 0, 0);
            }
        } else if (tickCount > LIFE) {
            discard();
        }
    }

    @Override public boolean shouldBeSaved() { return false; }
    @Override public boolean isPickable() { return false; }
    @Override protected void readAdditionalSaveData(CompoundTag tag) {}
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}
}
