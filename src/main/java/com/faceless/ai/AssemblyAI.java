package com.faceless.ai;

import com.faceless.Faceless;
import com.faceless.config.FacelessConfig;
import com.faceless.voice.VoiceAudio;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import net.minecraft.server.MinecraftServer;

/**
 * Turns a recording of someone talking into text, using AssemblyAI (only if a key is set).
 * Upload the audio, ask for a transcript, then check back every second until it's ready.
 */
public final class AssemblyAI {
    private AssemblyAI() {}

    private static final String BASE = "https://api.assemblyai.com/v2";
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    /** One recording at a time per player; extra speech while waiting is skipped. */
    private static final Set<UUID> BUSY = ConcurrentHashMap.newKeySet();
    private static volatile boolean warnedOnce;

    public static boolean enabled() {
        return !FacelessConfig.assemblyKey().isEmpty();
    }

    public static boolean busy(UUID player) {
        return BUSY.contains(player);
    }

    /**
     * Transcribe 48 kHz mono audio. {@code onText} runs on the server thread with what was said
     * (never called if it failed, or if nothing was said).
     */
    public static void transcribe(MinecraftServer server, UUID player, short[] pcm48k, Consumer<String> onText) {
        transcribe(server, player, pcm48k, (text, words) -> onText.accept(text));
    }

    /** One word of what was said, and when in the recording (milliseconds). */
    public record Word(String text, int startMs, int endMs, float confidence) {}

    /** As {@link #transcribe(MinecraftServer, UUID, short[], Consumer)}, with each word and when it was said. */
    public static void transcribe(MinecraftServer server, UUID player, short[] pcm48k, java.util.function.BiConsumer<String, java.util.List<Word>> onText) {
        String key = FacelessConfig.assemblyKey();
        if (key.isEmpty() || !BUSY.add(player)) return;
        byte[] wav = VoiceAudio.wav(VoiceAudio.downsample3(pcm48k), VoiceAudio.RATE / 3);

        HttpRequest upload = HttpRequest.newBuilder(URI.create(BASE + "/upload"))
                .timeout(Duration.ofSeconds(20))
                .header("Authorization", key)
                .header("Content-Type", "application/octet-stream")
                .POST(HttpRequest.BodyPublishers.ofByteArray(wav))
                .build();

        HTTP.sendAsync(upload, HttpResponse.BodyHandlers.ofString())
                .thenCompose(r -> {
                    String audioUrl = field(check(r), "upload_url");
                    JsonObject body = new JsonObject();
                    body.addProperty("audio_url", audioUrl);
                    body.addProperty("language_detection", true);
                    HttpRequest start = HttpRequest.newBuilder(URI.create(BASE + "/transcript"))
                            .timeout(Duration.ofSeconds(20))
                            .header("Authorization", key)
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                            .build();
                    return HTTP.sendAsync(start, HttpResponse.BodyHandlers.ofString());
                })
                .thenCompose(r -> poll(key, field(check(r), "id"), 0))
                .whenComplete((json, error) -> {
                    BUSY.remove(player);
                    String text = json != null && json.has("text") && !json.get("text").isJsonNull() ? json.get("text").getAsString() : "";
                    if (error != null) {
                        if (!warnedOnce) {
                            warnedOnce = true;
                            Faceless.LOGGER.warn("Faceless voice: AssemblyAI transcription failed ({})", error.getMessage());
                        }
                        return;
                    }
                    java.util.List<Word> words = new java.util.ArrayList<>();
                    try {
                        if (json != null && json.has("words") && json.get("words").isJsonArray()) {
                            for (var e : json.getAsJsonArray("words")) {
                                JsonObject w = e.getAsJsonObject();
                                words.add(new Word(w.get("text").getAsString(), w.get("start").getAsInt(), w.get("end").getAsInt(),
                                        w.has("confidence") && !w.get("confidence").isJsonNull() ? w.get("confidence").getAsFloat() : 1f));
                            }
                        }
                    } catch (RuntimeException ignored) {
                        // (no word timings this time: the text is enough)
                    }
                    if (!text.isBlank()) server.execute(() -> onText.accept(text.trim(), words));
                });
    }

    private static CompletableFuture<JsonObject> poll(String key, String id, int attempt) {
        if (attempt > 40) return CompletableFuture.failedFuture(new IllegalStateException("transcript took too long"));
        HttpRequest get = HttpRequest.newBuilder(URI.create(BASE + "/transcript/" + id))
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", key)
                .GET()
                .build();
        return CompletableFuture.supplyAsync(() -> null, CompletableFuture.delayedExecutor(attempt == 0 ? 700 : 1000, TimeUnit.MILLISECONDS))
                .thenCompose(ignored -> HTTP.sendAsync(get, HttpResponse.BodyHandlers.ofString()))
                .thenCompose(r -> {
                    JsonObject json = JsonParser.parseString(check(r)).getAsJsonObject();
                    String status = json.has("status") ? json.get("status").getAsString() : "";
                    return switch (status) {
                        case "completed" -> CompletableFuture.completedFuture(json);
                        case "error" -> CompletableFuture.failedFuture(new IllegalStateException(
                                json.has("error") ? json.get("error").getAsString() : "transcription error"));
                        default -> poll(key, id, attempt + 1);
                    };
                });
    }

    private static String check(HttpResponse<String> r) {
        if (r.statusCode() / 100 != 2) {
            String b = r.body() == null ? "" : r.body();
            throw new IllegalStateException("AssemblyAI answered HTTP " + r.statusCode() + ": " + b.substring(0, Math.min(200, b.length())));
        }
        return r.body();
    }

    private static String field(String body, String name) {
        return JsonParser.parseString(body).getAsJsonObject().get(name).getAsString();
    }
}
