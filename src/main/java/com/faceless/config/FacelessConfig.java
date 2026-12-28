package com.faceless.config;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * config/ambientwoods-common.toml. Every option is explained in the README; the file itself
 * (which players can open too) only uses plain, neutral wording.
 */
public final class FacelessConfig {
    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.ConfigValue<String> GROQ_API_KEY;

    public static final ModConfigSpec.ConfigValue<String> OPENAI_API_KEY;

    public static final ModConfigSpec.ConfigValue<String> OPENAI_MODEL;
    public static final ModConfigSpec.ConfigValue<String> FREE_API_KEY;
    public static final ModConfigSpec.ConfigValue<String> FREE_MODEL;
    public static final ModConfigSpec.ConfigValue<String> GROQ_MODEL;
    public static final ModConfigSpec.ConfigValue<String> ASSEMBLYAI_API_KEY;
    public static final ModConfigSpec.BooleanValue LISTEN_TO_CHAT;
    public static final ModConfigSpec.BooleanValue LISTEN_TO_VOICE;
    public static final ModConfigSpec.BooleanValue VOICE_ECHO;
    public static final ModConfigSpec.BooleanValue ENDINGS;
    public static final ModConfigSpec.BooleanValue VILLAGER_TALK;
    public static final ModConfigSpec.BooleanValue CORPSES;
    public static final ModConfigSpec.IntValue PARTNER_CHANCE;
    public static final ModConfigSpec.IntValue CAPTURE_CHANCE;
    public static final ModConfigSpec.BooleanValue NAMED_TALK;
    public static final ModConfigSpec.BooleanValue BONDS;
    public static final ModConfigSpec.IntValue BODY_MINUTES;
    public static final ModConfigSpec.IntValue PLAYER_BODY_MINUTES;
    public static final ModConfigSpec.BooleanValue BLOOD;
    public static final ModConfigSpec.BooleanValue PALE_TREES;
    public static final ModConfigSpec.BooleanValue SLENDER_WOODS;
    public static final ModConfigSpec.BooleanValue ATMOSPHERE;
    public static final ModConfigSpec.BooleanValue DARKNESS;
    public static final ModConfigSpec.BooleanValue PUDDLES;
    public static final ModConfigSpec.BooleanValue ROMANCE;
    public static final ModConfigSpec.BooleanValue REAL_RAIN;
    public static final ModConfigSpec.BooleanValue THUNDER;
    public static final ModConfigSpec.BooleanValue PUNISH_FULLBRIGHT;
    public static final ModConfigSpec.BooleanValue CARRIED_LIGHT;
    public static final ModConfigSpec.BooleanValue CAMPS;
    public static final ModConfigSpec.BooleanValue LANDMARKS;
    public static final ModConfigSpec.IntValue RARITY;
    public static final ModConfigSpec.BooleanValue FAST_FORWARD;
    public static final ModConfigSpec.IntValue QUIET_DAYS;
    public static final ModConfigSpec.BooleanValue SUBTLE;
    public static final ModConfigSpec.IntValue TALK_DB;
    public static final ModConfigSpec.IntValue SHOUT_DB;

    static {
        // Comments and names here are deliberately plain: players can read this file too.
        // The README explains every option in full.
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.comment("Optional online services. Leave the keys empty to keep everything offline.").push("services");
        GROQ_API_KEY = b.comment("Groq API key. Set it in game (Mods > this mod > Config, inside a world): it is kept with the world, hidden.",
                        "Anything typed here is moved there, and wiped from this file, the next time the world starts.")
                .define("groqApiKey", "");
        GROQ_MODEL = b.comment("Groq model name (console.groq.com/docs/models), or \"auto\" to use the best one Groq offers.",
                        "A model Groq has retired is skipped automatically.")
                .define("groqModel", "auto");
        OPENAI_API_KEY = b.comment("OpenAI (ChatGPT) API key (platform.openai.com/api-keys). Paid, and the best of the services: asked first when it is set.")
                .define("openaiApiKey", "");
        OPENAI_MODEL = b.comment("OpenAI model name to use with that key, or \"auto\" for the best one (and a cheap one for small things).")
                .define("openaiModel", "auto");
        FREE_API_KEY = b.comment("A key to a free service. Which one is told from the key: Google Gemini (aistudio.google.com/apikey), OpenRouter (openrouter.ai/keys)",
                        "or NVIDIA (build.nvidia.com). For any other that answers like OpenAI's, or a model on your own computer, put its address",
                        "first, then a space, then the key: \"https://api.example.com/v1 yourkey\" or just \"http://localhost:11434/v1\".")
                .define("freeApiKey", "");
        FREE_MODEL = b.comment("Model name to use with that key, or \"auto\" for the best free one it has.")
                .define("freeModel", "auto");
        ASSEMBLYAI_API_KEY = b.comment("AssemblyAI API key (assemblyai.com/dashboard). Enables speech-to-text for voice chat.")
                .define("assemblyAiApiKey", "");
        LISTEN_TO_CHAT = b.comment("Allow replies to chat messages.")
                .define("chatReplies", true);
        b.pop();
        b.comment("Simple Voice Chat integration (optional mod).").push("voice");
        LISTEN_TO_VOICE = b.comment("Use voice chat input.")
                .define("voiceInput", true);
        VOICE_ECHO = b.comment("He keeps short clips of what players say over voice chat and plays them back to other players:",
                        "echoes from the trees, and a friend's voice calling them away. Clips are kept in memory only, never",
                        "saved to disk. (With a speech-to-text key the audio is sent to that service, as all voice input is.)")
                .define("voiceLures", true);
        TALK_DB = b.comment("Loudness, in decibels (-60 quiet to 0 loud), that counts as talking.")
                .defineInRange("talkDecibels", -38, -60, 0);
        SHOUT_DB = b.comment("Loudness, in decibels, that counts as shouting.")
                .defineInRange("shoutDecibels", -18, -60, 0);
        b.pop();
        b.comment("Ambient events.").push("events");
        ENDINGS = b.comment("Allow the long-term finale.")
                .define("finale", true);
        RARITY = b.comment("Event spacing: 1 = frequent, 5 = default, 20 = very rare.")
                .defineInRange("eventSpacing", 5, 1, 20);
        FAST_FORWARD = b.comment("For playtesting: everything comes much sooner (his visits as often as they go, no quiet first days, the",
                        "haunting's stages and his obsession ten to twenty times as fast, puddles in minutes). Off for real play.")
                .define("fastForward", false);
        QUIET_DAYS = b.comment("In-game days with no events for a newly joined player.")
                .defineInRange("newPlayerGraceDays", 3, 0, 30);
        SUBTLE = b.comment("Keep on-screen messages to a minimum.")
                .define("minimalHints", true);
        VILLAGER_TALK = b.comment("Villagers chat with you before trading (right-click opens a talk screen with a Trade button).")
                .define("villagerChat", true);
        CORPSES = b.comment("Creatures and players leave a body when they die (a player's things stay in theirs until searched).")
                .define("bodies", true);
        BODY_MINUTES = b.comment("Minutes a creature's body lies there before it rots away (bodies on hooks and his trees never do).")
                .defineInRange("bodyMinutes", 5, 1, 180);
        PLAYER_BODY_MINUTES = b.comment("Minutes a player's body lies there (holding their things) before it rots away and they spill out.")
                .defineInRange("playerBodyMinutes", 20, 1, 600);
        BLOOD = b.comment("Hits draw blood, which stains the ground for a while.")
                .define("blood", true);
        b.pop();
        ATMOSPHERE = b.comment("The world goes wrong around the haunted: weather that turns for them alone when he's near, lights stuttering,",
                        "crows, sounds in his woods, and seeing and hearing things that aren't there.")
                .define("atmosphere", true);
        DARKNESS = b.comment("The dark is truly dark: caves and unlit rooms are black, and night outside follows the moon.",
                        "A torch, lantern or flashlight in your hand lights the way.")
                .define("darkness", true);
        PUNISH_FULLBRIGHT = b.comment("Anyone whose game uses a brightness trick to see in the dark is torn in half by him, again and again until it's turned off.")
                .define("punishFullbright", true);
        PARTNER_CHANCE = b.comment("How often (percent) he sends one of the named proxies along when he gives a player proxy a job. 0: never.")
                .defineInRange("partnerChance", 35, 0, 100);
        NAMED_TALK = b.comment("The named proxies answer when you talk near them, each in their own way (with an AI key, in their own words).")
                .define("namedTalk", true);
        CAPTURE_CHANCE = b.comment("How often (percent) his proxies take somebody alive instead of killing them: knocked out, and locked in a room in one of their houses,",
                        "to get out of before he comes. Only when there's a house near enough. 0: never.")
                .defineInRange("captureChance", 50, 0, 100);
        BONDS = b.comment("The named proxies (and he himself) can be talked out of killing you, come to care about you, and turn on you if you hurt them.",
                        "Whether that can become a romance is up to the romance setting.")
                .define("bonds", true);
        ROMANCE = b.comment("His dark obsession: he fixes on the one who resists him most, never harms them, and takes away everything",
                        "and everyone they keep close (pets, their village, their friends), until they go to him or break it.")
                .define("romance", true);
        PUDDLES = b.comment("Puddles gather on open ground when it has rained for a while, and dry up after.")
                .define("puddles", true);
        REAL_RAIN = b.comment("Rain falls as separate drops that lean with the wind, thicken in a storm and stop at roofs (off: the game's own rain).",
                        "Only changes how rain is drawn. It turns itself off while a shader pack is in use.")
                .define("rain", true);
        THUNDER = b.comment("Thunderstorms have lightning far off as well as beside you: the sky lights up that way, and the thunder rolls in",
                        "when it would reach you (a crack close by, a boom further off, a rumble from a mile away). Off: the game's own thunder.")
                .define("thunder", true);
        CARRIED_LIGHT = b.comment("Torches, lanterns and the flashlight light the world around whoever holds them.")
                .define("carriedLight", true);
        b.comment("World generation.").push("world");
        PALE_TREES = b.comment("Rare pale, leafless trees grow in forests and taiga (new chunks only).")
                .define("paleTrees", true);
        SLENDER_WOODS = b.comment("His woods (a biome of grey dead trees, fog and his pale trees) take over patches of forest and taiga (new chunks only).")
                .define("slenderWoods", true);
        CAMPS = b.comment("Abandoned camps (a tent, a cold fire, what they left) in his woods and, rarely, in forests (new chunks only).")
                .define("camps", true);
        LANDMARKS = b.comment("Old fire lookout towers and old wells in his woods and, rarely, in forests (new chunks only).")
                .define("landmarks", true);
        b.pop();
        SPEC = b.build();
    }

    private FacelessConfig() {}

    public static boolean corpses() {
        try {
            return !SPEC.isLoaded() || CORPSES.get();
        } catch (IllegalStateException e) {
            return true;
        }
    }

    /** How long a body lies there before it's gone (ticks): a player's, or a creature's. */
    public static int bodyTicks(boolean player) {
        int minutes = player ? 20 : 5;
        try {
            if (SPEC.isLoaded()) minutes = (player ? PLAYER_BODY_MINUTES : BODY_MINUTES).get();
        } catch (IllegalStateException e) {
            // (the defaults)
        }
        return minutes * 60 * 20;
    }

    public static boolean blood() {
        try {
            return !SPEC.isLoaded() || BLOOD.get();
        } catch (IllegalStateException e) {
            return true;
        }
    }

    public static boolean darkness() {
        return SPEC.isLoaded() && DARKNESS.get();
    }

    public static boolean punishFullbright() {
        return !SPEC.isLoaded() || PUNISH_FULLBRIGHT.get();
    }

    public static int partnerChance() {
        return SPEC.isLoaded() ? PARTNER_CHANCE.get() : 35;
    }

    public static int captureChance() {
        return SPEC.isLoaded() ? CAPTURE_CHANCE.get() : 50;
    }

    /** They can be talked round, and come to care about you (haunt/Bonds, haunt/HisHeart). */
    public static boolean bonds() {
        return !SPEC.isLoaded() || BONDS.get();
    }

    /** It can turn into love, for the ones who are grown up. */
    public static boolean love() {
        return bonds() && romance();
    }

    public static boolean namedTalk() {
        return !SPEC.isLoaded() || NAMED_TALK.get();
    }

    public static boolean thunder() {
        return !SPEC.isLoaded() || THUNDER.get();
    }

    public static boolean realRain() {
        return !SPEC.isLoaded() || REAL_RAIN.get();
    }

    public static boolean romance() {
        return !SPEC.isLoaded() || ROMANCE.get();
    }

    public static boolean puddles() {
        return !SPEC.isLoaded() || PUDDLES.get();
    }

    public static boolean carriedLight() {
        return !SPEC.isLoaded() || CARRIED_LIGHT.get();
    }

    public static boolean atmosphere() {
        return !SPEC.isLoaded() || ATMOSPHERE.get();
    }

    public static boolean landmarks() {
        return !SPEC.isLoaded() || LANDMARKS.get();
    }

    public static boolean camps() {
        return CAMPS.get();
    }

    public static boolean slenderWoods() {
        return SLENDER_WOODS.get();
    }

    public static boolean paleTrees() {
        try {
            return !SPEC.isLoaded() || PALE_TREES.get();
        } catch (IllegalStateException e) {
            return true;
        }
    }

    public static boolean villagerTalk() {
        try {
            return !SPEC.isLoaded() || VILLAGER_TALK.get();
        } catch (IllegalStateException e) {
            return true;
        }
    }

    public static String openaiKey() {
        String kept = Secrets.get(Secrets.OPENAI);
        return !kept.isEmpty() ? kept : SPEC.isLoaded() ? OPENAI_API_KEY.get().trim() : "";
    }

    public static String freeKey() {
        String kept = Secrets.get(Secrets.FREE);
        return !kept.isEmpty() ? kept : SPEC.isLoaded() ? FREE_API_KEY.get().trim() : "";
    }

    public static String groqKey() {
        String kept = Secrets.get(Secrets.GROQ);
        return !kept.isEmpty() ? kept : SPEC.isLoaded() ? GROQ_API_KEY.get().trim() : "";
    }

    /** From the admin panel: changed on the spot, and written to the config file. */
    public static void setRarity(int v) {
        RARITY.set(Math.max(1, Math.min(20, v)));
        SPEC.save();
    }

    public static void setQuietDays(int v) {
        QUIET_DAYS.set(Math.max(0, Math.min(30, v)));
        SPEC.save();
    }

    public static void setSubtle(boolean v) {
        SUBTLE.set(v);
        SPEC.save();
    }

    /** Fast-forward (playtesting): how many times faster the slow things go (1 when it's off). */
    public static int pace() {
        return SPEC.isLoaded() && FAST_FORWARD.get() ? 10 : 1;
    }

    public static int rarity() {
        if (pace() > 1) return 1;
        return SPEC.isLoaded() ? RARITY.get() : 5;
    }

    public static int quietDays() {
        if (pace() > 1) return 0;
        return SPEC.isLoaded() ? QUIET_DAYS.get() : 3;
    }

    public static boolean subtle() {
        return !SPEC.isLoaded() || SUBTLE.get();
    }

    /** A hint above the hotbar, unless the server keeps things subtle. */
    public static void hint(net.minecraft.server.level.ServerPlayer player, net.minecraft.network.chat.Component text) {
        if (!subtle()) player.displayClientMessage(text, true);
    }

    public static String assemblyKey() {
        String kept = Secrets.get(Secrets.ASSEMBLY);
        return !kept.isEmpty() ? kept : SPEC.isLoaded() ? ASSEMBLYAI_API_KEY.get().trim() : "";
    }
}
