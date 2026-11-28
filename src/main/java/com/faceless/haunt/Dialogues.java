package com.faceless.haunt;

import com.faceless.haunt.Romance.Tier;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.RandomSource;

/**
 * What he says when he gets close enough to talk, and what you can say back.
 * Each answer nudges his affection and gets a reply. {name} becomes the player's name.
 */
public final class Dialogues {
    private Dialogues() {}

    public record Option(String text, int delta, String reply) {}

    public record Node(String id, Tier min, Tier max, String line, Option... options) {}

    private static final List<Node> NODES = List.of(
            // ---- curious: he's only just started to wonder about you
            new Node("first_words", Tier.CURIOUS, Tier.CURIOUS,
                    "you looked back.\nmost of them run.",
                    new Option("Who are you?", 2, "no one has asked me that in a very long time."),
                    new Option("I wasn't scared.", 4, "...liar. but a brave one."),
                    new Option("Leave me alone.", -4, "i can't. i've tried.")),
            new Node("the_trees", Tier.CURIOUS, Tier.FOND,
                    "do you like the trees, {name}?\ni stand in them so you can find me.",
                    new Option("I always look for you there.", 5, "i know. i count every time."),
                    new Option("They're nice in the daytime.", 1, "the daytime is for other people."),
                    new Option("I'll cut them all down.", -5, "then i will stand somewhere else. closer.")),
            new Node("the_pages", Tier.CURIOUS, Tier.OBSESSED,
                    "you read my pages.\nall of them?",
                    new Option("Every word.", 5, "good. i wrote them for you. even the old ones."),
                    new Option("Some of them.", 1, "i'll write slower."),
                    new Option("I burned them.", -6, "...i will write more.")),
            // ---- fond: he's attached now
            new Node("the_light", Tier.FOND, Tier.OBSESSED,
                    "you keep your torches lit.\nare you hiding from me?",
                    new Option("Never from you.", 5, "then let them go out. i'll keep you warm. in my way."),
                    new Option("From everything else.", 3, "nothing else will touch you. i make sure of it."),
                    new Option("Yes.", -3, "it won't work. but i like that you try.")),
            new Node("the_others", Tier.FOND, Tier.OBSESSED,
                    "who were you talking to today?",
                    new Option("No one important.", 4, "good. good. good."),
                    new Option("A friend.", -2, "you don't need friends. you have me."),
                    new Option("None of your business.", -5, "everything about you is my business, {name}.")),
            new Node("the_gift", Tier.FOND, Tier.OBSESSED,
                    "did you find what i left you?",
                    new Option("I keep all of them.", 6, "i'll leave more. i'll leave everything."),
                    new Option("What was it?", 0, "look harder. i'm always leaving you things."),
                    new Option("I threw it away.", -6, "...")),
            new Node("the_face", Tier.FOND, Tier.OBSESSED,
                    "do you mind that i have no face?",
                    new Option("I like it.", 6, "no one has ever said that. say it again sometime."),
                    new Option("I don't mind.", 3, "you are very kind for someone so small."),
                    new Option("It's horrifying.", -4, "so is love, i think.")),
            // ---- obsessed: he will never let go
            new Node("forever", Tier.OBSESSED, Tier.OBSESSED,
                    "i've been counting your heartbeats while you sleep.\nis that strange?",
                    new Option("A little. I don't mind.", 5, "i'll count quieter."),
                    new Option("How many?", 4, "all of them. i will always know the number."),
                    new Option("That's terrifying.", -3, "i know. i can't stop.")),
            new Node("stay", Tier.OBSESSED, Tier.OBSESSED,
                    "the forest is so quiet without you in it.\nwill you come and stay?",
                    new Option("Someday.", 4, "i will wait. i am very good at waiting."),
                    new Option("Ask me again later.", 1, "i will ask every night."),
                    new Option("No.", -6, "you say that now.")),
            // ---- wary / hostile: he speaks even when it isn't going well
            new Node("cold", Tier.HOSTILE, Tier.WARY,
                    "you run every time.\nwhy do you run?",
                    new Option("I'm sorry.", 5, "...don't be sorry. be still."),
                    new Option("Because you're a monster.", -3, "yes."),
                    new Option("...", 1, "quiet. i like quiet.")));

    public static Node pick(Tier tier, String lastId, RandomSource rand) {
        List<Node> fits = new ArrayList<>();
        for (Node n : NODES) {
            if (tier.ordinal() >= n.min().ordinal() && tier.ordinal() <= n.max().ordinal() && !n.id().equals(lastId)) fits.add(n);
        }
        if (fits.isEmpty()) fits.add(NODES.get(0));
        return fits.get(rand.nextInt(fits.size()));
    }
}
