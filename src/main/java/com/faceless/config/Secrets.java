package com.faceless.config;

import com.faceless.Faceless;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/**
 * The keys to the online services (ChatGPT, a free one, Groq, AssemblyAI), kept like passwords. They are not in the config file,
 * which anyone handed the pack could open: they live with the world (the server's own save, which players never get),
 * scrambled, and nothing ever shows them again once they've been typed in. Only whether each is set is ever told to
 * anyone, and only to the server's operators.
 *
 * <p>A key still found in the config file (from before, or typed there by hand) is moved in here the next time the
 * world starts, and wiped from the file. The scrambling keeps a key from being read by someone glancing through the
 * save's files; it is not protection against someone who has both the save and this mod's code.
 */
public final class Secrets extends SavedData {
    public static final String GROQ = "groq", OPENAI = "openai", FREE = "free", ASSEMBLY = "assembly";
    private static final String[] ALL = {GROQ, OPENAI, FREE, ASSEMBLY};
    private static final byte[] PEPPER = "ambientwoods.keys.v1/not-a-secret-on-its-own".getBytes(StandardCharsets.UTF_8);
    /** What the running server uses (empty until a world's started). */
    private static final Map<String, String> LIVE = new ConcurrentHashMap<>();
    private static volatile Secrets store;
    private final Map<String, String> sealed = new ConcurrentHashMap<>();

    /** The key for {@code which}, or "" if there isn't one. */
    public static String get(String which) {
        return LIVE.getOrDefault(which, "");
    }

    public static boolean has(String which) {
        return !get(which).isEmpty();
    }

    /** Sets (or, given nothing, forgets) the key for {@code which}. Kept with the world. */
    public static void set(String which, String value) {
        String v = value == null ? "" : value.trim();
        if (v.isEmpty()) LIVE.remove(which);
        else LIVE.put(which, v);
        Secrets s = store;
        if (s == null) return;
        if (v.isEmpty()) s.sealed.remove(which);
        else s.sealed.put(which, seal(v));
        s.setDirty();
    }

    public static void onStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        LIVE.clear();
        Secrets s = server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Secrets::new, Secrets::load, null), "ambientwoods_keys");
        store = s;
        for (String which : ALL) {
            String sealedKey = s.sealed.get(which);
            String plain = sealedKey == null ? "" : open(sealedKey);
            if (!plain.isEmpty()) LIVE.put(which, plain);
        }
        // anything left lying in the config file: taken in, and wiped from there
        if (FacelessConfig.SPEC.isLoaded()) {
            boolean moved = false;
            moved |= takeIn(GROQ, FacelessConfig.GROQ_API_KEY);
            moved |= takeIn(OPENAI, FacelessConfig.OPENAI_API_KEY);
            moved |= takeIn(FREE, FacelessConfig.FREE_API_KEY);
            moved |= takeIn(ASSEMBLY, FacelessConfig.ASSEMBLYAI_API_KEY);
            if (moved) {
                FacelessConfig.SPEC.save();
                Faceless.LOGGER.info("Service keys found in the config file were moved into the world's protected store and removed from the file.");
            }
        }
        com.faceless.ai.Online.warm();
    }

    private static boolean takeIn(String which, net.neoforged.neoforge.common.ModConfigSpec.ConfigValue<String> inFile) {
        String v = inFile.get() == null ? "" : inFile.get().trim();
        if (v.isEmpty()) return false;
        set(which, v);
        inFile.set("");
        return true;
    }

    public static void onStopped(ServerStoppedEvent event) {
        LIVE.clear();
        store = null;
    }

    private static Secrets load(CompoundTag tag, HolderLookup.Provider provider) {
        Secrets s = new Secrets();
        for (String which : ALL) if (tag.contains(which)) s.sealed.put(which, tag.getString(which));
        return s;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        sealed.forEach(tag::putString);
        return tag;
    }

    // ---- scrambling

    private static SecretKeySpec key() throws java.security.GeneralSecurityException {
        return new SecretKeySpec(java.security.MessageDigest.getInstance("SHA-256").digest(PEPPER), "AES");
    }

    static String seal(String plain) {
        try {
            byte[] iv = new byte[12];
            new SecureRandom().nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key(), new GCMParameterSpec(128, iv));
            byte[] out = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] both = new byte[iv.length + out.length];
            System.arraycopy(iv, 0, both, 0, iv.length);
            System.arraycopy(out, 0, both, iv.length, out.length);
            return Base64.getEncoder().encodeToString(both);
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    static String open(String sealedKey) {
        try {
            byte[] both = Base64.getDecoder().decode(sealedKey);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, both, 0, 12));
            return new String(c.doFinal(both, 12, both.length - 12), StandardCharsets.UTF_8);
        } catch (java.security.GeneralSecurityException | RuntimeException e) {
            return "";
        }
    }

    /** (For the tests.) */
    public static boolean roundTrips(String plain) {
        String s = seal(plain);
        return !s.contains(plain) && plain.equals(open(s));
    }
}
