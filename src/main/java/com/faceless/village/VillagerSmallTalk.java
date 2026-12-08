package com.faceless.village;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.util.RandomSource;

/**
 * What a villager says to something you typed when there's no AI to ask. They read it for what it's about (a greeting,
 * their name, a request, something horrible) and answer that, by how frightened the village is: 0 calm, 1 uneasy,
 * 2 terrified. If they can't tell what you meant they say so, rather than answer something that doesn't fit.
 */
final class VillagerSmallTalk {
    private VillagerSmallTalk() {}

    /** One thing they can be asked about: how to spot it, and what they say (calm, uneasy, terrified). */
    private record Topic(Pattern when, String[][] lines) {}

    private static Topic t(String regex, String[] calm, String[] uneasy, String[] terrified) {
        return new Topic(Pattern.compile(regex), new String[][] {calm, uneasy, terrified});
    }

    private static String[] l(String... lines) {
        return lines;
    }

    /** Asking for a thing: "can i have ...", "give me ...", "i want a ...". */
    private static final String ASK = "(can|could|may|might|shall) (i|we) (please )?(have|take|borrow|get|keep|buy)|(give|hand|sell|lend) (me|us|over)"
            + "|i (want|need|would like|'?d like) (a|an|some|your|ur|that|this|those|one|it)";
    /** The same, loosely, for when what follows is a piece of them. */
    private static final String ASK_BODY = "(can|could|may|might|shall) (i|we) (please )?(have|take|borrow|get|keep|buy|see|touch|pull|eat|taste)"
            + "|(give|hand|sell|show|lend) (me|us|over)|i (want|need)|let me (have|take|see|touch)|i'?d like"
            + "|i('?ll| will| am going to|'?m going to|'?m gonna) (take|have|pull|rip|cut|keep)";
    private static final String PART = "teeth|tooth|bones?|skin|eyes?|eyeballs?|blood|tongue|fingers?|thumbs?|hair|heart|head|face|skull|organs?"
            + "|flesh|hands?|toes?|ears?|nose|liver|kidneys?|lungs?|brains?|spine|ribs?|legs?|arms?|feet|foot|nails?|scalp|jaw|guts";

    /** A piece of them, theirs by name ("your teeth"): group 1 is the piece. */
    private static final Pattern YOURS = Pattern.compile("\\b(?:your|ur)\\s+(?:\\w+\\s+)?(" + PART + ")\\b");
    private static final Pattern WANTS = Pattern.compile("\\b(" + ASK_BODY + "|pull out|rip out|cut off|cut out|collect|eat|taste|wear|take|keep)\\b");
    /** Or just asked for outright ("give me teeth", "i want blood"): group 1 is the piece. */
    private static final Pattern ASKED = Pattern.compile("\\b(?:" + ASK_BODY + ")\\s+(?:some |the |those |a few |all (?:of )?(?:your |the )?)?(?<part>" + PART + ")\\b");

    private static final String[][] BODY_LINES = {
            l("What? My {part}? No. Why would you want that?", "No, you can't have my {part}. What kind of thing is that to ask?",
                    "No. And I'd like you to stand a bit further back, please."),
            l("My {part}? Why would you ask me that? Who asks that?", "No. No, you can't. I'm going to go and stand by the others now.",
                    "What do you want my {part} for? Don't answer that. I don't want to know."),
            l("My {part}? No! Stay back. Stay where I can see you.", "No. Please. Is that what happened to the ones who went missing?",
                    "Don't. Don't ask me that. Please just go.")};

    private static final List<Topic> TOPICS = List.of(
            t("\\b(what('?s| is)|whats) (your|ur) name\\b|\\bwho are (you|u)\\b|\\byour name\\b",
                    l("I'm {name}. {jobline}", "{name}. {jobline} And you are?"),
                    l("{name}. {jobline} Sorry, I'm not sleeping well, I'm a bit short with people.", "I'm {name}. Why, who's asking?"),
                    l("{name}. I'm {name}. If I go missing, you tell them that name, all right?", "{name}. Please, can we do this indoors?")),
            t("\\bhow (are|r) (you|u|ya)\\b|\\bhow('?s| is) it going\\b|\\b(are )?(you|u) (ok|okay|alright|all right|well|good|fine)\\b"
                            + "|\\bhow do you feel\\b|\\bwhat'?s up\\b|\\bhow have you been\\b|\\bhow('?s| is| was) your day\\b",
                    l("I'm well, thanks. Busy, but well.", "Can't complain. The weather's held and the roof doesn't leak.", "Fine, thank you. And yourself?"),
                    l("Tired. I haven't slept properly in a week.", "Not great, if I'm honest. I keep waking up in the night and I don't know why.",
                            "I'm all right. I think. I keep checking the door's shut."),
                    l("No. I'm not. Nobody here is.", "I haven't slept. I sit up and watch the window until it gets light.",
                            "I don't know how to answer that any more.")),
            t("\\bwhat (are|r) (you|u) (doing|up to|working on)\\b|\\bwhat(cha| are you) doing\\b",
                    l("Just my work. Same as every day.", "Nothing much. Getting through the morning's jobs."),
                    l("Trying to get finished early. I want to be home before the light goes.", "Working. It keeps my mind off things."),
                    l("Watching the trees. That's all I do now.", "Nothing. Waiting for it to get light, or dark, I've lost track.")),
            t("\\bwhere (are|r) (you|u) from\\b|\\bwhere do (you|u) live\\b|\\b(you|u) from (here|around)\\b",
                    l("Here. Born in the house by the well, and I've never left.", "I'm from here. So were my parents."),
                    l("Here. I've lived here all my life. It never felt like this before.", "I live just over there. I don't go far from it lately."),
                    l("Here. I wish I was from somewhere else.", "I live here. I'd leave if there was a road that didn't go through the trees.")),
            t("\\bwhat do (you|u) do\\b|\\b(your|ur) (job|work|trade|profession)\\b|\\bwhat('?s| is) (your|ur) (job|work)\\b",
                    l("{jobline} It keeps me fed.", "{jobline} Same as my mother before me."),
                    l("{jobline} Not that anyone's buying much lately.", "{jobline} I close up early now. Before it gets dark."),
                    l("{jobline} It doesn't seem to matter much any more.", "{jobline} I haven't opened up in days.")),
            t("\\b(just )?(kidding|joking|jk|lol|lmao|haha+|hehe+|a joke|messing with you|only joking)\\b",
                    l("Ha. You had me for a moment there.", "Oh. Good. Don't do that to me.", "You've an odd sense of humour, you know that?"),
                    l("I'm not really in the mood for jokes. Sorry.", "Right. Funny. I'll laugh when I've had some sleep."),
                    l("Don't. It isn't funny. Not now.", "Please don't joke with me. I can't tell any more who means it.")),
            t("\\b(marry me|kiss|date me|go out with me|i love (you|u)|i fancy (you|u)|be my (girlfriend|boyfriend|wife|husband|lover)|are you (single|married))\\b",
                    l("Ha. No. But thank you, I think.", "That's very forward. No. I've got bread in the oven anyway.",
                            "I'm spoken for, or near enough. Kind of you though."),
                    l("What? No. This isn't the time for that.", "No. Sorry. I can't think about anything like that at the moment."),
                    l("What? No! People are going missing and you ask me that?", "No. Please just let me get home.")),
            t("\\b(trade|trades|trading|buy|sell|emeralds?|prices?|shop|wares|stock|discount|cost)\\b",
                    l("Emeralds for goods, same as always. Have a look at what I've got.", "I'll trade. Prices are what they are, mind.",
                            "If you've emeralds, I've stock. Have a look."),
                    l("I'll trade, but be quick about it. I want to be in before dark.", "Take a look. I haven't had much in lately, nobody wants to go far for it."),
                    l("Trade? Now? Fine. Quickly. Just tell me what you want.", "Take what you can pay for and go. I'm not staying out here.")),
            t("\\b(help me|help us|i need help|need (some|your) help|can (you|u) help|(give|lend) (me|us) a hand|do (me|us) a favou?r)\\b",
                    l("If I can. What is it you need?", "Depends what it is. I've only the one pair of hands, and they're busy."),
                    l("I'll try. What is it? I can't go far from the houses, mind.", "If it's quick, and it's not out by the trees."),
                    l("I can't. I'm sorry. I can't even help myself.", "Not if it means going out there. Anything else, maybe.")),
            t("\\b(help|need anything|anything (i|we) can do|work for (me|us)|job for (me|us)|task|errand|quest)\\b",
                    l("Kind of you to ask. Nothing just now.", "Not today, but ask me again. Something always needs carrying."),
                    l("You could walk me home, if you're still about at dusk. That'd help.", "I don't know. Keep an eye on the treeline for us, maybe."),
                    l("Help? Stay near the houses at night. That's all anyone can do.", "Can you make him stop coming? No. Then I don't know what you can do.")),
            t("\\bdo (you|u) (like|love|enjoy|prefer|hate|mind)\\b",
                    l("Well enough, I suppose. I've never thought about it much.", "I couldn't say I've a strong feeling either way."),
                    l("I suppose so. I haven't thought about things like that in a while.", "I used to. I don't seem to care about much lately."),
                    l("I don't know. I can't think about that now.", "Does it matter? I'm sorry. I just can't think.")),
            t("\\b(" + ASK + ")\\b",
                    l("That depends what it is. If it's on my table and you've emeralds, yes. Otherwise no.", "I can't just give things away. I'll trade, though.",
                            "Have what? If it's mine to sell, we can talk about a price."),
                    l("I don't have much to spare just now. What is it you're after?", "If it's something I sell, pay for it. Otherwise no, sorry."),
                    l("I've nothing to give you. I'm sorry. Ask someone else.", "Take it. Whatever it is. Just let me go inside.")),
            t("\\b(weather|rain|raining|sunny|storm|thunder|cold|snow|wind|fog|foggy)\\b",
                    l("It'll turn by the end of the week, I'd say. My knee's been aching.", "Good growing weather. The wheat's come up well."),
                    l("The fog's been sitting on the fields every morning. It didn't use to.", "I don't like the storms lately. They come in from the woods side."),
                    l("It gets dark too early. I know how that sounds. It does, though.", "I don't go out in the fog now. Nobody does.")),
            t("\\b(food|hungry|bread|eat|eating|dinner|supper|breakfast|lunch|cook|cooking|harvest|crops?|wheat|farm)\\b",
                    l("There's bread most mornings if you ask at the farm.", "Harvest's been good. Carrots especially, this year."),
                    l("The far field hasn't been picked. Nobody wants to work that close to the trees.", "I've not had much appetite lately."),
                    l("The crops are rotting where they stand. Nobody will go out to the far fields.", "I haven't eaten today. I forgot. I keep forgetting.")),
            t("\\b(family|kids?|children|child|son|daughter|mother|father|mum|mom|dad|brother|sister|parents?)\\b",
                    l("They're all well, thank you for asking.", "The little ones are down by the well, most likely. They always are."),
                    l("I keep the children in after supper now. They complain about it.", "They're fine. I count them at bedtime. I've started doing that."),
                    l("I don't let them out of my sight. Not even to the well.", "Don't ask me about my family. Please. I can't.")),
            t("\\b(night|nights|dark|sleep|sleeping|slept|bed|dreams?|nightmares?|tired)\\b",
                    l("I sleep like a log, me. Always have.", "Nights are quiet here. You'll hear the owls and that's about it."),
                    l("I keep waking up at the same time every night. I don't know what wakes me.", "I leave a lamp lit now. I never used to."),
                    l("Nobody sleeps. We sit up and listen.", "Don't be outside after dark. I mean it. Please.")),
            t("\\b(village|town|news|rumou?rs?|gossip|happening|going on|everyone|people|neighbou?rs?|missing|around here)\\b",
                    l("Quiet, mostly. The harvest's coming in and that's all anyone talks about.", "Nothing much. Someone's goat got into the bell tower last week."),
                    l("People are shutting their doors earlier. Nobody says why.", "There's talk of something by the treeline. I try not to listen."),
                    l("People are going missing. We count heads at the bell every morning now.", "Half the houses have their shutters nailed. That's the news.")),
            t("\\b(books?|read|reading|library|maps?|stories|story|history|old accounts?|legend)\\b",
                    l("There's a few old books about, if you like that sort of thing. Mostly crop records.", "The old stories? They're good for scaring children, that's all."),
                    l("I went back through the old records. There are gaps. Whole years where nobody wrote anything down.",
                            "The old stories don't seem so silly now. I wish I'd listened better."),
                    l("It's all written down already. It's happened here before. Nobody read it.", "I don't want to read about it. I'm living next to it.")),
            t("\\bwhere\\b",
                    l("Couldn't tell you. I don't go far from the village.", "Ask at the bell, someone there will know. I rarely go past the fields."),
                    l("I don't know. I don't go far these days.", "I couldn't say. I've stopped going past the last fence."),
                    l("I don't know. I don't leave the houses.", "I don't know where anything is past the lamps. I won't go and look.")),
            t("\\bwhy\\b",
                    l("I couldn't tell you why. It's always been that way.", "No idea. You'd have to ask someone cleverer than me."),
                    l("I don't know why. I've stopped asking.", "I wish I knew. Nobody tells me anything."),
                    l("I don't know why! Nobody knows why.", "Don't ask me why. I just want it to stop.")),
            t("^(yes|yeah|yep|yup|no|nope|nah|ok|okay|sure|maybe|fine|alright|all right|right|good|great|nice|cool)\\b",
                    l("Right you are.", "All right then.", "Good."),
                    l("Right. Yes. Sorry, what were we saying?", "All right."),
                    l("Right. Fine. Can I go?", "Yes. All right. Please, I want to get inside.")));

    private static final Pattern QUESTION = Pattern.compile(
            "\\?\\s*$|^(what|whats|who|whom|whose|when|which|how|can|could|would|will|should|shall|do|does|did|is|are|am|was|were|have|has|may|might)\\b");

    private static final String[][] QUESTION_LINES = {
            l("I don't know, sorry.", "Couldn't tell you. I don't know much beyond the village.", "Hm. I really couldn't say."),
            l("I don't know. Sorry. I can't think straight lately.", "I couldn't tell you. Things are strange lately and I've stopped guessing."),
            l("I don't know! Please, I just want to get inside.", "I don't know. Nobody tells me anything.")};

    private static final String[][] LOST_LINES = {
            l("Sorry, I don't follow. What do you mean?", "I'm not sure what you mean by that.", "How do you mean?"),
            l("Sorry, what? I wasn't listening properly. I keep looking at the trees.", "I don't follow you. Sorry. I'm not at my best."),
            l("What? Sorry. I can't think. I keep looking at the treeline.", "I don't understand. Please, can this wait until morning?")};

    /**
     * Their answer to {@code message}, or null if it's nothing they have a line for (a greeting, him, a goodbye: the
     * caller's own). {@code avoid} is what they said last, so they don't say it twice running.
     */
    static String answer(String message, int mood, String name, String job, String avoid, RandomSource r) {
        String m = plain(message);
        int fear = Math.max(0, Math.min(2, mood));
        String part = part(m);
        if (part != null) return pick(fill(BODY_LINES[fear], name, job, part), avoid, r);
        for (Topic topic : TOPICS) {
            if (topic.when.matcher(m).find()) return pick(fill(topic.lines[fear], name, job, ""), avoid, r);
        }
        return null;
    }

    /** The piece of them {@code m} asks for ("can i have your teeth": teeth), or null. */
    static String part(String m) {
        Matcher yours = YOURS.matcher(m);
        if (yours.find() && WANTS.matcher(m).find()) return yours.group(1);
        Matcher asked = ASKED.matcher(m);
        return asked.find() ? asked.group("part") : null;
    }

    static String plain(String message) {
        return message.toLowerCase(Locale.ROOT).replace('’', '\'').replaceAll("[^a-z0-9'? ]", " ").replaceAll("\\s+", " ").trim();
    }

    /** Nothing above fit: an honest "I don't know" to a question, or "what do you mean?" to anything else. */
    static String lost(String message, int mood, String avoid, RandomSource r) {
        String m = plain(message);
        int fear = Math.max(0, Math.min(2, mood));
        return pick(QUESTION.matcher(m).find() ? QUESTION_LINES[fear] : LOST_LINES[fear], avoid, r);
    }

    static String pick(String[] pool, String avoid, RandomSource r) {
        String line = pool[r.nextInt(pool.length)];
        if (pool.length > 1 && line.equals(avoid)) line = pool[(java.util.Arrays.asList(pool).indexOf(line) + 1) % pool.length];
        return line;
    }

    private static String[] fill(String[] lines, String name, String job, String part) {
        String jobline = job.equals("villager") ? "I live here, always have." : "I'm the " + job + " here.";
        String[] out = new String[lines.length];
        for (int i = 0; i < lines.length; i++) out[i] = lines[i].replace("{jobline}", jobline).replace("{name}", name).replace("{part}", part);
        return out;
    }
}
