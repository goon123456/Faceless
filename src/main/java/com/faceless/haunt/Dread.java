package com.faceless.haunt;

import com.faceless.config.FacelessConfig;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;

/**
 * The dread director. Fear needs rhythm, not a constant stream: every player has a hidden tension
 * level that slowly builds (faster at night, and when they're alone), fed by every little scare.
 * Low tension means only faint, deniable things; high tension unlocks the bolder ones, and that's
 * when he tends to show himself. After a real encounter, tension drops to nothing and there's a
 * guaranteed breather, so the next build-up can start from silence. The same scare never comes twice in a row.
 */
public final class Dread {
    private Dread() {}

    /** Tension levels: below SUBTLE only sounds; below BOLD also small changes in the world; above, anything. */
    public static final float SUBTLE = 30f, BOLD = 70f;

    /** In a breather right now: nothing happens. */
    public static boolean resting(HauntData data, long now) {
        return now < data.breatherUntil || now < data.peaceUntil; // (a breather; or peace they've paid for: see Deals)
    }

    /** Called every second for a haunted player in the overworld. */
    public static void tick(ServerPlayer player, HauntData data, int stage, long now) {
        if (resting(data, now)) {
            data.tension = Math.max(0f, data.tension - 0.5f);
            return;
        }
        float rise = 0.02f * (1 + stage);
        if (!player.serverLevel().isDay()) rise *= 1.5f;
        if (alone(player)) rise *= 1.3f;
        data.tension = Math.min(100f, data.tension + rise);
    }

    static boolean alone(ServerPlayer player) {
        for (ServerPlayer other : player.serverLevel().players()) {
            if (other != player && !other.isSpectator() && other.distanceToSqr(player) < 32 * 32) return false;
        }
        return true;
    }

    /** A small scare happened: the tension grows a little. */
    public static void cue(HauntData data, float amount) {
        data.tension = Math.min(100f, data.tension + amount);
    }

    /** A real encounter (he was seen, or he got you): release everything, then a breather. */
    public static void peak(ServerPlayer player, HauntData data, long now) {
        data.tension = 0f;
        long breather = (HauntData.DAY / 2 + player.getRandom().nextInt((int) (HauntData.DAY / 2))) * FacelessConfig.rarity() / 3;
        data.breatherUntil = now + breather;
    }

    /** How much the time to his next appearance is stretched or shortened by tension: 1.3x when calm, 0.7x at the peak. */
    public static double sightingFactor(HauntData data) {
        return 1.3 - 0.6 * (data.tension / 100.0);
    }

    /** Which scares fit this much tension (ignoring his favorite's gifts, which follow their own rules). */
    public static boolean allowed(ScareKind kind, float tension) {
        if (tension < SUBTLE) return kind.clientSide;          // only sounds you could explain away
        if (tension < BOLD) return kind.clientSide || kind.minStage <= 1;
        return true;
    }

    /** Remember what just happened, so it isn't repeated next time. */
    public static void remember(HauntData data, ScareKind kind) {
        List<String> recent = recent(data);
        recent.add(kind.name());
        while (recent.size() > 3) recent.remove(0);
        data.recentScares = String.join(",", recent);
    }

    public static boolean recentlyUsed(HauntData data, ScareKind kind) {
        return recent(data).contains(kind.name());
    }

    private static List<String> recent(HauntData data) {
        List<String> list = new ArrayList<>();
        if (!data.recentScares.isEmpty()) for (String s : data.recentScares.split(",")) list.add(s);
        return list;
    }
}
