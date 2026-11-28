package com.faceless.voice;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Collects what each player says over voice chat and cuts it into separate sentences.
 *
 * Audio arrives on Simple Voice Chat's own network thread; the game reads it on the server thread,
 * so everything here is thread-safe. Nothing in this class touches Simple Voice Chat directly,
 * which keeps the mod working when that mod isn't installed.
 */
public final class VoiceListener {
    /** A pause this long ends a sentence. */
    public static final long GAP_MS = 800;
    /** Shorter than this is a cough or a click, not words. */
    public static final int MIN_SAMPLES = VoiceAudio.RATE * 7 / 10;
    /** Longer than this is cut, so nobody monologues into a huge upload. */
    public static final int MAX_SAMPLES = VoiceAudio.RATE * 20;

    /** One finished thing someone said. */
    public record Utterance(UUID player, short[] pcm, float peakDb, boolean whispered) {}

    /** How loud someone has been over the last second. */
    public record Loudness(float peakDb, boolean whispering) {
        public static final Loudness SILENT = new Loudness(-90f, false);
    }

    private static final class State {
        short[] buffer = new short[VoiceAudio.RATE * 4];
        int length;
        long lastPacket;
        float peakDb = -90f;
        boolean allWhisper = true;
        /** Recent frames: {time, decibels, whisper 1/0}. */
        final Deque<float[]> recent = new ArrayDeque<>();
        final Deque<Long> recentTimes = new ArrayDeque<>();
    }

    private final Map<UUID, State> states = new ConcurrentHashMap<>();

    /** A 20 ms frame of decoded audio from {@code player}. */
    public void onAudio(UUID player, short[] pcm, boolean whisper, long nowMs) {
        State s = states.computeIfAbsent(player, k -> new State());
        float db = VoiceAudio.decibels(pcm);
        synchronized (s) {
            if (s.length + pcm.length > s.buffer.length && s.buffer.length < MAX_SAMPLES) {
                short[] bigger = new short[Math.min(MAX_SAMPLES, Math.max(s.buffer.length * 2, s.length + pcm.length))];
                System.arraycopy(s.buffer, 0, bigger, 0, s.length);
                s.buffer = bigger;
            }
            int n = Math.min(pcm.length, s.buffer.length - s.length);
            System.arraycopy(pcm, 0, s.buffer, s.length, n);
            s.length += n;
            s.lastPacket = nowMs;
            s.peakDb = Math.max(s.peakDb, db);
            s.allWhisper &= whisper;
            s.recent.addLast(new float[] {db, whisper ? 1 : 0});
            s.recentTimes.addLast(nowMs);
            trim(s, nowMs);
        }
    }

    private static void trim(State s, long nowMs) {
        while (!s.recentTimes.isEmpty() && nowMs - s.recentTimes.peekFirst() > 1000) {
            s.recentTimes.removeFirst();
            s.recent.removeFirst();
        }
    }

    /** Loudest frame from this player in the last second. */
    public Loudness loudness(UUID player, long nowMs) {
        State s = states.get(player);
        if (s == null) return Loudness.SILENT;
        synchronized (s) {
            trim(s, nowMs);
            if (s.recent.isEmpty()) return Loudness.SILENT;
            float peak = -90f;
            boolean whisper = true;
            for (float[] f : s.recent) {
                peak = Math.max(peak, f[0]);
                whisper &= f[1] > 0;
            }
            return new Loudness(peak, whisper);
        }
    }

    /** Everything that has finished being said (a pause, or the length limit). */
    public List<Utterance> poll(long nowMs) {
        List<Utterance> done = new ArrayList<>();
        for (Map.Entry<UUID, State> e : states.entrySet()) {
            State s = e.getValue();
            synchronized (s) {
                if (s.length == 0) continue;
                boolean paused = nowMs - s.lastPacket >= GAP_MS;
                boolean full = s.length >= MAX_SAMPLES;
                if (!paused && !full) continue;
                if (s.length >= MIN_SAMPLES) {
                    short[] pcm = new short[s.length];
                    System.arraycopy(s.buffer, 0, pcm, 0, s.length);
                    done.add(new Utterance(e.getKey(), pcm, s.peakDb, s.allWhisper));
                }
                s.length = 0;
                s.peakDb = -90f;
                s.allWhisper = true;
                if (s.buffer.length > VoiceAudio.RATE * 4) s.buffer = new short[VoiceAudio.RATE * 4];
            }
        }
        return done;
    }

    public void forget(UUID player) {
        states.remove(player);
    }

    public void clear() {
        states.clear();
    }
}
