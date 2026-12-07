package com.faceless.haunt;

import com.faceless.network.GesturePayload;
import com.faceless.network.Net;
import net.minecraft.server.level.ServerPlayer;

/**
 * Things a player does that everyone near should see them do: doubling over to cough, lifting the walkie-talkie to
 * talk into it, holding a page up to read. Only how it looks (see client/PlayerPose); nothing here changes the game.
 */
public final class PlayerGestures {
    private PlayerGestures() {}

    /** A cough; one that brings blood up (longer, and worse). */
    public static final int COUGH = 0, COUGH_BLOOD = 1;
    /** The walkie-talkie: talking into it, listening to it, looking at its dial. */
    public static final int RADIO_TALK = 2, RADIO_HEAR = 3, RADIO_LOOK = 4;
    /** A page held up in both hands (0 ticks: put down). */
    public static final int READ = 5;
    public static final int KINDS = 6;

    /** How long each takes when nobody says ({@link #READ}: until they stop, or this long at the most). */
    public static int length(int kind) {
        return switch (kind) {
            case COUGH -> 18;
            case COUGH_BLOOD -> 30;
            case RADIO_TALK -> 50;
            case RADIO_HEAR -> 60;
            case RADIO_LOOK -> 26;
            case READ -> 20 * 120;
            default -> 0;
        };
    }

    private static final double NEAR = 64;

    /** Everyone near {@code who} (and {@code who}) sees them do it. */
    public static void show(ServerPlayer who, int kind, int ticks) {
        GesturePayload payload = new GesturePayload(who.getId(), kind, ticks);
        for (ServerPlayer p : who.serverLevel().players()) {
            if (p == who || p.distanceToSqr(who) < NEAR * NEAR) Net.send(p, payload);
        }
    }

    public static void show(ServerPlayer who, int kind) {
        show(who, kind, length(kind));
    }

    /** They say they've a page up (or have put it down): the others are told. */
    public static void reading(ServerPlayer who, boolean reading) {
        show(who, READ, reading ? length(READ) : 0);
    }

    /** How long talking into the radio takes: longer for more to say. */
    public static int talkTicks(String said) {
        return Math.min(36 + said.length() * 2, 120);
    }
}
