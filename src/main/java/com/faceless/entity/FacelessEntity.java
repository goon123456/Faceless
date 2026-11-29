package com.faceless.entity;

import com.faceless.haunt.DeadForest;
import com.faceless.haunt.ForestState;
import com.faceless.haunt.HauntManager;
import com.faceless.haunt.Romance;
import com.faceless.registry.ModAttachments;
import com.faceless.network.JumpscarePayload;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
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
 * He never walks. He is simply somewhere else each time you look.
 * Each instance belongs to one victim and is only ever sent to that player's client,
 * so in multiplayer nobody else can see him.
 */
public class FacelessEntity extends PathfinderMob {
    /** Only a camcorder can see this one. */
    private static final net.minecraft.network.syncher.EntityDataAccessor<Integer> GRAB_TOP =
            net.minecraft.network.syncher.SynchedEntityData.defineId(FacelessEntity.class, net.minecraft.network.syncher.EntityDataSerializers.INT);
    private static final net.minecraft.network.syncher.EntityDataAccessor<Integer> GRAB_BOTTOM =
            net.minecraft.network.syncher.SynchedEntityData.defineId(FacelessEntity.class, net.minecraft.network.syncher.EntityDataSerializers.INT);
    /** Client: the tick his tendrils lashed out, the tick they let go (-1 while holding), and what they held. */
    public int grabbedAt = -1, letGoAt = -1, heldTopId = -1, heldBottomId = -1;
    private static final net.minecraft.network.syncher.EntityDataAccessor<Boolean> CAMERA_ONLY =
            net.minecraft.network.syncher.SynchedEntityData.defineId(FacelessEntity.class, net.minecraft.network.syncher.EntityDataSerializers.BOOLEAN);
    private int unrecordedTicks;
    /** He called you, and you came: he just stands there with you (see Trust). Server only. */
    private boolean meeting;

    public void setMeeting(boolean meeting) {
        this.meeting = meeting;
        if (meeting) this.maxLife = 20 * 60 * 3;
    }

    private boolean nightmare;
    private boolean executioner;

    /** Tearing someone apart: for once, everyone nearby can see him. He stays a moment, then he's gone. */
    public void setExecutioner(boolean executioner) {
        this.executioner = executioner;
        if (executioner) this.maxLife = 200;
    }

    /** Inside a nightmare: he comes closer whenever you look away. */
    public void setNightmare(boolean nightmare) {
        this.nightmare = nightmare;
        if (nightmare) {
            this.maxLife = com.faceless.haunt.Nightmare.TICKS;
            this.moveCooldown = 40;
        }
    }

    public boolean isNightmare() {
        return nightmare;
    }

    public boolean isMeeting() {
        return meeting;
    }
    /** The longest you held his gaze this time (for noticing players who always look away at once). */
    private int peakStare;
    private boolean counted;

    @Nullable private UUID victimId;
    private int stage = 1;
    private int life;
    private int maxLife = 800;
    private int stareTicks;
    private int unseenTicks;
    private boolean seen;
    private int repositions;
    /** In the Dead Forest he does not leave. He hunts. */
    private boolean hunter;
    private int moveCooldown = 200;
    private boolean calmCounted;
    private boolean fledCounted;

    public FacelessEntity(EntityType<? extends FacelessEntity> type, Level level) {
        super(type, level);
        setNoAi(true);
        setPersistenceRequired();
        setInvulnerable(true); // so other mods' weapons and turrets know not to bother
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 666.0)
                .add(Attributes.MOVEMENT_SPEED, 0.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0);
    }

    public void init(ServerPlayer victim, int stage) {
        this.victimId = victim.getUUID();
        this.stage = stage;
        this.maxLife = 600 + random.nextInt(400);
    }

    public void setHunter(boolean hunter) {
        this.hunter = hunter;
        if (hunter) this.maxLife = Integer.MAX_VALUE;
    }

    public boolean isHunter() {
        return hunter;
    }

    @Override
    protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(CAMERA_ONLY, false);
        builder.define(GRAB_TOP, -1);
        builder.define(GRAB_BOTTOM, -1);
    }

    /** His tendrils around both halves of someone (or let go, with nulls). */
    public void grab(@javax.annotation.Nullable Entity top, @javax.annotation.Nullable Entity bottom) {
        entityData.set(GRAB_TOP, top == null ? -1 : top.getId());
        entityData.set(GRAB_BOTTOM, bottom == null ? -1 : bottom.getId());
    }

    @javax.annotation.Nullable
    public Entity grabbedTop() {
        int id = entityData.get(GRAB_TOP);
        return id < 0 ? null : level().getEntity(id);
    }

    @javax.annotation.Nullable
    public Entity grabbedBottom() {
        int id = entityData.get(GRAB_BOTTOM);
        return id < 0 ? null : level().getEntity(id);
    }

    @Override
    public void onSyncedDataUpdated(net.minecraft.network.syncher.EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (!level().isClientSide) return;
        if (key == GRAB_TOP) {
            int id = entityData.get(GRAB_TOP);
            if (id >= 0) {
                grabbedAt = tickCount;
                letGoAt = -1;
                heldTopId = id;
            } else if (grabbedAt >= 0 && letGoAt < 0) {
                letGoAt = tickCount; // the tendrils let go, and draw back from where the pieces fell
            }
        } else if (key == GRAB_BOTTOM && entityData.get(GRAB_BOTTOM) >= 0) {
            heldBottomId = entityData.get(GRAB_BOTTOM);
        }
    }

    public void setCameraOnly(boolean cameraOnly) {
        entityData.set(CAMERA_ONLY, cameraOnly);
    }

    /** True if only a camcorder can see him (the naked eye sees nothing there). */
    public boolean isCameraOnly() {
        return entityData.get(CAMERA_ONLY);
    }

    public boolean isVictim(ServerPlayer player) {
        return victimId != null && victimId.equals(player.getUUID());
    }

    /** Only the victim's client ever learns he exists. */
    @Override
    public boolean broadcastToPlayer(ServerPlayer player) {
        return executioner || isVictim(player);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) return;
        if (getHealth() < getMaxHealth()) setHealth(getMaxHealth()); // even if something writes his health directly

        ServerPlayer victim = victimId == null ? null
                : ((ServerLevel) level()).getServer().getPlayerList().getPlayer(victimId);
        if (executioner) {
            // He stands over what's left of them for a moment, then he's gone.
            if (++life > maxLife) discard();
            return;
        }
        if (victim == null || victim.level() != level() || victim.isSpectator() || !victim.isAlive()) {
            discard();
            return;
        }

        faceTowards(victim);
        if (tickCount % 4 == 0) animalsSense();
        if (meeting) {
            // Nothing else: he waits with you. Trust decides when it's over.
            if (++life > maxLife) discard();
            return;
        }
        if (nightmare) {
            nightmareTick(victim);
            return;
        }

        // Seen only on tape: lower the camera for a moment and he's gone.
        if (isCameraOnly()) {
            if (!com.faceless.item.CamcorderItem.recording(victim)) {
                if (++unrecordedTicks > 30) {
                    discard();
                    return;
                }
            } else {
                unrecordedTicks = 0;
            }
        }

        if (hunter) {
            hunterTick(victim);
            return;
        }

        if (++life > maxLife) {
            discard();
            return;
        }

        if (distanceTo(victim) < vanishDistance()) {
            // You got too close. He was never there. (Chase him too often and he pulls back.)
            if (seen) com.faceless.haunt.Trust.chased(victim);
            discard();
            return;
        }

        if (isLookedAtBy(victim, this)) {
            seen = true;
            unseenTicks = 0;
            peakStare = Math.max(peakStare, stareTicks + 1);
            if (stareTicks + 1 == 40 && !counted) {
                counted = true;
                victim.getData(ModAttachments.HAUNT).stares++;
            }
            if (++stareTicks == 40 && !calmCounted) {
                calmCounted = true; // you didn't run. you looked back.
                Romance.add(victim, 2, "you held his gaze.");
                com.faceless.ai.Events.note(victim, "gaze", "they held your gaze");
            }
            if (stareTicks > stareLimit()) {
                long now = victim.getServer().overworld().getGameTime();
                if (Romance.tier(victim).ordinal() >= Romance.Tier.CURIOUS.ordinal() && Romance.canTalk(victim, now)) {
                    // He likes you enough to talk instead.
                    Romance.startDialogue(victim);
                    discard();
                } else {
                    punishStare(victim);
                }
            }
        } else {
            if (seen && !fledCounted && victim.isSprinting()
                    && victim.getDeltaMovement().dot(victim.position().subtract(position())) > 0) {
                fledCounted = true;
                Romance.add(victim, -1, "he watched you run.");
                com.faceless.ai.Events.note(victim, "ran", "they ran when they saw you");
            }
            stareTicks = Math.max(0, stareTicks - 2);
            if (seen && ++unseenTicks > 8) {
                // You looked away.
                com.faceless.haunt.HauntData vd = victim.getData(ModAttachments.HAUNT);
                if (peakStare < 30 && !counted) {
                    counted = true;
                    vd.lookAways++; // looked away almost at once
                }
                // Always looking away the moment you see him? Then he stops leaving, and comes closer.
                boolean answer = com.faceless.haunt.Adapt.countering(victim, vd, com.faceless.haunt.Adapt.Strategy.LOOKER_AWAY, stage);
                int maxMoves = answer ? 3 : 2;
                float chance = answer ? 0.85f : 0.6f;
                if ((stage >= 3 || answer) && repositions < maxMoves && random.nextFloat() < chance) {
                    repositions++;
                    seen = false;
                    unseenTicks = 0;
                    peakStare = 0;
                    if (!HauntManager.relocateCloser(this, victim, stage)) discard();
                    else if (answer) {
                        // ...and you hear him, behind you.
                        net.minecraft.world.phys.Vec3 back = victim.position()
                                .subtract(victim.getViewVector(1f).multiply(1, 0, 1).normalize().scale(4));
                        victim.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
                                com.faceless.registry.ModSounds.FOOTSTEP, net.minecraft.sounds.SoundSource.HOSTILE,
                                back.x, back.y, back.z, 0.9f, 0.85f, random.nextLong()));
                    }
                } else {
                    discard();
                }
            }
        }
    }

    /**
     * Classic rules. Too close, or stared at too long, and you are caught.
     * Every so often, if you are not looking, he steps closer. More pages make him faster and bolder.
     */
    private void nightmareTick(ServerPlayer victim) {
        double dist = distanceTo(victim);
        boolean looked = isLookedAtBy(victim, this);
        stareTicks = looked ? stareTicks + 1 : Math.max(0, stareTicks - 1);
        boolean caught = dist < 2.2 || stareTicks > 70;
        if (caught || ++life > maxLife || dist > 40) {
            com.faceless.haunt.Nightmare.end(victim, caught);
            discard();
            return;
        }
        if (--moveCooldown <= 0) {
            moveCooldown = 25 + random.nextInt(30);
            if (!looked) com.faceless.haunt.Nightmare.step(this, victim);
        }
    }

    private void hunterTick(ServerPlayer victim) {
        if (!DeadForest.isForest(victim.level())) {
            discard();
            return;
        }
        com.faceless.haunt.HauntData vd = victim.getData(ModAttachments.HAUNT);
        ForestState f = vd.forest;
        if (!f.active || f.pendingExit != 0 || f.confessing) {
            discard();
            return;
        }
        if (vd.ending == com.faceless.haunt.Ending.TAKEN) {
            // He has you now. He doesn't hunt you; he visits, and stands nearby, watching.
            if (--moveCooldown <= 0) {
                moveCooldown = 200 + random.nextInt(200);
                double d = distanceTo(victim);
                if (d > 14 && !isLookedAtBy(victim, this)) DeadForest.hunterStep(this, victim, 0, Math.min(d, 20));
            }
            return;
        }
        int pages = f.pages;
        double dist = distanceTo(victim);
        if (dist < 2.0 || (dist < 3.5 && pages >= 6)) {
            DeadForest.caught(victim);
            discard();
            return;
        }
        boolean looked = isLookedAtBy(victim, this);
        if (looked) {
            if (++stareTicks > 100 - pages * 7) {
                DeadForest.caught(victim);
                discard();
                return;
            }
        } else {
            stareTicks = Math.max(0, stareTicks - 1);
        }
        if (--moveCooldown <= 0) {
            moveCooldown = Math.max(35, 150 - pages * 14) + random.nextInt(40);
            if (!looked || dist > 40) DeadForest.hunterStep(this, victim, pages, dist);
        }
    }

    /**
     * Animals always know he's there, even when no person can see him: they turn and stare at him,
     * dogs whine, cats hiss, horses snort, and anything too close shies away.
     */
    private void animalsSense() {
        var animals = level().getEntitiesOfClass(net.minecraft.world.entity.animal.Animal.class, getBoundingBox().inflate(24));
        for (var animal : animals) {
            animal.getLookControl().setLookAt(getX(), getEyeY() + 0.5, getZ(), 30f, 30f);
            double d = animal.distanceTo(this);
            if (d < 7 && animal.getNavigation().isDone()) {
                net.minecraft.world.phys.Vec3 away = animal.position().subtract(position()).multiply(1, 0, 1).normalize().scale(8);
                animal.getNavigation().moveTo(animal.getX() + away.x, animal.getY(), animal.getZ() + away.z, 1.3);
            }
            if (random.nextInt(160) == 0) {
                net.minecraft.sounds.SoundEvent sound = animal instanceof net.minecraft.world.entity.animal.Wolf ? net.minecraft.sounds.SoundEvents.WOLF_WHINE
                        : animal instanceof net.minecraft.world.entity.animal.Cat ? net.minecraft.sounds.SoundEvents.CAT_HISS
                        : animal instanceof net.minecraft.world.entity.animal.horse.AbstractHorse ? net.minecraft.sounds.SoundEvents.HORSE_BREATHE
                        : null;
                if (sound != null) level().playSound(null, animal.blockPosition(), sound, animal.getSoundSource(), 0.8f, 0.8f);
            }
        }
    }

    private double vanishDistance() {
        return switch (stage) {
            case 1 -> 16.0;
            case 2 -> 12.0;
            default -> 9.0;
        };
    }

    /** Ticks of direct staring before something happens. */
    private int stareLimit() {
        return switch (stage) {
            case 1 -> 220;
            case 2 -> 160;
            default -> 100;
        };
    }

    private void punishStare(ServerPlayer victim) {
        if (stage >= 2) {
            com.faceless.network.Net.send(victim, new JumpscarePayload(stage));
            victim.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 140, 0, false, false));
            if (stage >= 3) {
                victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100, 2, false, false));
                victim.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 160, 0, false, false));
            }
        }
        discard();
    }

    private void faceTowards(Entity target) {
        double dx = target.getX() - getX();
        double dz = target.getZ() - getZ();
        double dy = target.getEyeY() - getEyeY();
        float yaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0f;
        float pitch = (float) -(Mth.atan2(dy, Math.sqrt(dx * dx + dz * dz)) * (180.0 / Math.PI));
        setYRot(yaw);
        setYHeadRot(yaw);
        setYBodyRot(yaw);
        setXRot(Mth.clamp(pitch, -40f, 40f));
    }

    public static boolean isLookedAtBy(ServerPlayer player, Entity target) {
        Vec3 eye = player.getEyePosition();
        Vec3 to = new Vec3(target.getX(), target.getY() + 2.2, target.getZ()).subtract(eye);
        double dot = to.normalize().dot(player.getViewVector(1.0f).normalize());
        return dot > 0.965 && player.hasLineOfSight(target);
    }

    // ================================================================ nothing kills him
    // Not weapons, not /kill, not the void, not another mod setting his health to zero. He only ever
    // leaves on his own (discard()): when he's done, when you touch him, or when he falls out of the world.

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (executioner) return false; // nothing interrupts that
        if (!level().isClientSide && hunter && source.getEntity() instanceof ServerPlayer attacker && isVictim(attacker)) {
            DeadForest.caught(attacker);
            discard();
            return false;
        }
        if (!level().isClientSide && nightmare && source.getEntity() instanceof ServerPlayer attacker && isVictim(attacker)) {
            com.faceless.haunt.Nightmare.end(attacker, true); // you reached for him: you wake up
            discard();
            return false;
        }
        if (!level().isClientSide && source.getEntity() instanceof ServerPlayer attacker && isVictim(attacker)) {
            Romance.add(attacker, -15, "you hurt him.");
            com.faceless.ai.Events.note(attacker, "hit", "they hit you");
            // You should not have touched him.
            if (stage >= 2) com.faceless.network.Net.send(attacker, new JumpscarePayload(stage + 1));
            attacker.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 200, 0, false, false));
            discard();
        }
        return false;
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

    @Override public boolean ignoreExplosion(net.minecraft.world.level.Explosion explosion) { return true; } // TNT isn't a touch
    @Override public void kill() {}                     // /kill: nothing happens
    @Override protected void onBelowWorld() { discard(); } // he doesn't fall to his death; he's simply elsewhere
    @Override public void die(DamageSource source) {}
    @Override public boolean isDeadOrDying() { return false; }
    @Override protected void tickDeath() {}

    @Override
    public void setHealth(float health) {
        super.setHealth(getMaxHealth()); // always whole
    }

    @Override
    public void remove(RemovalReason reason) {
        if (reason == RemovalReason.KILLED) return; // he can be sent away, never killed
        super.remove(reason);
    }

    @Override public boolean isPushable() { return false; }
    @Override protected void doPush(Entity entity) {}
    @Override public void push(double x, double y, double z) {}
    @Override public boolean removeWhenFarAway(double distance) { return false; }
    @Override public void checkDespawn() {}
    /** He is never saved to disk; every sighting is fresh. */
    @Override public boolean shouldBeSaved() { return false; }
    @Override public boolean isAffectedByPotions() { return false; }
}
