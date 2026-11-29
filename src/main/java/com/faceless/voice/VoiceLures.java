package com.faceless.voice;

import com.faceless.ai.AssemblyAI;
import com.faceless.ai.Events;
import com.faceless.ai.Memories;
import com.faceless.config.FacelessConfig;
import com.faceless.haunt.Correspondence;
import com.faceless.haunt.HauntData;
import com.faceless.haunt.HauntManager;
import com.faceless.haunt.Him;
import com.faceless.haunt.PageManager;
import com.faceless.world.Woods;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * He calls you away in a friend's voice. From what people say over voice chat he keeps short clips (see VoiceHandler)
 * and, when a speech-to-text key tells him which word is which, every word on its own. At night, when you're alone and
 * that friend is nowhere near, their voice calls from the trees: something they really said ("come here", "help"), or
 * words of theirs cut out and put together into something they never said ("tim... come here... i found something"). It
 * calls three times, each from further off. Go and look, and it isn't them.
 *
 * <p>All of it lives in memory only: nothing is written to disk, and it's gone when the server stops.
 */
public final class VoiceLures {
    private VoiceLures() {}

    /** Each speaker's words, cut out of what they said: the latest of each. */
    private static final Map<UUID, LinkedHashMap<String, short[]>> BANK = new ConcurrentHashMap<>();
    public static final int WORDS_PER_PLAYER = 400;
    /** What he'd make them say (NAME: what the listener's called), best first. */
    private static final String[][] PHRASES = {
            {"NAME", "come", "here"}, {"NAME", "help", "me"}, {"NAME", "where", "are", "you"}, {"NAME", "over", "here"}, {"NAME", "look", "at", "this"},
            {"come", "here"}, {"help", "me"}, {"over", "here"}, {"where", "are", "you"}, {"i", "found", "something"}, {"come", "look", "at", "this"},
            {"follow", "me"}, {"come", "with", "me"}, {"i", "need", "help"}, {"wait", "for", "me"}, {"this", "way"}, {"come", "on"}, {"NAME"},
            {"help"}, {"hey"}, {"hello"}};
    /** Things people really say that call someone over. */
    private static final String[] CALLING = {"come", "here", "help", "hey", "where", "look", "follow", "over", "guys", "wait", "hello", "anyone", "quick"};

    /** One calling, under way. */
    private static final class Lure {
        UUID speaker;
        String speakerName = "";
        Vec3 dir = Vec3.ZERO, last;
        int calls;
        long nextAt, until;
    }

    private static final Map<UUID, Lure> LURES = new ConcurrentHashMap<>();

    public static void forgetAll() {
        BANK.clear();
        LURES.clear();
    }

    // ================================================================ their words

    /** Cuts each word of {@code pcm} (48 kHz) out and keeps it, for {@code speaker}. */
    public static void learnWords(UUID speaker, short[] pcm, List<AssemblyAI.Word> words) {
        if (words.isEmpty()) return;
        LinkedHashMap<String, short[]> bank = BANK.computeIfAbsent(speaker, k -> new LinkedHashMap<>());
        int perMs = VoiceAudio.RATE / 1000;
        synchronized (bank) {
            for (AssemblyAI.Word w : words) {
                String word = w.text().toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}']", "");
                if (word.isEmpty() || w.confidence() < 0.5f) continue;
                int from = Math.max(0, (w.startMs() - 30) * perMs), to = Math.min(pcm.length, (w.endMs() + 45) * perMs);
                int len = to - from;
                if (len < VoiceAudio.RATE / 9 || len > VoiceAudio.RATE * 3 / 2) continue;
                bank.remove(word);
                bank.put(word, java.util.Arrays.copyOfRange(pcm, from, to));
            }
            var it = bank.keySet().iterator();
            while (bank.size() > WORDS_PER_PLAYER && it.hasNext()) {
                it.next();
                it.remove();
            }
        }
    }

    public static int wordsKnown(UUID speaker) {
        LinkedHashMap<String, short[]> bank = BANK.get(speaker);
        return bank == null ? 0 : bank.size();
    }

    /**
     * Something {@code speaker} never said, in their voice: the first of his phrases he has every word of, calling
     * the listener by {@code name} if he has that too. Null if he hasn't the words.
     */
    @Nullable
    public static short[] stitch(UUID speaker, @Nullable String name, RandomSource r) {
        LinkedHashMap<String, short[]> bank = BANK.get(speaker);
        if (bank == null) return null;
        synchronized (bank) {
            List<List<short[]>> can = new ArrayList<>();
            for (String[] phrase : PHRASES) {
                List<short[]> pieces = new ArrayList<>();
                for (String word : phrase) {
                    short[] cut = bank.get(word.equals("NAME") ? (name == null ? "" : name.toLowerCase(Locale.ROOT)) : word);
                    if (cut == null) {
                        pieces = null;
                        break;
                    }
                    pieces.add(cut);
                }
                if (pieces != null) can.add(pieces);
            }
            if (can.isEmpty()) return null;
            // mostly the best he can make (the longest, with their name in it), sometimes another
            List<short[]> pieces = can.get(r.nextInt(3) == 0 ? r.nextInt(can.size()) : r.nextInt(Math.min(2, can.size())));
            return VoiceAudio.join(pieces, pieces.size() > 1 ? 90 : 0);
        }
    }

    /** Is this something that calls a person over? */
    public static boolean calling(String text) {
        String t = " " + text.toLowerCase(Locale.ROOT).replaceAll("[^a-z' ]", " ") + " ";
        for (String w : CALLING) if (t.contains(" " + w + " ")) return true;
        return false;
    }

    /** The sound to call {@code listener} with, and whose voice it is; null if he has no one's he can use. */
    @Nullable
    static Object[] voiceFor(ServerPlayer listener, RandomSource r) {
        long ms = System.currentTimeMillis();
        List<UUID> speakers = new ArrayList<>();
        for (UUID id : VoiceHandler.speakers()) {
            if (id.equals(listener.getUUID()) || VoiceHandler.clipsOf(id, ms).isEmpty()) continue;
            ServerPlayer them = listener.getServer().getPlayerList().getPlayer(id);
            // not while the real one is close enough to be seen, or heard saying "that wasn't me"
            if (them != null && them.level() == listener.level() && them.distanceToSqr(listener) < 64 * 64) continue;
            speakers.add(id);
        }
        if (speakers.isEmpty()) return null;
        UUID speaker = speakers.get(r.nextInt(speakers.size()));
        List<VoiceHandler.Clip> clips = VoiceHandler.clipsOf(speaker, ms);
        String speakerName = clips.get(0).name();
        // what the listener's friends call them out loud; or their username, said aloud
        String name = Memories.calledBy(listener);
        short[] made = r.nextInt(3) != 0 ? stitch(speaker, name != null ? name : listener.getGameProfile().getName(), r) : null;
        if (made != null) return new Object[] {made, speaker, speakerName};
        List<VoiceHandler.Clip> good = new ArrayList<>(), brief = new ArrayList<>();
        for (VoiceHandler.Clip c : clips) {
            if (c.pcm().length > VoiceAudio.RATE * 4) continue;
            brief.add(c);
            if (calling(c.text())) good.add(c);
        }
        List<VoiceHandler.Clip> from = !good.isEmpty() ? good : !brief.isEmpty() ? brief : clips;
        return new Object[] {from.get(r.nextInt(from.size())).pcm(), speaker, speakerName};
    }

    // ================================================================ the calling

    /** Every second, for each haunted player: now and then, at night, alone, it starts; and once started, goes on. */
    public static void tick(ServerPlayer player, HauntData data, long now, int stage) {
        Lure lure = LURES.get(player.getUUID());
        if (lure != null) {
            go(player, data, lure, now, stage);
            return;
        }
        if (VoiceHandler.echoSink == null || !VoiceHandler.echoesOn() || stage < 2 || data.proxy || now < data.nextMimic) return;
        ServerLevel level = player.serverLevel();
        if (player.level().dimension() != Level.OVERWORLD || (level.isDay() && !Woods.in(player))) return;
        for (ServerPlayer other : level.players()) {
            if (other != player && !other.isSpectator() && other.distanceToSqr(player) < 48 * 48) return; // only when you're alone
        }
        if (player.getRandom().nextInt(500 * FacelessConfig.rarity()) != 0) return;
        if (start(player, now)) data.nextMimic = now + HauntData.DAY / 2 * (long) FacelessConfig.rarity();
    }

    /** Starts calling {@code player} away. False if he has no voice to do it with (or no way of making a sound). */
    public static boolean start(ServerPlayer player, long now) {
        if (VoiceHandler.echoSink == null) return false;
        RandomSource r = player.getRandom();
        Object[] voice = voiceFor(player, r);
        if (voice == null) return false;
        Lure lure = new Lure();
        lure.speaker = (UUID) voice[1];
        lure.speakerName = (String) voice[2];
        // away from home (out of the light, out of what keeps him off), or just away
        BlockPos home = PageManager.home(player);
        Vec3 away = player.position().subtract(Vec3.atCenterOf(home)).multiply(1, 0, 1);
        lure.dir = away.lengthSqr() > 1 && away.lengthSqr() < 96 * 96 ? away.normalize().yRot((r.nextFloat() - 0.5f) * 1.2f)
                : Vec3.directionFromRotation(0, r.nextFloat() * 360f);
        lure.nextAt = now;
        lure.until = now + 20 * 90;
        LURES.put(player.getUUID(), lure);
        call(player, lure, (short[]) voice[0], now);
        return true;
    }

    private static void call(ServerPlayer player, Lure lure, short[] pcm, long now) {
        RandomSource r = player.getRandom();
        double far = 15 + 9 * lure.calls + r.nextInt(4);
        Vec3 at = player.position().add(lure.dir.scale(far)).add(new Vec3(-lure.dir.z, 0, lure.dir.x).scale(r.nextInt(7) - 3));
        int y = player.serverLevel().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(at.x), (int) Math.floor(at.z));
        lure.last = new Vec3(at.x, Math.abs(y - player.getY()) < 12 ? y : player.getY(), at.z);
        VoiceHandler.EchoSink sink = VoiceHandler.echoSink;
        if (sink != null) sink.play(player, lure.last.add(0, 1.6, 0), VoiceAudio.far(pcm, r.nextLong()));
        lure.calls++;
        lure.nextAt = now + 20 * (7 + r.nextInt(5));
    }

    private static void go(ServerPlayer player, HauntData data, Lure lure, long now, int stage) {
        if (now > lure.until || player.level().dimension() != Level.OVERWORLD || !player.isAlive()) {
            LURES.remove(player.getUUID());
            return;
        }
        // they came to where it was calling from
        if (lure.last != null && player.position().distanceToSqr(lure.last) < 7 * 7) {
            LURES.remove(player.getUUID());
            Events.note(player, "lured", "you called them out into the dark in " + lure.speakerName + "'s voice, and they came");
            HauntManager.spawnSighting(player, Math.max(2, stage), true);
            String who = lure.speakerName;
            if (Correspondence.hasShownHimself(data, now)) {
                Correspondence.later(player, 50, p -> Him.whisper(p, p.getRandom().nextBoolean() ? "that wasn't " + who.toLowerCase(Locale.ROOT) + "."
                        : who.toLowerCase(Locale.ROOT) + " isn't here."));
            }
            return;
        }
        if (now < lure.nextAt || lure.calls >= 3) return;
        Object[] voice = voiceFor(player, player.getRandom());
        if (voice == null) {
            LURES.remove(player.getUUID());
            return;
        }
        call(player, lure, (short[]) voice[0], now);
    }

    public static boolean luring(ServerPlayer player) {
        return LURES.containsKey(player.getUUID());
    }
}
