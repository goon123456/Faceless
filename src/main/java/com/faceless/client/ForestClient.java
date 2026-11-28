package com.faceless.client;

import com.faceless.Faceless;
import com.faceless.item.FlashlightItem;
import com.faceless.network.ForestHudPayload;
import com.faceless.registry.ModDimensions;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.client.event.ViewportEvent;

/** What the Dead Forest looks like from inside: fog, darkness, and the edge of a flashlight beam. */
public final class ForestClient {
    private static final ResourceLocation BEAM = Faceless.id("textures/misc/flashlight.png");
    private static final RandomSource RAND = RandomSource.create();

    private static boolean active;
    private static int pages;
    private static int battery;
    private static boolean exitOpen;

    private ForestClient() {}

    public static void update(ForestHudPayload payload) {
        active = payload.active();
        pages = payload.pages();
        battery = payload.battery();
        exitOpen = payload.exitOpen();
    }

    public static boolean inForest() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null && mc.level.dimension() == ModDimensions.DEAD_FOREST;
    }

    public static boolean active() {
        return active && inForest();
    }

    public static int pages() {
        return pages;
    }

    public static int battery() {
        return battery;
    }

    public static boolean exitOpen() {
        return exitOpen;
    }

    // ---------------------------------------------------------------- fog

    /** Holding a switched-on flashlight with charge left. */
    public static boolean lit() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || battery <= 0) return false;
        return FlashlightItem.isLit(mc.player.getMainHandItem()) || FlashlightItem.isLit(mc.player.getOffhandItem());
    }

    public static void onRenderFog(ViewportEvent.RenderFog event) {
        if (!inForest()) return;
        float far = lit() ? 22f : 7f;
        event.setNearPlaneDistance(0f);
        event.setFarPlaneDistance(far);
        event.setCanceled(true);
    }

    public static void onFogColor(ViewportEvent.ComputeFogColor event) {
        if (!inForest()) return;
        event.setRed(0.025f);
        event.setGreen(0.025f);
        event.setBlue(0.03f);
    }

    // ---------------------------------------------------------------- overlay

    /** Dark edges around the beam. Heavier as the battery dies; flickers when it's nearly gone. */
    public static void renderBeam(GuiGraphics g, DeltaTracker delta) {
        if (!inForest() || Minecraft.getInstance().options.hideGui) return;
        float pct = battery / 100f;
        // A strong beam: only the edges of the screen fall into darkness, more so as the battery dies.
        float alpha = !lit() ? 0.97f : 0.35f + 0.4f * (1f - pct);
        if (battery > 0 && battery < 15 && RAND.nextFloat() < 0.15f) alpha = 0.97f;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.setColor(1f, 1f, 1f, alpha);
        g.blit(BEAM, 0, 0, g.guiWidth(), g.guiHeight(), 0f, 0f, 256, 256, 256, 256);
        g.setColor(1f, 1f, 1f, 1f);
    }
}
