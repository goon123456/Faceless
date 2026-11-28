package com.faceless.ai;

import com.faceless.haunt.Romance.Tier;
import java.util.Locale;
import net.minecraft.util.RandomSource;

/**
 * His hand-written replies, for when there's no AI key (or the AI is unreachable).
 * The mood of what you wrote is guessed from keywords; his answer depends on that and on how he feels about you.
 */
public final class FallbackReplies {
    private FallbackReplies() {}

    private static final String[] KIND = {"love", "like you", "miss", "cute", "beautiful", "pretty", "handsome", "thank",
            "yours", "stay", "sweet", "adore", "safe", "hug", "hold", "i'm here", "im here", "with you", "forever", "<3", "dear", "darling"};
    private static final String[] CRUEL = {"hate", "ugly", "go away", "leave me", "monster", "kill you", "die", "stop", "freak",
            "creep", "disgusting", "gross", "stupid", "shut up", "never", "get lost", "burn", "afraid of you", "scared of you"};
    private static final String[] DISTRESS = {"kill myself", "want to die", "suicide", "end my life", "hurt myself", "self harm", "self-harm"};

    /** Positive, negative or neutral feeling in a message: +1, -1, 0. */
    public static int sentiment(String message) {
        String m = message.toLowerCase(Locale.ROOT);
        int score = 0;
        for (String k : KIND) if (m.contains(k)) score++;
        for (String k : CRUEL) if (m.contains(k)) score--;
        return Integer.signum(score);
    }

    /** Real-world distress: he drops the act. */
    public static boolean isDistress(String message) {
        String m = message.toLowerCase(Locale.ROOT);
        for (String k : DISTRESS) if (m.contains(k)) return true;
        return false;
    }

    public static final String GENTLE = "...hey. stepping out of the woods for a second. if you're really hurting, please talk to someone you trust, or a local helpline. you matter outside this game too.";

    public static String reply(String message, Tier tier, String name, RandomSource r) {
        if (isDistress(message)) return GENTLE;
        int feeling = sentiment(message);
        boolean question = message.contains("?");
        String[] pool;
        if (feeling > 0) {
            pool = switch (tier) {
                case HOSTILE, WARY -> new String[] {"...why are you being kind to me.", "i don't understand you.", "say that again. slower."};
                case CURIOUS -> new String[] {"no one has said that to me before.", "i'll keep that. i keep everything.", "you're strange, " + name + ". i like strange."};
                case FOND -> new String[] {"i read it four hundred times.", "say it again tomorrow. and the day after.", "i'm standing right behind your house. i've been smiling. i don't have a face. but i've been smiling."};
                case OBSESSED -> new String[] {"mine. mine. mine.", "i'll never let you take that back.", "i love you too. i loved you first. i was always first."};
            };
        } else if (feeling < 0) {
            pool = switch (tier) {
                case HOSTILE, WARY -> new String[] {"i know.", "you'll stop running eventually.", "everyone says that at first."};
                case CURIOUS -> new String[] {"that wasn't very nice.", "i'll pretend you didn't write that.", "...okay."};
                case FOND -> new String[] {"you don't mean that.", "take it back. please.", "i'll wait until you mean something else."};
                case OBSESSED -> new String[] {"no. you don't get to say that to me.", "i'll forgive you. i'll always forgive you. you can't leave.", "you're tired. you'll feel differently in the woods."};
            };
        } else if (question) {
            pool = switch (tier) {
                case HOSTILE, WARY -> new String[] {"why do you want to know.", "come to the trees and ask me.", "..."};
                case CURIOUS -> new String[] {"maybe. ask me again in the dark.", "i don't know. no one ever asked.", "yes. no. i'm not sure what answers are for."};
                case FOND -> new String[] {"anything for you. but not that.", "i'll tell you when you're closer.", "yes. if it means you'll keep writing."};
                case OBSESSED -> new String[] {"yes. always yes. for you.", "you already know the answer, " + name + ".", "everything is yes when it's you."};
            };
        } else {
            pool = switch (tier) {
                case HOSTILE, WARY -> new String[] {"i read it.", "...", "i'm watching."};
                case CURIOUS -> new String[] {"i read it twice.", "write more.", "your handwriting is small. like you."};
                case FOND -> new String[] {"i like your words. i keep them under my coat.", "every letter you write, i nail it to a tree.", "more. please."};
                case OBSESSED -> new String[] {"i've memorized it.", "everything you write belongs to me now.", "i read it while you slept. you looked peaceful."};
            };
        }
        return pool[r.nextInt(pool.length)];
    }

    public static int affectionDelta(String message) {
        if (isDistress(message)) return 0;
        return switch (sentiment(message)) {
            case 1 -> 3;
            case -1 -> -4;
            default -> 0; // small talk doesn't move him either way
        };
    }
}
