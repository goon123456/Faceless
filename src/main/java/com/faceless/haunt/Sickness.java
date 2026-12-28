package com.faceless.haunt;

import com.faceless.Faceless;
import com.faceless.block.BloodBlock;
import com.faceless.config.FacelessConfig;
import com.faceless.death.Bleeding;
import com.faceless.entity.FacelessEntity;
import com.faceless.item.MaskItem;
import com.faceless.network.Net;
import com.faceless.network.SickPayload;
import com.faceless.registry.ModEffects;
import com.faceless.registry.ModParticles;
import com.faceless.registry.ModSounds;
import com.faceless.world.Woods;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * His sickness. Anyone can catch it, slowly, from him: from being near him, from looking at him, from carrying his pages,
 * from nights in his woods (see {@link #exposed}). His proxies get it for failing him (or shaming him, working with your
 * face showing). It comes in stages. I: a cough. II: you cough up blood (some of it on the ground, and it hurts a
 * little), and you're slower. III: dizzy spells, and static at the edges of things. With it come fever, bad nights, and
 * things that aren't there (see Symptoms).
 * <p>
 * A proxy's every failure makes it a stage worse. A day without one (for the others, a day away from him), it eases a stage; finishing a job for him eases it at once,
 * and every bit of his work helps. Wearing his mask holds it back (it feels a stage milder), and a bottle of blood
 * quiets it for a few minutes (but blood is a drug of its own: see Thirst). A bitter tonic, brewed from plants, quiets it
 * for anyone (see {@link #tonic}). His favorite, and whoever he won't harm, never get past the first stage.
 */
public final class Sickness {
    private Sickness() {}

    public static final int WORST = 3;
    /** How long a stage lasts (with no new failure) before it eases to the one below. */
    public static final long STAGE_TIME = HauntData.DAY;
    public static final ResourceKey<DamageType> SICKNESS = ResourceKey.create(Registries.DAMAGE_TYPE, Faceless.id("sickness"));
    private static final DustParticleOptions NOSEBLEED = new DustParticleOptions(new Vector3f(0.55f, 0.02f, 0.02f), 0.8f);
    private static final DustParticleOptions BREATH = new DustParticleOptions(new Vector3f(0.75f, 0.73f, 0.7f), 0.6f);

    /** How long a tonic holds it back. */
    public static final long TONIC = 20 * 60 * 5;

    // ================================================================ catching it

    /**
     * Every second, for an ordinary player he's haunting, in the overworld: what they take in from him, or get over. At
     * 100 it's a stage worse. A night in his woods is about a quarter of that; seeing him, a few points.
     */
    public static void exposed(ServerPlayer player, HauntData data, long now, int stage) {
        float in = intake(player, data, stage);
        data.exposure = Mth.clamp(data.exposure + in - 0.015f, 0f, 100f);
        // (it doesn't ease while they're still breathing him in)
        if (in >= 0.05f && data.sickStage > 0) data.sickUntil += 20;
        if (data.exposure < 100f) return;
        data.exposure = 40f;
        worsen(player, data, now);
    }

    /** How much of it they're taking in, a second. */
    public static float intake(ServerPlayer player, HauntData data, int stage) {
        if (stage < 1) return 0f;
        float in = 0.004f * data.pagesCollected;
        if (player.serverLevel().isNight() && Woods.in(player)) in += 0.06f;
        Vec3 eye = player.getEyePosition(), look = player.getViewVector(1f);
        for (FacelessEntity f : player.serverLevel().getEntitiesOfClass(FacelessEntity.class, player.getBoundingBox().inflate(40), f -> f.isVictim(player))) {
            double dist = f.distanceTo(player);
            in += dist < 12 ? 0.3f : dist < 24 ? 0.12f : 0.05f;
            Vec3 to = f.position().add(0, f.getBbHeight() * 0.8, 0).subtract(eye).normalize();
            if (look.dot(to) > 0.95 && player.hasLineOfSight(f)) in += 0.25f;
        }
        return in;
    }

    // ================================================================ getting worse, getting better

    /** The worst it gets for them. */
    private static int worst(ServerPlayer player, HauntData data) {
        boolean mild = Favorite.is(data) || Obsession.isBeloved(player) || !data.proxy && Obsession.spares(player); // (he won't harm them)
        return mild ? 1 : WORST;
    }

    /** How bad it feels: his mask holds it back a stage. */
    public static int felt(ServerPlayer player, HauntData data) {
        return data.sickStage - (MaskItem.wearing(player) ? 1 : 0);
    }

    /** A bitter tonic: it's held back a few minutes. It doesn't cure anything. */
    public static void tonic(ServerPlayer player, HauntData data, long now) {
        if (data.sickStage > 0) data.sickCalmUntil = Math.max(data.sickCalmUntil, now + TONIC);
        player.displayClientMessage(Component.literal(data.sickStage > 0 ? "It's so bitter your eyes water. Your chest loosens a little." : "It's so bitter your eyes water.")
                .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), true);
    }

    /** A stage worse (and it starts its day over): he's let down, or they've taken in too much of him. */
    public static void worsen(ServerPlayer player, HauntData data, long now) {
        int was = data.sickStage;
        data.sickStage = Math.max(was, Math.min(worst(player, data), was + 1));
        data.sickUntil = now + Favorite.lighter(data, STAGE_TIME);
        show(player, data, now);
        if (was == 0 && data.sickStage > 0) {
            player.awardRecipesByKey(List.of(Faceless.id("herb_bottle"), Faceless.id("bitter_tonic"), Faceless.id("bitter_tonic_campfire"), Faceless.id("bitter_tonic_smoking")));
            if (!data.proxy) player.displayClientMessage(Component.literal("Your throat hurts, and you feel hot.").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), true);
        }
        if (data.sickStage > was && data.sickStage >= 2) {
            player.displayClientMessage(Component.literal(data.sickStage >= 3 ? "Something in you is coming apart." : "You taste blood.")
                    .withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC), true);
        }
    }

    /** A job done for him: a stage better, at once. */
    public static void jobDone(ServerPlayer player, HauntData data, long now) {
        if (data.sickStage <= 0) return;
        data.sickStage--;
        data.sickUntil = data.sickStage > 0 ? now + STAGE_TIME : 0;
        show(player, data, now);
    }

    /** Some of his work done: it passes a little sooner. */
    public static void workDone(HauntData data, long now) {
        if (data.sickStage > 0) data.sickUntil = Math.max(now + 20, data.sickUntil - STAGE_TIME / 6);
    }

    /** Well again (no longer his, or an admin says so). */
    public static void cure(ServerPlayer player, HauntData data) {
        data.sickStage = 0;
        data.sickUntil = 0;
        data.sickCalmUntil = 0;
        data.exposure = 0f;
        Symptoms.over(player, data);
        player.removeEffect(ModEffects.SICKNESS);
    }

    public static boolean sick(HauntData data) {
        return data.sickStage > 0;
    }

    // ================================================================ every second

    /** Every second, for one of his proxies, or anyone who has it. */
    public static void tick(ServerPlayer player, HauntData data, long now) {
        if (data.sickStage > 0 && now >= data.sickUntil) {
            data.sickStage--;
            data.sickUntil = data.sickStage > 0 ? now + STAGE_TIME : 0;
            if (data.sickStage == 0) {
                player.displayClientMessage(Component.literal("You can breathe again.").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), true);
            }
        }
        show(player, data, now);
        if (data.sickStage <= 0) {
            Symptoms.over(player, data);
            return;
        }
        RandomSource r = player.getRandom();
        boolean calm = now < data.sickCalmUntil;
        int felt = felt(player, data);
        Symptoms.tick(player, data, now, felt, calm);
        if (felt >= 2 && !calm) keep(player, MobEffects.MOVEMENT_SLOWDOWN, 80, 25);
        int every = felt >= 3 ? 9 : felt == 2 ? 14 : felt == 1 ? 24 : 50;
        if (calm) every *= 4;
        if (r.nextInt(every) == 0) cough(player, felt >= 2 && !calm && r.nextInt(3) == 0);
        if (calm) return;
        if (felt >= 2 && r.nextInt(10) == 0) {
            // a nosebleed: drops of red from under the face
            Vec3 face = player.getEyePosition().add(player.getViewVector(1f).scale(0.3)).add(0, -0.25, 0);
            player.serverLevel().sendParticles(NOSEBLEED, face.x, face.y, face.z, 3, 0.03, 0.05, 0.03, 0);
        }
        if (felt >= 3) {
            if (r.nextInt(40) == 0) player.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 20 * 7, 0, true, false));
            if (r.nextInt(25) == 0) Net.send(player, new SickPayload(SickPayload.STATIC, 20 + r.nextInt(40)));
        }
    }

    /**
     * Keeps {@code effect} on them, asked every second: given again (for {@code ticks}) only once it's down to its last
     * {@code low} ticks, not every time (each time, everything about it is worked out and sent to them all over again).
     */
    static void keep(ServerPlayer player, Holder<MobEffect> effect, int ticks, int low) {
        var current = player.getEffect(effect);
        if (current != null && (current.isInfiniteDuration() || current.getDuration() > low)) return;
        player.addEffect(new MobEffectInstance(effect, ticks, 0, true, false));
    }

    /** The effect on their screen: its level how bad, its timer how long until it eases. */
    private static void show(ServerPlayer player, HauntData data, long now) {
        var current = player.getEffect(ModEffects.SICKNESS);
        if (data.sickStage <= 0) {
            if (current != null) player.removeEffect(ModEffects.SICKNESS);
            return;
        }
        int amp = data.sickStage - 1;
        int left = (int) Mth.clamp(data.sickUntil - now, 20, Integer.MAX_VALUE);
        if (current != null && current.getAmplifier() == amp && Math.abs(current.getDuration() - left) < 100) return;
        if (current == null || current.getAmplifier() != amp || current.getDuration() > left) player.removeEffect(ModEffects.SICKNESS); // (so a milder stage can take a worse one's place)
        player.addEffect(new MobEffectInstance(ModEffects.SICKNESS, left, amp, false, false, true));
    }

    /** A cough everyone near can hear (their view jolts); {@code blood}: they cough up blood, and it hurts. */
    public static void cough(ServerPlayer player, boolean blood) {
        ServerLevel level = player.serverLevel();
        RandomSource r = player.getRandom();
        level.playSound(null, player.blockPosition(), ModSounds.COUGH.get(), SoundSource.PLAYERS, 0.9f, 0.88f + r.nextFloat() * 0.16f);
        Net.send(player, new SickPayload(SickPayload.COUGH, 0));
        com.faceless.village.Unwell.coughed(player, blood);
        Caring.coughed(player, blood);
        PlayerGestures.show(player, blood ? PlayerGestures.COUGH_BLOOD : PlayerGestures.COUGH);
        Vec3 look = player.getViewVector(1f);
        Vec3 mouth = player.getEyePosition().add(look.scale(0.35)).add(0, -0.18, 0);
        if (!blood) {
            level.sendParticles(BREATH, mouth.x, mouth.y, mouth.z, 3, 0.04, 0.03, 0.04, 0.01);
            return;
        }
        level.sendParticles(ModParticles.BLOOD_DROP.get(), mouth.x, mouth.y, mouth.z, 7, 0.06, 0.04, 0.06, 0.06);
        if (FacelessConfig.blood()) {
            BlockPos at = Bleeding.ground(level, BlockPos.containing(player.position().add(look.x * 0.9, 0, look.z * 0.9)));
            if (at != null) {
                double x = player.getX() + look.x * 0.9 - at.getX(), z = player.getZ() + look.z * 0.9 - at.getZ();
                BloodBlock.floor(level, at, r, BloodBlock.SPRAY, (float) x, (float) z, (float) Math.atan2(look.z, look.x) + Mth.HALF_PI,
                        0.45f + r.nextFloat() * 0.25f, r.nextBoolean() ? com.faceless.block.BloodBlockEntity.MIRROR : com.faceless.block.BloodBlockEntity.AS_IS);
            }
        }
        if (player.getHealth() > 4f) {
            player.hurt(new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(SICKNESS)), 1f);
        }
    }
}
