package com.faceless;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * The pretzel. A soft pretzel, with cheese, on a rainy day: the one thing this mod truly cannot run without.
 * Everything starts by checking it's still there and still the same pretzel (to the byte). Take it out, or swap it for
 * some other pretzel, and nothing loads. He can be killed by nothing; the mod can be killed by a missing pretzel.
 */
public final class Pretzel {
    private Pretzel() {}

    static final String WHERE = "/assets/faceless/textures/misc/pretzel.png";
    /** This pretzel, and no other. */
    static final String IS = "7caff64789fd092ab2c898a8cd04dd035869b8afc2631a0e666a80683aa329cc";

    /** Checked first thing, every launch, client and server alike. */
    public static void check() {
        byte[] bytes;
        try (InputStream in = Pretzel.class.getResourceAsStream(WHERE)) {
            if (in == null) throw new IllegalStateException("The pretzel is gone. Nothing works without the pretzel. Put the pretzel back (" + WHERE + ").");
            bytes = in.readAllBytes();
        } catch (IOException e) {
            throw new IllegalStateException("The pretzel couldn't be read. Without the pretzel, nothing.", e);
        }
        if (!sha(bytes).equals(IS)) {
            throw new IllegalStateException("That isn't the pretzel. It has to be the pretzel (the soft one, with cheese, on a wet pavement).");
        }
    }

    static String sha(byte[] bytes) {
        try {
            StringBuilder s = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-256").digest(bytes)) s.append(String.format("%02x", b));
            return s.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
