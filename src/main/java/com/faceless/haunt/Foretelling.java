package com.faceless.haunt;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;

/**
 * How he thinks ahead: nothing in here touches the world. Given where someone is, what he could do to them, how people
 * take that and how <i>this</i> one has taken it before, it works out which thing to do first so that, a few moves on,
 * they're where he wants them. (haunt/HisMind looks at the world, does it, and watches what they really do.)
 */
public final class Foretelling {
    private Foretelling() {}

    /** The most moves he'll make for one thing before he lets it go. */
    public static final int MOVES = 4;
    /** Worth less than this over what he has already, it isn't worth doing. */
    public static final double WORTH_IT = 0.12;

    /** What he can do to move someone. */
    public enum Do {
        KNOCK("knock on the wall beside them", "knocked on the wall beside them", 25),
        DOOR("open their door", "opened their door", 25),
        DARK("put out their lights", "put out their lights", 25),
        CALL("call them in a voice they know", "called them in a voice they know", 40),
        STEPS("walk up behind them, out of sight", "walked up behind them, out of sight", 14),
        BLOCK("stand where they'd rather go", "stood where they'd rather go", 30),
        BECKON("beckon to them from the trees", "beckoned to them from the trees", 40),
        WAIT("leave them alone until they think you've gone", "left them alone so they'd think you had gone", 150);

        /** To him ("you knock..."), and once it's done. */
        public final String will, done;
        /** How long he gives it before he decides they won't. */
        public final int seconds;

        Do(String will, String done, int seconds) {
            this.will = will;
            this.done = done;
            this.seconds = seconds;
        }
    }

    /** What they do about it. */
    public enum Then {
        STAYED("stay where they are", "stayed where they were"),
        OUT("come outside", "came outside"),
        IN("go inside", "went inside"),
        TREES("go into the trees", "went into the trees"),
        RAN("go off another way", "went off another way"),
        TURNED("turn round to look", "turned round to look"),
        LIT("light it up again", "lit it up again"),
        APART("walk away from the others", "walked away from the others");

        public final String will, did;

        Then(String will, String did) {
            this.will = will;
            this.did = did;
        }
    }

    /** What he wants of them. */
    public enum Goal {
        OUTSIDE("get them to come outside"),
        WOODS("get them into the trees, on their own"),
        ALONE("get them away from the people they're with"),
        DARK("get them to stand in the dark"),
        BEHIND("make them look behind them, and be in front of them when they turn back"),
        /** (Only the ones he'd never hurt.) */
        HOME("get them safely indoors before anything else finds them");

        public final String want;

        Goal(String want) {
            this.want = want;
        }

        @Nullable
        public static Goal byName(@Nullable String s) {
            if (s == null) return null;
            for (Goal g : values()) if (g.name().equalsIgnoreCase(s.trim())) return g;
            return null;
        }
    }

    /** Where someone is, as far as it matters to him. */
    public record State(boolean in, boolean trees, boolean company, boolean lit, boolean turned) {
        int bits() {
            return (in ? 1 : 0) | (trees ? 2 : 0) | (company ? 4 : 0) | (lit ? 8 : 0) | (turned ? 16 : 0);
        }

        static State of(int b) {
            return new State((b & 1) != 0, (b & 2) != 0, (b & 4) != 0, (b & 8) != 0, (b & 16) != 0);
        }

        /** What it'd be if he did {@code d} and they did {@code t}. */
        public State after(Do d, Then t) {
            boolean light = d != Do.DARK && lit;
            return switch (t) {
                case STAYED -> new State(in, trees, company, light, false);
                case OUT -> new State(false, trees, company, light, false);
                case IN -> new State(true, false, company, light, false);
                case TREES -> new State(false, true, company, light, false);
                case RAN -> new State(in, trees, company, light, false);
                case TURNED -> new State(in, trees, company, light, true);
                case LIT -> new State(in, trees, company, true, false);
                case APART -> new State(in, trees, false, light, false);
            };
        }
    }

    /** How near that is to what he wants, 0..1. */
    public static double value(Goal g, State s) {
        return switch (g) {
            case OUTSIDE -> s.in ? 0 : 1;
            case WOODS -> s.in ? 0 : !s.trees ? 0.2 : s.company ? 0.6 : 1;
            case ALONE -> s.company ? 0 : 1;
            case DARK -> s.lit ? 0 : 1;
            case BEHIND -> s.turned ? 1 : 0;
            case HOME -> s.in ? 1 : 0;
        };
    }

    /** Could that be done to someone there at all? */
    static boolean fits(Do d, State s, Goal g) {
        if (g == Goal.HOME) return !s.in && (d == Do.STEPS || d == Do.BLOCK);
        return switch (d) {
            case KNOCK, DOOR -> s.in;
            case DARK -> s.lit;
            case BLOCK -> !s.in && !s.trees;
            case BECKON -> !s.in;
            // (nobody's fooled into looking behind them by nothing happening)
            case WAIT -> g != Goal.BEHIND && g != Goal.DARK;
            default -> true;
        };
    }

    /** How people take it, before he knows anything about this one: out of ten or so. */
    private static double usual(Do d, State s, Then t, Goal g) {
        if (t == Then.OUT && !s.in || t == Then.IN && s.in || t == Then.TREES && (s.in || s.trees)
                || t == Then.APART && !s.company || t == Then.LIT && s.lit && d != Do.DARK) return 0;
        return switch (d) {
            case KNOCK -> switch (t) { case OUT -> 3; case STAYED -> 5; case TURNED -> 2; default -> 0; };
            case DOOR -> switch (t) { case OUT -> 3.5; case STAYED -> 4; case TURNED -> 2; case LIT -> 0.5; default -> 0; };
            case DARK -> switch (t) { case STAYED -> 4; case LIT -> 3.5; case OUT -> 1; case IN -> 1; case RAN -> 1; default -> 0; };
            case CALL -> switch (t) { case STAYED -> 4; case OUT -> 3; case TREES -> 2; case APART -> 3; case RAN -> 1; case TURNED -> 1; default -> 0; };
            case STEPS -> switch (t) { case TURNED -> 4; case RAN -> 2.5; case IN -> 2; case TREES -> 1; case STAYED -> 2; case OUT -> 0.5; default -> 0; };
            // (he picks the side he stands on, so away from him is where he'd like them)
            case BLOCK -> switch (t) { case TREES -> g == Goal.HOME ? 1 : 5; case IN -> g == Goal.HOME ? 4 : 1; case RAN -> 2; case STAYED -> 2.5; default -> 0; };
            case BECKON -> switch (t) { case TREES -> 3; case RAN -> 3; case IN -> 1; case STAYED -> 3; case APART -> 1; default -> 0; };
            case WAIT -> switch (t) { case STAYED -> 5; case OUT -> 3; case TREES -> 1; case RAN -> 2; case APART -> 1; case IN -> 1; default -> 0; };
        };
    }

    /** What he's seen this one do: how often, for each thing he does (indoors and out kept apart), they did what. */
    public static final class Learned {
        static final int SIZE = Do.values().length * 2 * Then.values().length;
        final int[] seen = new int[SIZE];

        private static int at(Do d, boolean in, Then t) {
            return (d.ordinal() * 2 + (in ? 1 : 0)) * Then.values().length + t.ordinal();
        }

        public int times(Do d, boolean in, Then t) {
            return seen[at(d, in, t)];
        }

        public int times(Do d, boolean in) {
            int n = 0;
            for (Then t : Then.values()) n += times(d, in, t);
            return n;
        }

        /** They did {@code t} when he did {@code d}. (Past a dozen, the old ones count for half: people change.) */
        public void saw(Do d, boolean in, Then t) {
            seen[at(d, in, t)]++;
            if (times(d, in) > 12) for (Then o : Then.values()) seen[at(d, in, o)] /= 2;
        }

        public int[] save() {
            return seen.clone();
        }

        public void load(int[] from) {
            java.util.Arrays.fill(seen, 0);
            if (from.length == SIZE) System.arraycopy(from, 0, seen, 0, SIZE);
        }
    }

    /** How likely each thing they could do is, if he does {@code d}: how people are, and more and more how this one is. */
    public static Map<Then, Double> likely(Do d, State s, Goal g, Learned l) {
        Map<Then, Double> out = new EnumMap<>(Then.class);
        double usual = 0, seen = 0;
        for (Then t : Then.values()) {
            double u = usual(d, s, t, g);
            usual += u;
            if (u > 0) seen += l.times(d, s.in, t);
        }
        if (usual <= 0) return out;
        double trust = 3; // (what people usually do is worth three times of having seen it)
        for (Then t : Then.values()) {
            double u = usual(d, s, t, g);
            if (u > 0) out.put(t, (u / usual * trust + l.times(d, s.in, t)) / (trust + seen));
        }
        return out;
    }

    /** What he'd do first, and how good the whole of it looks from here. */
    public record Choice(@Nullable Do first, double worth) {}

    /** The best way to {@code g} from {@code s}, up to {@code moves} moves, using each thing in {@code can} once. */
    public static Choice choose(Goal g, State s, Set<Do> can, int moves, Learned l) {
        int left = 0;
        for (Do d : can) left |= 1 << d.ordinal();
        return search(g, s, left, moves, l, new HashMap<>());
    }

    private static Choice search(Goal g, State s, int left, int moves, Learned l, Map<Integer, Choice> known) {
        double now = value(g, s);
        if (now >= 1 || moves <= 0 || left == 0) return new Choice(null, now);
        int key = s.bits() | left << 5 | moves << 16;
        Choice had = known.get(key);
        if (had != null) return had;
        Choice best = new Choice(null, now);
        for (Do d : Do.values()) {
            if ((left & 1 << d.ordinal()) == 0 || !fits(d, s, g)) continue;
            double worth = 0;
            for (Map.Entry<Then, Double> e : likely(d, s, g, l).entrySet()) {
                worth += e.getValue() * search(g, s.after(d, e.getKey()), left & ~(1 << d.ordinal()), moves - 1, l, known).worth;
            }
            worth *= 0.93; // (sooner is better)
            if (worth > best.worth) best = new Choice(d, worth);
        }
        known.put(key, best);
        return best;
    }

    /** What he expects of them if he does {@code d}: the likeliest. */
    @Nullable
    public static Then expected(Do d, State s, Goal g, Learned l) {
        Then best = null;
        double p = 0;
        for (Map.Entry<Then, Double> e : likely(d, s, g, l).entrySet()) {
            if (e.getValue() > p) {
                p = e.getValue();
                best = e.getKey();
            }
        }
        return best;
    }

    /** What could come of {@code d}, likeliest first: "if they come outside, that's where you want them". */
    public static List<String> ahead(Goal g, State s, Do d, Set<Do> can, int moves, Learned l) {
        Set<Do> rest = can.isEmpty() ? EnumSet.noneOf(Do.class) : EnumSet.copyOf(can);
        rest.remove(d);
        List<Map.Entry<Then, Double>> all = new ArrayList<>(likely(d, s, g, l).entrySet());
        all.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
        List<String> out = new ArrayList<>();
        for (Map.Entry<Then, Double> e : all.subList(0, Math.min(3, all.size()))) {
            State then = s.after(d, e.getKey());
            Choice next = choose(g, then, rest, moves - 1, l);
            out.add("if they " + e.getKey().will + ", " + (value(g, then) >= 1 ? "that's what you wanted"
                    : next.first == null || next.worth - value(g, then) < WORTH_IT ? "you let it go for now" : "you " + next.first.will));
        }
        return out;
    }
}
