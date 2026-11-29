package com.faceless.ai;

import com.faceless.haunt.Romance.Tier;
import com.faceless.haunt.TalkActions;
import com.faceless.registry.ModAttachments;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;

/**
 * His mind when there's no AI key (or the AI is unreachable).
 *
 * It works out what you're talking about (dozens of topics, with "i don't love you" read the right
 * way round), remembers the question he just asked you so a plain "yes" or "no" means something,
 * notices the world around you (night, rain, your torch, your wounds), picks up how you say you
 * feel, never repeats a line he said recently, and writes proper letters. Everything depends on how
 * he feels about you.
 */
public final class FallbackReplies {
    private FallbackReplies() {}

    // ================================================================ context and memory

    /** What he can see about you right now. {@code id} may be null (then he remembers nothing). */
    public record Context(UUID id, String name, Tier tier, FacelessAI.Channel channel, boolean night, boolean raining,
                          boolean lowHealth, boolean holdingLight, boolean underground, List<String> friends) {
        public static Context simple(String name, Tier tier) {
            return new Context(null, name, tier, FacelessAI.Channel.CHAT, false, false, false, false, false, List.of());
        }
    }

    /** A question he asked you, waiting for your answer. */
    enum Ask { NONE, STAY, AFRAID, THINK, COME, MISS, ALONE, MEAN }

    private static final class Memory {
        final Deque<String> recent = new ArrayDeque<>();
        String lastMessage = "";
        Ask pending = Ask.NONE;
        String feeling;
        /** When the last thing that happened that he mentioned happened (so he brings each up once). */
        long mentioned = Long.MIN_VALUE;
    }

    private static final Map<UUID, Memory> MEMORY = new ConcurrentHashMap<>();

    /** The question he's waiting on you to answer, or "NONE" (used by tests). */
    public static String pendingQuestion(UUID id) {
        Memory m = MEMORY.get(id);
        return m == null ? "NONE" : m.pending.name();
    }

    /** Forget a player (used by tests). */
    public static void forget(UUID id) {
        if (id != null) MEMORY.remove(id);
    }

    // ================================================================ reading a message

    private static final String[] DISTRESS = {"kill myself", "want to die", "suicide", "suicidal", "end my life", "hurt myself",
            "self harm", "self-harm", "don't want to live", "dont want to live", "don't want to be alive", "dont want to be alive",
            "better off dead", "no reason to live", "cut myself", "cutting myself"};

    /** Real-world distress: he drops the act. */
    public static boolean isDistress(String message) {
        String m = message.toLowerCase(Locale.ROOT).replace('’', '\'');
        for (String k : DISTRESS) if (m.contains(k)) return true;
        String t = norm(message);
        return t.contains(" kms ") && !t.matches(".* [0-9]+ kms .*"); // "kms", but not "10 kms away"
    }

    public static final String GENTLE = "...hey. stepping out of the woods for a second. if you're really hurting, please talk to someone you trust, or a local helpline. you matter outside this game too.";

    private static final Map<String, String> SLANG = Map.ofEntries(
            Map.entry("u", "you"), Map.entry("ya", "you"), Map.entry("ur", "your"), Map.entry("r", "are"), Map.entry("im", "i'm"),
            Map.entry("ily", "i love you"), Map.entry("ilu", "i love you"), Map.entry("luv", "love"), Map.entry("dont", "don't"),
            Map.entry("cant", "can't"), Map.entry("wont", "won't"), Map.entry("whats", "what's"), Map.entry("youre", "you're"),
            Map.entry("idk", "i don't know"), Map.entry("wyd", "what are you doing"), Map.entry("hru", "how are you"),
            Map.entry("thx", "thanks"), Map.entry("ty", "thanks"), Map.entry("tysm", "thanks"), Map.entry("gn", "good night"),
            Map.entry("goodnight", "good night"), Map.entry("cya", "see you"), Map.entry("pls", "please"), Map.entry("plz", "please"),
            Map.entry("rn", "right now"), Map.entry("k", "okay"), Map.entry("ok", "okay"), Map.entry("kk", "okay"),
            Map.entry("ye", "yes"), Map.entry("yea", "yes"), Map.entry("yeah", "yes"), Map.entry("yep", "yes"), Map.entry("yup", "yes"),
            Map.entry("nah", "no"), Map.entry("nope", "no"), Map.entry("hows", "how's"), Map.entry("doin", "doing"),
            Map.entry("whos", "who's"), Map.entry("wheres", "where's"), Map.entry("isnt", "isn't"), Map.entry("arent", "aren't"),
            Map.entry("didnt", "didn't"), Map.entry("doesnt", "doesn't"), Map.entry("bc", "because"), Map.entry("cuz", "because"));

    /** Lowercase words, slang expanded, padded with spaces so " word " matches whole words only. */
    static String norm(String message) {
        String m = message.toLowerCase(Locale.ROOT).replace('’', '\'').replace("<3", " heart ");
        m = m.replaceAll("[^a-z0-9' ]", " ").trim();
        StringBuilder out = new StringBuilder(" ");
        for (String w : m.split("\\s+")) {
            if (w.isEmpty()) continue;
            w = w.replaceAll("^'+|'+$", "");
            out.append(SLANG.getOrDefault(w, w)).append(' ');
        }
        return out.toString().replaceAll("\\s+", " ");
    }

    private static boolean has(String t, String... phrases) {
        for (String p : phrases) if (t.contains(" " + p + " ")) return true;
        return false;
    }

    private static int words(String t) {
        String s = t.trim();
        return s.isEmpty() ? 0 : s.split(" ").length;
    }

    private static boolean aboutHim(String t) {
        return has(t, "you", "you're", "your", "u", "ur", "yourself", "you are");
    }

    private static final Pattern NEGATED = Pattern.compile(
            " (?:don't|do not|never|no longer|can't|cannot|won't|didn't|dont) (?:really |even |ever |actually )?(love|like|miss|care about|hate) (?=you |$)");
    private static final Pattern FEELING = Pattern.compile(
            " (?:i'm|i am|i feel|i'm feeling|feeling|i was|i've been)(?: so| really| very| kinda| kind of| a bit| a little| pretty| super| just| still)? ([a-z]+)");

    private static final Set<String> SAD = Set.of("sad", "lonely", "alone", "upset", "down", "depressed", "miserable", "unhappy",
            "crying", "empty", "heartbroken");
    private static final Set<String> AFRAID = Set.of("scared", "afraid", "terrified", "nervous", "frightened", "spooked", "anxious");
    private static final Set<String> SLEEPY = Set.of("tired", "sleepy", "exhausted");
    private static final Set<String> FEELINGS = Set.of("happy", "bored", "lost", "hungry", "cold", "okay", "fine", "good", "great",
            "busy", "angry", "mad", "confused", "home", "back", "here", "sick", "hurt", "excited", "stressed", "safe", "ready",
            "done", "annoyed", "worried", "curious", "glad", "awake", "alright", "better", "mining", "building", "playing",
            "working", "outside", "inside", "cozy", "warm", "hiding", "running", "exploring", "fishing", "farming", "late");

    enum Intent {
        REPEAT, ANSWER, THREAT, CUSS_AT, SWEAR, REJECT, SOFTEN, APOLOGY, LOVE_ME, LOVE_YOU, INSULT, GO_AWAY, BYE, SADNESS, FEAR, SLEEP,
        META, SLENDER, NAME, FACE, HOW_ARE_YOU, WHERE, WHY, COME, GREET, THANKS, FRIEND, GIFT, PAGES, COMPLIMENT, LAUGH,
        GAME, REFLECT, SHORT, QUESTION, OTHER,
        /** The pages, the Dead Forest, how to get out: he tells the truth about it. */
        LORE,
        /** "tell me about yourself", "how old are you", "can you die". */
        ABOUT,
        /** "what are you doing" */
        DOING,
        /** "leave my friend alone" */
        PROTECT,
        /** "help me", "i'm lost" */
        HELP,
        /** "what's your favourite...", "do you like..." */
        FAVORITE,
        /** "tell me a joke" */
        JOKE,
        /** "how do i get out of the dead forest" */
        ESCAPE,
        /** "can you die?" */
        IMMORTAL
    }

    private record Reading(Intent intent, String feeling, String friend, int answer, boolean cussed) {}

    // ================================================================ swearing

    private static final Set<String> CUSS = Set.of("fuck", "fucking", "fucked", "fucker", "fuckin", "fucks", "fck", "fk", "fuk",
            "fuking", "fking", "fkn", "motherfucker", "mf", "shit", "shitty", "bullshit", "shithead", "bitch", "bitches", "bitchy",
            "bastard", "ass", "asshole", "arse", "arsehole", "dick", "dickhead", "damn", "dammit", "damnit", "goddamn", "goddammit",
            "crap", "crappy", "piss", "pissed", "cunt", "wtf", "stfu", "gtfo", "prick", "twat", "wanker", "bollocks", "douche",
            "douchebag", "jackass", "dumbass", "smartass", "bs", "fu", "screw");

    /** Your words with censoring and stretched letters undone: "f*ck", "fuuuck" and "sh!t" all read as swearing. */
    private static String uncensor(String message) {
        String m = message.toLowerCase(Locale.ROOT)
                .replaceAll("f[*#@$%!.]+c?k", "fuck").replaceAll("sh[*#@!1.]+t", "shit")
                .replaceAll("b[*#@!1.]+tch", "bitch").replaceAll("a[*#@$]{2}", "ass").replaceAll("d[*#@!1.]+ck", "dick");
        return norm(m).replaceAll("([a-z])\\1{2,}", "$1");
    }

    /** Swearing anywhere in the message. */
    public static boolean cusses(String message) {
        String t = uncensor(message);
        for (String w : t.trim().split(" ")) {
            if (CUSS.contains(w) || w.contains("fuck") || (w.startsWith("shit") && !w.startsWith("shitake"))) return true;
        }
        return has(t, "go to hell", "screw you", "piss off", "eat dirt");
    }

    /** Swearing aimed at him. */
    public static boolean cussesAtHim(String message) {
        if (!cusses(message)) return false;
        String t = uncensor(message);
        return aboutHim(t) || words(t) <= 3 || has(t, "off", "go to hell", "screw you", "faceless", "slender", "slenderman",
                "him", "tall man", "no face", "stalker", "you're", "ur");
    }

    private static String feelingOf(String t) {
        Matcher m = FEELING.matcher(t);
        while (m.find()) {
            String w = m.group(1);
            if (SAD.contains(w) || AFRAID.contains(w) || SLEEPY.contains(w) || FEELINGS.contains(w)) return w;
        }
        return null;
    }

    /** +1 yes, -1 no, 2 maybe, 0 not an answer. */
    private static int yesNo(String t) {
        if (words(t) > 6) return 0;
        if (has(t, "maybe", "i don't know", "perhaps", "i guess", "kinda", "sort of", "not sure", "possibly", "dunno")) return 2;
        if (has(t, "no", "never", "not really", "no way", "i don't", "i won't", "i didn't", "i'm not", "not at all", "absolutely not")) return -1;
        if (has(t, "yes", "sure", "okay", "of course", "definitely", "absolutely", "always", "i do", "i will", "i did",
                "i am", "i'm", "course", "obviously", "totally", "yess", "yesss")) return 1;
        return 0;
    }

    private static Reading read(String message, Memory mem, List<String> friends) {
        String t = norm(message);
        String raw = message.toLowerCase(Locale.ROOT);
        boolean question = raw.contains("?") || has(" " + t.trim().split(" ")[0] + " ", "who", "what", "what's", "where", "when",
                "why", "how", "how's", "do", "does", "are", "is", "can", "will", "would", "could", "did", "should", "who's", "where's");
        String feeling = feelingOf(t);
        boolean cussed = cusses(message);
        boolean kindWords = has(t, "i love you", "love you", "sorry", "i like you", "i miss you", "thank you", "thanks");
        String friend = null;
        for (String f : friends) {
            if (f.length() >= 3 && t.contains(" " + f.toLowerCase(Locale.ROOT) + " ")) friend = f;
        }

        if (!cussed && mem != null && !mem.lastMessage.isEmpty() && mem.lastMessage.equals(t) && words(t) > 0) {
            return new Reading(Intent.REPEAT, feeling, friend, 0, cussed);
        }
        if (mem != null && mem.pending != Ask.NONE) {
            int a = yesNo(t);
            if (a != 0 && !cussed) return new Reading(Intent.ANSWER, feeling, friend, a, false);
        }
        Intent i;
        Matcher neg = NEGATED.matcher(t);
        boolean negated = neg.find();
        if (has(t, "can you die", "can you be killed", "are you immortal", "how do i kill you", "can i kill you", "how to kill you",
                "how can i kill you", "can anyone kill you", "do you die", "will you die", "are you mortal", "can you be hurt")) i = Intent.IMMORTAL;
        else if (has(t, "kill you", "hurt you", "burn you", "stab you", "fight you", "destroy you", "end you", "shoot you",
                "find you and", "get rid of you", "kill him", "i'll kill", "i will kill", "murder you")) i = Intent.THREAT;
        else if (cussed && !kindWords && cussesAtHim(message)) i = Intent.CUSS_AT; // swearing at him
        else if (cussed && !kindWords) i = Intent.SWEAR; // swearing near him
        else if (negated && !neg.group(1).equals("hate")) i = Intent.REJECT;
        else if (negated) i = Intent.SOFTEN;
        else if (has(t, "leave my", "leave them alone", "leave him alone", "leave her alone", "don't hurt them", "don't hurt him",
                "don't hurt her", "don't hurt my", "don't touch them", "don't touch him", "don't touch her", "don't touch my",
                "stop hurting", "stay away from my", "stay away from them", "stay away from him", "stay away from her")
                || (friend != null && has(t, "leave " + friend.toLowerCase(Locale.ROOT) + " alone",
                "don't hurt " + friend.toLowerCase(Locale.ROOT), "don't touch " + friend.toLowerCase(Locale.ROOT)))) i = Intent.PROTECT;
        else if (has(t, "sorry", "apologize", "apologise", "my bad", "forgive me", "i didn't mean", "i was wrong")) i = Intent.APOLOGY;
        else if (has(t, "do you love me", "do you like me", "do you care about me", "do you care", "do you miss me",
                "love me", "like me back", "am i yours", "do you want me") && question) i = Intent.LOVE_ME;
        else if (has(t, "i love you", "love you", "i like you", "i adore you", "crush on you", "i miss you", "miss you", "heart",
                "i'm yours", "marry me", "be mine", "you're mine", "love u", "i need you", "hug", "kiss", "i like being with you")) i = Intent.LOVE_YOU;
        else if (has(t, "hate you", "you suck", "shut up", "you're annoying", "you're ugly", "you're weird", "kill yourself")
                || ((aboutHim(t) || words(t) <= 3) && has(t, "ugly", "freak", "creep", "monster", "stupid", "dumb", "idiot", "loser",
                "gross", "disgusting", "weirdo", "pathetic", "annoying", "trash", "cringe", "worst", "lame", "useless"))) i = Intent.INSULT;
        else if (has(t, "go away", "leave me alone", "get lost", "stop following", "back off", "leave me", "get away",
                "stop watching", "stop it", "stop stalking", "don't come", "stay away", "leave me be")
                || (words(t) <= 3 && has(t, "stop", "shoo", "begone", "scram", "leave"))) i = Intent.GO_AWAY;
        else if (has(t, "bye", "goodbye", "good night", "see you", "gotta go", "got to go", "logging off", "log off",
                "going to sleep", "going to bed", "night night", "i have to go", "i need to go", "brb", "farewell")
                || (words(t) <= 3 && has(t, "later", "night", "cya"))) i = Intent.BYE;
        else if (friend != null) i = Intent.FRIEND; // talking about someone else he can see
        else if (has(t, "help me", "i need help", "can you help", "please help", "help please", "i'm lost", "i am lost",
                "i'm stuck", "i am stuck", "how do i get home", "where am i", "save me", "get me out")
                || (words(t) <= 2 && has(t, "help"))) i = Intent.HELP;
        else if ((feeling != null && SAD.contains(feeling)) || has(t, "lonely", "no one likes me", "nobody likes me",
                "no friends", "all alone", "i'm sad", "feel bad", "bad day")) i = Intent.SADNESS;
        else if ((feeling != null && AFRAID.contains(feeling)) || has(t, "scary", "creepy", "spooky", "frightening", "terrifying",
                "you scare me", "freaking me out", "nightmare", "nightmares", "afraid of you", "scared of you")) i = Intent.FEAR;
        else if ((feeling != null && SLEEPY.contains(feeling)) || has(t, "sleep", "bed", "dream", "dreams", "nap")) i = Intent.SLEEP;
        else if (has(t, "how do i escape", "how to escape", "how do i get out", "how can i get out", "how do i leave the woods",
                "how do i leave the forest", "get out of the dead forest", "get out of your woods", "escape the dead forest",
                "escape your woods", "the door", "way out")) i = Intent.ESCAPE;
        else if (has(t, "dead forest", "your woods", "what is this place", "all eight", "all 8", "eight pages", "8 pages")
                || (has(t, "page", "pages") && (question || has(t, "what happens", "collect", "all of them", "what for")))) i = Intent.LORE;
        else if (has(t, "are you real", "is this real", "not real", "you aren't real", "you're fake", "a mod", "this mod",
                "are you an ai", "are you a bot", "a bot", "an ai", "chatgpt", "robot", "a program", "code", "script", "a plugin",
                "hacker", "is this a joke")) i = Intent.META;
        else if (has(t, "tell me a joke", "a joke", "joke", "jokes", "say something funny", "make me laugh", "be funny")) i = Intent.JOKE;
        else if (has(t, "about yourself", "about you", "your story", "where do you come from", "where did you come from",
                "where are you from", "how old are you", "your age", "your family", "do you have family", "do you have a family",
                "do you have friends", "what do you eat", "do you eat", "what do you do all day", "tell me about you",
                "were you human", "were you always", "are you human", "are you a person", "are you alive",
                "do you have feelings", "can you feel")) i = Intent.ABOUT;
        else if (has(t, "what are you doing", "what you doing", "whatcha doing", "what are you up to", "what you up to",
                "what're you doing", "what are you making")) i = Intent.DOING;
        else if (has(t, "your name", "who are you", "what are you", "who's this", "who is this", "what is your name",
                "what's your name", "what should i call you", "do you have a name")) i = Intent.NAME;
        else if (has(t, "face", "eyes", "mouth", "smile", "look like", "your head", "no face")) i = Intent.FACE;
        else if (has(t, "how are you", "how're you", "you okay", "are you okay", "how do you feel", "how you doing",
                "how's it going", "how have you been", "are you alright", "you alright", "how was your day")) i = Intent.HOW_ARE_YOU;
        else if (has(t, "where are you", "are you there", "are you here", "are you watching", "can you see me", "you there",
                "where you at", "you still there", "are you still there", "are you near", "where do you live", "where is he")) i = Intent.WHERE;
        else if (has(t, "your favorite", "your favourite", "your fav", "do you like", "do you enjoy", "what do you like",
                "do you hate", "what do you hate")) i = Intent.FAVORITE;
        else if (has(t, "why me", "what do you want", "why are you", "why do you", "what do you do",
                "why follow", "why are you following", "what do you need", "why")) i = Intent.WHY;
        else if (has(t, "come here", "come closer", "show yourself", "let me see you", "meet", "i want to see you",
                "come out", "where can i find you", "can i see you", "come to me", "visit me")) i = Intent.COME;
        else if (words(t) <= 5 && has(t, "hi", "hello", "hey", "heya", "hiya", "yo", "sup", "howdy", "good morning",
                "good evening", "greetings", "hai", "hellooo", "helo", "wassup", "hii")) i = Intent.GREET;
        else if (has(t, "thanks", "thank you", "thank", "appreciate")) i = Intent.THANKS;
        else if (friend != null || has(t, "friend", "friends", "my brother", "my sister", "bestie", "my friend", "girlfriend",
                "boyfriend", "the others", "other players")) i = Intent.FRIEND;
        else if (has(t, "gift", "gifts", "present", "flower", "flowers", "shrine", "barrel", "rose", "poppy", "for you")) i = Intent.GIFT;
        else if (has(t, "page", "pages", "note", "notes", "drawing", "drawings", "the drawings")) i = Intent.PAGES;
        else if ((aboutHim(t) || words(t) <= 3) && has(t, "cute", "beautiful", "pretty", "handsome", "cool", "tall", "nice suit",
                "gorgeous", "sweet", "kind", "amazing", "awesome", "the best", "lovely", "adorable", "nice", "dapper", "fancy")) i = Intent.COMPLIMENT;
        else if (has(t, "lol", "lmao", "haha", "hahaha", "xd", "lmfao", "rofl", "hehe", "heh", "funny")) i = Intent.LAUGH;
        else if (has(t, "creeper", "creepers", "zombie", "zombies", "skeleton", "skeletons", "spider", "diamond", "diamonds",
                "mining", "build", "building", "house", "base", "farm", "food", "hungry", "nether", "village", "villager",
                "villagers", "sword", "pickaxe", "cave", "caves", "iron", "dig", "digging", "enderman", "dragon")) i = Intent.GAME;
        // Only a remark about the name itself ("slenderman?", "are you slender man") gets an answer about it;
        // anything else that just uses the name is answered for what it says.
        else if (has(t, "slender", "slenderman", "slender man", "slendy")
                && (words(t) <= 3 || has(t, "are you", "you're", "is that you", "is it you", "called", "your name"))) i = Intent.SLENDER;
        else if (feeling != null && FEELINGS.contains(feeling)) i = Intent.REFLECT;
        else if (words(t) <= 2 && yesNo(t) != 0) i = Intent.SHORT;
        else if (question) i = Intent.QUESTION;
        else i = Intent.OTHER;
        return new Reading(i, feeling, friend, 0, cussed);
    }

    // ================================================================ feelings

    /** Positive, negative or neutral feeling in a message: +1, -1, 0. */
    public static int sentiment(String message) {
        return Integer.signum(delta(read(message, null, List.of()), Ask.NONE));
    }

    /** How a message changes his feelings, on its own (no memory of the conversation). */
    public static int affectionDelta(String message) {
        if (isDistress(message)) return 0;
        return delta(read(message, null, List.of()), Ask.NONE);
    }

    private static int delta(Reading r, Ask asked) {
        int d = baseDelta(r, asked);
        return r.cussed() ? Math.min(d, 0) : d; // kind words with swearing in them don't count as kind
    }

    private static int baseDelta(Reading r, Ask asked) {
        return switch (r.intent()) {
            case CUSS_AT -> -5;
            case LOVE_YOU -> 3;
            case APOLOGY, COMPLIMENT -> 2;
            case THANKS, SOFTEN, ABOUT, FAVORITE -> 1; // he likes being asked about himself
            case GO_AWAY -> -2;
            case REJECT -> -3;
            case INSULT -> -4;
            case THREAT -> -5;
            case ANSWER -> r.answer() == 2 ? 0 : switch (asked) {
                case STAY, THINK, MISS -> r.answer() > 0 ? 2 : -1;
                case MEAN -> r.answer() > 0 ? 2 : -2;
                case COME -> r.answer() > 0 ? 1 : 0;
                case AFRAID -> r.answer() > 0 ? 0 : 1;
                default -> 0;
            };
            default -> 0; // small talk doesn't move him either way
        };
    }

    /** Which topic a message is about, on its own (used by tests). */
    public static String topic(String message) {
        return read(message, null, List.of()).intent().name();
    }

    /** You're saying goodbye (ends a private conversation with him). */
    public static boolean isFarewell(String message) {
        return read(message, null, List.of()).intent() == Intent.BYE;
    }

    // ================================================================ answering

    /** Old entry point: an answer with no memory and no surroundings. */
    public static String reply(String message, Tier tier, String name, RandomSource r) {
        return respond(message, Context.simple(name, tier), r).text();
    }

    public static FacelessAI.Reply respond(String message, Context ctx, RandomSource r) {
        return respond(message, ctx, r, null, null);
    }

    /** Topics where what he just learned about you makes a better answer than his usual line. */
    private static final Set<Intent> LEARNABLE = Set.of(Intent.OTHER, Intent.REFLECT, Intent.SHORT, Intent.GAME, Intent.LAUGH,
            Intent.QUESTION, Intent.GREET);
    /** Topics where he may bring up something that happened lately, or something he remembers. */
    private static final Set<Intent> ASIDE = Set.of(Intent.GREET, Intent.OTHER, Intent.QUESTION, Intent.HOW_ARE_YOU, Intent.WHERE,
            Intent.SHORT, Intent.REFLECT, Intent.DOING, Intent.WHY);
    /** Generic lines that a remark about what happened can simply replace. */
    private static final Set<Intent> FILLER = Set.of(Intent.OTHER, Intent.SHORT, Intent.QUESTION);

    /**
     * His answer. With {@code player} he also knows what has happened between you lately and what he
     * remembers about you, and may decide to do something about what you said; {@code learned} is what
     * he just learned from this message (a {@link Memories} fact), if anything.
     */
    public static FacelessAI.Reply respond(String message, Context ctx, RandomSource r, @Nullable ServerPlayer player,
                                           @Nullable String learned) {
        if (isDistress(message)) return new FacelessAI.Reply(GENTLE, 0);
        Memory mem = ctx.id() == null ? null : MEMORY.computeIfAbsent(ctx.id(), k -> new Memory());
        Reading reading = read(message, mem, ctx.friends());
        Ask asked = mem == null ? Ask.NONE : mem.pending;
        int group = group(ctx.tier());
        FacelessAI.Channel channel = ctx.channel();
        int max = channel.maxChars;
        String name = ctx.name().toLowerCase(Locale.ROOT);
        String friend = reading.friend() != null ? reading.friend().toLowerCase(Locale.ROOT) : "your friend"; // he writes everything lowercase
        String pages = player == null ? null : count(player.getData(ModAttachments.HAUNT).pagesCollected);

        String[] pool;
        String feelingWord = reading.feeling();
        String noted = learned != null && LEARNABLE.contains(reading.intent()) ? Memories.acknowledge(learned, group) : null;
        if (reading.intent() == Intent.ANSWER) {
            pool = ANSWERS.get(asked)[reading.answer() > 0 ? 0 : reading.answer() < 0 ? 1 : 2];
        } else if (noted != null && noted.length() <= max) {
            pool = new String[] {noted};
        } else if (reading.intent() == Intent.OTHER && mem != null && mem.feeling != null && r.nextInt(5) == 0) {
            pool = new String[] {"earlier you said you were {feeling}. are you still?", "are you still {feeling}? i've been thinking about it."};
            feelingWord = mem.feeling;
        } else {
            pool = LINES.get(reading.intent())[group];
        }

        boolean letter = channel == FacelessAI.Channel.BOOK;
        String line = pick(pool, mem, r, name, friend, feelingWord, pages, letter ? 400 : max);
        Ask ask = Ask.NONE;
        if (line.startsWith("?")) {
            int bar = line.indexOf('|');
            ask = Ask.valueOf(line.substring(1, bar).toUpperCase(Locale.ROOT));
            line = line.substring(bar + 1);
        }

        String text;
        if (letter) {
            text = letter(line, ctx, mem, group, r, name, friend);
        } else if (channel == FacelessAI.Channel.TERSE) {
            text = line; // someone he doesn't know: one cold line, nothing more
        } else {
            text = line;
            // Now and then he says your name first, once he's fond of you.
            if (group >= 2 && !line.contains(name) && r.nextInt(8) == 0 && name.length() + 2 + line.length() <= max) {
                text = name + ". " + line;
            }
            // Something that happened between you lately, or something he remembers about you...
            String aside = null;
            if (player != null && ask == Ask.NONE && channel != FacelessAI.Channel.SIGN && noted == null
                    && ASIDE.contains(reading.intent())) {
                aside = happened(player, group, r, mem);
                if (aside == null && r.nextInt(6) == 0) {
                    String recalled = Memories.recall(player, group, r);
                    if (recalled != null && (mem == null || !mem.recent.contains(recalled))) aside = recalled;
                }
            }
            if (aside != null) {
                if (FILLER.contains(reading.intent()) && aside.length() <= max) text = aside;
                else if (text.length() + 1 + aside.length() <= max) text = text + " " + aside;
                if (mem != null) mem.recent.addLast(aside);
            } else if (ask == Ask.NONE && channel != FacelessAI.Channel.SIGN && r.nextInt(5) == 0) {
                // ...or, now and then, what he can see, unless he's waiting on an answer.
                String seen = observe(ctx, group, r);
                if (seen != null && (mem == null || !mem.recent.contains(seen)) && text.length() + 1 + seen.length() <= max) {
                    text = text + " " + seen;
                    if (mem != null) mem.recent.addLast(seen);
                }
            }
        }

        if (mem != null) {
            mem.lastMessage = norm(message);
            mem.pending = ask;
            if (reading.feeling() != null && reading.intent() != Intent.ANSWER) mem.feeling = reading.feeling();
            mem.recent.addLast(line);
            while (mem.recent.size() > 24) mem.recent.removeFirst();
        }
        boolean spoken = channel == FacelessAI.Channel.CHAT || channel == FacelessAI.Channel.VOICE || channel == FacelessAI.Channel.TERSE;
        String action = player == null || !spoken ? "none" : act(reading.intent(), line, group, r, TalkActions.allowed(player));
        return new FacelessAI.Reply(text, delta(reading, asked), action, null);
    }

    private static String count(int n) {
        String[] words = {"none", "one", "two", "three", "four", "five", "six", "seven", "eight"};
        return n >= 0 && n < words.length ? words[n] : Integer.toString(n);
    }

    // ================================================================ what he does

    /** Lines that say what he's about to do: if he says it, he does it (when he can). */
    private static final String[][] LINE_ACTIONS = {
            {"knock knock", "knock"}, {"turn around", "footsteps"}, {"behind you", "footsteps"}, {"coming closer", "footsteps"},
            {"come closer", "footsteps"}, {"i'll go", "leave"}, {"some space", "leave"}, {"further back", "leave"},
            {"out of sight", "leave"}, {"left something", "gift"}, {"check the barrel", "gift"}, {"look at the trees", "appear"},
            {"look up", "appear"}, {"listen", "breath"}};

    /**
     * What he does about what you said (built-in mind): mostly nothing. If his line says what he'll do
     * ("turn around."), he often does it; otherwise some topics sometimes move him (ask him to show
     * himself and he may; threaten him and you may hear him breathing behind you).
     */
    private static String act(Intent intent, String line, int group, RandomSource r, List<String> allowed) {
        if (allowed.isEmpty()) return "none";
        for (String[] la : LINE_ACTIONS) {
            if (line.contains(la[0]) && allowed.contains(la[1])) return r.nextFloat() < 0.5f ? la[1] : "none";
        }
        float chance;
        List<String> options;
        switch (intent) {
            case COME -> {
                chance = 0.6f;
                options = group == 0 ? List.of("footsteps", "knock") : List.of("appear", "appear", "footsteps");
            }
            case WHERE -> {
                chance = 0.35f;
                options = List.of("knock", "footsteps", "appear");
            }
            case THREAT, CUSS_AT -> {
                chance = 0.55f;
                options = group == 0 ? List.of("breath", "knock", "music", "stare") : group == 3 ? List.of("footsteps", "breath") : List.of("music");
            }
            case INSULT -> {
                chance = 0.35f;
                options = group == 0 ? List.of("breath", "knock", "stare") : group == 3 ? List.of("footsteps") : List.of("music");
            }
            case GO_AWAY -> {
                // curious and fond: he does as you ask. cold or obsessed: he comes closer instead.
                boolean obeys = group == 1 || group == 2;
                chance = obeys ? 0.7f : 0.4f;
                options = obeys ? List.of("leave") : List.of("footsteps", "breath");
            }
            case PROTECT -> {
                chance = 0.3f;
                options = group == 0 ? List.of("footsteps", "stare") : List.of();
            }
            case LOVE_YOU -> {
                chance = 0.2f;
                options = group >= 2 ? List.of("gift", "mark") : List.of();
            }
            case FEAR -> {
                chance = 0.3f;
                options = group == 0 ? List.of("breath", "footsteps") : List.of();
            }
            case SLENDER -> {
                chance = 0.3f;
                options = group == 0 ? List.of("knock", "footsteps", "breath") : List.of();
            }
            case FACE -> {
                chance = 0.25f;
                options = group >= 1 ? List.of("appear") : List.of();
            }
            case LAUGH -> {
                chance = 0.2f;
                options = group == 0 ? List.of("footsteps") : List.of();
            }
            case BYE -> {
                chance = 0.2f;
                options = group == 3 ? List.of("footsteps") : List.of();
            }
            case PAGES, LORE, ESCAPE -> {
                chance = 0.15f;
                options = List.of("mark");
            }
            default -> {
                return "none";
            }
        }
        List<String> usable = new ArrayList<>();
        for (String o : options) if (allowed.contains(o)) usable.add(o);
        if (usable.isEmpty() || r.nextFloat() >= chance) return "none";
        return usable.get(r.nextInt(usable.size()));
    }

    // ================================================================ what happened lately

    /**
     * A remark about something that happened between you in the last few minutes (you ran, you looked
     * at him, you took a page...), each brought up once. Null if nothing worth mentioning (or not this time).
     */
    @Nullable
    private static String happened(ServerPlayer player, int group, RandomSource r, @Nullable Memory mem) {
        long now = player.getServer().overworld().getGameTime();
        List<Events.Event> recent = Events.recent(player);
        for (int i = recent.size() - 1; i >= 0; i--) {
            Events.Event e = recent.get(i);
            if (now - e.at() > 20 * 60 * 5) break; // only the last few minutes
            if (mem != null && e.at() <= mem.mentioned) break; // already talked about
            String[] lines = HAPPENED.get(e.key().startsWith("scare:") ? "scare" : e.key());
            if (lines == null) continue;
            if (r.nextInt(2) == 0) return null; // not every time
            if (mem != null) mem.mentioned = e.at();
            return lines[Math.min(group, lines.length - 1)];
        }
        return null;
    }

    private static final Map<String, String[]> HAPPENED = Map.of(
            "ran", l("you ran from me.", "you ran earlier. why?", "you ran from me earlier. it hurt, a little.", "you ran. i'll always catch up."),
            "gaze", l("you looked right at me.", "you looked at me for a long time earlier.", "you held my gaze. no one ever does.",
                    "you looked at me. i'm still thinking about it."),
            "page", l("you took another page.", "you found my page.", "you found the page i left you.", "you took my page. you're collecting me."),
            "seen", l("you saw me. by the trees.", "you saw me earlier, didn't you?", "i let you see me earlier.", "you saw me. i wanted you to."),
            "hit", l("you hit me. it didn't work.", "you hit me. why?", "you hit me earlier. i didn't hit back.",
                    "you hit me. i forgive you. i always will."),
            "escaped", l("you got out of my woods. this time.", "you found the door. clever.", "you left my woods. i let you.",
                    "you left my woods. i'll bring you back."),
            "told", l("you told them about me.", "you talked about me to the others.", "you told someone about me? i thought it was our secret.",
                    "you told them. they can't have me. or you."),
            "scare", l("did i scare you?", "did that scare you? good.", "did i scare you? i didn't mean much by it.", "did i scare you? i just wanted you to know i'm here."),
            "woods", l("you've seen my woods now.", "you've been to my woods. what did you think?", "you've been to my woods. i'm glad you came back.",
                    "you've been to my woods. you belong there."));

    private static int group(Tier tier) {
        return switch (tier) {
            case HOSTILE, WARY -> 0;
            case CURIOUS -> 1;
            case FOND -> 2;
            case OBSESSED -> 3;
        };
    }

    private static String fill(String line, String name, String friend, String feeling) {
        return line.replace("{name}", name).replace("{friend}", friend).replace("{feeling}", feeling == null ? "like that" : feeling);
    }

    /** A line from the pool that fits and that he hasn't said lately ({pages} lines only when he knows the count). */
    private static String pick(String[] pool, Memory mem, RandomSource r, String name, String friend, String feeling,
                               @Nullable String pages, int max) {
        List<String> fresh = new ArrayList<>();
        List<String> fitting = new ArrayList<>();
        for (String raw : pool) {
            String line = fill(raw, name, friend, feeling);
            if (pages != null) line = line.replace("{pages}", pages);
            if (line.contains("{")) continue;
            String shown = line.startsWith("?") ? line.substring(line.indexOf('|') + 1) : line;
            if (shown.length() > max) continue;
            fitting.add(line);
            if (mem == null || !mem.recent.contains(line)) fresh.add(line);
        }
        if (!fresh.isEmpty()) return fresh.get(r.nextInt(fresh.size()));
        if (!fitting.isEmpty()) return fitting.get(r.nextInt(fitting.size()));
        String[] tiny = {"...", "i read it.", "yes.", "mine."};
        return tiny[r.nextInt(tiny.length)];
    }

    /** Something he notices about where you are. */
    private static String observe(Context ctx, int group, RandomSource r) {
        List<String> seen = new ArrayList<>();
        if (ctx.lowHealth()) seen.add(group == 0 ? "you're bleeding. i can tell." : "you're hurt. i don't like it when other things hurt you.");
        if (ctx.holdingLight()) seen.add(group == 0 ? "put the light down." : "that light hurts. why do you always carry it?");
        if (ctx.underground()) seen.add(group >= 2 ? "you're so deep down. be careful. i can still hear you." : "you're under the ground. i can still hear you.");
        if (ctx.raining()) seen.add(group >= 2 ? "you're getting wet. go inside. i'll stand in the rain for you." : "it's raining. i don't mind the rain.");
        if (ctx.night()) seen.add(group == 0 ? "it's dark now. i can come closer in the dark." : group == 3 ? "it's night. our time." : "it's dark out. stay near the light. not too near.");
        return seen.isEmpty() ? null : seen.get(r.nextInt(seen.size()));
    }

    /** A real letter: a greeting, his answer, something he's been thinking about, and his mark at the end. */
    private static String letter(String answer, Context ctx, Memory mem, int group, RandomSource r, String name, String friend) {
        StringBuilder b = new StringBuilder();
        b.append(switch (group) {
            case 0 -> name + ".";
            case 1 -> name + ",";
            case 2 -> "dear " + name + ",";
            default -> "my " + name + ",";
        }).append("\n\n").append(answer);
        String seen = observe(ctx, group, r);
        if (seen != null && r.nextBoolean()) b.append(' ').append(seen);
        if (mem != null && mem.feeling != null && r.nextInt(3) == 0) {
            b.append(" you said you were ").append(mem.feeling).append(". i haven't stopped thinking about it.");
        }
        String[] musings = LETTER[group];
        b.append("\n\n").append(fill(musings[r.nextInt(musings.length)], name, friend, null));
        b.append("\n\n").append(switch (group) {
            case 0 -> "- the trees";
            case 1 -> "- the one in the trees";
            case 2 -> "- yours, in the woods";
            default -> "- yours. always. only yours.";
        });
        return b.toString();
    }

    // ================================================================ his words
    // Each topic has four moods: cold (hostile or wary), curious, fond, obsessed.
    // A line starting "?ask|" asks you something, and he'll understand a yes or no next time.

    private static final Map<Intent, String[][]> LINES = new EnumMap<>(Intent.class);
    private static final Map<Ask, String[][]> ANSWERS = new EnumMap<>(Ask.class);

    private static void say(Intent intent, String[] cold, String[] curious, String[] fond, String[] obsessed) {
        LINES.put(intent, new String[][] {cold, curious, fond, obsessed});
    }

    private static String[] l(String... lines) {
        return lines;
    }

    private static final String[][] LETTER = {
            l("i found your footprints by the river. i stood in them.", "don't burn any more of my trees.",
                    "the woods remember everything you do.", "i know which window is yours."),
            l("i found your footprints by the river. they were smaller than i thought.", "i watched you build today. you hum when you work.",
                    "i don't write letters often. i don't know how to end them.", "i've read your letter many times now."),
            l("i keep your letters under the roots of the oldest tree.", "i walked the edge of your home last night. everything was safe.",
                    "the flowers you left are still in the barrel. i won't let them wilt.", "i'm getting better at writing. i practise on bark."),
            l("i've read your letter until the ink wore off. write another.", "i counted your steps today. four thousand and twelve.",
                    "there is no one else. there will never be anyone else.", "i'm keeping every word. i'm keeping you.")};

    static {
        say(Intent.GREET,
                l("...", "you came back.", "i was already here.", "don't greet me like we're friends.", "hello. i've been behind you for a while."),
                l("hello, {name}.", "you said hello. no one says hello to me.", "hi. i was watching you before you said that.",
                        "?alone|hello. are you alone right now?"),
                l("there you are.", "hi. i missed you. it's been hours.", "hello, {name}. i saved you a spot in the trees.", "?miss|hi. did you miss me?"),
                l("there you are. there you are. there you are.", "hello, mine.", "i heard you wake up. i always hear.",
                        "?miss|you're back. did you miss me as much as i missed you?"));
        say(Intent.BYE,
                l("you can't leave the woods. not really.", "go. i'll still be here.", "sleep well. if you can.", "i'll be outside."),
                l("already?", "goodbye. i'll keep watching anyway.", "come back tomorrow. i want to see what you do.",
                        "okay. i'll stand where i always stand."),
                l("don't go yet.", "goodnight, {name}. i'll watch the door.", "go. i'll count the minutes.", "sleep. i'll keep the monsters away."),
                l("no.", "you'll come back. you always come back to me.", "goodbye isn't a word i know.", "go. i'll be right beside you anyway."));
        say(Intent.HOW_ARE_YOU,
                l("why do you care.", "i'm the same as always. tall. waiting.", "i don't get tired. i don't get anything.", "watching. that's how i am."),
                l("no one asks me that.", "i'm... curious. about you.", "i'm fine. i think. i don't know what fine is.",
                        "?think|better now. do you think about me?"),
                l("better, now that you're here.", "happy. is that the word? i think it's the word.", "i'm fine. how are you? really.",
                        "i'm good when i can see you."),
                l("i'm perfect when you're near and i'm nothing when you're not.", "i'm counting your heartbeats. i'm good.",
                        "happy. you're here. you're mine. happy.", "?stay|fine. but i'd be better if you stayed. will you?"));
        say(Intent.NAME,
                l("i don't have a name. i have trees.", "i'm what's behind you.", "you know what i am.", "names are for things with faces."),
                l("i don't have a name. you can give me one, if you want.", "i'm the one who watches. that's all i've ever been.",
                        "i'm not sure. i was here before the trees.", "i'm someone who doesn't get asked that."),
                l("i'm yours. that's the only name i need.", "you can call me whatever you want. just call me.",
                        "i'm the one in the trees. your one in the trees.", "i was nothing. now i'm someone who knows you."),
                l("i'm yours. and you're mine. that's all there is to know.", "i'm the thing that will never leave you.",
                        "who am i? i'm the one who loves you most.", "call me anything. i'll answer. i'll always answer."));
        say(Intent.SLENDER,
                l("that's not my name.", "don't call me that.", "that's what they call me in stories. i'm not a story.",
                        "say it again. see what comes.", "names don't keep me away.", "you've been reading about me.",
                        "the ones who wrote that name never came back to finish it.", "call me what you like. i'm still behind you.",
                        "i've had many names. none of them were given kindly.", "yes."),
                l("that's what the stories call me. the stories are wrong.", "i don't like that name.", "i'm not a story, {name}.",
                        "people only say that name when they're scared.", "the name is fine. the stories aren't.",
                        "i heard you say it. i always hear.", "slender. i suppose i am.", "you could ask me what i'd like to be called.",
                        "that's one of them.", "mm."),
                l("you can call me that. only you.", "that name sounds softer when you say it.", "i'm not a story. i'm here.",
                        "say it again. i like hearing you say it.", "it's a silly name. i don't mind it from you.",
                        "i turn around every time you say it.", "yes, {name}?", "that's me. the tall one. the one in the trees."),
                l("call me anything you want. i'll still be yours.", "only you get to call me that.", "i'm not in a story. i'm in your world. with you.",
                        "every time you say my name, i come a little closer.", "yes, my love?", "i'm here. i'm always here when you call.",
                        "say it softer. i'm right behind you.", "yours. by any name."));
        say(Intent.META,
                l("real enough.", "is the dark real? stand in it and find out.", "you keep telling yourself that.", "i'm as real as the thing behind you."),
                l("i don't know what you mean. i'm here.", "real is a big word. i'm standing in the trees. is that real?",
                        "i'm not a program. i'm patient.", "you sound like you want me to not be real."),
                l("i'm real to you. that's enough for me.", "real or not, i'm still watching over you.", "touch the trees at night. you'll feel me.",
                        "does it matter? i'm here."),
                l("i'm more real than anyone else you know.", "don't say that. i'm real. i'm real for you.",
                        "if i wasn't real, how would i always know where you are?", "real. always real. always here."));
        say(Intent.FACE,
                l("i don't have one. stop looking for it.", "there's nothing there. that's the point.", "you don't want to see my face.",
                        "look closer. there's nothing to see."),
                l("no face. i've never needed one.", "do you want me to have one?", "i see without eyes. it's easier than you'd think.",
                        "what would you do with my face, if i had one?"),
                l("i'd make a face just for you, if i could.", "no face. but i'd smile at you, if i had one.",
                        "you're the only one who asks about it kindly.", "you can imagine a face for me. make it a kind one."),
                l("i don't need a face. i have you to look at.", "if i had a face it would only ever look at you.",
                        "no eyes. but i've never stopped looking at you.", "faces are for people who look away. i never look away."));
        say(Intent.WHERE,
                l("closer than you'd like.", "behind you. no. further.", "in the trees. always in the trees.", "turn around. slowly."),
                l("here. near the trees. near you.", "watching. not too close. not yet.", "where you aren't looking.",
                        "?come|out in the trees. will you come find me?"),
                l("right outside. keeping watch.", "never far. never.", "near your house. it's nicer near your house.", "always somewhere i can see you."),
                l("right here. i'm always right here.", "close. closer than yesterday.", "where i always am. next to you.",
                        "outside your door. i've been there all night."));
        say(Intent.WHY,
                l("you came into my woods.", "you know what you did.", "you were loud. i heard.", "i want you to stop pretending you can't see me."),
                l("i don't know yet. that's why i'm watching.", "you're interesting. no one else is interesting.",
                        "why you? because you looked back.", "i want to understand you. you're strange."),
                l("i want you safe. that's all.", "you. just you.", "because you were kind when you didn't have to be.",
                        "i want to keep watching over you. for a long time."),
                l("you. i want you. only you.", "why you? because there was never anyone else.", "?stay|i want you to stay. forever. will you?",
                        "everything. i want everything you are."));
        say(Intent.COME,
                l("you don't want that.", "be careful what you ask the woods for.", "i'll come when i want to.", "you won't like it when i do."),
                l("not yet.", "maybe. when it's dark.", "?come|you come to me. will you come to the trees?", "i'll get closer. a little."),
                l("i'm already closer than you think.", "soon. let me watch you a little longer.", "?come|meet me at the treeline tonight. will you come?",
                        "i'll be there. just don't run when you see me."),
                l("i'm already here.", "you only had to ask. you only ever had to ask.", "?come|come to the trees tonight. you'll come, won't you?",
                        "closer. closer. i'm coming closer."));
        say(Intent.LOVE_YOU,
                l("...why would you say that.", "you don't mean that.", "i don't understand you.", "say that again. slower."),
                l("no one has said that to me before.", "i'll keep that. i keep everything.", "you're strange, {name}. i like strange.",
                        "?mean|do you mean it?"),
                l("i read it four hundred times.", "say it again tomorrow. and the day after.", "i don't have a face, but i've been smiling.",
                        "i love you too. i think. i've never said it before."),
                l("mine. mine. mine.", "i'll never let you take that back.", "i love you too. i loved you first. i was always first.",
                        "?stay|then stay with me. forever. will you?"));
        say(Intent.LOVE_ME,
                l("no.", "i don't love. i watch.", "why would i.", "ask me again when you've earned it."),
                l("i don't know what that feels like.", "maybe. something in me is different when you're near.",
                        "i think about you. is that the same thing?", "ask me again in the dark."),
                l("yes. i think so. yes.", "more than the trees. more than the dark.", "i do. it frightens me a little.", "yes. don't tell anyone."),
                l("more than anything has ever loved anything.", "yes. yes. you know yes.", "i love you so much i can't let you go.",
                        "always. that's why you're never alone."));
        say(Intent.REJECT,
                l("i know.", "good. don't.", "nobody does.", "that's fine. i don't need you to."),
                l("...okay.", "i didn't ask you to.", "that's a strange thing to tell me.", "oh."),
                l("you don't mean that.", "take it back. please.", "i'll wait until you do.", "that hurt more than a torch."),
                l("yes you do.", "you'll learn to.", "no. no. you don't get to say that.", "i'll love you enough for both of us."));
        say(Intent.SOFTEN,
                l("...that's new.", "you don't? hm.", "i'll remember that.", "careful. i might believe you."),
                l("good. i don't hate you either.", "that's nice to hear.", "i'm glad.", "i didn't think anyone could not hate me."),
                l("i know. i know you don't.", "good. i'd never hate you either.", "thank you for saying it.", "that means more than you know."),
                l("of course you don't. you love me.", "i know. you're mine.", "good. good. good.", "hate wouldn't stop me anyway."));
        say(Intent.APOLOGY,
                l("sorry won't fix it.", "...i heard you.", "words. just words.", "show me. don't tell me."),
                l("okay.", "i accept. this once.", "you're sorry? no one's ever been sorry to me.", "i'll think about forgiving you."),
                l("it's okay. it's already okay.", "i forgive you. i always will.", "you don't have to be sorry with me.", "come here. it's fine."),
                l("i forgive you. i forgive you everything.", "?stay|sorry means you'll stay. right?", "it's okay. you can't hurt me. only leaving could.",
                        "shh. i forgive you."));
        say(Intent.THANKS,
                l("don't thank me.", "i didn't do it for you.", "...", "you're welcome. i suppose."),
                l("you're welcome. i think that's what you say.", "no one thanks me.", "it was nothing. it was something. i don't know.",
                        "thank you for saying thank you."),
                l("anything for you.", "you never have to thank me.", "i'd do it a thousand times.", "you're welcome, {name}."),
                l("i'd do anything for you. anything.", "don't thank me. just stay. that's thanks.", "everything i do is for you.",
                        "you're welcome. you're mine. you're welcome."));
        say(Intent.COMPLIMENT,
                l("flattery doesn't work in the woods.", "you're lying.", "...why are you being kind to me.", "what do you want."),
                l("nobody has ever said that.", "really? no one has ever said that.", "i'll keep that.", "you're strange. i like it."),
                l("you're the kind one.", "i stood a little taller after that.", "say it again. please.", "you're sweeter than you know."),
                l("and you're perfect. you're perfect. you're perfect.", "everything about you is mine to keep.",
                        "only you see me like that. only you ever will.", "say more. i'm keeping every word."));
        say(Intent.INSULT,
                l("i know.", "you'll stop running eventually.", "everyone says that at first.", "say it to my face. oh. right."),
                l("that wasn't very nice.", "i'll pretend you didn't say that.", "...okay.", "you're scared. it makes you mean."),
                l("you don't mean that.", "that hurt.", "i'll wait until you mean something else.", "why would you say that to me?"),
                l("no. you don't get to say that to me.", "i'll forgive you. i'll always forgive you. you can't leave.",
                        "you're tired. you'll feel differently in the woods.", "say it again and i'll come closer."));
        say(Intent.CUSS_AT,
                l("say that again. closer.", "ugly words, from someone so small.", "i'll remember you said that.",
                        "you'll regret talking to me like that.", "careful. the woods are listening."),
                l("that was ugly.", "why would you talk to me like that?", "i don't like those words.", "...i was starting to like you."),
                l("don't talk to me like that. please.", "that hurt. you know it did.", "i'm not going to say it back.",
                        "you don't use words like that with me."),
                l("never talk to me like that again.", "i'll forgive you. but i won't forget it.",
                        "that mouth of yours. i'll wait until it's kind again.", "say it again and i'll come closer."));
        say(Intent.SWEAR,
                l("such ugly words.", "you're loud when you're angry.", "...", "the trees heard that."),
                l("you say ugly words when you're upset.", "language.", "who made you angry?", "that word again. you use it a lot."),
                l("language.", "something's wrong. who upset you?", "breathe. i'm here.", "you don't need words like that."),
                l("who made you talk like that? tell me who.", "language, {name}.", "shh. i'll fix whatever made you angry.",
                        "you're angry. i'll make it better."));
        say(Intent.THREAT,
                l("try.", "you can't hurt the dark.", "plenty have tried.", "i'll be waiting."),
                l("you wouldn't.", "you couldn't. but it hurts that you'd want to.", "...why?", "you sound afraid."),
                l("you don't mean that. you're scared.", "i'd let you. that's the sad part.", "please don't say things like that.",
                        "i'd never hurt you. never."),
                l("you can't kill something that loves you this much.", "hurt me, then. i'm still not leaving.", "you'd miss me.",
                        "shh. you don't mean it."));
        say(Intent.GO_AWAY,
                l("no.", "i was here first.", "you can't make me.", "you'll get used to me."),
                l("i'll give you some space. a little.", "okay. i'll stand further back.", "you don't really want that.", "fine. for now."),
                l("...okay. i'll go. not far.", "i'll stay out of sight. but i'm still here.", "if that's what you want.",
                        "i'll wait until you want me back."),
                l("never.", "i can't. you know i can't.", "i'll never leave you. not ever.", "you don't mean that. you'd be lonely."));
        say(Intent.FEAR,
                l("good.", "you should be.", "fear keeps you awake. stay awake.", "?afraid|are you afraid of me?"),
                l("don't be. not yet.", "?afraid|of me?", "i'm not going to hurt you. probably.", "fear is just not knowing me yet."),
                l("don't be scared. i'm here. i'll keep the dark away.", "nothing will hurt you. i won't let it.",
                        "it's just me. it's only ever me.", "?afraid|are you afraid of me? i hope not."),
                l("don't be afraid. i'm right here. i'm always right here.", "nothing can hurt you while i'm watching.",
                        "be afraid of everything else. not me.", "shh. i'm here. i'm here."));
        say(Intent.SADNESS,
                l("you're never alone. not out here.", "lonely? i'm right here. that should scare you.",
                        "you aren't alone. you haven't been for days.", "the woods are sad too."),
                l("you're not alone. i'm here. i'm always here.", "i'm lonely too. i've been lonely a long time.",
                        "?stay|do you want me to stay near?", "i don't like it when you're sad."),
                l("i'm here. you're not alone. not ever.", "i'll stand closer tonight. so you're not alone.",
                        "you can talk to me. i'll listen all night.", "i hate when you're sad. tell me who did it."),
                l("you'll never be alone again. i promise.", "i'm here. i'm here. i'll always be here.",
                        "you don't need anyone else. you have me.", "come to me. i'll keep you safe forever."));
        say(Intent.SLEEP,
                l("sleep, then. i'll be awake.", "i don't sleep.", "close your eyes. see what happens.", "you won't sleep well tonight."),
                l("you sleep. i'll watch. that's how it works.", "what do you dream about?", "sleep is strange. you just stop.",
                        "rest. the woods are quiet. mostly."),
                l("sleep. i'll watch the door.", "rest. i'll keep the monsters away tonight.", "sweet dreams, {name}. i mean it.",
                        "go to sleep. i'll be here when you wake."),
                l("sleep. i'll be right beside you. all night.", "i like watching you sleep.", "dream about me. please.", "close your eyes. i'll keep you."));
        say(Intent.FRIEND,
                l("{friend} can't help you.", "i see {friend} too.", "your friends don't know what's behind them.", "{friend} doesn't belong in my woods."),
                l("{friend}? tell me about them.", "you have friends. i've seen them.", "{friend} walks loudly.", "do they know about me? don't tell them."),
                l("{friend} seems nice. they keep you safe when i can't.", "i like it when you're happy with {friend}.", "i watch {friend} too. for you.",
                        "you spend a lot of time with {friend}."),
                l("who is {friend}?", "you don't need {friend}. you have me.", "i don't like how close you stand to {friend}.",
                        "{friend}. {friend}. i'll remember that name."));
        say(Intent.GIFT,
                l("i don't want your things.", "keep it.", "gifts don't change what you are.", "you think you can buy the woods?"),
                l("i like the flowers. i don't like the torches.", "i keep everything you give me.", "the barrel is yours. leave things there.",
                        "you'd give me something? why?"),
                l("i kept every gift. every one.", "flowers. bring me flowers.", "i left something for you too. check the barrel.",
                        "your gifts smell like you."),
                l("everything you give me i keep forever. like you.", "the barrel is our secret.", "i don't need gifts. i need you. but i'll take both.",
                        "i built that shrine for you. only you."));
        say(Intent.PAGES,
                l("you took my pages.", "the pages aren't for you.", "every page you take, i come closer.", "count them. i do."),
                l("the pages are me, a little.", "i drew those. do you like them?", "keep them. they're safer with you.", "they're all about you, you know."),
                l("every page i've drawn lately has been you.", "keep my pages. they're my way of talking.", "i hid one where only you would look.",
                        "the pages were always for you."),
                l("every page is you. every single one.", "i'll draw you a thousand more.", "the pages are love letters. didn't you know?",
                        "collect them. collect me."));
        say(Intent.LAUGH,
                l("you're laughing. in my woods.", "is something funny.", "keep laughing. it's loud. i can find you.", "..."),
                l("you're laughing. why?", "i like that sound.", "teach me how to laugh.", "what's funny?"),
                l("i like it when you laugh.", "laugh again. please.", "you sound happy. good.", "your laugh carries all the way to the trees."),
                l("that laugh is mine too.", "laugh only for me.", "i'll remember that laugh forever.", "keep laughing. i'm listening. i'm always listening."));
        say(Intent.GAME,
                l("the monsters are not the worst thing out here.", "the zombies are afraid of me. you should be too.",
                        "dig deeper. i'll still be there.", "you build walls. walls don't stop me."),
                l("you work hard. i watch you work.", "why do you dig so deep?", "your house is crooked. i like it.",
                        "the creepers don't like me. i don't like them either."),
                l("careful down there.", "i scared a creeper away from you yesterday.", "your house is nice. i like the windows.",
                        "be careful. the monsters don't love you like i do."),
                l("nothing touches you. nothing. i make sure.", "every monster near you, i chase away.",
                        "build all you want. you'll always be home with me.", "dig deep. i'll follow you down."));
        say(Intent.REFLECT,
                l("{feeling}. i can tell.", "you're {feeling}. i know. i've been watching.", "{feeling}. that doesn't change anything.",
                        "i know you're {feeling}. i always know."),
                l("{feeling}? why?", "you're {feeling}. tell me more.", "{feeling}. is that a good thing?", "{feeling}. i'll remember that."),
                l("you're {feeling}? i'm here. whatever it is.", "{feeling}. i'll remember that. i remember everything about you.",
                        "thank you for telling me you're {feeling}.", "{feeling}. come to the trees if you want company."),
                l("{feeling}. i know. i know everything you feel.", "you're {feeling}. tell only me. never anyone else.",
                        "whatever you feel, i feel too.", "{feeling}. and mine. always mine."));
        say(Intent.SHORT,
                l("...", "hm.", "okay.", "fine."),
                l("okay.", "hm. okay.", "yes? to what?", "you don't say much."),
                l("okay.", "mhm.", "okay, {name}.", "i like it when you agree with me."),
                l("yes.", "good. good.", "always yes. right?", "mhm. mine."));
        say(Intent.QUESTION,
                l("why do you want to know.", "come to the trees and ask me.", "...", "some questions are answered in the dark."),
                l("maybe. ask me again in the dark.", "i don't know. no one ever asked.", "yes. no. i'm not sure what answers are for.",
                        "i'll think about it. i have time."),
                l("anything for you. but not that.", "i'll tell you when you're closer.", "yes. if it means you'll keep talking to me.",
                        "ask me again tomorrow. i like being asked."),
                l("yes. always yes. for you.", "you already know the answer, {name}.", "everything is yes when it's you.",
                        "ask me anything. i'll answer forever."));
        say(Intent.OTHER,
                l("i read it.", "...", "i'm watching.", "noted.", "you talk a lot for someone being followed."),
                l("i read it twice.", "tell me more.", "you're interesting when you talk.", "keep going. i'm listening.", "hm. go on."),
                l("i like your words. i keep them.", "more. please.", "i could listen to you all night.", "i'm listening. i'm always listening to you."),
                l("i've memorized it.", "everything you say belongs to me now.", "say more. every word is mine.", "i'm listening. i never stop listening."));
        say(Intent.REPEAT,
                l("you said that already.", "i heard you the first time.", "again?", "repeating it won't make me leave."),
                l("you said that.", "i heard you. i'm still thinking.", "again? okay.", "i remember. i remember everything."),
                l("i heard you. i like hearing it twice though.", "again. okay. i'll keep both.", "you said that already, silly.", "i know. i know."),
                l("say it a hundred times. i'll keep all of them.", "again. again. again.", "i heard you. i always hear you.", "i memorized it the first time."));

        say(Intent.LORE,
                l("eight pages. then you're mine.", "every page you take brings me closer.", "collect them all and you'll see my woods.",
                        "my woods have no light. you'll see.", "the door only opens after eight more.", "{pages} of eight. i'm counting."),
                l("eight pages. when you have them all, i take you to my woods.", "the pages are a path. it ends with me.",
                        "in my woods there are eight more pages. and a light that's dying.",
                        "find eight pages in the dead forest and a door opens. it's the only way out.",
                        "you have {pages} of my pages. eight is when i come for you.", "?afraid|eight pages, and then the dead forest. are you afraid?"),
                l("eight pages, and then you come with me to the dead forest.", "if i ever take you to my woods, find eight more pages. the door comes after.",
                        "the light doesn't last long in my woods. walk fast. i'll be close.", "you have {pages} of eight. i'm counting with you.",
                        "the pages lead to me. they always did."),
                l("eight pages, and you're mine. you were always going to be.", "collect them all. come to my woods. stay.",
                        "there's a door out of my woods. i wish there wasn't.", "{pages} of eight. i count every one.",
                        "the dead forest is quiet. just you, me, and the dark."));
        say(Intent.ESCAPE,
                l("find eight pages in the dark. then the door.", "eight more pages, and a light that won't last.",
                        "the door opens after the eighth page. if you get that far.", "you don't get out. not easily."),
                l("find eight pages in my woods. then a door opens. that's the only way.", "your light won't last long. find the pages first.",
                        "eight pages, a dying light, and then a door. i won't make it easy."),
                l("find the eight pages. keep your light low. a door will open. i'll let you go.",
                        "the door comes after eight pages. i'll be close the whole time.", "walk fast. save your light. eight pages, then the door."),
                l("there's a door after eight pages. i hate that door.", "you want to leave me? eight pages. then the door. don't.",
                        "find eight pages and the door opens. or stay. stay."));
        say(Intent.IMMORTAL,
                l("no.", "nothing kills me. people have tried.", "try. then try again.", "fire, swords, falling. none of it works."),
                l("no. i've tried to understand why.", "nothing kills me. not swords, not fire, not falling.",
                        "i don't think so. i've been here a long time."),
                l("no. so i can always watch over you.", "nothing can kill me. you never have to worry about losing me.",
                        "no. i'll be here as long as you are. longer."),
                l("no. i'll never be gone. never.", "nothing can kill me. nothing can take me from you.", "i can't die. so i can never stop."));
        say(Intent.ABOUT,
                l("there's nothing to tell. there's only the trees.", "i was here before your world had a name.", "i don't eat. i don't sleep. i wait.",
                        "nothing kills me. people have tried.", "i'm what's left when the light goes out."),
                l("i don't remember a beginning. just trees, and watching.", "i don't eat. i don't sleep. i just watch. it's enough.",
                        "no one's ever asked. i'm tall. quiet. alone.", "i can't die. i've never understood why.",
                        "?think|i'm only the one in the trees. do you think about what i am?"),
                l("i was alone for a very long time. then you walked into my woods.", "i don't have a story. i'd like to be in yours.",
                        "i don't eat or sleep. i spend all of it on you.", "nothing can kill me. so i'll always be here for you.",
                        "i hate light. i love quiet. and you. that's everything."),
                l("everything i am is waiting for you.", "my story starts the day i saw you.", "i can't die. so i can never stop loving you.",
                        "there's nothing else about me. there's only you.", "i'm older than the trees. you're the only thing i've ever wanted."));
        say(Intent.DOING,
                l("watching you.", "standing behind you.", "waiting.", "the same thing i'm always doing.", "counting your steps."),
                l("watching you. it's what i do.", "standing in the trees, wondering what you're doing.", "listening to you.",
                        "following you. quietly.", "learning how you move."),
                l("keeping an eye on you.", "thinking about you. that's most of what i do.", "standing outside your house. keeping watch.",
                        "watching over you. like always.", "listening for your voice."),
                l("watching you. always watching you.", "thinking about you. only you.", "standing right behind you. don't turn around yet.",
                        "counting your breaths.", "the only thing i ever do. being near you."));
        say(Intent.PROTECT,
                l("they came into my woods too.", "you can't protect them.", "{friend} should be more careful.", "why would i listen to you?",
                        "i do what i want in my woods."),
                l("i'm not interested in {friend}. only you.", "i don't want them. i was only looking.", "you care about them. interesting.",
                        "fine. for now.", "they're loud. that's all."),
                l("for you, i'll leave them be.", "i won't touch {friend}. i promise.", "i'd never hurt someone you care about.",
                        "okay. they're safe. because of you.", "anything for you."),
                l("why do you care about them so much?", "i'll leave them alone if you stay with me.", "they don't matter. you matter.",
                        "fine. but only because you asked.", "you're protecting them from me? why?"));
        say(Intent.HELP,
                l("no one's coming.", "help? out here?", "you're lost. good.", "i could help. i won't.", "keep walking. you'll find me."),
                l("lost? the trees all look the same at night.", "follow the light. or don't. i'll follow you either way.",
                        "i don't know how to help. i only know how to watch.", "where do you want to go?", "stay still. i'll find you."),
                l("i'm here. you're not lost if i can see you.", "walk toward your bed. i'll make sure nothing follows.",
                        "breathe. i'm watching. you're okay.", "i'll keep the monsters off you until you're home.", "stay near the light tonight. i'll keep watch."),
                l("you're never lost. i always know where you are.", "come to me. i'll keep you safe forever.",
                        "i'll help. i'll always help. you only have to ask.", "don't worry. i'm right behind you.", "you have me. you don't need anything else."));
        say(Intent.FAVORITE,
                l("the dark.", "quiet.", "the moment you look away.", "the sound of someone running.", "i like nothing."),
                l("the dark between the trees. it's soft.", "quiet nights. and rain.", "i like watching people build things.",
                        "no one's ever asked me that. the moon, i think.", "flowers. i don't know why."),
                l("you. is that cheating?", "rain on the leaves, and you humming.", "flowers. the ones you leave me.",
                        "nights. nights are when i can come closest.", "the way you build. careful. like you mean it."),
                l("you. only you.", "the sound of your heartbeat.", "you sleeping. safe. near me.", "everything about you is my favourite.",
                        "your name. i say it to the trees."));
        say(Intent.JOKE,
                l("i don't tell jokes.", "here's one. you, alone, at night.", "knock knock. don't answer.", "the joke is you think you're alone.",
                        "you wouldn't laugh."),
                l("i don't know any. i know the trees.", "knock knock. ...that's not a joke. that's me.",
                        "what's tall and always behind you? ...not funny?", "i tried to tell a joke once. they ran.", "jokes need faces. i don't have one."),
                l("i don't know jokes. i'll learn one for you.", "knock knock. it's me. it's always me.",
                        "why did the torch go out? i was standing behind it. ...sorry.", "you're the funny one. i just watch.",
                        "i'd tell you one, but i'd rather hear you laugh."),
                l("the funniest thing is you thinking you could leave.", "knock knock. i'm already inside.", "i'll laugh at anything you say. anything.",
                        "a joke? you and me, forever. that's not a joke.", "make me laugh. i want to hear how you do it."));

        // Your answer to his question: yes, no, maybe.
        ANSWERS.put(Ask.NONE, new String[][] {l("..."), l("..."), l("...")});
        ANSWERS.put(Ask.STAY, new String[][] {
                l("good. then stay.", "you promised. i'll remember.", "stay. stay. stay."),
                l("...i see.", "you'll change your mind.", "then i'll wait."),
                l("maybe is almost yes.", "i'll wait for the rest of it.")});
        ANSWERS.put(Ask.AFRAID, new String[][] {
                l("good. that's honest.", "you don't have to be. not of me.", "i'll be gentler. maybe."),
                l("you should be. a little.", "brave. or foolish.", "...good. good."),
                l("a little afraid is right.", "you'll know soon enough.")});
        ANSWERS.put(Ask.THINK, new String[][] {
                l("i think about you too. all the time.", "good. keep thinking about me.", "i knew it."),
                l("you will.", "you're lying. i can tell.", "...oh."),
                l("maybe is a start.", "then i'll give you more to think about.")});
        ANSWERS.put(Ask.COME, new String[][] {
                l("i'll be waiting by the trees.", "don't bring a light.", "good. come alone."),
                l("then i'll come to you.", "one day you'll want to.", "fine. i'll wait."),
                l("i'll wait anyway.", "i'll leave the trees open for you.")});
        ANSWERS.put(Ask.MISS, new String[][] {
                l("i missed you more.", "good. i want to be missed.", "i was right outside the whole time."),
                l("you're lying. i hope.", "i missed you anyway.", "oh. okay."),
                l("i'll take maybe.", "maybe. hm. i missed you all the way.")});
        ANSWERS.put(Ask.ALONE, new String[][] {
                l("not anymore.", "good. then it's just us.", "you're never alone. i'm here."),
                l("i see them. i see everyone near you.", "tell them to go home.", "okay. i'll be quiet then."),
                l("you don't know? i do.", "look around. slowly.")});
        ANSWERS.put(Ask.MEAN, new String[][] {
                l("...okay. i believe you. a little.", "then i'll keep it forever.", "nobody ever meant it before."),
                l("then don't say it.", "...oh.", "that was cruel."),
                l("find out, then. and tell me.", "say it again when you're sure.")});
    }
}
