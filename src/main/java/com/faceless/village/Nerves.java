package com.faceless.village;

import com.faceless.entity.FacelessEntity;
import com.faceless.entity.ProxyEntity;
import com.faceless.haunt.HauntData;
import com.faceless.item.MaskItem;
import com.faceless.network.Net;
import com.faceless.network.VillagerMoodPayload;
import com.faceless.registry.ModAttachments;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.schedule.Activity;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * How frightened a villager is, and how it shows. Running from something, their arms go up; the first of them to see
 * him across the square stops dead and points before they run; one he's too close to, or one with nowhere left to go,
 * goes down on the ground with their arms over their head. The last few of a village you've emptied get on their
 * knees to you. Afterwards, and around anyone they've heard things about, they keep looking over their shoulder.
 *
 * Worked out here, a few times a second, for every ordinary villager near a player; everyone who can see them is told
 * (see client/VillagerPose, which is what it looks like). The ones on the ground, pointing or begging are held still.
 */
public final class Nerves {
    private Nerves() {}

    public static final int NONE = 0, NERVOUS = 1, PANIC = 2, COWER = 3, POINT = 4, BEG = 5;

    private static final class State {
        final Villager villager;
        int mood, target = -1;
        /** A pose they're held in (on the ground, pointing, begging) lasts at least until then. */
        long holdUntil;
        /** They don't stop to point again before this. */
        long pointAgain;
        /** When they were last running, and from what. */
        long panicked = Long.MIN_VALUE / 2;
        int ranFrom = -1;
        /** Where they were a second ago: have they got anywhere since? */
        double x, z;
        long sampled;
        boolean stuck;
        /** How they feel about the player nearest them (looked up once a second). */
        Bloodshed.Stance stance = Bloodshed.Stance.NONE;
        int stanceOf = -1;
        long stanceAt = Long.MIN_VALUE / 2;
        /** Frightened of this until then (see {@link #frighten}). */
        long afraidUntil;
        /** Keeping back from this one until then (see {@link #stepBack}). */
        long wary;
        int waryOf = -1;
        @Nullable LivingEntity afraidOf;
        /** Development: made to be how they are until then. */
        long forcedUntil;

        State(Villager v) {
            villager = v;
            x = v.getX();
            z = v.getZ();
        }
    }

    private static final Map<Integer, State> STATES = new HashMap<>();

    /** How one of them is right now (for the tests, and anything else that asks). */
    public static int mood(Villager v) {
        State s = STATES.get(v.getId());
        return s == null ? NONE : s.mood;
    }

    /**
     * They run from {@code from}, as if it had hurt them, for this long. (The game only lets a villager stay frightened
     * of something that has really just hit them: left to itself it calms them down again within a second. So we keep
     * reminding them until the time's up.)
     */
    public static void frighten(Villager v, LivingEntity from, int ticks) {
        if (!(v.level() instanceof ServerLevel level)) return;
        State s = STATES.get(v.getId());
        if (s == null || s.villager != v) {
            s = new State(v);
            STATES.put(v.getId(), s);
        }
        s.afraidUntil = level.getGameTime() + ticks;
        s.afraidOf = from;
        remind(s, ticks);
    }

    /** A few steps back from {@code p}, without taking their eyes off them: not frightened, exactly. */
    static void stepBack(Villager v, ServerPlayer p) {
        if (!(v.level() instanceof ServerLevel level) || v.isSleeping() || v.isTrading() || Captives.is(v)) return;
        State s = STATES.computeIfAbsent(v.getId(), id -> new State(v));
        if (s.villager != v) STATES.put(v.getId(), s = new State(v));
        if (s.mood > NERVOUS) return;
        s.wary = level.getGameTime() + 50;
        s.waryOf = p.getId();
        set(level, s, NERVOUS, p.getId());
        v.getLookControl().setLookAt(p, 30f, 30f);
        var to = net.minecraft.world.entity.ai.util.LandRandomPos.getPosAway(v, 7, 3, p.position());
        if (to != null) v.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new net.minecraft.world.entity.ai.memory.WalkTarget(to, 0.6f, 1));
    }

    private static void remind(State s, long left) {
        Villager v = s.villager;
        var brain = v.getBrain();
        if (!brain.hasMemoryValue(MemoryModuleType.HURT_BY)) brain.setMemoryWithExpiry(MemoryModuleType.HURT_BY, v.damageSources().generic(), left);
        if (s.afraidOf != null && s.afraidOf.isAlive() && brain.getMemory(MemoryModuleType.HURT_BY_ENTITY).orElse(null) != s.afraidOf) {
            brain.setMemoryWithExpiry(MemoryModuleType.HURT_BY_ENTITY, s.afraidOf, left);
        }
    }

    /** They stop and point at {@code at} for a moment (somebody they've been whispering about, say). */
    public static void point(Villager v, Entity at, int ticks) {
        if (!(v.level() instanceof ServerLevel level) || Villagers.soul(v).his() || v.isSleeping() || Captives.is(v)) return;
        State s = STATES.computeIfAbsent(v.getId(), id -> new State(v));
        if (s.mood == COWER || s.mood == BEG) return;
        long now = level.getGameTime();
        s.holdUntil = now + ticks;
        set(level, s, POINT, at.getId());
    }

    public static void onServerTick(ServerTickEvent.Post event) {
        for (ServerLevel level : event.getServer().getAllLevels()) {
            if (!level.players().isEmpty()) tick(level, level.getGameTime());
        }
        // (whoever's gone, or in a world with nobody in it)
        for (Iterator<State> it = STATES.values().iterator(); it.hasNext(); ) {
            Villager v = it.next().villager;
            if (v.isRemoved() || !v.isAlive() || !(v.level() instanceof ServerLevel l) || l.players().isEmpty()) it.remove();
        }
    }

    private static void tick(ServerLevel level, long now) {
        if (now % 5 == 0) {
            Set<Integer> done = new HashSet<>();
            for (ServerPlayer p : level.players()) {
                if (p.isSpectator()) continue;
                for (Villager v : level.getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(48), Villager::isAlive)) {
                    if (!done.add(v.getId())) continue;
                    State s = STATES.computeIfAbsent(v.getId(), id -> new State(v));
                    if (s.villager != v) { // (another villager under an old number)
                        s = new State(v);
                        STATES.put(v.getId(), s);
                    }
                    decide(level, v, s, now);
                    if (now % 100 == 0 && s.mood != NONE) tell(level, s); // (in case anyone missed it)
                }
            }
        }
        for (State s : STATES.values()) {
            Villager v = s.villager;
            if (v.level() != level || v.isNoAi()) continue;
            // still frightened
            if (now < s.afraidUntil) remind(s, s.afraidUntil - now);
            else s.afraidOf = null;
            // held where they are
            if (!(s.mood == COWER || s.mood == POINT || s.mood == BEG)) continue;
            v.getNavigation().stop();
            v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            v.setDeltaMovement(0, v.getDeltaMovement().y, 0);
            if (s.mood != COWER && level.getEntity(s.target) instanceof Entity e) v.getLookControl().setLookAt(e, 30f, 30f);
        }
    }

    private static void decide(ServerLevel level, Villager v, State s, long now) {
        // have they got anywhere in the last second?
        if (now - s.sampled >= 20) {
            double dx = v.getX() - s.x, dz = v.getZ() - s.z;
            s.stuck = dx * dx + dz * dz < 1.0;
            s.x = v.getX();
            s.z = v.getZ();
            s.sampled = now;
        }
        if (now < s.forcedUntil) return;
        VillagerSoul soul = Villagers.soul(v);
        if (soul.his() || v.isSleeping()) {
            set(level, s, NONE, -1);
            return;
        }
        if (Captives.is(v)) {
            captive(level, v, s);
            return;
        }
        boolean held = now < s.holdUntil && (s.mood == COWER || s.mood == POINT || s.mood == BEG);
        // hit while they were begging: down they go
        if (s.mood == BEG && v.hurtTime > 0) {
            s.holdUntil = now + 70;
            set(level, s, COWER, s.target);
            return;
        }
        if (held) {
            // (nothing left to point at: they don't stand there pointing at it)
            if (s.mood == POINT && !(level.getEntity(s.target) instanceof Entity e && e.isAlive())) s.holdUntil = now;
            else return;
        }

        // the nearest player they could be afraid of, and what they think of them
        ServerPlayer near = null;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || p.isCreative() || p.distanceToSqr(v) > 8 * 8) continue;
            if (near == null || p.distanceToSqr(v) < near.distanceToSqr(v)) near = p;
        }
        Bloodshed.Stance stance = Bloodshed.Stance.NONE;
        if (near != null) {
            if (s.stanceOf != near.getId() || now - s.stanceAt >= 20) {
                s.stance = Bloodshed.view(near, v, soul).stance();
                s.stanceOf = near.getId();
                s.stanceAt = now;
            }
            stance = s.stance;
        }
        // the last of a village you've killed: on their knees
        if (near != null && stance == Bloodshed.Stance.BEG && near.distanceToSqr(v) < 6 * 6 && v.hasLineOfSight(near)) {
            s.holdUntil = now + 40;
            set(level, s, BEG, near.getId());
            return;
        }

        var brain = v.getBrain();
        boolean afraid = now < s.afraidUntil;
        if (afraid || brain.isActive(Activity.PANIC)) {
            LivingEntity threat = afraid && s.afraidOf != null ? s.afraidOf : brain.getMemory(MemoryModuleType.HURT_BY_ENTITY).orElse(null);
            if (threat == null) threat = brain.getMemory(MemoryModuleType.NEAREST_HOSTILE).orElse(null);
            s.panicked = now;
            s.ranFrom = threat == null ? -1 : threat.getId();
            if (threat instanceof FacelessEntity) {
                // (whichever of him they can see nearest, not just the one they were last told about)
                FacelessEntity him = seen(level, v);
                if (him != null) {
                    double dist = v.distanceTo(him);
                    s.ranFrom = him.getId();
                    // too close to him: their legs go (and they don't get up while he's still standing there)
                    if (dist < (s.mood == COWER ? 13 : 9) && (v.isBaby() || chance(v, 1, 0.65f))) {
                        s.holdUntil = now + 60;
                        set(level, s, COWER, him.getId());
                        return;
                    }
                    // across the square: they stop, and point, and then they run
                    if (dist >= 9 && !v.isBaby() && now >= s.pointAgain && chance(v, 2, 0.6f)) {
                        s.holdUntil = now + 34;
                        s.pointAgain = now + 20 * 40;
                        set(level, s, POINT, him.getId());
                        return;
                    }
                    // away from him, not just anywhere
                    if (!brain.hasMemoryValue(MemoryModuleType.WALK_TARGET)) {
                        net.minecraft.world.phys.Vec3 to = net.minecraft.world.entity.ai.util.LandRandomPos.getPosAway(v, 16, 7, him.position());
                        if (to != null) brain.setMemory(MemoryModuleType.WALK_TARGET, new net.minecraft.world.entity.ai.memory.WalkTarget(to, 0.75f, 1));
                    }
                }
            } else if (threat != null && threat.isAlive() && s.stuck && v.distanceToSqr(threat) < (v.isBaby() ? 5 * 5 : 3.6 * 3.6)) {
                // nowhere left to go
                s.holdUntil = now + 50;
                set(level, s, COWER, threat.getId());
                return;
            }
            set(level, s, PANIC, s.ranFrom);
            return;
        }

        // it's over, for now: they keep looking back at where it was
        if (now - s.panicked < 20 * 20) {
            set(level, s, NERVOUS, s.ranFrom);
            return;
        }
        if (now < s.wary) {
            set(level, s, NERVOUS, s.waryOf);
            return;
        }
        // somebody they've heard things about, or who's laid hands on them before
        if (near != null && !v.isTrading() && v.hasLineOfSight(near)) {
            HauntData d = near.getData(ModAttachments.HAUNT);
            boolean wary = Villagers.suspicion(d) >= 1 || stance == Bloodshed.Stance.HIT
                    || (stance == Bloodshed.Stance.RUMOUR && near.distanceToSqr(v) < 5 * 5);
            if (wary) {
                set(level, s, NERVOUS, near.getId());
                return;
            }
        }
        set(level, s, NONE, -1);
    }

    /** Him, where this villager can see him (the nearest, if there's more than one of him about). */
    @Nullable
    private static FacelessEntity seen(ServerLevel level, Villager v) {
        FacelessEntity best = null;
        for (FacelessEntity f : level.getEntitiesOfClass(FacelessEntity.class, v.getBoundingBox().inflate(48),
                f -> f.isAlive() && !f.isCameraOnly())) {
            if ((best == null || f.distanceToSqr(v) < best.distanceToSqr(v)) && v.hasLineOfSight(f)) best = f;
        }
        return best;
    }

    /** In the cage: on the ground when one of his is near, begging anyone else who comes, and never easy. */
    private static void captive(ServerLevel level, Villager v, State s) {
        ProxyEntity keeper = null;
        for (ProxyEntity e : level.getEntitiesOfClass(ProxyEntity.class, v.getBoundingBox().inflate(7), ProxyEntity::isAlive)) {
            if (keeper == null || e.distanceToSqr(v) < keeper.distanceToSqr(v)) keeper = e;
        }
        if (keeper != null) {
            set(level, s, COWER, keeper.getId());
            return;
        }
        ServerPlayer near = null;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || p.distanceToSqr(v) > 7 * 7) continue;
            if (near == null || p.distanceToSqr(v) < near.distanceToSqr(v)) near = p;
        }
        if (near == null) {
            set(level, s, NERVOUS, -1);
        } else if (near.getData(ModAttachments.HAUNT).proxy && MaskItem.wearing(near)) {
            set(level, s, COWER, near.getId()); // (one of them, to look at)
        } else {
            set(level, s, BEG, near.getId());
        }
    }

    /** The same answer every time for the same villager: who's the kind to point, who's the kind to fall down. */
    private static boolean chance(Villager v, int salt, float odds) {
        long h = v.getUUID().getLeastSignificantBits() * 0x9E3779B97F4A7C15L + salt * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 29;
        return ((h >>> 8) & 0xFFFF) / 65536f < odds;
    }

    private static void set(ServerLevel level, State s, int mood, int target) {
        if (mood == NONE || (mood == NERVOUS && target < 0)) target = -1;
        if (s.mood == mood && s.target == target) return;
        s.mood = mood;
        s.target = target;
        tell(level, s);
    }

    private static void tell(ServerLevel level, State s) {
        VillagerMoodPayload payload = new VillagerMoodPayload(s.villager.getId(), s.mood, s.target);
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(s.villager) < 96 * 96) Net.send(p, payload);
        }
    }

    /** Somebody's just come into sight of one of them: they're told how they are. */
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (!(event.getTarget() instanceof Villager v) || !(event.getEntity() instanceof ServerPlayer p)) return;
        State s = STATES.get(v.getId());
        if (s != null && s.villager == v && s.mood != NONE) Net.send(p, new VillagerMoodPayload(v.getId(), s.mood, s.target));
    }

    /** Development: this villager is made to be {@code mood} about {@code what} for a while, whatever's really going on. */
    public static int force(Villager v, int mood, @Nullable Entity what, int ticks) {
        if (!(v.level() instanceof ServerLevel level) || mood < NONE || mood > BEG) return 0;
        State s = STATES.computeIfAbsent(v.getId(), id -> new State(v));
        s.forcedUntil = level.getGameTime() + ticks;
        s.holdUntil = s.forcedUntil;
        if (mood == PANIC && what instanceof LivingEntity from) frighten(v, from, ticks);
        set(level, s, mood, what == null ? -1 : what.getId());
        return 1;
    }
}
