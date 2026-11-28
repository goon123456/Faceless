package com.faceless.haunt;

import java.util.Locale;

/**
 * How the story ended for one player. Decided at the Dead Forest door by how he feels about you
 * and what you answer. Some are real (they take something away), and all of those can be undone.
 */
public enum Ending {
    NONE(false),
    /** Obsessed, and you said yes: you become one of them. */
    FACELESS(false),
    /** Fond, and you said yes: he's gentle now, and lives near you. */
    HOME(false),
    /** Two fond players both said yes. */
    FAMILY(false),
    /** You were the friend who brought someone and him together. */
    MATCHMAKER(false),
    /** Obsessed, and you said no: the door is gone, you live in the Dead Forest. Real. */
    TAKEN(true),
    /** Fond, and you said no: he leaves forever. Real. */
    HEARTBROKEN(true),
    /** He barely knew you: everything you had is gone, and you wake somewhere strange. Real. */
    ERASED(true),
    /** He hated you: you become a spectator. Real. */
    KILLED(true);

    /** Takes something away (and can be undone by an op, or a Totem of Undying in your shrine). */
    public final boolean real;

    Ending(boolean real) {
        this.real = real;
    }

    /** He no longer haunts you at all. */
    public boolean stopsHaunting() {
        return this == FACELESS || this == HEARTBROKEN || this == KILLED;
    }

    /** He stays, but only the sweet parts: gifts, the shrine, protection. No scares, no pages. */
    public boolean gentle() {
        return this == HOME || this == FAMILY || this == MATCHMAKER;
    }

    public static Ending byName(String name) {
        try {
            return name == null || name.isEmpty() ? NONE : valueOf(name.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return NONE;
        }
    }

    /** The agreed map: how he feels about you, plus your answer at the door. */
    public static Ending choose(Romance.Tier tier, boolean yes) {
        return switch (tier) {
            case OBSESSED -> yes ? FACELESS : TAKEN;
            case FOND -> yes ? HOME : HEARTBROKEN;
            case CURIOUS, WARY -> ERASED;
            case HOSTILE -> KILLED;
        };
    }
}
