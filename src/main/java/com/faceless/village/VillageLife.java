package com.faceless.village;

import com.faceless.config.FacelessConfig;
import com.faceless.entity.FacelessEntity;
import com.faceless.haunt.Correspondence;
import com.faceless.haunt.HauntData;
import com.faceless.haunt.HauntManager;
import com.faceless.haunt.HimMode;
import com.faceless.haunt.Posters;
import com.faceless.haunt.Proxy;
import com.faceless.haunt.Him;
import com.faceless.haunt.ScareKind;
import com.faceless.haunt.Torment;
import com.faceless.item.MaskItem;
import com.faceless.network.JumpscarePayload;
import com.faceless.network.Net;
import com.faceless.registry.ModAttachments;
import com.faceless.registry.ModItems;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.gossip.GossipType;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Life in the villages while he's about: his villagers keep watch at night; everyone panics when he
 * comes close (once he's bold); very rarely, someone from the village you live in disappears; and
 * if you're one of his and they've noticed, they whisper, hide, charge you more, and the golem watches.
 */
public final class VillageLife {
    private VillageLife() {}

    private static final Map<UUID, Long> NEXT_WHISPER = new ConcurrentHashMap<>();

    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        ServerLevel level = server.overworld();
        long now = level.getGameTime();
        if (now % 20 != 0) return;
        Set<Integer> done = new HashSet<>();
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator()) continue;
            HauntData d = p.getData(ModAttachments.HAUNT);
            VillagerQuests.tick(p, d, now);
            vengeance(p, d, level, now);
            suspicion(p, d, level, now);
            taking(p, d, level, now);
            Bloodshed.tick(p, level, now);
            for (Villager v : level.getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(96))) {
                if (!done.add(v.getId())) continue;
                VillagerSoul s = Villagers.soul(v); // everyone near a player gets their name (and secret)
                Captives.everySecond(level, v);
                if (s.his()) keepWatch(v, s, level, now);
            }
        }
        panicNearHim(level, now);
        VillageGossip.tick(level, done);
        VillagerTalk.cleanup(server, now);
    }

    // ================================================================ his villagers

    /** At night, if he has shown himself to someone nearby: masked, at the edge of the village. By day: themselves. */
    static void keepWatch(Villager v, VillagerSoul s, ServerLevel level, long now) {
        if (com.faceless.haunt.Obsession.watching(v)) return; // (sent to watch someone for him: they stay where they are)
        if (VillagerHunt.hunting(v) || com.faceless.haunt.Backstab.inScene(v)) {
            if (s.masked) VillagerHunt.tick(v, s, level, now);
            return;
        }
        boolean night = Villagers.night(level);
        if (night && !s.masked) {
            if (v.isTrading() || !shownToSomeoneNear(level, v)) return;
            if (s.edge == null) s.edge = findEdge(level, v);
            if (s.edge == null) return;
            // Never vanish, or appear, in front of anyone.
            if (Villagers.watched(level, v.blockPosition()) || Villagers.watched(level, s.edge)) return;
            s.dayPos = v.blockPosition();
            if (v.isSleeping()) v.stopSleeping();
            v.teleportTo(s.edge.getX() + 0.5, s.edge.getY(), s.edge.getZ() + 0.5);
            mask(v, true);
            s.masked = true;
        } else if (s.masked) {
            if (night) {
                VillagerHunt.tick(v, s, level, now); // some nights, they go after someone
                if (VillagerHunt.hunting(v)) return;
                face(v, level);
                // wandered off (after a hunt): back to the watch spot, unseen
                if (s.edge != null && v.blockPosition().distSqr(s.edge) > 16 && !Villagers.watched(level, v.blockPosition())
                        && !Villagers.watched(level, s.edge)) {
                    v.teleportTo(s.edge.getX() + 0.5, s.edge.getY(), s.edge.getZ() + 0.5);
                }
                return;
            }
            if (Villagers.watched(level, v.blockPosition()) || (s.dayPos != null && Villagers.watched(level, s.dayPos))) return;
            mask(v, false);
            if (s.dayPos != null) v.teleportTo(s.dayPos.getX() + 0.5, s.dayPos.getY(), s.dayPos.getZ() + 0.5);
            s.masked = false;
        }
    }

    /** Put on (or take off) his mask: standing still, watching, no longer living their day. */
    public static void mask(Villager v, boolean on) {
        v.setItemSlot(EquipmentSlot.HEAD, on ? new ItemStack(ModItems.VILLAGER_MASK.get()) : ItemStack.EMPTY);
        v.setDropChance(EquipmentSlot.HEAD, 0f);
        v.setNoAi(on);
    }

    private static boolean shownToSomeoneNear(ServerLevel level, Villager v) {
        long now = level.getGameTime();
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(v) < 128 * 128 && Correspondence.hasShownHimself(p.getData(ModAttachments.HAUNT), now)) return true;
        }
        return false;
    }

    /** Turn to whoever is closest. */
    private static void face(Villager v, ServerLevel level) {
        Player near = level.getNearestPlayer(v, 48);
        if (near == null || near.isSpectator()) return;
        float yaw = (float) (Mth.atan2(near.getZ() - v.getZ(), near.getX() - v.getX()) * Mth.RAD_TO_DEG) - 90f;
        v.setYRot(yaw);
        v.setYHeadRot(yaw);
        v.setYBodyRot(yaw);
    }

    /** A spot at the edge of the village, on open ground, as close to the trees as possible. */
    @Nullable
    static BlockPos findEdge(ServerLevel level, Villager v) {
        BlockPos c = Villagers.center(v);
        RandomSource r = v.getRandom();
        BlockPos best = null;
        int bestTrees = -1;
        for (int i = 0; i < 24; i++) {
            double a = r.nextDouble() * Math.PI * 2;
            int dist = 26 + r.nextInt(12);
            int x = c.getX() + (int) Math.round(Math.cos(a) * dist), z = c.getZ() + (int) Math.round(Math.sin(a) * dist);
            if (!level.hasChunkAt(new BlockPos(x, c.getY(), z))) continue;
            BlockPos pos = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
            var below = level.getBlockState(pos.below());
            if (!below.isFaceSturdy(level, pos.below(), Direction.UP) || !below.getFluidState().isEmpty()) continue;
            if (!level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                    || !level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()
                    || !level.getBlockState(pos).getFluidState().isEmpty()) continue;
            int trees = 0;
            for (BlockPos q : BlockPos.betweenClosed(pos.offset(-6, 0, -6), pos.offset(6, 6, 6))) {
                if (level.getBlockState(q).is(BlockTags.LOGS)) trees++;
            }
            if (trees > bestTrees) {
                best = pos.immutable();
                bestTrees = trees;
            }
        }
        return best;
    }

    /** Nothing but a player can hurt one of his (not the zombies, not the fall, not the fire). /kill still works. */
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return; // /kill, the void
        if (event.getEntity() instanceof Villager v && v.getData(ModAttachments.VILLAGER).his()
                && !(event.getSource().getEntity() instanceof Player)) {
            event.setCanceled(true);
        }
    }

    /**
     * One of his, killed by a player: the mask falls; he is furious (and comes for them the next night);
     * the village, which always felt something was wrong, is grateful.
     */
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof Villager v) || !(v.level() instanceof ServerLevel level)) return;
        VillagerSoul s = v.getData(ModAttachments.VILLAGER);
        if (s.his()) VillagerHunt.forget(v.getUUID());
        if (!s.his() || !(event.getSource().getEntity() instanceof ServerPlayer killer)) return;
        HauntData d = killer.getData(ModAttachments.HAUNT);
        long now = level.getServer().overworld().getGameTime();
        v.spawnAtLocation(new ItemStack(ModItems.MASK.get()));
        killer.sendSystemMessage(Component.literal(s.name + "'s white mask falls to the ground.")
                .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        Him.add(killer, -20, "he saw what you did.");
        d.vengeance = true;
        com.faceless.ai.Events.note(killer, "killed_his", "they killed " + s.name + ", one of your villagers");
        // The village is grateful: no grudge for the killing, and better prices.
        UUID id = killer.getUUID();
        for (Villager o : level.getEntitiesOfClass(Villager.class, v.getBoundingBox().inflate(64), o -> o != v)) {
            o.getGossips().remove(id, GossipType.MAJOR_NEGATIVE, 25);
            o.getGossips().remove(id, GossipType.MINOR_NEGATIVE, 100);
            o.getGossips().add(id, GossipType.MINOR_POSITIVE, 40);
        }
        for (IronGolem g : level.getEntitiesOfClass(IronGolem.class, v.getBoundingBox().inflate(64))) {
            if (g.getTarget() == killer) g.setTarget(null);
            g.stopBeingAngry();
        }
        VillageRecords.get(level.getServer()).addFreed(new VillageRecords.Freed(s.name, id, killer.getGameProfile().getName(),
                Villagers.center(v), now));
    }

    /** The first night after you killed one of his: he comes. */
    private static void vengeance(ServerPlayer p, HauntData d, ServerLevel level, long now) {
        if (!d.vengeance || p.level() != level || !Villagers.night(level) || d.forest.active || d.ending.stopsHaunting() || HimMode.active(p)) return;
        d.vengeance = false;
        HauntManager.spawnSighting(p, 3, true);
        Torment.trigger(p, ScareKind.BREATH, 3, true);
        Correspondence.later(p, 100, q -> com.faceless.haunt.Impaling.jumpscare(q, 4));
    }

    // ================================================================ fear

    /** Once he's bold, villagers who see him run (and ring the bell, if they're near it). */
    private static void panicNearHim(ServerLevel level, long now) {
        List<FacelessEntity> him = new ArrayList<>();
        for (ServerPlayer p : level.players()) {
            for (FacelessEntity f : level.getEntitiesOfClass(FacelessEntity.class, p.getBoundingBox().inflate(96))) {
                if (!him.contains(f)) him.add(f);
            }
        }
        for (FacelessEntity f : him) {
            if (f.isCameraOnly()) continue;
            int stage = 2;
            for (ServerPlayer p : level.players()) {
                if (f.isVictim(p)) stage = p.getData(ModAttachments.HAUNT).stage(now);
            }
            if (stage < 2) continue;
            int range = stage >= 3 ? 40 : 24;
            for (Villager v : level.getEntitiesOfClass(Villager.class, f.getBoundingBox().inflate(range))) {
                if (!v.getData(ModAttachments.VILLAGER).his()) panic(v, f);
            }
        }
    }

    /** They run from {@code from}, as if it had hurt them. */
    static void panic(Villager v, LivingEntity from) {
        v.getBrain().setMemoryWithExpiry(MemoryModuleType.HURT_BY_ENTITY, from, 100L);
        v.getBrain().setMemoryWithExpiry(MemoryModuleType.HURT_BY, v.damageSources().generic(), 100L);
    }

    // ================================================================ missing

    /**
     * Very rarely, once he's bold, he takes someone from the village you live in: at night, where
     * nobody can see. Posters go up; the others talk about it. Never from a village of fewer than four.
     */
    private static void taking(ServerPlayer p, HauntData d, ServerLevel level, long now) {
        if (p.level() != level || d.proxy || d.forest.active || d.ending.stopsHaunting() || HimMode.active(p)) return;
        if (d.stage(now) < 2 || now - d.firstTick < FacelessConfig.quietDays() * HauntData.DAY) return;
        BlockPos home = Villagers.homeVillage(p);
        if (home == null || !Villagers.night(level)) return;
        RandomSource r = p.getRandom();
        long gap = (long) (HauntData.DAY * (6 + r.nextInt(5)) * FacelessConfig.rarity() / 5.0);
        if (d.nextTaking < 0) {
            d.nextTaking = now + gap;
            return;
        }
        if (now < d.nextTaking) return;
        List<Villager> all = level.getEntitiesOfClass(Villager.class, new AABB(home).inflate(80), v -> !v.isBaby());
        List<Villager> unseen = new ArrayList<>();
        for (Villager v : all) {
            if (!Villagers.soul(v).his() && !v.isTrading() && !Villagers.watched(level, v.blockPosition())) unseen.add(v);
        }
        if (all.size() < 4 || unseen.isEmpty()) {
            d.nextTaking = now + HauntData.DAY / 2; // not tonight
            return;
        }
        Villager v = unseen.get(r.nextInt(unseen.size()));
        VillagerSoul s = Villagers.soul(v);
        VillageRecords.get(level.getServer()).addMissing(new VillageRecords.Missing(s.name, Villagers.jobWord(v), Villagers.center(v), now));
        v.discard();
        Posters.postAround(level, home, s.name, 2);
        com.faceless.ai.Events.note(p, "took", "you took " + s.name + " from their village in the night");
        d.nextTaking = now + gap;
    }

    // ================================================================ for admins

    /** The villager {@code p} is looking at (within 8 blocks), or null. */
    @Nullable
    public static Villager lookedAt(ServerPlayer p) {
        var eye = p.getEyePosition();
        var look = p.getViewVector(1f);
        Villager best = null;
        double bestDot = 0.93;
        for (Villager v : p.serverLevel().getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(8))) {
            double dot = v.getEyePosition().subtract(eye).normalize().dot(look);
            if (dot > bestDot && p.hasLineOfSight(v)) {
                best = v;
                bestDot = dot;
            }
        }
        return best;
    }

    /** Admin: the villager you're looking at becomes one of his (or, if they already are, an ordinary villager again). */
    public static String toggleHis(ServerPlayer p) {
        Villager v = lookedAt(p);
        if (v == null || v.isBaby()) return "Look at a grown villager first (within 8 blocks).";
        VillagerSoul s = Villagers.soul(v);
        if (s.his()) {
            if (s.masked) mask(v, false);
            s.kind = VillagerSoul.ORDINARY;
            s.masked = false;
            return s.name + " is an ordinary villager again.";
        }
        s.kind = VillagerSoul.HIS;
        s.edge = null;
        return s.name + " is one of his now: odd by day, masked at the edge of the village after dark"
                + " (once he has shown himself to someone nearby).";
    }

    /** Admin: the villager you're looking at (one of his) puts the mask on right where they stand, or takes it off. */
    public static String toggleWatch(ServerPlayer p) {
        Villager v = lookedAt(p);
        if (v == null) return "Look at a villager first (within 8 blocks).";
        VillagerSoul s = Villagers.soul(v);
        if (!s.his()) return s.name + " isn't one of his. (/faceless villager his)";
        if (s.masked) {
            mask(v, false);
            s.masked = false;
            return s.name + " takes the mask off.";
        }
        s.dayPos = v.blockPosition();
        mask(v, true);
        s.masked = true;
        return s.name + " puts his mask on and stands watch (until dawn).";
    }

    /** Admin: he takes someone from the village around you, now. */
    public static String takeNow(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        Villager pick = null;
        for (Villager v : level.getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(64), v -> !v.isBaby())) {
            if (!Villagers.soul(v).his() && !v.isTrading() && (pick == null || v.distanceToSqr(p) > pick.distanceToSqr(p))) pick = v;
        }
        if (pick == null) return "No villager near you for him to take.";
        VillagerSoul s = Villagers.soul(pick);
        long now = level.getServer().overworld().getGameTime();
        VillageRecords.get(level.getServer()).addMissing(new VillageRecords.Missing(s.name, Villagers.jobWord(pick), Villagers.center(pick), now));
        pick.discard();
        int posters = Posters.postAround(level, p.blockPosition(), s.name, 2);
        return "He took " + s.name + ". The others will talk about it" + (posters > 0 ? ", and posters went up nearby." : ".");
    }

    // ================================================================ suspicion

    /**
     * His proxies, seen in his mask (or hood) in a village, are talked about. Once they suspect you:
     * whispers as you pass, the golem watches you (and attacks if you wear the mask among them),
     * they charge you more (VillagerTalk), and at night they run from you.
     */
    private static void suspicion(ServerPlayer p, HauntData d, ServerLevel level, long now) {
        if (p.level() != level) return;
        boolean inVillage = level.isCloseToVillage(p.blockPosition(), 2);
        boolean masked = MaskItem.wearing(p);
        boolean raised = false;
        if (!d.proxy) {
            // only his proxies earn it; anyone else's (an admin's doing) fades within the hour
            if (d.suspicion > 0 && now % 1200 == 0) d.suspicion--;
            if (d.suspicion == 0) return;
        } else if (inVillage && (masked || Proxy.wearingHood(p))) {
            boolean seen = !level.getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(16),
                    v -> !v.getData(ModAttachments.VILLAGER).his() && v.hasLineOfSight(p)).isEmpty();
            if (seen) {
                d.suspicion = Math.min(100, d.suspicion + (masked ? 2 : 1));
                raised = true;
            }
        }
        if (d.proxy && !raised && d.suspicion > 0 && now % 3600 == 0) d.suspicion--; // people forget, slowly
        if (!inVillage || p.isCreative()) return;
        RandomSource r = p.getRandom();
        int sure = Villagers.suspicion(d);
        // The golem: watches you once they suspect you, and comes for you in that mask.
        for (IronGolem g : level.getEntitiesOfClass(IronGolem.class, p.getBoundingBox().inflate(32))) {
            if (masked && sure >= 1) {
                g.setTarget(p);
            } else if (g.getTarget() == p && !masked) {
                g.setTarget(null);
                g.stopBeingAngry();
            } else if (sure >= 1 && g.getTarget() == null) {
                g.getLookControl().setLookAt(p, 30f, 30f);
                if (g.distanceToSqr(p) > 10 * 10) g.getNavigation().moveTo(p, 0.55);
            }
        }
        if (sure == 0) return;
        // At night, once they're afraid of you, they run.
        if (d.suspicion >= 50 && Villagers.night(level)) {
            for (Villager v : level.getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(10),
                    v -> !v.getData(ModAttachments.VILLAGER).his() && !v.isTrading())) {
                panic(v, p);
            }
        }
        // Whispers as you walk by.
        long next = NEXT_WHISPER.getOrDefault(p.getUUID(), 0L);
        if (now >= next && r.nextInt(5) == 0) {
            Villager w = null;
            for (Villager v : level.getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(6),
                    v -> !v.isTrading() && !v.isBaby() && !v.getData(ModAttachments.VILLAGER).his())) {
                if (w == null || v.distanceToSqr(p) < w.distanceToSqr(p)) w = v;
            }
            if (w != null) {
                String[] pool = VillagerLines.WHISPER[sure - 1];
                p.sendSystemMessage(Component.literal("<" + Villagers.soul(w).name + "> ").withStyle(ChatFormatting.GRAY)
                        .append(Component.literal(pool[r.nextInt(pool.length)]).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC)));
                NEXT_WHISPER.put(p.getUUID(), now + 20 * 90);
            }
        }
    }
}
