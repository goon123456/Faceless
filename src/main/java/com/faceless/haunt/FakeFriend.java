package com.faceless.haunt;

import com.faceless.entity.DoppelgangerEntity;
import com.faceless.registry.ModEntities;
import com.mojang.authlib.GameProfile;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;

/**
 * At night, at the edge of the trees: one of your friends, facing you, waving you over, calling to you
 * in chat. Someone who is far away right now, or not even online. It isn't them.
 */
public final class FakeFriend {
    private FakeFriend() {}

    private record Friend(UUID id, String name) {}

    public static boolean appear(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        if (level.dimension() != Level.OVERWORLD || !level.isNight() || DeadForest.isForest(level)) return false;
        if (!level.getEntitiesOfClass(DoppelgangerEntity.class, player.getBoundingBox().inflate(128), d -> d.isVictim(player)).isEmpty()) {
            return false; // one at a time
        }
        List<Friend> friends = friends(player);
        if (friends.isEmpty()) return false;
        RandomSource r = player.getRandom();
        Friend friend = friends.get(r.nextInt(friends.size()));

        Vec3 pos = SightingFinder.find(player, 18, 30, true, true);
        if (pos == null) pos = SightingFinder.find(player, 18, 30, false, true);
        if (pos == null) return false;
        DoppelgangerEntity doppel = ModEntities.DOPPELGANGER.get().create(level);
        if (doppel == null) return false;
        doppel.moveTo(pos.x, pos.y, pos.z, r.nextFloat() * 360f, 0f);
        doppel.init(player, friend.id(), friend.name());
        doppel.setOutside();
        level.addFreshEntity(doppel);
        return true;
    }

    /** Everyone it could be: players online but far away (or elsewhere), and players who aren't online at all. */
    private static List<Friend> friends(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        List<Friend> out = new ArrayList<>();
        List<UUID> online = new ArrayList<>();
        for (ServerPlayer other : server.getPlayerList().getPlayers()) {
            online.add(other.getUUID());
            if (other == player || other.isSpectator()) continue;
            if (other.level() != player.level() || other.distanceTo(player) > 96) {
                out.add(new Friend(other.getUUID(), other.getGameProfile().getName()));
            }
        }
        File[] saved = server.getWorldPath(LevelResource.PLAYER_DATA_DIR).toFile().listFiles((dir, name) -> name.endsWith(".dat"));
        if (saved != null && server.getProfileCache() != null) {
            for (File f : saved) {
                UUID id;
                try {
                    id = UUID.fromString(f.getName().substring(0, f.getName().length() - 4));
                } catch (IllegalArgumentException e) {
                    continue;
                }
                if (online.contains(id)) continue;
                Optional<GameProfile> profile = server.getProfileCache().get(id);
                profile.ifPresent(p -> out.add(new Friend(id, p.getName())));
            }
        }
        return out;
    }
}
