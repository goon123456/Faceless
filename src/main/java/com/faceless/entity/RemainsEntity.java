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
    private static final EntityDataAccessor<Integer> PART = SynchedEntityData.defineId(RemainsEntity.class, EntityDataSerializers.INT);

    /**
     * Which piece of them this is. {@code anchor}: where the entity's position sits on the piece
     * (waist, feet or neck); {@code coil}: where his tendrils wrap, relative to that; {@code fallTo}: how it ends up lying.
     */
    public enum Part {
        TOP(0.32, 0.31, 90f), BOTTOM(-0.32, 0.31, -90f),   // torn at the waist (position = the waist)
        LEFT(1.15, 0.2, 90f), RIGHT(1.15, 0.2, -90f),      // torn down the middle (position = between the feet)
        HEAD(0.25, 0.27, 90f), BODY(1.15, 0.31, -90f);     // the head torn off (head: the neck; body: the feet)

        public final double coil, coilRadius;
        public final float fallTo;

        Part(double coil, double coilRadius, float fallTo) {
            this.coil = coil;
            this.coilRadius = coilRadius;
            this.fallTo = fallTo;
        }
    }
    private static final EntityDataAccessor<Boolean> HELD = SynchedEntityData.defineId(RemainsEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> TILT = SynchedEntityData.defineId(RemainsEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> PARTNER = SynchedEntityData.defineId(RemainsEntity.class, EntityDataSerializers.INT);
    /** Client: smooth movement between the server's updates. */
    private double lerpX, lerpY, lerpZ;
    private int lerpSteps;
    public float tiltO, tiltNow;

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        lerpX = x;
        lerpY = y;
        lerpZ = z;
        lerpSteps = 3;
        setYRot(yRot);
    }

    /** Client: when it was let go, and how it was bent at the time (to fall from there). */
    public int releasedAt = -1;
    public float releasedTilt;
    public static final int LIFE = 20 * 60;
    private static final DustParticleOptions BLOOD = new DustParticleOptions(new Vector3f(0.45f, 0f, 0.01f), 1.1f);

    public RemainsEntity(EntityType<? extends RemainsEntity> type, Level level) {
        super(type, level);
    }

    public void setup(UUID owner, Part part) {
        entityData.set(OWNER, Optional.of(owner));
        entityData.set(PART, part.ordinal());
    }

    public Part part() {
        return Part.values()[Math.floorMod(entityData.get(PART), Part.values().length)];
    }

    public UUID owner() {
        return entityData.get(OWNER).orElse(null);
    }

    public boolean isTop() {
        return part() == Part.TOP;
    }

    /** Held up in his tendrils (no falling), linked to the other half while they're still joined. */
    public void hold(RemainsEntity partner) {
        entityData.set(HELD, true);
        entityData.set(PARTNER, partner == null ? -1 : partner.getId());
        noPhysics = true;
    }

    public void release() {
        entityData.set(HELD, false);
        entityData.set(PARTNER, -1);
        noPhysics = false;
    }

    public boolean isHeld() {
        return entityData.get(HELD);
    }

    /** How far it's bent, in degrees (the top half bends back as he pulls). */
    public void setTilt(float tilt) {
        entityData.set(TILT, tilt);
    }

    public float getTilt() {
        return entityData.get(TILT);
    }

    /** The other half, while they're still held together. */
    public RemainsEntity partner() {
        int id = entityData.get(PARTNER);
        return id >= 0 && level().getEntity(id) instanceof RemainsEntity r ? r : null;
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (key == HELD && !isHeld() && level().isClientSide) {
            releasedAt = tickCount;
            releasedTilt = getTilt();
        }
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(OWNER, Optional.empty());
        builder.define(PART, 0);
        builder.define(HELD, false);
        builder.define(TILT, 0f);
        builder.define(PARTNER, -1);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            if (lerpSteps > 0) {
                setPos(getX() + (lerpX - getX()) / lerpSteps, getY() + (lerpY - getY()) / lerpSteps, getZ() + (lerpZ - getZ()) / lerpSteps);
                lerpSteps--;
            }
            tiltO = tiltNow;
            tiltNow += (getTilt() - tiltNow) * 0.5f;
        }
        if (isHeld()) {
            if (level().isClientSide && random.nextFloat() < 0.5f) {
                level().addParticle(BLOOD, getX() + random.nextGaussian() * 0.1, getY(), getZ() + random.nextGaussian() * 0.1, 0, -0.05, 0);
            }
            if (!level().isClientSide && tickCount > 400) discard(); // never left hanging
            return;
        }
        if (!level().isClientSide) { // the server moves it; the client just follows smoothly
            setDeltaMovement(getDeltaMovement().add(0, -0.04, 0));
            move(MoverType.SELF, getDeltaMovement());
            Vec3 v = getDeltaMovement();
            setDeltaMovement(onGround() ? v.multiply(0.5, 0, 0.5) : v.scale(0.98));
        }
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
