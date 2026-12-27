package com.faceless.ai;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerPlayer;

/**
 * What has happened between him and each player lately (the last in-game day or so): they held his
 * gaze, they ran, they took a page, he showed himself, he scared them... so what he says can come
 * from what actually happened. Written from his side ("they ran from you"), for the AI; the key is
 * for his own hand-written lines.
 */
public final class Events {
    private Events() {}

    public record Event(long at, String key, String text) {}

    private static final Map<UUID, Deque<Event>> RECENT = new ConcurrentHashMap<>();
    private static final long KEEP = 24000; // an in-game day

    public static void note(ServerPlayer player, String key, String text) {
        long now = player.getServer().overworld().getGameTime();
        Deque<Event> list = RECENT.computeIfAbsent(player.getUUID(), k -> new ArrayDeque<>());
        synchronized (list) {
            list.addLast(new Event(now, key, text));
            while (list.size() > 10) list.removeFirst();
        }
        com.faceless.haunt.HisMind.happened(player, key, text);
    }

    /** The recent ones, newest last. */
    public static List<Event> recent(ServerPlayer player) {
        long now = player.getServer().overworld().getGameTime();
        Deque<Event> list = RECENT.get(player.getUUID());
        List<Event> out = new ArrayList<>();
        if (list == null) return out;
        synchronized (list) {
            for (Event e : list) if (now - e.at() <= KEEP) out.add(e);
        }
        return out;
    }

    /** The newest event with this key (or starting with it), within {@code within} ticks; null if none. */
    public static Event last(ServerPlayer player, String key, long within) {
        long now = player.getServer().overworld().getGameTime();
        List<Event> list = recent(player);
        for (int i = list.size() - 1; i >= 0; i--) {
            Event e = list.get(i);
            if (now - e.at() <= within && e.key().startsWith(key)) return e;
        }
        return null;
    }

    /** "just now", "4 minutes ago", "about an hour ago". */
    public static String ago(long ticks) {
        long min = ticks / 1200;
        if (min < 1) return "just now";
        if (min == 1) return "a minute ago";
        if (min < 50) return min + " minutes ago";
        if (min < 90) return "about an hour ago";
        return "a few hours ago";
    }

    public static void forget(UUID id) {
        RECENT.remove(id);
    }
}
