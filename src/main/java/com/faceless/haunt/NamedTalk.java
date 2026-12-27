package com.faceless.haunt;

import com.faceless.ai.FallbackReplies;
import com.faceless.ai.Memories;
import com.faceless.ai.NamedMind;
import com.faceless.ai.Personas;
import com.faceless.ai.Senses;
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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Talking to the named ones (entity/NamedProxy). Say something in chat (or out loud, with voice chat) to one that's
 * near you and it answers, as itself: use its name, or be on your own with it, or go on talking to the one you were
 * talking to. Those who never speak show you what they mean. Everyone standing near sees the answer. (What they say is
 * worked out in ai/NamedMind, from who they are in ai/Personas.)
 *
 * <p>Each keeps its own opinion of each player, a few things that player has told it, and the last of what was said, for
 * as long as the world lasts. One that's come to kill you will answer you too; and if what you say really gets through
 * to it, it can change its mind (haunt/Bonds).
 */
public final class NamedTalk extends SavedData {
    /** How near someone has to be to be called by name; and to answer when nobody was named. */
    private static final int CALL = 32, NEAR = 12;
    /** Everyone this near sees what they say. */
    private static final int EARSHOT = 24;
    /** They go on listening to you this long after either of you spoke. */
    private static final int LISTENS = 20 * 30;
    private static final int TURNS = 6, FACTS = 8;

    // ================================================================ what each of them keeps about each of you

    private static final class Rec {
        int regard, talks;
        final List<String> facts = new ArrayList<>();
        /** {what you said, what they said, what they did} */
        final Deque<String[]> turns = new ArrayDeque<>();
    }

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
        return a.regard == b.regard && a.talks == b.talks && a.facts.equals(b.facts) && a.turns.size() == b.turns.size();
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
        think(player, e, "(nobody has said anything for a while. you feel like saying something: about this place, the job, them, or whatever is on your mind)");
    }

    // ================================================================ the answer

    static void think(ServerPlayer player, ProxyEntity e, String note) {
        think(player, e, note, Bonds.Turn.NONE);
    }

    static void think(ServerPlayer player, ProxyEntity e, String message, Bonds.Turn turn) {
        UUID id = player.getUUID();
        if (WAITING.containsKey(id)) {
            // still thinking about the last thing: this next (and if it's a crowd of them, the latest)
            if (!NamedMind.isNote(message)) WAITING.put(id, message);
            else if (turn.topic() != null) Correspondence.later(player, 40, p -> {
                if (e.isAlive() && !e.isRemoved()) think(p, e, message, turn); // (this one has to be said)
            });
            return;
        }
        WAITING.put(id, "");
        NamedProxy who = e.who();
        long asked = player.getServer().getTickCount();
        boolean hunting = e.getTarget() == player;
        NamedMind.answer(player.getServer(), moment(player, e, turn), message, e.getRandom(), a -> {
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
        r.turns.addLast(new String[]{message, a.says(), a.does()});
        while (r.turns.size() > TURNS) r.turns.removeFirst();
        all.setDirty();
        open(player, e);
        show(player, e, a);
        act(player, e, a.action());
        if (turn.after() != null) turn.after().run();
        if (hunting && !note && e.getTarget() == player) Bonds.heard(player, e, again ? Math.min(a.moved(), 0) : a.moved());
    }

    private static void learn(Rec r, @Nullable String fact) {
        if (fact == null) return;
        for (String known : r.facts) if (Memories.same(known, fact)) return;
        r.facts.add(fact);
        while (r.facts.size() > FACTS) r.facts.remove(0);
    }

    /** What they do, and what they say, for everyone near enough. */
    private static void show(ServerPlayer player, ProxyEntity e, NamedMind.Answer a) {
        Scenes.bubble(e, a.says().isEmpty() ? "*" + a.does() : a.says());
        String name = e.who().name;
        for (ServerPlayer p : player.serverLevel().players()) {
            if (p != player && p.distanceToSqr(e) > EARSHOT * EARSHOT) continue;
            if (!a.does().isEmpty()) p.sendSystemMessage(Component.literal(name + " " + a.does()).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            if (!a.says().isEmpty()) p.sendSystemMessage(Component.literal("<" + name + "> " + a.says()).withStyle(ChatFormatting.GRAY));
        }
    }

    /** What they've decided to do about it: only for the one they're on a job with. */
    private static void act(ServerPlayer player, ProxyEntity e, String action) {
        if (!e.named().with(player)) return;
        switch (action) {
            case NamedMind.WAIT -> e.named().waitHere(true);
            case NamedMind.COME -> e.named().waitHere(false);
            case NamedMind.FIGHT -> {
                LivingEntity foe = Partners.fight(player, e);
                if (foe == null) {
                    for (Mob m : e.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(16), m -> m instanceof Enemy && Partners.foe(player, e, m))) {
                        if (foe == null || m.distanceToSqr(player) < foe.distanceToSqr(player)) foe = m;
                    }
                }
                if (foe != null) {
                    e.named().waitHere(false);
                    e.setTarget(foe);
                }
            }
            default -> {}
        }
    }

    // ================================================================ what they know as you speak

    static NamedMind.Moment moment(ServerPlayer player, ProxyEntity e, Bonds.Turn turn) {
        Rec r = get(player.getServer()).rec(player.getUUID(), e.who().id);
        HauntData data = player.getData(ModAttachments.HAUNT);
        NamedMind.Terms terms = e.named().with(player) ? e.named().company() != null ? NamedMind.Terms.COMPANY : NamedMind.Terms.PARTNER : e.getTarget() == player ? NamedMind.Terms.HUNTING
                : ProxyEntity.his(player) ? NamedMind.Terms.SAME_SIDE : NamedMind.Terms.STRANGER;
        String order = "";
        Proxy.Mission m = Proxy.Mission.byName(data.missionType);
        if (terms == NamedMind.Terms.PARTNER && m != null) {
            order = Proxy.orderFor(data) + (m == Proxy.Mission.CUSTOM ? "" : " (" + data.missionProgress + " of " + data.missionGoal + " done)");
        }
        return new NamedMind.Moment(e.who(), player.getGameProfile().getName(), terms, order, e.named().waiting(), e.getHealth() < e.getMaxHealth() * 0.4f,
                r.regard, r.talks, List.copyOf(r.facts), List.copyOf(r.turns), around(player, e), others(player, e), Bonds.heart(player, e.who(), turn));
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
    }
}
