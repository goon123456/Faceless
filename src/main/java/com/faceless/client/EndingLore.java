package com.faceless.client;

import com.faceless.haunt.Ending;

/** What each ending card says. */
public final class EndingLore {
    private EndingLore() {}

    public static String title(Ending e) {
        return switch (e) {
            case PUT_ON_TREE -> "On His Tree";
            case BECOMING_HIS -> "Becoming His";
            case SET_FREE -> "Set Free";
            case KEPT -> "Kept";
            case NONE -> "...";
        };
    }

    public static String text(Ending e, String partner) {
        String p = partner == null || partner.isEmpty() ? "someone" : partner;
        return switch (e) {
            case PUT_ON_TREE -> "The fourth time, there was no door.\n\nYou fought him, once. He remembered.\n\n"
                    + "Now you hang on his tree, near where you used to sleep, and you can only watch the others find you.";
            case BECOMING_HIS -> "The fourth time, there was no door.\n\nYou woke up in your own bed, with his mask on your face.\n\n"
                    + "It doesn't come off. You work for him now.";
            case SET_FREE -> "You put the mask on " + p + ".\n\nIt fit them, the way it fit you.\n\n"
                    + "He has no more use for you. He doesn't look back. Neither should you.";
            case KEPT -> "You went to his tree at night, and you put down what he gave you, and you waited.\n\n"
                    + "He came. It is very quiet now. Nothing else is left that you love, and nothing else ever will be.\n\n"
                    + "He keeps you.";
            case NONE -> "";
        };
    }
}
