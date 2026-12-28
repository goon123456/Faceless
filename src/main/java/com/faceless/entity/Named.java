package com.faceless.entity;

import com.faceless.Faceless;
import com.faceless.death.Bleeding;
import com.faceless.haunt.NamedProxies;
import com.faceless.haunt.Partners;
import com.faceless.network.MindPayload;
import com.faceless.network.Net;
import com.faceless.registry.ModSounds;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.CatVariant;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.Vec3;

/**
 * What one of the named ones (entity/NamedProxy) keeps in its head, and what it does in a fight. An ordinary one of his
 * people has none of this.
 *
 * <p>Each does a couple of these. LUNGE: throws itself at you from a few steps off. DOUBLE: a second blow straight
 * after the first. NO_PAIN: can't be knocked back. RAGE: nearly dead, it gets faster and hits harder. BLINK: gone, and
 * behind you. DISARM: knocks what you're holding out of your hand. HIT_RUN: backs off after a blow, then comes again.
 * BLEED: you go on losing blood after. LEECH: your blood mends it. BLIND, SLOW, POISON, FIRE: what a blow leaves you
 * with. PULL: hauls you to it across the ground. SHOOT: a gun, from a distance. STALK: stands and watches a while before
 * it comes. PET: has a cat with it. STATIC: your screen goes while it's near. HEAVY: sends you flying, and a shield's no
 * use.
 */
public final class Named {
    public static final int LUNGE = 1, DOUBLE = 1 << 1, NO_PAIN = 1 << 2, RAGE = 1 << 3, BLINK = 1 << 4, DISARM = 1 << 5, HIT_RUN = 1 << 6,
            BLEED = 1 << 7, LEECH = 1 << 8, BLIND = 1 << 9, SLOW = 1 << 10, POISON = 1 << 11, PULL = 1 << 12, SHOOT = 1 << 13, FIRE = 1 << 14,
            STALK = 1 << 15, PET = 1 << 16, STATIC = 1 << 17, HEAVY = 1 << 18;

    private static final ResourceLocation RAGE_SPEED = Faceless.id("named_rage");

    private final ProxyEntity me;
    public final NamedProxy who;
    private final ServerBossEvent bar;
    /** Counted by their own ticks while they're up and thinking; everything below is against it. */
    private int age;
    private int lunging, nextLunge = 20, secondAt, nextBlink = 40, nextPull = 30, nextShot = 30, nextStatic = 40, nextDisarm, nextBlind;
    /** When they'll next be heard (0: not decided yet), and how long the lighter's lit. */
    private int nextTell, litUntil;
    private int fleeUntil, watchUntil, lastWatch = -100000, alone, bleedLeft, petHurtSeen;
    private boolean raging, said, hadTarget;
    /** Who they were sent for (they keep after that one), their cat, and who's bleeding from them. */
    @Nullable
    private UUID hunted, pet, bleeding;
    /** On a job with one of his players (haunt/Partners): who; told to wait here; and whether they've met yet. */
    @Nullable
    private UUID partner;
    private boolean waiting, met;
    /** Going back to the trees, by when (0: they're not); how long that player's been gone; after the same target since when; how often that player's hit them, and when last. */
    private int homeBy, partnerGone, targetSince, struck, struckAt = -100000;
    @Nullable
    private LivingEntity lastTarget;
    /** Someone's talking to them (haunt/NamedTalk): they stand and face that one, till then. And when they'll next say something nobody asked for. */
    @Nullable
    private UUID facing;
    private int faceUntil, nextRemark = 20 * 100;

    /** Why they're with someone who's not on a job with them: come to see them; to help them; or sent to kill them, and not going to. */
    public enum Why { VISIT, HELP, SENT }

    /** Here for somebody of their own accord (haunt/Bonds): why, and how long they can stay. */
    @Nullable
    private Why company;
    private int stayUntil;
    /** What's been said to them has got to them: they stand there, till then. And when they last stopped to hear anyone out. */
    private int doubtUntil, heardAt = -100000, chances, chanceAt = -100000;
    /** In the middle of something with another of them (haunt/Scenes). */
    @Nullable
    private ProxyEntity parley;
    private int parleyUntil;
    /** Where the one they've come to see was, and since when they've been there. */
    private double stillX, stillZ;
    private int stillSince;
    /** What they've set out to do, a thing at a time; what they're carrying besides what they fight with; and how near they like to be (-1: closer; 1: further off). */
    final Errand errand;
    final List<ItemStack> pocket = new java.util.ArrayList<>();
    int gap;
    /** Where they were told to stay (and whether to stand guard there); sat down because they wanted to; and not picking any fights, till then. */
    @Nullable
    Vec3 spot;
    private boolean guarding, sat;
    /** Living at home, with the others (haunt/Homes); and one that was, when this bit of the world was put away. */
    @Nullable
    private AtHome home;
    private boolean wasHome;
    private int peaceful;

    Named(ProxyEntity me, NamedProxy who) {
        this.me = me;
        this.who = who;
        this.errand = new Errand(me, this);
        this.bar = new ServerBossEvent(Component.literal(who.name), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS);
    }

    public boolean raging() {
        return raging;
    }

    /** They're after this one, and go on being after them for as long as that one's anywhere near. */
    public void hunt(ServerPlayer p) {
        hunted = p.getUUID();
        if (me.wants(p) && me.canAttack(p)) me.setTarget(p);
    }

    boolean fleeing() {
        return fleeUntil > age;
    }

    boolean watching(LivingEntity t) {
        return watchUntil > age && me.hurtTime == 0 && me.distanceToSqr(t) > 7 * 7;
    }

    /** Stood watching, or backing off: not the moment to go straight at them (see ProxyEntity.press). */
    boolean holding() {
        LivingEntity t = me.getTarget();
        return parleying() || t != null && (fleeing() || watching(t) || doubting());
    }

    /** They've stopped, to hear someone out or because of what they've heard. */
    public boolean listening() {
        return doubting();
    }

    boolean doubting() {
        return doubtUntil > age;
    }

    /** They stop, for this long, with what's been said going round in their head (0: that's over). */
    public void hesitate(int ticks) {
        doubtUntil = ticks == 0 ? 0 : Math.max(doubtUntil, age + ticks);
        if (ticks > 0) {
            lunging = 0;
            secondAt = 0;
        }
    }

    /** Someone they've come to kill has started talking to them: they'll hear the first of it, the once. */
    public void listen() {
        if (age - heardAt > 20 * 90) hesitate(110);
        heardAt = age;
    }

    /**
     * Someone they've come to kill is about to say something: they wait to hear it, twice (or as often as it likes, once
     * it's started getting through: {@code swayed}). Nobody could get a word out otherwise.
     */
    public void awaits(boolean swayed) {
        if (age - chanceAt > 20 * 90) chances = 2;
        if (!swayed && chances-- <= 0) return;
        chanceAt = age;
        hesitate(20 * 16);
    }

    /** It's been said (or it hasn't): they'll wait no longer than it takes to think about it. */
    public void heardOut() {
        doubtUntil = Math.min(doubtUntil, age + 80);
    }

    /** They and this other one of them turn to each other. */
    public void parley(ProxyEntity other, int ticks) {
        parley = other;
        parleyUntil = age + ticks;
        lunging = 0;
        secondAt = 0;
        me.setDoing(ProxyEntity.NOTHING); // (up on their feet)
        me.getNavigation().stop();
    }

    public void parleyOver() {
        parley = null;
        parleyUntil = 0;
    }

    public boolean parleying() {
        return parley != null && parleyUntil > age && parley.isAlive() && !parley.isRemoved();
    }

    /** A shield's no use against the heavy ones, a lunge, or one that's lost its temper. */
    boolean breaksShield() {
        return who.has(HEAVY) || lunging > 0 || raging;
    }

    void onHurt(DamageSource source) {
        watchUntil = 0; // (that's the watching done with)
        if (doubting() && source.getEntity() instanceof ServerPlayer p) {
            doubtUntil = 0; // (and the listening)
            com.faceless.haunt.Bonds.struckListening(p, who);
        }
        if (home != null && source.getEntity() instanceof ServerPlayer p) com.faceless.haunt.Homes.struck(me, p);
    }

    /** At home, or out for a walk from there; or null. */
    @Nullable
    public AtHome home() {
        return home;
    }

    /** This is where they are now, and they've nowhere to be. */
    public void settle(AtHome h) {
        home = h;
        hunted = null;
        said = true; // (nobody's come for anybody)
        me.getNavigation().setMaxVisitedNodesMultiplier(AtHome.THOROUGH);
    }

    /** Off from there: sent somewhere, or with somebody. */
    void leaveHome() {
        if (home == null) return;
        home.rise(me);
        home = null;
        me.getNavigation().resetMaxVisitedNodesMultiplier();
        com.faceless.haunt.Homes.gone(me);
    }

    /** Back into the trees with nobody any the wiser, and it's written down how they were. */
    public void slipAway() {
        if (me.level() instanceof ServerLevel level) quit(level, true);
    }

    // ---- every tick

    void tick() {
        if (!(me.level() instanceof ServerLevel level)) return;
        age++;
        if (wasHome) {
            quit(level, true); // (whoever's home is seen to again when there's somebody near it)
            return;
        }
        if ((age == 1 || age % 100 == 0) && !NamedProxies.keep(me, who)) {
            quit(level, false); // (the world's already seen the last of this one, or there's another of them about)
            return;
        }
        tell(level);
        LivingEntity t = me.getTarget();
        if (t != null && (!t.isAlive() || t.level() != level)) t = null;
        if (t == null && faceUntil > age && facing != null && level.getPlayerByUUID(facing) instanceof ServerPlayer p) {
            me.getLookControl().setLookAt(p, 30f, 30f);
            if (!tame()) me.getNavigation().stop();
        }
        if (tame()) {
            if (partnerTick(level, t)) return;
            t = me.getTarget();
        }
        if (age % 5 == 0) bar(level, t);
        if (t != null && !hadTarget) noticed(t);
        hadTarget = t != null;
        if (age % 10 == 0 && pet != null) pet(level);
        if (age % 20 == 0) {
            if (t == null) t = again(level);
            if (leaving(level, t)) return;
            bleed(level);
        }
        if (!raging && who.has(RAGE) && me.getHealth() < me.getMaxHealth() * 0.35f) enrage(level);
        if (who.has(FIRE) && me.isOnFire()) me.clearFire();
        if (t == null || me.sorry()) {
            lunging = 0;
            secondAt = 0;
            return;
        }
        fight(level, t);
    }

    /** You hear who it is before you see them: Toby's neck, Firebrand's lighter, Masky's pipe along the ground. (Clockwork's ticking is client/Following.) */
    private void tell(ServerLevel level) {
        RandomSource r = me.getRandom();
        if (litUntil > age && age % 3 == 0) {
            Vec3 hand = me.position().add(Vec3.directionFromRotation(0, me.yBodyRot).scale(0.45)).add(Vec3.directionFromRotation(0, me.yBodyRot + 90).scale(0.3)).add(0, 1.15 * me.getScale(), 0);
            level.sendParticles(ParticleTypes.SMALL_FLAME, hand.x, hand.y, hand.z, 1, 0.01, 0.01, 0.01, 0);
        }
        if (age < nextTell) return;
        boolean first = nextTell == 0, indoors = home != null && home.mode != AtHome.Mode.OUT;
        int least = switch (who) {
            case PERSOLUS -> 100;
            case DEADHEAD, MASKY -> 140;
            case TOBY, EYELESS_JACK -> 160;
            case FIREBRAND, ANN, XVIRUS -> 240;
            case CURSOR, PUPPETEER -> 320;
            case LAUGHING_JACK, NINA, JEFF, JUDGE, OBSERVER -> 500;
            default -> 0;
        };
        if (least == 0) {
            nextTell = Integer.MAX_VALUE;
            return;
        }
        nextTell = age + (first ? 40 + r.nextInt(100) : least + r.nextInt(least * 2));
        if (first || me.isSleeping() || me.isNoAi() || parleying() || faceUntil > age || doubting()) return; // (not over the top of what's being said)
        switch (who) {
            case TOBY -> heard(level, ModSounds.NECK_CRACK, 0, 0.7f);
            case FIREBRAND -> {
                heard(level, ModSounds.LIGHTER, -0.4, 0.8f);
                litUntil = age + 24;
            }
            // (over 1: how far it carries)
            case LAUGHING_JACK -> heard(level, ModSounds.JACK_LAUGH, 0, indoors || tame() ? 0.7f : 3f);
            case NINA -> heard(level, ModSounds.NINA_GIGGLE, 0, indoors || tame() ? 0.6f : 2f);
            case JEFF -> heard(level, ModSounds.JEFF_LAUGH, 0, indoors || tame() ? 0.6f : 1.3f);
            case EYELESS_JACK -> heard(level, ModSounds.JACK_BREATH, 0, 0.7f);
            case XVIRUS -> heard(level, ModSounds.XVIRUS_COUGH, 0, 0.8f);
            case CURSOR -> heard(level, ModSounds.CURSOR_GLITCH, 0, 0.8f);
            case PUPPETEER -> heard(level, ModSounds.PUPPETEER_STRINGS, 0, 0.8f);
            case ANN -> heard(level, ModSounds.ANN_SHEARS, -0.5, 0.7f);
            // what they drag, or lean on: only on the move, and not across the floor at home
            case MASKY, DEADHEAD, PERSOLUS, JUDGE -> {
                if (indoors || !me.getNavigation().isInProgress()) {
                    nextTell = age + 20;
                    return;
                }
                heard(level, who == NamedProxy.MASKY ? ModSounds.MASKY_PIPE : who == NamedProxy.DEADHEAD ? ModSounds.DEADHEAD_CHAIN
                        : who == NamedProxy.JUDGE ? ModSounds.JUDGE_SWORD : ModSounds.PERSOLUS_STICK, -me.getEyeHeight() + 0.1, 0.9f);
            }
            // (it's you they take a picture of)
            case OBSERVER -> {
                Player p = level.getNearestPlayer(me, 24);
                if (p == null || p.isSpectator() || !me.hasLineOfSight(p)) {
                    nextTell = age + 40;
                    return;
                }
                me.getLookControl().setLookAt(p, 60f, 60f);
                heard(level, ModSounds.OBSERVER_CAMERA, -0.2, 1.4f);
            }
            default -> { }
        }
    }

    private void heard(ServerLevel level, net.neoforged.neoforge.registries.DeferredHolder<net.minecraft.sounds.SoundEvent, net.minecraft.sounds.SoundEvent> sound, double up, float loud) {
        level.playSound(null, me.getX(), me.getEyeY() + up, me.getZ(), sound.get(), SoundSource.HOSTILE, loud, 0.95f + me.getRandom().nextFloat() * 0.08f);
    }

    private void fight(ServerLevel level, LivingEntity t) {
        RandomSource r = me.getRandom();
        double d = me.distanceTo(t);
        if (watchUntil > age && d <= 7) watchUntil = 0; // (you walked up to it)
        if (lunging > 0) {
            // in the air: whoever they come down on gets all of it
            lunging--;
            me.fallDistance = 0f;
            if (me.getBoundingBox().inflate(0.45).intersects(t.getBoundingBox())) {
                lunging = 0;
                me.swing(InteractionHand.MAIN_HAND);
                if (strike(t, 1.25f, 0.6f, false)) t.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 1));
                me.setDeltaMovement(me.getDeltaMovement().multiply(0.3, 1.0, 0.3));
            } else if (me.onGround() && lunging < 12) {
                lunging = 0;
            }
            return;
        }
        if (secondAt > 0 && age >= secondAt) {
            secondAt = 0;
            if (d < 3.4 && me.hasLineOfSight(t)) {
                me.swing(me.getOffhandItem().isEmpty() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND);
                strike(t, 0.6f, 0f, true);
            }
        }
        if (holding()) return;
        if (who.has(LUNGE) && age >= nextLunge && me.onGround() && d >= 4 && d <= 9 && Math.abs(t.getY() - me.getY()) < 2.5 && me.hasLineOfSight(t)) {
            nextLunge = age + 120 + r.nextInt(60);
            lunging = 20;
            Vec3 flat = new Vec3(t.getX() - me.getX(), 0, t.getZ() - me.getZ());
            double far = Math.max(flat.length(), 0.01), v = Mth.clamp(far / 4.9, 0.8, 1.8);
            me.setDeltaMovement(flat.x / far * v, 0.42 + Mth.clamp((t.getY() - me.getY()) * 0.08, 0, 0.2), flat.z / far * v);
            me.hasImpulse = true;
            me.getNavigation().stop();
            me.getLookControl().setLookAt(t, 30f, 30f);
            level.playSound(null, me.blockPosition(), ModSounds.KNIFE_SWING.get(), SoundSource.HOSTILE, 0.9f, 0.7f);
            return;
        }
        if (who.has(BLINK) && age >= nextBlink && d > 5 && d < 28) {
            nextBlink = age + 140 + r.nextInt(80);
            blink(level, t);
        }
        if (who.has(PULL) && age >= nextPull && d > 5 && d < 16 && me.hasLineOfSight(t)) {
            nextPull = age + 160 + r.nextInt(60);
            pull(level, t, d);
        }
        if (who.has(SHOOT) && age >= nextShot && d > 5 && d < 30 && me.hasLineOfSight(t)) {
            nextShot = age + 50 + r.nextInt(30);
            shoot(level, t, d);
        }
        if (who.has(STATIC) && age >= nextStatic && d < 20 && t instanceof ServerPlayer p) {
            nextStatic = age + 120 + r.nextInt(80);
            Net.send(p, new MindPayload(MindPayload.FLICKER, 24 + r.nextInt(16)));
        }
    }

    /** A blow: exactly what they're down for (never mind what's in their hand), times {@code mult}. */
    boolean strike(Entity target, float mult, float knock, boolean again) {
        float dmg = who.damage * mult * (raging ? 1.3f : 1f);
        DamageSource src = me.damageSources().mobAttack(me);
        if (again) target.invulnerableTime = 0; // (the second one lands too)
        if (!target.hurt(src, dmg)) return false;
        if (target instanceof LivingEntity le) {
            float extra = Math.max(knock, who.has(HEAVY) ? 0.7f : 0f);
            if (extra > 0f) {
                float yaw = me.getYRot() * Mth.DEG_TO_RAD;
                le.knockback(extra, Mth.sin(yaw), -Mth.cos(yaw));
                me.setDeltaMovement(me.getDeltaMovement().multiply(0.6, 1.0, 0.6));
            }
            landed(le, dmg, again);
        }
        if (me.level() instanceof ServerLevel sl) EnchantmentHelper.doPostAttackEffects(sl, target, src);
        me.setLastHurtMob(target);
        return true;
    }

    private void landed(LivingEntity le, float dmg, boolean again) {
        if (who.has(DOUBLE) && !again) secondAt = age + 9;
        if (who.has(BLEED)) {
            bleeding = le.getUUID();
            bleedLeft = 6;
        }
        if (who.has(LEECH)) me.heal(dmg * 0.5f);
        if (who.has(BLIND) && age >= nextBlind) {
            nextBlind = age + 200;
            le.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 50, 0));
        }
        if (who.has(SLOW)) le.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 80, 1));
        if (who.has(POISON)) le.addEffect(new MobEffectInstance(MobEffects.POISON, 100, 1));
        if (who.has(FIRE)) le.igniteForSeconds(4f);
        if (who.has(DISARM) && age >= nextDisarm && le instanceof ServerPlayer p && me.getRandom().nextInt(3) == 0) {
            ItemStack held = p.getMainHandItem();
            if (!held.isEmpty()) {
                nextDisarm = age + 300;
                p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                ItemEntity dropped = p.drop(held, true, false);
                if (dropped != null) dropped.setPickUpDelay(40);
            }
        }
        // (the ones who hit twice back off after the second)
        if (who.has(HIT_RUN) && (again || !who.has(DOUBLE))) fleeUntil = age + 50;
    }

    /** Still bleeding from the last one: half a heart a second, for a few seconds. It won't finish you by itself. */
    private void bleed(ServerLevel level) {
        if (bleeding == null) return;
        Entity e = level.getEntity(bleeding);
        if (bleedLeft-- <= 0 || !(e instanceof LivingEntity le) || !le.isAlive() || le instanceof Player p && p.getAbilities().invulnerable) {
            bleeding = null;
            return;
        }
        if (le.getHealth() > 2f) {
            le.setHealth(le.getHealth() - 1f);
            level.broadcastDamageEvent(le, level.damageSources().generic());
        }
        Bleeding.drip(level, le.position().add(0, le.getBbHeight() * 0.6, 0), me.getRandom());
    }

    private void enrage(ServerLevel level) {
        raging = true;
        fast();
        level.sendParticles(ParticleTypes.ANGRY_VILLAGER, me.getX(), me.getEyeY() + 0.3, me.getZ(), 8, 0.3, 0.2, 0.3, 0);
    }

    private void fast() {
        var speed = me.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null && !speed.hasModifier(RAGE_SPEED)) {
            speed.addTransientModifier(new AttributeModifier(RAGE_SPEED, 0.12, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    /** Gone from where it stood, and behind you. */
    private void blink(ServerLevel level, LivingEntity t) {
        RandomSource r = me.getRandom();
        Vec3 look = t.getViewVector(1f), back = new Vec3(-look.x, 0, -look.z);
        back = back.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : back.normalize();
        for (int i = 0; i < 10; i++) {
            Vec3 way = i == 0 ? back : back.yRot((r.nextFloat() - 0.5f) * 140f * Mth.DEG_TO_RAD);
            double far = 2.5 + r.nextDouble() * 1.5;
            BlockPos base = BlockPos.containing(t.getX() + way.x * far, t.getY() + 0.5, t.getZ() + way.z * far);
            for (int dy : new int[]{0, 1, -1, 2, -2}) {
                BlockPos q = base.above(dy);
                if (!stands(level, q) || com.faceless.world.Wards.covers(level, q)) continue;
                level.sendParticles(ParticleTypes.LARGE_SMOKE, me.getX(), me.getY() + 1, me.getZ(), 12, 0.25, 0.5, 0.25, 0.01);
                me.teleportTo(q.getX() + 0.5, q.getY(), q.getZ() + 0.5);
                me.getNavigation().stop();
                me.getLookControl().setLookAt(t, 60f, 60f);
                level.sendParticles(ParticleTypes.LARGE_SMOKE, me.getX(), me.getY() + 1, me.getZ(), 8, 0.25, 0.5, 0.25, 0.01);
                if (who.has(STATIC)) level.playSound(null, q, ModSounds.TV_STATIC.get(), SoundSource.HOSTILE, 0.5f, 1.2f);
                return;
            }
        }
    }

    static boolean stands(ServerLevel level, BlockPos q) {
        return !level.getBlockState(q.below()).getCollisionShape(level, q.below()).isEmpty()
                && level.getBlockState(q).getCollisionShape(level, q).isEmpty() && level.getFluidState(q).isEmpty()
                && level.getBlockState(q.above()).getCollisionShape(level, q.above()).isEmpty();
    }

    /** Hauled across the ground to it. */
    private void pull(ServerLevel level, LivingEntity t, double d) {
        Vec3 to = me.position().subtract(t.position());
        double far = Math.max(to.length(), 0.01), v = Mth.clamp(0.45 + d * 0.09, 0.7, 1.7);
        t.setDeltaMovement(to.x / far * v, 0.36, to.z / far * v);
        t.hurtMarked = true;
        t.hasImpulse = true;
        me.swing(InteractionHand.MAIN_HAND);
        Vec3 a = me.getEyePosition().add(0, -0.4, 0), b = t.position().add(0, t.getBbHeight() * 0.6, 0);
        int n = (int) Math.max(4, d * 2);
        for (int i = 1; i < n; i++) {
            Vec3 at = a.lerp(b, i / (double) n);
            level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 1, 0, 0, 0, 0);
        }
        level.playSound(null, t.blockPosition(), SoundEvents.CHAIN_PLACE, SoundSource.HOSTILE, 1f, 0.6f);
    }

    /** One shot. Further off, or you running, and it's likelier to miss. */
    private void shoot(ServerLevel level, LivingEntity t, double d) {
        RandomSource r = me.getRandom();
        me.swing(InteractionHand.MAIN_HAND);
        me.getLookControl().setLookAt(t, 60f, 60f);
        Vec3 muzzle = me.getEyePosition().add(me.getViewVector(1f).scale(0.6)).add(0, -0.25, 0);
        level.playSound(null, muzzle.x, muzzle.y, muzzle.z, SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.HOSTILE, 2.5f, 0.55f);
        level.sendParticles(ParticleTypes.SMOKE, muzzle.x, muzzle.y, muzzle.z, 4, 0.03, 0.03, 0.03, 0.01);
        if (r.nextDouble() < 0.8 - d * 0.013 - (t.isSprinting() ? 0.15 : 0)) t.hurt(me.damageSources().mobAttack(me), 9f * (raging ? 1.3f : 1f));
    }

    // ---- who's about

    private void noticed(LivingEntity t) {
        if (!said && who.line != null && t instanceof ServerPlayer p) {
            said = true;
            p.sendSystemMessage(Component.literal("<" + who.name + "> " + who.line).withStyle(ChatFormatting.GRAY));
        }
        if (who.has(STALK) && !tame() && age - lastWatch > 1200 && me.distanceTo(t) > 9) {
            lastWatch = age;
            watchUntil = age + 120 + me.getRandom().nextInt(100);
        }
    }

    /** Nobody in front of them: the one they were sent for, if that one's still anywhere near. */
    @Nullable
    private LivingEntity again(ServerLevel level) {
        if (tame() || hunted == null || !(level.getPlayerByUUID(hunted) instanceof ServerPlayer p)) return null;
        if (!p.isAlive() || me.distanceToSqr(p) > 80 * 80 || !me.wants(p) || !me.canAttack(p)) return null;
        me.setTarget(p);
        return p;
    }

    /** Nobody near for half a minute (or it's morning, for the ones that walk at night): they go. They can come again. */
    private boolean leaving(ServerLevel level, @Nullable LivingEntity t) {
        if (me.isNoAi() || tame() || home != null) return false;
        boolean lives = who.way == NamedProxy.Way.CAMP && me.hasRestriction();
        boolean near = level.getNearestPlayer(me.getX(), me.getY(), me.getZ(), 64, e -> !e.isSpectator()) != null;
        alone = near ? 0 : alone + 1;
        boolean dawn = who.way == NamedProxy.Way.NIGHT && level.isDay() && t == null && level.getNearestPlayer(me, 32) == null;
        if (lives || alone < 30 && !dawn) return false;
        quit(level, true);
        return true;
    }

    private void quit(ServerLevel level, boolean record) {
        if (record) NamedProxies.left(me, who);
        if (pet != null && level.getEntity(pet) instanceof Cat cat) cat.discard();
        me.discard();
    }

    /** Gone, and nothing said about it (whoever runs the place wanted it so). */
    public void dismiss() {
        if (me.level() instanceof ServerLevel level) quit(level, false);
    }

    /** Their name and what's left of them, across the top of the screen of anyone near while they're fighting. */
    private void bar(ServerLevel level, @Nullable LivingEntity t) {
        bar.setProgress(Mth.clamp(me.getHealth() / me.getMaxHealth(), 0f, 1f));
        if (t == null) {
            if (!bar.getPlayers().isEmpty()) bar.removeAllPlayers();
            return;
        }
        for (ServerPlayer p : List.copyOf(bar.getPlayers())) if (p.level() != level || p.distanceToSqr(me) > 48 * 48) bar.removePlayer(p);
        // (on a job with someone: that one, and whoever they're fighting)
        if (company != null && t instanceof ProxyEntity == false) return;
        for (ServerPlayer p : level.players()) if (p.distanceToSqr(me) < 40 * 40 && (!tame() || with(p) || p == t)) bar.addPlayer(p);
    }

    void gone() {
        bar.removeAllPlayers();
    }

    void died(DamageSource source) {
        bar.removeAllPlayers();
        for (ItemStack s : pocket) me.spawnAtLocation(s);
        pocket.clear();
        ServerPlayer p = company != null ? null : partner();
        partner = null;
        company = null;
        NamedProxies.died(me, who, source);
        if (p != null) Partners.died(p, who, source.getEntity() == p);
        if (me.getServer() != null) for (ServerPlayer o : me.getServer().getPlayerList().getPlayers()) com.faceless.haunt.Bonds.died(o, who, source.getEntity() == o);
    }

    // ---- on a job with one of his players (haunt/Partners has the rest of it)

    /** On a job, or on the way home from one: they leave everybody be who leaves them be. */
    public boolean tame() {
        return partner != null || homeBy > 0;
    }

    /** On a job with this one. */
    public boolean with(ServerPlayer p) {
        return partner != null && partner.equals(p.getUUID());
    }

    /** Who they're on a job with, if that one's about. */
    @Nullable
    public ServerPlayer partner() {
        return partner == null || me.getServer() == null ? null : me.getServer().getPlayerList().getPlayer(partner);
    }

    /** They're in a conversation with this one. */
    public void face(ServerPlayer p) {
        facing = p.getUUID();
        faceUntil = age + 140;
        nextRemark = Math.max(nextRemark, age + 20 * 90);
    }

    /** Every few minutes, one on a job with you has something to say without being asked. */
    public boolean remarks() {
        if (!met || age < nextRemark) return false;
        nextRemark = age + 20 * (150 + me.getRandom().nextInt(180));
        return true;
    }

    boolean quarry(ServerPlayer other) {
        ServerPlayer p = partner();
        return p != null && Partners.quarry(p, other);
    }

    public void goWith(ServerPlayer p) {
        leaveHome();
        partner = p.getUUID();
        company = null;
        hunted = null;
        homeBy = 0;
        waiting = guarding = sat = false;
        errand.drop();
        me.setDoing(ProxyEntity.NOTHING);
        bar.setColor(BossEvent.BossBarColor.WHITE);
        me.setTarget(null);
        me.getNavigation().moveTo(p, 1.1);
    }

    /** Here for this one of their own accord, for {@code ticks} at the most. */
    public void visit(ServerPlayer p, int ticks, Why why) {
        goWith(p);
        company = why;
        stayUntil = age + ticks;
        met = false;
    }

    /** The same, with nothing to say about it: they're just here. */
    public void hangAbout(ServerPlayer p, int ticks) {
        visit(p, ticks, Why.VISIT);
        met = true;
        nextRemark = age + ticks;
    }

    /** Why they're here, if nobody sent them; or null. */
    @Nullable
    public Why company() {
        return company;
    }

    public boolean waiting() {
        return waiting;
    }

    /** Told to stay where they are (and leave it alone), or to come on. */
    public void waitHere(boolean wait) {
        waiting = wait;
        guarding = false;
        spot = wait ? me.position() : null;
        if (!wait) getUp();
        me.getNavigation().stop();
        if (wait) me.setTarget(null);
    }

    /** The same, and going for anything that comes near. */
    void guard() {
        waitHere(true);
        guarding = true;
    }

    void sitDown() {
        sat = true;
        me.getNavigation().stop();
        me.setDoing(ProxyEntity.SITTING);
    }

    void getUp() {
        sat = false;
        if (me.doing() != ProxyEntity.NOTHING) me.setDoing(ProxyEntity.NOTHING);
    }

    /** They leave everything be for a while. */
    void leaveIt() {
        peaceful = age + 200;
    }

    /** They'd like to go now. (Not one that's been sent on a job: that isn't up to them.) */
    void takesLeave() {
        if (company != null) goHome();
    }

    /** Into a pocket: there's room for a few things, and the first goes to make room for the next. */
    void keep(ItemStack s) {
        if (s.isEmpty()) return;
        pocket.add(s);
        while (pocket.size() > 5) me.spawnAtLocation(pocket.remove(0));
    }

    /** They've made up their mind to do these, one after another ({@code p}: who asked, or who they're with). */
    public void does(ServerPlayer p, List<com.faceless.ai.Deed> deeds) {
        errand.start(p, deeds);
    }

    /** What they're doing just now, in a few words; and what's in their pockets. */
    public String doing() {
        if (errand.busy()) return errand.describe();
        if (home != null && home.chasing != null) return "going after somebody they caught spying on the house where they live";
        if (home != null) return me.isSleeping() ? "in bed" : (home.mode == AtHome.Mode.OUT ? "out in the woods near the house you live in, " : "at home, ") + home.doing;
        if (guarding) return "standing guard where they told you to";
        if (waiting) return "waiting where they told you to";
        return me.doing() == ProxyEntity.SITTING ? "sitting on the ground" : tame() && partner != null ? "going along with them" : "";
    }

    /** At something they've set out to do. */
    public boolean busy() {
        return errand.busy();
    }

    public List<ItemStack> pockets() {
        return List.copyOf(pocket);
    }

    boolean goingHome() {
        return homeBy > 0;
    }

    /** In the middle of a conversation. */
    public boolean talking() {
        return facing != null && faceUntil > age;
    }

    /** In the air, stood watching, backing off or listening: their feet are spoken for. */
    boolean busyFighting() {
        return lunging > 0 || holding();
    }

    /** That's the job over: back into the trees. */
    public void goHome() {
        leaveHome();
        errand.drop();
        guarding = sat = waiting = false;
        gap = 0;
        partner = null;
        company = null;
        hunted = null;
        doubtUntil = 0;
        parleyOver();
        me.setDoing(ProxyEntity.NOTHING);
        homeBy = age + 600;
        me.setTarget(null);
        me.getNavigation().stop();
    }

    /** The one they're on a job with has hit them. Twice (in a minute or so) it does nothing; the third time they're done with that one. */
    boolean letsItGo(ServerPlayer p) {
        if (age - struckAt < 10) return true; // (the same swing)
        if (age - struckAt > 1800) struck = 0;
        struckAt = age;
        struck++;
        if (partner != null && with(p) && company == null) Partners.struck(p, who, struck);
        else com.faceless.haunt.Bonds.struck(p, me, struck);
        if (struck < 3) return true;
        partner = null;
        company = null;
        struck = 0;
        me.setDoing(ProxyEntity.NOTHING);
        bar.setColor(BossEvent.BossBarColor.RED);
        return false;
    }

    /** True: they've gone. */
    private boolean partnerTick(ServerLevel level, @Nullable LivingEntity t) {
        if (homeBy > 0) {
            // out of sight, or a way off with nobody looking, and they're gone; in the end, whoever's looking
            if (age % 10 != 0) return false;
            boolean seen = false;
            for (ServerPlayer p : level.players()) {
                seen |= !p.isSpectator() && p.distanceToSqr(me) < 64 * 64 && (p.distanceToSqr(me) < 8 * 8
                        || com.faceless.haunt.Torment.isInView(p, me.getEyePosition()) && com.faceless.haunt.SightingFinder.canSee(p, me.getEyePosition()));
            }
            if (seen && age < homeBy) return false;
            if (seen) level.sendParticles(ParticleTypes.LARGE_SMOKE, me.getX(), me.getY() + 1, me.getZ(), 16, 0.25, 0.5, 0.25, 0.01);
            quit(level, true);
            return true;
        }
        ServerPlayer p = partner();
        if (p == null || p.level() != level) {
            // (they've left the game, or the world: he sends this one again when they're back)
            if (++partnerGone > 600) {
                quit(level, true);
                return true;
            }
            return false;
        }
        partnerGone = 0;
        if (company != null) return companyTick(level, p, t);
        if (age % 10 == 0 && Partners.with(p.getData(com.faceless.registry.ModAttachments.HAUNT)) != who) {
            goHome();
            return false;
        }
        if (!met && me.distanceToSqr(p) < 7 * 7) {
            met = true;
            Partners.hello(p, who);
        }
        if (me.getHealth() < me.getMaxHealth() * 0.2f && !(me.getLastHurtByMob() instanceof Player)) {
            Partners.hurt(p, who);
            goHome();
            return false;
        }
        if (t == null && age % 40 == 0) me.heal(1f);
        about(p, t);
        // who you're fighting, they're fighting; and they don't chase anyone for ever
        if (t != lastTarget) {
            lastTarget = t;
            targetSince = age;
        }
        if (t != null && (me.distanceToSqr(p) > 34 * 34 || age - targetSince > 500 && me.getLastHurtMob() != t)) {
            me.setTarget(null);
        } else if (t == null && (!waiting || guarding) && age >= peaceful && age % 5 == 0) {
            LivingEntity foe = guarding ? comes(p) : Partners.fight(p, me);
            if (foe != null) me.setTarget(foe);
        }
        return false;
    }

    /** Something come near what they're guarding (or that whoever they're with is fighting). */
    @Nullable
    private LivingEntity comes(ServerPlayer p) {
        LivingEntity best = Partners.fight(p, me);
        if (best != null) return best;
        for (net.minecraft.world.entity.Mob m : me.level().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, me.getBoundingBox().inflate(12, 5, 12),
                m -> m instanceof net.minecraft.world.entity.monster.Enemy && Partners.foe(p, me, m) && me.hasLineOfSight(m))) {
            if (best == null || m.distanceToSqr(me) < best.distanceToSqr(me)) best = m;
        }
        return best;
    }

    /** Up on their feet if there's a fight, or if whoever they're with has gone on; and an eye out for anything worth a word. */
    private void about(ServerPlayer p, @Nullable LivingEntity t) {
        if (sat) {
            if (t != null || me.distanceToSqr(p) > 11 * 11 || parleying()) getUp();
            else if (me.doing() != ProxyEntity.SITTING) me.setDoing(ProxyEntity.SITTING);
        }
        if (t != null && me.doing() != ProxyEntity.NOTHING) me.setDoing(ProxyEntity.NOTHING);
        if (met && age % 10 == 0 && !parleying()) com.faceless.haunt.NamedTalk.notice(p, me);
    }

    /** Come to see someone, or to help them: they say why, they keep them company, and after a while they go. */
    private boolean companyTick(ServerLevel level, ServerPlayer p, @Nullable LivingEntity t) {
        if (!met && me.distanceToSqr(p) < (company == Why.HELP ? 12 * 12 : 6 * 6)) {
            met = true;
            nextRemark = age + 20 * (50 + me.getRandom().nextInt(40));
            com.faceless.haunt.Bonds.arrived(p, me, company);
        }
        if (parleying()) return false;
        if (me.getHealth() < me.getMaxHealth() * 0.2f) {
            com.faceless.haunt.Scenes.say(me, "*holds their side and backs off into the trees.", p);
            goHome();
            return false;
        }
        if (age >= stayUntil && t == null && !(facing != null && faceUntil > age)) {
            com.faceless.haunt.Bonds.leaving(p, me);
            goHome();
            return false;
        }
        if (t == null && age % 40 == 0) me.heal(1f);
        if (t != null && me.distanceToSqr(p) > 34 * 34) me.setTarget(null);
        else if (t == null && age >= peaceful && age % 5 == 0) {
            LivingEntity foe = guarding ? comes(p) : Partners.fight(p, me);
            if (foe != null) me.setTarget(foe);
        }
        // sat down by them, once they've been in one place a few seconds
        if (age % 10 == 0) {
            if (Mth.square(p.getX() - stillX) + Mth.square(p.getZ() - stillZ) > 1.2 * 1.2) {
                stillX = p.getX();
                stillZ = p.getZ();
                stillSince = age;
            }
            if (!sat && !waiting && !errand.busy()) {
                boolean sit = company == Why.VISIT && met && me.getTarget() == null && age - stillSince > 160 && me.onGround() && me.distanceToSqr(p) < 5.5 * 5.5;
                if (sit) me.getNavigation().stop();
                me.setDoing(sit ? ProxyEntity.SITTING : ProxyEntity.NOTHING);
            }
        }
        about(p, t);
        if (company == Why.VISIT && met && t == null && remarks()) com.faceless.haunt.NamedTalk.remark(p, me);
        return false;
    }

    /** Beaten by another of them: they've had enough, and go. (They don't kill each other.) */
    void beaten(ProxyEntity by) {
        com.faceless.haunt.Scenes.beaten(me, by);
        me.setTarget(null);
        goHome();
    }

    // ---- the cat

    /** A black cat at their heels. Hurt it and they lose their temper for good. */
    public void bringPet(ServerLevel level) {
        Cat cat = EntityType.CAT.create(level);
        if (cat == null) return;
        cat.moveTo(me.getX() + 0.6, me.getY(), me.getZ() + 0.6, me.getYRot(), 0f);
        cat.setVariant(BuiltInRegistries.CAT_VARIANT.getHolderOrThrow(CatVariant.ALL_BLACK));
        cat.setCustomName(Component.literal("Loki"));
        cat.setPersistenceRequired();
        level.addFreshEntity(cat);
        pet = cat.getUUID();
        petHurtSeen = cat.getLastHurtByMobTimestamp();
    }

    private void pet(ServerLevel level) {
        if (!(level.getEntity(pet) instanceof Cat cat)) {
            pet = null;
            return;
        }
        if (!cat.isAlive()) {
            pet = null;
            NamedProxies.petDied(me, who);
            avenge(level, cat.getLastHurtByMob());
            return;
        }
        if (cat.getLastHurtByMob() != null && cat.getLastHurtByMobTimestamp() != petHurtSeen) {
            petHurtSeen = cat.getLastHurtByMobTimestamp();
            avenge(level, cat.getLastHurtByMob());
        }
        double d2 = cat.distanceToSqr(me);
        if (d2 > 30 * 30) cat.teleportTo(me.getX(), me.getY(), me.getZ());
        else if (d2 > 5 * 5) cat.getNavigation().moveTo(me, 1.25);
    }

    private void avenge(ServerLevel level, @Nullable LivingEntity by) {
        if (!raging) enrage(level);
        if (by instanceof ServerPlayer p && me.wants(p) && me.canAttack(p)) me.setTarget(p);
    }

    // ---- kept with them

    void save(CompoundTag tag) {
        tag.putBoolean("NamedRaging", raging);
        tag.putBoolean("NamedSaid", said);
        if (hunted != null) tag.putUUID("NamedHunted", hunted);
        if (pet != null) tag.putUUID("NamedPet", pet);
        if (partner != null) tag.putUUID("NamedPartner", partner);
        if (homeBy > 0) tag.putBoolean("NamedGoing", true);
        if (home != null) tag.putBoolean("NamedHome", true);
        net.minecraft.nbt.ListTag things = new net.minecraft.nbt.ListTag();
        for (ItemStack s : pocket) things.add(s.save(me.registryAccess()));
        if (!things.isEmpty()) tag.put("NamedPocket", things);
        if (waiting && spot != null) {
            tag.putIntArray("NamedSpot", new int[]{Mth.floor(spot.x), Mth.floor(spot.y), Mth.floor(spot.z), guarding ? 1 : 0});
        }
        if (partner != null) tag.putBoolean("NamedMet", met);
        if (company != null) {
            tag.putInt("NamedCompany", company.ordinal());
            tag.putInt("NamedStays", Math.max(1, stayUntil - age));
        }
    }

    void load(CompoundTag tag) {
        raging = tag.getBoolean("NamedRaging");
        said = tag.getBoolean("NamedSaid");
        hunted = tag.hasUUID("NamedHunted") ? tag.getUUID("NamedHunted") : null;
        pet = tag.hasUUID("NamedPet") ? tag.getUUID("NamedPet") : null;
        if (raging) fast();
        partner = tag.hasUUID("NamedPartner") ? tag.getUUID("NamedPartner") : null;
        met = tag.getBoolean("NamedMet");
        wasHome = tag.getBoolean("NamedHome");
        if (partner != null && tag.contains("NamedCompany")) {
            company = Why.values()[Mth.clamp(tag.getInt("NamedCompany"), 0, Why.values().length - 1)];
            stayUntil = tag.getInt("NamedStays");
        }
        for (net.minecraft.nbt.Tag t : tag.getList("NamedPocket", net.minecraft.nbt.Tag.TAG_COMPOUND)) ItemStack.parse(me.registryAccess(), t).ifPresent(pocket::add);
        int[] stay = tag.getIntArray("NamedSpot");
        if (stay.length == 4) {
            waiting = true;
            guarding = stay[3] != 0;
            spot = new Vec3(stay[0] + 0.5, stay[1], stay[2] + 0.5);
        }
        if (tag.getBoolean("NamedGoing")) homeBy = 1; // (they'd gone, by now)
        if (partner != null) bar.setColor(BossEvent.BossBarColor.WHITE);
    }

    /** Stood watching you before they come, or backing off after a blow: nothing else gets a say in where they go. */
    static final class Hold extends Goal {
        private final ProxyEntity me;

        Hold(ProxyEntity me) {
            this.me = me;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            Named n = me.named();
            return n != null && (n.parleying() || n.holding() && me.getTarget() != null && me.getTarget().isAlive());
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void start() {
            me.getNavigation().stop();
        }

        @Override
        public void tick() {
            Named n = me.named();
            LivingEntity t = me.getTarget();
            if (n != null && n.parleying()) {
                me.getLookControl().setLookAt(n.parley, 30f, 30f);
                // (come for somebody, and stood right on top of them: it gives ground, so there's room for the other in between)
                if (t != null && me.distanceToSqr(t) < 4 * 4) {
                    if (me.getNavigation().isDone()) {
                        Vec3 off = me.position().subtract(t.position()).multiply(1, 0, 1);
                        if (off.lengthSqr() < 0.01) off = t.getViewVector(1f).multiply(1, 0, 1);
                        Vec3 to = t.position().add(off.normalize().scale(5.5));
                        me.getNavigation().moveTo(to.x, to.y, to.z, 1.0);
                    }
                    return;
                }
                if (me.distanceToSqr(n.parley) < 7 * 7) me.getNavigation().stop();
                else if (me.getNavigation().isDone()) me.getNavigation().moveTo(n.parley, 1.0);
                return;
            }
            if (n == null || t == null) return;
            me.getLookControl().setLookAt(t, 30f, 30f);
            if (n.doubting() && me.distanceToSqr(t) < 2.8 * 2.8) {
                me.getMoveControl().strafe(-0.6f, 0f); // (a step or two back from you)
                return;
            }
            if (n.watching(t) || n.doubting()) {
                me.getNavigation().stop();
                return;
            }
            if (me.getNavigation().isDone()) {
                Vec3 away = DefaultRandomPos.getPosAway(me, 12, 5, t.position());
                if (away != null) me.getNavigation().moveTo(away.x, away.y, away.z, 1.3);
            }
        }
    }
}
