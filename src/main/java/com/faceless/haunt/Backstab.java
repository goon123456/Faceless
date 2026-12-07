package com.faceless.haunt;

import com.faceless.Faceless;
import com.faceless.network.BackstabPayload;
import com.faceless.registry.ModItems;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3f;

/**
 * The knife, from behind: hit a player in the back with it and that's it. Both of you freeze, both of
 * you watch from beside the two of you (client/BackstabClient), and it goes in again and again
 * before you let them drop. Only if they can be hurt by you at all (PvP on, not on your team, not in
 * creative); a totem of undying still saves them.
 *
 * How it goes (client/BackstabPose draws all of it from these same ticks): a hand lands on their shoulder; one slow
 * stab, two quick ones close together, a breath, then the last, slow and deep, left in, and twisted. That's what
 * kills them.
 */
public final class Backstab {
    private Backstab() {}

    public static final ResourceKey<DamageType> BACKSTAB = ResourceKey.create(Registries.DAMAGE_TYPE, Faceless.id("backstab"));
    /** Ticks into the scene when the attacker's other hand lands on their shoulder (and grips). */
    public static final int GRIP = 9;
    /**
     * Ticks into the scene when the knife goes in: a slow first one, two quick, a pause, then the last, which stays in.
     * (Everything a client shows, arm, victim, camera, is timed by these, so the blade is in on the tick you hear it.)
     */
    public static final int[] STABS = {18, 29, 36, 52};
    /** The last stab's still in them: it's twisted, and that's what kills, on this tick. They drop. */
    public static final int KILL = 61;
    /** When the attacker gets their own eyes back. The victim keeps watching until their death screen. */
    public static final int LENGTH = 98;
    /** How high up their back each stab goes (a share of their height: it's underhand, low), so the blood's where the blade is. */
    private static final float[] HEIGHTS = {0.45f, 0.47f, 0.44f, 0.43f};

    private static final class Scene {
        /** A player with a knife, or one of his villagers. */
        final LivingEntity attacker;
        final LivingEntity victim;
        final Vec3 attackerAt, victimAt, behind;
        final float yaw;
        final boolean victimHadNoAi, attackerHadNoAi;
        int t;
        boolean killed;

        Scene(LivingEntity attacker, LivingEntity victim, Vec3 attackerAt, Vec3 victimAt, Vec3 behind, float yaw) {
            this.attacker = attacker;
            this.victim = victim;
            this.attackerAt = attackerAt;
            this.victimAt = victimAt;
            this.behind = behind;
            this.yaw = yaw;
            this.victimHadNoAi = victim instanceof Mob mob && mob.isNoAi();
            this.attackerHadNoAi = attacker instanceof Mob mob && mob.isNoAi();
        }

        ServerLevel level() {
            return (ServerLevel) attacker.level();
        }
    }

    private static final List<Scene> SCENES = new ArrayList<>();

    public static boolean inScene(LivingEntity e) {
        for (Scene s : SCENES) if (s.attacker == e || s.victim == e) return true;
        return false;
    }

    /** How many ticks into their scene this one is (either end of the knife), or -1 if they're not in one. */
    public static int sceneTick(LivingEntity e) {
        for (Scene s : SCENES) if (s.attacker == e || s.victim == e) return s.t;
        return -1;
    }

    // ================================================================ starting

    /** A hit with the knife: from behind, on a player who could be hurt by you, it's this instead. */
    public static void onAttack(AttackEntityEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer attacker)) return;
        if (inScene(attacker)) { // nothing else while it happens
            event.setCanceled(true);
            return;
        }
        if (!(event.getTarget() instanceof ServerPlayer victim) || !attacker.getMainHandItem().is(ModItems.KNIFE.get())) return;
        if (!Proxy.fromBehind(victim, attacker) || attacker.distanceTo(victim) > 3.6f || !possible(attacker, victim)) return;
        if (start(attacker, victim, false) == null) {
            event.setCanceled(true);
        }
    }

    /** Why it can't happen, or null if it can. */
    public static String whyNot(LivingEntity attacker, LivingEntity victim) {
        if (attacker == victim) return "They can't do it to themselves.";
        if (!attacker.isAlive() || !victim.isAlive()) return "Both of them have to be alive.";
        if (attacker.level() != victim.level()) return "They're not in the same place.";
        if (inScene(attacker) || inScene(victim)) return "One of them is already in it.";
        if (attacker.isSpectator() || attacker.isPassenger() || victim.isPassenger() || victim.isSleeping() || victim.isFallFlying()) {
            return "Not like this (riding, sleeping, flying, or spectating).";
        }
        if (victim instanceof ServerPlayer p) {
            if (p.isSpectator() || p.isCreative()) return p.getGameProfile().getName() + " can't be hurt (creative or spectator).";
            if (attacker instanceof ServerPlayer a && !a.canHarmPlayer(p)) return "They can't hurt each other (PvP is off, or the same team).";
        }
        return null;
    }

    private static boolean possible(LivingEntity attacker, LivingEntity victim) {
        return whyNot(attacker, victim) == null;
    }

    /**
     * Begins it: the attacker steps in right behind them (if there's room), both turned the same way.
     * Returns null if it started, or why it couldn't.
     */
    public static String start(LivingEntity attacker, LivingEntity victim, boolean anywhere) {
        String no = whyNot(attacker, victim);
        if (no != null) return no;
        Vec3 dir = attacker.position().subtract(victim.position()).multiply(1, 0, 1);
        if (anywhere && dir.lengthSqr() > 36) dir = Vec3.ZERO; // from a command, far away: just appear behind them
        if (dir.lengthSqr() < 1e-4) dir = Vec3.directionFromRotation(0, victim.getYHeadRot()).scale(-1);
        dir = dir.normalize();
        // Close enough for a hand on their shoulder, with room for the knife arm to swing: so far from their back,
        // however big they are. (A villager holds the knife out in front of their crossed arms: a little further back.)
        double reach = (attacker instanceof net.minecraft.world.entity.npc.Villager ? 0.6 : 0.55) + victim.getBbWidth() * 0.5;
        Vec3 spot = victim.position().add(dir.scale(reach));
        Vec3 attackerAt = attacker.level().noCollision(attacker, attacker.getBoundingBox().move(spot.subtract(attacker.position())))
                ? spot : null;
        if (attackerAt == null) {
            if (anywhere || attacker.distanceTo(victim) > 3.6f) return "There's no room behind them.";
            attackerAt = attacker.position();
        }
        float yaw = (float) Math.toDegrees(Math.atan2(dir.x, -dir.z)); // facing from the attacker toward the victim
        Scene s = new Scene(attacker, victim, attackerAt, victim.position(), dir, yaw);
        SCENES.add(s);
        hold(attacker, attackerAt, yaw, 20f, true);
        hold(victim, s.victimAt, yaw, 5f, true);
        for (LivingEntity e : new LivingEntity[] {attacker, victim}) {
            if (e instanceof Mob mob) {
                mob.getNavigation().stop();
                mob.setNoAi(true);
            }
        }
        send(s, new BackstabPayload(attacker.getId(), victim.getId(), true));
        return null;
    }

    // ================================================================ every tick

    public static void onServerTick(ServerTickEvent.Post event) {
        for (Iterator<Scene> it = SCENES.iterator(); it.hasNext(); ) {
            Scene s = it.next();
            s.t++;
            if ((s.attacker instanceof ServerPlayer ap && ap.hasDisconnected()) || s.attacker.isRemoved() || !s.attacker.isAlive()
                    || s.attacker.level() != s.victim.level()
                    || (s.victim instanceof ServerPlayer vp && vp.hasDisconnected()) || (!s.killed && !s.victim.isAlive())) {
                end(s);
                it.remove();
                continue;
            }
            hold(s.attacker, s.attackerAt, s.yaw, 20f, false);
            if (!s.killed) hold(s.victim, s.victimAt, s.yaw, 5f, false);
            if (s.t == GRIP) {
                // the hand on their shoulder: cloth, gripped
                s.level().playSound(null, s.victim.getX(), s.victim.getY() + s.victim.getBbHeight() * 0.78, s.victim.getZ(),
                        SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.8f, 0.6f);
            }
            for (int i = 0; i < STABS.length; i++) if (s.t == STABS[i]) stab(s, i);
            if (s.t == KILL) kill(s);
            // a totem saved them: it's over
            if (s.t >= LENGTH || (s.killed && s.victim.isAlive() && s.t > KILL + 4)) {
                end(s);
                it.remove();
            }
        }
    }

    /** Keep them exactly where they are (and the attacker's eyes on the back in front of them). */
    private static void hold(LivingEntity e, Vec3 at, float yaw, float pitch, boolean first) {
        e.setDeltaMovement(Vec3.ZERO);
        e.fallDistance = 0f;
        boolean moved = e.position().distanceToSqr(at) > 0.003;
        if (e instanceof ServerPlayer p) {
            if (first || moved || Math.abs(net.minecraft.util.Mth.wrapDegrees(p.getYRot() - yaw)) > 25f) {
                p.connection.teleport(at.x, at.y, at.z, yaw, pitch);
            }
            // (which way their body's turned is each game's own business while they're alive; but it's ours that the
            // body they leave falls from, and it must fall from how everyone saw them standing)
            p.setYBodyRot(yaw);
            p.yBodyRotO = yaw;
        } else {
            if (first || moved) e.moveTo(at.x, at.y, at.z, yaw, pitch);
            e.setYRot(yaw);
            e.setYHeadRot(yaw);
            e.setYBodyRot(yaw);
        }
    }

    /** Where the blade is: their back, on the attacker's side, {@code height} of the way up them. */
    private static Vec3 back(Scene s, float height) {
        LivingEntity v = s.victim;
        return v.position().add(s.behind.scale(v.getBbWidth() * 0.5)).add(0, v.getBbHeight() * height, 0);
    }

    private static DamageSource source(Scene s) {
        return new DamageSource(s.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(BACKSTAB), s.attacker);
    }

    /**
     * The knife goes in (the {@code i}th time). No swing is sent: everyone watching draws the arm from the scene's
     * own clock (client/BackstabPose), so the blade is in on this very tick, with the sound and the blood.
     */
    private static void stab(Scene s, int i) {
        ServerLevel level = s.level();
        LivingEntity v = s.victim;
        boolean last = i == STABS.length - 1, wild = i == 2;
        Vec3 back = back(s, HEIGHTS[i % HEIGHTS.length]);
        // the first clean, the third hard and careless, the last low and heavy
        float pitch = last ? 0.85f : (wild ? 1.3f : 1.12f) + v.getRandom().nextFloat() * 0.14f;
        level.playSound(null, back.x, back.y, back.z, SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, wild ? 1.15f : 1.0f, pitch);
        level.sendParticles(new DustParticleOptions(new Vector3f(0.42f, 0.02f, 0.03f), 0.9f),
                back.x, back.y, back.z, last ? 10 : wild ? 8 : 6, 0.08, 0.1, 0.08, 0);
        level.broadcastDamageEvent(v, source(s)); // they cry out (no damage yet: the last one's twist does it all)
    }

    /** The last one, still in them, is twisted: that's the end of them (unless a totem says otherwise). */
    private static void kill(Scene s) {
        ServerLevel level = s.level();
        LivingEntity v = s.victim;
        Vec3 back = back(s, HEIGHTS[HEIGHTS.length - 1]);
        level.playSound(null, back.x, back.y, back.z, SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 0.8f, 0.6f);
        level.playSound(null, back.x, back.y, back.z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 0.9f, 0.7f);
        level.sendParticles(new DustParticleOptions(new Vector3f(0.42f, 0.02f, 0.03f), 0.9f),
                back.x, back.y, back.z, 14, 0.08, 0.1, 0.08, 0);
        s.killed = true;
        v.invulnerableTime = 0;
        v.setYBodyRot(s.yaw);
        // One of his villagers: the death message names them ("stabbed in the back by Gideon"), just for that moment.
        boolean named = s.attacker instanceof net.minecraft.world.entity.npc.Villager vil && vil.getCustomName() == null;
        if (named) s.attacker.setCustomName(net.minecraft.network.chat.Component.literal(
                com.faceless.village.Villagers.soul((net.minecraft.world.entity.npc.Villager) s.attacker).name));
        // (a lot, but finite: twice Float.MAX_VALUE is infinity, and infinity minus infinity breaks the game's sums)
        v.hurt(source(s), 1.0e6f);
        if (named) s.attacker.setCustomName(null);
    }

    private static void end(Scene s) {
        send(s, new BackstabPayload(s.attacker.getId(), s.victim.getId(), false));
        if (s.victim instanceof Mob mob && mob.isAlive()) mob.setNoAi(s.victimHadNoAi);
        if (s.attacker instanceof Mob mob && mob.isAlive()) mob.setNoAi(s.attackerHadNoAi);
    }

    /** To everyone near enough to see it (only those whose game can hear it: never a stand-in without one). */
    private static void send(Scene s, BackstabPayload payload) {
        Vec3 at = s.victimAt;
        for (ServerPlayer p : s.level().players()) {
            if (p.hasDisconnected() || p.position().distanceToSqr(at) > 128 * 128) continue;
            if (p.connection.hasChannel(BackstabPayload.TYPE)) PacketDistributor.sendToPlayer(p, payload);
        }
    }

    // ================================================================ nothing else gets in the way

    /**
     * While it happens, nothing else hurts the one being stabbed. The one with the knife can be hurt (by anyone but
     * them): kill them before the last stab's twisted and it's over, and the one they had lives.
     */
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getSource().is(BACKSTAB)) return;
        LivingEntity hurt = event.getEntity();
        for (Scene s : SCENES) {
            if (s.victim == hurt) {
                event.setCanceled(true);
                return;
            }
            if (s.attacker == hurt) {
                if (event.getSource().getEntity() == s.victim) event.setCanceled(true);
                return;
            }
        }
    }

    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        for (Iterator<Scene> it = SCENES.iterator(); it.hasNext(); ) {
            Scene s = it.next();
            if (s.attacker == event.getEntity() || s.victim == event.getEntity()) {
                end(s);
                it.remove();
            }
        }
    }

    public static void onServerStopping() {
        SCENES.clear();
    }
}
