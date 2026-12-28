package com.faceless.village;

import com.faceless.ai.FacelessAI;
import com.faceless.ai.FallbackReplies;
import com.faceless.ai.Online;
import com.faceless.haunt.HauntData;
import com.faceless.registry.ModAttachments;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.npc.Villager;

/**
 * Typing to a villager. With an AI key set (the same one he uses), they answer as themselves: their name, their job and
 * temper, how frightened the village is, what they know about you. Without one (or if it doesn't answer in time) they
 * answer for themselves (see {@link VillagerSmallTalk}): what you asked about, by how frightened they are.
 */
final class VillagerChat {
    private VillagerChat() {}

    /** The last few things said between each player and the villager they're talking to ("You: ...", "Name: ..."). */
    private static final Map<UUID, Deque<String>> LOG = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST = new ConcurrentHashMap<>();
    /** The last thing a villager answered each player, so they don't say the same line twice running. */
    private static final Map<UUID, String> SAID = new ConcurrentHashMap<>();

    static void forget(UUID player) {
        LOG.remove(player);
        LAST.remove(player);
        SAID.remove(player);
    }

    /** Remembers {@code line} in the conversation (cleared when you start talking to someone else). */
    static void note(ServerPlayer p, String who, String line) {
        Deque<String> log = LOG.computeIfAbsent(p.getUUID(), k -> new ArrayDeque<>());
        log.addLast(who + ": " + line);
        while (log.size() > 10) log.removeFirst();
    }

    /** {@code p} typed {@code message} to {@code v}: their answer comes to {@code answer}, on the server thread. */
    static void said(ServerPlayer p, Villager v, VillagerSoul s, String message, Consumer<String> answer) {
        String clean = message.replaceAll("\\s+", " ").trim();
        if (clean.length() > 200) clean = clean.substring(0, 200);
        // real distress gets the same gentle, out-of-character answer he gives, never an AI's guess
        if (FallbackReplies.isDistress(clean)) {
            answer.accept(FallbackReplies.GENTLE);
            return;
        }
        int mood = Villagers.mood(p);
        Bloodshed.Tone tone = Bloodshed.tone(clean);
        Bloodshed.View view = Bloodshed.view(p, v, s);
        String own = Bloodshed.answer(p, v, s, tone, view);
        String fallback = own != null ? own : fallback(clean, mood, s.name, Villagers.jobWord(v), SAID.getOrDefault(p.getUUID(), ""), p.getRandom());
        long now = System.currentTimeMillis();
        Long last = LAST.get(p.getUUID());
        if (!FacelessAI.enabled() || last != null && now - last < 1500) {
            keep(p, s, clean);
            note(p, "You", clean);
            note(p, s.name, fallback);
            SAID.put(p.getUUID(), fallback);
            answer.accept(fallback);
            return;
        }
        LAST.put(p.getUUID(), now);
        String system = persona(p, v, s, mood, tone, view);
        Deque<String> log = LOG.getOrDefault(p.getUUID(), new ArrayDeque<>());
        String user = (log.isEmpty() ? "" : "The conversation so far:\n" + String.join("\n", log) + "\n\n")
                + p.getGameProfile().getName() + " says: " + clean;
        note(p, "You", clean);
        keep(p, s, clean);
        final String said = clean;
        Online.ask(system, user, 0.7, 200).whenComplete((text, error) -> p.getServer().execute(() -> {
            String reply = error != null || text == null ? "" : tidy(text);
            if (reply.isEmpty() || reply.length() > 260) reply = fallback;
            SAID.put(p.getUUID(), reply);
            note(p, s.name, reply);
            answer.accept(reply);
        }));
    }

    /** Worth remembering (more than a hello): they keep it, and may pass it on. */
    private static void keep(ServerPlayer p, VillagerSoul s, String said) {
        String m = said.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z ]", "").trim();
        if (m.split(" ").length < 3 || m.matches("(hi|hello|hey|bye|goodbye|thanks|thank you|ok|okay|yes|no)( .*)?") && m.split(" ").length < 4) return;
        s.remember(p.getGameProfile().getName(), said, "", p.serverLevel().getDayTime() / 24000L);
    }

    /** What they remember of {@code player}, for the AI. */
    private static String memories(VillagerSoul s, String player, long today) {
        var list = s.about(player);
        if (list.isEmpty()) return "";
        StringBuilder b = new StringBuilder("Things you remember about ").append(player).append(": ");
        for (var m : list) {
            String when = today - m.day() <= 0 ? "today" : today - m.day() == 1 ? "yesterday" : (today - m.day()) + " days ago";
            if (m.from().isEmpty()) b.append("they told you \"").append(m.said()).append("\" (").append(when).append("); ");
            else b.append(m.from()).append(" told you that ").append(player).append(" said \"").append(m.said()).append("\" (").append(when).append("); ");
        }
        return b.append("If it fits naturally, bring one of these up, and you may repeat gossip you heard. ").toString();
    }

    /** One line of speech: no quotes, no name in front, no stage directions. */
    private static String tidy(String text) {
        String t = text.trim().replaceAll("(?s)^[\"“]|[\"”]$", "").replaceAll("\\*[^*]*\\*", "").replaceAll("\\s+", " ").trim();
        int colon = t.indexOf(':');
        if (colon > 0 && colon < 18 && !t.substring(0, colon).contains(" ")) t = t.substring(colon + 1).trim();
        return t;
    }

    private static String persona(ServerPlayer p, Villager v, VillagerSoul s, int mood, Bloodshed.Tone tone, Bloodshed.View view) {
        HauntData d = p.getData(ModAttachments.HAUNT);
        String player = p.getGameProfile().getName();
        StringBuilder b = new StringBuilder();
        b.append("You are ").append(s.name).append(", a villager (").append(Villagers.jobWord(v))
                .append(") in a small Minecraft village. You are talking face to face with ").append(player).append(". ");
        b.append(Unwell.known(p, v, s));
        b.append(switch (Villagers.voice(v)) {
            case SCHOLAR -> "You are a bookish, careful scholar who reads old accounts and speaks precisely. ";
            case PIOUS -> "You are devout and gentle, you speak of prayers, candles and blessings. ";
            case GOSSIP -> "You are a cheerful gossip who loves news and rumours and talks a lot. ";
            case CRAFTER -> "You are a practical, blunt craftsman, busy, few words. ";
            case ODD -> "You are a bit odd and childlike, and now and then you notice unsettling things others don't; but you always understand and answer what's said to you. ";
            case PLAIN -> "You are an ordinary, friendly villager without much to do. ";
        });
        b.append(switch (mood) {
            case 0 -> "Life is calm. There are old stories about a tall faceless man in the woods, but you half believe them. ";
            case 1 -> "Lately things are wrong: a tall, faceless figure has been seen at the edge of the trees, people sleep badly, you are uneasy. ";
            default -> "The village is terrified. The tall faceless man walks right up to the houses at night, people are going missing, you are afraid. ";
        });
        if (Villagers.neighbour(p, v)) b.append(player).append(" lives in the village; you know them as a neighbour. ");
        else b.append(player).append(" is a traveller passing through. ");
        int suspicion = Villagers.suspicion(d);
        if (suspicion == 2) b.append("You are sure ").append(player).append(" serves the tall man, and you are cold and frightened of them. ");
        else if (suspicion == 1) b.append("There are rumours that ").append(player).append(" goes into the woods at night; you are a little wary. ");
        if (s.his()) b.append("Secretly you serve the tall man yourself. You hide it, but sometimes it shows in what you say. ");
        b.append(memories(s, player, p.serverLevel().getDayTime() / 24000L));
        b.append(Bloodshed.facts(p, v));
        b.append(Bloodshed.persona(player, view, tone, s, Bloodshed.brave(v, s)));
        if (com.faceless.item.MaskItem.wearing(p)) b.append(player).append(" is wearing his white mask right now, and it horrifies you. ");
        b.append("Most important: understand what ").append(player).append(" just said and answer THAT, directly and sensibly, the way a real "
                + "frightened villager would; never change the subject or say something random. If it's news, react to the news. ");
        b.append("Talk like a real, ordinary person, not a character in a story: plain everyday words, the way people actually speak. "
                + "No clever or poetic lines, no dramatic one-liners, no short punchy sentences strung together for effect, no metaphors, no wise sayings. "
                + "When upset, people stumble, repeat themselves, ask questions, and mention small ordinary things (the well, the market, their kids, "
                + "the crops). A small real detail said plainly is what's frightening, so let the listener work out the rest. "
                + "Good: \"What? No. I just saw her this morning. Are you sure?\" Good: \"We found Bram's hat by the treeline. Just the hat.\" Bad: \"Death walks among us now. It wears your face.\" ");
        b.append("Reply in character with what you say out loud: one to three short sentences, plain spoken words only, normal sentence case. "
                + "No narration, no actions in asterisks, no quotes, no name in front. Never mention being an AI, a game, or Minecraft. "
                + "Never name the tall man (no one knows his name); call him the tall man, him, or he. If asked about something you would not know, say so.");
        return b.toString();
    }

    private static final String[][] HELLO = {
            {"Hello to you too!", "Good day!", "Hello, hello."}, {"Hello. Stay near the lamps.", "Hi. Sorry, I'm a bit on edge."},
            {"Hello. Quickly, please.", "Hi. Is it getting dark? It feels like it's getting dark."}};
    private static final String[][] GOODBYE = {
            {"Take care!", "Come back soon."}, {"Get home before dark.", "Go safely."}, {"Go straight home, okay? Don't stop.", "Lock your door."}};
    private static final String[][] HIM = {
            {"The woods? Just stories, mostly.", "My grandad used to talk about a tall man in the trees. He talked about a lot of things."},
            {"Don't. Don't talk about him out loud.", "I've seen something by the trees. I'd rather not say more."},
            {"Please. Not him. Not now.", "You've seen him? Where? Was he close? Go inside, please."}};

    /**
     * No AI to ask: an answer of their own. They work out what it was about (see {@link VillagerSmallTalk}) and answer
     * that; if they can't tell, they say they don't follow, rather than something that doesn't fit what you said.
     */
    static String fallback(String message, int mood, String name, String job, String avoid, RandomSource r) {
        String m = VillagerSmallTalk.plain(message);
        int words = m.isEmpty() ? 0 : m.split(" ").length;
        boolean hello = m.matches(".*\\b(hi|hello|hey|hiya|howdy|greetings|good (morning|evening|day|afternoon)|morning|evening)\\b.*");
        boolean bye = m.matches(".*\\b(bye|goodbye|see you|see ya|farewell|good ?night|i'?m off|got to go|gotta go)\\b.*");
        // just a hello or a goodbye
        if (hello && words <= 3) return VillagerSmallTalk.pick(HELLO[mood], avoid, r);
        if (bye && words <= 4) return VillagerSmallTalk.pick(GOODBYE[mood], avoid, r);
        if (VillagerSmallTalk.part(m) == null && m.matches(".*\\b(tall man|faceless|slender ?man|slender|the woods|the forest|the trees|treeline|in the woods)\\b.*")) {
            return VillagerSmallTalk.pick(HIM[mood], avoid, r);
        }
        String answer = VillagerSmallTalk.answer(message, mood, name, job, avoid, r);
        if (answer != null) return answer;
        if (m.matches(".*\\b(him|he|woods|forest|trees)\\b.*")) return VillagerSmallTalk.pick(HIM[mood], avoid, r);
        if (bye) return VillagerSmallTalk.pick(GOODBYE[mood], avoid, r);
        if (hello) return VillagerSmallTalk.pick(HELLO[mood], avoid, r);
        return VillagerSmallTalk.lost(message, mood, avoid, r);
    }
}
