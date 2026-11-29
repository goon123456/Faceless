package com.faceless.client;

import com.faceless.death.Corpses;
import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.client.event.RenderLivingEvent;

/**
 * Death, as you see it: in a world with bodies, something dying doesn't tip over red and vanish (its
 * body is already lying there); with blood, nothing flashes red when hit (it bleeds instead).
 */
public final class DeathClient {
    private DeathClient() {}

    private static boolean corpses = true, blood = true;
    /** The hurt and death timers we hid for each creature being drawn, to put back after. */
    private static final Deque<int[]> SAVED = new ArrayDeque<>();

    public static void settings(boolean corpsesOn, boolean bloodOn) {
        corpses = corpsesOn;
        blood = bloodOn;
    }

    public static void onRenderPre(RenderLivingEvent.Pre<?, ?> event) {
        LivingEntity e = event.getEntity();
        if (corpses && e.isDeadOrDying() && Corpses.leavesBody(e)) {
            event.setCanceled(true); // its body is drawn instead
            return;
        }
        SAVED.push(new int[] {e.hurtTime, e.deathTime});
        if (blood) e.hurtTime = 0;
    }

    public static void onRenderPost(RenderLivingEvent.Post<?, ?> event) {
        int[] saved = SAVED.poll();
        if (saved == null) return;
        event.getEntity().hurtTime = saved[0];
        event.getEntity().deathTime = saved[1];
    }
}
