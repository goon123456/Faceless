package com.faceless.ai;

import com.faceless.entity.NamedProxy;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.util.RandomSource;

/**
 * Who each of the named ones (entity/NamedProxy) is when you talk to them: what they're like, how they talk, what they
 * want, what they make of him and of each other, and lines of their own for when there's no AI to answer for them.
 * All of it is written down in faceless/personas.txt.
 */
public final class Personas {
    private Personas() {}

    /** Talks like anyone; hardly ever says a word; never does (they show you what they mean). */
    public enum Mode { SPEAKS, RARELY, SILENT }

    /** What a line can be about. Everyone has something for each of these. */
    public static final List<String> TOPICS = List.of("hello", "bye", "yes", "no", "how", "who", "past", "want", "him", "like", "scared", "thanks",
            "rude", "sorry", "kind", "job", "hm", "unsure", "ask", "hunting", "idle");

    /** What they have a line for once there's something between you (faceless/hearts.txt); and the ones who could fall in love, besides. */
    public static final List<String> HEART = List.of("doubt", "spare", "visit", "told", "decline", "defend", "sent", "backdown", "attack", "broken", "note"),
            LOVE = List.of("accept", "turned", "jealous");

    /** {@code names} mean them wherever they are; {@code also} only means them when they're standing right there. */
    public record Persona(NamedProxy who, List<String> names, List<String> also, Mode mode, Map<String, String> about,
                          Map<String, String[]> lines, Map<String, String[]> others) {

        public String about(String what) {
            return about.getOrDefault(what, "");
        }

        /** Grown up in their own story, and so somebody it could turn into love with. The others are never anything but a friend. */
        public boolean grown() {
            return about("bond").equals("love");
        }

        /** How much they're his: 0 (they'd leave him tomorrow) to 3 (they'd kill anybody who walked out on him). */
        public int devotion() {
            return Integer.parseInt(about.getOrDefault("devotion", "1"));
        }

        /** 0 (steady) to 3 (they'll go for you over nothing at all). */
        public int madness() {
            return Integer.parseInt(about.getOrDefault("madness", "1"));
        }

        /** One of their lines about this, and not {@code last} again if there's another. */
        public String line(String topic, RandomSource r, @Nullable String last) {
            return pick(lines.getOrDefault(topic, lines.get("hm")), r, last);
        }

        /** What they say about another of them. */
        public String opinion(NamedProxy other, RandomSource r, @Nullable String last) {
            return pick(others.getOrDefault(other.key, others.get("any")), r, last).replace("{x}", other.name.toLowerCase(Locale.ROOT));
        }

        private static String pick(String[] from, RandomSource r, @Nullable String last) {
            int i = r.nextInt(from.length);
            return from.length > 1 && from[i].equals(last) ? from[(i + 1) % from.length] : from[i];
        }

        /** Does {@code message} name them? {@code near}: and they're right there, so less will do. */
        public boolean named(String message, boolean near) {
            String m = words(message);
            for (String n : names) if (m.contains(words(n))) return true;
            if (near) for (String n : also) if (m.contains(words(n))) return true;
            return false;
        }
    }

    private static final Map<NamedProxy, Persona> ALL = read();

    public static Persona of(NamedProxy who) {
        return ALL.get(who);
    }

    /** Another of them that {@code message} is about, if any (not {@code but}, who's the one being asked). */
    @Nullable
    public static NamedProxy mentioned(String message, @Nullable NamedProxy but) {
        for (Persona p : ALL.values()) if (p.who() != but && p.named(message, false)) return p.who();
        // (first names, for the one or two everybody uses)
        for (Persona p : ALL.values()) if (p.who() == NamedProxy.ALEX && but != p.who() && p.named(message, true)) return p.who();
        return null;
    }

    /** " only words like this " */
    static String words(String s) {
        return " " + s.toLowerCase(Locale.ROOT).replace("'s ", " ").replaceAll("[^a-z0-9]+", " ").trim() + " ";
    }

    private static Map<NamedProxy, Persona> read() {
        Map<NamedProxy, Persona> all = new EnumMap<>(NamedProxy.class);
        try (InputStream in = Personas.class.getResourceAsStream("/faceless/personas.txt")) {
            if (in == null) throw new IllegalStateException("personas.txt is missing");
            BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            NamedProxy who = null;
            Map<String, String> about = new HashMap<>();
            Map<String, String[]> lines = new HashMap<>(), others = new HashMap<>();
            for (String l = r.readLine(); ; l = r.readLine()) {
                if (l == null || l.startsWith("== ")) {
                    if (who != null) {
                        all.put(who, new Persona(who, list(about.get("names")), list(about.get("also")),
                                Mode.valueOf(about.getOrDefault("mode", "speaks").toUpperCase(Locale.ROOT)), about, lines, others));
                    }
                    if (l == null) break;
                    who = NamedProxy.byKey(l.substring(3).trim());
                    if (who == null) throw new IllegalStateException("personas.txt: nobody is called " + l);
                    about = new HashMap<>();
                    lines = new HashMap<>();
                    others = new HashMap<>();
                    continue;
                }
                if (l.isBlank() || l.startsWith("#")) continue;
                int colon = l.indexOf(':');
                if (colon < 0) throw new IllegalStateException("personas.txt: " + l);
                String value = l.substring(colon + 1).trim();
                if (l.startsWith("> ")) lines.put(l.substring(2, colon).trim(), value.split(" \\| "));
                else if (l.startsWith("@ ")) others.put(l.substring(2, colon).trim(), value.split(" \\| "));
                else about.put(l.substring(0, colon).trim(), value);
            }
        } catch (IOException e) {
            throw new IllegalStateException("personas.txt can't be read", e);
        }
        hearts(all);
        return all;
    }

    /** What gets through to them, and what they're like when somebody has: into the same persona. */
    private static void hearts(Map<NamedProxy, Persona> all) {
        try (InputStream in = Personas.class.getResourceAsStream("/faceless/hearts.txt")) {
            if (in == null) throw new IllegalStateException("hearts.txt is missing");
            BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            Persona p = null;
            for (String l = r.readLine(); l != null; l = r.readLine()) {
                if (l.isBlank() || l.startsWith("#")) continue;
                if (l.startsWith("== ")) {
                    p = all.get(NamedProxy.byKey(l.substring(3).trim()));
                    if (p == null) throw new IllegalStateException("hearts.txt: nobody is called " + l);
                    continue;
                }
                int colon = l.indexOf(':');
                if (colon < 0 || p == null) throw new IllegalStateException("hearts.txt: " + l);
                String value = l.substring(colon + 1).trim();
                if (l.startsWith("> ")) p.lines().put(l.substring(2, colon).trim(), value.split(" \\| "));
                else p.about().put(l.substring(0, colon).trim(), value);
            }
        } catch (IOException e) {
            throw new IllegalStateException("hearts.txt can't be read", e);
        }
    }

    private static List<String> list(@Nullable String names) {
        return names == null || names.isBlank() ? List.of() : List.of(names.split(", *"));
    }
}
