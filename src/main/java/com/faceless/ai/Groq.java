package com.faceless.ai;

import com.faceless.Faceless;
import com.faceless.config.FacelessConfig;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Talking to Groq. Groq retires models often (the old default, llama-3.3-70b-versatile, is gone), so
 * this asks Groq which models exist and uses the best one available, unless the config names one that
 * still exists; and if a model disappears mid-game, it picks another and tries again once.
 */
public final class Groq {
    private Groq() {}

    private static final String BASE = "https://api.groq.com/openai/v1";
    /** Best first. */
    static final List<String> PREFERRED = List.of("qwen/qwen3.8-27b", "openai/gpt-oss-120b", "openai/gpt-oss-20b",
            "llama-3.3-70b-versatile", "llama-3.1-8b-instant");
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    private static volatile List<String> available; // null until Groq has told us
    private static volatile long askedAt;
    private static final Set<String> GONE = ConcurrentHashMap.newKeySet();
    /** Models that told us to slow down, and until when (Groq's free tier allows only so much per minute). */
    private static final java.util.Map<String, Long> BUSY = new ConcurrentHashMap<>();
    private static volatile String announced = "";

    /** The model to use right now. */
    static String model() {
        String configured = FacelessConfig.GROQ_MODEL.get().trim();
        List<String> av = available;
        boolean auto = configured.isEmpty() || configured.equalsIgnoreCase("auto");
        if (!auto && usable(configured) && (av == null || av.contains(configured))) return announce(configured);
        if (av != null) {
            for (String m : PREFERRED) if (av.contains(m) && usable(m)) return announce(m);
            for (String m : av) if (chatModel(m) && usable(m)) return announce(m);
        }
        for (String m : PREFERRED) if (usable(m)) return m;
        // everything is busy or gone: the least-bad guess
        if (!auto && !GONE.contains(configured)) return configured;
        for (String m : PREFERRED) if (!GONE.contains(m)) return m;
        return PREFERRED.get(0);
    }

    private static boolean usable(String m) {
        Long until = BUSY.get(m);
        return !GONE.contains(m) && (until == null || System.currentTimeMillis() >= until);
    }

    private static String announce(String m) {
        if (!m.equals(announced)) {
            announced = m;
            Faceless.LOGGER.info("Faceless AI: talking through Groq model {}", m);
        }
        return m;
    }

    private static boolean chatModel(String id) {
        String l = id.toLowerCase(java.util.Locale.ROOT);
        return !l.contains("whisper") && !l.contains("guard") && !l.contains("orpheus") && !l.contains("tts") && !l.contains("allam");
    }

    /** Asks Groq which models exist (in the background, at most once an hour). */
    static void refresh() {
        long now = System.currentTimeMillis();
        if (now - askedAt < 3_600_000L || FacelessConfig.groqKey().isEmpty()) return;
        askedAt = now;
        HttpRequest req = HttpRequest.newBuilder(URI.create(BASE + "/models")).timeout(Duration.ofSeconds(15))
                .header("Authorization", "Bearer " + FacelessConfig.groqKey()).GET().build();
        HTTP.sendAsync(req, HttpResponse.BodyHandlers.ofString()).whenComplete((resp, err) -> {
            if (err != null || resp.statusCode() != 200) return;
            try {
                List<String> ids = new ArrayList<>();
                for (JsonElement e : JsonParser.parseString(resp.body()).getAsJsonObject().getAsJsonArray("data")) {
                    JsonObject m = e.getAsJsonObject();
                    if (!m.has("active") || m.get("active").getAsBoolean()) ids.add(m.get("id").getAsString());
                }
                available = ids;
            } catch (RuntimeException ignored) {
                // keep guessing from the preferred list
            }
        });
    }

    /**
     * Sends a chat request ({@code base} without a model) and completes with the reply's text. If the model
     * is gone, or has had enough for this minute, picks another and tries again (twice at most).
     */
    static CompletableFuture<String> chat(JsonObject base, int timeoutSeconds) {
        boolean groq = !FacelessConfig.groqKey().isEmpty(), openai = !FacelessConfig.openaiKey().isEmpty();
        if (!groq) return openai ? openAI(base, timeoutSeconds) : CompletableFuture.failedFuture(new IllegalStateException("no AI key set"));
        refresh();
        CompletableFuture<String> first = send(base, timeoutSeconds, 2);
        if (!openai) return first;
        // Groq couldn't answer (busy, down, a model gone): ask ChatGPT instead, so nobody's left waiting on nothing
        return first.handle((text, error) -> error == null && text != null && !text.isBlank() ? CompletableFuture.completedFuture(text)
                : openAI(base, timeoutSeconds)).thenCompose(f -> f);
    }

    private static volatile boolean openAiWarned;

    /** The same request, to OpenAI (ChatGPT): the second service, for when the first has nothing to say. */
    static CompletableFuture<String> openAI(JsonObject base, int timeoutSeconds) {
        JsonObject body = base.deepCopy();
        body.addProperty("model", FacelessConfig.OPENAI_MODEL.get().trim().isEmpty() ? "gpt-4o-mini" : FacelessConfig.OPENAI_MODEL.get().trim());
        HttpRequest req = HttpRequest.newBuilder(URI.create("https://api.openai.com/v1/chat/completions"))
                .timeout(Duration.ofSeconds(timeoutSeconds))
                .header("Authorization", "Bearer " + FacelessConfig.openaiKey())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                .build();
        return HTTP.sendAsync(req, HttpResponse.BodyHandlers.ofString()).thenCompose(resp -> {
            if (resp.statusCode() == 200) return CompletableFuture.completedFuture(content(resp.body()));
            String b = resp.body() == null ? "" : resp.body();
            if (!openAiWarned) {
                openAiWarned = true;
                Faceless.LOGGER.warn("Faceless AI: OpenAI answered HTTP {} ({})", resp.statusCode(), b.substring(0, Math.min(200, b.length())));
            }
            return CompletableFuture.failedFuture(new IllegalStateException("OpenAI answered HTTP " + resp.statusCode()));
        });
    }

    /** One question, one plain-text answer ({@code system}: who's answering and how). */
    public static CompletableFuture<String> ask(String system, String user, double temperature, int maxTokens) {
        com.google.gson.JsonArray messages = new com.google.gson.JsonArray();
        for (String[] m : new String[][] {{"system", system}, {"user", user}}) {
            JsonObject o = new JsonObject();
            o.addProperty("role", m[0]);
            o.addProperty("content", m[1]);
            messages.add(o);
        }
        JsonObject body = new JsonObject();
        body.add("messages", messages);
        body.addProperty("temperature", temperature);
        body.addProperty("max_tokens", maxTokens);
        return chat(body, 12);
    }

    private static CompletableFuture<String> send(JsonObject base, int timeoutSeconds, int retries) {
        String model = model();
        JsonObject body = base.deepCopy();
        body.addProperty("model", model);
        // the reasoning models think a little before they answer: keep it short (they answer in a second)
        if (model.startsWith("openai/gpt-oss")) body.addProperty("reasoning_effort", "low");
        HttpRequest req = HttpRequest.newBuilder(URI.create(BASE + "/chat/completions"))
                .timeout(Duration.ofSeconds(timeoutSeconds))
                .header("Authorization", "Bearer " + FacelessConfig.groqKey())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                .build();
        return HTTP.sendAsync(req, HttpResponse.BodyHandlers.ofString()).thenCompose(resp -> {
            if (resp.statusCode() == 200) return CompletableFuture.completedFuture(content(resp.body()));
            String b = resp.body() == null ? "" : resp.body();
            if (retries > 0 && (resp.statusCode() == 404 || resp.statusCode() == 400) && b.contains("model")) {
                Faceless.LOGGER.warn("Faceless AI: Groq model {} can't be used ({}); trying another", model, resp.statusCode());
                GONE.add(model);
                askedAt = 0;
                refresh();
                return send(base, timeoutSeconds, retries - 1);
            }
            if (resp.statusCode() == 400 && b.contains("json_validate_failed")) {
                // It answered, just not as JSON: what it wrote is usually the reply itself.
                try {
                    JsonElement fg = JsonParser.parseString(b).getAsJsonObject().getAsJsonObject("error").get("failed_generation");
                    if (fg != null && !fg.isJsonNull() && !fg.getAsString().isBlank()) {
                        return CompletableFuture.completedFuture(fg.getAsString());
                    }
                } catch (RuntimeException ignored) {
                    // fall through to the error
                }
            }
            if (resp.statusCode() == 429) {
                // Too many requests for this model this minute: rest it, and ask another one (each has its own allowance).
                double wait = resp.headers().firstValue("retry-after").map(v -> {
                    try {
                        return Double.parseDouble(v.trim());
                    } catch (NumberFormatException e) {
                        return 10.0;
                    }
                }).orElse(10.0);
                BUSY.put(model, System.currentTimeMillis() + (long) (Math.min(120, Math.max(1, wait)) * 1000));
                String next = model();
                if (retries > 0 && !next.equals(model) && usable(next)) return send(base, timeoutSeconds, retries - 1);
            }
            return CompletableFuture.failedFuture(new IllegalStateException("Groq answered HTTP " + resp.statusCode() + ": "
                    + b.substring(0, Math.min(300, b.length()))));
        });
    }

    private static String content(String body) {
        return JsonParser.parseString(body).getAsJsonObject().getAsJsonArray("choices").get(0).getAsJsonObject()
                .getAsJsonObject("message").get("content").getAsString();
    }
}
