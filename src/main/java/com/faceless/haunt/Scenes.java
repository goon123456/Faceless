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
 * near each other pass the time of day.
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
        return e.getTarget() == null && !e.named().parleying() && now >= DONE.getOrDefault(e.getUUID(), 0L);
    }

    /** {@code friend} cares about them; {@code foe} has come to kill them. {@code gives}: whether it backs down (null: however it goes). */
    public static void argue(ServerPlayer p, ProxyEntity friend, ProxyEntity foe, @Nullable Boolean gives) {
        long now = p.getServer().overworld().getGameTime();
        DONE.put(foe.getUUID(), now + 20 * 600);
        NamedProxy a = friend.who(), b = foe.who();
        int known = between(a, b);
        double chance = 0.45 + known * 0.2 + (Bonds.of(p, b).trust - 10) * 0.008 + (friend.getHealth() - foe.getHealth()) * 0.002 + (Bonds.of(p, a).love ? 0.05 : 0);
        boolean down = gives != null ? gives : p.getRandom().nextDouble() < chance;
        String player = p.getGameProfile().getName();
        Bonds.Bond bond = Bonds.of(p, a);
        String scene = "\"" + b.key + "\" was sent by him tonight to kill " + player + ", who's standing right there. \"" + a.key + "\" " + (bond.love ? "is in love with " + player
                : "cares about " + player + " like family (a friend, never anything romantic or possessive)") + " and has stepped in between" + (bond.runaway ? ", having left him for good" : "") + ". They argue about it, briefly. "
                + (known > 0 ? "They're old friends, which makes it harder. " : known < 0 ? "They have hated each other for a long time. " : "")
                + (down ? "In the end \"" + b.key + "\" gives way, grudgingly, and says so: they'll go, tonight." : "Neither gives way. In the end \"" + b.key + "\" says they'll go through \"" + a.key + "\" if they have to.");
        String opening = NamedMind.line(a, "defend", friend.getRandom());
        List<NamedMind.Said> own = new ArrayList<>(List.of(new NamedMind.Said(false, NamedMind.line(b, "sent", foe.getRandom())),
                new NamedMind.Said(true, other(a, "defend", opening)), new NamedMind.Said(false, NamedMind.line(b, down ? "backdown" : "attack", foe.getRandom()))));
        if (!down) own.add(new NamedMind.Said(true, NamedMind.line(a, "attack", friend.getRandom())));
        play(p, friend, foe, opening, scene, own, () -> foe.getTarget() != p && foe.named().tame(), q -> {
            if (down) Bonds.backsDown(q, foe);
            else {
                friend.setTarget(foe);
                foe.setTarget(friend);
            }
        });
    }

    private static String other(NamedProxy who, String topic, String but) {
        String[] all = Personas.of(who).lines().get(topic);
        for (String l : all) if (!l.equals(but)) return l;
        return all[0];
    }

    /** Two of them with nothing much to do. */
    public static void chat(ServerPlayer p, ProxyEntity a, ProxyEntity b) {
        long next = p.getServer().overworld().getGameTime() + 20 * (240 + p.getRandom().nextInt(240));
        DONE.put(a.getUUID(), next);
        DONE.put(b.getUUID(), next);
        int known = between(a.who(), b.who());
        boolean mine = Bonds.cares(p, a.who()) || Bonds.cares(p, b.who());
        String scene = "They've run into each other, with nothing to do for a minute" + (mine ? ", near " + p.getGameProfile().getName() + ", who at least one of them has come to see" : "") + ". "
                + (known > 0 ? "They're old friends. " : known < 0 ? "They can't stand each other. " : "They know each other a bit. ")
                + "They talk about something small and ordinary: food, the cold, a job that went wrong, an old grudge, something one of them borrowed" + (mine ? ", or " + p.getGameProfile().getName() : "") + ". Nobody fights.";
        List<NamedMind.Said> own = List.of(new NamedMind.Said(true, Personas.of(a.who()).opinion(b.who(), a.getRandom(), null)), new NamedMind.Said(false, Personas.of(b.who()).opinion(a.who(), b.getRandom(), null)),
                new NamedMind.Said(true, NamedMind.line(a.who(), "idle", a.getRandom())), new NamedMind.Said(false, NamedMind.line(b.who(), "hm", b.getRandom())));
        play(p, a, b, null, scene, own, () -> a.getTarget() != null || b.getTarget() != null, q -> {});
    }

    /** They turn to each other and say it, one line after another. {@code broken}: something's come of it already (they've been talked round, or someone's hit them). */
    private static void play(ServerPlayer p, ProxyEntity a, ProxyEntity b, @Nullable String opening, String scene, List<NamedMind.Said> own,
                             java.util.function.BooleanSupplier broken, java.util.function.Consumer<ServerPlayer> then) {
        UUID id = p.getUUID();
        BUSY.add(id);
        a.named().parley(b, 220);
        b.named().parley(a, 220);
        if (opening != null) say(a, opening, p);
        long asked = p.getServer().getTickCount();
        NamedMind.between(p.getServer(), a.who(), b.who(), scene, opening, own, lines -> {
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
        if (p == null) return;
        boolean theirs = loser.named().with(p);
        say(loser, theirs ? "*goes down on one knee, holding their side, and has to go." : NamedMind.line(loser.who(), "backdown", loser.getRandom()), p);
        if (!theirs) Bonds.rest(p, loser.who());
        else Bonds.closer(p, loser.who(), 2, false);
    }

    static void forget(UUID player) {
        BUSY.remove(player);
    }
}
