package com.faceless.haunt;

import com.faceless.ai.NamedMind;
import com.faceless.ai.Personas;
import com.faceless.config.FacelessConfig;
import com.faceless.entity.Named;
import com.faceless.entity.NamedProxy;
import com.faceless.entity.ProxyEntity;
import com.faceless.registry.ModAttachments;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

/**
 * What the named ones come to feel about you. They start out coming to kill you. Say something that really gets through
 * to one (what that is, is different for each: faceless/hearts.txt) and it stops to listen; get through often enough and
 * it lets you go. From there it goes slowly, over many days: it won't hurt you any more; it comes to see you; it turns up
 * when you're in trouble; and in the end it's your truest friend, or (the ones who are grown up in their own stories, and
 * only if you want it) you're in love.
 *
 * <p>It can go wrong: hit them, or give your heart to two of them, and they're hurt, and they can turn on you. And he
 * notices when one of his goes soft. He says so; he says so again, less kindly; then you choose: give them back to him,
 * or keep them and have the rest sent after you both.
 */
public final class Bonds extends SavedData {
    /** They won't hurt you; they care about you (visits, help); they'll tell you so. And when they'd say yes, if you said it first. */
    public static final int TRUCE = 35, CLOSE = 60, SAYS = 85, WOULD = 70, MOST = 100;
    private static final long DAY = 24000L;
    /** Most that talk and small things can bring you closer in one day. */
    private static final int A_DAY = 9;
    /** How much of getting through to them it takes before they let you go: the first time; once they know you. */
    private static final int FIRST = 6, AGAIN = 4;

    /** What one of them feels about one player. */
    public static final class Bond {
        public int trust, spared, suspicion, warned;
        /** In love, both of you; or, for the ones who'll only ever be a friend, sworn to it. */
        public boolean love, friend;
        /** They've told you, and are waiting to hear; you've turned them down; he's to have them no longer. */
        public boolean asked, refused, runaway;
        public boolean jealous;
        long peaceUntil, wrongedUntil, nextVisit, nextHelp, nextNote, warnedAt, chooseBy, jealousAt, loveSince, askAgain, giftDay = -1, day = -1;
        int today;

        CompoundTag save() {
            CompoundTag c = new CompoundTag();
            c.putIntArray("N", new int[]{trust, spared, suspicion, warned, today});
            c.putByteArray("B", new byte[]{b(love), b(friend), b(asked), b(refused), b(runaway), b(jealous)});
            c.putLongArray("T", new long[]{peaceUntil, wrongedUntil, nextVisit, nextHelp, nextNote, warnedAt, chooseBy, jealousAt, loveSince, askAgain, giftDay, day});
            return c;
        }

        private static byte b(boolean v) {
            return (byte) (v ? 1 : 0);
        }

        static Bond load(CompoundTag c) {
            Bond b = new Bond();
            int[] n = c.getIntArray("N");
            byte[] f = c.getByteArray("B");
            long[] t = c.getLongArray("T");
            if (n.length < 5 || f.length < 6 || t.length < 12) return b;
            b.trust = n[0];
            b.spared = n[1];
            b.suspicion = n[2];
            b.warned = n[3];
            b.today = n[4];
            b.love = f[0] != 0;
            b.friend = f[1] != 0;
            b.asked = f[2] != 0;
            b.refused = f[3] != 0;
            b.runaway = f[4] != 0;
            b.jealous = f[5] != 0;
            b.peaceUntil = t[0];
            b.wrongedUntil = t[1];
            b.nextVisit = t[2];
            b.nextHelp = t[3];
            b.nextNote = t[4];
            b.warnedAt = t[5];
            b.chooseBy = t[6];
            b.jealousAt = t[7];
            b.loveSince = t[8];
            b.askAgain = t[9];
            b.giftDay = t[10];
            b.day = t[11];
            return b;
        }
    }

    private final Map<UUID, Map<NamedProxy, Bond>> bonds = new HashMap<>();

    public static Bonds get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Bonds::new, Bonds::load, null), "faceless_bonds");
    }

    private static Bonds load(CompoundTag tag, HolderLookup.Provider provider) {
        Bonds all = new Bonds();
        for (Tag t : tag.getList("Bonds", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            NamedProxy who = NamedProxy.byId(c.getInt("Who"));
            if (who != null) all.bonds.computeIfAbsent(c.getUUID("Player"), k -> new EnumMap<>(NamedProxy.class)).put(who, Bond.load(c));
        }
        return all;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        ListTag list = new ListTag();
        bonds.forEach((player, of) -> of.forEach((who, b) -> {
            CompoundTag c = b.save();
            c.putUUID("Player", player);
            c.putInt("Who", who.id);
            list.add(c);
        }));
        tag.put("Bonds", list);
        return tag;
    }

    /** (For the tests: what goes on disk, brought back.) */
    public static boolean survivesSaving(ServerPlayer p, NamedProxy who) {
        Bonds all = get(p.getServer()), back = load(all.save(new CompoundTag(), p.registryAccess()), p.registryAccess());
        return back.bonds.containsKey(p.getUUID()) && back.bonds.get(p.getUUID()).containsKey(who) && back.bonds.get(p.getUUID()).get(who).save().equals(of(p, who).save());
    }

    /** What this one feels about them (kept from now on). */
    public static Bond of(ServerPlayer p, NamedProxy who) {
        return get(p.getServer()).bonds.computeIfAbsent(p.getUUID(), k -> new EnumMap<>(NamedProxy.class)).computeIfAbsent(who, k -> new Bond());
    }

    /** The same, if they've ever felt anything. */
    @Nullable
    static Bond known(ServerPlayer p, NamedProxy who) {
        Map<NamedProxy, Bond> m = get(p.getServer()).bonds.get(p.getUUID());
        return m == null ? null : m.get(who);
    }

    private static Map<NamedProxy, Bond> all(ServerPlayer p) {
        Map<NamedProxy, Bond> m = get(p.getServer()).bonds.get(p.getUUID());
        return m == null ? Map.of() : m;
    }

    private static void changed(ServerPlayer p) {
        get(p.getServer()).setDirty();
    }

    private static long now(ServerPlayer p) {
        return p.getServer().overworld().getGameTime();
    }

    // ================================================================ where you stand with them

    /** They won't lift a hand to this one: not tonight, or not any more. */
    public static boolean holds(ServerPlayer p, @Nullable NamedProxy who) {
        if (who == null || !FacelessConfig.bonds()) return false;
        Bond b = known(p, who);
        if (b == null) return false;
        long now = now(p);
        return now >= b.wrongedUntil && (b.trust >= TRUCE || now < b.peaceUntil);
    }

    /** They care about this one. */
    static boolean cares(ServerPlayer p, NamedProxy who) {
        Bond b = known(p, who);
        return b != null && b.trust >= CLOSE && holds(p, who);
    }

    /** They've kept one of his from him, and he's sent the rest: they're not one of his any more, whatever they wear. */
    public static boolean defying(ServerPlayer p) {
        if (!FacelessConfig.bonds()) return false;
        for (Map.Entry<NamedProxy, Bond> e : all(p).entrySet()) {
            if (e.getValue().runaway && NamedProxies.get(p.getServer()).state(e.getKey()) != NamedProxies.DEAD) return true;
        }
        return false;
    }

    /** Who they're in love with, of the named ones, if anyone. */
    @Nullable
    static NamedProxy lover(ServerPlayer p) {
        for (Map.Entry<NamedProxy, Bond> e : all(p).entrySet()) if (e.getValue().love) return e.getKey();
        return null;
    }

    /** This one has left him for somebody: he can't send it anywhere. */
    static boolean left(MinecraftServer server, NamedProxy who) {
        for (Map<NamedProxy, Bond> m : get(server).bonds.values()) if (m.containsKey(who) && m.get(who).runaway) return true;
        return false;
    }

    /** Can it turn into love at all: they're grown up in their own story, whoever runs the world allows it, and the player hasn't said they're a child. */
    public static boolean romance(ServerPlayer p, NamedProxy who) {
        return FacelessConfig.love() && Personas.of(who).grown() && !p.getData(ModAttachments.HAUNT).young;
    }

    /** They and this one grow closer, by something that happened or was said ({@code small}: only so much of that in a day). */
    static void closer(ServerPlayer p, NamedProxy who, int by, boolean small) {
        if (!FacelessConfig.bonds()) return;
        Bond b = of(p, who);
        long now = now(p), day = now / DAY;
        if (now < b.wrongedUntil && by > 0) return;
        if (by > 0 && small) {
            by *= FacelessConfig.pace() > 1 ? 4 : 1;
            if (b.day != day) {
                b.day = day;
                b.today = 0;
            }
            int most = FacelessConfig.pace() > 1 ? 1000 : A_DAY;
            by = Math.min(by, Math.max(0, most - b.today));
            b.today += by;
        }
        int before = b.trust;
        b.trust = Math.max(0, Math.min(MOST, b.trust + by));
        if (before < TRUCE && b.trust >= TRUCE) feel(p, who.name + " won't hurt you any more.");
        else if (before < CLOSE && b.trust >= CLOSE) feel(p, who.name + " worries about you.");
        else if (before >= TRUCE && b.trust < TRUCE) feel(p, who.name + " doesn't trust you now.");
        changed(p);
    }

    private static void feel(ServerPlayer p, String what) {
        FacelessConfig.hint(p, Component.literal(what).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
    }

    // ================================================================ talking one out of it

    /** How far you've got with the one that's after you, this time. */
    private static final Map<UUID, Map<NamedProxy, int[]>> SWAY = new ConcurrentHashMap<>();

    private static int[] sway(ServerPlayer p, NamedProxy who) {
        return SWAY.computeIfAbsent(p.getUUID(), k -> new ConcurrentHashMap<>()).computeIfAbsent(who, k -> new int[2]);
    }

    /** Something they've said has got through to it, this time round. */
    static boolean swayed(ServerPlayer p, NamedProxy who) {
        int[] s = sway(p, who);
        return s[0] > 0 && p.getServer().getTickCount() - s[1] <= 20 * 90;
    }

    /** One that's after them has heard what they had to say. {@code moved}: how far it got through (-1 to 3). True: it lets them go. */
    static boolean heard(ServerPlayer p, ProxyEntity e, int moved) {
        if (!through(p, e, moved)) return false;
        spare(p, e);
        return true;
    }

    /** One of them has been told something that might change its mind. True: it has. */
    static boolean through(ServerPlayer p, ProxyEntity e, int moved) {
        if (!FacelessConfig.bonds() || e.named() == null) return false;
        NamedProxy who = e.who();
        int[] s = sway(p, who);
        int now = p.getServer().getTickCount();
        if (now - s[1] > 20 * 90 || now < s[1]) s[0] = 0; // (that was another time)
        s[1] = now;
        if (moved < 0) {
            s[0] = Math.max(0, s[0] - 1);
            e.named().hesitate(0);
            return false;
        }
        if (moved == 0) return false;
        s[0] += moved;
        Bond b = of(p, who);
        if (s[0] < (b.spared == 0 && b.trust < 20 ? FIRST : AGAIN)) {
            e.named().hesitate(60 + 50 * moved);
            return false;
        }
        return true;
    }

    /** It's kept them locked up, and it's letting them out: it won't touch them for a couple of nights, and it'll think about it after. */
    static void lets(ServerPlayer p, ProxyEntity e) {
        NamedProxy who = e.who();
        Bond b = of(p, who);
        sway(p, who)[0] = 0;
        b.peaceUntil = now(p) + DAY * 2;
        b.suspicion++;
        closer(p, who, b.spared++ == 0 ? 12 : 6, false);
        changed(p);
    }

    /** Whoever'd come and get them out of somewhere, and can. */
    @Nullable
    static NamedProxy rescuer(ServerPlayer p) {
        NamedProxy best = null;
        long now = now(p);
        for (NamedProxy n : all(p).keySet()) {
            if (cares(p, n) && free(p, n, now) && (best == null || of(p, n).love && !of(p, best).love || of(p, n).love == of(p, best).love && of(p, n).trust > of(p, best).trust)) best = n;
        }
        return best;
    }

    /** It stops, and it goes: they're let off, for a couple of nights at least. */
    public static void spare(ServerPlayer p, ProxyEntity e) {
        NamedProxy who = e.who();
        Bond b = of(p, who);
        sway(p, who)[0] = 0;
        b.peaceUntil = now(p) + DAY * 2;
        b.suspicion++;
        closer(p, who, b.spared++ == 0 ? 12 : 6, false);
        e.named().hesitate(80);
        e.setTarget(null);
        Correspondence.later(p, 35, q -> {
            if (!e.isAlive() || e.isRemoved() || e.named() == null) return;
            Scenes.say(e, NamedMind.line(who, "spare", e.getRandom()), q);
            e.named().goHome();
        });
        com.faceless.ai.Events.note(p, "named", who.name + " was sent to kill them, and let them go");
        NamedTalk.lived(p, who, "you were sent to kill them, and they talked you out of it");
        changed(p);
    }

    /** Another of them has talked it out of it: not tonight, then. */
    static void backsDown(ServerPlayer p, ProxyEntity foe) {
        rest(p, foe.who());
        foe.setTarget(null);
        foe.named().goHome();
    }

    /** It leaves them alone for a day. */
    static void rest(ServerPlayer p, NamedProxy who) {
        Bond b = of(p, who);
        b.peaceUntil = Math.max(b.peaceUntil, now(p) + DAY);
        changed(p);
    }

    /** They've hit it while it stood there listening. */
    public static void struckListening(ServerPlayer p, NamedProxy who) {
        sway(p, who)[0] = 0;
        closer(p, who, -4, false);
    }

    // ================================================================ things you say that matter

    /** What {@code message} is, between the two of you. */
    enum Say { LOVE, OVER, YES, NO, OTHER }

    private static final Pattern LOVE = Pattern.compile("\\b(i(?:'?m| am) (?:so |really |totally )?in love with (?:you|u)|i (?:really |do |think i |might |still )*love (?:you|u)|love you too|"
            + "(?:will|would|do) you (?:want to |wanna )?(?:go out with me|date me|be mine|be my (?:boyfriend|girlfriend|partner|date|valentine)|marry me)|i have feelings for you|"
            + "i(?:'ve| have)? (?:got )?a crush on (?:you|u)|i(?:'ve| have) fallen for (?:you|u)|i(?:'m| am) falling for (?:you|u)|(?:can|may) i (?:kiss you|hold your hand)|kiss me|be with me)\\b");
    private static final Pattern OVER = Pattern.compile("\\b(break(?:ing)? up|broke up|it'?s over|we'?re (?:over|done|through)|don'?t love you|do not love you|never loved you|leave me alone for good|never want to see you)\\b");
    private static final Pattern YES = Pattern.compile("^(?:\\W*(?:oh|um|uh|well|i|hm+)\\b)*\\W*(?:yes|yeah|yea|yep|yup|ye|of course|me too|same|i do|i did|i feel the same|feel the same|sure|okay|ok|always|absolutely|likewise|i like you too|i'?d like that|i want that)\\b");
    private static final Pattern NO = Pattern.compile("\\b(no|nope|nah|sorry|just friends|only friends|as a friend|stay friends|don'?t feel|not like that|not ready|can'?t|rather not)\\b");
    private static final Pattern AGE = Pattern.compile("\\b(?:i'?m|i am|im) (?:only |just |like |actually )?(\\d{1,2})\\b(?! ?(?:%|percent|hearts?|blocks?|levels?|minutes?|mins?|seconds?|secs?|hours?|days?|meters?|metres?|times|hp|from|away))");
    private static final Pattern CHILD = Pattern.compile("\\b(?:i'?m|i am|im) (?:only |just |still )?(?:a |in )?(?:kid|child|minor|underage|under ?age|middle school|elementary|primary school|high school|(?:sixth|seventh|eighth|ninth|tenth) grade)\\b");

    static Say read(String message) {
        String m = message.toLowerCase(Locale.ROOT).replace('\u2019', '\'');
        if (OVER.matcher(m).find()) return Say.OVER;
        if (LOVE.matcher(m).find() && !m.matches(".*\\b(?:don'?t|do not|never|not)\\b.{0,12}\\blove\\b.*")) return Say.LOVE;
        if (NO.matcher(m).find()) return Say.NO;
        return YES.matcher(m).find() ? Say.YES : Say.OTHER;
    }

    /** They've said they're a child (their real age, most likely): then there's no romance in this for them, from anyone, from now on. */
    public static void age(ServerPlayer p, String message) {
        HauntData d = p.getData(ModAttachments.HAUNT);
        if (d.young || !saysChild(message)) return;
        d.young = true;
        for (Bond b : all(p).values()) {
            if (b.love) b.friend = true;
            b.love = b.asked = b.jealous = false;
        }
        HisHeart.young(p, d);
        changed(p);
    }

    static boolean saysChild(String message) {
        String m = message.toLowerCase(Locale.ROOT).replace('\u2019', '\'');
        Matcher a = AGE.matcher(m);
        while (a.find()) {
            int n = Integer.parseInt(a.group(1));
            if (n >= 5 && n < 18) return true;
        }
        return CHILD.matcher(m).find();
    }

    /** Something settled by what was just said: what they need to know to answer it, a line of their own for it, and what comes of it. */
    record Turn(@Nullable String brief, @Nullable String topic, @Nullable Runnable after) {
        static final Turn NONE = new Turn(null, null, null);
    }

    /** {@code message} was said to {@code e}, who isn't after them: does it settle anything between them? */
    static Turn turn(ServerPlayer p, ProxyEntity e, String message) {
        NamedProxy who = e.who();
        if (!FacelessConfig.bonds()) return Turn.NONE;
        Bond b = of(p, who);
        Say say = read(message);
        boolean could = romance(p, who);
        if (b.asked) {
            if (say == Say.YES || say == Say.LOVE) {
                return new Turn("You told them you love them, and they've just said they feel the same. You're together from now on. Answer as somebody whose hands are shaking a bit, "
                        + "in your own way.", "accept", () -> together(p, who));
            }
            if (say == Say.NO || say == Say.OVER) {
                return new Turn("You told them you love them, and they've just turned you down. You take it well: no sulking, no pressure, no guilt. You're still their friend and you say so.",
                        "turned", () -> turnedDown(p, who));
            }
            return new Turn("You've told them you love them and they haven't really answered yet. Don't press them.", null, null);
        }
        if (say == Say.OVER && (b.love || b.friend)) {
            return new Turn("They've just ended it with you. It hurts, and it shows, but you don't threaten them and you don't beg.", "broken", () -> {
                b.love = b.friend = false;
                b.refused = true;
                b.askAgain = Long.MAX_VALUE;
                closer(p, who, -25, false);
            });
        }
        if (say == Say.LOVE && !b.love) {
            if (!could) {
                return new Turn("They've just told you they love you, or asked you out. You don't feel that way about them and you never will, and it isn't something that could change: they're your "
                        + "friend. Tell them so, kindly and plainly.", "decline", () -> closer(p, who, 1, true));
            }
            if (b.trust >= WOULD) {
                return new Turn("They've just told you they love you. You feel the same; you have for a while. You're together from now on. Say so, in your own way.", "accept", () -> together(p, who));
            }
            return new Turn(b.trust >= TRUCE ? "They've just told you they love you. You like them, but you're not there yet, and you're honest about it. It isn't a no for ever."
                    : "They've just told you they love you. You hardly know them. You don't believe it, or it makes you suspicious.", "decline", () -> closer(p, who, 1, true));
        }
        return Turn.NONE;
    }

    static void together(ServerPlayer p, NamedProxy who) {
        if (!romance(p, who)) return;
        Bond b = of(p, who);
        long now = now(p);
        b.love = true;
        b.asked = b.refused = b.jealous = false;
        b.loveSince = now;
        b.trust = Math.max(b.trust, SAYS);
        // (the one they were with before will hear of it)
        all(p).forEach((other, o) -> {
            if (other != who && o.love) o.jealous = true;
        });
        NamedTalk.lived(p, who, "you told each other how you feel, and you've been together since");
        feel(p, "You and " + who.name + " are together.");
        com.faceless.ai.Events.note(p, "named", who.name + ", one of your people, is in love with them, and they with " + who.name);
        changed(p);
    }

    private static void turnedDown(ServerPlayer p, NamedProxy who) {
        Bond b = of(p, who);
        b.asked = false;
        b.refused = b.friend = true;
        b.askAgain = Long.MAX_VALUE; // (they've had their answer; it's the player's to bring up, if anyone's)
        changed(p);
    }

    // ================================================================ it goes wrong

    /** Hit by someone they'd never hit. {@code times}: how often, lately. */
    public static void struck(ServerPlayer p, ProxyEntity e, int times) {
        NamedProxy who = e.who();
        closer(p, who, -6, false);
        NamedTalk.lived(p, who, "they hit you, for no reason you could see");
        if (times < 3) {
            boolean quiet = who.line == null;
            Scenes.say(e, times == 1 ? quiet ? "*looks at where you hit them, and then at you." : "ow. what was that for?"
                    : quiet ? "*steps back from you, slowly." : "stop it. i mean it.", p);
        } else {
            wrong(p, e, who);
        }
    }

    /** That's it: they're hurt, and for a few days they're the worst enemy you have. */
    static void wrong(ServerPlayer p, @Nullable ProxyEntity e, NamedProxy who) {
        Bond b = of(p, who);
        boolean meant = b.love || b.friend || b.trust >= CLOSE;
        b.love = b.friend = b.asked = b.jealous = false;
        b.trust = Math.min(b.trust, 15);
        b.peaceUntil = 0;
        b.wrongedUntil = now(p) + DAY * (meant ? 4 : 2);
        b.runaway = false;
        b.suspicion = b.warned = 0;
        NamedTalk.regard(p, who, -6);
        if (e != null) Scenes.say(e, NamedMind.line(who, "broken", e.getRandom()), p);
        feel(p, who.name + " is done with you.");
        com.faceless.ai.Events.note(p, "named", "they broke with " + who.name + ", who hates them for it now");
        changed(p);
    }

    /** (In love with two of them.) The first finds out: it's said once; the second time, it's over. True: something was said about it. */
    private static boolean jealousy(ServerPlayer p, ProxyEntity e) {
        NamedProxy who = e.who();
        Bond b = of(p, who);
        if (!b.jealous) return false;
        boolean still = all(p).entrySet().stream().anyMatch(o -> o.getKey() != who && o.getValue().love);
        if (!still) {
            b.jealous = false;
            b.jealousAt = 0;
            changed(p);
            return false;
        }
        long now = now(p);
        if (b.jealousAt == 0) {
            b.jealousAt = now;
            closer(p, who, -15, false);
            Scenes.say(e, NamedMind.line(who, "jealous", e.getRandom()), p);
            return true;
        }
        if (now - b.jealousAt < DAY / 2) return false;
        b.jealousAt = 0;
        wrong(p, e, who);
        return true;
    }

    // ================================================================ things you give them

    /** Something held out to one of them: flowers, food, or the thing they like best. True: they took it. */
    public static boolean give(ServerPlayer p, ProxyEntity e, ItemStack held) {
        NamedProxy who = e.who();
        if (!FacelessConfig.bonds() || held.isEmpty() || e.getTarget() != null) return false;
        boolean best = held.is(BuiltInRegistries.ITEM.get(ResourceLocation.parse(Personas.of(who).about("gift"))));
        if (!best && !held.is(ItemTags.FLOWERS) && !held.has(net.minecraft.core.component.DataComponents.FOOD)) return false;
        Bond b = of(p, who);
        long day = now(p) / DAY;
        if (b.giftDay == day) return false;
        b.giftDay = day;
        String what = held.getHoverName().getString().toLowerCase(Locale.ROOT);
        if (!p.getAbilities().instabuild) held.shrink(1);
        closer(p, who, best ? 5 : 2, false);
        NamedTalk.lived(p, who, "they gave you " + what + (best ? ", which you love" : ""));
        NamedTalk.open(p, e);
        NamedTalk.think(p, e, "(they hold out " + what + " to you, as a present" + (best ? ". it's something you really like" : "") + ". you take it)", new Turn(null, "thanks", null));
        return true;
    }

    // ================================================================ every second

    public static void tick(ServerPlayer p, HauntData data, long now) {
        if (data.captured.held) return; // (see Captured.comeFor)
        if (!FacelessConfig.bonds() || p.isSpectator() || !p.isAlive() || data.forest.active || p.level().dimension() != Level.OVERWORLD) return;
        if (now / 20 % 2 == 0) Scenes.look(p);
        Map<NamedProxy, Bond> mine = all(p);
        if (mine.isEmpty()) return;
        danger(p, now);
        Caring.tick(p, data, now);
        if (now / 20 % 5 != 0) return;
        for (NamedProxy who : List.copyOf(mine.keySet())) {
            Bond b = mine.get(who);
            if (NamedProxies.get(p.getServer()).state(who) == NamedProxies.DEAD) continue;
            notices(p, data, who, b, now);
            if (b.trust >= CLOSE && now >= b.wrongedUntil && now >= b.nextNote) note(p, who, b, now);
        }
        visits(p, data, now);
    }

    static boolean company(ServerPlayer p) {
        return !p.serverLevel().getEntitiesOfClass(ProxyEntity.class, p.getBoundingBox().inflate(64), e -> e.named() != null && e.named().company() != null && e.named().with(p)).isEmpty();
    }

    /** Of an evening, one of those who care about them comes to see them, and stays a few minutes. */
    private static void visits(ServerPlayer p, HauntData data, long now) {
        long t = p.level().getDayTime() % DAY;
        if (t < 11500 || t > 22500 || p.isSleeping() || !p.onGround() || p.level().getDifficulty() == Difficulty.PEACEFUL || p.getLastHurtByMob() != null) return;
        if (company(p)) return;
        List<NamedProxy> who = new ArrayList<>();
        for (Map.Entry<NamedProxy, Bond> e : all(p).entrySet()) {
            Bond b = e.getValue();
            if (b.trust < CLOSE || now < b.nextVisit || !holds(p, e.getKey()) || !free(p, e.getKey(), now)) continue;
            if (b.nextVisit == 0) {
                b.nextVisit = now + DAY / 4; // (the first time, not the moment they start to care)
                changed(p);
                continue;
            }
            who.add(e.getKey());
        }
        if (who.isEmpty()) return;
        who.sort(Comparator.comparing((NamedProxy n) -> !of(p, n).love).thenComparing(n -> of(p, n).nextVisit));
        if (visit(p, who.get(0), Named.Why.VISIT) == null) return;
        // (now and then two of them turn up at once, and then they've got each other to talk to as well)
        if (who.size() > 1 && p.getRandom().nextInt(3) == 0) visit(p, who.get(1), Named.Why.VISIT);
    }

    private static boolean free(ServerPlayer p, NamedProxy who, long now) {
        return NamedProxies.get(p.getServer()).free(who, now) && !Partners.promised(p.getServer(), who);
    }

    /** This one comes to them now. Null: it can't (nowhere to come from, or it's somewhere else). */
    @Nullable
    public static ProxyEntity visit(ServerPlayer p, NamedProxy who, Named.Why why) {
        boolean help = why == Named.Why.HELP;
        Vec3 at = SightingFinder.find(p, help ? 7 : 14, help ? 16 : 26, false, false, false);
        if (at == null && help) at = SightingFinder.find(p, 5, 16, false, true, false);
        if (at == null) return null;
        ProxyEntity e = NamedProxies.spawn(p.serverLevel(), who, BlockPos.containing(at), null, null);
        if (e == null || e.named() == null) return null;
        long now = now(p);
        Bond b = of(p, who);
        e.named().visit(p, help ? 20 * 90 : 20 * (200 + p.getRandom().nextInt(140)), why);
        if (help) b.nextHelp = now + (b.love ? 20 * 300 : 20 * 600);
        else b.nextVisit = now + (long) (DAY * (b.love ? 0.9 : 1.6)) / Math.max(1, FacelessConfig.pace() / 3);
        if (why == Named.Why.SENT) b.suspicion += 2;
        changed(p);
        return e;
    }

    /** They've got to you: what they say depends on what brought them. */
    public static void arrived(ServerPlayer p, ProxyEntity e, Named.Why why) {
        NamedProxy who = e.who();
        Bond b = of(p, who);
        long now = now(p);
        NamedTalk.open(p, e);
        if (why == Named.Why.HELP) return; // (no time for that)
        if (Caring.brings(p, e)) return;
        if (jealousy(p, e)) return;
        if (why == Named.Why.SENT) {
            NamedTalk.think(p, e, "(he sent you to kill them tonight. you've come to tell them that you're not going to, and to be careful)", new Turn(null, "visit", null));
            return;
        }
        boolean loves = romance(p, who);
        if (b.trust >= SAYS && !b.love && !b.asked && !b.friend && !b.refused && now >= b.askAgain) {
            if (loves) {
                b.asked = true;
                changed(p);
                NamedTalk.think(p, e, "(you've made up your mind to tell them tonight: you've fallen in love with them. say it plainly, your own way, and leave the answer to them)", new Turn(null, "told", null));
            } else {
                b.friend = true;
                changed(p);
                NamedTalk.think(p, e, "(you've made up your mind to tell them tonight: they're the best friend you have. say it plainly, your own way)", new Turn(null, "told", null));
            }
            return;
        }
        NamedTalk.think(p, e, b.warned > 0 && b.warned < 4 ? "(you've come to see them. he knows about the two of you, and he's told you to stop. tell them about it)"
                : "(you've come to see them, because you wanted to. say hello)", new Turn(null, "visit", null));
        closer(p, who, 2, true);
    }

    /** They've stayed as long as they could. Now and then there's something left in your hand. */
    public static void leaving(ServerPlayer p, ProxyEntity e) {
        NamedProxy who = e.who();
        if (e.distanceToSqr(p) > 16 * 16 || e.named().company() == Named.Why.HELP) return;
        Scenes.say(e, NamedMind.line(who, "bye", e.getRandom()), p);
        closer(p, who, 1, true);
        if (e.getRandom().nextInt(3) == 0) {
            ItemStack gift = gift(who);
            if (!p.getInventory().add(gift)) p.drop(gift, false);
            feel(p, who.name + " left you something.");
        }
    }

    static ItemStack gift(NamedProxy who) {
        ItemStack s = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(Personas.of(who).about("gift"))));
        s.set(net.minecraft.core.component.DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(List.of(
                Component.literal("From " + who.name + ".").withStyle(st -> st.withItalic(false).withColor(ChatFormatting.GRAY)))));
        return s;
    }

    /** Something in their writing, by your bed. */
    private static void note(ServerPlayer p, NamedProxy who, Bond b, long now) {
        boolean first = b.nextNote == 0;
        b.nextNote = now + DAY * (b.love ? 2 : 3) + p.getRandom().nextInt((int) DAY);
        changed(p);
        if (first) return;
        String text = NamedMind.line(who, "note", p.getRandom());
        Obsession.leaveByBed(p, Obsession.book(text, "a note"), true);
        if (p.getRandom().nextInt(3) == 0) Obsession.leaveByBed(p, gift(who), true);
    }

    // ================================================================ when you're in trouble

    private static void danger(ServerPlayer p, long now) {
        if (p.isCreative()) return;
        LivingEntity from = attacker(p);
        if (from == null || company(p)) return;
        boolean named = from instanceof ProxyEntity x && x.who() != null;
        if (!named && p.getHealth() > p.getMaxHealth() * 0.45f) return;
        NamedProxy best = null;
        for (Map.Entry<NamedProxy, Bond> e : all(p).entrySet()) {
            Bond b = e.getValue();
            if (now < b.nextHelp || !cares(p, e.getKey()) || !free(p, e.getKey(), now)) continue;
            if (best == null || b.love && !of(p, best).love || b.love == of(p, best).love && b.trust > of(p, best).trust) best = e.getKey();
        }
        if (best == null) return;
        ProxyEntity e = visit(p, best, Named.Why.HELP);
        if (e == null) return;
        feel(p, "Someone's coming through the trees, fast.");
        if (from instanceof ProxyEntity) of(p, best).suspicion += 3;
        if (!named) e.setTarget(from); // (one of the others: they'll have words first. see Scenes)
        changed(p);
    }

    /** Whoever's trying to kill them just now. */
    @Nullable
    private static LivingEntity attacker(ServerPlayer p) {
        for (ProxyEntity e : p.serverLevel().getEntitiesOfClass(ProxyEntity.class, p.getBoundingBox().inflate(24), e -> e.isAlive() && e.getTarget() == p)) return e;
        LivingEntity by = p.getLastHurtByMob();
        return by != null && by.isAlive() && p.tickCount - p.getLastHurtByMobTimestamp() < 100 && by.distanceToSqr(p) < 24 * 24 && !(by instanceof com.faceless.entity.FacelessEntity)
                && !(by instanceof ServerPlayer) ? by : null;
    }

    // ================================================================ he finds out

    /** (He'd be a fine one to talk.) */
    private static boolean spared(HauntData d) {
        return d.heart >= HisHeart.CLOSE && !d.heartLove;
    }

    private static String him(NamedProxy who) {
        return Partners.said(who);
    }

    private static void notices(ServerPlayer p, HauntData data, NamedProxy who, Bond b, long now) {
        if (b.trust < TRUCE || b.runaway || data.ending.stopsHaunting() || spared(data)) return;
        if (b.day != now / DAY && b.trust >= CLOSE) {
            b.day = now / DAY;
            b.today = 0;
            b.suspicion++;
            changed(p);
        }
        if (b.warned == 3) {
            if (now >= b.chooseBy) keep(p, who, b); // (no answer's an answer)
            return;
        }
        if (now - b.warnedAt < DAY / Math.max(1, FacelessConfig.pace() / 2) || now - data.lastWhisper < 1200) return;
        int next = b.suspicion >= 14 ? 3 : b.suspicion >= 8 ? 2 : b.suspicion >= 4 ? 1 : 0;
        if (next <= b.warned || b.trust < CLOSE) return;
        b.warned++;
        b.warnedAt = now;
        changed(p);
        String name = him(who);
        switch (b.warned) {
            case 1 -> Him.whisper(p, name + " didn't come when i called tonight. i know where they were.");
            case 2 -> {
                if (data.proxy) {
                    Him.whisper(p, "i told " + name + " to stay away from you. you both work for me. i can do without either of you.");
                    return;
                }
                Him.whisper(p, "i told " + name + " to stay away from you. i'm sending someone who listens.");
                NamedProxies.hurry(p, now + 20 * 90);
            }
            default -> {
                b.chooseBy = now + DAY;
                Him.whisper(p, name + " belongs to me. give them back, or keep them, and i send all the others after you both.");
                Correspondence.later(p, 60, q -> {
                    Him.whisper(q, "tell me which. you have until this time tomorrow.");
                    feel(q, "Answer him in chat: take them back, or i'm keeping them.");
                    Correspondence.openConversation(q, q.getData(ModAttachments.HAUNT), now(q));
                });
            }
        }
    }

    private static final Pattern GIVE = Pattern.compile("\\b((?:take|have) (?:him|her|them|it)(?: back)?|give (?:him|her|them|it) (?:back|up)|let (?:him|her|them|it) go|(?:he|she|they)(?:'s| is|'re| are) yours|"
            + "i choose you|i give up|you can have (?:him|her|them))\\b");
    private static final Pattern KEEP = Pattern.compile("\\b(no|nope|never|keep(?:ing)?|won'?t|will not|stay(?:s|ing)?|mine|leave us alone|i choose (?:him|her|them)|fight you|come and try|i love)\\b");

    /** Said to him, with that hanging over them. What he says to it (empty: he's said it), or null if it wasn't an answer. */
    @Nullable
    static String choose(ServerPlayer p, String message) {
        String m = message.toLowerCase(Locale.ROOT).replace('\u2019', '\'');
        boolean give = GIVE.matcher(m).find() && !m.matches(".*\\b(?:won'?t|will not|not|never|don'?t)\\b.*"), keep = KEEP.matcher(m).find() || !give && GIVE.matcher(m).find();
        for (Map.Entry<NamedProxy, Bond> e : all(p).entrySet()) {
            Bond b = e.getValue();
            boolean named = Personas.of(e.getKey()).named(message, true);
            if (b.warned != 3 && !(b.runaway && give)) continue;
            if (give || !keep && m.matches(".*\\bgive\\b.*") && named) {
                giveUp(p, e.getKey(), b);
                return "good. " + him(e.getKey()) + " won't come to your door again. not for a long while.";
            }
            if (keep) {
                keep(p, e.getKey(), b);
                return ""; // (he says that himself)
            }
        }
        return null;
    }

    static void giveUp(ServerPlayer p, NamedProxy who, Bond b) {
        b.love = b.friend = b.runaway = b.asked = b.jealous = false;
        b.refused = true;
        b.askAgain = now(p) + DAY * 10;
        b.trust = Math.min(b.trust, 40);
        b.suspicion = b.warned = 0;
        b.nextVisit = now(p) + DAY * 7;
        ProxyEntity e = NamedProxies.find(p.getServer(), who);
        if (e != null && e.named() != null && e.named().with(p)) {
            Scenes.say(e, NamedMind.line(who, "broken", e.getRandom()), p);
            e.named().goHome();
        } else {
            String line = NamedMind.line(who, "broken", p.getRandom());
            if (!line.startsWith("*")) Obsession.leaveByBed(p, Obsession.book(line, "a note"), true);
        }
        Him.earn(p, 5);
        changed(p);
    }

    static void keep(ServerPlayer p, NamedProxy who, Bond b) {
        b.runaway = true;
        b.warned = 4;
        b.trust = Math.min(MOST, b.trust + 10);
        b.nextVisit = Math.min(b.nextVisit, now(p) + 600);
        Him.whisper(p, "then you can both run.");
        Him.earn(p, -15);
        NamedProxies.hurry(p, now(p) + 20 * 240);
        feel(p, who.name + " isn't his any more.");
        com.faceless.ai.Events.note(p, "named", who.name + " left you for them, and you are sending the others after both");
        changed(p);
    }

    /** They're dead, and it was for good. */
    public static void died(ServerPlayer p, NamedProxy who, boolean byYou) {
        Bond b = known(p, who);
        if (b == null || b.trust < CLOSE) return;
        if (!byYou) Correspondence.later(p, 100, q -> Him.whisper(q, b.runaway ? "that's what running gets you both." : "you got " + him(who) + " killed. remember that."));
        b.runaway = false;
        changed(p);
    }

    // ================================================================ for the AI

    /** All of it that matters to what they say next. */
    static NamedMind.Heart heart(ServerPlayer p, NamedProxy who, Turn turn) {
        if (!FacelessConfig.bonds()) return NamedMind.Heart.NONE;
        Bond b = known(p, who);
        boolean could = romance(p, who);
        NamedMind.Romance r = !could || b == null ? NamedMind.Romance.NEVER : b.love || b.asked ? NamedMind.Romance.YES
                : b.trust >= CLOSE && !b.refused ? NamedMind.Romance.NOT_YET : NamedMind.Romance.NEVER;
        if (could && turn.topic() != null && turn.topic().equals("accept")) r = NamedMind.Romance.YES;
        int[] s = sway(p, who);
        boolean fresh = p.getServer().getTickCount() - s[1] <= 20 * 90;
        return new NamedMind.Heart(brief(p, who), r, !fresh || s[0] == 0 ? 0 : s[0] >= 3 ? 2 : 1, turn.brief(), turn.topic());
    }

    /** How things are between them, for the one that's thinking. */
    static String brief(ServerPlayer p, NamedProxy who) {
        if (!FacelessConfig.bonds()) return "";
        Bond b = known(p, who);
        if (b == null) return "";
        StringBuilder s = new StringBuilder();
        long now = now(p);
        if (now < b.wrongedUntil) return "They hurt you badly, after you'd trusted them. You're bitter about it, and angry.";
        if (b.spared > 0 && b.trust < TRUCE) s.append("You were sent to kill them once, and you let them go. You're still not sure why. ");
        if (b.love) s.append("You and they are together: you love them, and they know it. Show it your own way: you're gentler with them than with anyone, you notice small things, you miss them. ");
        else if (b.friend) s.append("They're the best friend you have, and they know it. ");
        else if (b.trust >= CLOSE) s.append(romance(p, who) ? "You've come to care about them, more than you meant to. You haven't said so. " : "You've come to care about them like family. ");
        else if (b.trust >= TRUCE) s.append("You've made up your mind not to hurt them, whatever he orders. You're getting used to them. ");
        if (b.trust >= CLOSE) s.append("What you're like now that you care: ").append(Personas.of(who).about("close")).append(' ');
        if (b.jealous && b.jealousAt > 0) s.append("You know they've been seeing somebody else as well, and it hurts. ");
        if (b.runaway) s.append("You've left him for them. He's sending the others after you both. You're frightened of it and you'd do it again. ");
        else if (b.warned > 0) s.append("He has noticed that you go soft around them, and he's told you to stay away. ");
        return s.toString().trim();
    }

    // ================================================================ for whoever runs the place

    public static List<String> describe(ServerPlayer p) {
        List<String> out = new ArrayList<>();
        long now = now(p);
        all(p).entrySet().stream().sorted(Comparator.comparing(e -> -e.getValue().trust)).forEach(e -> {
            Bond b = e.getValue();
            if (b.trust == 0 && b.spared == 0 && now >= b.wrongedUntil) return;
            out.add(e.getKey().name + ": trust " + b.trust + (b.love ? ", in love" : b.friend ? ", best friend" : "") + (b.asked ? ", waiting for an answer" : "") + (b.runaway ? ", has left him" : "")
                    + (b.warned > 0 ? ", he's warned them (" + b.warned + ")" : "") + (now < b.wrongedUntil ? ", betrayed" : "") + (b.spared > 0 ? ", let them go " + b.spared + "x" : ""));
        });
        HauntData d = p.getData(ModAttachments.HAUNT);
        if (d.heart > 0) out.add("Slender Man: " + d.heart + (d.heartLove ? ", in love" : ""));
        if (out.isEmpty()) out.add("Nobody feels anything for " + p.getGameProfile().getName() + " yet.");
        return out;
    }

    public static void set(ServerPlayer p, NamedProxy who, int trust) {
        Bond b = of(p, who);
        b.wrongedUntil = b.nextVisit = b.nextHelp = b.askAgain = 0;
        b.trust = Math.max(0, Math.min(MOST, trust));
        changed(p);
    }

    /** He puts it to them now, about this one. */
    public static void ultimatum(ServerPlayer p, NamedProxy who) {
        Bond b = of(p, who);
        b.trust = Math.max(b.trust, CLOSE);
        b.suspicion = 20;
        b.warned = 2;
        b.warnedAt = 0;
        p.getData(ModAttachments.HAUNT).lastWhisper = 0;
        notices(p, p.getData(ModAttachments.HAUNT), who, b, Math.max(now(p), DAY * 2));
    }

    public static void forgetAll(ServerPlayer p) {
        get(p.getServer()).bonds.remove(p.getUUID());
        SWAY.remove(p.getUUID());
        changed(p);
    }

    public static void forget(UUID player) {
        SWAY.remove(player);
    }
}
