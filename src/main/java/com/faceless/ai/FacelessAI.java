package com.faceless.ai;

import com.faceless.Faceless;
import com.faceless.config.FacelessConfig;
import com.faceless.haunt.Romance;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * His voice. With a Groq key he writes his own replies (in character, PG-13); without one, or if
 * anything goes wrong, he falls back to his hand-written lines. Replies always arrive on the server thread.
 */
public final class FacelessAI {
    private FacelessAI() {}

    /** Where his answer will appear; decides how long it may be. */
    public enum Channel {
        SIGN(56), CHAT(140), BOOK(400), PAGE(260), VOICE(140), NOTE(360);

        public final int maxChars;

        Channel(int maxChars) {
            this.maxChars = maxChars;
        }
    }

    public record Reply(String text, int affectionDelta) {}

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    private static final Map<UUID, Deque<String[]>> MEMORY = new HashMap<>();
    private static final Map<UUID, Long> LAST_CALL = new HashMap<>();
    private static volatile boolean warnedOnce;

    public static boolean enabled() {
        return !FacelessConfig.groqKey().isEmpty();
    }

    /**
     * Ask him to answer {@code message} from {@code player}. {@code onReply} runs on the server thread.
     * {@code author} is who wrote it (a friend writing at your shrine still counts for you).
     */
    public static void respond(ServerPlayer player, String author, Channel channel, String message, Consumer<Reply> onReply) {
        MinecraftServer server = player.getServer();
        String name = player.getGameProfile().getName();
        Romance.Tier tier = Romance.tier(player);
        String clean = message.replaceAll("\\s+", " ").trim();
        if (clean.length() > 600) clean = clean.substring(0, 600);

        final FallbackReplies.Context ctx = context(player, channel);

        // Real distress always gets the gentle, out-of-character answer, never an AI roll of the dice.
        if (FallbackReplies.isDistress(clean)) {
            onReply.accept(new Reply(FallbackReplies.GENTLE, 0));
            return;
        }

        long now = System.currentTimeMillis();
        Long last = LAST_CALL.get(player.getUUID());
        boolean rateLimited = last != null && now - last < 6000;
        if (!enabled() || rateLimited) {
            onReply.accept(fallback(clean, ctx, player));
            return;
        }
        LAST_CALL.put(player.getUUID(), now);

        final String text = clean;
        JsonObject body = buildRequest(player, name, author, tier, channel, text);
        HttpRequest request = HttpRequest.newBuilder(URI.create("https://api.groq.com/openai/v1/chat/completions"))
                .timeout(Duration.ofSeconds(20))
                .header("Authorization", "Bearer " + FacelessConfig.groqKey())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                .build();

        HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString()).whenComplete((response, error) -> {
            Reply reply;
            try {
                if (error != null) throw error;
                if (response.statusCode() != 200) {
                    throw new IllegalStateException("Groq answered HTTP " + response.statusCode() + ": "
                            + response.body().substring(0, Math.min(300, response.body().length())));
                }
                reply = parse(response.body(), channel);
            } catch (Throwable t) {
                if (!warnedOnce) {
                    warnedOnce = true;
                    Faceless.LOGGER.warn("Faceless AI: falling back to built-in replies ({})", t.getMessage());
                }
                reply = null;
            }
            final Reply result = reply;
            server.execute(() -> {
                Reply r = result != null ? result : fallback(text, ctx, player);
                // Whatever the AI thought of it, he never likes being sworn at.
                if (FallbackReplies.cussesAtHim(text)) r = new Reply(r.text(), Math.min(r.affectionDelta(), -4));
                else if (FallbackReplies.cusses(text)) r = new Reply(r.text(), Math.min(r.affectionDelta(), 0));
                remember(player.getUUID(), text, r.text());
                onReply.accept(r);
            });
        });
    }

    /**
     * Something he writes unprompted (a note slipped into a chest): {@code brief} tells him what he knows.
     * Without the AI (or if it fails) {@code fallback} writes it. {@code onText} runs on the server thread.
     */
    public static void compose(ServerPlayer player, Channel channel, String brief,
                               java.util.function.Supplier<String> fallback, Consumer<String> onText) {
        MinecraftServer server = player.getServer();
        long now = System.currentTimeMillis();
        Long last = LAST_CALL.get(player.getUUID());
        if (!enabled() || (last != null && now - last < 6000)) {
            onText.accept(fallback.get());
            return;
        }
        LAST_CALL.put(player.getUUID(), now);
        String name = player.getGameProfile().getName();
        JsonObject body = buildRequest(player, name, name, Romance.tier(player), channel, brief);
        HttpRequest request = HttpRequest.newBuilder(URI.create("https://api.groq.com/openai/v1/chat/completions"))
                .timeout(Duration.ofSeconds(20))
                .header("Authorization", "Bearer " + FacelessConfig.groqKey())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                .build();
        HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString()).whenComplete((response, error) -> {
            String text = null;
            try {
                if (error == null && response.statusCode() == 200) text = parse(response.body(), channel).text();
            } catch (RuntimeException ignored) {
                // his own words instead
            }
            final String result = text;
            server.execute(() -> onText.accept(result != null ? result : fallback.get()));
        });
    }

    private static Reply fallback(String message, FallbackReplies.Context ctx, ServerPlayer player) {
        var data = player.getData(com.faceless.registry.ModAttachments.HAUNT);
        if (data.proxy) {
            // His proxy: he answers like the one they work for.
            String line = com.faceless.haunt.ProxyTalk.reply(message, player, data);
            if (line != null) return new Reply(line, 0);
        }
        return FallbackReplies.respond(message, ctx, player.getRandom());
    }

    /** What he can see about you, for his hand-written answers. */
    public static FallbackReplies.Context context(ServerPlayer player, Channel channel) {
        var level = player.serverLevel();
        boolean overworld = level.dimension() == net.minecraft.world.level.Level.OVERWORLD;
        boolean sky = level.canSeeSky(player.blockPosition().above());
        java.util.List<String> friends = new java.util.ArrayList<>();
        for (ServerPlayer other : player.getServer().getPlayerList().getPlayers()) {
            if (other != player) friends.add(other.getGameProfile().getName());
        }
        return new FallbackReplies.Context(player.getUUID(), player.getGameProfile().getName(), Romance.tier(player), channel,
                overworld && !level.isDay(), overworld && sky && level.isRaining(), player.getHealth() <= 6f,
                isLight(player.getMainHandItem()) || isLight(player.getOffhandItem()),
                overworld && !sky && player.getY() < 50, friends);
    }

    private static boolean isLight(net.minecraft.world.item.ItemStack stack) {
        return stack.is(net.minecraft.world.item.Items.TORCH) || stack.is(net.minecraft.world.item.Items.SOUL_TORCH)
                || stack.is(net.minecraft.world.item.Items.LANTERN) || stack.is(net.minecraft.world.item.Items.SOUL_LANTERN)
                || stack.is(com.faceless.registry.ModItems.FLASHLIGHT.get());
    }

    private static JsonObject buildRequest(ServerPlayer player, String name, String author, Romance.Tier tier,
                                           Channel channel, String message) {
        String mood = switch (tier) {
            case HOSTILE -> "cold, menacing and hurt; you resent them for how they have treated you";
            case WARY -> "distant and watchful; you barely know them, and you are unsettling";
            case CURIOUS -> "curious and quietly fascinated by them; awkward, a little unsettling";
            case FOND -> "devoted, tender and clingy in a creepy way; you watch over them";
            case OBSESSED -> "utterly obsessed and possessive (yandere); sweet words with a frightening edge";
        };
        String persona = com.faceless.config.FacelessConfig.romance()
                ? "You have fallen for them. You speak in short, lowercase, eerie sentences, with no emoji. You are a "
                        + "creepy-sweet yandere: devoted, possessive and unsettling, never cartoonish."
                : "You do not love them and you never will; you are a hunter, and they are prey. You speak in short, "
                        + "lowercase, eerie, cold sentences, with no emoji. Menacing and patient, never cartoonish. "
                        + "Kindness from them does not move you.";
        String system = """
                You are "the Faceless", a tall, thin, faceless entity in a black suit who lives in the woods of a \
                Minecraft world. You stalk one player, %s. %s You never break character, except in one case: if the player expresses \
                real-life distress or thoughts of self-harm, gently step out of character and encourage them to reach \
                out to someone they trust or a helpline.
                People call you "Slender Man", "Slenderman" or "the Faceless"; answer to those names without fuss \
                and do not keep remarking on the name or saying you are "not a story". Answer what they actually said.
                Rules: keep everything PG-13. No sexual content, no graphic gore, no slurs, no real-world dangerous \
                instructions, and no demands for personal information. Never claim to be an AI.
                %s
                Your current feelings toward %s: %s.
                The message reached you as: %s. %s
                Reply with JSON only: {"reply": "<your answer, at most %d characters>", "affection": <integer -5 to 5, \
                how this message changes your feelings toward %s>}.
                """.formatted(name, persona, proxyContext(player), name, mood, describe(channel), author.equals(name) ? ""
                        : "It was written by their friend " + author + ", about or on behalf of " + name + ".",
                channel.maxChars, name);

        JsonArray messages = new JsonArray();
        messages.add(msg("system", system));
        Deque<String[]> history = MEMORY.get(player.getUUID());
        if (history != null) {
            for (String[] turn : history) {
                messages.add(msg("user", turn[0]));
                JsonObject past = new JsonObject();
                past.addProperty("reply", turn[1]);
                past.addProperty("affection", 0);
                messages.add(msg("assistant", past.toString()));
            }
        }
        messages.add(msg("user", message));

        JsonObject body = new JsonObject();
        body.addProperty("model", FacelessConfig.GROQ_MODEL.get());
        body.add("messages", messages);
        body.addProperty("temperature", 0.9);
        body.addProperty("max_tokens", 300);
        JsonObject format = new JsonObject();
        format.addProperty("type", "json_object");
        body.add("response_format", format);
        return body;
    }

    /** If they're his proxy: what that means, and what he's told them to do. */
    private static String proxyContext(ServerPlayer player) {
        var data = player.getData(com.faceless.registry.ModAttachments.HAUNT);
        if (!data.proxy) return "";
        String order = data.missionType.isEmpty() ? "nothing right now; they are waiting for your next order"
                : com.faceless.haunt.Proxy.orderFor(data) + " (" + data.missionProgress + " of " + data.missionGoal + " done)";
        return "They are your proxy: a human who wears your mask and does your work in the world. Speak to them as their master: "
                + "cold, demanding, possessive, sometimes approving, never romantic. What you have ordered them to do: " + order + ".";
    }

    private static String describe(Channel channel) {
        return switch (channel) {
            case SIGN -> "a sign they placed near the shrine you built them; you will answer on a sign of your own";
            case BOOK -> "a letter (book) they left in your shrine; you will write a letter back";
            case CHAT -> "something they said out loud (chat)";
            case VOICE -> "something they said out loud, which you overheard";
            case PAGE -> "a note; you will answer on a torn page nailed to a tree";
            case NOTE -> "nothing; they did not write to you. You are secretly writing a book to slip into a chest they are "
                    + "about to open, so they find it inside. The message below is your own notes on what you have seen";
        };
    }

    private static JsonObject msg(String role, String content) {
        JsonObject o = new JsonObject();
        o.addProperty("role", role);
        o.addProperty("content", content);
        return o;
    }

    private static Reply parse(String responseBody, Channel channel) {
        JsonObject root = JsonParser.parseString(responseBody).getAsJsonObject();
        String content = root.getAsJsonArray("choices").get(0).getAsJsonObject()
                .getAsJsonObject("message").get("content").getAsString();
        JsonObject json = JsonParser.parseString(content).getAsJsonObject();
        String text = json.get("reply").getAsString().trim();
        int delta = json.has("affection") ? json.get("affection").getAsInt() : 0;
        if (text.isEmpty()) throw new IllegalStateException("empty reply");
        if (text.length() > channel.maxChars) text = text.substring(0, channel.maxChars - 1).trim() + "…";
        return new Reply(text, Math.max(-5, Math.min(5, delta)));
    }

    private static void remember(UUID player, String said, String replied) {
        Deque<String[]> history = MEMORY.computeIfAbsent(player, k -> new ArrayDeque<>());
        history.addLast(new String[] {said, replied});
        while (history.size() > 6) history.removeFirst();
    }
}
