package com.faceless.haunt;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Safety in numbers. He's at people who keep together far less, and at whoever's gone off alone (while there are
 * others to be with) more. And he doesn't take anyone a friend is looking straight at.
 */
public final class Company {
    private Company() {}

    /** How close counts as together. */
    public static final double TOGETHER = 16;

    /** How many others are with {@code player} (within {@link #TOGETHER} blocks; his proxies don't count as company). */
    public static int with(ServerPlayer player) {
        int n = 0;
        for (ServerPlayer other : player.serverLevel().players()) {
            if (other == player || other.isSpectator() || !other.isAlive()) continue;
            if (other.getData(com.faceless.registry.ModAttachments.HAUNT).proxy) continue;
            if (other.distanceToSqr(player) < TOGETHER * TOGETHER) n++;
        }
        return n;
    }

    /** How far a group can be strung out and still be a group. */
    public static final double GROUP = 48;

    /**
     * Is {@code player} the one who's fallen behind: travelling with at least two others (within {@link #GROUP} blocks),
     * none of them close, and further from the rest than any of them is from each other?
     */
    public static boolean straggler(ServerPlayer player) {
        java.util.List<ServerPlayer> group = new java.util.ArrayList<>();
        for (ServerPlayer other : player.serverLevel().players()) {
            if (other == player || other.isSpectator() || !other.isAlive() || other.getData(com.faceless.registry.ModAttachments.HAUNT).proxy) continue;
            if (other.distanceToSqr(player) < GROUP * GROUP) group.add(other);
        }
        if (group.size() < 2) return false;
        double mine = Double.MAX_VALUE;
        for (ServerPlayer other : group) mine = Math.min(mine, other.distanceTo(player));
        if (mine < 12) return false;
        for (ServerPlayer other : group) {
            double theirs = Double.MAX_VALUE;
            for (ServerPlayer third : group) if (third != other) theirs = Math.min(theirs, third.distanceTo(other));
            if (theirs >= mine) return false; // (they're as far out as you are)
        }
        return true;
    }

    /** How much he's at {@code player} for the company they keep: half with two or more, less with one, more alone when they needn't be, most of all the one who's fallen behind. */
    public static double factor(ServerPlayer player) {
        if (straggler(player)) return STRAGGLER;
        return factor(with(player), player.getServer().getPlayerList().getPlayerCount() > 1);
    }

    /** How much more he's at whoever's fallen behind the others. */
    public static final double STRAGGLER = 1.7;

    private static final java.util.Map<java.util.UUID, Long> NEXT_SPLIT = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * A group that keeps together is hard for him, so he works at pulling one of them away: a friend's voice from the
     * trees, someone they know waving from the dark, a stranger asking for help, a door swinging open. Once a second
     * for each haunted player; it's whoever of a group has the lowest id that he "thinks" for, so it happens once a
     * group, every few minutes.
     */
    public static void splitUp(ServerPlayer player, HauntData data, long now, int stage) {
        if (stage < 2 || with(player) < 1) return;
        java.util.List<ServerPlayer> group = new java.util.ArrayList<>();
        group.add(player);
        for (ServerPlayer other : player.serverLevel().players()) {
            if (other == player || other.isSpectator() || !other.isAlive() || other.distanceToSqr(player) > TOGETHER * TOGETHER) continue;
            if (other.getData(com.faceless.registry.ModAttachments.HAUNT).proxy) continue;
            if (other.getUUID().compareTo(player.getUUID()) < 0) return; // (theirs to think about)
            group.add(other);
        }
        var r = player.getRandom();
        Long next = NEXT_SPLIT.get(player.getUUID());
        if (next == null) {
            NEXT_SPLIT.put(player.getUUID(), now + 20 * (90 + r.nextInt(120)));
            return;
        }
        if (now < next) return;
        NEXT_SPLIT.put(player.getUUID(), now + 20L * (150 + r.nextInt(180)) * com.faceless.config.FacelessConfig.rarity());
        ServerPlayer one = group.get(r.nextInt(group.size()));
        HauntData theirs = one.getData(com.faceless.registry.ModAttachments.HAUNT);
        if (Dread.resting(theirs, now) || com.faceless.world.Wards.sanctuary(one.serverLevel(), one.blockPosition())) return;
        if (pull(one, now, r)) com.faceless.ai.Events.note(one, "split", "you tried to draw them away from the others they were with");
    }

    /** One way or another, something for {@code one} to walk off toward. */
    public static boolean pull(ServerPlayer one, long now, net.minecraft.util.RandomSource r) {
        int first = r.nextInt(4);
        for (int i = 0; i < 4; i++) {
            boolean done = switch ((first + i) % 4) {
                case 0 -> com.faceless.voice.VoiceLures.start(one, now);
                case 1 -> FakeFriend.appear(one);
                case 2 -> Strangers.askForHelp(one);
                default -> Torment.trigger(one, ScareKind.DOOR, 2, false);
            };
            if (done) return true;
        }
        return false;
    }

    public static double factor(int with, boolean othersOnline) {
        return with >= 2 ? 0.5 : with == 1 ? 0.7 : othersOnline ? 1.3 : 1.0;
    }

    /** Is someone close by looking right at {@code player}? */
    public static boolean watched(ServerPlayer player) {
        for (ServerPlayer other : player.serverLevel().players()) {
            if (other == player || other.isSpectator() || !other.isAlive() || other.distanceToSqr(player) > TOGETHER * TOGETHER) continue;
            if (other.getData(com.faceless.registry.ModAttachments.HAUNT).proxy) continue;
            Vec3 to = player.getEyePosition().subtract(other.getEyePosition()).normalize();
            if (other.getViewVector(1f).dot(to) > 0.6 && other.hasLineOfSight(player)) return true;
        }
        return false;
    }
}
