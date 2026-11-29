package com.faceless.haunt;

import com.faceless.network.Net;
import com.faceless.network.SickPayload;
import com.faceless.registry.ModEffects;
import com.faceless.registry.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

/**
 * For his proxies, the black (a bottle of something black that only he can give: see item/BlackBottleItem) is a drug. They come to rely on it, and both going without and taking too much hurt.
 * <ul>
 *   <li><b>Going without.</b> A couple of days after their last drink the craving starts: shaking hands, hunger, their
 *   heart loud in their ears. A day later, withdrawal: weak and slow to work, and the sickness won't ease while it
 *   lasts. A day after that it's worse still: dizzy spells, and the sickness a stage worse for every day without.</li>
 *   <li><b>Too much.</b> A drink quiets the sickness for a while. Three at once is too much (sick to the stomach, the
 *   heart pounding); five is poison (it hurts, and the sickness gets worse for it, not better).</li>
 *   <li><b>Getting used to it.</b> Every drink builds a tolerance: the craving comes sooner, and a drink quiets the
 *   sickness for less time. Going without (and suffering for it) wears the tolerance back down.</li>
 * </ul>
 * His favorite holds out longer. Being set free ends it.
 */
public final class Thirst {
    private Thirst() {}

    public enum Stage { FINE, CRAVING, WITHDRAWAL, SEVERE }

    /** How long after a drink the craving starts (sooner, the more they're used to it), then withdrawal, then worse. */
    static final long CRAVING = HauntData.DAY * 2, WITHDRAWAL = HauntData.DAY * 3, SEVERE = HauntData.DAY * 4;
    /** A drink's worth wears off this fast. */
    static final long DOSE_WEARS_OFF = 8000;
    /** Drinks in the blood at once that are too much, and poison. */
    public static final int TOO_MUCH = 3, POISON = 5;
    /** Tolerance: at most this; each point brings the craving a tenth of a day sooner, and shortens the quiet a drink buys. */
    public static final int MAX_TOLERANCE = 10;
    /** How long a drink quiets the sickness, before any tolerance. */
    static final long CALM = 20 * 60 * 5;

    // ================================================================ where they are

    /** How long they can go between drinks before the craving starts. */
    static long holdsOut(HauntData data) {
        long t = CRAVING - data.bloodTolerance * HauntData.DAY / 10;
        return Favorite.is(data) ? t * 3 / 2 : t;
    }

    public static Stage stage(HauntData data, long now) {
        if (!data.proxy || data.lastBlood <= 0) return Stage.FINE;
        long without = now - data.lastBlood, shift = holdsOut(data) - CRAVING;
        if (without >= SEVERE + shift) return Stage.SEVERE;
        if (without >= WITHDRAWAL + shift) return Stage.WITHDRAWAL;
        if (without >= CRAVING + shift) return Stage.CRAVING;
        return Stage.FINE;
    }

    /** One of his now: the clock starts. */
    public static void start(HauntData data, long now) {
        data.lastBlood = now;
        data.bloodDose = 0;
        data.bloodTolerance = 0;
        data.lastWithdrawalHit = 0;
    }

    /** No longer his: it's over. */
    public static void stop(ServerPlayer player, HauntData data) {
        data.lastBlood = 0;
        data.bloodDose = 0;
        data.bloodTolerance = 0;
        player.removeEffect(ModEffects.CRAVING);
    }

    // ================================================================ every second

    public static void tick(ServerPlayer player, HauntData data, long now) {
        if (data.lastBlood <= 0) data.lastBlood = now; // (a proxy from before blood mattered: their clock starts now)
        // what they drank wears off
        if (data.bloodDose > 0 && now - data.lastDoseWore >= DOSE_WEARS_OFF) {
            data.bloodDose--;
            data.lastDoseWore = now;
        }
        Stage stage = stage(data, now);
        show(player, stage);
        if (stage == Stage.FINE) return;
        RandomSource r = player.getRandom();
        // going without wears the tolerance down: a point for every day of it
        if (data.bloodTolerance > 0 && now - data.lastToleranceDrop >= HauntData.DAY) {
            data.bloodTolerance--;
            data.lastToleranceDrop = now;
        }
        if (!data.thirstExplained) {
            data.thirstExplained = true;
            Him.whisper(player, "you feel it now. you'll need what i give you from now on. i'm the only one who has it.");
            com.faceless.config.FacelessConfig.hint(player, Component.literal("(He pays for finished work in bottles of an unknown substance. There's no other way to get any.)")
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
        // hungry all the time, hands shaking, the heart loud
        player.causeFoodExhaustion(stage == Stage.CRAVING ? 0.04f : 0.08f);
        int shakes = stage == Stage.CRAVING ? 30 : 14;
        if (r.nextInt(shakes) == 0) Net.send(player, new SickPayload(SickPayload.TREMOR, 40 + r.nextInt(60)));
        if (r.nextInt(stage == Stage.CRAVING ? 90 : 45) == 0) {
            player.playNotifySound(ModSounds.HEARTBEAT.get(), SoundSource.PLAYERS, 0.8f, 1.15f);
        }
        if (r.nextInt(240) == 0) {
            String[] lines = stage == Stage.CRAVING
                    ? new String[] {"Your hands won't keep still.", "You can almost taste it.", "You need it."}
                    : new String[] {"You need it. You need it now.", "Everything aches.", "You'd do anything he asked for a bottle."};
            player.displayClientMessage(Component.literal(lines[r.nextInt(lines.length)]).withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC), true);
        }
        if (stage == Stage.CRAVING) return;
        // withdrawal: weak, slow, and the sickness won't ease (its clock stands still)
        player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 40, 0, true, false));
        player.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, 40, 0, true, false));
        if (data.sickStage > 0) data.sickUntil += 20;
        if (stage != Stage.SEVERE) return;
        // worse: dizzy, and the sickness a stage worse every day of it
        if (r.nextInt(45) == 0) player.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 20 * 8, 0, true, false));
        if (now - data.lastWithdrawalHit >= HauntData.DAY) {
            data.lastWithdrawalHit = now;
            Sickness.worsen(player, data, now);
            if (r.nextBoolean()) Him.whisper(player, "you know what you need. go and get it.");
        }
    }

    /** On their screen: the craving's level (none, while they're fine). Milk doesn't touch it. */
    private static void show(ServerPlayer player, Stage stage) {
        var current = player.getEffect(ModEffects.CRAVING);
        if (stage == Stage.FINE) {
            if (current != null) player.removeEffect(ModEffects.CRAVING);
            return;
        }
        int amp = stage.ordinal() - 1;
        if (current != null && current.getAmplifier() == amp) return;
        player.removeEffect(ModEffects.CRAVING);
        player.addEffect(new MobEffectInstance(ModEffects.CRAVING, MobEffectInstance.INFINITE_DURATION, amp, false, false, true));
    }

    // ================================================================ a drink

    /** A proxy drank a bottle of blood. */
    public static void drank(ServerPlayer player, HauntData data, long now) {
        data.lastBlood = now;
        data.lastWithdrawalHit = 0;
        data.lastToleranceDrop = now;
        data.bloodDose++;
        data.lastDoseWore = now;
        data.bloodTolerance = Math.min(MAX_TOLERANCE, data.bloodTolerance + 1);
        show(player, Stage.FINE);
        RandomSource r = player.getRandom();
        if (data.bloodDose >= POISON) {
            // poison: it hurts, and the sickness is worse for it
            player.addEffect(new MobEffectInstance(MobEffects.WITHER, 20 * 10, 0));
            player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 20 * 3, 0));
            player.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 20 * 15, 0));
            Sickness.worsen(player, data, now);
            Net.send(player, new SickPayload(SickPayload.STATIC, 50));
            player.displayClientMessage(Component.literal("Too much. Far too much.").withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC), true);
            if (r.nextBoolean()) Him.whisper(player, "greedy. it isn't yours to waste.");
            return;
        }
        // the sickness quiets for a while (for less, the more they're used to it)
        long calm = CALM * 4 / (4 + data.bloodTolerance);
        data.sickCalmUntil = Math.max(data.sickCalmUntil, now + calm);
        Sickness.workDone(data, now);
        if (data.bloodDose >= TOO_MUCH) {
            player.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 20 * 12, 0));
            player.addEffect(new MobEffectInstance(MobEffects.HUNGER, 20 * 30, 1));
            player.playNotifySound(ModSounds.HEARTBEAT.get(), SoundSource.PLAYERS, 1f, 1.4f);
            player.displayClientMessage(Component.literal("Too much. Your heart is pounding.").withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC), true);
            return;
        }
        player.heal(2f);
        player.displayClientMessage(Component.literal(data.sickStage > 0 ? "The cough settles. For now." : "It steadies your hands.")
                .withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC), true);
    }

    /** A line for the journal (or nothing, while they're fine). */
    public static String journal(HauntData data, long now) {
        return switch (stage(data, now)) {
            case FINE -> "";
            case CRAVING -> "You need the substance. Finish his work: he pays in it.";
            case WITHDRAWAL -> "You need the substance. The sickness won't pass until you have some. Finish his work.";
            case SEVERE -> "You need the substance. Every day without it, the sickness gets worse. Only his work pays it.";
        };
    }
}
