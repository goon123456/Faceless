package com.faceless.haunt;

import com.faceless.ai.Deed;
import com.faceless.ai.FallbackReplies;
import com.faceless.ai.Memories;
import com.faceless.ai.NamedMind;
import com.faceless.ai.Personas;
import com.faceless.ai.Senses;
import com.faceless.ai.Sights;
import com.faceless.config.FacelessConfig;
import com.faceless.entity.NamedProxy;
import com.faceless.entity.ProxyEntity;
import com.faceless.registry.ModAttachments;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Talking to the named ones (entity/NamedProxy). Say something in chat (or out loud, with voice chat) to one that's
 * near you and it answers, as itself: use its name, or be on your own with it, or go on talking to the one you were
 * talking to. Those who never speak show you what they mean. Everyone standing near sees the answer. (What they say is
 * worked out in ai/NamedMind, from who they are in ai/Personas.)
 *
 * <p>Each keeps its own opinion of each player, the things that player has told it, the last of what was said, and what the
 * two of them have been through together, for as long as the world lasts; when a conversation's over it thinks back over
 * it. It speaks up by itself when there's a reason to ({@link #notice}), and does what it's made up its mind to do. One that's come to kill you will answer you too; and if what you say really gets through
 * to it, it can change its mind (haunt/Bonds).
 */
public final class NamedTalk extends SavedData {
    /** How near someone has to be to be called by name; and to answer when nobody was named. */
    private static final int CALL = 32, NEAR = 12;
    /** Everyone this near sees what they say. */
    private static final int EARSHOT = 24;
    /** They go on listening to you this long after either of you spoke. */
    private static final int LISTENS = 20 * 30;
    private static final int TURNS = 14, FACTS = 16, PAST = 12;
    private static final long DAY = 24000;

    // ================================================================ what each of them keeps about each of you

    private static final class Rec {
        int regard, talks;
        final List<String> facts = new ArrayList<>();
        /** {what you said, what they said, what they did} */
        final Deque<String[]> turns = new ArrayDeque<>();
        /** What they've been through, by the day it happened on: {day, what}. */
        final List<String[]> past = new ArrayList<>();
        String mood = "", wonder = "";
        /** When they last spoke, and how many things have been said since it last thought back over any of it. */
        long at;
        int fresh;
        /** (Not kept with the world.) What it expected of them, the last time; and what's just happened, one thing after another. */
        String expect = "";
        long expectAt;
        final Deque<Lately> lately = new ArrayDeque<>();
    }

    private record Lately(long at, String what) {}

    private final Map<UUID, Map<Integer, Rec>> recs = new HashMap<>();

    private static NamedTalk get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(NamedTalk::new, NamedTalk::load, null), "faceless_named_talk");
    }

    private static NamedTalk load(CompoundTag tag, HolderLookup.Provider provider) {
        NamedTalk all = new NamedTalk();
        for (Tag t : tag.getList("Recs", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            Rec r = all.rec(c.getUUID("Player"), c.getInt("Who"));
            r.regard = c.getInt("Regard");
            r.talks = c.getInt("Talks");
            for (Tag f : c.getList("Facts", Tag.TAG_STRING)) r.facts.add(f.getAsString());
            ListTag turns = c.getList("Turns", Tag.TAG_STRING);
            for (int i = 0; i + 2 < turns.size(); i += 3) r.turns.addLast(new String[]{turns.getString(i), turns.getString(i + 1), turns.getString(i + 2)});
            ListTag past = c.getList("Past", Tag.TAG_STRING);
            for (int i = 0; i + 1 < past.size(); i += 2) r.past.add(new String[]{past.getString(i), past.getString(i + 1)});
            r.mood = c.getString("Mood");
            r.wonder = c.getString("Wonder");
            r.at = c.getLong("At");
            r.fresh = c.getInt("Fresh");
        }
        return all;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        ListTag list = new ListTag();
        recs.forEach((player, of) -> of.forEach((who, r) -> {
            CompoundTag c = new CompoundTag();
            c.putUUID("Player", player);
            c.putInt("Who", who);
            c.putInt("Regard", r.regard);
            c.putInt("Talks", r.talks);
            ListTag facts = new ListTag(), turns = new ListTag();
            for (String f : r.facts) facts.add(StringTag.valueOf(f));
            for (String[] t : r.turns) for (String s : t) turns.add(StringTag.valueOf(s));
            c.put("Facts", facts);
            c.put("Turns", turns);
            ListTag past = new ListTag();
            for (String[] t : r.past) for (String s : t) past.add(StringTag.valueOf(s));
            c.put("Past", past);
            c.putString("Mood", r.mood);
            c.putString("Wonder", r.wonder);
            c.putLong("At", r.at);
            c.putInt("Fresh", r.fresh);
            list.add(c);
        }));
        tag.put("Recs", list);
        return tag;
    }

    private Rec rec(UUID player, int who) {
        return recs.computeIfAbsent(player, k -> new HashMap<>()).computeIfAbsent(who, k -> new Rec());
    }

    /** What this one makes of them: -10 (can't stand them) to 10. */
    public static int regard(ServerPlayer player, NamedProxy who) {
        return get(player.getServer()).rec(player.getUUID(), who.id).regard;
    }

    /** It thinks better, or worse, of them for something. */
    static void regard(ServerPlayer player, NamedProxy who, int by) {
        NamedTalk all = get(player.getServer());
        Rec r = all.rec(player.getUUID(), who.id);
        r.regard = Math.max(-10, Math.min(10, r.regard + by));
        all.setDirty();
    }

    /** What it remembers them saying about themselves. */
    public static List<String> facts(ServerPlayer player, NamedProxy who) {
        return List.copyOf(get(player.getServer()).rec(player.getUUID(), who.id).facts);
    }

    /** (For the tests: what goes on disk, brought back.) */
    public static boolean survivesSaving(MinecraftServer server, ServerPlayer player, NamedProxy who) {
        NamedTalk all = get(server), back = load(all.save(new CompoundTag(), server.registryAccess()), server.registryAccess());
        Rec a = all.rec(player.getUUID(), who.id), b = back.rec(player.getUUID(), who.id);
        return a.regard == b.regard && a.talks == b.talks && a.facts.equals(b.facts) && a.turns.size() == b.turns.size() && a.past.size() == b.past.size() && a.mood.equals(b.mood) && a.at == b.at;
    }

    // ================================================================ what they've been through

    /** Something they'll remember the two of them by ("they gave you a rabbit's foot"). */
    public static void lived(ServerPlayer player, NamedProxy who, String what) {
        NamedTalk all = get(player.getServer());
        Rec r = all.rec(player.getUUID(), who.id);
        r.past.removeIf(t -> t[1].equals(what)); // (the last time's the one that counts)
        r.past.add(new String[]{String.valueOf(now(player) / DAY), what});
        while (r.past.size() > PAST) r.past.remove(0);
        all.setDirty();
        lately(player, who, what);
    }

    /** Something that's just happened, in front of it: gone from its mind in a few minutes. */
    static void lately(ServerPlayer player, NamedProxy who, String what) {
        Deque<Lately> l = get(player.getServer()).rec(player.getUUID(), who.id).lately;
        if (!l.isEmpty() && l.getLast().what().equals(what)) l.removeLast();
        l.addLast(new Lately(now(player), what));
        while (l.size() > 7) l.removeFirst();
    }

    /** It's killed something, with this one by. */
    public static void killed(ServerPlayer player, ProxyEntity e, net.minecraft.world.entity.LivingEntity dead) {
        String what = dead.getName().getString().toLowerCase(java.util.Locale.ROOT);
        lately(player, e.who(), "you killed a " + what + (player.getHealth() <= 7f && dead instanceof Enemy ? ", with " + player.getGameProfile().getName() + " badly hurt beside you" : ""));
        if (player.getHealth() <= 7f && dead instanceof Enemy) lived(player, e.who(), "you got a " + what + " off them when they were nearly dead");
    }

    /** What they've been through, with how long ago. */
    public static List<String> past(ServerPlayer player, NamedProxy who) {
        List<String> out = new ArrayList<>();
        long today = now(player) / DAY;
        for (String[] t : get(player.getServer()).rec(player.getUUID(), who.id).past) {
            long ago = today - Long.parseLong(t[0]);
            out.add((ago <= 0 ? "today" : ago == 1 ? "yesterday" : ago + " days ago") + ", " + t[1]);
        }
        return out;
    }

    /** Every few seconds: anyone they were talking to, and aren't any more, thinks back over it. */
    static void tick(ServerPlayer player, long now) {
        if (!FacelessConfig.namedTalk() || now / 20 % 10 != 0) return;
        NamedTalk all = get(player.getServer());
        Map<Integer, Rec> mine = all.recs.get(player.getUUID());
        if (mine == null) return;
        mine.forEach((id, r) -> {
            if (r.fresh < 3 || now - r.at < 20 * 45) return;
            int n = Math.min(r.fresh, r.turns.size());
            r.fresh = 0;
            all.setDirty();
            NamedProxy who = NamedProxy.byId(id);
            if (who == null) return;
            List<String[]> said = new ArrayList<>(r.turns);
            NamedMind.lookBack(player.getServer(), who, player.getGameProfile().getName(), said.subList(said.size() - n, said.size()), a -> {
                if (!a.diary().isEmpty()) {
                    r.past.add(new String[]{String.valueOf(now / DAY), a.diary()});
                    while (r.past.size() > PAST) r.past.remove(0);
                }
                for (String f : a.facts()) learn(r, Memories.fit(f));
                if (!a.mood().isEmpty()) r.mood = a.mood();
                r.wonder = a.wonder();
                all.setDirty();
            });
        });
    }

    // ================================================================ who's being talked to

    /** Who you're in the middle of talking to, and when either of you last spoke. */
    private record Open(int who, long at) {}

    private static final Map<UUID, Open> OPEN = new ConcurrentHashMap<>();
    /** Waiting on an answer: and what they've said since, if anything. */
    private static final Map<UUID, String> WAITING = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> GREETED = new ConcurrentHashMap<>();

    private static long now(ServerPlayer p) {
        return p.getServer().overworld().getGameTime();
    }

    /** This one's listening to you now. */
    static void open(ServerPlayer player, ProxyEntity e) {
        OPEN.put(player.getUUID(), new Open(e.who().id, now(player)));
        e.named().face(player);
    }

    /** "slenderman, are you there": that's said to him, whoever else you were talking to. */
    private static final java.util.regex.Pattern CALLS_HIM = java.util.regex.Pattern.compile(
            "(?i)^(?:(?:hey|hi|hello|yo|ok|okay|oh)[, ]+)?(?:slender ?man|slender|slendy|faceless)(?:[,.!?]| (?:are|do|can|will|please|come|leave|help|i|i'm|where|what|why)\\b|$)");

    /** Whoever {@code message} was said to, of the named ones about; or null. */
    @Nullable
    static ProxyEntity listener(ServerPlayer player, String message) {
        if (!FacelessConfig.namedTalk() || player.isSpectator() || !player.isAlive()) return null;
        List<ProxyEntity> near = new ArrayList<>(player.serverLevel().getEntitiesOfClass(ProxyEntity.class, player.getBoundingBox().inflate(CALL),
                e -> e.named() != null && e.isAlive() && e.distanceToSqr(player) < CALL * CALL));
        if (near.isEmpty()) return null;
        near.sort(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(player)));
        Open open = OPEN.get(player.getUUID());
        if (open != null && (now(player) - open.at() > LISTENS || now(player) < open.at())) open = null;
        ProxyEntity talking = null;
        if (open != null) for (ProxyEntity e : near) if (e.who().id == open.who()) talking = e;

        // called by name. (In the middle of talking to one of them, a name further in is only who you're talking about.)
        String[] words = message.trim().split("\\s+");
        String start = String.join(" ", List.of(words).subList(0, Math.min(3, words.length)));
        for (ProxyEntity e : near) if (e.getTarget() == player && Personas.of(e.who()).named(message, true)) return e; // (come to kill you: that's who you mean)
        for (ProxyEntity e : near) {
            Personas.Persona p = Personas.of(e.who());
            if (p.named(talking == null || talking == e ? message : start, e.distanceToSqr(player) < NEAR * NEAR)) return e;
        }
        long his = player.getData(ModAttachments.HAUNT).conversationUntil - Correspondence.CONVERSATION; // (when he last spoke to you)
        boolean toHim = Correspondence.inConversation(player);
        if (CALLS_HIM.matcher(message.trim()).find()) return null;
        if (talking != null) return toHim && his > open.at() ? null : talking;
        if (toHim || Correspondence.mentionsHim(message)) return null;
        // nobody named: the nearest, if there's no one else you could mean
        for (ServerPlayer o : player.serverLevel().players()) if (o != player && !o.isSpectator() && o.distanceToSqr(player) < 20 * 20) return null;
        ProxyEntity e = near.get(0);
        return e.distanceToSqr(player) < NEAR * NEAR ? e : null;
    }

    /** (For the tests.) */
    @Nullable
    public static ProxyEntity heardBy(ServerPlayer player, String message) {
        return listener(player, message);
    }

    /** From chat. True: it was said to one of them, and he leaves it alone. (It's still said out loud: everyone sees it.) */
    static boolean onChat(ServerPlayer player, String message) {
        MinecraftServer server = player.getServer();
        if (!server.isSameThread() || message.isBlank()) return false;
        if (FacelessConfig.namedTalk() && Scenes.stop(player, message)) return true;
        ProxyEntity e = listener(player, message);
        if (e == null) return false;
        server.execute(() -> hear(player, e, message)); // (after what you said has come up)
        return true;
    }

    /** They've opened the chat box, or shut it: whoever's come to kill them, close by, waits to hear it. */
    public static void speaking(ServerPlayer player, boolean speaking) {
        if (!FacelessConfig.namedTalk() || !FacelessConfig.bonds() || player.isSpectator() || !player.isAlive()) return;
        for (ProxyEntity e : player.serverLevel().getEntitiesOfClass(ProxyEntity.class, player.getBoundingBox().inflate(CALL), e -> e.named() != null && e.getTarget() == player)) {
            if (speaking) e.named().awaits(Bonds.swayed(player, e.who()));
            else e.named().heardOut();
        }
    }

    /** From voice chat. */
    public static boolean heard(ServerPlayer player, String text) {
        if (FacelessConfig.namedTalk() && Scenes.stop(player, text)) return true;
        ProxyEntity e = listener(player, text);
        if (e == null) return false;
        hear(player, e, text);
        return true;
    }

    /** {@code player} has said {@code message} to {@code e}. */
    public static void hear(ServerPlayer player, ProxyEntity e, String message) {
        if (e.named() == null || !e.isAlive() || player.isRemoved()) return;
        String clean = message.replaceAll("\\s+", " ").trim();
        if (clean.length() > 400) clean = clean.substring(0, 400);
        if (FallbackReplies.isDistress(clean)) {
            Correspondence.later(player, 30, Correspondence::sendGentle);
            return;
        }
        open(player, e);
        if (Correspondence.mentionsHim(clean)) com.faceless.ai.Events.note(player, "told", "they talked about you to " + e.who().name);
        Bonds.age(player, clean);
        if (e.getTarget() == player && FacelessConfig.bonds()) e.named().listen();
        said(player, e, clean);
    }

    /** What they've said, with whatever it settles between them. */
    private static void said(ServerPlayer player, ProxyEntity e, String message) {
        think(player, e, message, e.getTarget() == player ? Bonds.Turn.NONE : Bonds.turn(player, e, message));
    }

    /** You've used them: they turn to you and say something, and they're listening. */
    public static void greet(ServerPlayer player, ProxyEntity e) {
        long now = now(player);
        Long last = GREETED.get(player.getUUID());
        if (last != null && now - last < 30 && now >= last) return;
        GREETED.put(player.getUUID(), now);
        open(player, e);
        player.displayClientMessage(Component.literal(e.who().name + " is listening. Say something in chat.").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), true);
        think(player, e, "(they come up to you and wait to hear what you have to say)");
    }

    /** Something nobody asked them for, now and then, while you work together. */
    public static void remark(ServerPlayer player, ProxyEntity e) {
        Open open = OPEN.get(player.getUUID());
        if (!FacelessConfig.namedTalk() || open != null && now(player) - open.at() < LISTENS || Correspondence.inConversation(player)) return;
        if (Bonds.cares(player, e.who()) && e.getRandom().nextInt(3) != 0) {
            think(player, e, e.getRandom().nextBoolean() ? "(it's quiet, and it's only the two of you. tell them something about yourself that you don't usually tell people)"
                    : "(it's quiet, and it's only the two of you. ask them something about themselves that you really want to know)");
            return;
        }
        Rec r = get(player.getServer()).rec(player.getUUID(), e.who().id);
        if (!r.wonder.isEmpty() && e.getRandom().nextInt(3) != 0) {
            String ask = r.wonder;
            r.wonder = "";
            think(player, e, "(it's been quiet for a while. there's that thing you've been meaning to ask them: " + ask + ")");
            return;
        }
        think(player, e, "(nobody has said anything for a while. you feel like saying something, or doing something: about this place, the job, them, or whatever is on your mind)");
    }

    // ================================================================ without being asked

    /** What each of them has lately spoken up about, and when it may again: one thing at a time, and never on and on about it. */
    private static final Map<UUID, Map<String, Long>> SPOKE = new ConcurrentHashMap<>();
    /** Of whoever's with one of them: health a moment ago; where they were; who they're looking at, since when; whether it was dark. */
    private static final class Eye {
        float health = -1f;
        String place = "";
        int looks;
        boolean dark, seen;
    }

    private static final Map<UUID, Eye> EYES = new ConcurrentHashMap<>();

    private static boolean may(ServerPlayer p, String what, int seconds, int between) {
        Map<String, Long> m = SPOKE.computeIfAbsent(p.getUUID(), k -> new HashMap<>());
        long now = now(p);
        Long last = m.get(what), any = m.get("");
        if (last != null && now >= last && now - last < 20L * seconds || any != null && now >= any && now - any < 20L * between) return false;
        m.put(what, now);
        m.put("", now);
        return true;
    }

    /** Twice a second, for one that's with somebody: is there anything here worth a word, or worth doing something about? */
    public static void notice(ServerPlayer p, ProxyEntity e) {
        if (!FacelessConfig.namedTalk() || p.isSpectator() || !p.isAlive() || e.distanceToSqr(p) > 20 * 20) return;
        Eye eye = EYES.computeIfAbsent(p.getUUID(), k -> new Eye());
        NamedProxy who = e.who();
        String name = p.getGameProfile().getName();
        // something coming up behind them: no time to think about that
        for (Mob m : p.serverLevel().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(9, 4, 9), m -> m instanceof Enemy && m.getTarget() == p && !(m instanceof ProxyEntity))) {
            boolean behind = p.getViewVector(1f).dot(m.position().subtract(p.position()).normalize()) < -0.25;
            boolean creeper = m instanceof net.minecraft.world.entity.monster.Creeper;
            if (!behind || p.distanceToSqr(m) < 2 || !e.hasLineOfSight(m) || !may(p, "behind", 25, 3)) continue;
            String what = m.getName().getString().toLowerCase(java.util.Locale.ROOT);
            boolean talks = Personas.of(who).mode() == Personas.Mode.SPEAKS;
            String line = !talks ? "*points past you, fast." : creeper ? "behind you! run!" : "behind you!";
            if (who == NamedProxy.TOBY) line = creeper ? "b-behind you! r-run!" : "b-behind you!";
            e.getLookControl().setLookAt(m);
            e.gesture(ProxyEntity.POINT);
            Scenes.say(e, line, p);
            lately(p, who, "a " + what + " came up behind " + name + " and you warned them");
            break;
        }
        float had = eye.health;
        eye.health = p.getHealth();
        if (had >= 0 && had - p.getHealth() >= 3f) {
            var by = p.getLastHurtByMob();
            lately(p, who, by != null && p.tickCount - p.getLastHurtByMobTimestamp() < 30 ? by == e ? "you hit " + name : "a " + by.getName().getString().toLowerCase(java.util.Locale.ROOT) + " hurt " + name : name + " got hurt");
        }
        if (WAITING.containsKey(p.getUUID()) || e.getTarget() != null || Correspondence.inConversation(p)) return;
        // hungry, and there's something in a pocket: here
        if (p.getFoodData().getFoodLevel() <= 8 && !e.named().busy() && e.distanceToSqr(p) < 7 * 7) {
            for (net.minecraft.world.item.ItemStack s : e.named().pockets()) {
                if (!s.has(net.minecraft.core.component.DataComponents.FOOD) || !may(p, "food", 120, 10)) continue;
                e.named().does(p, List.of(new Deed(Deed.GIVE, "food")));
                report(p, e, "(they looked hungry, so you've just handed them the " + s.getHoverName().getString().toLowerCase(java.util.Locale.ROOT) + " you had in your pocket)", "eat something.|holds it out to you.");
                return;
            }
        }
        boolean dark = p.level().dimension() == net.minecraft.world.level.Level.OVERWORLD && p.level().getDayTime() % 24000 > 12800 && p.level().getDayTime() % 24000 < 23000;
        boolean fell = eye.seen && dark && !eye.dark;
        String place = p.level().dimension() == net.minecraft.world.level.Level.NETHER ? "the nether" : p.getY() < 50 && !p.level().canSeeSky(p.blockPosition().above()) ? "underground" : "outside";
        boolean went = eye.seen && !place.equals(eye.place) && !place.equals("outside");
        eye.dark = dark;
        eye.place = place;
        eye.seen = true;
        // (everything after this is conversation: it takes somebody who can hold one)
        if (!com.faceless.ai.Online.plenty()) return;
        Open open = OPEN.get(p.getUUID());
        boolean talking = open != null && now(p) - open.at() < 20 * 12;
        boolean looks = e.distanceToSqr(p) < 5 * 5 && p.getViewVector(1f).dot(e.getEyePosition().subtract(p.getEyePosition()).normalize()) > 0.985;
        eye.looks = looks ? eye.looks + 1 : 0;
        if (p.getHealth() <= 6f && had > 6f && may(p, "hurt", 180, 15)) {
            think(p, e, "(" + name + " is badly hurt, just now. you've seen it" + NamedMind.OR_NOTHING);
        } else if (!talking && went && may(p, "place", 400, 90)) {
            think(p, e, "(the two of you have just come into " + (place.equals("underground") ? "a cave, under the ground" : place) + NamedMind.OR_NOTHING);
        } else if (!talking && fell && may(p, "dark", 1100, 60)) {
            think(p, e, "(it's just got dark, and you're both still out here" + NamedMind.OR_NOTHING);
        } else if (!talking && eye.looks > 9 && may(p, "looks", 420, 60)) {
            eye.looks = 0;
            think(p, e, "(they've been looking straight at you for a good few seconds and haven't said a word" + NamedMind.OR_NOTHING);
        }
    }

    /** How something they set out to do has gone. {@code plain}: what they say about it with no AI ("words|what they do if they never speak"). */
    public static void report(ServerPlayer player, ProxyEntity e, String note, String plain) {
        lately(player, e.who(), note.substring(1, note.length() - 1).replaceAll("(?s)\\. tell them.*", ""));
        think(player, e, note, Bonds.Turn.NONE, plain);
    }

    /** What they can see from where they are, in words (for one that's gone to look). */
    public static String seen(ProxyEntity e, ServerPlayer p) {
        List<Sights.Sight> all = new ArrayList<>(Sights.of(e, p));
        all.removeIf(s -> s.kind() == Sights.Kind.PLACE || s.kind() == Sights.Kind.ITEM || s.what().equals("flowers") || s.entity() instanceof ProxyEntity);
        return Sights.describe(all.subList(0, Math.min(6, all.size())), e.position());
    }

    private static final java.util.regex.Pattern ALL_OF_YOU = java.util.regex.Pattern.compile("(?i)\\b(you two|you both|both of you|you guys|everyone|everybody|all of you|you lot|you all|y'?all)\\b");

    /** Another of them standing there has heard all that: it might have something to say about it. */
    private static void chipIn(ServerPlayer player, ProxyEntity e, String message, NamedMind.Answer a) {
        if (NamedMind.isNote(message) || a.line().length() < 3 || e.getTarget() != null) return;
        boolean asked = ALL_OF_YOU.matcher(message).find();
        for (ProxyEntity x : player.serverLevel().getEntitiesOfClass(ProxyEntity.class, e.getBoundingBox().inflate(9), x -> x != e && x.named() != null && x.isAlive() && x.getTarget() == null && !x.named().parleying())) {
            lately(player, x.who(), player.getGameProfile().getName() + " said \"" + message + "\" to " + e.who().name + ", who " + (a.says().isEmpty() ? a.does() : "said \"" + a.words() + "\""));
            if (!asked && (!com.faceless.ai.Online.plenty() || e.getRandom().nextInt(4) != 0 || !may(player, "chip", 40, 0))) continue;
            Correspondence.later(player, 45, p -> {
                if (!x.isAlive() || x.isRemoved() || x.getTarget() != null) return;
                think(p, x, asked ? "(they said that to both of you: \"" + message + "\". " + e.who().name + " has answered. now you)"
                        : "(you've been standing there listening to the two of them. you might have something to say about it, to either of them" + NamedMind.OR_NOTHING);
            });
            return;
        }
    }

    // ================================================================ the answer

    static void think(ServerPlayer player, ProxyEntity e, String note) {
        think(player, e, note, Bonds.Turn.NONE);
    }

    static void think(ServerPlayer player, ProxyEntity e, String message, Bonds.Turn turn) {
        think(player, e, message, turn, null);
    }

    private static void think(ServerPlayer player, ProxyEntity e, String message, Bonds.Turn turn, @Nullable String plain) {
        UUID id = player.getUUID();
        if (WAITING.containsKey(id)) {
            // still thinking about the last thing: this next (and if it's a crowd of them, the latest)
            if (!NamedMind.isNote(message)) WAITING.put(id, message);
            else if (turn.topic() != null || plain != null) Correspondence.later(player, 40, p -> {
                if (e.isAlive() && !e.isRemoved()) think(p, e, message, turn, plain); // (this one has to be said)
            });
            return;
        }
        WAITING.put(id, "");
        NamedProxy who = e.who();
        long asked = player.getServer().getTickCount();
        boolean hunting = e.getTarget() == player;
        NamedMind.answer(player.getServer(), moment(player, e, turn, plain), message, e.getRandom(), a -> {
            String next = WAITING.remove(id);
            ServerPlayer p = player.getServer().getPlayerList().getPlayer(id);
            if (p == null) return;
            // they take a moment, longer for more words (less what the thinking took)
            int took = (int) (player.getServer().getTickCount() - asked);
            int delay = Math.max(4, Math.min(60, 12 + a.line().length() / 3) - took);
            Correspondence.later(p, delay, q -> answered(q, who, message, a, turn, hunting));
            if (next != null && !next.isEmpty()) {
                Correspondence.later(p, delay + 10, q -> {
                    ProxyEntity x = NamedProxies.find(q.getServer(), who);
                    if (x != null && x.named() != null && x.isAlive()) said(q, x, next);
                });
            }
        });
    }

    private static void answered(ServerPlayer player, NamedProxy who, String message, NamedMind.Answer a, Bonds.Turn turn, boolean hunting) {
        ProxyEntity e = NamedProxies.find(player.getServer(), who);
        if (e == null || e.named() == null || !e.isAlive() || e.level() != player.level() || e.distanceToSqr(player) > 48 * 48) return;
        NamedTalk all = get(player.getServer());
        Rec r = all.rec(player.getUUID(), who.id);
        boolean note = NamedMind.isNote(message);
        // (the same thing over again doesn't get through twice)
        boolean again = false;
        for (String[] t : r.turns) again |= !note && t[0].equalsIgnoreCase(message);
        if (!note) {
            r.talks++;
            int feeling = FallbackReplies.cusses(message) ? Math.min(a.feeling(), 0) : a.feeling();
            // (they come round to people slowly, and go off them faster)
            if (feeling < 0 || feeling > 0 && e.getRandom().nextInt(2) == 0) r.regard = Math.max(-10, Math.min(10, r.regard + Integer.signum(feeling) * (feeling < -2 ? 2 : 1)));
            if (!hunting && !again && feeling != 0) Bonds.closer(player, who, feeling > 0 ? feeling : feeling * 2, feeling > 0);
            learn(r, Memories.fit(Memories.overheard(message)));
            learn(r, Memories.fit(a.remember()));
        }
        if (!a.mood().isEmpty()) r.mood = a.mood();
        r.expect = a.expect();
        r.expectAt = now(player);
        if (a.says().isEmpty() && a.does().isEmpty() && a.body().isEmpty() && a.deeds().isEmpty()) return; // (they'd nothing to say)
        r.turns.addLast(new String[]{message.replace(NamedMind.OR_NOTHING, ")"), String.join("\n", a.says()), a.does()});
        while (r.turns.size() > TURNS) r.turns.removeFirst();
        r.at = now(player);
        r.fresh++;
        all.setDirty();
        open(player, e);
        show(player, e, a);
        // (having just brought them a thing, it doesn't go and bring it to them again)
        boolean brought = note && message.contains("giv") && message.contains("them");
        act(player, e, brought ? a.deeds().stream().filter(d -> !d.act().equals(Deed.GIVE) && !d.act().equals(Deed.FETCH)).toList() : a.deeds(), note);
        if (turn.after() != null) turn.after().run();
        if (hunting && !note && e.getTarget() == player) Bonds.heard(player, e, again ? Math.min(a.moved(), 0) : a.moved());
        else if (!note && Captured.keeping(player, e)) Captured.said(player, e, again ? Math.min(a.moved(), 0) : a.moved());
        chipIn(player, e, message, a);
    }

    private static void learn(Rec r, @Nullable String fact) {
        if (fact == null) return;
        for (String known : r.facts) if (Memories.same(known, fact)) return;
        r.facts.add(fact);
        while (r.facts.size() > FACTS) r.facts.remove(0);
    }

    /** What they do, and what they say, for everyone near enough: one thing after another, as fast as anybody talks. */
    private static void show(ServerPlayer player, ProxyEntity e, NamedMind.Answer a) {
        byte body = body(a);
        if (body != 0) {
            if (body == ProxyEntity.POINT && a.does().isEmpty() && a.says().isEmpty()) return;
            e.gesture(body);
        }
        String name = e.who().name;
        if (!a.does().isEmpty()) {
            if (a.says().isEmpty()) Scenes.bubble(e, "*" + a.does());
            tell(player, e, Component.literal(name + " " + a.does()).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        }
        int after = 0;
        for (String s : a.says()) {
            Consumer<ServerPlayer> say = p -> {
                if (!e.isAlive() || e.isRemoved()) return;
                Scenes.bubble(e, s);
                tell(p, e, Component.literal("<" + name + "> " + s).withStyle(ChatFormatting.GRAY));
            };
            if (after == 0) say.accept(player);
            else {
                Correspondence.later(player, after, say);
                e.named().face(player);
            }
            after += 26 + s.length() * 3 / 4;
        }
    }

    private static void tell(ServerPlayer to, ProxyEntity e, Component line) {
        for (ServerPlayer p : to.serverLevel().players()) if (p == to || p.distanceToSqr(e) < EARSHOT * EARSHOT) p.sendSystemMessage(line);
    }

    /** What their body does with it: what they meant it to, or what it says they did. */
    private static byte body(NamedMind.Answer a) {
        String d = " " + a.does() + " ", b = a.body();
        if (b.equals("shake") || d.matches(".*\\bshakes? (?:his|her|their|its|a|the)? ?head\\b.*")) return ProxyEntity.SHAKE;
        if (b.equals("nod") || d.contains(" nod")) return ProxyEntity.NOD;
        if (b.equals("shrug") || d.contains(" shrug")) return ProxyEntity.SHRUG;
        if (b.equals("wave") || d.matches(".*\\bwaves?\\b.*")) return ProxyEntity.WAVE;
        if (b.equals("beckon") || d.contains(" beckon")) return ProxyEntity.BECKON;
        if (b.equals("point") || d.matches(".*\\bpoints?\\b.*")) return ProxyEntity.POINT;
        return d.matches(".*\\b(?:holds? (?:it|out)|offers?|hands?) .*") ? ProxyEntity.OFFER : 0;
    }

    /** What they've made up their mind to do about it; unless it's plainly a bad idea, once they've had a proper look. */
    private static void act(ServerPlayer player, ProxyEntity e, List<Deed> deeds, boolean own) {
        if (deeds.isEmpty() || e.getTarget() == player) return;
        List<Sights.Sight> sees = Sights.of(e, player);
        for (Deed d : deeds) {
            String not = Foresight.against(player, e, d, sees);
            if (not == null) continue;
            if (!own) Scenes.say(e, Personas.of(e.who()).mode() == Personas.Mode.SPEAKS ? not.split("\\|")[0] : "*" + not.split("\\|")[1], player);
            return;
        }
        if (!e.named().with(player)) {
            // (one of the others, met by the way: it'll keep them company for a bit)
            if (deeds.get(0).act().equals(Deed.LEAVE) || !mayGoAlong(player, e)) return;
            e.named().hangAbout(player, 20 * 60 * 4);
        }
        e.named().does(player, deeds);
    }

    /** Not on a job with them, and not after them: would it do anything for them at all? */
    private static boolean mayGoAlong(ServerPlayer player, ProxyEntity e) {
        return FacelessConfig.bonds() && e.getTarget() == null && !e.isNoAi() && !e.named().tame() && !e.named().parleying() && (ProxyEntity.his(player) || Bonds.holds(player, e.who()));
    }

    // ================================================================ what they know as you speak

    static NamedMind.Moment moment(ServerPlayer player, ProxyEntity e, Bonds.Turn turn, @Nullable String plain) {
        Rec r = get(player.getServer()).rec(player.getUUID(), e.who().id);
        HauntData data = player.getData(ModAttachments.HAUNT);
        NamedMind.Terms terms = e.named().with(player) ? e.named().company() != null ? NamedMind.Terms.COMPANY : NamedMind.Terms.PARTNER : e.getTarget() == player ? NamedMind.Terms.HUNTING : Captured.keeping(player, e) ? NamedMind.Terms.KEEPING
                : ProxyEntity.his(player) ? NamedMind.Terms.SAME_SIDE : NamedMind.Terms.STRANGER;
        String order = "";
        Proxy.Mission m = Proxy.Mission.byName(data.missionType);
        if (terms == NamedMind.Terms.PARTNER && m != null) {
            order = Proxy.orderFor(data) + (m == Proxy.Mission.CUSTOM ? "" : " (" + data.missionProgress + " of " + data.missionGoal + " done)");
        }
        if (terms == NamedMind.Terms.KEEPING) order = String.valueOf(Captured.minutesLeft(player));
        long now = now(player);
        // (with plenty to go round, all of what was said; without, the last of it)
        List<String[]> turns = new ArrayList<>(r.turns);
        int keep = com.faceless.ai.Online.plenty() ? 12 : 6;
        if (terms == NamedMind.Terms.HUNTING) keep = 5;
        if (turns.size() > keep) turns = turns.subList(turns.size() - keep, turns.size());
        List<Sights.Sight> sees = Sights.of(e, player);
        List<String> can = new ArrayList<>();
        if (terms == NamedMind.Terms.PARTNER || terms == NamedMind.Terms.COMPANY) can.addAll(Deed.ALL);
        else if (terms != NamedMind.Terms.HUNTING && terms != NamedMind.Terms.KEEPING && mayGoAlong(player, e)) can.addAll(Deed.ALL);
        if (terms == NamedMind.Terms.PARTNER) can.remove(Deed.LEAVE); // (he sent them: it isn't up to them)
        List<String> lately = new ArrayList<>();
        for (Lately l : r.lately) if (now - l.at() < 20 * 60 * 8 && now >= l.at()) lately.add(com.faceless.ai.Events.ago(now - l.at()) + ": " + l.what());
        List<String> things = new ArrayList<>();
        for (net.minecraft.world.item.ItemStack s : e.named().pockets()) things.add(s.getCount() + " " + s.getHoverName().getString().toLowerCase(java.util.Locale.ROOT));
        long ago = r.at == 0 || now < r.at ? 0 : now - r.at;
        NamedMind.Life life = new NamedMind.Life(ago < DAY / 2 ? r.mood : "", past(player, e.who()), Sights.describe(sees, e.position()), e.named().doing(), String.join(", ", things),
                ago < 2400 ? "" : ago < DAY ? com.faceless.ai.Events.ago(ago) : ago < DAY * 2 ? "yesterday" : ago / DAY + " days ago", NamedMind.today(e.who(), now / DAY), r.wonder,
                lately, now - r.expectAt < 20 * 120 ? r.expect : "", Foresight.of(player, e, sees), can, plain);
        return new NamedMind.Moment(e.who(), player.getGameProfile().getName(), terms, order, e.named().waiting(), e.getHealth() < e.getMaxHealth() * 0.4f,
                r.regard, r.talks, List.copyOf(r.facts), List.copyOf(turns), around(player, e), others(player, e), Bonds.heart(player, e.who(), turn), life);
    }

    /** Where you both are, and how you look, in plain words. */
    private static String around(ServerPlayer player, ProxyEntity e) {
        Senses.Snapshot s = Senses.of(player);
        StringBuilder b = new StringBuilder("You are both ").append(s.place()).append(s.biome().isEmpty() ? "" : ", in the " + s.biome()).append(". It's ").append(s.time())
                .append(s.weather().equals("clear") ? "" : ", " + s.weather()).append('.');
        if (s.village()) b.append(" There's a village right here.");
        if (s.home()) b.append(" This is where they live.");
        String mine = e.getMainHandItem().isEmpty() ? "" : e.getMainHandItem().getHoverName().getString().toLowerCase(java.util.Locale.ROOT);
        if (!mine.isEmpty()) b.append(" In your hand: ").append(mine).append('.');
        b.append(" They have ").append(s.holding().isEmpty() ? "nothing in their hands" : "this in their hand: " + s.holding())
                .append(s.masked() ? ", and his white mask on" : "").append(". They look ").append(s.hurt() ? "badly hurt" : s.hungry() ? "hungry" : "all right").append('.');
        int ill = Sickness.felt(player, player.getData(ModAttachments.HAUNT));
        if (ill > 0) b.append(" They've caught his sickness, the one people get from being near him: ").append(ill >= 3 ? "they're coughing blood and can hardly stand" : ill == 2 ? "a bad cough, with blood in it" : "a cough that won't go")
                .append(". (You know that cough. Say something about it if it's natural, not every time.)");
        if (s.monsters() > (e.getTarget() == null ? 0 : 1)) b.append(" There are monsters close by.");
        if (s.himNear()) b.append(" He is close by, in the trees. You can feel it.");
        if (e.getTarget() != null && e.getTarget() != player) b.append(" You are fighting ").append(e.getTarget().getName().getString()).append('.');
        return b.toString();
    }

    /** Anyone else there: other players, and others of the named ones. */
    private static String others(ServerPlayer player, ProxyEntity e) {
        List<String> names = new ArrayList<>();
        for (ServerPlayer p : player.serverLevel().players()) {
            if (p != player && !p.isSpectator() && p.distanceToSqr(e) < EARSHOT * EARSHOT) names.add(p.getGameProfile().getName() + (ProxyEntity.his(p) ? " (one of his proxies)" : ""));
        }
        for (ProxyEntity x : player.serverLevel().getEntitiesOfClass(ProxyEntity.class, e.getBoundingBox().inflate(EARSHOT), x -> x != e && x.named() != null)) names.add(x.who().name);
        return String.join(", ", names);
    }

    /** (They've left.) */
    public static void forget(UUID player) {
        OPEN.remove(player);
        WAITING.remove(player);
        GREETED.remove(player);
        SPOKE.remove(player);
        EYES.remove(player);
    }
}
