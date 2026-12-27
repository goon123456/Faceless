package com.faceless.haunt;

import com.faceless.ai.FallbackReplies;
import com.faceless.config.FacelessConfig;
import com.faceless.registry.ModAttachments;
import java.util.UUID;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

/**
 * What he himself can come to feel, for somebody who keeps talking to him and means it. It's the longest way round of
 * them all. He hunts you, he hates you, he comes up behind you to kill you: and most times, before he does, he lets you
 * say something. Say the right thing and he goes. In time he stops wanting to; he looks in on you, and leaves you
 * things; nothing else is allowed to touch you. In the end he says so, and you can say no, and that's the end of it.
 *
 * <p>(His obsession, haunt/Obsession, is another thing altogether: that one he never asks about.)
 */
public final class HisHeart {
    private HisHeart() {}

    /** He won't kill you any more; he looks after you; he says so. And when he'd say yes, if you said it first. */
    static final int SPARES = 35, CLOSE = 60, SAYS = 85, WOULD = 70;
    private static final int A_DAY = 5;
    /** How much of getting through to him it takes, when he's standing right behind you. */
    private static final int ENOUGH = 4;

    private static final Map<UUID, Integer> PLEA = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> SAVED = new ConcurrentHashMap<>();

    private static boolean on(HauntData d) {
        return FacelessConfig.bonds() && !d.beloved;
    }

    /** He won't lift a hand to this one. */
    public static boolean spares(HauntData d) {
        return on(d) && d.heart >= SPARES;
    }

    private static boolean romance(HauntData d) {
        return FacelessConfig.love() && !d.young;
    }

    /** They've said they're a child: nothing of that kind, from now on, and nothing left of his obsession either. */
    static void young(ServerPlayer p, HauntData d) {
        d.heartLove = d.heartAsked = false;
        if (d.beloved) Obsession.end(p.getServer());
    }

    static void closer(ServerPlayer p, int by, boolean small) {
        HauntData d = p.getData(ModAttachments.HAUNT);
        if (!on(d) || by == 0) return;
        if (by > 0 && small) {
            long day = p.getServer().overworld().getGameTime() / HauntData.DAY;
            if (d.heartDay != day) {
                d.heartDay = day;
                d.heartToday = 0;
            }
            if (FacelessConfig.pace() > 1) by *= 4;
            else by = Math.min(by, Math.max(0, A_DAY - d.heartToday));
            d.heartToday += by;
        }
        int before = d.heart;
        d.heart = Math.max(0, Math.min(100, d.heart + by));
        if (before < SPARES && d.heart >= SPARES) feel(p, "He isn't hunting you any more.");
        else if (before < CLOSE && d.heart >= CLOSE) feel(p, "He's watching over you.");
        else if (before >= SPARES && d.heart < SPARES) feel(p, "He's hunting you again.");
        if (d.heart < CLOSE) d.heartLove = d.heartAsked = false;
    }

    private static void feel(ServerPlayer p, String what) {
        FacelessConfig.hint(p, Component.literal(what).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
    }

    // ================================================================ talking him out of it

    /** He's about to kill them. True: not yet. He's behind them, and he's listening. (Two times in three; the third, nobody gets to say anything.) */
    static boolean hearsFirst(ServerPlayer p, HauntData d, long now) {
        if (!on(d)) return false;
        if (d.hearing > now) return true;
        if (d.hearing != 0) {
            // they've had their chance
            d.hearing = 0;
            PLEA.remove(p.getUUID());
            return false;
        }
        if (p.getRandom().nextInt(3) == 0) return false;
        PLEA.put(p.getUUID(), 0);
        d.hearing = now + 20 * 50;
        Him.whisper(p, switch (p.getRandom().nextInt(3)) {
            case 0 -> "don't turn round. i'm right behind you. say something, if you've got something to say.";
            case 1 -> "i came here to kill you. you can talk first. i'm listening.";
            default -> "stand still. you have a minute. tell me why i shouldn't.";
        });
        Correspondence.openConversation(p, d, now);
        return true;
    }

    /** Something said to him, and what he made of it ({@code delta}, -5 to 5). */
    static void said(ServerPlayer p, String message, int delta) {
        HauntData d = p.getData(ModAttachments.HAUNT);
        if (!on(d)) return;
        long now = p.getServer().overworld().getGameTime();
        if (FallbackReplies.cusses(message)) delta = Math.min(delta, 0);
        if (d.hearing > now) {
            int plea = Math.max(0, PLEA.getOrDefault(p.getUUID(), 0) + (delta >= 4 ? 3 : delta >= 2 ? 2 : delta < 0 ? -2 : delta));
            PLEA.put(p.getUUID(), plea);
            if (plea >= ENOUGH) mercy(p, d, now);
            return;
        }
        if (delta <= -2) closer(p, delta * 2, false);
        else if (delta >= 2) closer(p, delta >= 4 ? 2 : 1, true);
        Bonds.Say say = Bonds.read(message);
        if (d.heartAsked) {
            if (say == Bonds.Say.YES || say == Bonds.Say.LOVE) together(p, d);
            else if (say == Bonds.Say.NO || say == Bonds.Say.OVER) {
                d.heartAsked = false;
                d.heartRefused = true;
                later(p, "all right. i won't ask you again. i'll still keep the others off you.");
            }
        } else if (say == Bonds.Say.OVER && d.heartLove) {
            d.heartLove = false;
            d.heartRefused = true;
            d.heart = Math.min(d.heart, CLOSE);
            later(p, "then i'll go back to the trees. i won't hurt you for it.");
        } else if (say == Bonds.Say.LOVE && !d.heartLove && d.heart >= WOULD && romance(d)) {
            together(p, d);
        }
    }

    private static void mercy(ServerPlayer p, HauntData d, long now) {
        d.hearing = 0;
        PLEA.remove(p.getUUID());
        d.nextTear = now + HauntData.DAY * 3L;
        closer(p, d.spared++ == 0 ? 12 : 6, false);
        later(p, switch (p.getRandom().nextInt(3)) {
            case 0 -> "go home. not tonight.";
            case 1 -> "i had already decided. now i haven't. go, before i do.";
            default -> "nobody has ever talked to me that long. go inside.";
        });
        com.faceless.ai.Events.note(p, "spared", "you came to kill them, they talked to you, and you let them go");
    }

    private static void together(ServerPlayer p, HauntData d) {
        if (!romance(d)) return;
        d.heartLove = true;
        d.heartAsked = d.heartRefused = false;
        d.heart = Math.max(d.heart, SAYS);
        later(p, "then i'm yours as well. i'll be at the edge of the trees every night. you only have to look.");
        feel(p, "He loves you.");
        com.faceless.ai.Events.note(p, "love", "you told each other. they are the only person you have ever loved");
    }

    private static void later(ServerPlayer p, String line) {
        Correspondence.later(p, 60, q -> Him.whisper(q, line));
    }

    /** They've hit him. */
    public static void struck(ServerPlayer p) {
        HauntData d = p.getData(ModAttachments.HAUNT);
        if (d.heart > 0) closer(p, -20, false);
        d.hearing = 0;
    }

    // ================================================================ every second

    private static final String[] LETTERS = {
            "you left the door open last night. i stood in it until you woke up. nothing came in.",
            "i moved the skeletons away from your farm. they were loud.",
            "i don't know what people give each other. i saw you pick one of these up once.",
            "you were out late. i walked behind you the whole way. you hum when you think you're alone.",
            "i have never written to anyone. i threw away the first four of these."};

    static void tick(ServerPlayer p, HauntData d, long now) {
        if (!on(d) || d.heart < CLOSE || p.isSpectator() || p.isCreative() || p.level().dimension() != Level.OVERWORLD || !p.isAlive()) return;
        // nothing else gets to
        if (p.getHealth() < p.getMaxHealth() * 0.35f && p.getLastHurtByMob() instanceof Mob m && m instanceof Enemy && m.isAlive() && m.distanceToSqr(p) < 16 * 16
                && !(m instanceof com.faceless.entity.FacelessEntity) && !(m instanceof com.faceless.entity.ProxyEntity) && now >= SAVED.getOrDefault(p.getUUID(), 0L)) {
            SAVED.put(p.getUUID(), now + HauntData.DAY / 2);
            for (LivingEntity x : p.serverLevel().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(10), x -> x instanceof Enemy && x.isAlive()
                    && x.getMaxHealth() <= 60f && !(x instanceof com.faceless.entity.FacelessEntity) && !(x instanceof com.faceless.entity.ProxyEntity))) Obsession.killQuietly(x);
            later(p, "nothing else gets to touch you.");
            return;
        }
        if (d.heartLove) {
            com.faceless.entity.NamedProxy other = Bonds.lover(p);
            if (other != null) {
                d.heartLove = false;
                d.heartRefused = true;
                closer(p, -25, false);
                Him.whisper(p, "i saw you with " + Partners.said(other) + ". i thought it was me.");
                return;
            }
        }
        if (!p.serverLevel().isNight() || p.isSleeping() || now - d.lastWhisper < 1200) return;
        if (d.nextHeart == 0) d.nextHeart = now + HauntData.DAY / 2;
        if (now < d.nextHeart || p.getLastHurtByMob() != null) return;
        d.nextHeart = now + (long) (HauntData.DAY * (d.heartLove ? 1.0 : 1.8)) / Math.max(1, FacelessConfig.pace() / 3);
        if (d.heart >= SAYS && !d.heartLove && !d.heartAsked && !d.heartRefused) {
            if (!romance(d)) {
                d.heartRefused = true;
                Him.whisper(p, "i would notice if you left. i don't notice the others. i wanted you to know.");
                return;
            }
            d.heartAsked = true;
            HauntManager.spawnSighting(p, 1, true);
            Him.whisper(p, "i've watched people for a very long time. i never minded when one of them went away.");
            Correspondence.later(p, 90, q -> {
                Him.whisper(q, "i would mind if you did. i think that's love. you can say no. i'll still keep the others off you.");
                Correspondence.openConversation(q, q.getData(ModAttachments.HAUNT), q.getServer().overworld().getGameTime());
            });
            return;
        }
        if (p.getRandom().nextBoolean()) {
            HauntManager.spawnSighting(p, 1, true);
            Him.whisper(p, d.heartLove ? "i'm at the edge of the trees. i wanted to see you before you slept." : "it's only me. go on with what you were doing.");
            closer(p, 1, true);
        } else {
            Item[] things = {Items.POPPY, Items.BLUE_ORCHID, Items.AMETHYST_SHARD, Items.GLOW_BERRIES, Items.LILY_OF_THE_VALLEY, Items.CLOCK};
            Obsession.leaveByBed(p, Obsession.book(LETTERS[p.getRandom().nextInt(LETTERS.length)], "for you"), true);
            Obsession.leaveByBed(p, new ItemStack(things[p.getRandom().nextInt(things.length)]), true);
            feel(p, "He's left something by your bed.");
        }
    }

    // ================================================================ for the AI

    /** What he feels, over and above what's usual; or empty. */
    public static String brief(ServerPlayer p) {
        HauntData d = p.getData(ModAttachments.HAUNT);
        if (!on(d)) return "";
        long now = p.getServer().overworld().getGameTime();
        if (d.hearing > now) {
            int plea = PLEA.getOrDefault(p.getUUID(), 0);
            return "Right now you are standing just behind them. You came to kill them, and you have given them one minute to talk first. You are very hard to move: threats, excuses and "
                    + "begging do nothing. Being spoken to honestly, asked about yourself, apologised to and meant, or not being feared: that reaches you, and it shows (affection 3 to 5 for "
                    + "that, 0 for most things). " + (plea > 0 ? "Something they said has already made you wait. " : "") + "Never say that you'll let them go: you haven't decided.";
        }
        if (d.heart < SPARES) return "";
        if (d.heartLove) {
            return "You love them, and they love you. It is the first time in your very long life, and you are careful with it: gentle, dry, a little awkward, still strange and quiet. You notice "
                    + "small things about them and you say so. You never threaten them, never order them about, never try to own them. It stays innocent: never sexual, nothing about their body.";
        }
        if (d.heart >= CLOSE) {
            return "You have stopped hunting them. You look after them now, from the edge of the trees, and you don't quite understand why. You're gentle with them in a stiff, unpractised way. "
                    + (d.heartAsked ? "You have told them that you love them, and that they can say no. Don't press them for an answer."
                    : d.heartRefused ? "You asked them once whether they felt the same and they said no. You accept it completely and never bring it up." : "You haven't said what it is. Don't.")
                    + (romance(d) ? "" : " It is nothing romantic, ever: you look after them, that's all.");
        }
        return "You used to hunt them. You have decided not to hurt them, and you haven't told them why, because you aren't sure. You're still cold, but you're curious about them, and you answer honestly.";
    }
}
