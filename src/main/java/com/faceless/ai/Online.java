package com.faceless.ai;

import com.faceless.config.FacelessConfig;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import javax.annotation.Nullable;

/**
 * Whoever writes what they all say, of the services there's a key for. In this order: ChatGPT, if there's a key for it
 * (it's paid for, and the best of them); then the free service, whichever that is (the key says: Google Gemini,
 * OpenRouter, NVIDIA, or any address that answers the same way, a model on your own computer included); then Groq. One
 * that can't answer is passed over for the next, so there's nearly always somebody.
 *
 * <p>Small things (two of them talking among themselves, what's worth remembering) go to the cheaper models, and stop
 * first when a free allowance is running out: what's left of it is for talking to people.
 */
public final class Online {
    private Online() {}

    @Nullable private static volatile Service openai, free, groq;

    /** Where the free key goes, by what it looks like; or by the address written in front of it ("https://... key"). Null: no telling. */
    @Nullable
    static String[] place(String entered) {
        String e = entered == null ? "" : entered.trim();
        if (e.isEmpty()) return null;
        String[] parts = e.split("\\s+", 2);
        if (parts[0].startsWith("http://") || parts[0].startsWith("https://")) {
            String at = parts[0].replaceAll("/+$", "").replaceAll("/chat/completions$", "");
            return local(at) || at.startsWith("https://") ? new String[]{Service.Kind.OTHER.name(), host(at), at, parts.length > 1 ? parts[1].trim() : ""} : null;
        }
        if (e.startsWith("gsk_")) return new String[]{Service.Kind.GROQ.name(), "Groq", "https://api.groq.com/openai/v1", e};
        if (e.startsWith("sk-or-")) return new String[]{Service.Kind.OPENROUTER.name(), "OpenRouter", "https://openrouter.ai/api/v1", e};
        if (e.startsWith("nvapi-")) return new String[]{Service.Kind.NVIDIA.name(), "NVIDIA", "https://integrate.api.nvidia.com/v1", e};
        if (e.startsWith("AIza") || e.startsWith("AQ.")) return new String[]{Service.Kind.GEMINI.name(), "Google Gemini", "https://generativelanguage.googleapis.com/v1beta/openai", e};
        return null;
    }

    /** (A key's never sent in the clear, but to this computer or this house.) */
    private static boolean local(String at) {
        String h = host(at);
        return h.equals("localhost") || h.equals("127.0.0.1") || h.startsWith("192.168.") || h.startsWith("10.");
    }

    private static String host(String at) {
        try {
            String h = URI.create(at).getHost();
            return h == null ? "" : h.toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    /** Every service there's a key for, in the order they're asked. */
    private static List<Service> services() {
        List<Service> all = new ArrayList<>();
        String key = FacelessConfig.openaiKey();
        // (what used to be the setting for it: that one's long been bettered)
        String model = FacelessConfig.OPENAI_MODEL.get().trim().equals("gpt-4o-mini") ? "" : FacelessConfig.OPENAI_MODEL.get();
        if (!key.isEmpty()) all.add(openai = keep(openai, Service.Kind.OPENAI, "ChatGPT", "https://api.openai.com/v1", key, model));
        String[] at = place(FacelessConfig.freeKey());
        if (at != null) all.add(free = keep(free, Service.Kind.valueOf(at[0]), at[1], at[2], at[3], FacelessConfig.FREE_MODEL.get()));
        key = FacelessConfig.groqKey();
        if (!key.isEmpty()) all.add(groq = keep(groq, Service.Kind.GROQ, "Groq", "https://api.groq.com/openai/v1", key, FacelessConfig.GROQ_MODEL.get()));
        return all;
    }

    private static Service keep(@Nullable Service had, Service.Kind kind, String name, String base, String key, String model) {
        return had != null && had.same(kind, base, key, model) ? had : new Service(kind, name, base, key, model);
    }

    /** Before anybody's said a word: finds out who's answering today (once in a while; costs next to nothing). */
    public static void warm() {
        for (Service s : services()) s.scout();
    }

    /** Is there a key for any of them? */
    static boolean any() {
        return !FacelessConfig.openaiKey().isEmpty() || !FacelessConfig.groqKey().isEmpty() || place(FacelessConfig.freeKey()) != null;
    }

    /** Is there enough to go round, just now, for things nobody asked for? */
    public static boolean plenty() {
        if (!any()) return false;
        for (Service s : services()) if (s.ready() && !s.low(s.using)) return true;
        return false;
    }

    /**
     * Sends a request ({@code messages}, {@code temperature}, {@code max_tokens}, {@code response_format}; no model) and
     * completes with the text of the answer. {@code small}: nobody's stood waiting on it.
     */
    static CompletableFuture<String> chat(JsonObject request, int seconds, boolean small) {
        List<Service> all = services();
        if (all.isEmpty()) return CompletableFuture.failedFuture(new IllegalStateException("no AI key set"));
        long until = System.currentTimeMillis() + seconds * 1000L;
        CompletableFuture<String> got = null;
        for (int i = 0; i < all.size(); i++) {
            Service s = all.get(i);
            // (one that's slow mustn't use up everybody's time)
            long by = i + 1 < all.size() ? until - Math.min(4000, seconds * 330L) : until;
            if (got == null) got = s.chat(request, by, small);
            else got = got.handle((text, error) -> error == null && text != null && !text.isBlank() ? CompletableFuture.completedFuture(text) : s.chat(request, by, small)).thenCompose(f -> f);
        }
        return got;
    }

    /** One question, one plain-text answer ({@code system}: who's answering and how). */
    public static CompletableFuture<String> ask(String system, String user, double temperature, int maxTokens) {
        return chat(request(system, user, temperature, maxTokens), 12, true);
    }

    static JsonObject request(String system, String user, double temperature, int maxTokens) {
        JsonArray messages = new JsonArray();
        messages.add(message("system", system));
        messages.add(message("user", user));
        JsonObject body = new JsonObject();
        body.add("messages", messages);
        body.addProperty("temperature", temperature);
        body.addProperty("max_tokens", maxTokens);
        return body;
    }

    static JsonObject message(String role, String content) {
        JsonObject o = new JsonObject();
        o.addProperty("role", role);
        o.addProperty("content", content);
        return o;
    }

    // ================================================================ for whoever runs the place

    /** Tries each of them, and says how it went, a line for each: never a word of any key. */
    public static void test(Consumer<String> tell) {
        List<Service> all = services();
        if (all.isEmpty()) {
            tell.accept(FacelessConfig.freeKey().isEmpty() ? "No keys are set: they use their own lines. Mods > Ambient Woods > Config > Service keys."
                    : "The free key isn't one I know. Write the service's address in front of it, with a space between: https://api.example.com/v1 yourkey");
            return;
        }
        for (Service s : all) {
            long from = System.currentTimeMillis();
            s.fresh();
            s.chat(request("Answer in one short sentence.", "Say hello.", 0.5, 60), from + 30_000L, false).whenComplete((text, error) -> tell.accept(error == null
                    ? s.name + " works (" + s.using + ", " + String.format(Locale.ROOT, "%.1f", (System.currentTimeMillis() - from) / 1000.0) + " seconds)."
                    : s.name + " doesn't work: " + (s.trouble.isEmpty() ? reason(error) : s.trouble) + "."));
        }
    }

    private static String reason(Throwable e) {
        Throwable t = e.getCause() != null ? e.getCause() : e;
        String m = t instanceof IllegalStateException && t.getMessage() != null ? t.getMessage() : "it can't be reached";
        return m.length() > 120 ? m.substring(0, 120) : m;
    }
}
