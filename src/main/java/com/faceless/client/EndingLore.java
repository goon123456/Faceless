package com.faceless.client;

import com.faceless.haunt.Ending;

/** What each ending card says. */
public final class EndingLore {
    private EndingLore() {}

    public static String title(Ending e) {
        return switch (e) {
            case FACELESS -> "Faceless";
            case HOME -> "A Home in the Forest";
            case FAMILY -> "A Family in the Forest";
            case MATCHMAKER -> "The Matchmaker";
            case TAKEN -> "Taken to the Woods";
            case HEARTBROKEN -> "Heartbroken";
            case ERASED -> "Erased";
            case KILLED -> "Killed";
            case NONE -> "...";
        };
    }

    public static String text(Ending e, String partner) {
        String p = partner == null || partner.isEmpty() ? "someone" : partner;
        return switch (e) {
            case FACELESS -> "You said yes.\n\nHe took your face, gently, so no one else could ever look at it.\n\n"
                    + "Now you stand at the edge of the trees too. Together. Forever.";
            case HOME -> "You said yes.\n\nThere is a little house in the dead trees now, with a light in the window. "
                    + "He waits by the door every night.\n\nHe is learning to knock.";
            case FAMILY -> "You both said yes.\n\nYou and " + p + ", and him. A house in the dead trees, two chairs by "
                    + "the fire, and one very tall shadow that never leaves.";
            case MATCHMAKER -> "Your letters. Your words. Your kindness.\n\nYou brought " + p + " and him together.\n\n"
                    + "He left you a gift. He says thank you. He says it very quietly.";
            case TAKEN -> "You said no.\n\nHe doesn't understand that word.\n\nThe door is gone. You live here now. "
                    + "He keeps your light on, and he visits every night.";
            case HEARTBROKEN -> "You said no.\n\nHe let you go. He didn't follow.\n\nThe pages stopped. The whispers stopped. "
                    + "Somewhere in the trees, something tall stands very still, and doesn't come back.";
            case ERASED -> "He looked at you for a long time.\n\nThen he decided you were never real.\n\n"
                    + "You wake up somewhere you don't know, with nothing. No one remembers you. Not even him.";
            case KILLED -> "He didn't ask again.\n\nYou never left the woods.\n\nNow you watch, the way he used to.";
            case NONE -> "";
        };
    }
}
