package com.faceless.client;

import com.faceless.entity.FacelessEntity;
import com.faceless.registry.ModEntities;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;

/**
 * He doesn't just stop being drawn. When he goes while you can see him, what's left of him stays where he stood for
 * less than half a second, exactly as he was (mid-wave, mid-step): tearing, thinning, pulled up into nothing (see
 * FacelessRenderer), shedding black as it goes; and then a last breath of it hangs where he was.
 *
 * Yours alone: it's a stand-in on your own side, nothing the server knows about.
 */
public final class HimFade {
    private HimFade() {}

    /** Stand-ins' ids: from here down, a handful at most at once. */
    private static final int FIRST_ID = -77_100;
    private static final List<FacelessEntity> WAITING = new ArrayList<>(), FADING = new ArrayList<>();
    private static int made;

    public static void onGone(EntityLeaveLevelEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (!(event.getEntity() instanceof FacelessEntity him) || !event.getLevel().isClientSide() || mc.level != event.getLevel()
                || mc.player == null || him.getId() < 0 || him.tickCount < 10 || him.distanceToSqr(mc.player) > 40 * 40) return;
        // (holding someone, or it's all about to be in your face anyway: gone, as he always was)
        if ((him.grabbedAt >= 0 && him.letGoAt < 0) || Jumpscares.active() || WAITING.size() + FADING.size() >= 6) {
            ink(mc, him, 44, 0.0, 3.3);
            return;
        }
        FacelessEntity left = ModEntities.FACELESS.get().create(mc.level);
        if (left == null) {
            ink(mc, him, 44, 0.0, 3.3);
            return;
        }
        left.setId(FIRST_ID - (made++ & 63));
        left.fadeFrom(him);
        WAITING.add(left); // (put into the world on the next tick: not while he's being taken out of it)
        ink(mc, him, 10, 0.0, 3.3);
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            WAITING.clear();
            FADING.clear();
            return;
        }
        if (WAITING.isEmpty() && FADING.isEmpty()) return;
        for (FacelessEntity left : WAITING) {
            if (left.level() != mc.level || mc.level.getEntity(left.getId()) != null) continue;
            // (he's been gone a tick already)
            left.tickCount++;
            mc.level.addEntity(left);
            FADING.add(left);
        }
        WAITING.clear();
        for (Iterator<FacelessEntity> it = FADING.iterator(); it.hasNext();) {
            FacelessEntity left = it.next();
            if (left.level() != mc.level || left.isRemoved()) {
                it.remove();
                continue;
            }
            int t = left.tickCount - left.fadingFrom;
            // it comes apart from the feet up
            double top = 3.3 * Math.min(1.0, (t + 1.0) / FacelessEntity.FADE_TICKS);
            ink(mc, left, 4, Math.max(0.0, top - 1.2), top);
            if (t >= FacelessEntity.FADE_TICKS) {
                ink(mc, left, 14, 1.2, 3.6);
                mc.level.removeEntity(left.getId(), Entity.RemovalReason.DISCARDED);
                it.remove();
            }
        }
    }

    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        WAITING.clear();
        FADING.clear();
    }

    /** Black, hanging in the air where he stood and sinking: {@code n} bits of it, between two heights up him. */
    private static void ink(Minecraft mc, FacelessEntity him, int n, double from, double to) {
        if (mc.level == null || !CamcorderView.canSee(him)) return;
        RandomSource r = him.getRandom();
        for (int i = 0; i < n; i++) {
            double h = from + r.nextDouble() * (to - from);
            double wide = h > 2.0 && h < 2.9 ? 0.45 : 0.2; // (shoulders)
            mc.level.addParticle(ParticleTypes.SQUID_INK, him.getX() + (r.nextDouble() - 0.5) * wide * 2, him.getY() + h,
                    him.getZ() + (r.nextDouble() - 0.5) * wide * 2, (r.nextDouble() - 0.5) * 0.02, -0.01 - r.nextDouble() * 0.03, (r.nextDouble() - 0.5) * 0.02);
        }
    }
}
