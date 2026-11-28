package com.faceless.config;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * config/faceless-common.toml (also editable in-game: Mods > Faceless > Config).
 *
 * The AI keys are optional. Without them he still answers, using hand-written replies.
 * With them, what players write to him (signs, books, chat, and voice transcripts) is sent to
 * the AI service so he can answer in his own words. Keep this file private: it holds your keys.
 */
public final class FacelessConfig {
    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.ConfigValue<String> GROQ_API_KEY;
    public static final ModConfigSpec.ConfigValue<String> GROQ_MODEL;
    public static final ModConfigSpec.ConfigValue<String> ASSEMBLYAI_API_KEY;
    public static final ModConfigSpec.BooleanValue LISTEN_TO_CHAT;
    public static final ModConfigSpec.BooleanValue LISTEN_TO_VOICE;
    public static final ModConfigSpec.BooleanValue ENDINGS;
    public static final ModConfigSpec.IntValue RARITY;
    public static final ModConfigSpec.IntValue QUIET_DAYS;
    public static final ModConfigSpec.BooleanValue SUBTLE;
    public static final ModConfigSpec.IntValue TALK_DB;
    public static final ModConfigSpec.IntValue SHOUT_DB;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.comment("Optional AI. Leave keys empty to use his built-in replies.",
                "When a key is set, messages players write to him are sent to that service.").push("ai");
        GROQ_API_KEY = b.comment("Groq API key (https://console.groq.com/keys). Lets him write his own replies.")
                .define("groqApiKey", "");
        GROQ_MODEL = b.comment("Groq model to use. If replies stop working, Groq may have retired it: pick a current model",
                        "from https://console.groq.com/docs/models.")
                .define("groqModel", "llama-3.3-70b-versatile");
        ASSEMBLYAI_API_KEY = b.comment("AssemblyAI API key (https://www.assemblyai.com/dashboard). Lets him understand",
                        "what you say over Simple Voice Chat.")
                .define("assemblyAiApiKey", "");
        LISTEN_TO_CHAT = b.comment("Whether he answers chat messages that mention him (or when he's near).")
                .define("listenToChat", true);
        b.pop();
        b.comment("Simple Voice Chat (optional mod). Loudness works without any key;",
                "understanding words needs the AssemblyAI key above.").push("voice");
        LISTEN_TO_VOICE = b.comment("Whether he listens to voice chat. With an AssemblyAI key, what everyone says",
                        "over voice chat is sent to AssemblyAI to be written down, and he answers when it's about him.")
                .define("listenToVoice", true);
        TALK_DB = b.comment("How loud (in decibels, -60 quiet to 0 loudest) counts as talking in the Dead Forest.",
                        "Raise it if he hears you too easily, lower it if he never does.")
                .defineInRange("talkDecibels", -38, -60, 0);
        SHOUT_DB = b.comment("How loud counts as shouting in the Dead Forest: he comes straight for you.")
                .defineInRange("shoutDecibels", -18, -60, 0);
        b.pop();
        b.comment("The story's endings.").push("story");
        ENDINGS = b.comment("Whether he waits at the Dead Forest door with his question, and the endings happen.",
                        "Some endings are real (killed, erased, taken, heartbroken); an op can undo them with",
                        "/faceless undoending, or anyone can by leaving a Totem of Undying in that player's shrine barrel.")
                .define("endings", true);
        RARITY = b.comment("How rare everything is. 1 = the original pace; 5 = five times rarer and slower (a first",
                        "faint sighting after several hours of play); higher = rarer still.")
                .defineInRange("rarity", 5, 1, 20);
        QUIET_DAYS = b.comment("In-game days of complete quiet for each player when they first join (20 minutes each).")
                .defineInRange("quietDays", 3, 0, 30);
        SUBTLE = b.comment("Hide game-like hints (affection messages, page counters, mission counters, banners),",
                        "so nobody can easily tell what's going on.")
                .define("subtle", true);
        b.pop();
        SPEC = b.build();
    }

    private FacelessConfig() {}

    public static String groqKey() {
        return SPEC.isLoaded() ? GROQ_API_KEY.get().trim() : "";
    }

    public static int rarity() {
        return SPEC.isLoaded() ? RARITY.get() : 5;
    }

    public static int quietDays() {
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
        return SPEC.isLoaded() ? ASSEMBLYAI_API_KEY.get().trim() : "";
    }
}
