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
                .whenComplete((text, error) -> {
                    BUSY.remove(player);
                    if (error != null) {
                        if (!warnedOnce) {
                            warnedOnce = true;
                            Faceless.LOGGER.warn("Faceless voice: AssemblyAI transcription failed ({})", error.getMessage());
                        }
                        return;
                    }
                    if (text != null && !text.isBlank()) server.execute(() -> onText.accept(text.trim()));
                });
    }

    private static CompletableFuture<String> poll(String key, String id, int attempt) {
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
                        case "completed" -> CompletableFuture.completedFuture(
                                json.has("text") && !json.get("text").isJsonNull() ? json.get("text").getAsString() : "");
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
