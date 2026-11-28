package com.faceless.client;

/**
 * What the pages say. The first four are the diary of whoever was here before you.
 * Then the handwriting changes, and the pages start talking to you.
 */
public final class PageLore {
    private PageLore() {}

    private static final String[] PAGES = {
            // 1-4: the explorer
            "Day 3.\n\nThere is someone standing at the edge of the birch woods. Tall. Too still. "
                    + "He doesn't move when I wave.\n\nWhen I walked over, there was nobody there. Not even footprints.",
            "I found a page like this one nailed to a tree. Someone was here before me.\n\n"
                    + "They wrote that he never walks. He is just somewhere else every time you look away. "
                    + "A little closer.",
            "Don't look at him for long.\n\nThe air starts to hiss and my eyes fill up with snow. "
                    + "The longer I look the louder it gets.\n\nI think the static is him looking back.",
            "My torches keep going out. Doors I shut are open in the morning.\n\n"
                    + "Something knocks at night. Three times, always three.\n\n"
                    + "There is never anybody outside.",
            // 5-7: the pages notice you
            "{name}.\n\nThat's your name, isn't it?\n\nI didn't write that. I don't know who wrote that. "
                    + "This is my handwriting but I didn't write it.",
            "{name}, you've been taking these.\n\nHe knows. Every page you take, he comes a little closer.\n\n"
                    + "Every page you leave, he brings to you himself.",
            "You can't leave them on the trees, {name}.\n\nHe brought mine home. Pinned it by my bed while I slept.\n\n"
                    + "There's only one left now.\n\nDon't take it.",
            // 8: no more words
            ""
    };

    public static String text(int index, String playerName) {
        int i = Math.max(0, Math.min(PAGES.length - 1, index));
        return PAGES[i].replace("{name}", playerName);
    }

    public static boolean isScribbles(int index) {
        return index >= PAGES.length - 1;
    }

    public static int count() {
        return PAGES.length;
    }
}
