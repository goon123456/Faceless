package com.faceless.voice;

import com.faceless.ai.AssemblyAI;
import com.faceless.ai.FacelessAI;
import com.faceless.ai.FallbackReplies;
import com.faceless.config.FacelessConfig;
import com.faceless.entity.FacelessEntity;
import com.faceless.haunt.Correspondence;
import com.faceless.haunt.DeadForest;
import com.faceless.haunt.ForestState;
import com.faceless.haunt.HauntData;
import com.faceless.haunt.Him;
import com.faceless.network.VoiceNoisePayload;
import com.faceless.registry.ModAttachments;
import com.faceless.registry.ModSounds;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * What he does with what he hears over Simple Voice Chat.
 *
 * In the normal world he listens all the time, but only speaks up when the talk is about him:
 * saying his name, insulting him, or friends talking about him. In the Dead Forest he hears
 * how loud you are: whispering is safe, talking draws him closer, shouting brings him straight to you.
 *
 * This class never touches Simple Voice Chat itself (see {@link FacelessVoicePlugin}), so it is
 * safe to load when that mod isn't installed.
 */
public final class VoiceHandler {
    private VoiceHandler() {}

    public static final VoiceListener LISTENER = new VoiceListener();
    /** Set by the plugin when Simple Voice Chat is installed and running. */
    public static volatile boolean voiceChatPresent;

    // ================================================================ every tick

    public static void onServerTick(ServerTickEvent.Post event) {
        if (!voiceChatPresent) return;
        MinecraftServer server = event.getServer();
        long ms = System.currentTimeMillis();
        for (VoiceListener.Utterance u : LISTENER.poll(ms)) {
            ServerPlayer player = server.getPlayerList().getPlayer(u.player());
            if (player != null) heardSpeech(player, u);
        }
        if (server.getTickCount() % 4 != 0) return;
        long now = server.overworld().getGameTime();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            HauntData pd = player.getData(ModAttachments.HAUNT);
            ForestState f = pd.forest;
            VoiceListener.Loudness loud = LISTENER.loudness(player.getUUID(), ms);
            if (f.active) {
                forestNoise(player, f, loud, now);
            } else if (pd.stage(now) >= 3 && noiseState(loud.peakDb(), loud.whispering(), FacelessConfig.TALK_DB.get(),
                    FacelessConfig.SHOUT_DB.get()) == 2) {
                com.faceless.haunt.Noise.make(player, 3f); // late at night, shouting carries
            }
        }
    }

    private static boolean listening() {
        return FacelessConfig.SPEC.isLoaded() && FacelessConfig.LISTEN_TO_VOICE.get();
    }

    /** Someone finished saying something. With an AssemblyAI key, find out what. */
    private static void heardSpeech(ServerPlayer player, VoiceListener.Utterance u) {
        if (!listening()) return;
        if (!u.whispered() && u.peakDb() < FacelessConfig.TALK_DB.get() - 10) return; // just background noise
        Clip clip = keepClip(player, u);
        // (talking to the others, if he's obsessed with them: he's jealous of whoever's near enough to hear)
        com.faceless.haunt.Obsession.spokeTo(player, Math.max(2, u.pcm().length / 48000));
        if (!AssemblyAI.enabled()) return;
        AssemblyAI.transcribe(player.getServer(), player.getUUID(), u.pcm(), (text, words) -> {
            // what it was, for the clip he kept; each word of it, for the things he'll make them say (see VoiceLures)
            if (clip != null) setText(clip, text);
            if (echoesOn() && !u.whispered()) VoiceLures.learnWords(u.player(), u.pcm(), words);
            ServerPlayer now = player.getServer().getPlayerList().getPlayer(u.player());
            if (now == null) return;
            com.faceless.ai.Names.overheard(now, text); // (what they call each other)
            hear(now, text);
        });
    }

    // ================================================================ voice echoes (off by default)

    /** A short thing someone said, kept in memory only (never saved, never sent anywhere). */
    public record Clip(UUID speaker, String name, short[] pcm, long whenMs, String text) {
        public Clip(UUID speaker, String name, short[] pcm, long whenMs) {
            this(speaker, name, pcm, whenMs, "");
        }
    }

    /** Every clip he still has of {@code speaker} (newest last). */
    public static List<Clip> clipsOf(UUID speaker, long nowMs) {
        Deque<Clip> list = CLIPS.get(speaker);
        List<Clip> out = new java.util.ArrayList<>();
        if (list == null) return out;
        synchronized (list) {
            for (Clip c : list) if (nowMs - c.whenMs() <= CLIP_LIFETIME_MS) out.add(c);
        }
        return out;
    }

    /** Everyone he has clips of. */
    public static java.util.Set<UUID> speakers() {
        return CLIPS.keySet();
    }

    /** What was said in {@code clip}, now that it's known. */
    static void setText(Clip clip, String text) {
        Deque<Clip> list = CLIPS.get(clip.speaker());
        if (list == null) return;
        synchronized (list) {
            if (list.remove(clip)) list.addLast(new Clip(clip.speaker(), clip.name(), clip.pcm(), clip.whenMs(), text));
        }
    }

    /** Plays audio at a spot in the world, heard by one player only (set by the voice chat plugin). */
    public interface EchoSink {
        void play(ServerPlayer listener, Vec3 at, short[] pcm48k);
    }

    public static volatile EchoSink echoSink;
    private static final Map<UUID, Deque<Clip>> CLIPS = new ConcurrentHashMap<>();
    /** Clips per player, and how long they're kept. */
    public static final int CLIPS_PER_PLAYER = 14;
    public static final long CLIP_LIFETIME_MS = 2 * 60 * 60 * 1000L;

    public static boolean echoesOn() {
        return FacelessConfig.SPEC.isLoaded() && FacelessConfig.VOICE_ECHO.get() && listening();
    }

    /** Remember a short, clear sentence (1-6 seconds, spoken out loud) for an echo later. */
    @Nullable
    static Clip keepClip(ServerPlayer player, VoiceListener.Utterance u) {
        if (!echoesOn() || u.whispered()) return null;
        int len = u.pcm().length;
        if (len < VoiceAudio.RATE * 7 / 10 || len > VoiceAudio.RATE * 6) return null;
        Clip clip = new Clip(player.getUUID(), player.getGameProfile().getName(), u.pcm(), System.currentTimeMillis());
        remember(clip);
        return clip;
    }

    public static void remember(Clip clip) {
        Deque<Clip> list = CLIPS.computeIfAbsent(clip.speaker(), k -> new java.util.ArrayDeque<>());
        synchronized (list) {
            list.addLast(clip);
            while (list.size() > CLIPS_PER_PLAYER) list.removeFirst();
        }
    }

    /** A recent clip to echo at {@code listener}: a friend's voice if possible, now and then their own. */
    @Nullable
    public static Clip pickClip(UUID listener, RandomSource r, long nowMs) {
        List<Clip> friends = new java.util.ArrayList<>(), own = new java.util.ArrayList<>();
        for (Deque<Clip> list : CLIPS.values()) {
            synchronized (list) {
                for (Clip c : list) {
                    if (nowMs - c.whenMs() > CLIP_LIFETIME_MS) continue;
                    (c.speaker().equals(listener) ? own : friends).add(c);
                }
            }
        }
        if (!friends.isEmpty() && (own.isEmpty() || r.nextFloat() < 0.8f)) return friends.get(r.nextInt(friends.size()));
        return own.isEmpty() ? null : own.get(r.nextInt(own.size()));
    }

    public static void forgetClips(UUID player) {
        CLIPS.remove(player);
    }

    public static void forgetAllClips() {
        CLIPS.clear();
        VoiceLures.forgetAll();
    }

    /**
     * Very rarely, at night, alone near the trees: a few seconds of something a friend said earlier,
     * slowed, muffled and echoing, from somewhere behind you in the woods. Only you hear it.
     */
    public static void maybeEcho(ServerPlayer player, HauntData data, long now, int stage) {
        if (echoSink == null || !echoesOn() || stage < 2 || data.proxy || now < data.nextMimic) return;
        ServerLevel level = player.serverLevel();
        if (level.isDay() || player.level().dimension() != Level.OVERWORLD) return;
        for (ServerPlayer other : level.players()) {
            if (other != player && !other.isSpectator() && other.distanceToSqr(player) < 48 * 48) return; // only when you're alone
        }
        if (player.getRandom().nextInt(1200 * FacelessConfig.rarity()) != 0) return;
        Clip clip = pickClip(player.getUUID(), player.getRandom(), System.currentTimeMillis());
        if (clip == null) return;
        data.nextMimic = now + HauntData.DAY * (long) FacelessConfig.rarity();
        Vec3 back = player.getViewVector(1f).multiply(1, 0, 1).normalize().scale(-(16 + player.getRandom().nextInt(10)));
        Vec3 side = new Vec3(-back.z, 0, back.x).normalize().scale(player.getRandom().nextInt(13) - 6);
        Vec3 at = player.position().add(back).add(side).add(0, 1.6, 0);
        echoSink.play(player, at, VoiceAudio.distort(clip.pcm(), player.getRandom().nextLong()));
    }

    // ================================================================ words

    private static final String[] ABOUT_HIM = {"slenderman", "tall guy", "that thing", "the stalker", "suit guy",
            "creepy guy", "the thing in the woods", "he's watching", "hes watching", "he is watching"};

    /** Is this about him? His name, or the names people give him when they're scared. */
    public static boolean aboutHim(String text) {
        if (Correspondence.mentionsHim(text)) return true;
        String t = text.toLowerCase(Locale.ROOT);
        for (String k : ABOUT_HIM) if (t.contains(k)) return true;
        return false;
    }

    /**
     * How likely he is to answer out loud someone he's curious about (or more): insults usually; being
     * talked about, sometimes; other talk while he's listening, now and then. (Strangers: see Correspondence.)
     */
    public static float replyChance(boolean about, int sentiment, boolean context) {
        if (about && sentiment < 0) return 0.7f;
        if (about) return 0.45f;
        return context ? 0.25f : 0f;
    }

    /** {@code speaker} said {@code text} out loud (from a transcript, or /faceless hear). */
    public static void hear(ServerPlayer speaker, String text) {
        // Real distress always gets the gentle answer, wherever you are.
        if (FallbackReplies.isDistress(text)) {
            Correspondence.later(speaker, 40, Correspondence::sendGentle);
            return;
        }
        HauntData data = speaker.getData(ModAttachments.HAUNT);
        if (data.forest.active || data.firstTick < 0) return;
        if (speaker.level().dimension() != Level.OVERWORLD) return;
        if (com.faceless.haunt.NamedTalk.heard(speaker, text)) return; // (said to one of the named ones, who's standing there)
        long now = speaker.getServer().overworld().getGameTime();
        boolean about = aboutHim(text);
        int sentiment = FallbackReplies.sentiment(text);
        String name = speaker.getGameProfile().getName();

        // Said where friends could hear: his secret is out.
        if (about) {
            for (ServerPlayer friend : speaker.serverLevel().players()) {
                if (friend != speaker && friend.distanceToSqr(speaker) < 48 * 48) {
                    com.faceless.ai.Events.note(speaker, "told", "they told someone about you");
                    break;
                }
            }
        }
        // Friends nearby were talking about him too: their own Faceless noticed.
        if (about) {
            for (ServerPlayer friend : speaker.serverLevel().players()) {
                if (friend != speaker && friend.distanceToSqr(speaker) < 48 * 48) friendHeard(friend, name, sentiment, now);
            }
        }

        Him.Tier tier = Him.tier(speaker);
        boolean stranger = Correspondence.stranger(speaker);
        boolean context = !stranger && Correspondence.listening(speaker, data, text, now);
        if (!about && !context) return;

        RandomSource r = speaker.getRandom();
        // The slow burn: until he has shown himself he never answers, only (rarely) knocks when you say his name.
        boolean shown = Correspondence.hasShownHimself(data, now);
        float chance = !shown ? 0f : stranger ? (about ? Correspondence.strangerChance(data.stage(now)) : 0f)
                : replyChance(about, sentiment, context);
        if (now < data.nextVoiceReply || r.nextFloat() >= chance) {
            // He stays quiet, but he heard.
            if (about && sentiment < 0) Him.add(speaker, -3, "he heard what you said about him.");
            else if (about && sentiment > 0) Him.add(speaker, 1, "he heard that.");
            if (!shown && about) Correspondence.heardHisName(speaker, data, now);
            return;
        }
        data.nextVoiceReply = now + Correspondence.replyGap(speaker);
        FacelessAI.Channel channel = Correspondence.stranger(speaker) ? FacelessAI.Channel.TERSE : FacelessAI.Channel.VOICE;
        FacelessAI.respond(speaker, name, channel, text, Correspondence.forPlayer(speaker, (p, reply) -> {
            if (reply.text().equals(FallbackReplies.GENTLE)) {
                Correspondence.sendGentle(p);
                return;
            }
            Correspondence.later(p, 40 + p.getRandom().nextInt(41), q -> {
                Correspondence.applyAffection(q, name, reply.affectionDelta(), "said");
                whisperFromHim(q, reply.text());
                Correspondence.act(q, reply);
            });
        }));
    }

    /** A friend of {@code friend} talked about him within earshot. Sometimes he mentions it. */
    private static void friendHeard(ServerPlayer friend, String speaker, int sentiment, long now) {
        HauntData data = friend.getData(ModAttachments.HAUNT);
        if (data.firstTick < 0 || data.forest.active || now < data.nextVoiceReply) return;
        if (Correspondence.stranger(friend) || friend.getRandom().nextFloat() > 0.35f) return;
        data.nextVoiceReply = now + 20 * 10;
        String line = sentiment < 0
                ? (friend.getRandom().nextBoolean() ? speaker + " shouldn't talk about me like that."
                        : "i heard what " + speaker + " said. do you agree with them?")
                : sentiment > 0 ? speaker + " said something about me. careful who you trust."
                : speaker + " is talking about me. tell them i'm listening.";
        Correspondence.later(friend, 60 + friend.getRandom().nextInt(60), q -> whisperFromHim(q, line));
    }

    /** His whisper in chat, and a faint whisper sound from wherever he's standing (or from behind you). */
    public static void whisperFromHim(ServerPlayer player, String text) {
        Him.whisper(player, text);
        List<FacelessEntity> him = player.serverLevel().getEntitiesOfClass(FacelessEntity.class,
                player.getBoundingBox().inflate(64), f -> f.isVictim(player));
        Vec3 from;
        if (!him.isEmpty()) {
            from = him.get(0).position().add(0, 2.5, 0);
        } else {
            Vec3 back = player.getViewVector(1f).multiply(1, 0, 1).normalize().scale(-12);
            from = player.position().add(back).add(0, 1.5, 0);
        }
        player.connection.send(new ClientboundSoundPacket(ModSounds.WHISPER, SoundSource.HOSTILE,
                from.x, from.y, from.z, 1.4f, 0.9f + player.getRandom().nextFloat() * 0.15f, player.getRandom().nextLong()));
    }

    // ================================================================ the Dead Forest

    /** 0 = quiet (or whispering), 1 = talking, 2 = shouting. */
    public static int noiseState(float db, boolean whispering, int talkDb, int shoutDb) {
        if (whispering || db < talkDb) return 0;
        return db < shoutDb ? 1 : 2;
    }

    /** Decibels (-60..0) as 0..100 for the on-screen meter. */
    public static int meter(float db) {
        return Math.max(0, Math.min(100, Math.round((db + 60f) / 60f * 100f)));
    }

    /** Called 5 times a second for each player in the Dead Forest. */
    public static void forestNoise(ServerPlayer player, ForestState f, VoiceListener.Loudness loud, long now) {
        if (f.pendingExit != 0) return;
        int talkDb = FacelessConfig.TALK_DB.get(), shoutDb = Math.max(talkDb + 1, FacelessConfig.SHOUT_DB.get());
        int state = noiseState(loud.peakDb(), loud.whispering(), talkDb, shoutDb);
        int level = loud.whispering() ? Math.min(meter(loud.peakDb()), meter(talkDb) - 1) : meter(loud.peakDb());
        if (level > 0 || f.syncedNoise > 0) {
            f.syncedNoise = level;
            com.faceless.network.Net.send(player, new VoiceNoisePayload(level, state, meter(talkDb), meter(shoutDb)));
        }

        FacelessEntity hunter = DeadForest.hunterFor(player);
        if (state == 2) {
            f.talkTicks = 0;
            if (now < f.nextNoise) return;
            f.nextNoise = now + 160;
            if (hunter == null) {
                f.hunterAt = Math.min(f.hunterAt, now); // you woke him
            } else {
                DeadForest.lunge(player);
            }
            FacelessConfig.hint(player, Component.literal("he heard you.").withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC));
        } else if (state == 1) {
            f.talkTicks += 4;
            if (f.talkTicks < 60) return; // three seconds of talking
            f.talkTicks = 0;
            if (hunter == null) {
                f.hunterAt -= 100; // he's coming sooner
            } else if (!FacelessEntity.isLookedAtBy(player, hunter)) {
                DeadForest.hunterStep(hunter, player, f.pages, hunter.distanceTo(player));
            }
            FacelessConfig.hint(player, Component.literal("something is moving toward your voice.")
                    .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        } else {
            f.talkTicks = Math.max(0, f.talkTicks - 2);
        }
    }
}
