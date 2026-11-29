package com.faceless.haunt;

import com.faceless.registry.ModAttachments;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Going in after someone he's taken. Where they vanished, for ten minutes, the air stays wrong: a dark seam, a low hum.
 * Walk into it and you're in his woods too, with nothing but a flashlight, somewhere near them, and he's hunting both of
 * you. Reach them, and a door opens for the two of you without the pages. Get caught, and you lose what he'd have taken
 * from them.
 */
public final class Rescue {
    private Rescue() {}

    /** How long the way in stays open (ticks). */
    public static final int OPEN_FOR = 20 * 60 * 10;

    private record Way(Vec3 at, long until) {}

    /** Where each taken player went in. */
    private static final Map<UUID, Way> WAYS = new ConcurrentHashMap<>();
    /** Who came in after whom. */
    private static final Map<UUID, UUID> AFTER = new ConcurrentHashMap<>();

    /** {@code player} is being taken into his woods from where they stand (in the overworld): the way in stays, for a while. */
    public static void taken(ServerPlayer player) {
        if (player.level().dimension() != Level.OVERWORLD || AFTER.containsKey(player.getUUID())) return;
        WAYS.put(player.getUUID(), new Way(player.position(), player.getServer().overworld().getGameTime() + OPEN_FOR));
    }

    public static boolean wayOpen(UUID taken) {
        return WAYS.containsKey(taken);
    }

    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % 10 != 0 || (WAYS.isEmpty() && AFTER.isEmpty())) return;
        step(server);
    }

    /** Twice a second while anyone's been taken: the ways in, who's walked into one, who's found whom. */
    public static void step(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        ServerLevel overworld = server.overworld();
        for (var e : WAYS.entrySet()) {
            ServerPlayer taken = server.getPlayerList().getPlayer(e.getKey());
            Way way = e.getValue();
            if (taken == null || !taken.getData(ModAttachments.HAUNT).forest.active || now > way.until()) {
                WAYS.remove(e.getKey());
                continue;
            }
            // the seam: dark, a little taller than a person
            overworld.sendParticles(ParticleTypes.SQUID_INK, way.at().x, way.at().y + 1.1, way.at().z, 6, 0.12, 0.7, 0.12, 0.005);
            overworld.sendParticles(ParticleTypes.REVERSE_PORTAL, way.at().x, way.at().y + 1.1, way.at().z, 4, 0.1, 0.6, 0.1, 0.01);
            if (server.getTickCount() % 80 == 0) {
                overworld.playSound(null, way.at().x, way.at().y, way.at().z, com.faceless.registry.ModSounds.HUM.get(), SoundSource.HOSTILE, 0.8f, 0.7f);
            }
            for (ServerPlayer friend : overworld.players()) {
                if (friend == taken || friend.isSpectator() || friend.position().distanceToSqr(way.at()) > 1.4 * 1.4) continue;
                follow(friend, taken);
            }
        }
        for (var e : AFTER.entrySet()) {
            ServerPlayer rescuer = server.getPlayerList().getPlayer(e.getKey()), taken = server.getPlayerList().getPlayer(e.getValue());
            if (rescuer == null || taken == null || !rescuer.getData(ModAttachments.HAUNT).forest.active || !taken.getData(ModAttachments.HAUNT).forest.active) {
                AFTER.remove(e.getKey());
                continue;
            }
            if (rescuer.level() == taken.level() && rescuer.distanceToSqr(taken) < 4 * 4) found(rescuer, taken);
        }
    }

    /** {@code friend} walked into the way in: they're in his woods now, near {@code taken}. */
    public static boolean follow(ServerPlayer friend, ServerPlayer taken) {
        HauntData data = friend.getData(ModAttachments.HAUNT);
        if (data.forest.active || data.proxy || !DeadForest.isForest(taken.level())) return false;
        AFTER.put(friend.getUUID(), taken.getUUID()); // (before going in: this one doesn't leave a way in behind them)
        if (!DeadForest.enter(friend, data)) {
            AFTER.remove(friend.getUUID());
            return false;
        }
        // somewhere near them: close enough to find, not close enough to see
        var r = friend.getRandom();
        Vec3 off = Vec3.directionFromRotation(0, r.nextFloat() * 360f).scale(24 + r.nextInt(14));
        double x = net.minecraft.util.Mth.clamp(taken.getX() + off.x, -DeadForest.HALF + 10, DeadForest.HALF - 10);
        double z = net.minecraft.util.Mth.clamp(taken.getZ() + off.z, -DeadForest.HALF + 10, DeadForest.HALF - 10);
        friend.teleportTo((ServerLevel) taken.level(), x, DeadForest.FLOOR, z, r.nextFloat() * 360f, 0f);
        String who = taken.getGameProfile().getName();
        com.faceless.config.FacelessConfig.hint(friend, Component.literal("Find " + who + ". Don't let him find you first.").withStyle(ChatFormatting.GRAY));
        com.faceless.config.FacelessConfig.hint(taken, Component.literal("Someone came in after you.").withStyle(ChatFormatting.GRAY));
        com.faceless.ai.Events.note(friend, "rescue", "they walked into your woods of their own accord, to get " + who + " out");
        return true;
    }

    /** They've reached each other: a door, for both of them. */
    private static void found(ServerPlayer rescuer, ServerPlayer taken) {
        AFTER.remove(rescuer.getUUID());
        ForestState theirs = taken.getData(ModAttachments.HAUNT).forest, mine = rescuer.getData(ModAttachments.HAUNT).forest;
        if (!theirs.exitOpen && !DeadForest.openExitNear(taken, theirs)) return;
        mine.exitOpen = true;
        mine.exitX = theirs.exitX;
        mine.exitY = theirs.exitY;
        mine.exitZ = theirs.exitZ;
        DeadForest.syncHud(rescuer, mine);
        for (ServerPlayer p : new ServerPlayer[] {rescuer, taken}) {
            com.faceless.config.FacelessConfig.hint(p, Component.literal("A door. Go, both of you.").withStyle(ChatFormatting.WHITE));
        }
        com.faceless.ai.Events.note(taken, "rescued", rescuer.getGameProfile().getName() + " came into your woods and got them out");
    }

    public static void forget() {
        WAYS.clear();
        AFTER.clear();
    }
}
