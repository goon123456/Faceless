package com.faceless.village;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.util.RandomSource;

/**
 * Answering back. When a villager says something you could answer (a question, a remark about you or your house),
 * you get a few things to say to it, and they answer that. Particular lines have their own replies; any other
 * question gets a few general ones, by how frightened the village is.
 *
 * <p>Each reply: what you say, then what they say back (a few, one picked). Placeholders as in VillagerLines.
 */
final class VillagerReplies {
    private VillagerReplies() {}

    record Reply(String say, String[] answers) {}

    private static Reply r(String say, String... answers) {
        return new Reply(say, answers);
    }

    /** Replies to particular lines (the line exactly as written in VillagerLines). */
    private static final Map<String, List<Reply>> FOR = Map.ofEntries(
            // ---- a neighbour, calm
            Map.entry("{player}! How's the house? Still standing?", List.of(
                    r("Still standing. Barely.", "Ha! Better than mine. The roof leaks every time it rains.", "That's the spirit. Come by if you need a hand with it."),
                    r("It's coming along.", "Good, good. A village is only as strong as its houses.", "I'll bring you some bread when it's finished."),
                    r("Something keeps knocking at night.", "Knocking? Probably the wind. Probably.", "Huh. Mine too, now you say it. Funny."))),
            Map.entry("Oh, {player}. You're one of us now, you know.", List.of(
                    r("Thanks. It feels like home.", "Good. It's a good place. Mostly quiet.", "That's how it should be. We look after our own."),
                    r("I'm just passing through, really.", "That's what we all said once.", "Nobody's just passing through. Not for long."))),
            Map.entry("{player}! I saw your lights on late. Couldn't sleep?", List.of(
                    r("Bad dreams.", "Everyone's having them lately. Tall dreams.", "Mine are about the woods. Always the woods."),
                    r("I was working.", "At that hour? You'll wear yourself out.", "Hard worker. Just don't work by the window."),
                    r("I thought I heard something outside.", "...What kind of something?", "Keep the door barred. Just in case."))),
            // ---- a neighbour, uneasy
            Map.entry("{player}, I saw someone near your house last night. Tall. I thought it was you at first.", List.of(
                    r("That wasn't me.", "...Then who was it?", "I was afraid you'd say that."),
                    r("I was asleep all night.", "Then you should lock your door.", "Then someone was looking in at you while you slept."),
                    r("What did they look like?", "I couldn't see a face. I tried. There wasn't one.", "Tall. Too tall. And very, very still."))),
            Map.entry("{player}... your lights were on late again. Were you watching something?", List.of(
                    r("The treeline.", "So was I. Did you see him too?", "Don't. If you watch long enough, he starts watching back."),
                    r("No. Just couldn't sleep.", "None of us can, lately.", "I hear you. I hear everything at night now."))),
            Map.entry("Someone left footprints around your house, {player}. Long strides. Too long.", List.of(
                    r("Where did they go?", "Back into the trees. Straight in. No path.", "They just stop. Right at your window."),
                    r("Probably just a big man.", "No man walks like that.", "I measured them. Nobody's legs are that long."))),
            // ---- a neighbour, afraid
            Map.entry("{player}, something stands outside your house at night. Please be careful.", List.of(
                    r("I know. I've seen him.", "Then why are you still here?", "Then you know. Please. Leave a light on."),
                    r("I'll be fine.", "That's what the others said.", "I hope so. I really hope so."))),
            Map.entry("We've all seen him by your house, {player}. Why your house?", List.of(
                    r("I don't know.", "He knows. That's worse.", "Maybe it doesn't matter why. Just that he's there."),
                    r("Maybe he likes me.", "Don't say that. Don't ever say that.", "...That isn't funny."))),
            Map.entry("{player}... I'm glad you're still here. Every morning I check.", List.of(
                    r("Thanks. I'm glad you're still here too.", "Every morning. For as long as we can.", "We keep each other going. That's all we can do."),
                    r("Where else would I be?", "With the others. In the woods.", "You know where."))),
            // ---- greetings with questions in them
            Map.entry("Hello, traveller. Looking for something to read?", List.of(
                    r("Something about the woods.", "Ah. Those books are on the high shelf. I keep them out of reach on purpose.", "I'd rather not. But if you insist..."),
                    r("Just browsing.", "Take your time. Mind the dust.", "Browse away. Just put things back where they were."))),
            Map.entry("Hello. Have you been sleeping well? I haven't.", List.of(
                    r("Not really.", "Nobody is. I've been keeping a list of who.", "It's the trees. You can hear them breathing at night."),
                    r("Like a log.", "Lucky you. Don't tell anyone how.", "Then you're the only one."))),
            Map.entry("Have you felt it too? Like the trees are leaning in.", List.of(
                    r("Yes. I have.", "Then it's not just me. That's almost worse.", "Let's both keep away from them, then."),
                    r("They're just trees.", "Trees don't move when you look away.", "That's what I keep telling myself."))),
            Map.entry("Is that light you're carrying enough? Nothing is enough lately.", List.of(
                    r("It'll have to be.", "Then keep it lit. Don't let it go out.", "May it last the night."),
                    r("I'll get more torches.", "Get all of them. Whatever they cost.", "Good. Light is the only thing he seems to mind."))),
            Map.entry("Hello! Have you heard? No? Oh, you will.", List.of(
                    r("Heard what?", "Ask me about the news. Go on.", "Someone's gone missing again. Or they will be."),
                    r("I'd rather not.", "Suit yourself. Ignorance is a kind of shelter.", "You'll hear it anyway. Everyone does."))),
            Map.entry("Do you like my hat? I'm not wearing one. Do you like it anyway?", List.of(
                    r("It's a lovely hat.", "Thank you! The tall man said so too.", "I knew you'd see it. Most people can't."),
                    r("You're not wearing a hat.", "Not with that attitude.", "Shh. He'll hear you."))),
            Map.entry("The tall man waved at me. I waved back. Was that rude?", List.of(
                    r("Don't wave at him again.", "But he looked lonely.", "...Too late. I already did it twice."),
                    r("No, that was polite.", "Good! He seemed to like it. He came closer.", "I think so too. He smiled. Without a mouth."))),
            Map.entry("Hello! Are you new around here?", List.of(
                    r("Yes, just arrived.", "Welcome! It's quiet here. Usually.", "Then stay near the village. The woods aren't for strangers."),
                    r("I've been here a while.", "Have you? Funny, I don't remember you.", "Oh! Sorry. Faces blur together lately."))),
            Map.entry("Do you ever feel watched? Just me?", List.of(
                    r("Not just you.", "...I was hoping you'd say no.", "Then we're both being watched. Wonderful."),
                    r("Just you.", "Oh. Oh no.", "Then why is it looking at you, too?"))),
            Map.entry("Have you seen anyone tall? Very tall? Don't answer if yes.", List.of(
                    r("...", "Oh. Oh, you have.", "Your silence says plenty."),
                    r("No.", "Good. Keep it that way.", "Then don't look for him."))),
            Map.entry("Please tell me you're just passing through. It's safer that way.", List.of(
                    r("Just passing through.", "Good. Go before nightfall.", "Then don't look back on your way out."),
                    r("I'm staying.", "Then may the lamps keep you.", "Then you're braver than me. Or more foolish."))));

    /** [mood]: replies to any question with nothing of its own. */
    private static final List<List<Reply>> ANY = List.of(
            List.of(r("Yes.", "Good! Good.", "I thought as much.", "Glad to hear it."),
                    r("No.", "Oh. Well, never mind.", "Fair enough.", "Ah. Pity."),
                    r("Why do you ask?", "No reason. Just making conversation.", "Just curious. It's a slow day.")),
            List.of(r("Yes.", "...I was afraid of that.", "Then you feel it too.", "Then keep your eyes open."),
                    r("No.", "Lucky. Stay lucky.", "Good. Don't start."),
                    r("Why do you ask?", "Because things are wrong lately. You can feel it.", "Because someone has to.")),
            List.of(r("Yes.", "Then there's no time to lose.", "Then may the light keep you."),
                    r("No.", "You're lying. Everyone's lying now.", "Then you haven't been looking."),
                    r("Why do you ask?", "Because I don't know who'll still be here tomorrow.", "Because I need to know who's left.")));

    /** The replies to a line just said, or none if it's not something you'd answer. */
    static List<Reply> to(String line, int mood) {
        List<Reply> own = FOR.get(line);
        if (own != null) return own;
        if (line.trim().endsWith("?")) return ANY.get(Math.max(0, Math.min(2, mood)));
        return List.of();
    }

    static String answer(Reply reply, RandomSource r) {
        return reply.answers()[r.nextInt(reply.answers().length)];
    }

    /** The buttons for them: "reply0|what you say", ... */
    static List<String> buttons(List<Reply> replies) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < replies.size(); i++) out.add("reply" + i + "|" + replies.get(i).say());
        return out;
    }
}
