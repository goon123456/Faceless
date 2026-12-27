package com.faceless.ai;

import com.faceless.Faceless;
import com.faceless.haunt.Correspondence;
import com.faceless.haunt.Him;
import com.faceless.registry.ModAttachments;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerPlayer;

/**
 * He listens to what people call each other. When someone in voice chat calls a friend by their real name ("Tim, come
 * here"), he works out who was meant, and once he's heard it enough to be sure, that's what he calls them too. Working
 * out who a name belongs to takes the AI (a key to one of the services) and what was said as text (a speech-to-text key); without them he
 * only knows the names people tell him themselves.
 */
public final class Names {
    private Names() {}

    /** How sure he has to be (see {@link #vote}): heard clearly twice, or four times in a crowd. */
    public static final int SURE = 4;
    private static final Map<String, Map<UUID, Integer>> VOTES = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> ASKED = new ConcurrentHashMap<>();
    private static final Set<String> NOT_NAMES = Set.of("i", "i'm", "i'll", "i've", "i'd", "ok", "okay", "oh", "god", "jesus", "minecraft", "steve", "alex",
            "herobrine", "slenderman", "slender", "bro", "dude", "man", "guys", "mate", "yeah", "yes", "no", "hey", "hi", "hello", "wait", "what",
            "english", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday", "nether", "creeper", "enderman", "discord");

    /** A word in {@code text} that could be someone's name: capitalised mid-sentence, or said first and then a comma. */
    @Nullable
    public static String candidate(String text, List<String> usernames) {
        String[] words = text.trim().split("\\s+");
        boolean start = true;
        for (int i = 0; i < words.length; i++) {
            String raw = words[i];
            String w = raw.replaceAll("[^\\p{L}'-]", "");
            boolean ends = raw.endsWith(".") || raw.endsWith("!") || raw.endsWith("?");
            boolean vocative = start && raw.endsWith(",");
            boolean named = w.length() >= 2 && w.length() <= 15 && Character.isUpperCase(w.charAt(0)) && w.substring(1).equals(w.substring(1).toLowerCase(Locale.ROOT));
            if (named && (!start || vocative) && !NOT_NAMES.contains(w.toLowerCase(Locale.ROOT))) {
                boolean username = false;
                String bare = raw.replaceAll("[.,!?;:\"]", "");
                for (String u : usernames) {
                    if (u.equalsIgnoreCase(bare) || u.replaceAll("[^\\p{L}]", "").equalsIgnoreCase(w)) username = true;
                }
                if (bare.matches(".*[0-9_].*")) username = true; // (letters and numbers: a username of someone's)
                if (!username) return w;
            }
            start = ends;
        }
        return null;
    }

    /**
     * {@code speaker} said {@code text} where others could hear. If it might have a name in it, the AI is asked whose
     * (at most once every 20 seconds for each speaker).
     */
    public static void overheard(ServerPlayer speaker, String text) {
        if (!FacelessAI.enabled()) return;
        List<ServerPlayer> others = new ArrayList<>();
        for (ServerPlayer p : speaker.serverLevel().players()) {
            if (p != speaker && !p.isSpectator() && p.distanceToSqr(speaker) < 64 * 64) others.add(p);
        }
        if (others.isEmpty() || others.size() > 6) return;
        List<String> usernames = new ArrayList<>();
        usernames.add(speaker.getGameProfile().getName());
        for (ServerPlayer p : others) usernames.add(p.getGameProfile().getName());
        if (candidate(text, usernames) == null) return;
        long ms = System.currentTimeMillis();
        Long last = ASKED.get(speaker.getUUID());
        if (last != null && ms - last < 20_000) return;
        ASKED.put(speaker.getUUID(), ms);

        StringBuilder who = new StringBuilder();
        for (ServerPlayer p : others) who.append(who.length() > 0 ? ", " : "").append(p.getGameProfile().getName());
        JsonArray messages = new JsonArray();
        JsonObject sys = new JsonObject();
        sys.addProperty("role", "system");
        sys.addProperty("content", """
                Friends are playing Minecraft together and talking over voice chat. You are given one thing one of them said, \
                the speaker's username, and the usernames of the others who could hear. Decide whether the speaker called or \
                talked about ONE OF THE OTHERS using that person's real first name or nickname (not their username, not a \
                game character, mob, celebrity, pet or place). If only one other person is listening and the speaker addresses \
                someone by name, it is that person. If you cannot tell who was meant, leave "player" empty but still give the name.
                Answer with JSON only: {"name": "<the real name used, or empty>", "player": "<the username it belongs to, or empty>"}""");
        messages.add(sys);
        JsonObject user = new JsonObject();
        user.addProperty("role", "user");
        user.addProperty("content", "Speaker: " + usernames.get(0) + "\nOthers listening: " + who + "\nSaid: \"" + text + "\"");
        messages.add(user);
        JsonObject body = new JsonObject();
        body.add("messages", messages);
        body.addProperty("temperature", 0);
        body.addProperty("max_tokens", 120);
        JsonObject format = new JsonObject();
        format.addProperty("type", "json_object");
        body.add("response_format", format);
        UUID speakerId = speaker.getUUID();
        var server = speaker.getServer();
        Online.chat(body, 12, true).whenComplete((content, error) -> {
            if (error != null || content == null) return;
            server.execute(() -> {
                try {
                    String c = content.trim();
                    JsonObject json = JsonParser.parseString(c.substring(c.indexOf('{'), c.lastIndexOf('}') + 1)).getAsJsonObject();
                    String name = json.has("name") ? json.get("name").getAsString().trim() : "";
                    String player = json.has("player") ? json.get("player").getAsString().trim() : "";
                    ServerPlayer from = server.getPlayerList().getPlayer(speakerId);
                    if (from != null) decided(from, text, name, player);
                } catch (RuntimeException e) {
                    Faceless.LOGGER.debug("Names: couldn't read the answer ({})", e.toString());
                }
            });
        });
    }

    /** The AI's answer: {@code name} was used, for {@code player} (or it couldn't tell: then anyone listening, a little). */
    static void decided(ServerPlayer speaker, String text, String name, String player) {
        if (!name.matches("[\\p{L}'-]{2,15}") || !text.toLowerCase(Locale.ROOT).contains(name.toLowerCase(Locale.ROOT))) return;
        List<ServerPlayer> others = new ArrayList<>();
        for (ServerPlayer p : speaker.serverLevel().players()) {
            if (p != speaker && !p.isSpectator() && p.distanceToSqr(speaker) < 64 * 64) others.add(p);
        }
        for (ServerPlayer p : others) {
            if (p.getGameProfile().getName().equalsIgnoreCase(name)) return; // (that's just their username)
            boolean meant = p.getGameProfile().getName().equalsIgnoreCase(player);
            int weight = meant || others.size() == 1 ? 2 : player.isEmpty() ? 1 : 0;
            if (weight > 0 && vote(p.getUUID(), name, weight)) learned(p, name);
        }
    }

    /**
     * One more time {@code name} was heard, maybe for {@code who}. True once he's sure it's theirs: {@link #SURE} or
     * more, and clearly ahead of anyone else it might belong to.
     */
    public static boolean vote(UUID who, String name, int weight) {
        Map<UUID, Integer> votes = VOTES.computeIfAbsent(name.toLowerCase(Locale.ROOT), k -> new HashMap<>());
        synchronized (votes) {
            int mine = votes.merge(who, weight, Integer::sum), next = 0;
            for (var e : votes.entrySet()) if (!e.getKey().equals(who)) next = Math.max(next, e.getValue());
            return mine >= SURE && mine >= next + 2;
        }
    }

    public static void forgetVotes() {
        VOTES.clear();
        ASKED.clear();
    }

    private static void learned(ServerPlayer player, String name) {
        String nice = name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1).toLowerCase(Locale.ROOT);
        if (nice.equalsIgnoreCase(Memories.realName(player))) return;
        Memories.keepRealName(player, nice.toLowerCase(Locale.ROOT));
        Events.note(player, "real_name", "you overheard their friends call them " + nice + ", their real name");
        var data = player.getData(ModAttachments.HAUNT);
        long now = player.getServer().overworld().getGameTime();
        // some time later, when it's quiet, he lets them know he knows
        if (Correspondence.hasShownHimself(data, now) && !data.proxy) {
            Correspondence.later(player, 20 * (60 + player.getRandom().nextInt(120)), p -> Him.whisper(p,
                    p.getRandom().nextBoolean() ? nice.toLowerCase(Locale.ROOT) + "." : nice.toLowerCase(Locale.ROOT) + ". that's what they call you."));
        }
    }
}
