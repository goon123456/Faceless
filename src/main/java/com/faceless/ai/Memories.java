package com.faceless.ai;

import com.faceless.haunt.HauntData;
import com.faceless.registry.ModAttachments;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;

/**
 * What he remembers about each player, for good (saved with them): what they like and hate, their
 * pets, what scares them, what they're building, what they want to be called. He picks these up from
 * what they say to him (and, with the AI, whatever it thinks is worth keeping) and brings them up later.
 * Only harmless things: nothing that looks like an address, a phone number, an age or a link.
 *
 * Stored as "kind|text": name, like, dislike, pet, fear, fav, doing, or other (written by the AI).
 */
public final class Memories {
    private Memories() {}

    public static final int MAX = 16;

    private static final String WORDS = "([a-z][a-z' -]{1,30}?)";
    private static final String END = "(?:\\s+(?:a lot|so much|too|very much|really|lol|haha|though|tho))?\\s*(?:[.!,?]|$| and | but )";
    private static final Pattern NAME = Pattern.compile("(?:^| )(?:my name is|call me|i'm called|i am called|my name's) ([a-z][a-z'-]{1,15})\\b");
    private static final Pattern LIKE = Pattern.compile("(?:^| )i (?:really |kinda |also )?(?:like|love|enjoy|adore) " + WORDS + END);
    private static final Pattern DISLIKE = Pattern.compile("(?:^| )i (?:really |kinda |also )?(?:hate|dislike|can't stand|cant stand) " + WORDS + END);
    private static final Pattern PET = Pattern.compile(
            "(?:my|i have a|i've got a|i got a) (dog|cat|pet|parrot|wolf|horse|fox|rabbit|bunny|bird|hamster|fish|axolotl|frog|turtle)"
                    + "(?:'s name is| is called| is named| named| called| who's called) ([a-z][a-z'-]{1,15})\\b");
    private static final Pattern FEAR = Pattern.compile("(?:^| )i'?m (?:really |so )?(?:scared|afraid|terrified|frightened) of " + WORDS + END);
    private static final Pattern FAV = Pattern.compile("my fav(?:ou?rite)? ([a-z]{3,12}) is " + WORDS + END);
    private static final Pattern DOING = Pattern.compile("(?:^| )i'?m (?:building|making|working on) (?:a |an |my |the )?" + WORDS + END);
    private static final Set<String> NOT_THINGS = Set.of("you", "u", "it", "this", "that", "them", "him", "her", "me", "myself",
            "everything", "nothing", "anything", "something", "everyone", "nobody", "the woods", "your face", "here", "there");
    private static final Set<String> NOT_NAMES = Set.of("not", "the", "a", "an", "him", "her", "it", "you", "me", "nobody", "steve");

    public static List<String> of(ServerPlayer player) {
        return player.getData(ModAttachments.HAUNT).facts;
    }

    /** Learns what it can from something they said. Returns what was learned (for tests), or null. */
    @Nullable
    public static String learn(ServerPlayer player, String message) {
        String t = " " + message.toLowerCase(Locale.ROOT).replace('’', '\'').replaceAll("\\s+", " ").trim();
        String found = null;
        Matcher m;
        if ((m = NAME.matcher(t)).find() && !NOT_NAMES.contains(m.group(1))) found = "name|" + m.group(1);
        else if ((m = PET.matcher(t)).find()) found = "pet|" + m.group(2) + "|" + m.group(1);
        else if ((m = FEAR.matcher(t)).find() && thing(m.group(1))) found = "fear|" + clean(m.group(1));
        else if ((m = FAV.matcher(t)).find() && thing(m.group(2))) found = "fav|" + m.group(1) + "|" + clean(m.group(2));
        else if ((m = DISLIKE.matcher(t)).find() && thing(m.group(1))) found = "dislike|" + clean(m.group(1));
        else if ((m = LIKE.matcher(t)).find() && thing(m.group(1))) found = "like|" + clean(m.group(1));
        else if ((m = DOING.matcher(t)).find() && thing(m.group(1))) found = "doing|" + clean(m.group(1));
        if (found != null) keep(player, found);
        return found;
    }

    /** Something the AI decided was worth remembering (in its own words), unless he already knows it. */
    public static void keepFromAI(ServerPlayer player, @Nullable String fact) {
        if (fact == null) return;
        String f = fact.replaceAll("\\s+", " ").replace("|", " ").trim().toLowerCase(Locale.ROOT).replaceAll("[.!]+$", "");
        if (f.isEmpty() || f.length() > 90 || !safe(f) || f.equals("none") || f.equals("nothing")) return;
        String gist = gist(f);
        if (gist.length() < 3) return;
        for (String known : describe(player)) {
            String g = gist(known);
            if (!g.isEmpty() && ((" " + g + " ").contains(" " + gist + " ") || (" " + gist + " ").contains(" " + g + " "))) {
                return; // he knew that already
            }
        }
        keep(player, "other|" + f);
    }

    private static final Pattern FILLER_WORDS = Pattern.compile("\\b(?:they|their|them|theyre|is|are|was|a|an|the|to|be|called|"
            + "named|name|has|have|got|own|owns|likes?|loves?|enjoys?|really|very|of|for|and|wants?|building|builds?|making|makes?|s)\\b");

    /** The words that matter, for spotting the same fact said two ways ("their cat's name is pepper" = "cat pepper"). */
    static String gist(String s) {
        String t = s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", " ");
        return FILLER_WORDS.matcher(t).replaceAll(" ").replaceAll("\\s+", " ").trim();
    }

    private static boolean thing(String s) {
        String c = clean(s);
        return c.length() >= 3 && !NOT_THINGS.contains(c) && !c.matches("(?:you|your|you're|it|this|that|being|him|her|them|me) .*")
                && safe(c);
    }

    private static String clean(String s) {
        return s.trim().replaceAll("^(?:the|a|an|my|some) ", "").replaceAll("[ ,.!?]+$", "");
    }

    /** Nothing that could be someone's address, number, age, or a link. */
    private static boolean safe(String s) {
        String l = s.toLowerCase(Locale.ROOT);
        return !l.matches(".*\\d{3,}.*") && !l.contains("@") && !l.contains("http") && !l.contains("www")
                && !l.matches(".*\\b(years old|yrs old|my address|street|road|avenue|phone|school called|live in|live at)\\b.*");
    }

    private static void keep(ServerPlayer player, String fact) {
        HauntData d = player.getData(ModAttachments.HAUNT);
        String kind = fact.substring(0, fact.indexOf('|'));
        // one name, one of each favourite kind; otherwise no exact repeats
        d.facts.removeIf(f -> f.equals(fact) || (kind.equals("name") && f.startsWith("name|"))
                || (kind.equals("fav") && f.startsWith(fact.substring(0, fact.lastIndexOf('|') + 1))));
        d.facts.add(fact);
        while (d.facts.size() > MAX) d.facts.remove(0);
    }

    /** What they asked to be called, if they did. */
    @Nullable
    public static String preferredName(ServerPlayer player) {
        for (String f : of(player)) if (f.startsWith("name|")) return f.substring(5);
        return null;
    }

    /** For the AI: what he knows about them, in plain words. */
    public static List<String> describe(ServerPlayer player) {
        List<String> out = new ArrayList<>();
        for (String f : of(player)) {
            String[] p = f.split("\\|");
            out.add(switch (p[0]) {
                case "name" -> "they want to be called " + p[1];
                case "pet" -> "they have a " + (p.length > 2 ? p[2] : "pet") + " called " + p[1];
                case "like" -> "they like " + p[1];
                case "dislike" -> "they hate " + p[1];
                case "fear" -> "they are scared of " + p[1];
                case "fav" -> "their favourite " + p[1] + " is " + (p.length > 2 ? p[2] : "");
                case "doing" -> "they are building " + p[1];
                default -> p.length > 1 ? p[1] : f;
            });
        }
        return out;
    }

    /** What he says when he's just learned it (built-in brain), or null. group: 0 cold .. 3 obsessed. */
    @Nullable
    public static String acknowledge(String fact, int group) {
        String[] p = fact.split("\\|");
        if (p.length < 2) return null;
        String x = p[1];
        String[] lines = switch (p[0]) {
            case "name" -> new String[] {x + ". i'll remember that.", x + ". i'll call you that.", x + ". it's a lovely name. i'll say it softly.",
                    x + ". " + x + ". i'll never call you anything else."};
            case "like" -> new String[] {"you like " + x + ". noted.", "you like " + x + "? i'll remember that.", x + ". i'll remember you like it.",
                    "you like " + x + ". then i'll learn to like it too."};
            case "dislike" -> new String[] {"you hate " + x + ". good to know.", "you hate " + x + ". i'll remember.",
                    "then i'll keep " + x + " away from you.", "if you hate " + x + ", so do i."};
            case "pet" -> new String[] {x + ". i've seen it watching the trees.", "a " + (p.length > 2 ? p[2] : "pet") + " called " + x + ". i'll watch it too.",
                    x + ". i'll make sure nothing happens to it.", x + ". it's mine now too. like you."};
            case "fear" -> new String[] {"scared of " + x + ". i'll remember that.", x + "? i'll remember.",
                    "you're scared of " + x + "? i'll keep it away from you.", "nothing gets to scare you but me. not even " + x + "."};
            case "fav" -> p.length < 3 ? null : new String[] {p[2] + ". noted.", "your favourite " + x + " is " + p[2] + ". i'll remember.",
                    p[2] + ". i'll remember that forever.", p[2] + ". i'm carving it into every tree."};
            case "doing" -> new String[] {"a " + x + ". i'll come and look at it at night.", "a " + x + "? i'll watch you build it.",
                    "a " + x + ". i'll keep watch while you build.", "i'll watch every block of your " + x + " go down."};
            default -> null;
        };
        return lines == null ? null : lines[Math.min(group, lines.length - 1)];
    }

    /** One of his lines about something he remembers (built-in brain), or null. group: 0 cold .. 3 obsessed. */
    @Nullable
    public static String recall(ServerPlayer player, int group, RandomSource r) {
        List<String> usable = new ArrayList<>();
        for (String f : of(player)) if (!f.startsWith("other|") && !f.startsWith("name|")) usable.add(f);
        if (usable.isEmpty()) return null;
        String[] p = usable.get(r.nextInt(usable.size())).split("\\|");
        String x = p[1];
        String[] lines = switch (p[0]) {
            case "like" -> new String[] {"you like " + x + ". i remember everything you say.", "you said you like " + x + ". i've been thinking about that.",
                    "i saw something today that made me think of " + x + ". and you.", "you love " + x + ". you should love me more than " + x + "."};
            case "dislike" -> new String[] {"you hate " + x + ". good to know.", "you hate " + x + ". i don't think i like it either.",
                    "you hate " + x + ". i'll keep it away from you.", "anything you hate, i hate. " + x + " too."};
            case "pet" -> new String[] {x + " looks at the trees at night. it knows i'm there.", "how is " + x + "?",
                    "say hello to " + x + " for me. it's the only one who notices me.", x + " sleeps by your door. so do i, sometimes."};
            case "fear" -> new String[] {"you're scared of " + x + ". i'm worse.", "you're scared of " + x + "? not of me?",
                    "you're scared of " + x + ". i'd never let it near you.", "nothing gets to be scary to you but me. not even " + x + "."};
            case "fav" -> new String[] {"your favourite " + x + " is " + p[2] + ". i didn't forget.", "your favourite " + x + " is " + p[2] + ". is it still?",
                    "i remember your favourite " + x + ". " + p[2] + ".", "i remember your favourite " + x + ". i remember everything about you."};
            case "doing" -> new String[] {"how's the " + x + " coming along? i've been watching it.", "you're still building that " + x + ".",
                    "i stood by your " + x + " last night. it's getting big.", "your " + x + " is beautiful. i watched every block go down."};
            default -> null;
        };
        return lines == null ? null : lines[Math.min(group, lines.length - 1)];
    }
}
