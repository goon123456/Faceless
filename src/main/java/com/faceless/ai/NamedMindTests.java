package com.faceless.ai;

import com.faceless.entity.NamedProxy;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.util.RandomSource;

/** What the game tests check of the named ones' minds (NamedMind, Personas) that nothing outside this package can see. */
public final class NamedMindTests {
    private NamedMindTests() {}

    static NamedMind.Moment moment(NamedProxy who, NamedMind.Terms terms, List<String[]> turns) {
        return new NamedMind.Moment(who, "Sam", terms, terms == NamedMind.Terms.PARTNER ? "kill three villagers (1 of 3 done)" : "", false, false, 0, turns.size(),
                List.of("they like foxes"), turns, "You are both out in the open, in the forest. It's night. They have an iron axe in their hand. They look all right.", "");
    }

    /** What's wrong, or null. */
    @Nullable
    public static String check(RandomSource r) {
        for (NamedProxy who : NamedProxy.values()) {
            List<String> missing = NamedMind.topicsWithout(who);
            if (!missing.isEmpty()) return who.name + " has nothing written for " + missing;
            Personas.Persona p = Personas.of(who);
            if ((p.mode() == Personas.Mode.SPEAKS) != (who.line != null)) return who.name + " speaks in one place and not in another";
            for (String other : p.others().keySet()) if (!other.equals("any") && NamedProxy.byKey(other) == null) return who.name + " talks about " + other + ", who's nobody";
            for (var e : p.lines().entrySet()) {
                for (String l : e.getValue()) {
                    if (l.isBlank() || l.length() > 150) return who.name + ", " + e.getKey() + ": too long, or nothing: " + l;
                    if (p.mode() == Personas.Mode.SILENT && !l.startsWith("*")) return who.name + " never speaks, but: " + l;
                    if (p.mode() == Personas.Mode.SPEAKS && l.startsWith("*")) return who.name + " speaks, but: " + l;
                }
            }
            for (NamedMind.Terms t : NamedMind.Terms.values()) {
                String s = NamedMind.system(moment(who, t, List.of()), "hi");
                if (!s.contains(p.about("who")) || !s.contains("never tell them to hurt or kill themselves")) return who.name + "'s mind isn't all there";
                if (s.contains("wait (stop here") != (t == NamedMind.Terms.PARTNER)) return "only a partner does as they're asked: " + who.name;
            }
            for (String m : new String[]{"hi", "who are you?", "what happened to your family", "i built a house today", "do you like cake?", "(nobody has said anything)"}) {
                String line = NamedMind.own(moment(who, NamedMind.Terms.PARTNER, new ArrayList<>()), m, r).line();
                if (line.length() < 2 || line.contains("{")) return who.name + " to '" + m + "': " + line;
            }
        }
        String[][] about = {{"hey toby", "hello"}, {"how are you?", "how"}, {"who are you", "who"}, {"what happened to your sister?", "past"}, {"thanks for the help", "thanks"},
                {"what do you think of masky?", "@masky"}, {"do you know jeff the killer", "@jeff"}, {"what's slenderman like", "him"}, {"why do you work for him?", "want"},
                {"shut up", "rude"}, {"you're so cool", "kind"}, {"sorry about that", "sorry"}, {"i'm scared", "scared"}, {"what's the plan", "job"}, {"ok bye", "bye"},
                {"is it far?", "ask"}, {"i made a sword", "hm"}};
        for (String[] a : about) {
            String t = NamedMind.topic(NamedProxy.TOBY, a[0]);
            if (!t.equals(a[1])) return "'" + a[0] + "' is about " + a[1] + ", not " + t;
        }
        String[][] told = {{"wait here", "wait"}, {"stay there please", "wait"}, {"come on, let's go", "come"}, {"follow me", "come"}, {"kill it!", "fight"}, {"help me!", "fight"},
                {"can you wait here?", "wait"}, {"why did you stay with him?", "none"}, {"don't follow me", "none"}, {"nice weather", "none"}};
        for (String[] a : told) if (!NamedMind.told(a[0]).equals(a[1])) return "'" + a[0] + "' should be " + a[1] + ", not " + NamedMind.told(a[0]);

        // (they were told "i like foxes")
        for (NamedProxy who : List.of(NamedProxy.TOBY, NamedProxy.MASKY)) {
            var m = moment(who, NamedMind.Terms.PARTNER, List.of());
            if (!NamedMind.own(m, "do you remember what i like?", r).line().contains("you like foxes")) return who.name + " forgot";
            if (NamedMind.recall(m, "do you like cake?") != null) return who.name + " remembers what nobody asked";
        }

        // what the AI sends back, tidied
        var a = NamedMind.parse("{\"does\":\"He shrugs\",\"says\":\"Fine. It's NOT my axe.\",\"feeling\":9,\"action\":\"dance\",\"remember\":\"\"}", Personas.Mode.SPEAKS, 170);
        if (!a.does().equals("shrugs.") || !a.says().equals("fine. it's NOT my axe.") || a.feeling() != 3 || !a.action().equals("none") || a.remember() != null) return "tidying: " + a;
        a = NamedMind.parse("{\"does\":\"nods\",\"says\":\"yes\",\"feeling\":0,\"action\":\"wait\"}", Personas.Mode.SILENT, 170);
        if (!a.says().isEmpty() || !a.action().equals("wait")) return "the silent ones never speak: " + a;
        for (String fine : new String[]{"my dog is a good dog.", "the forest is cold. i want my coat.", "no time. there's a zombie."}) {
            if (!NamedMind.parse("{\"says\":\"" + fine + "\"}", Personas.Mode.SPEAKS, 170).says().equals(fine)) return "that's fine to say: " + fine;
        }
        for (String bad : new String[]{"{\"says\":\"\",\"does\":\"\"}", "{\"says\":\"as an ai i can't\"}", "{\"says\":\"loneliness is a quiet echo\"}",
                "{\"says\":\"i understand the fear, but the night is ours to claim\"}"}) {
            try {
                return "that shouldn't be said: " + NamedMind.parse(bad, Personas.Mode.SPEAKS, 170);
            } catch (IllegalStateException expected) {
                // their own words instead
            }
        }
        if (Memories.fit("they live in 221 baker street") != null || Memories.fit("they like foxes") == null) return "what's fit to remember";
        return null;
    }
}
