package com.faceless.haunt;

import com.faceless.Faceless;
import com.faceless.block.BloodBlock;
import com.faceless.config.FacelessConfig;
import com.faceless.death.Bleeding;
import com.faceless.item.MaskItem;
import com.faceless.network.Net;
import com.faceless.network.SickPayload;
import com.faceless.registry.ModEffects;
import com.faceless.registry.ModParticles;
import com.faceless.registry.ModSounds;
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
 * His proxies' sickness: what failing him (or shaming him, working with your face showing) does to you. It comes in
 * stages. I: a cough. II: you cough up blood (some of it on the ground, and it hurts a little), and you're slower.
 * III: dizzy spells, and static at the edges of things.
 * <p>
 * Every failure makes it a stage worse. A day without one, it eases a stage; finishing a job for him eases it at once,
 * and every bit of his work helps. Wearing his mask holds it back (it feels a stage milder), and a bottle of blood
 * quiets it for a few minutes (but blood is a drug of its own: see Thirst). His favorite never gets past the first stage.
 */
public final class Sickness {
    private Sickness() {}

    public static final int WORST = 3;
    /** How long a stage lasts (with no new failure) before it eases to the one below. */
    public static final long STAGE_TIME = HauntData.DAY;
    public static final ResourceKey<DamageType> SICKNESS = ResourceKey.create(Registries.DAMAGE_TYPE, Faceless.id("sickness"));
    private static final DustParticleOptions NOSEBLEED = new DustParticleOptions(new Vector3f(0.55f, 0.02f, 0.02f), 0.8f);
    private static final DustParticleOptions BREATH = new DustParticleOptions(new Vector3f(0.75f, 0.73f, 0.7f), 0.6f);

    // ================================================================ getting worse, getting better

    /** He's let down: a stage worse (and it starts its day over). */
    public static void worsen(ServerPlayer player, HauntData data, long now) {
        int was = data.sickStage;
        data.sickStage = Math.min(Favorite.is(data) ? 1 : WORST, data.sickStage + 1);
        data.sickUntil = now + Favorite.lighter(data, STAGE_TIME);
        show(player, data, now);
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
        player.removeEffect(ModEffects.SICKNESS);
    }

    public static boolean sick(HauntData data) {
        return data.sickStage > 0;
    }

    // ================================================================ every second

    /** Every second, for one of his proxies. */
    public static void tick(ServerPlayer player, HauntData data, long now) {
        if (data.sickStage > 0 && now >= data.sickUntil) {
            data.sickStage--;
            data.sickUntil = data.sickStage > 0 ? now + STAGE_TIME : 0;
            if (data.sickStage == 0) {
                player.displayClientMessage(Component.literal("You can breathe again.").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), true);
            }
        }
        show(player, data, now);
        if (data.sickStage <= 0) return;
        RandomSource r = player.getRandom();
        boolean calm = now < data.sickCalmUntil;
        // his mask holds it back
        int felt = data.sickStage - (MaskItem.wearing(player) ? 1 : 0);
        if (felt >= 2) keep(player, MobEffects.MOVEMENT_SLOWDOWN, 80, 25);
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
