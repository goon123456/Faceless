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
        boolean sees = sees(player);
        Boolean told = SEES.put(player.getUUID(), sees);
        if (told == null || told != sees) Net.send(player, new SightPayload(sees));
    }

    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        SEES.remove(event.getEntity().getUUID());
        FLAGS.remove(event.getEntity().getUUID());
    }

    /** What {@code player}'s game says about itself. New things are told to the operators (and written in the log). */
    public static void reported(ServerPlayer player, int flags) {
        int before = FLAGS.getOrDefault(player.getUUID(), 0);
        FLAGS.put(player.getUUID(), flags);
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
        if ((flags & GAMMA) != 0) b.append("their brightness is set past the game's maximum (it gains them nothing: the dark is capped). ");
        if ((flags & MOD) != 0) b.append("a brightness mod is installed (it gains them nothing: the dark is applied after it). ");
        if ((flags & SHADERS) != 0) b.append("a shader pack is in use (the dark is laid over their screen instead). ");
        return b.toString().trim();
    }
}
