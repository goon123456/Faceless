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
                    r("It's coming along.", "Good, good. Shout if you need nails, I've got loads.", "I'll bring you some bread when it's finished."),
                    r("Something keeps knocking at night.", "Knocking? Probably the wind. Probably.", "Huh. Mine too, now you say it. Funny."))),
            Map.entry("Oh, {player}. You're one of us now, you know.", List.of(
                    r("Thanks. It feels like home.", "Good. It's a good place. Mostly quiet.", "That's how it should be. We look after our own."),
                    r("I'm just passing through, really.", "Ah. Well, stay for dinner at least.", "Shame. We could use more people around here."))),
            Map.entry("{player}! I saw your lights on late. Couldn't sleep?", List.of(
                    r("Bad dreams.", "Me too. I keep dreaming I'm in the woods and I can't find the path.", "Everyone's having bad dreams lately. My kids too."),
                    r("I was working.", "At that hour? You'll wear yourself out.", "Hard worker. Close your curtains, though. Just a thought."),
                    r("I thought I heard something outside.", "...What kind of something?", "Keep the door barred. Just in case."))),
            // ---- a neighbour, uneasy
            Map.entry("{player}, I saw someone near your house last night. Tall. I thought it was you at first.", List.of(
                    r("That wasn't me.", "...Then who was it?", "Oh. Then I don't know who it was. They were really tall."),
                    r("I was asleep all night.", "Then you should lock your door.", "Then somebody was standing right by your window. I saw them."),
                    r("What did they look like?", "I couldn't see a face. I tried. There wasn't one.", "Tall. Really tall. And they didn't move the whole time I watched."))),
            Map.entry("{player}... your lights were on late again. Were you watching something?", List.of(
                    r("The treeline.", "So was I. Did you see him too?", "Don't stare out there too long. I did that once and couldn't sleep for a week."),
                    r("No. Just couldn't sleep.", "None of us can, lately.", "Me neither. Every little noise wakes me up now."))),
            Map.entry("Someone walked all the way round your house last night, {player}. The footprints were really far apart.", List.of(
                    r("Where did they go?", "Straight into the trees. Not on the path. Just straight in.", "They stop right under your window. That's the part I didn't like."),
                    r("Probably just a big man.", "A man would have to be eight feet tall to step that far.", "I measured them. Nobody's legs are that long."))),
            // ---- a neighbour, afraid
            Map.entry("{player}, something stands outside your house at night. Please be careful.", List.of(
                    r("I know. I've seen him.", "Then why are you still here?", "Then please leave a light on tonight. For me."),
                    r("I'll be fine.", "Pieter said that too. Nobody's seen him since Tuesday.", "I hope so. I really hope so."))),
            Map.entry("We've all seen him standing by your house, {player}. Why is it always your house?", List.of(
                    r("I don't know.", "Me neither. I just wish he'd go and stand somewhere else.", "Well, I'm keeping my kids away from your place. Sorry."),
                    r("Maybe he likes me.", "Don't say that. Don't ever say that.", "...That isn't funny."))),
            Map.entry("{player}! Oh, thank goodness. I look at your door every morning to see if it's open.", List.of(
                    r("Thanks. I'm glad you're still here too.", "Me too. Come by for breakfast sometime.", "We've got to look out for each other right now."),
                    r("Where else would I be?", "I don't know. Gone, like the others.", "...Never mind. Forget I said anything."))),
            // ---- greetings with questions in them
            Map.entry("Hello, traveller. Looking for something to read?", List.of(
                    r("Something about the woods.", "Ah. Those books are on the high shelf. I keep them out of reach on purpose.", "I'd rather not. But if you insist..."),
                    r("Just browsing.", "Take your time. Mind the dust.", "Browse away. Just put things back where they were."))),
            Map.entry("Hello. Have you been sleeping well? I haven't.", List.of(
                    r("Not really.", "Nobody is. I've been keeping a list of who.", "It's the noises at night. Something walks around outside. Every night."),
                    r("Like a log.", "Lucky you. Don't tell anyone how.", "Then you're the only one."))),
            Map.entry("Have you felt it too? Like someone's standing just behind you when you're out by the trees?", List.of(
                    r("Yes. I have.", "Oh good. I mean, not good. But I thought it was just me.", "Let's both keep away from them, then."),
                    r("They're just trees.", "Then why do they look different every morning?", "That's what I keep telling myself."))),
            Map.entry("Is that light going to last you? I've gone through four candles since Sunday.", List.of(
                    r("It'll have to be.", "Then keep it lit. Don't let it go out.", "I hope it lasts the night."),
                    r("I'll get more torches.", "Get all of them. Whatever they cost.", "Good. Get lots. I'd buy a dozen if I were you."))),
            Map.entry("Hello! Have you heard? No? Oh, you will.", List.of(
                    r("Heard what?", "Ask me about the news. Go on.", "Somebody went missing again. Ask me about the news and I'll tell you."),
                    r("I'd rather not.", "Fair enough. I'd rather not know half of it either.", "You'll hear it anyway. Everyone does."))),
            Map.entry("Do you like my hat? I'm not wearing one. Do you like it anyway?", List.of(
                    r("It's a lovely hat.", "Thank you! The tall man said so too.", "I knew you'd see it. Most people can't."),
                    r("You're not wearing a hat.", "Not with that attitude.", "Shh. He'll hear you."))),
            Map.entry("The tall man waved at me. I waved back. Was that rude?", List.of(
                    r("Don't wave at him again.", "But he looked lonely.", "...Too late. I already did it twice."),
                    r("No, that was polite.", "Good! He seemed to like it. He came closer.", "I think so too. He didn't wave back, though. He just came closer."))),
            Map.entry("Hello! Are you new around here?", List.of(
                    r("Yes, just arrived.", "Welcome! It's quiet here. Usually.", "Then stay near the village, alright? Don't go wandering into the woods."),
                    r("I've been here a while.", "Have you? Funny, I don't remember you.", "Oh! Sorry. I haven't been sleeping. I'm forgetting everything."))),
            Map.entry("Do you ever feel watched? Just me?", List.of(
                    r("Not just you.", "...I was hoping you'd say no.", "Oh. Great. So it's not just me."),
                    r("Just you.", "Oh. Oh no.", "Then why do you keep looking over there too?"))),
            Map.entry("Have you seen anyone tall? Very tall? Don't answer if yes.", List.of(
                    r("...", "Oh. Oh, you have.", "You don't have to say it. You've gone white."),
                    r("No.", "Good. Keep it that way.", "Then don't look for him."))),
            Map.entry("Please tell me you're just passing through. It's safer that way.", List.of(
                    r("Just passing through.", "Good. Go before nightfall.", "Good. Try to be gone before dark."),
                    r("I'm staying.", "Then get yourself some lanterns. Lots of them.", "Then you're braver than me. Or you haven't seen him yet."))));

    /** [mood]: replies to any question with nothing of its own. */
    private static final List<List<Reply>> ANY = List.of(
            List.of(r("Yes.", "Good! Good.", "I thought as much.", "Glad to hear it."),
                    r("No.", "Oh. Well, never mind.", "Fair enough.", "Ah. Pity."),
                    r("Why do you ask?", "No reason. Just making conversation.", "Just curious. It's a slow day.")),
            List.of(r("Yes.", "...I was afraid of that.", "Then you feel it too.", "Then keep your eyes open."),
                    r("No.", "Lucky you.", "Good. Don't start."),
                    r("Why do you ask?", "I don't know. Things have just been weird lately.", "Just wondering. Nobody tells me anything.")),
            List.of(r("Yes.", "Then we shouldn't be standing around out here.", "Then stay where it's bright, okay?"),
                    r("No.", "Really? Are you sure?", "Huh. Then I guess it's just me."),
                    r("Why do you ask?", "I don't know. I'm just scared, I guess.", "I've been asking everyone. Sorry.")));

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
