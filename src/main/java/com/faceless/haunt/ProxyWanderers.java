package com.faceless.haunt;

import com.faceless.config.FacelessConfig;
import com.faceless.entity.ProxyEntity;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Now and then at night, once the haunting's well on, one of his people walks the woods alone and finds you: out in
 * the trees, a good way off, out of sight. He goes back into the trees at dawn (entity/ProxyEntity).
 */
public final class ProxyWanderers {
    private ProxyWanderers() {}

    private static final Map<UUID, Long> NEXT = new ConcurrentHashMap<>();

    /** Once a second, for each haunted player in the overworld. */
    public static void tick(ServerPlayer player, HauntData data, long now, int stage) {
        if (stage < 2 || player.isSpectator() || player.isCreative() || ProxyEntity.his(player)) return;
        ServerLevel level = player.serverLevel();
        if (level.isDay() || !Adapt.nearTrees(level, player.blockPosition())) return;
        long next = NEXT.computeIfAbsent(player.getUUID(), k -> now + gap(player));
        if (now < next) return;
        NEXT.put(player.getUUID(), now + gap(player));
        if (Dread.resting(data, now) || com.faceless.world.Wards.covers(level, player.blockPosition())) return;
        if (!level.getEntitiesOfClass(ProxyEntity.class, player.getBoundingBox().inflate(64)).isEmpty()) return; // (one's about already)
        Vec3 at = SightingFinder.find(player, 28, 40, true, false, false);
        if (at == null) return;
        ProxyEntity e = ProxyEntity.make(level, BlockPos.containing(at), null);
        if (e == null) return;
        e.setWanderer(true);
        level.addFreshEntity(e);
        com.faceless.ai.Events.note(player, "proxy", "one of your people found them in the woods at night");
    }

    private static long gap(ServerPlayer p) {
        return (long) (20 * (600 + p.getRandom().nextInt(900))) * FacelessConfig.rarity() / 2;
    }

    public static void forget(UUID player) {
        NEXT.remove(player);
    }
}
