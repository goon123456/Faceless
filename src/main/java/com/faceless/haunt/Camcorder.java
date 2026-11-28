package com.faceless.haunt;

import com.faceless.config.FacelessConfig;
import com.faceless.entity.FacelessEntity;
import com.faceless.registry.ModAttachments;
import com.faceless.registry.ModEntities;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * The camcorder sees what eyes don't. While you film, now and then he's standing in the picture,
 * in front of you, where the naked eye sees nothing at all.
 */
public final class Camcorder {
    private Camcorder() {}

    /** Called every tick while a player films. {@code ticks} = how long they've been filming. */
    public static void recordingTick(ServerPlayer player, int ticks) {
        if (ticks < 40 || ticks % 20 != 0) return; // give them a moment to look around first
        HauntData data = player.getData(ModAttachments.HAUNT);
        long now = player.getServer().overworld().getGameTime();
        if (data.proxy || data.ending.stopsHaunting() || data.forest.active || player.level().dimension() != Level.OVERWORLD) return;
        if (data.firstTick < 0 || now - data.firstTick < FacelessConfig.quietDays() * HauntData.DAY) return;
        if (HauntManager.hasActiveSighting(player)) return;
        // About once every few minutes of filming at the default rarity.
        if (player.getRandom().nextInt(12 * FacelessConfig.rarity()) != 0) return;
        Vec3 pos = inFrame(player);
        if (pos == null) return;
        ServerLevel level = player.serverLevel();
        FacelessEntity f = ModEntities.FACELESS.get().create(level);
        if (f == null) return;
        f.moveTo(pos.x, pos.y, pos.z, 0f, 0f);
        f.init(player, Math.max(1, Math.min(2, data.stage(now))));
        f.setCameraOnly(true);
        level.addFreshEntity(f);
    }

    /** A spot on the ground in front of the lens, 14-30 blocks away, a little off-centre. */
    static Vec3 inFrame(ServerPlayer player) {
        RandomSource r = player.getRandom();
        ServerLevel level = player.serverLevel();
        Vec3 look = player.getViewVector(1f).multiply(1, 0, 1).normalize();
        if (look.lengthSqr() < 0.01) return null;
        for (int attempt = 0; attempt < 12; attempt++) {
            double angle = (r.nextDouble() - 0.5) * Math.toRadians(30);
            Vec3 dir = new Vec3(look.x * Math.cos(angle) - look.z * Math.sin(angle), 0, look.x * Math.sin(angle) + look.z * Math.cos(angle));
            Vec3 p = player.position().add(dir.scale(14 + r.nextDouble() * 16));
            int x = (int) Math.floor(p.x), z = (int) Math.floor(p.z);
            if (!level.hasChunkAt(new net.minecraft.core.BlockPos(x, 0, z))) continue;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (Math.abs(y - player.getY()) > 8) continue;
            return new Vec3(x + 0.5, y, z + 0.5);
        }
        return null;
    }
}
