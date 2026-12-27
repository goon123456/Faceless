package com.faceless.haunt;

import com.faceless.ai.Events;
import com.faceless.haunt.Foretelling.Do;
import com.faceless.haunt.Foretelling.Goal;
import com.faceless.haunt.Foretelling.State;
import com.faceless.haunt.Foretelling.Then;
import com.faceless.registry.ModAttachments;
import com.faceless.world.Wards;
import com.faceless.world.Woods;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * What he's up to with someone. Now and then, when he'd have done some small thing to them anyway, he wants something
 * instead (them outside, in the trees, alone, in the dark...), and works out how to get it a few moves ahead
 * (haunt/Foretelling): he does the first of it, watches what they really do, and goes on from there. If it doesn't go as he
 * expected he does something else, or lets it go; and he remembers, so what doesn't work on them he stops trying.
 *
 * It takes the place of the small torments and the sightings that were due; it doesn't add to them. It never happens
 * while he's letting them rest, where they're warded, or to his proxies; and the ones he'd never hurt he only ever walks home.
 */
public final class HisMind {
    private HisMind() {}

    /** How often a small torment that's due is the start of a plan instead. */
    static final float PLANS = 0.5f;
    /** One plan never goes on longer than this. */
    private static final int LONGEST = 20 * 60 * 9;
    private static final int DIARY = 24, SAID = 8;

    /** His mind about one person: saved with them. */
    public static final class Mind {
        public final Foretelling.Learned learned = new Foretelling.Learned();
        /** For each thing he can want of them: how often he's tried for it, and got it. */
        final int[] tried = new int[Goal.values().length], got = new int[Goal.values().length];
        /** What's happened between them, for good ("day 3: they held your gaze"), and what was last said. */
        final List<String> diary = new ArrayList<>();
        final List<String[]> said = new ArrayList<>();
        /** What he wants now (or null), the last thing he wanted, and what he's decided to want next (and until when). */
        @Nullable Goal goal;
        @Nullable Goal last, next;
        long nextUntil;
        /** What he expects of them, in his own words (from when they last spoke). */
        String expects = "";
        /** How the last plan came out, and when. */
        String outcome = "";
        long outcomeAt = -1;

        // the plan he's in the middle of (not saved: leave, and he's forgotten it)
        int moves;
        final EnumSet<Do> left = EnumSet.noneOf(Do.class);
        /** What he's just done and is watching for; null between one thing and the next. */
        @Nullable Do doing;
        @Nullable Then expected;
        @Nullable State before;
        Vec3 from = Vec3.ZERO;
        float yaw;
        long since, due, began;
        boolean turned, saw;
        /** ("you knocked; they stayed where they were") */
        final List<String> soFar = new ArrayList<>();

        public CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putIntArray("learned", learned.save());
            t.putIntArray("tried", tried);
            t.putIntArray("got", got);
            ListTag d = new ListTag();
            for (String s : diary) d.add(StringTag.valueOf(s));
            t.put("diary", d);
            ListTag l = new ListTag();
            for (String[] s : said) {
                CompoundTag c = new CompoundTag();
                c.putString("you", s[0]);
                c.putString("him", s[1]);
                c.putString("felt", s[2]);
                c.putString("did", s[3]);
                l.add(c);
            }
            t.put("said", l);
            if (last != null) t.putString("last", last.name());
            if (next != null) t.putString("next", next.name());
            t.putLong("nextUntil", nextUntil);
            t.putString("expects", expects);
            t.putString("outcome", outcome);
            t.putLong("outcomeAt", outcomeAt);
            return t;
        }

        public void load(CompoundTag t) {
            learned.load(t.getIntArray("learned"));
            copy(t.getIntArray("tried"), tried);
            copy(t.getIntArray("got"), got);
            diary.clear();
            for (Tag s : t.getList("diary", Tag.TAG_STRING)) diary.add(s.getAsString());
            said.clear();
            for (Tag s : t.getList("said", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) s;
                said.add(new String[] {c.getString("you"), c.getString("him"), c.getString("felt"), c.getString("did")});
            }
            last = Goal.byName(t.getString("last"));
            next = Goal.byName(t.getString("next"));
            nextUntil = t.getLong("nextUntil");
            expects = t.getString("expects");
            outcome = t.getString("outcome");
            outcomeAt = t.contains("outcomeAt") ? t.getLong("outcomeAt") : -1;
        }

        private static void copy(int[] from, int[] to) {
            if (from.length == to.length) System.arraycopy(from, 0, to, 0, to.length);
        }

        /** For the automated tests, and the command. */
        @Nullable
        public Goal goal() {
            return goal;
        }

        @Nullable
        public Do doing() {
            return doing;
        }

        public List<String> diary() {
            return diary;
        }

        void drop() {
            goal = null;
            doing = null;
            expected = null;
            before = null;
            left.clear();
            soFar.clear();
            moves = 0;
        }
    }

    static Mind of(ServerPlayer p) {
        return p.getData(ModAttachments.HAUNT).mind;
    }

    // ================================================================ looking

    /** Where they are, as far as it matters to him. */
    public static State look(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        boolean lit = level.getBrightness(LightLayer.BLOCK, p.blockPosition().above()) >= 8;
        boolean in = roofed(p);
        return new State(in, !in && (Woods.in(p) || canopy(level, p.blockPosition(), 8) >= 0.3), Company.with(p) > 0, lit, false);
    }

    /** Under a roof (leaves aren't one): most of what's over and around them is covered. */
    static boolean roofed(ServerPlayer p) {
        BlockPos at = p.blockPosition();
        int covered = 0;
        for (int[] o : new int[][] {{0, 0}, {3, 0}, {-3, 0}, {0, 3}, {0, -3}}) {
            BlockPos c = at.offset(o[0], 0, o[1]);
            if (p.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c.getX(), c.getZ()) > at.getY() + 1) covered++;
        }
        return covered >= 3 && p.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ()) > at.getY() + 1;
    }

    /** Too deep down for knocking and doors. */
    private static boolean buried(ServerPlayer p) {
        return p.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getBlockX(), p.getBlockZ()) > p.getBlockY() + 12;
    }

    /** How much of the ground around {@code at} has leaves over it, 0..1. */
    private static double canopy(ServerLevel level, BlockPos at, int reach) {
        int under = 0, all = 0;
        for (int x = -reach; x <= reach; x += 4) {
            for (int z = -reach; z <= reach; z += 4) {
                if (!level.isLoaded(at.offset(x, 0, z))) continue;
                all++;
                if (leaves(level, at.getX() + x, at.getZ() + z)) under++;
            }
        }
        return all == 0 ? 0 : under / (double) all;
    }

    private static boolean leaves(ServerLevel level, int x, int z) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) >= 1;
    }

    /** Which way the thickest trees near them are, or null if there aren't any to speak of. */
    @Nullable
    static Vec3 toTrees(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        Vec3 best = null;
        double most = 0.25;
        for (int i = 0; i < 8; i++) {
            Vec3 dir = Vec3.directionFromRotation(0, i * 45f);
            BlockPos at = BlockPos.containing(p.position().add(dir.scale(22)));
            if (!level.isLoaded(at)) continue;
            double c = canopy(level, at, 8);
            if (c > most) {
                most = c;
                best = dir;
            }
        }
        return best;
    }

    /** What he could do to them, there, now. */
    private static Set<Do> can(ServerPlayer p, int stage, Goal g) {
        EnumSet<Do> can = EnumSet.of(Do.STEPS, Do.WAIT);
        if (!buried(p)) {
            can.add(Do.KNOCK);
            if (doorNear(p)) can.add(Do.DOOR);
            can.add(Do.CALL);
            if (stage >= 2 && toTrees(p) != null) can.add(Do.BECKON);
            if (g == Goal.HOME || toTrees(p) != null) can.add(Do.BLOCK);
        }
        if (stage >= 2) can.add(Do.DARK);
        return can;
    }

    private static boolean doorNear(ServerPlayer p) {
        for (BlockPos b : BlockPos.betweenClosed(p.blockPosition().offset(-12, -3, -12), p.blockPosition().offset(12, 3, 12))) {
            if (p.level().getBlockState(b).getBlock() instanceof DoorBlock d && d.type().canOpenByHand()) return true;
        }
        return false;
    }

    // ================================================================ wanting something

    /** Does he mean them no harm at all? Then the only thing he ever wants is them home, at night. */
    private static boolean gentle(HauntData d) {
        return d.beloved || HisHeart.spares(d);
    }

    /** Nothing he'd start (or go on with): resting, warded, somewhere else, in the middle of something bigger. */
    private static boolean notNow(ServerPlayer p, HauntData d, long now) {
        return p.level().dimension() != Level.OVERWORLD || !p.isAlive() || p.isSpectator() || p.isSleeping() || d.proxy || d.forest.active
                || d.hearing > now || d.takenAt >= 0 || Dread.resting(d, now) || Wards.covers(p.serverLevel(), p.blockPosition())
                || com.faceless.voice.VoiceLures.luring(p);
    }

    /** A small torment is due: sometimes, instead, he sets about something. True if he has. */
    static boolean begin(ServerPlayer p, HauntData d, int stage, long now) {
        if (stage < 1 || p.getRandom().nextFloat() >= PLANS || notNow(p, d, now) || HauntManager.hasActiveSighting(p)) return false;
        Goal g = pick(p, d, stage, now);
        return g != null && start(p, d, g, stage, now);
    }

    /** What he wants of them most: what looks likeliest to work, not what he's just tried, and what he's had his mind on. */
    @Nullable
    private static Goal pick(ServerPlayer p, HauntData d, int stage, long now) {
        Mind m = d.mind;
        State s = look(p);
        boolean night = !p.serverLevel().isDay();
        if (gentle(d)) return night && !s.in() && !buried(p) && toHome(p) != null ? Goal.HOME : null;
        Goal best = null;
        double most = 0;
        for (Goal g : Goal.values()) {
            if (g == Goal.HOME || g == Goal.ALONE && !s.company() || (g == Goal.OUTSIDE || g == Goal.WOODS) && buried(p)
                    || g == Goal.WOODS && toTrees(p) == null || g == Goal.DARK && stage < 2) continue;
            double from = Foretelling.value(g, s);
            if (from >= 1) continue;
            double gain = Foretelling.choose(g, s, can(p, stage, g), Foretelling.MOVES, m.learned).worth() - from;
            if (gain < Foretelling.WORTH_IT) continue;
            double score = gain * (0.7 + 0.6 * p.getRandom().nextDouble())
                    * (0.5 + (m.got[g.ordinal()] + 1.0) / (m.tried[g.ordinal()] + 2.0))
                    * (g == m.last ? 0.45 : 1) * (g == m.next && now < m.nextUntil ? 3 : 1)
                    * (night || g == Goal.BEHIND || g == Goal.ALONE ? 1 : 0.6);
            if (score > most) {
                most = score;
                best = g;
            }
        }
        return best;
    }

    /** He sets about getting {@code g}. False if there's nothing he can do toward it from here. */
    public static boolean start(ServerPlayer p, HauntData d, Goal g, int stage, long now) {
        Mind m = d.mind;
        m.drop();
        m.goal = g;
        m.last = g;
        if (g == m.next) m.next = null;
        m.began = now;
        m.left.addAll(can(p, stage, g));
        if (move(p, d, stage, now)) {
            m.tried[g.ordinal()]++;
            return true;
        }
        m.drop();
        return false;
    }

    /** The next thing, from where they are now. False if there's nothing left that's worth it. */
    private static boolean move(ServerPlayer p, HauntData d, int stage, long now) {
        Mind m = d.mind;
        State s = look(p);
        while (m.goal != null) {
            Foretelling.Choice c = Foretelling.choose(m.goal, s, m.left, Foretelling.MOVES - m.moves, m.learned);
            if (c.first() == null || c.worth() - Foretelling.value(m.goal, s) < Foretelling.WORTH_IT) return false;
            Do what = c.first();
            m.left.remove(what);
            if (!act(p, d, what, stage, now)) continue; // (nothing there to do it with: he thinks again)
            m.moves++;
            watch(p, m, what, s, Foretelling.expected(what, s, m.goal, m.learned), now);
            return true;
        }
        return false;
    }

    private static void watch(ServerPlayer p, Mind m, Do what, State s, @Nullable Then expected, long now) {
        m.doing = what;
        m.expected = expected;
        m.before = s;
        m.from = p.position();
        m.yaw = p.getYRot();
        m.since = now;
        m.due = now + 20L * what.seconds;
        m.turned = false;
        m.saw = what != Do.BLOCK && what != Do.BECKON;
    }

    /** Some small thing he did for no reason: he still watches how they take it. */
    static void noticed(ServerPlayer p, HauntData d, ScareKind kind, long now) {
        Do what = switch (kind) {
            case KNOCK -> Do.KNOCK;
            case DOOR -> Do.DOOR;
            case TORCHES -> Do.DARK;
            case FOOTSTEPS -> Do.STEPS;
            case MIMIC -> Do.CALL;
            default -> null;
        };
        if (what != null && d.mind.goal == null) watch(p, d.mind, what, look(p), null, now);
    }

    // ================================================================ doing it

    private static boolean act(ServerPlayer p, HauntData d, Do what, int stage, long now) {
        return switch (what) {
            case KNOCK -> scare(p, d, ScareKind.KNOCK, stage);
            case DOOR -> scare(p, d, ScareKind.DOOR, stage);
            case DARK -> scare(p, d, ScareKind.TORCHES, stage);
            case CALL -> scare(p, d, ScareKind.MIMIC, stage) || scare(p, d, ScareKind.MIMIC, stage);
            case STEPS -> scare(p, d, ScareKind.FOOTSTEPS, stage);
            case BECKON -> scare(p, d, ScareKind.BECKON, stage);
            case BLOCK -> block(p, d, stage);
            case WAIT -> true;
        };
    }

    private static boolean scare(ServerPlayer p, HauntData d, ScareKind kind, int stage) {
        if (!Torment.trigger(p, kind, stage)) return false;
        Dread.remember(d, kind);
        Dread.cue(d, 3f);
        return true;
    }

    /** The way he wants them to go: into the trees, or (the ones he looks after) home. */
    @Nullable
    private static Vec3 wanted(ServerPlayer p, @Nullable Goal g) {
        return g == Goal.HOME ? toHome(p) : toTrees(p);
    }

    @Nullable
    private static Vec3 toHome(ServerPlayer p) {
        Vec3 way = Vec3.atCenterOf(PageManager.home(p)).subtract(p.position()).multiply(1, 0, 1);
        return way.length() < 10 || way.length() > 220 ? null : way.normalize();
    }

    /** He stands on the other side of them from where he wants them, so that away from him is toward it. */
    private static boolean block(ServerPlayer p, HauntData d, int stage) {
        Vec3 way = wanted(p, d.mind.goal);
        if (way == null || HauntManager.hasActiveSighting(p)) return false;
        double[] range = HauntManager.distanceRange(stage);
        for (int i = 0; i < 4; i++) {
            Vec3 at = SightingFinder.find(p, range[0] * 0.7, range[1], false, true, true, p.position().subtract(way.scale(range[0])), false);
            if (at == null) return false;
            Vec3 side = p.position().subtract(at).multiply(1, 0, 1).normalize();
            // (never out of nowhere right in front of them)
            if (side.dot(way) > 0.4 && !Torment.isInView(p, at.add(0, 2, 0), 0.75)) return HauntManager.place(p, stage, at);
        }
        return false;
    }

    // ================================================================ watching

    /** Once a second. True while he's in the middle of something with them (then he does nothing else). */
    static boolean tick(ServerPlayer p, HauntData d, int stage, long now) {
        Mind m = d.mind;
        if (m.goal == null && m.doing == null) return false;
        if (notNow(p, d, now) || now - m.began > LONGEST && m.goal != null) {
            m.drop(); // (something else came up)
            return false;
        }
        if (m.doing == null) {
            // between one thing and the next
            if (now < m.due) return true;
            if (!move(p, d, stage, now)) letGo(p, d, stage, now);
            return m.goal != null;
        }
        if (now - m.since <= 20 * 12 && Math.abs(Mth.wrapDegrees(p.getYRot() - m.yaw)) > 105f) m.turned = true;
        if (!m.saw) {
            for (var him : p.serverLevel().getEntitiesOfClass(com.faceless.entity.FacelessEntity.class, p.getBoundingBox().inflate(80), f -> f.isVictim(p))) {
                m.saw |= com.faceless.entity.FacelessEntity.isLookedAtBy(p, him);
            }
        }
        State s = look(p);
        Then did = reaction(m, s, p.position());
        boolean over = now >= m.due;
        // (turning round is over in a moment, and it's the moment he's after)
        if (did == Then.TURNED && m.goal != Goal.BEHIND && !over) return m.goal != null;
        if (did == Then.STAYED && !over) return m.goal != null;
        if (did == Then.RAN && !over && now - m.since < 20 * 10) return m.goal != null; // (where to, though?)
        settle(p, d, stage, now, did, s);
        return m.goal != null;
    }

    /** What they've done since he did it. */
    static Then reaction(Mind m, State s, Vec3 at) {
        State was = m.before;
        boolean apart = was.company() && !s.company();
        if (apart && m.goal == Goal.ALONE) return Then.APART;
        if (was.in() && !s.in()) return s.trees() ? Then.TREES : Then.OUT;
        if (!was.in() && s.in()) return Then.IN;
        if (!was.trees() && s.trees()) return Then.TREES;
        if (apart) return Then.APART;
        if (m.doing == Do.DARK && s.lit()) return Then.LIT;
        if (at.subtract(m.from).multiply(1, 0, 1).length() > 14) return Then.RAN;
        return m.turned ? Then.TURNED : Then.STAYED;
    }

    private static void settle(ServerPlayer p, HauntData d, int stage, long now, Then did, State s) {
        Mind m = d.mind;
        Do what = m.doing;
        boolean in = m.before.in();
        // (putting the lights out only "didn't work" once there's been time to light them)
        boolean surprise = m.saw && m.expected != null && did != m.expected
                && m.learned.times(what, in) >= 4 && m.learned.times(what, in, did) == 0;
        if (m.saw) m.learned.saw(what, in, did);
        m.doing = null;
        if (m.goal == null) return; // (he was only watching)
        m.soFar.add("you " + what.done + (m.saw ? "; they " + did.did + (m.expected == null || did == m.expected ? ", as you expected"
                : ". you expected them to " + m.expected.will) : "; they never saw you"));
        State now2 = did == Then.TURNED ? new State(s.in(), s.trees(), s.company(), s.lit(), true) : s;
        if (Foretelling.value(m.goal, now2) >= 1 && !(what == Do.DARK && m.goal == Goal.DARK && s.lit())) {
            gotIt(p, d, stage, now);
            return;
        }
        if (surprise && p.getRandom().nextInt(3) == 0) say(p, d, SURPRISED, 60);
        if (m.moves >= Foretelling.MOVES) letGo(p, d, stage, now);
        else m.due = now + 20L * (12 + p.getRandom().nextInt(20)); // he takes his time
    }

    // ================================================================ how it comes out

    /** They're where he wanted them. */
    private static void gotIt(ServerPlayer p, HauntData d, int stage, long now) {
        Mind m = d.mind;
        Goal g = m.goal;
        m.got[g.ordinal()]++;
        end(p, d, stage, now, "you wanted to " + g.want + ", and it worked");
        Vec3 look = Vec3.directionFromRotation(0, m.yaw);
        boolean there = switch (g) {
            // there, a moment after: out among the trees they came out to look at, or the way they're headed
            case OUTSIDE -> appear(p, d, stage, now, null, 1);
            case WOODS -> {
                Atmosphere.startle(p, p.serverLevel(), p.getRandom(), p.position().add(p.getViewVector(1f).multiply(1, 0, 1).normalize().scale(14)));
                yield appear(p, d, stage, now, p.position().add(p.getDeltaMovement().multiply(1, 0, 1).normalize().scale(20)), 0.75);
            }
            case ALONE -> appear(p, d, stage, now, null, 0.8);
            case DARK -> Torment.trigger(p, ScareKind.BREATH, stage);
            // where they were looking until just now
            case BEHIND -> appear(p, d, stage, now, p.position().add(look.scale(16)), 0.6);
            case HOME -> true;
        };
        if (there && p.getRandom().nextInt(5) < 2) say(p, d, GOT.get(g), 20 * (g == Goal.HOME ? 6 : 25));
    }

    /** Nothing more he can do toward it that's worth doing. */
    private static void letGo(ServerPlayer p, HauntData d, int stage, long now) {
        Mind m = d.mind;
        Goal g = m.goal;
        Do lastTried = null;
        for (Do x : Do.values()) if (!m.soFar.isEmpty() && m.soFar.get(m.soFar.size() - 1).startsWith("you " + x.done)) lastTried = x;
        boolean stayed = !m.soFar.isEmpty() && m.soFar.get(m.soFar.size() - 1).contains("they stayed");
        end(p, d, stage, now, "you wanted to " + g.want + ", and it didn't work");
        if (lastTried != null && stayed && g != Goal.HOME && p.getRandom().nextInt(5) < 2) say(p, d, FAILED.get(lastTried), 80);
    }

    private static void end(ServerPlayer p, HauntData d, int stage, long now, String how) {
        Mind m = d.mind;
        m.outcome = how + ": " + String.join(". then ", m.soFar);
        m.outcomeAt = now;
        write(d, now, "plan", m.outcome);
        // it stood in for the small things that would have come meanwhile
        d.nextScare = Math.max(d.nextScare, now + (long) (Torment.interval(stage, p.getRandom()) * (0.6 + 0.3 * m.moves)));
        m.drop();
    }

    private static boolean appear(ServerPlayer p, HauntData d, int stage, long now, @Nullable Vec3 prefer, double near) {
        if (HauntManager.hasActiveSighting(p)) return true; // (he's there already)
        double[] range = HauntManager.distanceRange(stage);
        Vec3 at = SightingFinder.find(p, Math.max(10, range[0] * near), range[1] * near, false, false, true, prefer, false);
        if (at == null || !HauntManager.place(p, stage, at)) return false;
        HauntManager.shown(p, d, stage, now);
        return true;
    }

    // ================================================================ what he lets slip

    private static final java.util.Map<Goal, String[]> GOT = java.util.Map.of(
            Goal.OUTSIDE, new String[] {"i knew you'd come out and look.", "that's all it took to get you outside."},
            Goal.WOODS, new String[] {"i stood on that side so you'd go this way.", "you went where i wanted you to."},
            Goal.ALONE, new String[] {"now it's only you.", "they haven't noticed you're gone."},
            Goal.DARK, new String[] {"leave it dark.", "i put it out. leave it."},
            Goal.BEHIND, new String[] {"i made that noise so you'd turn around.", "you looked the wrong way."},
            Goal.HOME, new String[] {"good. stay inside tonight.", "lock the door. i'll be out here."});

    private static final java.util.Map<Do, String[]> FAILED = java.util.Map.of(
            Do.KNOCK, new String[] {"i knocked. you heard it.", "i knocked and you stayed where you were."},
            Do.DOOR, new String[] {"i opened the door for you. you stayed in.", "you just looked at the door."},
            Do.DARK, new String[] {"you sat there in the dark. most people run."},
            Do.CALL, new String[] {"you didn't go to the voice.", "you knew it wasn't them. how?"},
            Do.STEPS, new String[] {"i walked behind you and you never turned around.", "you heard me behind you. i know you did."},
            Do.BLOCK, new String[] {"you didn't run.", "you saw me and stayed where you were."},
            Do.BECKON, new String[] {"i waved you over. you didn't come."},
            Do.WAIT, new String[] {"i left you alone for a while. you still didn't come out."});

    private static final String[] SURPRISED = {"you don't usually do that.", "that's not what you did last time.", "i thought you'd do something else."};

    private static void say(ServerPlayer p, HauntData d, String[] lines, int in) {
        if (!Correspondence.hasShownHimself(d, p.getServer().overworld().getGameTime())) return;
        String line = lines[p.getRandom().nextInt(lines.length)];
        Correspondence.later(p, in, q -> {
            if (q.level().dimension() == Level.OVERWORLD && !q.getData(ModAttachments.HAUNT).ending.stopsHaunting()) Him.whisper(q, line);
        });
    }

    /** Something about how it went, when they're talking and he has only his own words (no AI). Or null. */
    @Nullable
    public static String aside(ServerPlayer p, RandomSource r) {
        Mind m = of(p);
        long now = p.getServer().overworld().getGameTime();
        if (m.outcomeAt < 0 || now - m.outcomeAt > 20 * 60 * 15 || m.last == null) return null;
        String[] lines = m.outcome.contains(", and it worked") ? GOT.get(m.last) : null;
        if (lines == null) {
            for (Do x : Do.values()) if (m.outcome.contains("you " + x.done + "; they stayed")) lines = FAILED.get(x);
        }
        if (lines == null) return null;
        m.outcomeAt = -1; // (once)
        return lines[r.nextInt(lines.length)];
    }

    // ================================================================ remembering

    /** Things that happen between them that he doesn't forget. (Events has everything, for a day.) */
    private static final Set<String> KEPT = Set.of("gaze", "ran", "page", "woods", "escaped", "hit", "spared", "love", "deal", "lured", "cast_out",
            "quest_done", "quest_failed", "killed_his", "freed_captive", "rescue", "rescued", "impaled", "told", "named", "letter", "took", "real_name");

    /** (From ai/Events: something happened.) */
    public static void happened(ServerPlayer p, String key, String text) {
        if (KEPT.contains(key)) write(p.getData(ModAttachments.HAUNT), p.getServer().overworld().getGameTime(), key, text);
    }

    /** One line a day for each kind of thing: the latest. */
    static void write(HauntData d, long now, String key, String text) {
        List<String> diary = d.mind.diary;
        String day = "day " + (d.daysHaunted(now) + 1) + "|" + key + "|";
        diary.removeIf(s -> s.startsWith(day) && !key.equals("plan"));
        diary.add(day + (text.length() > 480 ? text.substring(0, 480) : text));
        while (diary.size() > DIARY) diary.remove(0);
    }

    /** What was said, kept for the next time they come (nothing that could be somebody's address, number or age). */
    public static void said(ServerPlayer p, String[] turn) {
        List<String[]> said = of(p).said;
        if (!com.faceless.ai.Memories.fitToKeep(turn[0])) return;
        said.add(turn);
        while (said.size() > SAID) said.remove(0);
    }

    public static List<String[]> lastSaid(ServerPlayer p) {
        return List.copyOf(of(p).said);
    }

    // ================================================================ telling the AI

    /** What he's up to with them, what he's learned and what would come of what he could do: for the AI, in plain sentences. */
    public static String brief(ServerPlayer p) {
        HauntData d = p.getData(ModAttachments.HAUNT);
        Mind m = d.mind;
        long now = p.getServer().overworld().getGameTime();
        StringBuilder b = new StringBuilder();
        if (!m.diary.isEmpty()) {
            b.append("WHAT HAS HAPPENED BETWEEN YOU (you remember all of it; today is day ").append(d.daysHaunted(now) + 1).append(")\n");
            int n = m.diary.size();
            for (String s : m.diary.subList(Math.max(0, n - 14), n)) {
                String[] part = s.split("\\|", 3);
                b.append("- ").append(part[0]).append(": ").append(part.length > 2 ? part[2] : "").append('\n');
            }
        }
        List<String> ways = new ArrayList<>();
        for (Do x : Do.values()) {
            for (boolean in : new boolean[] {true, false}) {
                int all = m.learned.times(x, in);
                if (all < 3) continue;
                Then most = null;
                for (Then t : Then.values()) if (most == null || m.learned.times(x, in, t) > m.learned.times(x, in, most)) most = t;
                if (m.learned.times(x, in, most) * 2 <= all) continue; // (anything might happen)
                ways.add("when you " + x.will + (in ? " and they're indoors" : " and they're outside") + ", they mostly " + most.will + " (" + m.learned.times(x, in, most) + " times out of " + all + ")");
            }
        }
        if (!ways.isEmpty()) b.append("HOW THEY ARE (what you've learned by trying)\n- ").append(String.join("\n- ", ways)).append('\n');
        if (d.proxy || d.forest.active || p.level().dimension() != Level.OVERWORLD) return b.toString();

        b.append("WHAT YOU'RE UP TO WITH THEM\n");
        if (m.goal != null) {
            b.append("Right now you want to ").append(m.goal.want).append(". So far: ").append(m.soFar.isEmpty() ? "" : String.join(". then ", m.soFar) + ". ");
            if (m.doing != null) {
                b.append("you've just ").append(m.doing == Do.WAIT ? "gone quiet, so they'll think you've left" : m.doing.done).append(", and you're watching what they do. ");
                if (m.expected != null) b.append("you expect them to ").append(m.expected.will).append(". ");
                b.append(String.join("; ", Foretelling.ahead(m.goal, m.before, m.doing, m.left, Foretelling.MOVES - m.moves + 1, m.learned))).append('.');
            } else {
                b.append("you're deciding what to do next.");
            }
            b.append('\n');
        } else if (!gentle(d)) {
            int stage = Math.max(1, d.stage(now));
            State s = look(p);
            b.append("Nothing just now. What you could want of them, and how you'd go about it from where they are (\"want\"):\n");
            for (Goal g : Goal.values()) {
                if (g == Goal.HOME || Foretelling.value(g, s) >= 1 || g == Goal.WOODS && toTrees(p) == null) continue;
                Set<Do> can = can(p, stage, g);
                Do first = Foretelling.choose(g, s, can, Foretelling.MOVES, m.learned).first();
                if (first == null) continue;
                b.append("- ").append(g.name().toLowerCase(java.util.Locale.ROOT)).append(": ").append(g.want).append(". first you ").append(first.will).append("; ")
                        .append(String.join("; ", Foretelling.ahead(g, s, first, can, Foretelling.MOVES, m.learned))).append('\n');
            }
        } else {
            b.append("Nothing. You only watch over them.\n");
        }
        return b.toString();
    }

    /** He's made up his mind (while they were talking) what he wants of them next. */
    public static void wants(ServerPlayer p, @Nullable String goal) {
        HauntData d = p.getData(ModAttachments.HAUNT);
        Goal g = Goal.byName(goal);
        if (g == null || g == Goal.HOME || g == d.mind.goal || d.proxy || gentle(d)) return;
        d.mind.next = g;
        d.mind.nextUntil = p.getServer().overworld().getGameTime() + HauntData.DAY;
    }

    public static String expects(ServerPlayer p) {
        return of(p).expects;
    }

    public static void expects(ServerPlayer p, @Nullable String what) {
        of(p).expects = what == null ? "" : what.length() > 200 ? what.substring(0, 200) : what;
    }

    /** For /faceless plan. */
    public static String describe(ServerPlayer p) {
        String b = brief(p).trim();
        Mind m = of(p);
        HauntData d = p.getData(ModAttachments.HAUNT);
        long now = p.getServer().overworld().getGameTime();
        String quiet = !notNow(p, d, now) ? "" : Dread.resting(d, now) ? "\n(He's letting them rest for another " + Math.max(1, (d.breatherUntil - now) / 1200) + " min.)"
                : "\n(He'll start nothing with them just now: warded, asleep, his proxy, or something bigger going on.)";
        return "His mind about " + p.getGameProfile().getName() + "\n" + b + quiet + (m.next == null ? "" : "\nNext he means to: " + m.next.want)
                + (m.expects.isEmpty() ? "" : "\nWhen they last spoke, he expected: " + m.expects);
    }
}
