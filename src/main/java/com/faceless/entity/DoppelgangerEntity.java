package com.faceless.entity;

import com.faceless.haunt.DeadForest;
import com.faceless.network.JumpscarePayload;
import java.util.Optional;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * In the fog, someone you know: another player who was taken, or sometimes yourself.
 * Their name, their skin, their back to you, wandering away. Get close, or watch too long,
 * and it turns around.
 */
public class DoppelgangerEntity extends PathfinderMob {
    private static final EntityDataAccessor<Optional<UUID>> IMITATED =
            SynchedEntityData.defineId(DoppelgangerEntity.class, EntityDataSerializers.OPTIONAL_UUID);

    @Nullable private UUID victimId;
    private int life;
    private int stare;
    private int reveal = -1;

    public DoppelgangerEntity(EntityType<? extends DoppelgangerEntity> type, Level level) {
        super(type, level);
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(Attributes.MOVEMENT_SPEED, 0.23);
    }

    public void init(ServerPlayer victim, ServerPlayer imitate) {
        this.victimId = victim.getUUID();
        this.entityData.set(IMITATED, Optional.of(imitate.getUUID()));
        setCustomName(Component.literal(imitate.getGameProfile().getName()));
        setCustomNameVisible(true);
    }

    private boolean demo;

    /** For /faceless teardemo: just stands there, anywhere, until it's taken away. */
    public void setDemo(boolean demo) {
        this.demo = demo;
        setNoAi(demo);
    }

    @Nullable
    public UUID getImitated() {
        return entityData.get(IMITATED).orElse(null);
    }

    public boolean isVictim(ServerPlayer player) {
        return victimId != null && victimId.equals(player.getUUID());
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(IMITATED, Optional.empty());
    }

    @Override
    public boolean broadcastToPlayer(ServerPlayer player) {
        return isVictim(player);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) return;

        if (demo) {
            if (++life > 600) discard();
            return;
        }
        ServerPlayer victim = victimId == null ? null
                : ((ServerLevel) level()).getServer().getPlayerList().getPlayer(victimId);
        if (victim == null || victim.level() != level() || !DeadForest.isForest(level())) {
            discard();
            return;
        }

        if (reveal >= 0) {
            // It turns. Too fast. There is nothing where the face should be.
            getNavigation().stop();
            faceTowards(victim);
            if (++reveal > 6) {
                com.faceless.network.Net.send(victim, new JumpscarePayload(2));
                DeadForest.lunge(victim);
                discard();
            }
            return;
        }

        if (++life > 900) {
            discard();
            return;
        }
        double dist = distanceTo(victim);
        Vec3 to = new Vec3(getX(), getY() + 1.6, getZ()).subtract(victim.getEyePosition());
        boolean looked = to.normalize().dot(victim.getViewVector(1f)) > 0.96 && victim.hasLineOfSight(this);
        if (looked) stare++;
        if (dist < 5 || stare > 70) {
            reveal = 0;
            return;
        }
        if (tickCount % 40 == 0) {
            // Walk slowly away from you, never quite letting you catch up.
            Vec3 away = position().subtract(victim.position()).multiply(1, 0, 1).normalize().scale(8);
            getNavigation().moveTo(getX() + away.x, getY(), getZ() + away.z, 0.6);
        }
    }

    private void faceTowards(Entity target) {
        double dx = target.getX() - getX(), dz = target.getZ() - getZ();
        float yaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0f;
        setYRot(yaw);
        setYHeadRot(yaw);
        setYBodyRot(yaw);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (!level().isClientSide && reveal < 0) reveal = 0;
        return false;
    }

    @Override public boolean isPushable() { return false; }
    @Override protected void doPush(Entity entity) {}
    @Override public boolean removeWhenFarAway(double distance) { return false; }
    @Override public void checkDespawn() {}
    @Override public boolean shouldBeSaved() { return false; }
    @Override public void readAdditionalSaveData(CompoundTag tag) { super.readAdditionalSaveData(tag); }

    /**
     * To every player, as far as other mods can tell, this isn't there: minimap radars (Xaero's,
     * FTB Chunks...) and look-at tooltips skip anything "invisible to" the player. Its real
     * invisible flag stays off, so it is still drawn exactly as before.
     */
    @Override
    public boolean isInvisibleTo(net.minecraft.world.entity.player.Player player) {
        return true;
    }
}
