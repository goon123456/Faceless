package com.faceless.haunt;

import com.faceless.Faceless;
import com.faceless.config.FacelessConfig;
import com.faceless.network.Net;
import com.faceless.network.SightPayload;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * No seeing in the dark that hasn't been earned. Three things. The dark itself can't be turned up (see client/Darkness
 * and the light-table mixin: the brightness setting pushed past what the game allows, or a "fullbright" mod, gains
 * nothing). Who can really see in the dark (a night-vision potion, conduit power, his mask) is decided here, on the
 * world's side, and told to each player's game, so a game made to believe it has night vision still can't. And
 * anything about a player's game that could be used to see in the dark is reported here: the operators are told, once,
 * who and what.
 *
 * <p>None of this stops someone who rewrites their own game; it stops everything short of that.
 */
public final class AntiFullbright {
    private AntiFullbright() {}

    public static final int GAMMA = 1, MOD = 2, SHADERS = 4;
    private static final Map<UUID, Boolean> SEES = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> FLAGS = new ConcurrentHashMap<>();

    /** Can {@code player} really see in the dark? */
    public static boolean sees(ServerPlayer player) {
        return player.hasEffect(MobEffects.NIGHT_VISION) || player.hasEffect(MobEffects.CONDUIT_POWER) || player.isSpectator() || player.isCreative();
    }

    /** Twice a second: if whether they can see in the dark has changed, their game is told. */
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % 10 != 3) return;
        punish(player);
        boolean sees = sees(player);
        Boolean told = SEES.put(player.getUUID(), sees);
        if (told == null || told != sees) Net.send(player, new SightPayload(sees));
    }

    /** How long he leaves it before coming again for someone who still has it on (ticks). */
    public static final int AGAIN = 20 * 60 * 3;
    private static final Map<UUID, Long> NEXT = new ConcurrentHashMap<>();

    /** Is {@code player}'s game trying to see in the dark by a trick (brightness past the maximum, or a brightness mod)? Shaders aren't one. */
    public static boolean cheating(ServerPlayer player) {
        return (flags(player) & (GAMMA | MOD)) != 0;
    }

    /**
     * Someone trying it gets what's coming: he's behind them, and they're torn in half. And again, every few minutes,
     * for as long as it's left on. (Not in creative or spectator; not in his woods beyond the door, where he has his
     * own way; and only where the dark is turned on, and this is.)
     */
    static void punish(ServerPlayer player) {
        if (!cheating(player) || !FacelessConfig.darkness() || !FacelessConfig.punishFullbright()) return;
        if (player.isCreative() || player.isSpectator() || !player.isAlive() || DeadForest.isForest(player.level())) return;
        long now = player.getServer().overworld().getGameTime();
        Long next = NEXT.get(player.getUUID());
        if (next == null) {
            // caught: a moment to know why
            NEXT.put(player.getUUID(), now + 60);
            Him.whisper(player, "you don't get to see in my dark.");
            return;
        }
        if (now < next) return;
        if (take(player)) NEXT.put(player.getUUID(), now + AGAIN);
        else NEXT.put(player.getUUID(), now + 40); // (he's busy with them already: in a moment)
    }

    /** He does it. (Apart, so it can be tried without waiting.) */
    public static boolean take(ServerPlayer player) {
        if (!Butcher.tear(player)) return false;
        com.faceless.ai.Events.note(player, "fullbright", "you tore them in half for trying to cheat your dark with a brightness trick");
        Faceless.LOGGER.info("{} was taken for using a brightness trick.", player.getGameProfile().getName());
        return true;
    }

    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        SEES.remove(event.getEntity().getUUID());
        FLAGS.remove(event.getEntity().getUUID());
        NEXT.remove(event.getEntity().getUUID());
    }

    /** What {@code player}'s game says about itself. New things are told to the operators (and written in the log). */
    public static void reported(ServerPlayer player, int flags) {
        int before = FLAGS.getOrDefault(player.getUUID(), 0);
        FLAGS.put(player.getUUID(), flags);
        if ((flags & (GAMMA | MOD)) == 0) NEXT.remove(player.getUUID()); // (turned off: he lets it go)
        int fresh = flags & ~before;
        if (fresh == 0 || !FacelessConfig.darkness()) return;
        String what = describe(fresh);
        Faceless.LOGGER.info("{}: {}", player.getGameProfile().getName(), what);
        Component note = Component.literal("[Ambient Woods] " + player.getGameProfile().getName() + ": " + what).withStyle(ChatFormatting.GRAY);
        for (ServerPlayer op : player.getServer().getPlayerList().getPlayers()) {
            if (op.hasPermissions(2) || player.getServer().isSingleplayerOwner(op.getGameProfile())) op.sendSystemMessage(note);
        }
    }

    public static int flags(ServerPlayer player) {
        return FLAGS.getOrDefault(player.getUUID(), 0);
    }

    /** In plain words, for an operator. */
    public static String describe(int flags) {
        StringBuilder b = new StringBuilder();
        if ((flags & GAMMA) != 0) b.append("their brightness is set past the game's maximum (it gains them nothing, and he comes for them). ");
        if ((flags & MOD) != 0) b.append("a brightness mod is installed (it gains them nothing, and he comes for them). ");
        if ((flags & SHADERS) != 0) b.append("a shader pack is in use (the dark is laid over their screen instead). ");
        return b.toString().trim();
    }
}
