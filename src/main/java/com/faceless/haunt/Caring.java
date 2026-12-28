package com.faceless.haunt;

import com.faceless.entity.Named;
import com.faceless.entity.NamedProxy;
import com.faceless.entity.ProxyEntity;
import com.faceless.registry.ModAttachments;
import com.faceless.registry.ModItems;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.ItemStack;

/**
 * What his named ones make of somebody with his sickness: they know that cough, and they say so. One who cares about them
 * (see Bonds) comes round with a bitter tonic while it lasts, about once a day, or hands one over if they're there already.
 * And anybody sneaking about their houses had better not cough.
 */
public final class Caring {
    private Caring() {}

    /** How soon after it starts one of them has heard about it. */
    private static final int HEARS = 20 * 150;
    private static final Map<UUID, Long> NEXT = new ConcurrentHashMap<>();

    static void clear() {
        NEXT.clear();
    }

    /** They've coughed. */
    static void coughed(ServerPlayer p, boolean blood) {
        if (p.isSpectator() || Sickness.felt(p, p.getData(ModAttachments.HAUNT)) <= 0) return;
        boolean shut = Captured.shutIn(p);
        if (!shut) Homes.noise(p, p.getEyePosition(), blood ? 30f : 22f, 9);
        long now = p.getServer().overworld().getGameTime();
        if (now < NEXT.getOrDefault(p.getUUID(), 0L) || p.getRandom().nextBoolean()) return;
        ProxyEntity near = null;
        for (ProxyEntity e : p.serverLevel().getEntitiesOfClass(ProxyEntity.class, p.getBoundingBox().inflate(12), e -> e.isAlive() && e.named() != null && e.who() != null && !e.isSleeping())) {
            if (e.getTarget() != null) continue;
            if (Captured.keeping(p, e) ? false : e.named().home() != null || !e.hasLineOfSight(p)) continue; // (one at home that hasn't noticed them has nothing to say to them)
            if (near == null || e.distanceToSqr(p) < near.distanceToSqr(p)) near = e;
        }
        if (near == null) return;
        NEXT.put(p.getUUID(), now + 20 * 150);
        NamedTalk.open(p, near);
        Scenes.say(near, HomePlans.say("cough", near.who(), near.getRandom()), p);
    }

    /** Every second. */
    static void tick(ServerPlayer p, HauntData d, long now) {
        if (d.sickStage <= 0) {
            d.nextTonic = 0;
            d.tonicFrom = null;
            return;
        }
        if (d.nextTonic == 0) d.nextTonic = now + HEARS;
        if (now < d.nextTonic || now < d.sickCalmUntil || p.isSleeping() || !p.onGround() || p.getLastHurtByMob() != null || p.level().getDifficulty() == Difficulty.PEACEFUL) return;
        // one of them's here already
        for (ProxyEntity e : p.serverLevel().getEntitiesOfClass(ProxyEntity.class, p.getBoundingBox().inflate(9), e -> e.isAlive() && e.named() != null && e.named().with(p))) {
            if (e.getTarget() != null || !Bonds.cares(p, e.who())) continue;
            hand(p, e, d, now);
            return;
        }
        d.nextTonic = now + 200; // (nobody can come just now: again in a bit)
        if (Bonds.company(p)) return;
        NamedProxy who = Bonds.rescuer(p);
        if (who == null || Bonds.visit(p, who, Named.Why.VISIT) == null) return;
        d.tonicFrom = who;
        d.nextTonic = now + HauntData.DAY;
    }

    /** They've got to them. True: that's what they came for. */
    static boolean brings(ServerPlayer p, ProxyEntity e) {
        HauntData d = p.getData(ModAttachments.HAUNT);
        if (d.tonicFrom != e.who() || e.who() == null) return false;
        d.tonicFrom = null;
        if (d.sickStage <= 0) return false; // (better already)
        hand(p, e, d, p.getServer().overworld().getGameTime());
        return true;
    }

    private static void hand(ServerPlayer p, ProxyEntity e, HauntData d, long now) {
        d.nextTonic = now + HauntData.DAY;
        d.tonicFrom = null;
        e.getLookControl().setLookAt(p, 30f, 30f);
        e.gesture(ProxyEntity.OFFER);
        Scenes.say(e, HomePlans.say("tonic", e.who(), e.getRandom()), p);
        ItemStack tonic = new ItemStack(ModItems.BITTER_TONIC.get(), Bonds.romance(p, e.who()) ? 2 : 1);
        if (!p.getInventory().add(tonic)) p.drop(tonic, false);
        NamedTalk.lately(p, e.who(), "you brought them something you'd boiled up yourself for that cough");
        Bonds.closer(p, e.who(), 2, true);
    }
}
