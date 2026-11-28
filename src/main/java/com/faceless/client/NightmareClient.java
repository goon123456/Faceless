package com.faceless.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FogRenderer;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/** Inside a nightmare: your own home, but black, close, and silent apart from the drone. */
public final class NightmareClient {
    private NightmareClient() {}

    private static int ticksLeft;

    public static void set(int ticks) {
        ticksLeft = ticks;
        if (ticks > 0) Minecraft.getInstance().getMusicManager().stopPlaying();
    }

    public static boolean active() {
        return ticksLeft > 0 && Minecraft.getInstance().player != null;
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        if (ticksLeft > 0) ticksLeft--;
        if (Minecraft.getInstance().player == null) ticksLeft = 0;
    }

    public static void onRenderFog(ViewportEvent.RenderFog event) {
        if (!active()) return;
        event.setNearPlaneDistance(0f);
        event.setFarPlaneDistance(event.getMode() == FogRenderer.FogMode.FOG_SKY ? 0f : 10f);
        event.setCanceled(true);
    }

    public static void onFogColor(ViewportEvent.ComputeFogColor event) {
        if (!active()) return;
        event.setRed(0.035f);
        event.setGreen(0.012f);
        event.setBlue(0.018f);
    }
}
