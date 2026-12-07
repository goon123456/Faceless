package com.faceless.entity;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.util.Mth;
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
     * Which piece of them this is, and how it ends up lying once dropped ({@code fallTo}, degrees of
     * backward lean: positive falls back toward him, negative forward). The entity's position sits at
     * the waist (TOP, BOTTOM), between the feet (LEFT, RIGHT, BODY) or at the neck (HEAD).
     * A split half bends sideways while held (tilt, positive = toward the victim's left) and falls onto its back.
     */
    public enum Part {
        TOP(90f), BOTTOM(-90f),   // torn at the waist
        LEFT(90f), RIGHT(90f),    // torn down the middle
        HEAD(90f), BODY(-90f);    // the head torn off

        public final float fallTo;

        Part(float fallTo) {
            this.fallTo = fallTo;
        }

        /** How the cut runs through this piece (picks the blood that spreads from it). */
        public String cut() {
            return switch (this) {
                case TOP, BOTTOM -> "waist";
                case LEFT, RIGHT -> "split";
                case HEAD, BODY -> "neck";
            };
        }
    }
    private static final EntityDataAccessor<Boolean> HELD = SynchedEntityData.defineId(RemainsEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> TILT = SynchedEntityData.defineId(RemainsEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> PARTNER = SynchedEntityData.defineId(RemainsEntity.class, EntityDataSerializers.INT);
    /** 0..1: how far the blood has spread from the cut (none while they're still whole). */
    private static final EntityDataAccessor<Float> BLOOD_LEVEL = SynchedEntityData.defineId(RemainsEntity.class, EntityDataSerializers.FLOAT);
    /** 0..1: how hard he's hauling on it this moment (it comes in heaves: see death/TearCurve). */
    private static final EntityDataAccessor<Float> STRAIN = SynchedEntityData.defineId(RemainsEntity.class, EntityDataSerializers.FLOAT);
    /** Client: smooth movement between the server's updates. */
    private double lerpX, lerpY, lerpZ;
    private int lerpSteps;
    public float tiltO, tiltNow;
    /** Client: the same for the way it's turned (he wrenches it round as he pulls), and for how hard he's hauling. */
    private float yawO, yawNow, strainO, strainNow;
    private boolean yawKnown;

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
    /** Client: when it hit the ground after that (-1: still falling), and how far over it had tipped by then. */
    public int landedAt = -1;
    public float tippedAtLanding;
    /** How long a dropped piece takes to tip most of the way over in the air, and how far that is; the ground does the rest. */
    private static final float TIP_TICKS = 13f, TIP_IN_AIR = 0.72f;
    public static final int LIFE = 20 * 60;
    private static final DustParticleOptions BLOOD = new DustParticleOptions(new Vector3f(0.45f, 0f, 0.01f), 1.1f);

    public RemainsEntity(EntityType<? extends RemainsEntity> type, Level level) {
        super(type, level);
    }

    /** What they had on them (a player's): laid out as in their body (see Corpses). While there's anything in it, the piece stays. */
    public final net.minecraft.world.SimpleContainer items = new net.minecraft.world.SimpleContainer(54) {
        @Override
        public boolean stillValid(net.minecraft.world.entity.player.Player player) {
            return isAlive() && player.distanceToSqr(RemainsEntity.this) < 8 * 8;
        }
    };

    @Override
    public net.minecraft.world.InteractionResult interact(net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand) {
        if (hand != net.minecraft.world.InteractionHand.MAIN_HAND || isHeld()) return net.minecraft.world.InteractionResult.PASS;
        if (level().isClientSide) return net.minecraft.world.InteractionResult.SUCCESS; // (only the server knows what's on it)
        if (items.isEmpty()) return net.minecraft.world.InteractionResult.PASS;
        if (player.getUUID().equals(owner()) && com.faceless.death.Corpses.takeBack((net.minecraft.server.level.ServerPlayer) player, items) > 0) {
            if (items.isEmpty()) {
                player.displayClientMessage(net.minecraft.network.chat.Component.literal("You take back your things, just as you had them."), true);
                return net.minecraft.world.InteractionResult.CONSUME;
            }
        }
        player.openMenu(new net.minecraft.world.SimpleMenuProvider((id, inv, p) -> net.minecraft.world.inventory.ChestMenu.sixRows(id, inv, items),
                net.minecraft.network.chat.Component.literal("What's left of them")));
        return net.minecraft.world.InteractionResult.CONSUME;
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

    public void setBlood(float level) {
        entityData.set(BLOOD_LEVEL, Math.max(blood(), level)); // blood never un-spreads
    }

    public float blood() {
        return entityData.get(BLOOD_LEVEL);
    }

    /** The other half, while they're still held together. */
    public RemainsEntity partner() {
        int id = entityData.get(PARTNER);
        return id >= 0 && level().getEntity(id) instanceof RemainsEntity r ? r : null;
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (key == HELD && !isHeld() && level().isClientSide && !firstTick) {
            releasedAt = tickCount;
            releasedTilt = getTilt();
        }
    }

    /** Client: the first data for a piece this player has only just started seeing. */
    @Override
    public void onSyncedDataUpdated(java.util.List<SynchedEntityData.DataValue<?>> values) {
        super.onSyncedDataUpdated(values);
        if (!level().isClientSide || !firstTick) return;
        tiltO = tiltNow = getTilt(); // no easing in from upright
        if (!isHeld() && releasedAt == -1) { // pieces are always held when made, so this one was dropped before we saw it
            releasedAt = -100000;
            releasedTilt = getTilt();
        }
    }

    /** Client: which way it's turned this frame, in degrees. */
    public float yaw(float partial) {
        return yawKnown ? Mth.rotLerp(partial, yawO, yawNow) : getYRot();
    }

    public void setStrain(float strain) {
        entityData.set(STRAIN, strain);
    }

    /** Client: how hard he's hauling on it this frame, 0..1. */
    public float strain(float partial) {
        return isHeld() ? Mth.lerp(partial, strainO, strainNow) : 0f;
    }

    /**
     * Client: how far over a dropped piece has gone, 0 (as he held it) to 1 (flat). It tips as it falls, and the ground
     * finishes it: flat a moment after it lands, whenever that is.
     */
    public float tipped(float partial) {
        if (isHeld() || releasedAt == -1) return 0f;
        float since = sinceRelease(partial);
        if (landedAt < 0) {
            if (since > 40f) return 1f;
            float x = Mth.clamp(since / TIP_TICKS, 0f, 1f);
            return TIP_IN_AIR * x * x;
        }
        float x = 1f - Mth.clamp((tickCount - landedAt + partial) / 3f, 0f, 1f);
        return Mth.lerp(1f - x * x, tippedAtLanding, 1f);
    }

    /** Client: ticks since it landed (0 until it has). */
    public float sinceLanding(float partial) {
        return landedAt < 0 ? 0f : tickCount - landedAt + partial;
    }

    /** Client: ticks since it was let go (0 while held). */
    public float sinceRelease(float partial) {
        if (isHeld() || releasedAt == -1) return 0f;
        return tickCount - releasedAt + partial;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(OWNER, Optional.empty());
        builder.define(PART, 0);
        builder.define(HELD, false);
        builder.define(TILT, 0f);
        builder.define(PARTNER, -1);
        builder.define(BLOOD_LEVEL, 0f);
        builder.define(STRAIN, 0f);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            // Position and bend follow the server at the same rate: a split half is placed by its feet
            // so that, bent, the top of its head stays put; different lags would push the heads together.
            float k = lerpSteps > 0 ? 1f / lerpSteps : 1f;
            if (lerpSteps > 0) {
                setPos(getX() + (lerpX - getX()) * k, getY() + (lerpY - getY()) * k, getZ() + (lerpZ - getZ()) * k);
                lerpSteps--;
            }
            tiltO = tiltNow;
            tiltNow += (getTilt() - tiltNow) * k;
            if (!yawKnown) {
                yawO = yawNow = getYRot();
                yawKnown = true;
            }
            yawO = yawNow;
            yawNow += Mth.wrapDegrees(getYRot() - yawNow) * 0.5f;
            strainO = strainNow;
            strainNow += (entityData.get(STRAIN) - strainNow) * 0.6f;
            if (!isHeld() && releasedAt != -1 && landedAt < 0 && (onGround() || sinceRelease(0f) > 40f)) {
                tippedAtLanding = tipped(0f);
                landedAt = tickCount;
            }
        }
        if (isHeld()) {
            // Dripping from the cut, only once it's open, more as it widens.
            if (level().isClientSide && random.nextFloat() < blood() * 0.7f) {
                double x = getX(), y = getY(), z = getZ();
                double yaw = Math.toRadians(getYRot());
                double lx = Math.cos(yaw), lz = Math.sin(yaw), fx = -Math.sin(yaw), fz = Math.cos(yaw); // their left, forward
                switch (part()) {
                    case LEFT, RIGHT -> {
                        // somewhere along the split: up the cut from the crotch, leaning as the half leans (about its feet)
                        double h = 0.75 + random.nextDouble() * 1.1, lean = Math.toRadians(tiltNow);
                        double depth = random.nextGaussian() * 0.07;
                        x += lx * h * Math.sin(lean) + fx * depth;
                        y += h * Math.cos(lean);
                        z += lz * h * Math.sin(lean) + fz * depth;
                    }
                    case BODY -> {
                        y += 1.45; // the neck
                        x += random.nextGaussian() * 0.08;
                        z += random.nextGaussian() * 0.08;
                    }
                    default -> { // the waist, or under the head
                        x += random.nextGaussian() * 0.1;
                        z += random.nextGaussian() * 0.1;
                    }
                }
                level().addParticle(BLOOD, x, y, z, 0, -0.05, 0);
            }
            if (!level().isClientSide && tickCount > 400) discard(); // never left hanging
            return;
        }
        if (!level().isClientSide) { // the server moves it; the client just follows smoothly
            setDeltaMovement(getDeltaMovement().add(0, -0.04, 0));
            move(MoverType.SELF, getDeltaMovement());
            Vec3 v = getDeltaMovement();
            setDeltaMovement(onGround() ? v.multiply(0.6, 0, 0.6) : v.scale(0.98)); // (a short slide where it lands)
        }
        if (level().isClientSide) {
            // Still bleeding, for a while.
            float since = sinceRelease(0f);
            if (since < 300 && random.nextFloat() < (since < 60 ? 0.9f : 0.25f)) {
                level().addParticle(BLOOD, getX() + random.nextGaussian() * 0.25, getY() + 0.2, getZ() + random.nextGaussian() * 0.25, 0, 0, 0);
            }
        } else if (tickCount > LIFE && items.isEmpty()) {
            discard();
        } else if (tickCount > com.faceless.config.FacelessConfig.bodyTicks(true)) {
            // as long as a body would lie there; then what's still on it falls out
            for (int i = 0; i < items.getContainerSize(); i++) {
                var st = items.removeItemNoUpdate(i);
                if (!st.isEmpty()) net.minecraft.world.Containers.dropItemStack(level(), getX(), getY() + 0.3, getZ(), st);
            }
            discard();
        }
    }

    /**
     * To every player, as far as other mods can tell, this isn't there: minimap radars (Xaero's,
     * FTB Chunks...) and look-at tooltips skip anything "invisible to" the player. Its real
     * invisible flag stays off, so it is still drawn exactly as before.
     */
    @Override
    public boolean isInvisibleTo(net.minecraft.world.entity.player.Player player) {
        return true;
    }

    /** Kept with the world only while it holds someone's things (and can be clicked on then, to search it). */
    @Override public boolean shouldBeSaved() { return !items.isEmpty(); }
    @Override public boolean isPickable() { return !isRemoved() && !isHeld() && (level().isClientSide || !items.isEmpty()); }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.hasUUID("Owner")) entityData.set(OWNER, Optional.of(tag.getUUID("Owner")));
        entityData.set(PART, tag.getInt("Part"));
        tickCount = tag.getInt("Age");
        var list = net.minecraft.core.NonNullList.withSize(items.getContainerSize(), net.minecraft.world.item.ItemStack.EMPTY);
        net.minecraft.world.ContainerHelper.loadAllItems(tag, list, registryAccess());
        for (int i = 0; i < list.size(); i++) items.setItem(i, list.get(i));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (owner() != null) tag.putUUID("Owner", owner());
        tag.putInt("Part", part().ordinal());
        tag.putInt("Age", tickCount);
        var list = net.minecraft.core.NonNullList.withSize(items.getContainerSize(), net.minecraft.world.item.ItemStack.EMPTY);
        for (int i = 0; i < list.size(); i++) list.set(i, items.getItem(i));
        net.minecraft.world.ContainerHelper.saveAllItems(tag, list, registryAccess());
    }
}
