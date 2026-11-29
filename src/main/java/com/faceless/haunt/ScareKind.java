package com.faceless.haunt;

/** Every small torment the mod can inflict between sightings. */
public enum ScareKind {
    // Played on the victim's client only (sound gaslighting).
    FOOTSTEPS(true, 0),
    CAVE(true, 0),
    MUSIC_CUT(true, 0),
    KNOCK(true, 0),
    DRONE(true, 1),
    WHISPER(true, 1),
    BREATH(true, 2),
    // Done on the server (mind games and world tampering).
    FAKE_CHAT(false, 1),
    DOOR(false, 1),
    STICKS(false, 1),
    TORCHES(false, 2),
    CHEST(false, 2),
    // His favorite proxy: something left by their bed (rarely, on its own: see Favorite; never picked as a scare).
    GIFT(false, 0),
    // A mark drawn on a tree near your home while you weren't looking.
    MARK(false, 1),
    // On servers: a friend who isn't there (their words in chat, or their footsteps behind you).
    MIMIC(false, 1),
    // Every animal and villager nearby stops, turns, and stares at you.
    STARE(false, 2),
    // At night, at the edge of the trees: a friend waving you over (someone far away, or not even online).
    FRIEND(false, 2),
    // Him at the edge of the trees: waving at you; beckoning you to follow; holding a child by the hand. (These are his
    // sightings, never picked as scares: see Gestures.)
    WAVE(false, 1),
    BECKON(false, 2),
    CHILD(false, 2),
    // Your legs don't do what you tell them: forward is back, left is right, for a few seconds. (Your side of the game does it.)
    INVERT(true, 2);

    /** True if the client performs it; false if the server does. */
    public final boolean clientSide;
    /** Earliest haunt stage at which this can happen on its own. */
    public final int minStage;

    ScareKind(boolean clientSide, int minStage) {
        this.clientSide = clientSide;
        this.minStage = minStage;
    }

    public static ScareKind byId(int id) {
        ScareKind[] all = values();
        return id >= 0 && id < all.length ? all[id] : FOOTSTEPS;
    }
}
