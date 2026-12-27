package com.faceless.ai;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Something one of the named ones has made up its mind to do (entity/Errand does it): {@code act}, one of {@link #ALL},
 * and {@code what} it's to do with, in plain words ("the chest", "zombie", "north"), which may be empty.
 */
public record Deed(String act, String what) {
    public static final String WAIT = "wait", COME = "come", FIGHT = "fight", STOP = "stop", SIT = "sit", STAND = "stand", GO = "go", LEAD = "lead", FETCH = "fetch", GIVE = "give",
            FOOD = "food", GUARD = "guard", SCOUT = "scout", HIDE = "hide", RUN = "run", BACK = "back", CLOSE = "close", LOOK = "look", LEAVE = "leave";

    /** What each of them is, the way it's put to the AI. */
    private static final Map<String, String> SAID = new LinkedHashMap<>();

    static {
        SAID.put(WAIT, "stop here and stay until they call you");
        SAID.put(COME, "go with them (again)");
        SAID.put(FIGHT, "go for something. what: which one");
        SAID.put(STOP, "leave off fighting, or whatever you're in the middle of");
        SAID.put(SIT, "sit down on the ground. what: what to sit by, or empty");
        SAID.put(STAND, "get up");
        SAID.put(GO, "walk over to something. what: what");
        SAID.put(LEAD, "walk ahead and show them the way. what: the place");
        SAID.put(FETCH, "get a thing that's lying about, or out of a chest, and bring it to them. what: the thing itself (bread, food, a torch), not what it's in");
        SAID.put(GIVE, "hand them something you're carrying. what: the thing");
        SAID.put(FOOD, "go and kill an animal and bring them the meat");
        SAID.put(GUARD, "stand guard here and go for anything that comes near");
        SAID.put(SCOUT, "go off and see what's there, and come back and tell them. what: north, south, east, west or a place");
        SAID.put(HIDE, "get out of sight and keep low");
        SAID.put(RUN, "run from what's after you");
        SAID.put(BACK, "give them more room");
        SAID.put(CLOSE, "stay right beside them");
        SAID.put(LOOK, "look at something and point at it. what: what");
        SAID.put(LEAVE, "say goodbye and go");
    }

    public static final List<String> ALL = List.copyOf(SAID.keySet());

    static String explain(List<String> which) {
        StringBuilder b = new StringBuilder();
        SAID.forEach((k, v) -> {
            if (which.contains(k)) b.append("- ").append(k).append(": ").append(v).append(".\n");
        });
        return b.toString();
    }

    /** Fit to be done, or null. */
    static Deed of(String act, String what) {
        String a = act.trim().toLowerCase(Locale.ROOT), w = what.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        if (!ALL.contains(a)) return null;
        return new Deed(a, w.equals("none") ? "" : w.length() > 60 ? w.substring(0, 60) : w);
    }

    // ================================================================ asked for, in so many words

    private static final String THE = "(?:the |a |an |some |that |those |this |my |your |any )?";
    /** (What's asked for, up to where they start on about something else.) */
    private static final String THING = "([a-z][a-z ]{1,28}?)(?: (?:for me|please|over there|there|here|from|out of|in the|on the|and|so|now|then|if|because) .*| (?:for me|please|over there|there|here|now|then))? $";

    private record Ask(Pattern said, String act, boolean what) {}

    private static final List<Ask> ASKS = List.of(
            new Ask(Pattern.compile(" (?:stop (?:fighting|attacking|it|that)|leave (?:it|him|her|them) (?:alone|be)|don t (?:attack|kill|fight|hurt)|stand down|calm down) "), STOP, false),
            new Ask(Pattern.compile(" (?:sit down|sit with me|sit here|have a seat|take a seat|sit) "), SIT, false),
            new Ask(Pattern.compile(" (?:stand up|get up|on your feet) "), STAND, false),
            new Ask(Pattern.compile(" (?:hide|get down|get low|take cover) "), HIDE, false),
            new Ask(Pattern.compile(" (?:run away|run for it|run) "), RUN, false),
            new Ask(Pattern.compile(" (?:scout|have a look|check|look|see what s)(?: ahead| around| out)?(?: to)?(?: the)? (north|south|east|west) "), SCOUT, true),
            new Ask(Pattern.compile(" (?:scout ahead|scout around|scout|check ahead|go ahead and look|have a look around|look around|see what s out there|see what s ahead) "), SCOUT, false),
            new Ask(Pattern.compile(" (?:(?:take me|lead me|show me the way|guide me|lead the way|walk me)(?: back)?(?: to)?|bring me(?: back)? to) " + THE + "(home|village|camp|water|[a-z]+) $"), LEAD, true),
            new Ask(Pattern.compile(" (?:find|get|catch|hunt|bring)(?: me| us)? (?:some |something |us )?(?:food|to eat|meat|dinner|lunch) "), FOOD, false),
            new Ask(Pattern.compile(" (?:give me|hand me|pass me|hand over|can i have|let me have) " + THE + THING), GIVE, true),
            new Ask(Pattern.compile(" (?:bring me|get me|fetch me|fetch|grab me|grab|pick up|go get|get) " + THE + THING), FETCH, true),
            new Ask(Pattern.compile(" (?:guard|keep watch|stand watch|watch my back|stand guard|keep an eye out|protect) "), GUARD, false),
            new Ask(Pattern.compile(" (?:kill|attack|go for|fight|get rid of|deal with) (?:the |that |those |this )([a-z ]{3,20}?) $"), FIGHT, true),
            new Ask(Pattern.compile(" (?:go to|walk to|go over to|head to|stand by|go stand by) " + THE + THING), GO, true),
            new Ask(Pattern.compile(" (?:back off|back up|give me (?:some )?space|too close|give me (?:some )?room|move back|step back) "), BACK, false),
            new Ask(Pattern.compile(" (?:stay close|stick with me|stick close|stay with me|stay near me|don t leave me) "), CLOSE, false),
            new Ask(Pattern.compile(" (?:look at) " + THE + THING), LOOK, true),
            new Ask(Pattern.compile(" (?:you can go|go home|you should go|go away|leave now) "), LEAVE, false));

    private static final Pattern PAST = Pattern.compile("^ (?:i|he|she|they|we|it|why|when|did|do|does|who|how|what) ");

    /** What {@code message} asks them to do, going only by the words of it: nothing, nearly always. */
    static List<Deed> asked(String message) {
        List<Deed> out = new ArrayList<>();
        String t = Personas.words(message.replace('\u2019', '\''));
        if (PAST.matcher(t).find() || t.trim().split(" ").length > 14) return out;
        for (Ask a : ASKS) {
            Matcher m = a.said().matcher(t);
            if (!m.find()) continue;
            // ("don't run": that's not asking them to)
            if (!a.act().equals(STOP) && t.substring(0, m.start() + 1).contains(" don t ")) return out;
            String what = a.what() ? m.group(1).trim() : "";
            if (what.equals("it") || what.equals("that") || what.equals("me") || what.equals("him")) {
                if (!a.act().equals(FIGHT)) continue;
                what = "";
            }
            if (a.act().equals(GIVE) && what.matches("(?:a )?(?:break|minute|second|sec|moment|hand|hug|chance)")) return out;
            out.add(new Deed(a.act(), what));
            return out;
        }
        String told = NamedMind.told(message);
        if (!told.equals(NamedMind.NONE)) out.add(new Deed(told, ""));
        return out;
    }
}
