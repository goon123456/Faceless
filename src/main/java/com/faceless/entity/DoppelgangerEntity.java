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
    /** Client: waving you over. */
    /** Which of the mod's own player skins it wears (a stranger: see haunt/Strangers); -1: whoever it's pretending to be. */
    private static final EntityDataAccessor<Integer> SKIN =
            SynchedEntityData.defineId(DoppelgangerEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> BECKONING =
            SynchedEntityData.defineId(DoppelgangerEntity.class, EntityDataSerializers.BOOLEAN);
    private static final String[] CALLS = {"come here", "over here", "why are you just standing there", "this way",
            "come on", "hurry", "i found something", "follow me", "come look", "it's ok, come here"};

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
        init(victim, imitate.getUUID(), imitate.getGameProfile().getName());
    }

    public void init(ServerPlayer victim, UUID imitate, String name) {
        this.victimId = victim.getUUID();
        this.entityData.set(IMITATED, Optional.of(imitate));
        setCustomName(Component.literal(name));
        setCustomNameVisible(true);
    }

    /** Out in the overworld at night (not the Dead Forest): at the edge of the trees, waving you over. */
    private boolean outside, anyTime;
    private int calls, nextCall, phase, lastCall = -1;

    /** Nobody you know: a stranger, with a name you've never seen, who only stands and watches (see haunt/Strangers). */
    private boolean stranger;
    private int leaving = -1;

    public int skin() {
        return entityData.get(SKIN);
    }

    public void setSkin(int skin) {
        entityData.set(SKIN, skin);
    }

    public void setStranger() {
        this.stranger = true;
        this.outside = true;
        this.anyTime = true;
    }

    public boolean isStranger() {
        return stranger;
    }

    @Override
    public void remove(RemovalReason reason) {
        if (stranger && !level().isClientSide && victimId != null && getImitated() != null) {
            ServerPlayer victim = ((ServerLevel) level()).getServer().getPlayerList().getPlayer(victimId);
            if (victim != null) com.faceless.haunt.Strangers.gone(victim, this, getImitated(), getCustomName() == null ? "" : getCustomName().getString());
        }
        super.remove(reason);
    }

    /** What a stranger's doing: 0 only watching; 1 working at {@link #work} (a pick at stone, an axe at a tree); 2 wandering about. */
    private int activity;
    @javax.annotation.Nullable private net.minecraft.core.BlockPos work;
    private boolean revealed;

    public void setActivity(int activity, @javax.annotation.Nullable net.minecraft.core.BlockPos work) {
        this.activity = activity;
        this.work = work;
    }

    public int life() {
        return life;
    }

    public boolean revealed() {
        return revealed;
    }

    /**
     * A stranger: a way off, getting on with something like anyone would (digging, chopping, wandering about; nothing
     * in the world is really touched), or only standing. Look at them for a moment and they stop, and turn, and watch
     * you. Come toward them, or look for long, and they walk off, and once they're out of your sight (or soon enough
     * anyway) they're gone, and they've "left the game". Now and then, instead, they let you come right up: and turn
     * round. They talk, too (see haunt/Strangers).
     */
    private void watch(ServerPlayer victim) {
        if (++life > 20 * 150) {
            discard();
            return;
        }
        if (life % 20 == 0) com.faceless.haunt.Strangers.everySecond(this, victim);
        double dist = distanceTo(victim);
        Vec3 to = new Vec3(getX(), getY() + 1.6, getZ()).subtract(victim.getEyePosition());
        boolean looked = to.normalize().dot(victim.getViewVector(1f)) > 0.96 && victim.hasLineOfSight(this);
        if (looked) stare++;
        if (leaving >= 0) {
            if (++leaving > 70 || (leaving > 15 && !looked)) discard();
            return;
        }
        if (dist < 4.5 && (getId() & 3) == 0) {
            revealed = true;
            reveal = 0; // (one in four isn't a person at all)
            return;
        }
        if (dist < 10 || stare > 130) {
            leaving = 0;
            Vec3 away = position().subtract(victim.position()).multiply(1, 0, 1).normalize().scale(14);
            getNavigation().moveTo(getX() + away.x, getY(), getZ() + away.z, 1.0);
            return;
        }
        if (activity != 0 && stare > 35) activity = 0; // they've noticed you looking
        if (activity == 1 && work != null) {
            getNavigation().stop();
            double dx = work.getX() + 0.5 - getX(), dz = work.getZ() + 0.5 - getZ();
            float yaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0f;
            setYRot(yaw);
            setYHeadRot(yaw);
            setYBodyRot(yaw);
            setXRot(work.getY() < getY() + 1 ? 35f : 0f);
            if (life % 6 == 0) swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            if (life % 6 == 3) {
                var state = level().getBlockState(work);
                var sound = state.getSoundType(level(), work, this).getHitSound();
                victim.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
                        net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound), net.minecraft.sounds.SoundSource.BLOCKS,
                        work.getX() + 0.5, work.getY() + 0.5, work.getZ() + 0.5, 0.7f, 0.8f, random.nextLong()));
            }
            return;
        }
        if (activity == 2) {
            if (life % 70 == 1) {
                getNavigation().moveTo(getX() + random.nextInt(11) - 5, getY(), getZ() + random.nextInt(11) - 5, 0.7);
            }
            return;
        }
        getNavigation().stop();
        faceTowards(victim);
        setXRot(0f);
    }

    public void setOutside(boolean anyTime) {
        this.outside = true;
        this.anyTime = anyTime; // called up by a command: stays even by day, even in the Dead Forest
    }

    public boolean isBeckoning() {
        return entityData.get(BECKONING);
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
        builder.define(SKIN, -1);
        super.defineSynchedData(builder);
        builder.define(IMITATED, Optional.empty());
        builder.define(BECKONING, false);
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
        if (victim == null || victim.level() != level() || (!outside && !DeadForest.isForest(level()))
                || (outside && !anyTime && (level().isDay() || DeadForest.isForest(level())))) {
            discard();
            return;
        }

        if (reveal >= 0) {
            // It turns. Too fast. There is nothing where the face should be.
            getNavigation().stop();
            entityData.set(BECKONING, false);
            faceTowards(victim);
            if (++reveal > 6) {
                com.faceless.network.Net.send(victim, JumpscarePayload.now(2)); // (it's right there)
                if (!outside) DeadForest.lunge(victim);
                discard();
            }
            return;
        }
        if (stranger) {
            watch(victim);
            return;
        }
        if (outside) {
            beckon(victim);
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

    /**
     * Facing you at the edge of the trees, waving you over; now and then it turns and walks a few steps
     * into the woods, then waits for you again. It calls to you in chat, in their name (only you see it).
     * Come close, or watch it too long, and it turns its face to you: there isn't one.
     */
    private void beckon(ServerPlayer victim) {
        if (++life > 1200) {
            discard();
            return;
        }
        double dist = distanceTo(victim);
        Vec3 to = new Vec3(getX(), getY() + 1.6, getZ()).subtract(victim.getEyePosition());
        boolean looked = to.normalize().dot(victim.getViewVector(1f)) > 0.96 && victim.hasLineOfSight(this);
        if (looked) stare++;
        if (dist < 6 || stare > 140) {
            reveal = 0;
            return;
        }
        boolean seen = stare > 0;
        if (seen && calls < 3 && life >= nextCall) {
            calls++;
            nextCall = life + 120 + random.nextInt(80);
            Component name = getCustomName() != null ? getCustomName() : Component.literal("?");
            int line;
            do line = random.nextInt(CALLS.length); while (line == lastCall);
            lastCall = line;
            victim.sendSystemMessage(Component.translatable("chat.type.text", name, Component.literal(CALLS[line])));
        }
        // 120 ticks waving at you, 40 walking a few steps further into the trees.
        phase = (phase + 1) % 160;
        if (!seen || phase < 120) {
            getNavigation().stop();
            faceTowards(victim);
            entityData.set(BECKONING, true);
        } else {
            entityData.set(BECKONING, false);
            if (phase == 120) {
                Vec3 away = position().subtract(victim.position()).multiply(1, 0, 1).normalize().scale(4);
                getNavigation().moveTo(getX() + away.x, getY(), getZ() + away.z, 0.5);
            }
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
        // Only a hand raised against it gives it away (not a fall, a cactus, or the place it appeared).
        if (!level().isClientSide && reveal < 0 && source.getEntity() instanceof net.minecraft.world.entity.player.Player) reveal = 0;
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
