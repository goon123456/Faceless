package com.faceless.haunt;

import com.faceless.haunt.Him.Tier;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.RandomSource;

/**
 * What he says when he's close enough to speak. He's not trying to win anyone: he's watching, he's measuring, and
 * he's in no hurry. Each answer nudges what he thinks of you (only down, really: see Him).
 */
public final class Dialogues {
    private Dialogues() {}

    public record Option(String text, int delta, String reply) {}

    /** Who it's for: everyone (wary or worse), the ones who hate him, his proxies, or only his favorite. */
    public enum For { ANYONE, HOSTILE, PROXY, FAVORITE }

    public record Node(String id, For who, String line, Option... options) {}

    private static final List<Node> NODES = List.of(
            new Node("first_words", For.ANYONE,
                    "you looked back.\nmost of them run.",
                    new Option("Who are you?", 0, "no one has asked me that in a very long time."),
                    new Option("I wasn't scared.", 0, "...you will be."),
                    new Option("Leave me alone.", -2, "no.")),
            new Node("the_trees", For.ANYONE,
                    "do you like the trees, {name}?\ni stand in them so you can find me.",
                    new Option("I don't look for you.", 0, "and yet."),
                    new Option("They're nice in the daytime.", 0, "the daytime is for other people."),
                    new Option("I'll cut them all down.", -3, "then i will stand somewhere else. closer.")),
            new Node("the_pages", For.ANYONE,
                    "you read my pages.\nall of them?",
                    new Option("Every word.", 0, "then you know how this ends."),
                    new Option("Some of them.", 0, "the others are still out there. waiting for you."),
                    new Option("I burned them.", -4, "...i will write more. i always write more.")),
            new Node("the_light", For.ANYONE,
                    "you keep your torches lit.\nare you hiding from me?",
                    new Option("Yes.", 0, "it won't work. but i like watching you try."),
                    new Option("From everything else.", 0, "there is nothing else out there. only me."),
                    new Option("I'm not afraid of the dark.", 0, "you should be.")),
            new Node("the_others", For.ANYONE,
                    "who were you talking to today?",
                    new Option("No one.", 0, "liar. i was there."),
                    new Option("A friend.", 0, "tell them about me. see if they believe you."),
                    new Option("None of your business.", -2, "everything here is my business, {name}.")),
            new Node("the_face", For.ANYONE,
                    "do you wonder what's under it?\nmy face.",
                    new Option("No.", 0, "everyone wonders. the ones who look don't wonder long."),
                    new Option("Show me.", 0, "not yet."),
                    new Option("You don't have one.", 0, "then what are you looking at?")),
            new Node("counting", For.ANYONE,
                    "i've counted the nights you've been here.\ndo you want to know how many are left?",
                    new Option("Yes.", 0, "no. you don't."),
                    new Option("No.", 0, "good."),
                    new Option("You're bluffing.", -1, "count with me, then.")),
            new Node("cold", For.HOSTILE,
                    "you run every time.\nwhy do you run?",
                    new Option("I'm sorry.", 1, "...don't be sorry. be still."),
                    new Option("Because you're a monster.", -2, "yes."),
                    new Option("...", 0, "quiet. i like quiet.")),
            new Node("the_wound", For.HOSTILE,
                    "you hurt me.\ndid it make you feel safer?",
                    new Option("Yes.", -2, "it shouldn't have."),
                    new Option("No.", 0, "no. it never does."),
                    new Option("I'll do it again.", -4, "i know. i'm counting on it.")),
            new Node("the_work", For.PROXY,
                    "you've been busy.\ni was watching the whole time.",
                    new Option("I did what you asked.", 0, "you did. there will be more."),
                    new Option("When does it end?", 0, "when i say."),
                    new Option("I want to stop.", -2, "then find someone to wear the mask for you. if you can.")),
            new Node("the_mask", For.PROXY,
                    "does it fit you now? the mask.",
                    new Option("It fits.", 0, "it always does, in the end."),
                    new Option("It's cracking.", 0, "so are you. it suits you."),
                    new Option("I hate it.", -1, "you'll wear it anyway.")),
            new Node("favorite_work", For.FAVORITE,
                    "a hundred and fifty times you've done what i asked.\nthe others gave up long before.",
                    new Option("I won't give up.", 0, "no. that's why you're still here."),
                    new Option("What happened to them?", 0, "you've seen my trees."),
                    new Option("I'm tired.", 0, "rest, then. not for long.")),
            new Node("favorite_others", For.FAVORITE,
                    "i'm giving you the others to watch.\nthe new ones. the ones who still run.",
                    new Option("I'll watch them.", 0, "good. tell me when they look back."),
                    new Option("Why me?", 0, "because you never do."),
                    new Option("No.", -1, "...you will.")));

    /** Something he says to this one: what fits what they are to him, not the same as last time. */
    public static Node pick(Tier tier, boolean proxy, String lastId, RandomSource rand) {
        List<Node> fits = new ArrayList<>();
        for (Node n : NODES) {
            boolean ok = switch (n.who()) {
                case ANYONE -> tier != Tier.HOSTILE || rand.nextInt(3) == 0;
                case HOSTILE -> tier == Tier.HOSTILE;
                case PROXY -> proxy;
                case FAVORITE -> tier == Tier.FAVORITE;
            };
            if (ok && !n.id().equals(lastId)) fits.add(n);
        }
        if (fits.isEmpty()) fits.add(NODES.get(0));
        return fits.get(rand.nextInt(fits.size()));
    }
}
