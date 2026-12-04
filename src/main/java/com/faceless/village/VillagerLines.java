package com.faceless.village;

/**
 * Everything the villagers say. Normal sentence case (only he writes in lowercase). Each voice has
 * lines for three moods: calm (he hasn't come for you yet), uneasy (he has started showing himself),
 * and afraid (he's bold now). Placeholders: {player}, {name} (the villager's own), {missing}, {freed},
 * {count}, {item}, {job}.
 */
final class VillagerLines {
    private VillagerLines() {}

    private static String[] l(String... lines) {
        return lines;
    }

    // ================================================================ by voice: [voice][mood]

    /** The first thing they say when you start talking. */
    static final String[][][] GREET = {
            { // scholar
                    l("Ah, a visitor. Mind the books.", "Welcome. Few people stop to talk to a librarian.", "Hello, traveller. Looking for something to read?"),
                    l("Oh. Hello. Forgive me, I've been reading old things. They make you jumpy.",
                            "You came in on the woods road? Strange. So did the last one.", "Hello. Have you been sleeping well? I haven't."),
                    l("Close the door behind you. Please.", "You shouldn't be out walking alone. Not this season.",
                            "Hello. Quickly, what do you need? I want to be inside before dark.")},
            { // pious
                    l("Peace be with you, traveller.", "Light a candle before you sleep. It never hurts.", "Welcome. The bell rings for everyone."),
                    l("Bless you. Keep a light with you after dark.", "Have you felt it too? Like the trees are leaning in.",
                            "Peace be with you. Stay where the lamps can see you."),
                    l("Is that light you're carrying enough? Nothing is enough lately.", "I've been ringing the bell every night. It doesn't help.",
                            "Stay inside the circle of the lamps. Promise me.")},
            { // gossip
                    l("Morning! Or is it afternoon? The crops don't care either way.", "Oh, hello! Pull up a fence post.",
                            "A new face! Good. The old ones are all talked out."),
                    l("Hello! Have you heard? No? Oh, you will.", "You look like you've seen something. Everyone does lately.",
                            "The dogs have been barking at the trees all week. Funny, that."),
                    l("Don't stand by the edge of the fields too long. Just... don't.", "We used to stay out till dark. Not anymore.",
                            "Hello. Sorry, I'm jumpy. Everyone's jumpy.")},
            { // crafter
                    l("Need something made? Or mended?", "Good day. Watch the forge, it bites.", "Hm? Oh, hello. Busy, but I can talk."),
                    l("Strange tracks out by the woodpile this morning. Long strides.", "I've been sleeping with a hammer by the bed. Just in case.",
                            "Good day. Keep your tools sharp. Things have been odd."),
                    l("Make it quick. I want the shutters closed before dark.", "If you're selling torches, I'm buying all of them.",
                            "I don't make anything that can help with him. Nobody can.")},
            { // odd
                    l("Hello! I counted the clouds today. One was missing.", "Do you like my hat? I'm not wearing one. Do you like it anyway?",
                            "The well told me a secret. I can't tell you. It's wet."),
                    l("The tall man waved at me. I waved back. Was that rude?", "Shh. If you stand very still, the trees stand still too.",
                            "I saw a man with no face. He looked like he needed a friend."),
                    l("He's very tall today. Taller than yesterday.", "I'm playing hide and seek. I'm not the one hiding.",
                            "Don't look behind you. I already did. It's fine. Probably.")},
            { // plain
                    l("Hello! Are you new around here?", "Hi. I'm looking for work, if you hear of any.", "Oh, hello there."),
                    l("Hi... have you been in the woods lately? Was anyone else there?", "Hello. Sorry, I thought you were someone else. Someone taller.",
                            "Do you ever feel watched? Just me?"),
                    l("Please tell me you're just passing through. It's safer that way.", "Hi. I can't stop looking at the trees.",
                            "Have you seen anyone tall? Very tall? Don't answer if yes.")}};

    /** "Ask about the woods." */
    static final String[][][] WOODS = {
            { // scholar
                    l("The old books speak of a tall man in the forests. A story to frighten children, mostly.",
                            "There's an old account of someone who followed drawings nailed to trees. The last page is torn out.",
                            "Every village keeps a ghost story. Ours is taller than most."),
                    l("I found the old story again. The tall one who never shows his face. Funny how the book keeps falling open there.",
                            "The books say he takes people slowly. One page at a time. I'm sure it's only a figure of speech.",
                            "Someone has been tearing pages out of my books. Only the drawings of trees."),
                    l("The books were never stories. I understand that now.", "Every account ends the same way: they go into the woods, and the woods keep them.",
                            "Don't read what I've read. Don't go where they went.")},
            { // pious
                    l("The woods are holy ground, as much as anywhere. Mostly.", "I bless the paths each spring. The forest path I bless twice.",
                            "Old folk say not to whistle in the woods at night. Why tempt anything?"),
                    l("Something walks between the trees that has no place in any prayer.", "Light is the only blessing that seems to work out there.",
                            "I hung a charm on the woods path. Next morning it was facing the other way."),
                    l("Do not go into the trees. Not for anything. Not for anyone.",
                            "I've stopped praying for the ones who went into the woods. I pray for us instead.",
                            "He doesn't like the light. Keep yours lit. Always.")},
            { // gossip
                    l("Lovely woods! Good mushrooms. My aunt swears she saw a giant in there once, but she swears a lot of things.",
                            "I take the sheep along the treeline. They never like it.", "Fish bite better by the woods. Nobody knows why."),
                    l("The birds go quiet near the trees now. All at once, like someone said hush.",
                            "Somebody's been nailing paper to the trees. Drawings. Creepy ones.",
                            "The sheep won't graze near the woods anymore. They just stand and stare."),
                    l("The woods aren't empty. Ask anyone who's been out after dark. If you can find them.",
                            "Something stands at the treeline at night. You can see it from the well.", "I don't go past the fence anymore. Nobody does.")},
            { // crafter
                    l("Good timber in those woods. Best I've worked.", "Woods are woods. Bring an axe, bring a torch, come home.",
                            "I cut wood out there every week. Never seen anything worth a story."),
                    l("Found a tree with a mark cut into it. Not an axe mark. Not anything I know.",
                            "Lost a good axe out there. It turned up on my doorstep the next morning. Cleaned.",
                            "The woods have gone quiet. Too quiet to work in."),
                    l("I don't cut timber out there anymore. Something cuts marks in the trees instead.",
                            "Swords, fire, iron... none of it matters out there. Trust me.", "If you go in, take two torches. One for when the first one dies.")},
            { // odd
                    l("The trees whisper. Mostly about mushrooms.", "I went into the woods once and came out the same day. Which day, I don't know.",
                            "There's a door in the woods. Or there will be."),
                    l("The tall man lives in the woods. He has a very nice suit.",
                            "The trees moved when I wasn't looking. I'm sure of it. I wasn't looking.",
                            "Eight! Eight what? I don't know. The woods keep saying eight."),
                    l("The woods are hungry tonight. Don't be dinner.", "Shh. He can hear the woods. He's in them. He's in all of them.",
                            "If you go in, count the trees. If there are more on the way back, run.")},
            { // plain
                    l("The woods? Pretty. A bit dark. I don't go far.", "People say there's something in the woods. People say a lot.",
                            "I like the woods in the day. In the day."),
                    l("My cousin went to pick berries and came back pale. Wouldn't say why.",
                            "I heard footsteps in the woods. When I stopped, they stopped. A moment later.", "Paper. On the trees. Who would do that?"),
                    l("Nobody goes into the woods anymore. Nobody sensible.", "I see him sometimes. At the edge. Just standing.",
                            "Please don't go into the woods. Please.")}};

    /** Small news when nothing is wrong, by voice. */
    static final String[][] MUNDANE = {
            l("A cartographer came through with a map of these parts. There was a blank spot in the woods. Nothing drawn at all.",
                    "I've been cataloguing the old records. Very dull. Very peaceful."),
            l("The bell needs a new rope. And the candles are running low again.", "A wedding next month, if the weather holds."),
            l("The wheat's coming up nicely. Don't tell the crows.", "Someone's been stealing carrots. Probably the rabbits. Probably.",
                    "The fish are biting! That's news, around here."),
            l("Iron's been scarce. Bring me some and I'll make it worth your while.", "Busy week. Everyone wants locks."),
            l("I found a stick. It's a good stick. That's the news.", "The chickens are planning something."),
            l("Nothing much. I'm still looking for work.", "Quiet week. I like quiet weeks.")};

    // ================================================================ "ask about me", by situation

    /** [mood]: someone passing through. */
    static final String[][] ME_VISITOR = {
            l("You? You look like a traveller. Muddy boots, tired eyes.", "I don't know you yet. Stay a while and maybe I will.",
                    "You seem nice enough. Most people who come through do."),
            l("You look tired. Like you've been looking over your shoulder.", "Has anyone been following you? You keep glancing at the trees.",
                    "You came in on the woods road. I'd take the other one next time."),
            l("You look like someone something is following.", "Forgive me, but you look haunted. Truly.",
                    "Whatever is after you, please don't lead it here.")};

    /** [mood]: they live here. */
    static final String[][] ME_NEIGHBOUR = {
            l("{player}! How's the house? Still standing?", "Oh, {player}. You're one of us now, you know.",
                    "{player}! I saw your lights on late. Couldn't sleep?"),
            l("{player}, I saw someone near your house last night. Tall. I thought it was you at first.",
                    "{player}... your lights were on late again. Were you watching something?",
                    "Someone left footprints around your house, {player}. Long strides. Too long."),
            l("{player}, something stands outside your house at night. Please be careful.",
                    "We've all seen him by your house, {player}. Why your house?", "{player}... I'm glad you're still here. Every morning I check.")};

    static final String[] ME_PAGES = l("You carry papers with drawings on them. Where did you get those?",
            "I saw you reading a torn page. Put it down. Throw it away.", "Those pages you collect... the old stories mention pages.");
    static final String[] ME_ESCAPED = l("They say you came back from the woods. People don't come back from the woods.",
            "You were gone a while. Somewhere dark. I can tell.", "You came back. Some don't. Did you find a door?");
    static final String[] ME_MASKED = l("Take that off. Please. Take it off.", "Why are you wearing that? That's his face. That's his face.",
            "I'm not talking to you while you wear that thing.");
    static final String[] ME_SUSPECT = l("People are talking about you, you know. About where you go at night.",
            "You're out late a lot. Out by the trees.", "Some say you've been seen with... never mind. I don't believe it. Mostly.");
    static final String[] ME_SURE = l("I know what you are. Keep away from my family.", "You're one of his. Everyone knows. We just don't say it.",
            "Leave. Please. Before you bring him here.");
    static final String[] ME_GRATEFUL = l("You're the one who stopped {freed}. Thank you. We always knew something wasn't right.",
            "{freed} used to stand at the edge of the village at night. Thank you for what you did.",
            "We sleep better since {freed}. Because of you.");
    static final String[] ME_ODD = l("You have two shadows. One of them is very tall.", "You smell like pages.",
            "I like you. The tall man likes you too. He told me.");

    // ================================================================ news

    static final String[] NEWS_MISSING = l("Have you seen {missing}? They went out to the well last night and never came back.",
            "{missing} is gone. The door was open, the bed was cold.", "We found {missing}'s hat by the treeline. Just the hat.",
            "Nobody's seen {missing} since the night before last. Nobody wants to say what we're all thinking.");
    static final String[] NEWS_MANY_MISSING = l("That's {count} of us gone now. {count}. And {missing} was the last.",
            "First one, then another. Now {missing}. That's {count}.");
    static final String[] NEWS_FREED = l("Did you hear about {freed}? Turns out they were never really one of us.",
            "They found {freed} wearing a white mask. A mask with no face.", "{freed} is gone, and the nights feel lighter.");
    static final String[] NEWS_NEIGHBOUR = l("Someone saw a tall figure near your house again, {player}.",
            "The dogs barked at your house all night, {player}.", "There were marks on the tree by your house this morning, {player}. Cut deep.");
    static final String[][] NEWS_RUMOUR = {
            l(),
            l("Someone's been nailing paper to the trees.", "Old Tom swears he saw a man in a suit by the fields. A very tall man.",
                    "The sheep got out last night. They were all facing the woods when we found them."),
            l("Nobody goes out after dark now. We close the shutters at dusk.", "The iron golem stood facing the trees all night. It never does that.",
                    "Someone rang the bell at midnight. Nobody admits to it.")};

    // ================================================================ trading

    static final String[] REFUSE_SURE = l("No. I won't trade with you. Not anymore.", "Please just go. I don't want your emeralds.",
            "I'm closed. For you, I'm closed.");
    static final String[] REFUSE_MASK = l("I don't trade with masks.", "Take that off first. Then we'll talk.", "Not while you wear his face.");

    // ================================================================ his villagers

    /** One of his, by day: they slip. */
    static final String[] HIS_GREET = l("Oh. It's you. He mentioned you.", "Good day. Lovely and dim today, isn't it?",
            "Hello. You smell like the woods. I like that.");
    static final String[] HIS_WOODS = l("The woods are kind, if you listen.", "There's nothing in the woods to be afraid of. Not for me.",
            "I walk in the woods at night. It's the only time they're quiet.");
    static final String[] HIS_ME = l("You've been chosen too, haven't you? I can always tell.",
            "He watches you more than the others. You should feel honoured.", "Don't be afraid of him. Be afraid of being forgotten by him.");
    static final String[] HIS_NEWS = l("Nothing happens here that he doesn't know about.", "Nothing. Nothing at all. Why do you ask?",
            "Someone's been asking about me. Tell them nothing.");
    static final String[] HIS_KNOW = l("...not here. Not in daylight. Find me at the edge of the village, after dark.",
            "Shh. Tonight. At the edge of the village. Come alone.");

    /** One of his, at night, masked, at the edge of the village. */
    static final String[] NIGHT_GREET = l("He said you'd come.", "You found me. He said you would.", "Shh. Speak softly. He's listening.");
    static final String[] NIGHT_WHO = l("I was a {job} once. Now I'm his. It's quieter this way.",
            "My name was {name}. He gave me a better one, but I'm not allowed to say it.", "I keep watch for him. Someone has to.");
    static final String[] OFFER_FETCH = l("He needs {count} {item}. Bring them to me before the third night.",
            "Bring me {count} {item}. Don't ask what for. Three nights.");
    static final String[] OFFER_LIGHTS = l("The village is too bright. Put out {count} of their lights before dawn.",
            "He can't come close while the lamps burn. Put out {count} of them tonight.");
    static final String[] OFFER_TOTEMS = l("Take these. Stand {count} of his figures up among their houses. Three nights.",
            "He wants them to find his figures in the morning. {count} of them, in the village. Here.");
    static final String[] OFFER_MARKS = l("Draw his mark on {count} of their walls. They should see it when they wake. Three nights.",
            "{count} marks, on their houses. You'll need the charcoal. Three nights.");
    static final String[] OFFER_PAGES = l("Nail these up where they walk. {count} pages. Three nights.",
            "He wrote to them. {count} pages. Put them where they'll have to read them.");
    static final String[] OFFER_BELL = l("Ring their bell tonight. {count} times. Let them lie awake.",
            "Wake them. The bell, {count} times, before dawn. He likes them tired.");
    static final String[] OFFER_ANIMALS = l("Their animals. {count} of them. Leave them where they fall. Three nights.",
            "Kill {count} of their animals. They'll count them in the morning. Three nights.");
    static final String[] OFFER_GOLEM = l("Their iron guard. It sees too much. Bring it down. Three nights.",
            "The golem stands between him and them. Break it. Three nights.");
    static final String[] WORK_DONE = l("It's done. He saw. Something's waiting in your bag.", "Good. They'll talk about it in the morning. He left you something.");
    static final String[] ALREADY = l("You already have work. Finish it first.", "One task at a time. He's patient. I'm not.");
    static final String[] ACCEPT = l("Good. He'll know if you don't.", "Then go. Quietly.");
    static final String[] DECLINE = l("Then go home. Lock your door. Not that it helps.", "He'll remember you said no.");
    static final String[] DELIVERED = l("Good. He'll be pleased. This is for you.", "Yes. That's what he wanted. Take this.");
    static final String[] NOT_ENOUGH = l("That's not all of it. {count} {item}, I said.", "Not enough. Come back with all of it.");
    static final String[] LIGHTS_DONE = l("The village is darker. He's pleased. Something's waiting in your bag.",
            "Good. I can see the stars from here now. He left you something.");
    static final String[] DAY_DONE = l("Not now. Not in daylight.", "Later. When the lamps are out.");

    /** Overheard as you walk by, once they suspect you (by how sure they are: [0] suspect, [1] sure). */
    static final String[][] WHISPER = {
            l("...that's the one.", "...out by the trees again last night...", "...don't stare. they'll notice...", "...keep the children inside..."),
            l("...his. they're his.", "...lock the doors when they pass...", "...the mask. I saw the mask...", "...why do we let them stay?...")};

    // ================================================================ what you've done to them (see Bloodshed)
    // (Plain talk. People in shock don't make clever remarks: they repeat themselves, get stuck on small things,
    // ask questions they don't want answered, and say the obvious.)

    /** Screamed by someone who just watched you kill {victim}. */
    static final String[] SCREAM = l("{victim}! Oh no, no, no...", "Help! Somebody! They killed {victim}!", "What did you do?! What did you DO?!",
            "{victim}? {victim}, get up. Get up!", "Somebody get help! Please!");
    /** They saw you kill {victim} with their own eyes. */
    static final String[] WITNESS = l("Don't come near me. I saw you. I saw what you did to {victim}.",
            "Why did you do that? {victim} wasn't doing anything. We were just talking.",
            "I keep seeing it. Every time I close my eyes. Please just leave me alone.",
            "Stay over there. I mean it. Stay over there.",
            "{victim} was going to show me the new calf today. That's what we were talking about. And you just...",
            "I can't... I can't talk to you. I'm sorry. I can't.");
    /** The village knows you're the one who killed {victim}. */
    static final String[] KNOWN = l("Everyone knows it was you. With {victim}. Somebody saw.",
            "I don't want any trouble. Please just keep walking.", "You're the one who killed {victim}, aren't you. Don't lie to me.",
            "We've been locking our doors because of you. Do you know that?",
            "My husband says I shouldn't even look at you. I don't know why I'm talking to you.",
            "Why are you still here? Why would you stay?");
    /** The few left, after you've killed most of them. */
    static final String[] BEG = l("Please don't. Please. I'll do whatever you want.", "I won't tell anyone. I swear. I won't say anything to anyone.",
            "Please, I just want to live. That's all. Please.", "You can have the house. Everything in it. Just let me go.",
            "Is it because of something we did? Just tell me what we did. Please.", "Please. I'm begging you. I'm sorry. Whatever it is, I'm sorry.",
            "There's {count} of them dead. {count}. I counted. Please don't make it more.");
    static final String[] BEG_LAST = l("Everyone's gone. I keep knocking on doors and nobody answers. Please...",
            "I'm the only one left, aren't I? I'm the only one.", "I dug a grave for {victim} this morning. I couldn't do the others. There were too many.");
    /** Spared: they thank you, and give you what they have. */
    static final String[] SPARED = l("Thank you. Oh, thank you. Here, take this, take all of it, I don't need it.",
            "I'm going. I'm going right now. Here, this is everything I've got.", "Thank you. I... thank you. Here. Please take it.");
    /** One of his: you killed someone in the village, and he's pleased. */
    static final String[] HIS_APPROVES = l("I saw you with {victim}. Don't worry, I won't say anything. He was pleased.",
            "{victim} always asked too many questions anyway.", "Good. He'll like that. He didn't like {victim}.");
    /** You hit them (and they lived). */
    static final String[] HIT = l("You hit me! What's wrong with you?", "Don't touch me again. I mean it.",
            "That still hurts, you know. What do you want?", "Is this about the emeralds? Because I gave you a fair price.");
    /** You said you'd hurt them. */
    static final String[] THREATENED = l("I remember what you said to me. Stay back.", "I told my sister what you said. She said I should tell the golem.",
            "I didn't sleep last night because of you. I kept hearing things.", "What do you want now? You're scaring me.");
    /** You've insulted them enough that they're done with you. */
    static final String[] COLD = l("I'm not talking to you.", "No. Go bother someone else.", "Nope. Not today.", "I've got work to do.");
    /** People have died here, and nobody saw who did it. */
    static final String[] RUMOUR = l("Did you hear about {victim}? They found them by the path this morning. Dead.",
            "Somebody killed {victim}. Somebody here. I keep looking at everyone and wondering.",
            "We're keeping the kids inside now. Somebody killed {victim} and nobody knows who.",
            "That's {count} people now. {count}. And nobody saw anything? How does nobody see anything?",
            "Were you around when {victim} died? Sorry. Everyone's asking everyone. I don't know what else to do.");
    /** News, once they know you did it. */
    static final String[] NEWS_KNOWN = l("We buried {victim} yesterday. But you know that.",
            "There's no news. Everybody's just scared. Of you.", "People are talking about leaving. Because of what you did.");
    static final String[] REFUSE_KILLER = l("Trade? With you? No.", "I'm not taking your emeralds. Not after {victim}.", "No. Please just go.");
    static final String[] TAKE_ANYTHING = l("Take whatever you want. You don't have to pay. Just please don't hurt me.",
            "Anything. Take anything you like.");

    // ---------------------------------------------------------------- answers to buttons
    static final String[] SORRY_KILLER = l("Sorry? You're sorry? {victim} is dead.", "That doesn't fix anything.",
            "I don't care if you're sorry. Just stay away from me.");
    static final String[] SORRY_THREAT = l("...Okay. Just don't say stuff like that. It's not funny.", "Fine. But I'm keeping an eye on you.");
    static final String[] CALM_KILLER = l("I don't believe you.", "You're still holding it. Why are you still holding it?",
            "{victim} probably thought that too.");
    static final String[] CALM_BEG = l("Really? You mean it? Okay. Okay...", "Please mean it. Please.");
    static final String[] FLEE = l("No! Get away from me! Help!", "Somebody help me!", "No, no, no, please!");

    // ---------------------------------------------------------------- what you typed: threats, insults, kindness
    /** You threatened one who frightens easily: they run. */
    static final String[] THREAT_AFRAID = l("What? Why would you say that? I haven't done anything to you!", "Please don't. I'm going. I'm going.",
            "Help! Somebody! This one's threatening me!", "You're joking. You're joking, right?");
    /** You threatened one who doesn't. */
    static final String[] THREAT_BRAVE = l("Go on then. The golem's right there.", "Say that again and I'm ringing the bell. Everyone'll come running.",
            "I'm not scared of you. Get out of my shop.", "Yeah? I've got a hammer and I've been using it all day. Try me.");
    /** You threatened someone who already watched you kill. */
    static final String[] THREAT_WITNESS = l("I know you would. I saw what you did to {victim}. Please don't.", "No. No, please. Not like {victim}.");
    static final String[] INSULTED = l("Wow. Okay.", "Excuse me? What did I ever do to you?", "That's a horrible thing to say.",
            "Fine. Forget I said anything.", "Rude. I was being nice to you.");
    static final String[] INSULTED_AGAIN = l("Again? Really?", "Keep talking like that and nobody here will trade with you.",
            "I'm telling everyone what you're like, you know.");
    static final String[] KIND = l("Oh! Thank you. That's nice of you.", "Ha. Thanks. You're alright.", "Aw. That's sweet. Nobody says stuff like that anymore.",
            "Thanks. I needed that, honestly.");
    /** You owned up to killing someone. */
    static final String[] CONFESSED = l("You did what? You... you're serious? Get away from me!", "Why are you telling me this? Why me?",
            "Don't come any closer. I'll scream. I swear I'll scream.", "Are you going to do it to me too?");
    /** You told them someone (or everyone) is dead, and it isn't true as far as they know. */
    static final String[] DEATH_NEWS = l("Dead? What do you mean dead? Who?", "Don't say that. That's not funny.",
            "What? I just saw everyone at the well this morning.", "Dead how? What happened? Was it the thing in the woods?");
    /** You told them, and it's true: they've seen the bodies, or noticed the quiet. */
    static final String[] DEATH_NEWS_TRUE = l("I know. I found {victim}. I can't stop shaking.", "I know. It's so quiet. Nobody's opening their doors.",
            "{count} of us. Who would do this? Did you see who did it?", "I thought something was wrong. Nobody came to the market today.");
    /** You told them, and they know it was you. */
    static final String[] DEATH_NEWS_KILLER = l("I know they're dead. You killed them!", "Why are you telling me? You were there. You did it.",
            "Why are you saying it like that? Like it's news?", "And I'm next. That's what you mean, isn't it?");
}
