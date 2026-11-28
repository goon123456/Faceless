package com.faceless.haunt;

import com.faceless.config.FacelessConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

/**
 * He learns where you spend your time: your base, your mine, your farm, the path you always take.
 * He doesn't come more often for it, but when he does come, it's there. His pages turn up there,
 * his marks appear there, and once in a long while he lets you know he's noticed.
 *
 * The world is split into 8x8x8 cells; each second you spend in one counts. It fades slowly
 * (a little each day), so places you stop going to are forgotten.
 */
public final class Habits {
    private Habits() {}

    public static final int CELL = 8;
    /** Seconds in a place before he counts it as one of yours (10 minutes, all told). */
    public static final int FAMILIAR = 600;
    private static final int MAX_PLACES = 96;

    public static long key(BlockPos p) {
        return BlockPos.asLong(Math.floorDiv(p.getX(), CELL), Math.floorDiv(p.getY(), CELL), Math.floorDiv(p.getZ(), CELL));
    }

    public static BlockPos center(long key) {
        return new BlockPos(BlockPos.getX(key) * CELL + CELL / 2, BlockPos.getY(key) * CELL + CELL / 2, BlockPos.getZ(key) * CELL + CELL / 2);
    }

    /** Called every second for players in the overworld (also during their quiet days: he's already watching). */
    public static void tick(ServerPlayer player, HauntData data, long now) {
        if (player.level().dimension() != Level.OVERWORLD || player.isSpectator()) return;
        data.habits.merge(key(player.blockPosition()), 1, Integer::sum);
        if (data.nextHabitFade == 0) data.nextHabitFade = now + HauntData.DAY;
        if (now >= data.nextHabitFade) {
            data.nextHabitFade = now + HauntData.DAY;
            fade(data);
        }
        if (data.habits.size() > MAX_PLACES) trim(data);
        maybeLetYouKnow(player, data, now);
    }

    static void fade(HauntData data) {
        data.habits.replaceAll((k, v) -> (int) (v * 0.9));
        data.habits.values().removeIf(v -> v < 20);
    }

    static void trim(HauntData data) {
        List<Map.Entry<Long, Integer>> all = new ArrayList<>(data.habits.entrySet());
        all.sort(Map.Entry.comparingByValue());
        for (int i = 0; i < all.size() - MAX_PLACES; i++) data.habits.remove(all.get(i).getKey());
    }

    /** The place of yours, within {@code radius} blocks of {@code near}, where you've spent the most time. */
    @Nullable
    public static BlockPos favouriteNear(HauntData data, BlockPos near, int radius) {
        BlockPos best = null;
        int bestTime = FAMILIAR - 1;
        for (Map.Entry<Long, Integer> e : data.habits.entrySet()) {
            if (e.getValue() <= bestTime) continue;
            BlockPos c = center(e.getKey());
            if (c.distSqr(near) <= (long) radius * radius) {
                best = c;
                bestTime = e.getValue();
            }
        }
        return best;
    }

    /** True once he knows at least one of your places. */
    public static boolean knowsAny(HauntData data) {
        for (int v : data.habits.values()) if (v >= FAMILIAR) return true;
        return false;
    }

    /** You're at one of your places right now. */
    public static boolean atOne(ServerPlayer player, HauntData data) {
        return favouriteNear(data, player.blockPosition(), 12) != null;
    }

    private static final String[] PLACE_LINES = {"you always come back here.", "this is your favourite place, isn't it?",
            "i've been waiting here for you.", "i know this place now. i know all your places."};
    private static final String[] UNDERGROUND_LINES = {"you spend so much time down here. in the dark. i like that.",
            "you dig and dig. you can't dig away from me."};

    /** Arriving at one of your places, very rarely, he mentions it. */
    private static void maybeLetYouKnow(ServerPlayer player, HauntData data, long now) {
        boolean here = atOne(player, data);
        boolean arrived = here && !data.wasAtHabit;
        data.wasAtHabit = here;
        if (!arrived || now < data.nextHabitWhisper || data.stage(now) < 1 || data.proxy) return;
        if (now - data.firstTick < FacelessConfig.quietDays() * HauntData.DAY) return;
        if (player.getRandom().nextInt(4) != 0) return;
        data.nextHabitWhisper = now + HauntData.DAY * 2L * FacelessConfig.rarity();
        boolean underground = !player.serverLevel().canSeeSky(player.blockPosition().above()) && player.getY() < 50;
        String[] pool = underground ? UNDERGROUND_LINES : PLACE_LINES;
        Romance.whisper(player, pool[player.getRandom().nextInt(pool.length)]);
    }
}
