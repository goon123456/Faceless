package com.faceless.haunt;

import com.faceless.ai.Events;
import com.faceless.registry.ModAttachments;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

/**
 * What he does when you talk to him, not just what he says: ask him to show himself and he may step
 * out of the trees; insult him and you hear him breathing behind you; tell him to leave and he might
 * (or might not); be sweet and he leaves something by your bed. Small, never deadly, never during the
 * Dead Forest, and not too often. The AI chooses one (or none); without it, his built-in mind does.
 */
public final class TalkActions {
    private TalkActions() {}

    /** Every action, and what it does (the AI reads these). */
    public static final Map<String, String> ALL = new LinkedHashMap<>();
    static {
        ALL.put("appear", "step out where they can see you, standing at the edge of the trees");
        ALL.put("footsteps", "walk up right behind them, so they hear your steps");
        ALL.put("knock", "knock on something close to them");
        ALL.put("breath", "breathe on the back of their neck");
        ALL.put("stare", "make the animals around them turn and stare at them");
        ALL.put("mark", "leave your mark on a tree near them");
        ALL.put("music", "stop the music they can hear");
        ALL.put("gift", "leave a gift by their bed");
        ALL.put("leave", "back off and leave them alone for a while (they asked, and you let them)");
    }

    private static final long GAP = 20 * 30, APPEAR_GAP = 20 * 180, LEAVE_GAP = 20 * 600;
    private static final Map<UUID, Long> LAST = new HashMap<>(), LAST_APPEAR = new HashMap<>(), LAST_GIFT = new HashMap<>(),
            LAST_LEAVE = new HashMap<>();

    /** What he could do to them right now. */
    public static List<String> allowed(ServerPlayer p) {
        List<String> out = new ArrayList<>();
        HauntData d = p.getData(ModAttachments.HAUNT);
        long now = p.getServer().overworld().getGameTime();
        if (d.forest.active || d.ending.stopsHaunting() || HimMode.active(p) || p.isSpectator() || p.isSleeping()) return out;
        UUID id = p.getUUID();
        if (now - LAST.getOrDefault(id, -GAP) < GAP) return out; // he did something a moment ago
        boolean overworld = p.level().dimension() == Level.OVERWORLD;
        out.add("footsteps");
        out.add("knock");
        out.add("breath");
        out.add("music");
        if (overworld) {
            out.add("stare");
            out.add("mark");
            if (!d.proxy && now - LAST_APPEAR.getOrDefault(id, -APPEAR_GAP) >= APPEAR_GAP) out.add("appear");
        }
        if (com.faceless.config.FacelessConfig.romance() && Romance.tier(p).ordinal() >= Romance.Tier.FOND.ordinal()
                && now - LAST_GIFT.getOrDefault(id, -HauntData.DAY) >= HauntData.DAY) out.add("gift");
        if (now - LAST_LEAVE.getOrDefault(id, -LEAVE_GAP) >= LEAVE_GAP) out.add("leave");
        return out;
    }

    /** Does it. Anything unknown, or not allowed right now, does nothing. True if something happened. */
    public static boolean run(ServerPlayer p, String action) {
        if (action == null) return false;
        String a = action.trim().toLowerCase(Locale.ROOT);
        if (a.isEmpty() || a.equals("none")) return false;
        if (!allowed(p).contains(a)) {
            com.faceless.Faceless.LOGGER.debug("Faceless: {} not allowed right now for {}", a, p.getGameProfile().getName());
            return false;
        }
        HauntData d = p.getData(ModAttachments.HAUNT);
        long now = p.getServer().overworld().getGameTime();
        int stage = Math.max(2, d.stage(now));
        boolean done = switch (a) {
            case "appear" -> HauntManager.spawnSighting(p, Math.max(1, d.stage(now)), true)
                    || Torment.trigger(p, ScareKind.FOOTSTEPS, stage, true);
            case "footsteps" -> Torment.trigger(p, ScareKind.FOOTSTEPS, stage, true);
            case "knock" -> Torment.trigger(p, ScareKind.KNOCK, stage, true);
            case "breath" -> Torment.trigger(p, ScareKind.BREATH, stage, true);
            case "stare" -> Torment.trigger(p, ScareKind.STARE, stage, true);
            case "mark" -> Torment.trigger(p, ScareKind.MARK, stage, true);
            case "music" -> Torment.trigger(p, ScareKind.MUSIC_CUT, stage, true);
            case "gift" -> Torment.trigger(p, ScareKind.GIFT, stage, true);
            case "leave" -> {
                d.nextSighting = Math.max(d.nextSighting, now + HauntData.DAY / 2);
                d.nextScare = Math.max(d.nextScare, now + HauntData.DAY / 2);
                d.tension *= 0.5f;
                Events.note(p, "left", "you agreed to leave them alone for a while");
                yield true;
            }
            default -> false;
        };
        com.faceless.Faceless.LOGGER.debug("Faceless: {} after talking with {} ({})", a, p.getGameProfile().getName(),
                done ? "done" : "couldn't");
        if (done) {
            UUID id = p.getUUID();
            LAST.put(id, now);
            if (a.equals("appear")) LAST_APPEAR.put(id, now);
            if (a.equals("gift")) LAST_GIFT.put(id, now);
            if (a.equals("leave")) LAST_LEAVE.put(id, now);
        }
        return done;
    }

    /** For the AI: what it may choose now, one per line ("- name: what it does"). */
    public static String describe(List<String> allowed) {
        StringBuilder b = new StringBuilder("- none: just answer (most of the time)");
        for (String a : allowed) b.append("\n- ").append(a).append(": ").append(ALL.get(a));
        return b.toString();
    }
}
