package com.faceless.haunt;

import com.faceless.entity.FacelessEntity;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Every animal and villager around you stops what it's doing, turns, and stares at you. No sound.
 * A few seconds later they all go back to normal, as if nothing happened.
 */
public final class Watchers {
    private Watchers() {}

    static final String TAG = "aw_still";
    private static final int SECONDS = 6;

    private record Stare(UUID player, List<UUID> mobs, long until) {}

    private static final List<Stare> ACTIVE = new ArrayList<>();

    /** Starts a stare around this player, if there are at least two creatures to do it. */
    public static boolean start(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        List<Mob> mobs = level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(24, 8, 24),
                m -> m.isAlive() && !m.isNoAi() && !(m instanceof Enemy) && !(m instanceof FacelessEntity)
                        && !m.isVehicle() && !m.isPassenger() && m.hasLineOfSight(player));
        if (mobs.size() < 2) return false;
        List<UUID> ids = new ArrayList<>();
        for (Mob m : mobs) {
            m.getNavigation().stop();
            m.setNoAi(true);
            m.addTag(TAG);
            ids.add(m.getUUID());
        }
        ACTIVE.add(new Stare(player.getUUID(), ids, level.getServer().getTickCount() + SECONDS * 20L));
        return true;
    }

    public static boolean staring(UUID player) {
        for (Stare s : ACTIVE) if (s.player().equals(player)) return true;
        return false;
    }

    public static void onServerTick(ServerTickEvent.Post event) {
        if (ACTIVE.isEmpty()) return;
        MinecraftServer server = event.getServer();
        long now = server.getTickCount();
        for (Iterator<Stare> it = ACTIVE.iterator(); it.hasNext(); ) {
            Stare s = it.next();
            ServerPlayer player = server.getPlayerList().getPlayer(s.player());
            boolean over = player == null || now >= s.until();
            for (UUID id : s.mobs()) {
                Mob m = find(server, id);
                if (m == null) continue;
                if (over) {
                    release(m);
                } else if (m.level() == player.level()) {
                    face(m, player.getEyePosition());
                }
            }
            if (over) it.remove();
        }
    }

    private static Mob find(MinecraftServer server, UUID id) {
        for (ServerLevel level : server.getAllLevels()) {
            Entity e = level.getEntity(id);
            if (e instanceof Mob m) return m;
        }
        return null;
    }

    private static void face(Mob m, Vec3 target) {
        double dx = target.x - m.getX();
        double dy = target.y - m.getEyeY();
        double dz = target.z - m.getZ();
        float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90f;
        float pitch = (float) -(Mth.atan2(dy, Math.sqrt(dx * dx + dz * dz)) * Mth.RAD_TO_DEG);
        m.setYRot(yaw);
        m.setYHeadRot(yaw);
        m.setYBodyRot(yaw);
        m.setXRot(pitch);
    }

    private static void release(Mob m) {
        if (m.getTags().contains(TAG)) {
            m.removeTag(TAG);
            m.setNoAi(false);
        }
    }

    /** If the server stopped mid-stare, nothing stays frozen. */
    public static void onJoin(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof Mob m && m.getTags().contains(TAG)) {
            boolean ours = false;
            for (Stare s : ACTIVE) if (s.mobs().contains(m.getUUID())) ours = true;
            if (!ours) release(m);
        }
    }
}
