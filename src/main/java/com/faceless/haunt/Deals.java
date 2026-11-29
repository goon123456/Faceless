package com.faceless.haunt;

import com.faceless.ai.Events;
import com.faceless.entity.CorpseEntity;
import com.faceless.entity.FacelessEntity;
import com.faceless.registry.ModBlocks;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * You can buy him off, for a day. Ask him what he wants and he names it: blood, poured out under his mark; and once
 * you've bought him off twice, one of the villagers as well, laid under it. Pay, and for a whole day he does nothing to
 * you at all. Then he's back, and the next day costs more. It's never a way out, only time.
 */
public final class Deals {
    private Deals() {}

    private static final Pattern ASKING = Pattern.compile(
            "\\b(deal|trade|bargain|your price|the price|what do you want|what will it take|make it stop|buy you off|leave me alone for|pay you|what can i give)\\b");
    /** Bottles of blood for each bargain in turn (a bucket is three). */
    private static final int[] BLOOD = {2, 3, 5, 8};

    public static int blood(int dealsMade) {
        return BLOOD[Math.min(dealsMade, BLOOD.length - 1)];
    }

    /** From the third bargain on he wants a body too. */
    public static boolean body(int dealsMade) {
        return dealsMade >= 2;
    }

    /** They said {@code message} to him: if it's asking what he'd take to leave them be, his answer (and the bargain's on); or null. */
    @Nullable
    public static String ask(ServerPlayer player, String message) {
        if (!ASKING.matcher(message.toLowerCase(java.util.Locale.ROOT)).find()) return null;
        HauntData data = player.getData(com.faceless.registry.ModAttachments.HAUNT);
        long now = player.getServer().overworld().getGameTime();
        if (data.proxy) return "you're mine. there's nothing to buy.";
        if (now < data.peaceUntil) return "you've paid. i'll be back when it runs out.";
        if (data.dealBlood <= 0 && !data.dealBody) {
            data.dealBlood = blood(data.dealsMade);
            data.dealBody = body(data.dealsMade);
        }
        return owed(data);
    }

    /** What's still owed, in his words. */
    public static String owed(HauntData data) {
        String blood = data.dealBlood > 0 ? "blood. " + data.dealBlood + (data.dealBlood == 1 ? " bottle" : " bottles") + ", poured out under my mark." : "";
        String body = data.dealBody ? (blood.isEmpty() ? "" : " and ") + "one of the villagers. dead. laid under my mark." : "";
        return blood + body + " then you get a day without me." + (data.dealsMade > 0 ? " it costs more each time." : "");
    }

    /** Blood poured out under his mark by {@code player} ({@code levels}: a bottle one, a bucket three). True if it went toward a bargain. */
    public static boolean onOffering(ServerPlayer player, HauntData data, int levels, long now) {
        if (data.dealBlood <= 0) return false;
        data.dealBlood = Math.max(0, data.dealBlood - levels);
        settle(player, data, now);
        return true;
    }

    /** A body set down by {@code player}: a villager's, under his mark, when that's what he asked for. He takes it. */
    public static void onBody(ServerPlayer player, CorpseEntity body) {
        HauntData data = player.getData(com.faceless.registry.ModAttachments.HAUNT);
        if (!data.dealBody || !"minecraft:villager".equals(body.kind())) return;
        ServerLevel level = player.serverLevel();
        boolean mark = false;
        for (BlockPos p : BlockPos.betweenClosed(body.blockPosition().offset(-4, -2, -4), body.blockPosition().offset(4, 4, 4))) {
            if (level.getBlockState(p).is(ModBlocks.HIS_MARK.get())) mark = true;
        }
        if (!mark) return;
        data.dealBody = false;
        body.discard();
        level.playSound(null, body.blockPosition(), com.faceless.registry.ModSounds.TELEPORT.get(), net.minecraft.sounds.SoundSource.HOSTILE, 0.8f, 0.7f);
        settle(player, data, player.getServer().overworld().getGameTime());
    }

    private static void settle(ServerPlayer player, HauntData data, long now) {
        if (data.dealBlood > 0 || data.dealBody) {
            Him.whisper(player, "more. " + owed(data));
            return;
        }
        data.dealsMade++;
        data.peaceUntil = now + HauntData.DAY;
        for (FacelessEntity him : player.serverLevel().getEntitiesOfClass(FacelessEntity.class, player.getBoundingBox().inflate(96), f -> f.isVictim(player))) him.discard();
        Him.whisper(player, "a day. then i'm back.");
        Events.note(player, "deal", "they paid you to leave them alone for a day, and you took it");
    }

    /** Once a second: when the day they paid for runs out, he says so. */
    public static void tick(ServerPlayer player, HauntData data, long now) {
        if (data.peaceUntil != 0 && now >= data.peaceUntil) {
            data.peaceUntil = 0;
            if (Correspondence.hasShownHimself(data, now)) Him.whisper(player, "time's up.");
        }
    }
}
