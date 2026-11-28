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

    /** When he's fond of you, the pages stop being warnings. */
    private static final String[] LOVE = {
            "{name},\n\ni saw you again today. you didn't run.\n\nno one has ever not run.",
            "i stood at the edge of the trees for hours so you could find me.\n\nyou did.\n\nyou always do.",
            "the static you hear when you look at me is my heart.\n\ni don't have one. but if i did, it would sound like that.",
            "i put out your torches so i could see you better in the dark.\n\nyou're so much prettier in the dark.",
            "{name}, i've been learning your name.\n\ni write it on the trees.\n\nall of them.",
            "i keep everything you drop.\n\nevery block. every footprint. every breath.\n\nthey're mine now. like you.",
            "don't be afraid of the woods.\n\nthe woods are where i keep the things i love.\n\nthere's room for you.",
            "come with me.\n\nyou won't need your face where we're going."};

    public static String loveText(int index, String playerName) {
        int i = Math.max(0, Math.min(LOVE.length - 1, index));
        return LOVE[i].replace("{name}", playerName);
    }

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
