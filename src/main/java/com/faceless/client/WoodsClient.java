package com.faceless.client;

import com.faceless.world.Woods;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.ViewportEvent;

/** In his woods the fog closes in: you can't see far between the trees. It thickens as you walk in, and thins as you leave. */
public final class WoodsClient {
    /** How far you can see in there (blocks), in the day and at night. */
    private static final float DAY = 52f, NIGHT = 30f;
    /** 0 outside, 1 well inside: eased toward where you are. */
    private static float deep;
    private static long lastTick = -1;

    private WoodsClient() {}

    public static void onRenderFog(ViewportEvent.RenderFog event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        long tick = mc.level.getGameTime();
        if (tick != lastTick) {
            lastTick = tick;
            boolean in = (mc.level.getBiome(mc.player.blockPosition()).is(Woods.BIOME) || mc.level.getBiome(mc.player.blockPosition()).is(Woods.FROZEN)) && mc.level.canSeeSky(mc.player.blockPosition().above(3));
            deep += ((in ? 1f : 0f) - deep) * 0.02f;
            if (deep < 0.002f) deep = 0f;
        }
        if (deep <= 0f || event.getMode() != net.minecraft.client.renderer.FogRenderer.FogMode.FOG_TERRAIN) return;
        float night = 1f - mc.level.getSkyDarken(1f); // 1 by day, about 0.2 at night
        float reach = NIGHT + (DAY - NIGHT) * Math.max(0f, Math.min(1f, (night - 0.2f) / 0.8f));
        float far = event.getFarPlaneDistance();
        if (far <= reach) return;
        float to = far + (reach - far) * deep;
        event.setFarPlaneDistance(to);
        event.setNearPlaneDistance(Math.min(event.getNearPlaneDistance(), to * (1f - 0.85f * deep)));
        event.setCanceled(true);
    }
}
