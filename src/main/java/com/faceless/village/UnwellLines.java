package com.faceless.village;

/** What villagers say about somebody's cough (see Unwell). */
final class UnwellLines {
    private UnwellLines() {}

    private static String[] l(String... lines) {
        return lines;
    }

    /** Out loud, when they hear it. */
    static final String[] HEARS = l("Not so near, please.", "Cover your mouth, would you?", "That's the woods cough. My uncle had that.", "Keep that away from the bread.",
            "Go home to bed, {player}.", "I've got children in the house. Stand over there.", "Again? That's three times since the well.");
    static final String[] HEARS_BLOOD = l("Is that blood? Stay back.", "Don't come any closer. Please.", "There's blood on your sleeve.", "Somebody fetch the cleric. I'm not going near them.",
            "Not on the path! We walk there!", "The miller coughed like that. He was gone by Friday.");
    static final String[] KIND_HEARS = l("That sounds sore. Come here a moment.", "You poor thing. How long have you had that?", "Sit down before you fall down, {player}.", "You want something hot for that.");
    /** ...and one of the kind ones hands you something. */
    static final String[] GIVES = l("Here, take this. It's for your chest.", "I had this put by for the winter. You need it more.", "Take it. It tastes awful, that's how you know.", "Here. Don't argue, just drink it.");
    /** To each other. */
    static final String[] GOSSIP = l("...coughing like that, and still walking about...", "...I washed the door handle after...", "...that's how it started with Bess, just the same...",
            "...you can hear it right across the square...", "...they were in the woods again, that's where they got it...", "...I moved my little one to the back room...", "...didn't touch the change, I left it on the counter...");

    /** When you come up to one of them. */
    static final String[] GREETS = l("I can hear you're no better. I'll stay on this side, if you don't mind.", "You've still got that cough. Have you seen anyone about it?",
            "Say what you need from there, please. I've a family.", "They told me you were ill. Is it catching?");
    static final String[] GREETS_BAD = l("You're grey. You should be in bed, not out here.", "That's blood on your chin. Please don't touch anything.", "You can hardly stand. What happened to you out there?",
            "I'll be quick, if it's all the same to you. You don't look well at all.");
    static final String[] KIND_GREETS = l("There you are. I heard about that cough. Let me look at you.", "You're no better, are you? Ask me about it, I may have something.", "Come and sit down. You look worn out.");
    static final String[] BETTER = l("You've stopped coughing! We were worried.", "You've got some colour back. Good.", "You sound better. I can open the shutters again.", "No more cough? I'm glad. I thought we'd lose you.");
    static final String[] ABOUT = l("They say you're ill. They say you got it in the woods.", "People hold their breath when you go past. I'm sorry, but they do.", "Mostly they talk about your cough. The smith won't shake your hand.",
            "Somebody wanted you to sleep outside the village until it's gone. I said no.");

    /** "I've got this cough." */
    static final String[] CLERIC_GIVES = l("I keep a bottle ready for this. Drink it all. It won't cure you, it'll only quiet it. Stay out of the woods and it goes by itself.",
            "Here, a bitter tonic. A few minutes' peace. If it comes back worse, you've been near him again, haven't you?");
    static final String[] HERBS_GIVEN = l("I picked these this morning. Put the bottle in the furnace first, it's no good cold.", "Take this. Boil it, over a fire or in the furnace, then drink it. It's bitter, but you can breathe after.");
    static final String[] RECIPE = l("My gran boiled a dandelion, a daisy and a brown mushroom in a bottle of water. It was foul. It worked for a bit.",
            "Dandelion, a poppy, a brown mushroom, all in a bottle of water. Then boil it. Stay out of the woods for a day or two after.",
            "I've nothing left to give you. But it's only weeds: dandelion, cornflower and a brown mushroom, in water, boiled.");
    static final String[] ASK = l("Ask {who}. They keep things for that.", "I can't help you, but {who} might. They gave my sister something once.", "Go and see {who}. And please keep your scarf over your mouth on the way.");

    /** His. */
    static final String[] HIS = l("That's a lovely cough. I had one just like it, at the start.", "It only hurts while you fight it.", "He's in your chest. Can you feel him, when you breathe in?", "Don't take anything for it. He'd be so disappointed.");
}
