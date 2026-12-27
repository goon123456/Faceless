package com.faceless.entity;

import com.faceless.haunt.DeadForest;
import com.faceless.haunt.ForestState;
import com.faceless.haunt.HauntManager;
import com.faceless.haunt.Him;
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
    /** What his hands are doing at the edge of the trees (a Gesture's ordinal): his client draws it. */
    private static final net.minecraft.network.syncher.EntityDataAccessor<Integer> GESTURE =
            net.minecraft.network.syncher.SynchedEntityData.defineId(FacelessEntity.class, net.minecraft.network.syncher.EntityDataSerializers.INT);
    /** He's turned his back on you and is walking (away into the trees, or leading you to his). */
    private static final net.minecraft.network.syncher.EntityDataAccessor<Boolean> LEAVING =
            net.minecraft.network.syncher.SynchedEntityData.defineId(FacelessEntity.class, net.minecraft.network.syncher.EntityDataSerializers.BOOLEAN);
    /** It's somebody else he's looking at, for now. */
    private static final net.minecraft.network.syncher.EntityDataAccessor<Boolean> ELSEWHERE =
            net.minecraft.network.syncher.SynchedEntityData.defineId(FacelessEntity.class, net.minecraft.network.syncher.EntityDataSerializers.BOOLEAN);
    /** The child with him, by the hand: how they look (see death/BodyLooks), or nothing. */
    private static final net.minecraft.network.syncher.EntityDataAccessor<net.minecraft.nbt.CompoundTag> CHILD =
            net.minecraft.network.syncher.SynchedEntityData.defineId(FacelessEntity.class, net.minecraft.network.syncher.EntityDataSerializers.COMPOUND_TAG);
    /** Client: when (our ticks) he began what he's doing with his hands, and when he stopped (-1 while he's still at it). */
    public int gestureFrom = -1, gestureTo = -1;
    // ---- client: how he's moving, worked out from where he is each tick (his model walks by it)
    /** How far through his stride he is, in whole strides (two steps): it only goes on as he covers ground (or shuffles round). */
    public float gait, gaitO;
    /** 0..1: he's walking; and 0..1: he's turning on the spot (his feet shuffle round). */
    public float walking, walkingO, shuffling, shufflingO;
    /** How fast he's going (blocks a tick, smoothed), and how fast he's turning (degrees a tick, smoothed; + to his right). */
    public float pace, paceO, turning, turningO;
    /** The tick he was last suddenly somewhere (when he first appeared, or was put somewhere else): the picture of him catches. */
    public int arrivedAt;
    /** Only ever on your own side: what's left of him for a moment after he's gone (the tick it began; -1: he's really there). */
    public int fadingFrom = -1;
    /** How long what's left of him lasts, in ticks. */
    public static final int FADE_TICKS = 9;

    /** One step's length (blocks) at a pace: long and unhurried, longer the faster he goes. */
    public static float stepLength(float pace) {
        return Mth.clamp(0.95f + 3.4f * pace, 1.0f, 1.7f);
    }

    /** Each tick, on your side: his stride, from the ground he actually covered. */
    private void clientMotion() {
        gaitO = gait;
        walkingO = walking;
        shufflingO = shuffling;
        paceO = pace;
        turningO = turning;
        if (fadingFrom >= 0) return; // (what's left of him: held as he was)
        double dx = getX() - xo, dz = getZ() - zo;
        float moved = (float) Math.sqrt(dx * dx + dz * dz);
        float turned = Mth.wrapDegrees(yBodyRot - yBodyRotO);
        // (put somewhere by hand, or sliding in from far off: that isn't walking)
        boolean stepping = moved > 0.01f && moved < 0.5f && scare == null;
        boolean round = !stepping && Math.abs(turned) > 2.5f && Math.abs(turned) < 40f && scare == null && tickCount - arrivedAt > 6;
        pace += ((stepping ? moved : 0f) - pace) * 0.3f;
        turning += ((Math.abs(turned) < 40f ? turned : 0f) - turning) * 0.35f;
        if (stepping) gait += moved / (2f * stepLength(pace));
        else if (round) gait += Math.abs(turned) / 130f;
        else if (walking > 0.02f || shuffling > 0.02f) {
            // stopping: the foot that's in the air comes down (his stride runs on to the next footfall, and no further)
            float next = (float) Math.ceil(gait * 2f - 0.02f) / 2f + 0.05f;
            gait = Math.min(next, gait + 0.035f);
        }
        walking += ((stepping ? 1f : 0f) - walking) * (stepping ? 0.35f : 0.22f);
        shuffling += ((round ? 1f : 0f) - shuffling) * 0.3f;
        if (walking < 0.002f) walking = 0f;
        if (shuffling < 0.002f) shuffling = 0f;
    }

    /** He doesn't slide in from wherever he was: he's just there. */
    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        if (level().isClientSide && distanceToSqr(x, y, z) > 2.5 * 2.5) {
            setPos(x, y, z);
            setRot(yRot, xRot);
            setOldPosAndRot();
            yBodyRot = yBodyRotO = yHeadRot = yHeadRotO = yRot;
            arrivedAt = tickCount;
            walking = walkingO = shuffling = shufflingO = pace = paceO = turning = turningO = 0f;
            steps = 1;
        } else if (level().isClientSide && tickCount - arrivedAt < 5) {
            // (only just there: already facing the way he faces, not seen turning to it)
            setRot(yRot, xRot);
            yRotO = yBodyRot = yBodyRotO = yRot;
        }
        super.lerpTo(x, y, z, yRot, xRot, steps);
    }

    @Override
    public void lerpHeadTo(float yaw, int steps) {
        if (level().isClientSide && tickCount - arrivedAt < 5) yHeadRot = yHeadRotO = yaw;
        super.lerpHeadTo(yaw, steps);
    }

    /**
     * Your side: his body faces the way he was turned, as he was turned (the game would leave it where it was until his
     * head had dragged it round, or he'd started to move, and then swing it all at once).
     */
    @Override
    protected float tickHeadTurn(float yRot, float animStep) {
        if (!level().isClientSide) return super.tickHeadTurn(yRot, animStep);
        yBodyRot = getYRot();
        return animStep;
    }

    /**
     * What's left of him for a moment after he's gone (your side only): standing exactly as {@code him} stood, doing
     * what he was doing, and coming apart.
     */
    public void fadeFrom(FacelessEntity him) {
        tickCount = him.tickCount;
        moveTo(him.getX(), him.getY(), him.getZ(), him.getYRot(), him.getXRot());
        setOldPosAndRot();
        yBodyRot = yBodyRotO = him.yBodyRot;
        yHeadRot = yHeadRotO = him.yHeadRot;
        entityData.set(GESTURE, him.entityData.get(GESTURE));
        entityData.set(LEAVING, him.entityData.get(LEAVING));
        entityData.set(CHILD, him.entityData.get(CHILD).copy());
        entityData.set(CAMERA_ONLY, him.entityData.get(CAMERA_ONLY));
        gestureFrom = him.gestureFrom;
        gestureTo = him.gestureTo;
        gait = gaitO = him.gait;
        walking = walkingO = him.walking;
        shuffling = shufflingO = him.shuffling;
        pace = paceO = him.pace;
        turning = turningO = 0f;
        arrivedAt = him.arrivedAt;
        fadingFrom = tickCount;
    }
    /** Only ever on your own side, and only on the one that's put in your face (see client/Jumpscares): how he's held this frame. */
    @Nullable public ScarePose scare;
    private int unrecordedTicks;
    /** He called you, and you came: he just stands there with you (see Trust). Server only. */
    private boolean meeting;

    public void setMeeting(boolean meeting) {
        this.meeting = meeting;
        if (meeting) this.maxLife = 20 * 60 * 3;
    }

    /** Stood among the trees with one of his people, who's telling him something (haunt/Homes); how long you've been looking. */
    @Nullable private net.minecraft.world.entity.LivingEntity hearing;
    private int overlooked;

    public void hear(net.minecraft.world.entity.LivingEntity who) {
        hearing = who;
        maxLife = 20 * 60;
        entityData.set(ELSEWHERE, true);
    }

    public boolean elsewhere() {
        return entityData.get(ELSEWHERE);
    }

    /** He doesn't look round until you've been watching a while. Then he does, and then he isn't there. */
    private void hearingTick(ServerPlayer victim) {
        boolean seenNow = isLookedAtBy(victim, this);
        if (seenNow) overlooked++;
        double d = distanceTo(victim);
        if (++life > maxLife || !hearing.isAlive() || hearing.isRemoved() || overlooked > 210 || overlooked > 165 && !seenNow || d < 9) {
            if (d < 48) com.faceless.haunt.HauntManager.teleportSound(victim, position());
            discard();
            return;
        }
        boolean you = overlooked > 165 || d < 11;
        if (you == elsewhere()) entityData.set(ELSEWHERE, !you);
        faceTowards(you ? victim : hearing);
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

    /** Held exactly where he is: he doesn't move, vanish or do anything (a testing aid: /faceless him). */
    private boolean frozen;

    public void setFrozen(boolean frozen) {
        this.frozen = frozen;
    }

    public boolean frozen() {
        return frozen;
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
        builder.define(GESTURE, 0);
        builder.define(LEAVING, false);
        builder.define(ELSEWHERE, false);
        builder.define(CHILD, new net.minecraft.nbt.CompoundTag());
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
        } else if (key == GESTURE || key == LEAVING) {
            boolean busy = handGesture() != 0 && !isLeaving();
            if (busy && (gestureFrom < 0 || gestureTo >= 0)) {
                gestureFrom = tickCount;
                gestureTo = -1;
            } else if (!busy && gestureFrom >= 0 && gestureTo < 0) {
                gestureTo = tickCount;
            }
        }
    }

    // ================================================================ at the edge of the trees: waving, beckoning, a child

    /**
     * What he does when you see him at the treeline, instead of only standing there: he waves at you; he beckons you
     * closer; or he's holding a child by the hand. Then he turns and walks away into the trees, and the moment he's out
     * of your sight he's gone. Run at him and he's gone at once. Walk to him when he beckons, though, and he leads you,
     * always just out of reach, to one of his trees, and stands beside it, and then he isn't there.
     */
    public enum Gesture { NONE, WAVE, BECKON, CHILD }

    private static final int SHOWING = 0, WALKING_AWAY = 1, LEADING = 2, ARRIVED = 3;
    private Gesture gestureKind = Gesture.NONE;
    private int gesturePhase, phaseTicks, seenTicks, outOfSight, waitTicks, stuck, glanceBack;
    private double startDistance = -1, lastDistance = -1, walked;
    /** 0..1: how far he's got up to speed since he set off; and the tick he last took a step. */
    private float going;
    private int lastStep = -100;
    private Vec3 heading = Vec3.ZERO;
    /** Where he's taking you (the foot of his tree), and where he'll stand beside it. */
    @Nullable private net.minecraft.core.BlockPos leadTree;
    @Nullable private Vec3 leadGoal;

    /** For admins (and checking how he looks): he keeps at it, right there, however close you come, for a minute. */
    private boolean gestureDemo;

    public void setGestureDemo(boolean demo) {
        this.gestureDemo = demo;
    }

    /** He waves, beckons (to {@code tree}, if there is one), or holds {@code child}'s hand (how the child looks). */
    public void startGesture(Gesture gesture, @Nullable net.minecraft.nbt.CompoundTag child, @Nullable net.minecraft.core.BlockPos tree) {
        gestureKind = gesture;
        gesturePhase = SHOWING;
        phaseTicks = seenTicks = outOfSight = 0;
        leadTree = tree;
        maxLife = 20 * 45; // (if you never notice him, he doesn't wait for ever)
        entityData.set(GESTURE, gesture.ordinal());
        entityData.set(CHILD, child == null ? new net.minecraft.nbt.CompoundTag() : child.copy());
    }

    public Gesture gesture() {
        return Gesture.values()[Math.floorMod(entityData.get(GESTURE), Gesture.values().length)];
    }

    /** What his right hand's doing, for his model: 1 waving, 2 beckoning, 0 neither. */
    public int handGesture() {
        Gesture g = gesture();
        return g == Gesture.WAVE ? 1 : g == Gesture.BECKON ? 2 : 0;
    }

    /** Only showing himself (watching you, or one of his gestures): nothing that can't be cut short. */
    public boolean onlyShowing() {
        return !executioner && !hunter && !meeting && !nightmare;
    }

    public boolean isLeaving() {
        return entityData.get(LEAVING);
    }

    /** The child he's holding by the hand (how they look), or an empty tag. */
    public net.minecraft.nbt.CompoundTag child() {
        return entityData.get(CHILD);
    }

    /** Server: the tree he's leading you to, if he is. */
    @Nullable
    public net.minecraft.core.BlockPos leadingTo() {
        return gesturePhase == LEADING || gesturePhase == ARRIVED ? leadTree : null;
    }

    public boolean walkingAway() {
        return gesturePhase == WALKING_AWAY;
    }

    private void gestureTick(ServerPlayer victim) {
        if (tickCount % 4 == 0) animalsSense();
        life++;
        if (gestureDemo) {
            faceTowards(victim);
            if (life > 20 * 60) discard();
            return;
        }
        double dist = distanceTo(victim);
        if (startDistance < 0) startDistance = dist;
        double closing = lastDistance < 0 ? 0 : lastDistance - dist;
        lastDistance = dist;
        // Run at him, and he's simply not there. (Or come right up to him.)
        if ((victim.isSprinting() && closing > 0.12) || closing > 0.45 || dist < vanishDistance() * (gesturePhase == LEADING ? 0.6 : 0.75)) {
            HauntManager.teleportSound(victim, position());
            discard();
            return;
        }
        boolean inSight = inSightOf(victim);
        switch (gesturePhase) {
            case SHOWING -> {
                faceTowards(victim);
                if (isLookedAtBy(victim, this) || (seenTicks > 0 && inSight)) seenTicks++;
                if (seenTicks > 0 && !inSight) {
                    // You looked away: he isn't there any more.
                    if (++outOfSight > 10) discard();
                    return;
                }
                outOfSight = 0;
                if (gestureKind == Gesture.BECKON && seenTicks > 15 && startDistance - dist > 3 && !victim.isSprinting()) {
                    // You're coming. He'll show you.
                    if (leadTree != null) startLeading(victim);
                    else startWalkingAway(victim);
                    return;
                }
                int show = gestureKind == Gesture.BECKON ? 220 : gestureKind == Gesture.CHILD ? 90 : 100;
                if (seenTicks > show) startWalkingAway(victim);
                else if (life > maxLife) discard();
            }
            case WALKING_AWAY -> {
                // The moment he's out of your sight, he's gone.
                if (!inSight) {
                    if (++outOfSight >= 2) discard();
                    return;
                }
                outOfSight = 0;
                if (!step(heading, 0.075) && ++stuck > 30) discard();
                lookBack(victim);
                if (walked > 40 || ++phaseTicks > 900) discard();
            }
            case LEADING -> leadTick(victim, dist, inSight);
            case ARRIVED -> {
                faceTowards(victim);
                if (++phaseTicks > 70 || (phaseTicks > 15 && !inSight)) {
                    if (inSight) HauntManager.teleportSound(victim, position());
                    discard();
                }
            }
            default -> discard();
        }
    }

    private void startWalkingAway(ServerPlayer victim) {
        gesturePhase = WALKING_AWAY;
        phaseTicks = outOfSight = stuck = 0;
        glanceBack = 24 + random.nextInt(30);
        Vec3 away = position().subtract(victim.position()).multiply(1, 0, 1);
        heading = (away.lengthSqr() < 1e-4 ? Vec3.directionFromRotation(0, getYRot() + 180f) : away.normalize())
                .yRot((random.nextFloat() - 0.5f) * 0.9f);
        entityData.set(LEAVING, true);
    }

    private void startLeading(ServerPlayer victim) {
        gesturePhase = LEADING;
        phaseTicks = outOfSight = stuck = waitTicks = 0;
        glanceBack = 60 + random.nextInt(60);
        leadGoal = besideTree(leadTree, victim);
        entityData.set(LEAVING, true);
    }

    /**
     * Leading you to his tree: walking ahead, faster when you come close (you never catch up), waiting, facing you and
     * beckoning again, when you fall behind. Lose him for too long and he's gone. At the tree, he stops.
     */
    private void leadTick(ServerPlayer victim, double dist, boolean inSight) {
        if (leadGoal == null || ++phaseTicks > 20 * 120) {
            discard();
            return;
        }
        double toGoal = Math.sqrt(Math.pow(leadGoal.x - getX(), 2) + Math.pow(leadGoal.z - getZ(), 2));
        if (toGoal < 1.3) {
            gesturePhase = ARRIVED;
            phaseTicks = 0;
            entityData.set(LEAVING, false);
            entityData.set(GESTURE, Gesture.NONE.ordinal());
            return;
        }
        if (!inSight) {
            if (++outOfSight > 200) discard(); // you lost him
        } else {
            outOfSight = 0;
        }
        boolean wait = dist > (waitTicks > 0 ? 18 : 26);
        if (wait) {
            // You've fallen behind: he turns and waits for you, beckoning.
            faceTowards(victim);
            entityData.set(LEAVING, false);
            entityData.set(GESTURE, Gesture.BECKON.ordinal());
            if (++waitTicks > 20 * 40) discard();
            return;
        }
        if (waitTicks > 0) {
            waitTicks = 0;
            entityData.set(LEAVING, true);
        }
        double speed = dist < 12 ? 0.26 : dist < 16 ? 0.17 : 0.11;
        if (!step(leadGoal.subtract(position()), speed) && ++stuck > 60) discard();
        lookBack(victim);
    }

    /** Walking away, he looks back over his shoulder at you (once; leading you, every so often). */
    private void lookBack(ServerPlayer victim) {
        float body = getYRot();
        float at = (float) (Mth.atan2(victim.getZ() - getZ(), victim.getX() - getX()) * (180.0 / Math.PI)) - 90f;
        int when = gesturePhase == LEADING ? phaseTicks % 200 : phaseTicks;
        // (as he turns to go his head stays on you a moment longer than the rest of him)
        boolean glancing = (when >= glanceBack && when < glanceBack + 35) || (gesturePhase == WALKING_AWAY && when < 12);
        float head = glancing ? body + Mth.clamp(Mth.wrapDegrees(at - body), -80f, 80f) : body;
        setYHeadRot(Mth.approachDegrees(getYHeadRot(), head, 9f));
    }

    /** Somewhere to stand beside the foot of his tree, on the side you'll come from. */
    @Nullable
    private Vec3 besideTree(@Nullable net.minecraft.core.BlockPos tree, ServerPlayer victim) {
        if (tree == null) return null;
        Vec3 toYou = victim.position().subtract(Vec3.atBottomCenterOf(tree)).multiply(1, 0, 1);
        toYou = toYou.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : toYou.normalize();
        for (float turn : new float[] {0.9f, -0.9f, 0.4f, -0.4f, 1.5f, -1.5f, 0f}) {
            Vec3 d = toYou.yRot(turn);
            double x = tree.getX() + 0.5 + d.x * 2.2, z = tree.getZ() + 0.5 + d.z * 2.2;
            Double y = groundAt(x, z, tree.getY());
            if (y != null && fits(x, y, z)) return new Vec3(x, y, z);
        }
        return Vec3.atBottomCenterOf(tree).add(toYou.scale(2.2));
    }

    /**
     * One step along {@code dir}, {@code speed} blocks: over the ground (up a block, or down a few), around trunks and
     * walls; facing the way he goes. False if there's no way on.
     */
    private boolean step(Vec3 dir, double speed) {
        Vec3 d = dir.multiply(1, 0, 1);
        if (d.lengthSqr() < 1e-6) return false;
        d = d.normalize();
        // He turns before he goes (he doesn't slide off sideways); and he gets going over a few steps, not all at once.
        if (tickCount - lastStep > 4) going = 0f;
        lastStep = tickCount;
        Vec3 toward = heading.lengthSqr() < 1e-6 ? d : heading;
        float off = Math.abs(Mth.wrapDegrees((float) (Mth.atan2(toward.z, toward.x) * (180.0 / Math.PI)) - 90f - getYRot()));
        boolean turningFirst = off > 55f;
        if (!turningFirst) going = Math.min(1f, going + 0.07f);
        double go = turningFirst ? 0.0 : speed * going * (off > 25f ? 0.6 : 1.0);
        for (float turn : new float[] {0f, 0.45f, -0.45f, 0.9f, -0.9f, 1.4f, -1.4f}) {
            Vec3 h = d.yRot(turn);
            // (is there a way on, a full step that way; then as much of it as he's up to)
            double nx = getX() + h.x * speed, nz = getZ() + h.z * speed;
            Double y = groundAt(nx, nz, getY());
            if (y == null || y - getY() > 1.05 || getY() - y > 3.5) continue;
            if (!fits(nx, y, nz)) continue;
            double mx = getX() + h.x * go, mz = getZ() + h.z * go;
            Double my = go >= speed ? y : groundAt(mx, mz, getY());
            if (my != null && Math.abs(my - getY()) <= 3.5 && fits(mx, my, mz)) setPos(mx, my, mz);
            walked += go;
            heading = heading.lengthSqr() < 1e-6 ? h : heading.add(h.subtract(heading).scale(0.25)).normalize();
            float yaw = (float) (Mth.atan2(heading.z, heading.x) * (180.0 / Math.PI)) - 90f;
            setYRot(Mth.approachDegrees(getYRot(), yaw, off > 60f ? 9f : off > 20f ? 7f : 5f));
            setYBodyRot(getYRot());
            setXRot(0f);
            stuck = 0;
            return true;
        }
        return false;
    }

    /** The ground at {@code (x, z)} near {@code around}: the top of something solid with room above it, or null. */
    @Nullable
    private Double groundAt(double x, double z, double around) {
        int top = Mth.floor(around) + 1;
        for (int y = top; y >= top - 4; y--) {
            net.minecraft.core.BlockPos at = net.minecraft.core.BlockPos.containing(x, y, z);
            if (!level().isLoaded(at)) return null;
            var below = level().getBlockState(at.below());
            var shape = below.getCollisionShape(level(), at.below());
            if (shape.isEmpty() || !below.getFluidState().isEmpty()) continue;
            if (!level().getBlockState(at).getCollisionShape(level(), at).isEmpty()) continue;
            return at.getY() - 1 + shape.max(net.minecraft.core.Direction.Axis.Y);
        }
        return null;
    }

    /** Room for him at {@code (x, y, z)}: his legs and body (his head goes through leaves, and he doesn't mind). */
    private boolean fits(double x, double y, double z) {
        return level().noCollision(this, new net.minecraft.world.phys.AABB(x - 0.28, y + 0.05, z - 0.28, x + 0.28, y + 2.3, z + 0.28));
    }

    /** Can they see him: in front of their eyes (not off at the edge), and not hidden behind anything. */
    private boolean inSightOf(ServerPlayer p) {
        Vec3 eye = p.getEyePosition();
        Vec3 look = p.getViewVector(1f);
        for (double h : new double[] {2.6, 1.4}) {
            Vec3 at = new Vec3(getX(), getY() + h, getZ());
            Vec3 to = at.subtract(eye);
            if (to.normalize().dot(look) < 0.6) continue;
            var hit = level().clip(new net.minecraft.world.level.ClipContext(eye, at, net.minecraft.world.level.ClipContext.Block.VISUAL,
                    net.minecraft.world.level.ClipContext.Fluid.NONE, p));
            if (hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS) return true;
        }
        return false;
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
        if (level().isClientSide) {
            clientMotion();
            return;
        }
        if (getHealth() < getMaxHealth()) setHealth(getMaxHealth()); // even if something writes his health directly
        if (tickCount % 30 == 5) com.faceless.world.Wards.ring((ServerLevel) level(), position()); // wind chimes know
        if (frozen) return; // (held where he is, for looking at: see /faceless him)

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

        if (gestureKind != Gesture.NONE) {
            gestureTick(victim);
            return;
        }
        if (hearing != null) {
            hearingTick(victim);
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
            // You got too close. He was never there.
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
                Him.add(victim, 2, "you held his gaze.");
                com.faceless.ai.Events.note(victim, "gaze", "they held your gaze");
            }
            if (stareTicks > stareLimit()) {
                long now = victim.getServer().overworld().getGameTime();
                if (Him.canTalk(victim, now) && random.nextInt(Him.tier(victim) == Him.Tier.HOSTILE ? 5 : 3) == 0) {
                    // Sometimes, instead, he speaks.
                    Him.startDialogue(victim);
                    discard();
                } else {
                    punishStare(victim);
                }
            }
        } else {
            if (seen && !fledCounted && victim.isSprinting()
                    && victim.getDeltaMovement().dot(victim.position().subtract(position())) > 0) {
                fledCounted = true;
                Him.add(victim, -1, "he watched you run.");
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
        if (!f.active || f.pendingExit != 0 || f.cornered) {
            discard();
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
            com.faceless.network.Net.send(victim, JumpscarePayload.now(stage)); // (he's right there: it's now)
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
        if (!level().isClientSide && source.getEntity() instanceof ServerPlayer attacker && isVictim(attacker)) {
            attacker.getData(ModAttachments.HAUNT).foughtHim++; // he remembers: the last trip ends on his tree
            com.faceless.haunt.HisHeart.struck(attacker);
            com.faceless.haunt.Obsession.refuse(attacker, 3); // (and if he loves them: that's a refusal, a hard one)
        }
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
            Him.add(attacker, -15, "you hurt him.");
            com.faceless.ai.Events.note(attacker, "hit", "they hit you");
            // You should not have touched him.
            if (stage >= 2) com.faceless.haunt.Impaling.jumpscare(attacker, stage + 1); // (hated: sometimes worse: see Impaling)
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
