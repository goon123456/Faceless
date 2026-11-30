package com.faceless.haunt;

import java.util.Locale;

/**
 * How the story ended for one player. Three trips into his forest, you find the door and get out. The fourth time,
 * there is no door (see {@link Endings}). A proxy has one way out of their own: someone to take the mask from them.
 * The real ones take something away, and can be undone.
 */
public enum Ending {
    NONE(false),
    /** No door the fourth time, and you'd fought him: your body hangs on his tree, and you can only watch. Real. */
    PUT_ON_TREE(true),
    /** No door the fourth time: you woke at home with his mask on. It doesn't come off, and you work for him. Real. */
    BECOMING_HIS(true),
    /** His proxy, until someone else put on the mask in your place. He has no more use for you. */
    SET_FREE(false),
    /** He was obsessed with you, and you went to him at his tree: he keeps you, in his woods. Real. */
    KEPT(true);

    /** Takes something away (and can be undone: by an op, or a Totem of Undying put in your body). */
    public final boolean real;

    Ending(boolean real) {
        this.real = real;
    }

    /** He no longer haunts you at all. */
    public boolean stopsHaunting() {
        return this == PUT_ON_TREE || this == SET_FREE || this == KEPT;
    }

    public static Ending byName(String name) {
        if (name == null || name.isEmpty()) return NONE;
        String n = name.toUpperCase(Locale.ROOT);
        if (n.equals("KILLED")) return PUT_ON_TREE; // (an ending from before: still a spectator, still undoable)
        try {
            return valueOf(n);
        } catch (IllegalArgumentException e) {
            return NONE; // (the old ones: home, family, taken, heartbroken, erased, faceless, matchmaker)
        }
    }
}
