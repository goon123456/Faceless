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
        SPEC = b.build();
    }

    private FacelessConfig() {}

    public static String groqKey() {
        return SPEC.isLoaded() ? GROQ_API_KEY.get().trim() : "";
    }

    public static String assemblyKey() {
        return SPEC.isLoaded() ? ASSEMBLYAI_API_KEY.get().trim() : "";
    }
}
