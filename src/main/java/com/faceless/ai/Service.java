package com.faceless.ai;

import com.faceless.Faceless;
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
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One online service that writes text: ChatGPT, Groq, Google Gemini, OpenRouter... They all answer to the same kind of
 * request, near enough; what differs is the address, which models they have, and what they're fussy about, and that's
 * found out here: which models exist is asked, a model that's gone or has had enough for now is stepped over, and
 * anything in a request a service won't take is left out from then on.
 */
final class Service {
    enum Kind { OPENAI, GROQ, GEMINI, OPENROUTER, NVIDIA, OTHER }

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    private static final Pattern RETRY = Pattern.compile("retry in ([0-9.]+)s");
    private static final Pattern VERSION = Pattern.compile("(\\d+(?:\\.\\d+)?)");

    final Kind kind;
    final String name, base, key;
    /** The model asked for in the settings, or "" to pick the best there is. */
    private final String wanted;

    private volatile List<String> available;
    private volatile long askedAt;
    private final Set<String> gone = ConcurrentHashMap.newKeySet();
    /** Models that said to slow down, and until when. */
    private final Map<String, Long> busy = new ConcurrentHashMap<>();
    /** Models that say how many requests they've left, and how many there were to start with. */
    private final Map<String, int[]> left = new ConcurrentHashMap<>();
    /** What a model won't take: 0: takes everything; 1: no temperature or effort; 2: nor being told to write JSON. */
    private final Map<String, Integer> plain = new ConcurrentHashMap<>();
    /** The model that's answering, and in good time: it's kept to till it lets us down ("" for none yet). */
    private volatile String settled = "";
    /** When the better ones were last tried, and when one last said it had had enough. */
    private volatile long scoutedAt, limitedAt;
    /** It won't have the key: not worth asking again for a while. */
    private volatile long refusedUntil;
    volatile String using = "", trouble = "";

    Service(Kind kind, String name, String base, String key, String wanted) {
        this.kind = kind;
        this.name = name;
        this.base = base;
        this.key = key;
        String w = wanted == null ? "" : wanted.trim();
        this.wanted = w.equalsIgnoreCase("auto") ? "" : w;
    }

    boolean same(Kind kind, String base, String key, String wanted) {
        String w = wanted == null || wanted.trim().equalsIgnoreCase("auto") ? "" : wanted.trim();
        return this.kind == kind && this.base.equals(base) && this.key.equals(key) && this.wanted.equals(w);
    }

    // ================================================================ which model

    /** Best first, for talking to a player; and for the small things nobody's waiting on. */
    private List<String> preferred(boolean small) {
        return switch (kind) {
            case OPENAI -> small ? List.of("gpt-6-luna", "gpt-6.1-terra", "gpt-6.2-sol", "gpt-4o-mini") : List.of("gpt-6.2-sol", "gpt-6.1-terra", "gpt-6-luna", "gpt-4o-mini");
            case GROQ -> small ? List.of("openai/gpt-oss-120b", "openai/gpt-oss-20b", "qwen/qwen3.8-27b") : List.of("qwen/qwen3.8-27b", "openai/gpt-oss-120b", "openai/gpt-oss-20b");
            default -> List.of();
        };
    }

    /** What to look for in the names of the rest, best first. */
    private static final List<String> GOOD = List.of("gpt-oss-120b", "qwen3", "llama-3.3-70b", "llama-4", "mistral-medium", "mistral-large", "command-a", "nemotron", "glm", "gemma", "mistral-small",
            "gpt-oss", "llama", "qwen", "mistral");

    private static boolean talks(String id) {
        String l = id.toLowerCase(Locale.ROOT);
        for (String no : List.of("whisper", "guard", "orpheus", "tts", "allam", "embed", "image", "audio", "live", "vision", "ocr", "coder", "codestral", "moderation", "rerank", "robotics",
                "veo", "imagen", "lyria", "transcribe", "realtime", "safety", "reward", "parse", "computer-use", "deep-research", "aqa")) if (l.contains(no)) return false;
        return true;
    }

    /** The models worth trying right now, best first. */
    private List<String> models(boolean small) {
        List<String> all = new ArrayList<>(), av = available;
        if (!wanted.isEmpty()) all.add(wanted);
        for (String m : preferred(small)) if (av == null || av.contains(m)) all.add(m);
        if (av != null) {
            if (kind == Kind.GEMINI) {
                // (the "flash" ones are the free ones; the newest first; the "lite" ones for small things, or when the rest are busy)
                List<String> flash = new ArrayList<>();
                for (String m : av) if (m.contains("gemini") && m.contains("flash") && talks(m)) flash.add(m);
                flash.sort((a, b) -> {
                    boolean la = a.contains("lite"), lb = b.contains("lite");
                    if (la != lb) return la == small ? -1 : 1;
                    boolean pa = a.contains("preview") || a.contains("exp"), pb = b.contains("preview") || b.contains("exp");
                    if (pa != pb) return pa ? 1 : -1;
                    return Double.compare(version(b), version(a));
                });
                all.addAll(flash);
                for (String m : av) if (m.contains("gemma") && talks(m)) all.add(m);
            } else {
                // (on OpenRouter only the ones that cost nothing)
                List<String> ok = new ArrayList<>();
                for (String m : av) if (talks(m) && (kind != Kind.OPENROUTER || m.endsWith(":free"))) ok.add(m);
                for (String g : GOOD) for (String m : ok) if (m.contains(g) && !all.contains(m)) all.add(m);
                if (kind != Kind.OPENAI) for (String m : ok) if (!all.contains(m)) all.add(m);
            }
        } else if (all.isEmpty()) {
            if (kind == Kind.GEMINI) all.add("gemini-flash-latest");
            if (kind == Kind.OPENROUTER) all.add("openrouter/free");
        }
        long now = System.currentTimeMillis();
        all.removeIf(m -> gone.contains(m) || busy.getOrDefault(m, 0L) > now);
        if (!small && wanted.isEmpty() && all.remove(settled)) all.add(0, settled);
        return all;
    }

    private static double version(String id) {
        Matcher m = VERSION.matcher(id);
        return m.find() ? Double.parseDouble(m.group(1)) : 0;
    }

    /** Whoever runs the place wants to know how it is now: not how it was a minute ago. */
    void fresh() {
        busy.clear();
        refusedUntil = 0;
        limitedAt = 0;
        trouble = "";
        settled = "";
    }

    /** Anything here that could answer just now? */
    boolean ready() {
        return System.currentTimeMillis() >= refusedUntil && (available == null || !models(false).isEmpty());
    }

    /** Running low on what it'll do in a day (or a minute): what's left is for talking to people. */
    boolean low(String model) {
        // (some never say how much is left: only, all at once, that it's gone)
        if (System.currentTimeMillis() - limitedAt < 600_000L) return true;
        int[] l = left.get(model);
        return l != null && l[1] > 0 && l[1] <= 5000 && l[0] < Math.max(10, l[1] / 5);
    }

    /** Asks which models there are; at most once an hour. Always completes. */
    private CompletableFuture<Void> refresh() {
        long now = System.currentTimeMillis();
        if (now - askedAt < 3_600_000L) return CompletableFuture.completedFuture(null);
        askedAt = now;
        HttpRequest.Builder req = HttpRequest.newBuilder(URI.create(base + "/models")).timeout(Duration.ofSeconds(8));
        if (!key.isEmpty()) req.header("Authorization", "Bearer " + key);
        return HTTP.sendAsync(req.GET().build(), HttpResponse.BodyHandlers.ofString()).handle((resp, err) -> {
            if (err != null || resp.statusCode() != 200) {
                askedAt = now - 3_600_000L + 60_000L; // (again in a minute)
                return null;
            }
            try {
                List<String> ids = new ArrayList<>();
                for (JsonElement e : JsonParser.parseString(resp.body()).getAsJsonObject().getAsJsonArray("data")) {
                    JsonObject m = e.getAsJsonObject();
                    if (!m.has("active") || m.get("active").getAsBoolean()) ids.add(m.get("id").getAsString().replaceFirst("^models/", ""));
                }
                if (!ids.isEmpty()) available = ids;
            } catch (RuntimeException ignored) {
                // go on guessing
            }
            return null;
        });
    }

    // ================================================================ asking it

    /** {@code request}: messages, and as it likes temperature, max_tokens and response_format; no model. Completes with the text of the answer. */
    CompletableFuture<String> chat(JsonObject request, long until, boolean small) {
        if (System.currentTimeMillis() < refusedUntil) return CompletableFuture.failedFuture(new IllegalStateException(name + ": " + trouble));
        CompletableFuture<Void> known = refresh();
        // (the ones whose models can't be guessed: that has to be known first)
        boolean guess = available != null || kind == Kind.OPENAI || kind == Kind.GROQ || !wanted.isEmpty();
        return guess ? send(request, until, small, 6) : known.thenCompose(v -> send(request, until, small, 6));
    }

    /**
     * Finds out which of the good ones is answering just now, before anybody's stood waiting for it: the newest are often
     * swamped, or hang, or aren't free at all, and there's no way to tell but to ask. At most every half hour.
     */
    void scout() {
        long now = System.currentTimeMillis();
        if (now - scoutedAt < 1_800_000L || now < refusedUntil || !wanted.isEmpty() || kind == Kind.OPENAI || kind == Kind.GROQ) return;
        scoutedAt = now;
        refresh().thenRun(() -> {
            String had = settled;
            settled = "";
            List<String> all = models(false);
            settled = had;
            int upTo = all.indexOf(had);
            scout(upTo < 0 ? all : all.subList(0, upTo), 0);
        });
    }

    private void scout(List<String> all, int i) {
        if (i >= Math.min(8, all.size())) return;
        String model = all.get(i);
        ask(Online.request("Answer in one word.", "Say hello.", 0.5, 20), model, 4500).whenComplete((resp, error) -> {
            if (error == null && resp.statusCode() == 200) {
                settled = model;
                return;
            }
            if (error != null) busy.put(model, System.currentTimeMillis() + 300_000L);
            else refuse(resp, model);
            if (System.currentTimeMillis() >= refusedUntil) scout(all, i + 1);
        });
    }

    private CompletableFuture<HttpResponse<String>> ask(JsonObject request, String model, long ms) {
        HttpRequest.Builder req = HttpRequest.newBuilder(URI.create(base + "/chat/completions")).timeout(Duration.ofMillis(ms)).header("Content-Type", "application/json");
        if (!key.isEmpty()) req.header("Authorization", "Bearer " + key);
        return HTTP.sendAsync(req.POST(HttpRequest.BodyPublishers.ofString(fit(request, model).toString())).build(), HttpResponse.BodyHandlers.ofString());
    }

    /** This model's said no: how long to leave it alone for, in seconds (0: it isn't there at all, or isn't free). */
    private int refuse(HttpResponse<String> resp, String model) {
        int code = resp.statusCode();
        int rest = 60;
        String b = resp.body() == null ? "" : resp.body();
        if (code == 404 || (code == 429 && b.contains("limit: 0,"))) {
            gone.add(model); // (Google has some with a free allowance of nothing)
            rest = 0;
        } else if (code == 429 || code == 402) {
            limitedAt = System.currentTimeMillis();
            int wait = number(resp, "retry-after");
            Matcher m = RETRY.matcher(b);
            if (wait <= 0 && m.find()) wait = (int) Math.ceil(Double.parseDouble(m.group(1)));
            // (used up for the day: the seconds it gives mean nothing)
            rest = b.contains("per day") ? 3600 : wait > 0 ? Math.min(3600, wait) : 20;
        } else if (code >= 500) {
            rest = 120;
        }
        if (rest > 0) busy.put(model, System.currentTimeMillis() + rest * 1000L);
        if (model.equals(settled)) settled = "";
        return rest;
    }

    /** How long one of them gets before another's asked instead. */
    private long patience(String model) {
        return kind == Kind.OPENAI ? 10_000 : kind == Kind.GROQ || model.equals(settled) ? 7_000 : 4_500;
    }

    private CompletableFuture<String> send(JsonObject request, long until, boolean small, int tries) {
        List<String> models = models(small);
        if (small) models.removeIf(this::low);
        long ms = until - System.currentTimeMillis();
        if (models.isEmpty() || ms < 1500) return CompletableFuture.failedFuture(new IllegalStateException(name + (models.isEmpty() ? " has nothing free just now" : " took too long")));
        String model = models.get(0);
        long given = models.size() > 1 ? Math.min(ms, patience(model)) : ms;
        return ask(request, model, given).handle((resp, error) -> {
            if (error == null) return answered(resp, model, request, until, small, tries);
            // (it hung: another of them may not)
            trouble = "it takes too long to answer, or can't be reached";
            if (model.equals(settled)) settled = "";
            return again(new IllegalStateException(name + " can't be reached, or took too long"), model, given < 4000 ? 20 : 300, request, until, small, tries);
        }).thenCompose(f -> f);
    }

    /** The request the way this service, and this model, will take it. */
    JsonObject fit(JsonObject request, String model) {
        JsonObject body = request.deepCopy();
        body.addProperty("model", model);
        int words = body.has("max_tokens") ? body.get("max_tokens").getAsInt() : 400;
        // some think before they speak, and what they think counts as words
        boolean thinks = kind == Kind.OPENAI && !model.startsWith("gpt-4") || kind == Kind.GEMINI && !model.contains("gemma") || model.contains("gpt-oss");
        if (kind == Kind.OPENAI) {
            body.remove("max_tokens");
            body.addProperty("max_completion_tokens", thinks ? words + 1500 : words);
            if (thinks) body.remove("temperature");
        } else if (thinks) {
            body.addProperty("max_tokens", words + (kind == Kind.GEMINI ? 1500 : 500));
        }
        int plain = this.plain.getOrDefault(model, 0);
        if (thinks && plain < 1) body.addProperty("reasoning_effort", "low");
        if (plain >= 1) body.remove("temperature");
        if (plain >= 2) body.remove("response_format");
        return body;
    }

    private CompletableFuture<String> answered(HttpResponse<String> resp, String model, JsonObject request, long until, boolean small, int tries) {
        int code = resp.statusCode();
        String b = resp.body() == null ? "" : resp.body();
        int[] l = {number(resp, "x-ratelimit-remaining-requests"), number(resp, "x-ratelimit-limit-requests")};
        if (l[0] >= 0 && l[1] > 0) left.put(model, l);
        if (code == 200) {
            trouble = "";
            if (!model.equals(using)) {
                using = model;
                Faceless.LOGGER.info("Generated text: {} ({})", name, model);
            }
            try {
                String said = content(b);
                if (!small) settled = model;
                scout();
                return CompletableFuture.completedFuture(said);
            } catch (RuntimeException e) {
                return again(new IllegalStateException(name + " answered with nothing"), model, 20, request, until, small, tries);
            }
        }
        IllegalStateException wrong = new IllegalStateException(name + " answered HTTP " + code + ": " + b.substring(0, Math.min(240, b.length())).replaceAll("\\s+", " "));
        if (code == 401 || code == 403 && !b.contains("model") || code == 400 && b.contains("API key")) {
            trouble = "it won't take the key";
            refusedUntil = System.currentTimeMillis() + 600_000L;
            return CompletableFuture.failedFuture(wrong);
        }
        if (code == 400 && b.contains("json_validate_failed")) {
            // It answered, just not as JSON: what it wrote is usually the answer itself.
            try {
                JsonElement said = JsonParser.parseString(b).getAsJsonObject().getAsJsonObject("error").get("failed_generation");
                if (said != null && !said.isJsonNull() && !said.getAsString().isBlank()) return CompletableFuture.completedFuture(said.getAsString());
            } catch (RuntimeException ignored) {
                // that's an error like any other, then
            }
        }
        if (code == 429 || code == 402) {
            boolean spent = b.contains("insufficient_quota") || code == 402;
            trouble = spent ? "there's no credit left on it" : "it's had enough for now";
            if (spent && kind == Kind.OPENAI) {
                refusedUntil = System.currentTimeMillis() + 600_000L;
                return CompletableFuture.failedFuture(wrong);
            }
            refuse(resp, model);
            return again(wrong, model, 0, request, until, small, tries);
        }
        if (code == 404 || (code == 400 || code == 403) && b.contains("model") && (b.contains("not exist") || b.contains("not found") || b.contains("decommission") || b.contains("access"))) {
            gone.add(model);
            return again(wrong, model, 0, request, until, small, tries);
        }
        if ((code == 400 || code == 422) && plain.getOrDefault(model, 0) < 2 && tries > 0) {
            plain.merge(model, 1, Integer::sum); // (something in it this one doesn't know: say it more simply from now on)
            return send(request, until, small, tries - 1);
        }
        trouble = "HTTP " + code;
        refuse(resp, model);
        return again(wrong, model, 0, request, until, small, tries);
    }

    /** This model's no use for {@code rest} seconds: another of theirs, if there is one. */
    private CompletableFuture<String> again(IllegalStateException wrong, String model, int rest, JsonObject request, long until, boolean small, int tries) {
        if (rest > 0) busy.put(model, System.currentTimeMillis() + rest * 1000L);
        return tries > 0 && !models(small).isEmpty() ? send(request, until, small, tries - 1) : CompletableFuture.failedFuture(wrong);
    }

    private static int number(HttpResponse<String> resp, String header) {
        return resp.headers().firstValue(header).map(v -> {
            try {
                return (int) Math.ceil(Double.parseDouble(v.trim()));
            } catch (NumberFormatException e) {
                return -1;
            }
        }).orElse(-1);
    }

    static String content(String body) {
        String s = JsonParser.parseString(body).getAsJsonObject().getAsJsonArray("choices").get(0).getAsJsonObject()
                .getAsJsonObject("message").get("content").getAsString();
        // (some of them think out loud first)
        s = s.replaceAll("(?s)<think>.*?</think>", "").trim();
        if (s.isEmpty()) throw new IllegalStateException("empty");
        return s;
    }
}
