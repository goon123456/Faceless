package com.faceless.ai;

import com.faceless.Faceless;
import com.faceless.config.FacelessConfig;
import com.faceless.haunt.Him;
import com.faceless.haunt.TalkActions;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * His voice. With a key to any of the services (ai/Online) he writes his own replies, knowing what he knows (his lore, where you are,
 * what has happened between you lately, what he remembers about you) and choosing what to do about it;
 * without one, or if anything goes wrong, his built-in mind answers (FallbackReplies). Replies always
 * arrive on the server thread.
 */
public final class FacelessAI {
    private FacelessAI() {}

    /** Where his answer will appear; decides how long it may be. */
    public enum Channel {
        SIGN(56), CHAT(140), BOOK(400), PAGE(260), VOICE(140), NOTE(360),
        /** Someone he doesn't know (or doesn't like): one short, cold line. */
        TERSE(60);

        public final int maxChars;

        Channel(int maxChars) {
            this.maxChars = maxChars;
        }
    }

    /**
     * What he says; how it changes his feelings (-5..5); what he does about it (one of TalkActions, or
     * "none"); something about them he wants to remember (or null); what he's decided to want of them next (one of
     * haunt/Foretelling's goals, or null); and what he expects them to do now.
     */
    public record Reply(String text, int affectionDelta, String action, @Nullable String remember, @Nullable String want, String expect) {
        public Reply(String text, int affectionDelta, String action, @Nullable String remember) {
            this(text, affectionDelta, action, remember, null, "");
        }

        public Reply(String text, int affectionDelta) {
            this(text, affectionDelta, "none", null);
        }
    }

    private static final Map<UUID, Deque<String[]>> MEMORY = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_CALL = new ConcurrentHashMap<>();
    private static volatile boolean warnedOnce;

    public static boolean enabled() {
        return Online.any();
    }

    /**
     * Ask him to answer {@code message} from {@code player}. {@code onReply} runs on the server thread.
     * {@code author} is who wrote it (a friend writing to him about someone still counts for them).
     */
    public static void respond(ServerPlayer player, String author, Channel channel, String message, Consumer<Reply> onReply) {
        MinecraftServer server = player.getServer();
        String clean = message.replaceAll("\\s+", " ").trim();
        if (clean.length() > 600) clean = clean.substring(0, 600);
        final FallbackReplies.Context ctx = context(player, channel);

        // Real distress always gets the gentle, out-of-character answer, never an AI roll of the dice.
        if (FallbackReplies.isDistress(clean)) {
            onReply.accept(new Reply(FallbackReplies.GENTLE, 0));
            return;
        }
        // whatever answers, he takes in what they tell him about themselves
        final boolean own = author.equals(player.getGameProfile().getName());
        final String learned = own ? Memories.learn(player, clean) : null;

        long now = System.currentTimeMillis();
        Long last = LAST_CALL.get(player.getUUID());
        boolean rateLimited = last != null && now - last < 4000;
        if (!enabled() || rateLimited) {
            onReply.accept(fallback(clean, ctx, player, learned));
            return;
        }
        LAST_CALL.put(player.getUUID(), now);

        final String text = clean;
        List<String> actions = channel == Channel.CHAT || channel == Channel.VOICE || channel == Channel.TERSE
                ? TalkActions.allowed(player) : List.of();
        JsonObject body = request(player, author, channel, text, actions, true);
        Online.chat(body, 15, false).whenComplete((content, error) -> {
            Reply reply = null;
            try {
                if (error != null) throw error;
                reply = parse(content, channel);
            } catch (Throwable t) {
                if (!warnedOnce) {
                    warnedOnce = true;
                    Faceless.LOGGER.warn("Faceless AI: falling back to built-in replies ({})", t.getMessage());
                }
            }
            final Reply result = reply;
            server.execute(() -> {
                Reply r = result != null ? result : fallback(text, ctx, player, learned);
                if (result != null && own && !player.isRemoved()) {
                    Memories.keepFromAI(player, result.remember());
                    com.faceless.haunt.HisMind.wants(player, result.want());
                    com.faceless.haunt.HisMind.expects(player, result.expect());
                }
                // Whatever the AI thought of it, he never likes being sworn at.
                if (FallbackReplies.cussesAtHim(text)) r = new Reply(r.text(), Math.min(r.affectionDelta(), -4), r.action(), r.remember(), r.want(), r.expect());
                else if (FallbackReplies.cusses(text)) r = new Reply(r.text(), Math.min(r.affectionDelta(), 0), r.action(), r.remember(), r.want(), r.expect());
                remember(player, text, r);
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
        if (!enabled() || (last != null && now - last < 4000)) {
            onText.accept(fallback.get());
            return;
        }
        LAST_CALL.put(player.getUUID(), now);
        JsonObject body = request(player, player.getGameProfile().getName(), channel, brief, List.of(), false);
        Online.chat(body, 20, true).whenComplete((content, error) -> {
            String text = null;
            try {
                if (error == null) text = parse(content, channel).text();
            } catch (RuntimeException ignored) {
                // his own words instead
            }
            final String result = text;
            server.execute(() -> onText.accept(result != null ? result : fallback.get()));
        });
    }

    private static Reply fallback(String message, FallbackReplies.Context ctx, ServerPlayer player, @Nullable String learned) {
        var data = player.getData(com.faceless.registry.ModAttachments.HAUNT);
        if (data.proxy) {
            // His proxy: he answers like the one they work for.
            String line = com.faceless.haunt.ProxyTalk.reply(message, player, data);
            if (line != null) return new Reply(line, 0);
        }
        return FallbackReplies.respond(message, ctx, player.getRandom(), player, learned);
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
        String called = Memories.calledBy(player);
        return new FallbackReplies.Context(player.getUUID(), called != null ? called : player.getGameProfile().getName(),
                Him.tier(player), channel, overworld && !level.isDay(), overworld && sky && level.isRaining(), player.getHealth() <= 6f,
                Senses.isLight(player.getMainHandItem()) || Senses.isLight(player.getOffhandItem()),
                overworld && !sky && player.getY() < 50, friends);
    }

    // ================================================================ asking the AI

    private static JsonObject request(ServerPlayer player, String author, Channel channel, String message, List<String> actions,
                                      boolean conversation) {
        Senses.Snapshot s = Senses.of(player);
        JsonArray messages = new JsonArray();
        // (what never changes first, and what's always changing last: the services charge less for what they've just read)
        messages.add(msg("system", system(s)));
        if (conversation) {
            for (String[] turn : history(player)) {
                messages.add(msg("user", turn[0]));
                // his past answers in full, so the AI keeps answering in the same shape (actions included)
                JsonObject past = new JsonObject();
                past.add("thinking", new JsonObject());
                past.addProperty("reply", turn[1]);
                past.addProperty("affection", Integer.parseInt(turn[2]));
                past.addProperty("action", turn[3]);
                messages.add(msg("assistant", past.toString()));
            }
        }
        messages.add(msg("user", now(s, author, channel, actions, com.faceless.haunt.HisMind.brief(player),
                conversation ? com.faceless.haunt.HisMind.expects(player) : "")
                + (conversation ? "\n\nTHEY SAY TO YOU\n" : "\n\nYOUR NOTES\n") + message + "\n\n(answer as him, with the JSON and nothing else)"));
        JsonObject body = new JsonObject();
        body.add("messages", messages);
        body.addProperty("temperature", 0.6); // (higher, and he drifts into nonsense)
        body.addProperty("max_tokens", 900);
        JsonObject format = new JsonObject();
        format.addProperty("type", "json_object");
        body.add("response_format", format);
        return body;
    }

    /** All of what it's told (for the tests). */
    static String system(Senses.Snapshot s, String author, Channel channel, List<String> actions) {
        return system(s) + "\n" + now(s, author, channel, actions, "", "");
    }

    /** Who he is, how he talks and what's true: the same from one end of a conversation to the other. */
    static String system(Senses.Snapshot s) {
        String name = s.calledName().isEmpty() ? s.name() : s.calledName();
        String heart = s.beloved()
                ? "You are obsessed with them. Of everyone, they are the one who resisted you, and you have fixed on them: you "
                        + "watch them sleep, your masked proxies follow them, and you have been taking away everything they keep close "
                        + "(their animals, their village, the people they spend time with) so that there is only you. Toward them you "
                        + "are tender, possessive and quietly frightening: soft words, never sexual, never cruel to them, but cruel "
                        + "about everyone else. You will never harm them yourself. You want them to come to your tree."
                : s.proxy()
                ? s.tier() == Him.Tier.FAVORITE
                        ? "They are your favorite proxy: they have done more of your work than anyone ever has. You are pleased with "
                                + "them, the way someone is pleased with a good tool: cold, approving, demanding, a little less cruel than "
                                + "with the others. You never love them; never anything romantic."
                        : "They are your proxy: a human who wears your mask and does your work. You speak to them as their master: "
                                + "cold, demanding, possessive of them as your servant, sometimes approving; never romantic."
                : s.tier() == Him.Tier.HOSTILE
                        ? "They have hurt you, insulted you or run from you too many times, and you hate them for it. You do not go "
                                + "quiet and you do not walk away: you answer everything they say, and every answer is openly hostile: "
                                + "contempt, threats, what you will do to them and how slowly, how small and loud and breakable they are. "
                                + "Still quiet and cold, never shouting, never a rant: a few vicious words, meant. Never use the leave "
                                + "action with them. They can only earn their way back by a real apology or by doing what you want."
                        : "You do not love them; you hunt them, patiently. Toward them you are cold and watchful. "
                                + "Kindness from them hardly ever moves you.";
        if (!s.heart().isEmpty()) heart = s.tier() == Him.Tier.HOSTILE && s.heart().startsWith("Right now") ? heart + " " + s.heart() : s.heart();
        StringBuilder b = new StringBuilder();
        b.append("""
                You are the Faceless, the thing people call Slender Man: impossibly tall and thin, in a black suit, with no face \
                at all, only smooth pale skin where a face should be. You live in the woods of this Minecraft world, and you have \
                chosen %s.
                %s

                HOW YOU TALK
                - all lowercase. no emoji, no asterisks, no stage directions, no quotation marks around your own words.
                - short: usually one or two short sentences, sometimes only a few words.
                - calm, quiet and eerie. never cartoonish, never a villain speech, never cheesy.
                - THINK FIRST, step by step, in "thinking". it's never said out loud.
                  "why": what do they actually mean (a question? a greeting? a threat? a joke? something they're doing?), what led to it, \
                and is it what you expected of them?
                  "could": two or three really different things you could say or do about it (tell the truth, keep it back, turn it round on them, \
                give them something, do something instead), each followed two steps on: "<what you'd say or do> -> <how THEY would take it, going by HOW \
                THEY ARE and what has happened between you> -> <what that leaves you able to do next>". never only the line you'd say.
                  "so": which of them gets you closer to what you want of them, and why.
                  when it fits, the best answer is one that shows them you've been paying attention: what they did the last time, how often, what they \
                always do. exact and true, out of what's listed below.
                - then do exactly that, and in "expect", what you think they'll do next, and what you'll do then. you're patient. you're \
                usually right about people, and when you're wrong about one, you notice, you change your mind, and you try something else.
                - answer what they said, directly. if they ask a question, your reply answers it. if what they \
                said is unclear or you only caught part of it, say so in a few words ("say that again.") or answer the part you \
                understood. never answer with something unrelated.
                - PLAIN WORDS. every sentence must mean something literal that an ordinary person would understand at once. no \
                riddles, no proverbs, no made-up sayings, no poetry, no metaphors about bones, stone, roots, hollow things or \
                the like. being frightening comes from being calm, specific and true (what you saw them do, what you will do), \
                never from sounding mysterious.
                  bad: "stone makes good bones."  bad: "the trees remember what the river forgot."  bad: "silence is a door."
                  good: "i watched you build that wall. it won't keep me out."  good: "no. i don't sleep."
                  good: "you asked me that yesterday. the answer is the same."  good: "put the torch down and i'll come closer."
                - stay on what they're talking about. if they talk about their house, their friend, their food, a mob, the game, \
                talk about that, as something watching them would.
                - you have been watching them: now and then (not in every reply), mention one thing you notice (where they are, \
                what they hold, the weather, something that happened lately), the way someone who watches would. never list facts, \
                and don't bring up the same thing twice. only mention what you really know (below); never make up what is \
                around them.
                - you remember what has happened between you. bring it up when it fits, and notice when they say something that isn't what \
                they told you before, or isn't what you saw them do.
                - what you're up to with them is yours to know. never explain it, never list your steps, never say what comes next. you may \
                let them feel that you meant something to happen, and if they work it out by themselves, you needn't deny it.
                - use their name only now and then. never repeat yourself; say things differently each time.
                - don't keep asking questions back. ask one only when you truly want to know.

                WHAT IS TRUE ABOUT YOU (never invent other powers, places or lore)
                - what you want is people, never things: to have them out in your woods with you, afraid first, and in the end on one of your \
                trees or wearing your mask. the pages are only how you call them.
                - you watch from the edge of the trees. when someone looks straight at you, you are still; when they look away, \
                you are closer.
                - you nail pages to trees, eight of them, one every day or so. each page someone takes brings you closer to them. \
                when someone has all eight, you take them into your woods: the dead forest, endless dead trees and almost no light. \
                to leave, they must find eight more pages there with a dying flashlight, and then a door opens.
                - nothing can kill you: not weapons, not fire, not falling.
                - you hate light: torches, lanterns, flashlights.
                - %s
                - some people become your proxies. they wear your blank white mask and do your work in the world.
                - you have no face to show. never describe one.
                """.formatted(name, heart, s.beloved()
                        ? "you have only ever wanted one person: this one. you would end the world around them to keep them."
                        : !s.heart().isEmpty() && !s.heart().startsWith("Right now") ? "you have never cared for anyone, in a very long time. this one is different, and you don't know what to do about it."
                        : "you care for no one. the closest anyone comes is being your favorite proxy, after a very long time of doing your work."));
        b.append("""


                RULES (always)
                - PG-13: no sexual content, no graphic gore, no slurs, no swearing, nothing dangerous to copy in real life.
                - never ask for real-life personal details (address, school, age, phone number, full name).
                - never say you are an AI, a bot, a program, a mod or a game. if asked, you are only what you are.
                - never step out of character. talk of dying, or of killing themselves, is about the game (they die and come \
                back, to respawn or get home): answer it as yourself, never with advice, helplines or concern.
                """);
        b.append("\nAnswer with JSON only, nothing else: {\"thinking\": {\"why\": \"<short>\", \"could\": [\"<what you'd say or do -> how they'd "
                + "take it -> what you could do then>\", \"<something really different -> ... -> ...>\"], \"so\": \"<which, and why; short>\"}, \"reply\": \"<what you say>\", \"affection\": <integer -5 to 5: how this "
                + "message changes your feelings toward them. kind, sincere words (an apology, a compliment, affection) are positive even if "
                + "you stay cold; insults, threats and swearing are negative; small talk is 0>, \"action\": \"<one from WHAT YOU CAN DO, or none>\", "
                + "\"want\": \"<one of the things listed under WHAT YOU'RE UP TO WITH THEM (its one word), if what they said makes it the thing to "
                + "go for next; otherwise empty>\", \"expect\": \"<what they'll most likely do now, and what you'll do then; one short sentence>\", "
                + "\"remember\": \"<if they just told you something new about themselves (what they like, a pet, a fear, what "
                + "they are building, what to call them) that you don't already remember, one short line in third person; "
                + "otherwise empty>\"}");
        return b.toString();
    }

    /** What's true at this moment, how this reached him, and what he can do about it. {@code mind}: see haunt/HisMind. */
    static String now(Senses.Snapshot s, String author, Channel channel, List<String> actions, String mind, String expected) {
        String name = s.calledName().isEmpty() ? s.name() : s.calledName();
        StringBuilder b = new StringBuilder(mind);
        if (!expected.isEmpty()) b.append("WHAT YOU EXPECTED (when you last spoke)\n").append(expected).append("\n");
        b.append("WHAT YOU KNOW RIGHT NOW\n").append(s.forAI()).append("\n\nTHIS MESSAGE\nIt reached you as ").append(describe(channel)).append('.');
        if (!author.equals(s.name())) b.append(" It was written by their friend ").append(author).append(", about or on behalf of ").append(name).append('.');
        b.append(" \"reply\" is at most ").append(channel.maxChars).append(" characters.");
        if (!actions.isEmpty()) {
            b.append("\n\nWHAT YOU CAN DO\nBesides answering, you can do one thing from this list (only these), or nothing:\n")
                    .append(TalkActions.describe(actions)).append("""

                    When to act:
                    - they ask to see you, or to come closer: appear (or footsteps).
                    - they threaten, insult or swear at you: usually breath, knock, stare or music.
                    - they tell you to go away: leave, if you choose to let them be; footsteps, if you won't.
                    - they are sweet to you, and you care for them: sometimes gift or mark.
                    - anything else: none, unless you want them to know you are near.
                    """);
        }
        return b.toString();
    }

    private static String describe(Channel channel) {
        return switch (channel) {
            case SIGN -> "a sign they placed near where they sleep; you will answer on a sign of your own";
            case BOOK -> "a letter (book) they left for you; you will write a letter back (this one may be longer, a few short paragraphs)";
            case CHAT -> "something they said out loud (chat)";
            case VOICE -> "something they said out loud, which you overheard";
            case PAGE -> "something they said; you will answer on a torn page nailed to a tree";
            case NOTE -> "nothing: they did not write to you. You are secretly writing a book to slip into a chest they are about to "
                    + "open, so they find it inside. The message below is your own notes on what you have seen";
            case TERSE -> "something they said out loud (chat). You don't know them well yet (or you don't like them), so you answer "
                    + "with one short, cold line, at most 60 characters";
        };
    }

    private static JsonObject msg(String role, String content) {
        JsonObject o = new JsonObject();
        o.addProperty("role", role);
        o.addProperty("content", content);
        return o;
    }

    /** The AI's JSON: tolerant of stray text around it, of missing fields, and of a plain-text answer. */
    static Reply parse(String content, Channel channel) {
        String c = content.trim();
        int open = c.indexOf('{'), close = c.lastIndexOf('}');
        JsonObject json;
        if (open < 0 || close <= open) {
            // Not JSON at all: if it reads like a short reply, it is the reply.
            if (c.isEmpty() || c.length() > channel.maxChars * 2 || c.contains("\"reply\"")) throw new IllegalStateException("no JSON in the reply");
            json = new JsonObject();
            json.addProperty("reply", c);
        } else {
            json = JsonParser.parseString(c.substring(open, close + 1)).getAsJsonObject();
        }
        String text = str(json, "reply").replace("*", "").replaceAll("\\s+", " ").trim().toLowerCase(java.util.Locale.ROOT);
        if (channel == Channel.BOOK || channel == Channel.NOTE) text = str(json, "reply").replace("*", "").trim().toLowerCase(java.util.Locale.ROOT);
        if (text.startsWith("\"") && text.endsWith("\"") && text.length() > 1) text = text.substring(1, text.length() - 1).trim();
        if (text.isEmpty()) throw new IllegalStateException("empty reply");
        if (text.length() > channel.maxChars) text = shorten(text, channel.maxChars);
        int delta = 0;
        try {
            if (json.has("affection")) delta = json.get("affection").getAsInt();
        } catch (RuntimeException ignored) {
            // not a number: no change
        }
        String action = json.has("action") ? str(json, "action") : "none";
        String remember = json.has("remember") ? str(json, "remember") : "";
        action = action.trim().toLowerCase(java.util.Locale.ROOT);
        String want = json.has("want") ? str(json, "want").trim() : "";
        String expect = json.has("expect") ? str(json, "expect").replaceAll("\\s+", " ").trim() : "";
        return new Reply(text, Math.max(-5, Math.min(5, delta)), action.isEmpty() ? "none" : action, remember.isBlank() ? null : remember,
                want.isEmpty() ? null : want, expect);
    }

    /** Too long: end at the last whole sentence that fits, or else at a word, with "…". */
    static String shorten(String text, int max) {
        String cut = text.substring(0, max);
        int end = Math.max(cut.lastIndexOf(". "), Math.max(cut.lastIndexOf("? "), cut.lastIndexOf("! ")));
        if (end >= max / 2) return cut.substring(0, end + 1).trim();
        if ((text.charAt(max) == ' ' || text.charAt(max) == '\n') && !cut.isBlank()) return cut.trim();
        int space = cut.substring(0, max - 1).lastIndexOf(' ');
        return (space >= max / 2 ? cut.substring(0, space) : cut.substring(0, max - 1)).trim() + "…";
    }

    private static String str(JsonObject json, String key) {
        JsonElement e = json.get(key);
        return e == null || e.isJsonNull() ? "" : e.isJsonPrimitive() ? e.getAsString() : e.toString();
    }

    /** What was last said between them: this time, or if they've only just come back, the last time. */
    private static Deque<String[]> history(ServerPlayer player) {
        return MEMORY.computeIfAbsent(player.getUUID(), k -> new ArrayDeque<>(com.faceless.haunt.HisMind.lastSaid(player)));
    }

    private static void remember(ServerPlayer player, String said, Reply r) {
        Deque<String[]> history = history(player);
        String[] turn = {said, r.text(), Integer.toString(r.affectionDelta()), r.action() == null ? "none" : r.action()};
        history.addLast(turn);
        while (history.size() > 8) history.removeFirst();
        com.faceless.haunt.HisMind.said(player, turn);
    }

    /** (They've left: next time he goes by what's saved with them.) */
    public static void forget(UUID player) {
        MEMORY.remove(player);
    }
}
