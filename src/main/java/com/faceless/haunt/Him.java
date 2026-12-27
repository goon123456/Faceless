package com.faceless.haunt;

import com.faceless.network.DialoguePayload;
import com.faceless.registry.ModAttachments;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/**
 * Him: how he speaks to you (a plain grey line in chat, from nowhere, that only you see), and how he regards you.
 *
 * He doesn't love anyone, to begin with (what he can come to feel, over many days, is haunt/HisHeart). His regard runs from -100 (he hates you: you ran, you hurt him, you were cruel to him) up
 * to a little above nothing (wary: he's watching you, that's all). Nothing you do makes him fond of you. The closest
 * anyone comes is being his favorite: a proxy who has done a hundred and fifty jobs for him (see {@link Favorite}).
 */
public final class Him {
    private Him() {}

    public enum Tier {
        /** He hates you. */
        HOSTILE,
        /** He's watching you. Everyone starts here, and this is as warm as he gets. */
        WARY,
        /** His favorite proxy: pleased with them, in his way (see {@link Favorite}). */
        FAVORITE;

        public static Tier of(int regard) {
            return regard < -40 ? HOSTILE : WARY;
        }
    }

    /**
     * Where you stand with him, more finely than {@link Tier}: six steps down from wary into hatred, and two above it
     * that aren't warmth, only use. Nobody's told which they are: they find out from what he does (and a faint line when
     * it changes).
     */
    public enum Standing {
        /** He means to kill you, and comes for it every night. */
        MARKED(-100, 2.5, "You are marked. He is coming for you."),
        /** He's after you: his kills come twice as often. */
        HUNTED(-89, 2.0, "He is hunting you now."),
        /** He hates you (this and below is {@link Tier#HOSTILE}): he can kill. */
        HATED(-69, 1.6, "He hates you."),
        DISLIKED(-40, 1.3, "He has taken a dislike to you."),
        NOTICED(-22, 1.12, "He has noticed you. Not kindly."),
        /** Where everyone starts. */
        WARY(-8, 1.0, "He only watches you again."),
        /** Earned by being of use to him (his work, offerings): he bothers you a little less. Not fondness. */
        TOLERATED(10, 0.85, "He tolerates you."),
        USEFUL(20, 0.7, "He finds you useful. That is all it is.");

        /** The lowest regard that's still this. */
        public final int from;
        /** How much more often he shows himself and does things to you (1: as for anyone). */
        public final double pressure;
        /** The faint line you get on arriving here. */
        public final String hint;

        Standing(int from, double pressure, String hint) {
            this.from = from;
            this.pressure = pressure;
            this.hint = hint;
        }

        public static Standing of(int regard) {
            Standing best = MARKED;
            for (Standing s : values()) if (regard >= s.from) best = s;
            return best;
        }

        /** Worse than wary. */
        public boolean disliked() {
            return ordinal() < WARY.ordinal();
        }
    }

    public static Standing standing(HauntData data) {
        return Standing.of(data.affection);
    }

    /** How much more (or less) often than usual he's at you, for where you stand with him. */
    public static double pressure(HauntData data) {
        return Standing.of(data.affection).pressure;
    }

    /** As high as his regard goes: useful to him. (Kind words only ever get you to {@link #KIND_CEILING}.) */
    public static final int CEILING = 30;
    /** As far as kindness gets you: wary. Past that it has to be earned (see {@link #earn}). */
    public static final int KIND_CEILING = 9;

    public static Tier tier(ServerPlayer player) {
        HauntData data = player.getData(ModAttachments.HAUNT);
        return Favorite.is(data) ? Tier.FAVORITE : Tier.of(data.affection);
    }

    /** A save from when he could be won over: back down to wary. */
    public static void enforceCeiling(HauntData data) {
        if (data.affection > CEILING) data.affection = CEILING;
    }

    /** Kindness counts for little (and never past wary); cruelty counts double. */
    public static final float GAIN_SCALE = 1f / 3f, LOSS_SCALE = 2f;

    /**
     * How a raw change becomes a real one. Fractions are carried over in {@code carry}, so small things still add up,
     * slowly. Returns {whole change, new carry}.
     */
    public static float[] scaled(int delta, float carry) {
        float exact = delta > 0 ? delta * GAIN_SCALE + carry : delta * LOSS_SCALE + carry;
        int whole = (int) exact; // toward zero
        return new float[] {whole, exact - whole};
    }

    private static final int WARY_ORDINAL = Standing.WARY.ordinal();

    /** Changes his regard; {@code feedback} is shown faintly above the hotbar. */
    public static void add(ServerPlayer player, int delta, @Nullable String feedback) {
        if (delta == 0) return;
        HauntData data = player.getData(ModAttachments.HAUNT);
        float[] r = scaled(delta, delta > 0 == data.affectionCarry >= 0 ? data.affectionCarry : 0f);
        data.affectionCarry = r[1];
        int whole = (int) r[0];
        if (whole > 0) whole = Math.max(0, Math.min(whole, KIND_CEILING - data.affection)); // words don't get you past wary
        change(player, data, whole, feedback);
    }

    /** Being of use to him (his work done, an offering): the only thing that takes you past wary. Not scaled. */
    public static void earn(ServerPlayer player, int amount) {
        if (amount > 0) HisHeart.closer(player, 1, true);
        change(player, player.getData(ModAttachments.HAUNT), amount, null);
    }

    /** Sets his regard exactly (endings, commands): no scaling. */
    public static void set(ServerPlayer player, int value) {
        HauntData data = player.getData(ModAttachments.HAUNT);
        data.affectionCarry = 0f;
        change(player, data, value - data.affection, null);
    }

    private static void change(ServerPlayer player, HauntData data, int delta, @Nullable String feedback) {
        Tier before = Tier.of(data.affection);
        Standing stood = Standing.of(data.affection);
        data.affection = Math.max(-100, Math.min(CEILING, data.affection + delta));
        Standing stands = Standing.of(data.affection);
        if (stands != stood && Correspondence.hasShownHimself(data, player.getServer().overworld().getGameTime())) {
            // a faint line, no number: worse reads as it is; better, only that it's eased (unless it's somewhere new)
            String line = stands.ordinal() < stood.ordinal() || stands.ordinal() > WARY_ORDINAL ? stands.hint
                    : stands == Standing.WARY ? stands.hint : "He hates you a little less.";
            com.faceless.config.FacelessConfig.hint(player, Component.literal(line)
                    .withStyle(stands.ordinal() < stood.ordinal() ? ChatFormatting.DARK_RED : ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
        }
        if (feedback != null) {
            com.faceless.config.FacelessConfig.hint(player, Component.literal(feedback)
                    .withStyle(delta < 0 ? ChatFormatting.DARK_RED : ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
        }
        if (before != Tier.HOSTILE && Tier.of(data.affection) == Tier.HOSTILE
                && Correspondence.hasShownHimself(data, player.getServer().overworld().getGameTime())) {
            whisper(player, "i will remember this.");
        }
    }

    // ================================================================ his voice

    /** A line from him in chat: grey, lowercase, from nowhere. Only you see it. */
    public static void whisper(ServerPlayer player, String text) {
        // For a minute after he speaks, he's listening for your answer in chat.
        HauntData data = player.getData(ModAttachments.HAUNT);
        long now = player.getServer().overworld().getGameTime();
        if (now - data.lastWhisper > 80) {
            // A soft, wrong-sounding hum just behind you (not for every line in a burst of them).
            Vec3 behind = player.position().subtract(player.getViewVector(1f).multiply(1, 0, 1).normalize().scale(2)).add(0, 1.5, 0);
            player.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
                    com.faceless.registry.ModSounds.HUM, SoundSource.HOSTILE, behind.x, behind.y, behind.z,
                    0.45f, 0.95f + player.getRandom().nextFloat() * 0.1f, player.getRandom().nextLong()));
        }
        data.lastWhisper = now;
        player.sendSystemMessage(line(text));
    }

    /** How his words look in chat: just a plain grey line, no name, seen by you alone. */
    public static Component line(String text) {
        return Component.literal(text).withStyle(ChatFormatting.GRAY);
    }

    /**
     * A slow, slightly out-of-tune music box from where he left something. If that's far away, you still hear it
     * faintly, from that direction.
     */
    public static void musicBox(ServerPlayer player, Vec3 at) {
        if (player.level().dimension() != net.minecraft.world.level.Level.OVERWORLD) return;
        Vec3 from = at;
        double dist = player.position().distanceTo(at);
        if (dist > 14) from = player.position().add(at.subtract(player.position()).normalize().scale(12));
        player.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
                com.faceless.registry.ModSounds.MUSIC_BOX, SoundSource.HOSTILE, from.x, from.y + 1, from.z,
                dist > 14 ? 0.5f : 0.9f, 1f, player.getRandom().nextLong()));
    }

    /** True if every block in the box is air: nothing there that anyone could miss. */
    public static boolean isOpenAir(ServerLevel level, BlockPos from, BlockPos to) {
        for (BlockPos p : BlockPos.betweenClosed(from, to)) {
            if (!level.isLoaded(p) || !level.getBlockState(p).isAir()) return false;
        }
        return true;
    }

    /** Splits a letter into book pages of at most {@code max} characters, breaking between words. */
    public static List<String> splitPages(String text, int max) {
        List<String> pages = new ArrayList<>();
        String rest = text.trim();
        while (rest.length() > max) {
            int cut = rest.lastIndexOf("\n\n", max);
            if (cut < max / 2) cut = rest.lastIndexOf(' ', max);
            if (cut <= 0) cut = max;
            pages.add(rest.substring(0, cut).trim());
            rest = rest.substring(cut).trim();
        }
        if (!rest.isEmpty() || pages.isEmpty()) pages.add(rest);
        return pages;
    }

    // ================================================================ talking, face to face

    private record Pending(Dialogues.Node node) {}

    private static final Map<UUID, Pending> PENDING = new HashMap<>();
    private static final Map<UUID, String> LAST_NODE = new HashMap<>();

    public static boolean canTalk(ServerPlayer player, long now) {
        HauntData data = player.getData(ModAttachments.HAUNT);
        return now >= data.nextDialogue && !PENDING.containsKey(player.getUUID());
    }

    /**
     * He's close enough to speak. His words arrive in chat, and for a little while after, whatever you type goes only
     * to him (your friends don't see it) and he answers (see Correspondence).
     */
    public static void startDialogue(ServerPlayer player) {
        HauntData data = player.getData(ModAttachments.HAUNT);
        long now = player.getServer().overworld().getGameTime();
        data.nextDialogue = now + 20 * 60 * 6; // every few minutes at most
        Dialogues.Node node = Dialogues.pick(tier(player), data.proxy, LAST_NODE.get(player.getUUID()), player.getRandom());
        LAST_NODE.put(player.getUUID(), node.id());
        whisper(player, node.line().replace("{name}", player.getGameProfile().getName()).replace("\n", " "));
        Correspondence.openConversation(player, data, now);
    }

    public static void onChoice(ServerPlayer player, int choice) {
        Pending pending = PENDING.remove(player.getUUID());
        if (pending == null) return;
        Dialogues.Option[] options = pending.node().options();
        if (choice < 0 || choice >= options.length) {
            add(player, -2, "you looked away from him.");
            return;
        }
        Dialogues.Option option = options[choice];
        add(player, option.delta(), option.delta() < 0 ? "he didn't like that." : null);
        com.faceless.network.Net.send(player, new DialoguePayload(
                option.reply().replace("{name}", player.getGameProfile().getName()), List.of()));
    }
}
