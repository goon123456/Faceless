package com.faceless.haunt;

import com.faceless.ai.NamedMind;
import com.faceless.ai.Personas;
import com.faceless.config.FacelessConfig;
import com.faceless.entity.Named;
import com.faceless.entity.NamedProxy;
import com.faceless.entity.ProxyEntity;
import com.faceless.network.BubblePayload;
import com.faceless.network.Net;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * The named ones talking to each other, in front of you, in bubbles over their heads. When one that's come to kill you
 * walks into one that cares about you, they both stop, and they have it out: and then it goes back to the trees, or they
 * fight over you. (They don't kill each other: the one that's had enough goes.) Two of them who are only standing about
 * near each other pass the time of day; unless one of them is so much his that it can't stand to look at one that's gone
 * soft, or is simply out of its mind, or they've hated each other for years. Then that ends in a fight as well. You can tell
 * them to stop.
 */
public final class Scenes {
    private Scenes() {}

    /** Bubbles can be read from this far off; what they say comes up in chat for anyone this near. */
    private static final int SEEN = 48, HEARD = 24;

    /** Who'd let the other off for old times' sake (above 0), and who can't stand whom (below). */
    private static final Object[][] KNOWN = {
            {"toby", "masky", 1}, {"toby", "hoodie", 1}, {"masky", "hoodie", 2}, {"toby", "clockwork", 2}, {"jeff", "nina", 1}, {"jane", "liu", 2},
            {"jeff", "jane", -2}, {"jeff", "liu", -2}, {"observer", "firebrand", -2}, {"alex", "masky", -2}, {"alex", "hoodie", -2}, {"scars", "cursor", -1}, {"habit", "firebrand", -1}};

    static int between(NamedProxy a, NamedProxy b) {
        for (Object[] k : KNOWN) if (k[0].equals(a.key) && k[1].equals(b.key) || k[0].equals(b.key) && k[1].equals(a.key)) return (int) k[2];
        return 0;
    }

    // ================================================================ saying things

    /** A bubble over their head, for everyone who can see them. (A line starting with * is something they do.) */
    public static void bubble(ProxyEntity e, String line) {
        if (!(e.level() instanceof ServerLevel level) || line.isBlank() || line.equals("*")) return;
        BubblePayload b = new BubblePayload(e.getId(), line, 50 + line.length() * 2);
        for (ServerPlayer p : level.players()) if (p.distanceToSqr(e) < SEEN * SEEN) Net.send(p, b);
    }

    /** They say this, out loud. {@code to}: who hears it however far off they are (or null). */
    public static void say(ProxyEntity e, String line, @Nullable ServerPlayer to) {
        if (!(e.level() instanceof ServerLevel level) || e.who() == null) return;
        bubble(e, line);
        Component said = line.startsWith("*") ? Component.literal(e.who().name + " " + line.substring(1)).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC)
                : Component.literal("<" + e.who().name + "> " + line).withStyle(ChatFormatting.GRAY);
        for (ServerPlayer p : level.players()) if (p == to || p.distanceToSqr(e) < HEARD * HEARD) p.sendSystemMessage(said);
    }

    // ================================================================ having it out

    /** Going on in front of this player; and which of them have already had it out over this player (or had a chat), until when. */
    private static final Set<UUID> BUSY = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Long> DONE = new ConcurrentHashMap<>();

    /** Every couple of seconds, for each player. */
    static void look(ServerPlayer p) {
        if (!FacelessConfig.namedTalk() || BUSY.contains(p.getUUID())) return;
        List<ProxyEntity> near = p.serverLevel().getEntitiesOfClass(ProxyEntity.class, p.getBoundingBox().inflate(26), e -> e.named() != null && e.isAlive() && !e.isNoAi());
        if (near.size() < 2) return;
        long now = p.getServer().overworld().getGameTime();
        for (ProxyEntity foe : near) {
            if (foe.getTarget() != p || now < DONE.getOrDefault(foe.getUUID(), 0L)) continue;
            for (ProxyEntity friend : near) {
                if (friend == foe || friend.getTarget() == p || friend.distanceToSqr(foe) > 15 * 15 || !friend.hasLineOfSight(foe)) continue;
                if (!friend.named().with(p) && !Bonds.cares(p, friend.who())) continue;
                if (friend.named().company() == null && !Bonds.cares(p, friend.who())) continue; // (on a job with you, and nothing more to them than that)
                argue(p, friend, foe, null);
                return;
            }
        }
        if (p.getRandom().nextInt(12) != 0) return;
        for (ProxyEntity a : near) {
            if (!idle(a, now) || a.distanceToSqr(p) > 16 * 16) continue;
            for (ProxyEntity b : near) {
                if (a == b || !idle(b, now) || a.distanceToSqr(b) > 10 * 10 || !a.hasLineOfSight(b)) continue;
                chat(p, a, b);
                return;
            }
        }
    }

    private static boolean idle(ProxyEntity e, long now) {
        return e.getTarget() == null && !e.named().parleying() && e.named().home() == null && now >= DONE.getOrDefault(e.getUUID(), 0L);
    }

    /** {@code friend} cares about them; {@code foe} has come to kill them. {@code gives}: whether it backs down (null: however it goes). */
    public static void argue(ServerPlayer p, ProxyEntity friend, ProxyEntity foe, @Nullable Boolean gives) {
        long now = p.getServer().overworld().getGameTime();
        DONE.put(foe.getUUID(), now + 20 * 600);
        NamedProxy a = friend.who(), b = foe.who();
        int known = between(a, b);
        double chance = yields(b, known) + (Bonds.of(p, b).trust - 10) * 0.008 + (friend.getHealth() - foe.getHealth()) * 0.002 + (Bonds.of(p, a).love ? 0.05 : 0);
        boolean down = gives != null ? gives : p.getRandom().nextDouble() < chance;
        int devoted = Personas.of(b).devotion(), mad = Personas.of(b).madness();
        String player = p.getGameProfile().getName();
        Bonds.Bond bond = Bonds.of(p, a);
        String scene = "\"" + b.key + "\" was sent by him tonight to kill " + player + ", who's standing right there. \"" + a.key + "\" " + (bond.love ? "is in love with " + player
                : "cares about " + player + " like family (a friend, never anything romantic or possessive)") + " and has stepped in between" + (bond.runaway ? ", having left him for good" : "") + ". They argue about it, briefly. "
                + (known > 0 ? "They're old friends, which makes it harder. " : known < 0 ? "They have hated each other for a long time. " : "")
                + (devoted >= 3 ? "\"" + b.key + "\" is his, body and soul, and can't believe that one of his would stand in the way. " : devoted == 2 ? "\"" + b.key + "\" is loyal to him and calls it what it is: betraying him. " : "")
                + (mad >= 3 ? "\"" + b.key + "\" isn't sane, and it shows in what they say. " : "")
                + (down ? "In the end \"" + b.key + "\" gives way, grudgingly, and says so: they'll go, tonight." : "Neither gives way. In the end \"" + b.key + "\" says they'll go through \"" + a.key + "\" if they have to.");
        String opening = NamedMind.line(a, "defend", friend.getRandom());
        List<NamedMind.Said> own = new ArrayList<>(List.of(new NamedMind.Said(false, NamedMind.line(b, "sent", foe.getRandom())),
                new NamedMind.Said(true, other(a, "defend", opening)), new NamedMind.Said(false, NamedMind.line(b, down ? "backdown" : "attack", foe.getRandom()))));
        if (!down) own.add(new NamedMind.Said(true, NamedMind.line(a, "attack", friend.getRandom())));
        // (and one that isn't right in the head doesn't wait for the end of it)
        ProxyEntity snaps = down ? null : snaps(friend, foe, 0.15);
        play(p, friend, foe, opening, scene, own, snaps, () -> foe.getTarget() != p && foe.named().tame(), q -> {
            if (down) Bonds.backsDown(q, foe);
            else fight(friend, foe);
        });
    }

    /** How likely this one is to give way to the other, all else being equal: hardly at all if they're his to the bone, and there's no telling with the mad ones. */
    static double yields(NamedProxy foe, int known) {
        Personas.Persona p = Personas.of(foe);
        return Math.max(p.madness() >= 3 ? 0.12 : 0.02, 0.45 + known * 0.2 - (p.devotion() - 1) * 0.2 - (p.madness() - 1) * 0.08);
    }

    /** Which of the two loses it halfway through ({@code each}: how likely, for each point of madness), or neither. */
    @Nullable
    private static ProxyEntity snaps(ProxyEntity a, ProxyEntity b, double each) {
        ProxyEntity first = a.getRandom().nextBoolean() ? a : b;
        for (ProxyEntity e : List.of(first, first == a ? b : a)) {
            Personas.Persona p = Personas.of(e.who());
            if (p.lines().containsKey("snap") && e.getRandom().nextDouble() < each * p.madness()) return e;
        }
        return null;
    }

    private static void fight(ProxyEntity a, ProxyEntity b) {
        a.setTarget(b);
        b.setTarget(a);
    }

    // ================================================================ and when it's only the two of them

    /** Why two of them who were only talking come to blows: one's his and the other's gone soft; one's out of its mind; they can't stand each other. */
    enum Row { FAITH, MAD, GRUDGE }

    /** What it turns into, and which of the two starts it. */
    record Quarrel(Row why, boolean first) {}

    /** How likely {@code a} is to go for {@code b} over him, and over nothing. {@code turned}: {@code b}'s gone soft, or gone altogether. */
    static double zeal(NamedProxy a, NamedProxy b, boolean turned) {
        int d = Personas.of(a).devotion();
        return turned ? d * 0.2 : d >= 3 && Personas.of(b).devotion() == 0 ? 0.12 : 0;
    }

    static double temper(NamedProxy a, int known) {
        int m = Personas.of(a).madness();
        return m * m * 0.02 * (known > 0 ? 0.4 : known < 0 ? 1.5 : 1);
    }

    /** It's walked out on him, or it's here for somebody who isn't one of his. */
    private static boolean turned(ServerPlayer p, NamedProxy who) {
        return Bonds.left(p.getServer(), who) || Bonds.cares(p, who) && !ProxyEntity.his(p);
    }

    @Nullable
    private static Quarrel quarrel(ServerPlayer p, ProxyEntity a, ProxyEntity b) {
        // (on a job for him: they keep it to themselves, mostly)
        double by = working(a) || working(b) ? 0.4 : 1;
        int known = between(a.who(), b.who());
        boolean first = p.getRandom().nextBoolean();
        for (boolean one : new boolean[]{first, !first}) {
            NamedProxy x = (one ? a : b).who(), y = (one ? b : a).who();
            if (p.getRandom().nextDouble() < zeal(x, y, turned(p, y)) * by) return new Quarrel(Row.FAITH, one);
            if (p.getRandom().nextDouble() < temper(x, known) * by) return new Quarrel(Row.MAD, one);
        }
        return p.getRandom().nextDouble() < (known <= -2 ? 0.3 : known < 0 ? 0.12 : 0) * by ? new Quarrel(Row.GRUDGE, first) : null;
    }

    private static boolean working(ProxyEntity e) {
        return e.named().partner() != null && e.named().company() == null;
    }

    private static final java.util.regex.Pattern STOP = java.util.regex.Pattern.compile("(?i)\\b(stop|enough|knock it off|quit it|cut it out|break it up|that'?s enough|calm down|don'?t fight|no fighting|leave (?:him|her|them|it|each other) alone|get off (?:him|her|them)|back off)\\b");
    private static final Map<UUID, Long> SHOUTED = new ConcurrentHashMap<>();

    /** "stop it!", with two of them at each other's throats in front of you: the one that thinks most of you listens, or doesn't. True: it was said to them. */
    static boolean stop(ServerPlayer p, String message) {
        if (message.length() > 80 || !STOP.matcher(message).find()) return false;
        ProxyEntity best = null;
        int most = Integer.MIN_VALUE;
        for (ProxyEntity e : p.serverLevel().getEntitiesOfClass(ProxyEntity.class, p.getBoundingBox().inflate(HEARD), e -> e.named() != null && e.isAlive() && e.getTarget() instanceof ProxyEntity x && x.named() != null)) {
            int thinks = Bonds.of(p, e.who()).trust + NamedTalk.regard(p, e.who()) * 3 + (e.named().with(p) ? 25 : 0);
            if (thinks > most) {
                most = thinks;
                best = e;
            }
        }
        if (best == null || !(best.getTarget() instanceof ProxyEntity other)) return false;
        long now = p.getServer().overworld().getGameTime();
        Long last = SHOUTED.get(p.getUUID());
        if (last != null && now >= last && now - last < 80) return true; // (they heard you the first time)
        SHOUTED.put(p.getUUID(), now);
        boolean listens = p.getRandom().nextDouble() < heeds(best.who(), most);
        if (listens) {
            best.setTarget(null);
            if (other.getTarget() == best) other.setTarget(null);
        }
        NamedTalk.think(p, best, "(they shouted at you: " + message.replace("(", "").replace(")", "") + ")", new Bonds.Turn(listens ? "You were in a fight with " + other.who().name + ", and because this one told you to stop, you've stopped. "
                + "You're still out of breath and angry. A few words, no more." : "You're in the middle of a fight with " + other.who().name + ". This one is telling you to stop, and you won't. A few words, no more.", listens ? "backdown" : "no", null));
        return true;
    }

    /** How likely one that thinks this much of you is to stop when you tell it to. */
    static double heeds(NamedProxy who, int thinks) {
        return Math.min(0.95, 0.3 + thinks * 0.006 - (Personas.of(who).madness() - 1) * 0.12);
    }

    private static String other(NamedProxy who, String topic, String but) {
        String[] all = Personas.of(who).lines().get(topic);
        for (String l : all) if (!l.equals(but)) return l;
        return all[0];
    }

    /** Two of them with nothing much to do. */
    public static void chat(ServerPlayer p, ProxyEntity a, ProxyEntity b) {
        chat(p, a, b, quarrel(p, a, b));
    }

    /** (For trying it out: {@code a} turns on {@code b}, for the likeliest reason there is.) */
    public static void quarrelling(ServerPlayer p, ProxyEntity a, ProxyEntity b) {
        Personas.Persona x = Personas.of(a.who());
        chat(p, a, b, new Quarrel(x.lines().containsKey("zeal") && x.devotion() >= x.madness() ? Row.FAITH : x.lines().containsKey("snap") ? Row.MAD : Row.GRUDGE, true));
    }

    private static void chat(ServerPlayer p, ProxyEntity a, ProxyEntity b, @Nullable Quarrel q) {
        if (q != null && !q.first()) {
            chat(p, b, a, new Quarrel(q.why(), true));
            return;
        }
        long next = p.getServer().overworld().getGameTime() + 20 * (240 + p.getRandom().nextInt(240));
        DONE.put(a.getUUID(), next);
        DONE.put(b.getUUID(), next);
        int known = between(a.who(), b.who());
        boolean mine = Bonds.cares(p, a.who()) || Bonds.cares(p, b.who());
        if (q != null) {
            // it goes bad: a starts it
            String x = "\"" + a.who().key + "\"", y = "\"" + b.who().key + "\"", topic = q.why() == Row.FAITH ? "zeal" : q.why() == Row.MAD ? "snap" : "attack";
            boolean soft = turned(p, b.who());
            String scene = "They've run into each other in the woods, and it goes wrong. " + (known > 0 ? "They're old friends. " : known < 0 ? "They have hated each other for a long time. " : "They know each other a bit. ")
                    + switch (q.why()) {
                        case FAITH -> x + " belongs to him, heart and soul. " + (soft ? y + " has gone soft on " + p.getGameProfile().getName() + ", who he wants dead, and " + x + " knows it and calls it a betrayal. "
                                : y + " works for him without believing in him, and says something careless about him. ") + x + " won't let that pass. " + y + " doesn't take it back.";
                        case MAD -> x + " isn't sane. It starts as an ordinary, friendly bit of talk, and then " + x + " takes some small, harmless thing that " + y + " says or does completely the wrong way and it goes bad very fast. " + y + " doesn't understand what's happened.";
                        case GRUDGE -> "They pick at each other over something old, and neither lets it go.";
                    } + " By the end " + x + " goes for them: " + x + " has the last line, and it's the last thing said before the first blow.";
            String line = NamedMind.line(a.who(), !Personas.of(a.who()).lines().containsKey(topic) ? "attack" : topic, a.getRandom());
            List<NamedMind.Said> own = List.of(new NamedMind.Said(true, Personas.of(a.who()).opinion(b.who(), a.getRandom(), null)), new NamedMind.Said(false, Personas.of(b.who()).opinion(a.who(), b.getRandom(), null)),
                    new NamedMind.Said(true, line), new NamedMind.Said(false, NamedMind.line(b.who(), "rude", b.getRandom())), new NamedMind.Said(true, NamedMind.line(a.who(), "attack", a.getRandom())));
            play(p, a, b, null, scene, own, q.why() == Row.MAD && a.getRandom().nextBoolean() ? a : null, () -> a.getTarget() != null || b.getTarget() != null, o -> fight(a, b));
            return;
        }
        String scene = "They've run into each other, with nothing to do for a minute" + (mine ? ", near " + p.getGameProfile().getName() + ", who at least one of them has come to see" : "") + ". "
                + (known > 0 ? "They're old friends. " : known < 0 ? "They can't stand each other. " : "They know each other a bit. ")
                + "They talk about something small and ordinary: food, the cold, a job that went wrong, an old grudge, something one of them borrowed" + (mine ? ", or " + p.getGameProfile().getName() : "") + ". Nobody fights.";
        List<NamedMind.Said> own = List.of(new NamedMind.Said(true, Personas.of(a.who()).opinion(b.who(), a.getRandom(), null)), new NamedMind.Said(false, Personas.of(b.who()).opinion(a.who(), b.getRandom(), null)),
                new NamedMind.Said(true, NamedMind.line(a.who(), "idle", a.getRandom())), new NamedMind.Said(false, NamedMind.line(b.who(), "hm", b.getRandom())));
        play(p, a, b, null, scene, own, null, () -> a.getTarget() != null || b.getTarget() != null, o -> {});
    }

    /** They turn to each other and say it, one line after another. {@code broken}: something's come of it already (they've been talked round, or someone's hit them). {@code snaps}: which of them doesn't let it get to the end. */
    private static void play(ServerPlayer p, ProxyEntity a, ProxyEntity b, @Nullable String opening, String scene, List<NamedMind.Said> own, @Nullable ProxyEntity snaps,
                             java.util.function.BooleanSupplier broken, java.util.function.Consumer<ServerPlayer> then) {
        UUID id = p.getUUID();
        BUSY.add(id);
        a.named().parley(b, 220);
        b.named().parley(a, 220);
        if (opening != null) say(a, opening, p);
        long asked = p.getServer().getTickCount();
        NamedMind.between(p.getServer(), a.who(), b.who(), scene, opening, own, all -> {
            List<NamedMind.Said> lines = new ArrayList<>(all);
            if (snaps != null && Personas.of(snaps.who()).lines().containsKey("snap")) {
                // two or three lines in, and then something goes in their head
                while (lines.size() > 1 + snaps.getRandom().nextInt(2)) lines.remove(lines.size() - 1);
                lines.add(new NamedMind.Said(snaps == a, NamedMind.line(snaps.who(), "snap", snaps.getRandom())));
            }
            ServerPlayer now = p.getServer().getPlayerList().getPlayer(id);
            if (now == null) {
                BUSY.remove(id);
                return;
            }
            int first = opening == null ? 5 : (int) Math.max(5, reading(opening) - (p.getServer().getTickCount() - asked));
            line(now, a, b, lines, 0, first, broken, then);
        });
    }

    /** Long enough to read it. */
    private static int reading(String line) {
        return 34 + line.length();
    }

    private static void line(ServerPlayer p, ProxyEntity a, ProxyEntity b, List<NamedMind.Said> lines, int i, int wait, java.util.function.BooleanSupplier broken,
                             java.util.function.Consumer<ServerPlayer> then) {
        a.named().parley(b, wait + 120);
        b.named().parley(a, wait + 120);
        Correspondence.later(p, wait, q -> {
            boolean over = !here(a, q) || !here(b, q) || broken.getAsBoolean();
            if (!over && i < lines.size()) {
                NamedMind.Said s = lines.get(i);
                say(s.first() ? a : b, s.line(), q);
                line(q, a, b, lines, i + 1, reading(s.line()), broken, then);
                return;
            }
            BUSY.remove(q.getUUID());
            if (a.named() != null) a.named().parleyOver();
            if (b.named() != null) b.named().parleyOver();
            if (!over) then.accept(q);
        });
    }

    private static boolean here(ProxyEntity e, ServerPlayer p) {
        return e.isAlive() && !e.isRemoved() && e.level() == p.level() && e.distanceToSqr(p) < 64 * 64;
    }

    /** One of them has had enough of a fight with another, over somebody. */
    public static void beaten(ProxyEntity loser, ProxyEntity winner) {
        if (winner.getTarget() == loser) winner.setTarget(null);
        ServerPlayer p = winner.named() == null || winner.named().partner() == null ? loser.named().partner() : winner.named().partner();
        if (p == null) {
            // (nobody's friend, either of them)
            say(loser, NamedMind.line(loser.who(), "backdown", loser.getRandom()), null);
            return;
        }
        boolean theirs = loser.named().with(p);
        say(loser, theirs ? "*goes down on one knee, holding their side, and has to go." : NamedMind.line(loser.who(), "backdown", loser.getRandom()), p);
        if (!theirs) Bonds.rest(p, loser.who());
        else Bonds.closer(p, loser.who(), 2, false);
    }

    static void forget(UUID player) {
        BUSY.remove(player);
        SHOUTED.remove(player);
    }
}
