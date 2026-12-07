package com.faceless.client;

import com.faceless.entity.FacelessEntity;
import com.faceless.item.CamcorderItem;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * Looking through the camcorder: a grainy green picture, scanlines, a blinking REC and a running
 * counter. When he's close (seen or unseen), the picture tears and rolls. The camera's brought up to your eye first
 * (see HandFeel), and the viewfinder takes over when it gets there.
 */
public final class CamcorderView {
    private CamcorderView() {}

    private static final RandomSource RAND = RandomSource.create();
    private static long startedAt;

    /** True while the local player is filming in first person. */
    public static boolean filming() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && CamcorderItem.recording(mc.player) && mc.options.getCameraType().isFirstPerson();
    }

    /** True once the camera's all the way up at your eye (it takes a moment to get there): the viewfinder's all you see. */
    public static boolean viewfinder() {
        if (!filming()) return false;
        PlayerPose.State s = PlayerPose.state(Minecraft.getInstance().player);
        return s == null || s.cam >= 1f;
    }

    /** Whether the local player can see this one of him at all. */
    public static boolean canSee(FacelessEntity entity) {
        return !entity.isCameraOnly() || filming();
    }

    /** 0..1: how badly he's disturbing the picture right now. */
    private static float interference(LocalPlayer player) {
        double nearest = 999;
        for (FacelessEntity f : player.level().getEntitiesOfClass(FacelessEntity.class, player.getBoundingBox().inflate(40), f -> f.scare == null)) {
            nearest = Math.min(nearest, f.distanceTo(player));
        }
        return (float) Mth.clamp((32.0 - nearest) / 26.0, 0.0, 1.0);
    }

    public static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (FootageReplay.playing()) {
            FootageReplay.render(g, delta);
            return;
        }
        if (!viewfinder()) {
            startedAt = 0;
            return;
        }
        if (startedAt == 0) startedAt = System.currentTimeMillis();
        int w = g.guiWidth(), h = g.guiHeight();
        float bad = interference(mc.player);

        g.fill(0, 0, w, h, 0x3A0F3A12);                                   // green tint
        for (int y = 0; y < h; y += 3) g.fill(0, y, w, y + 1, 0x22000000); // scanlines
        StaticEffect.drawNoise(g, 0.10f + 0.35f * bad);
        // Dark rounded corners of the little screen.
        int b = Math.max(12, w / 30);
        g.fill(0, 0, w, b, 0xCC000000);
        g.fill(0, h - b, w, h, 0xCC000000);
        g.fill(0, 0, b, h, 0xCC000000);
        g.fill(w - b, 0, w, h, 0xCC000000);
        // Tearing when he's near: bright and dark bands that jump around.
        int tears = Math.round(bad * 6);
        for (int i = 0; i < tears; i++) {
            int y = RAND.nextInt(h), th = 1 + RAND.nextInt(3 + Math.round(bad * 6));
            g.fill(0, y, w, y + th, RAND.nextBoolean() ? 0x55E0FFE0 : 0x88000000);
        }
        int jx = bad > 0.4f && RAND.nextInt(4) == 0 ? RAND.nextInt(5) - 2 : 0;
        var font = mc.font;
        long ms = System.currentTimeMillis() - startedAt;
        if ((ms / 600) % 2 == 0) {
            g.fill(b + 8 + jx, b + 8, b + 14 + jx, b + 14, 0xFFD02020);
        }
        g.drawString(font, "REC", b + 18 + jx, b + 7, 0xFFE8F0E8, false);
        long s = ms / 1000;
        String time = String.format("%02d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60);
        g.drawString(font, time, w - b - 8 - font.width(time) + jx, h - b - 14, 0xFFE8F0E8, false);
        g.drawString(font, "SP", w - b - 8 - font.width("SP"), b + 7, 0xFFE8F0E8, false);
        // Battery icon.
        int bx = b + 8, by = h - b - 16;
        g.fill(bx, by, bx + 18, by + 9, 0xFFE8F0E8);
        g.fill(bx + 1, by + 1, bx + 17, by + 8, 0xFF102010);
        g.fill(bx + 2, by + 2, bx + 12, by + 7, 0xFFE8F0E8);
        g.fill(bx + 18, by + 3, bx + 20, by + 6, 0xFFE8F0E8);
        // Focus brackets in the middle.
        int cx = w / 2, cy = h / 2, r = 14;
        for (int[] c : new int[][] {{-1, -1}, {1, -1}, {-1, 1}, {1, 1}}) {
            int x = cx + c[0] * r, y = cy + c[1] * r;
            g.fill(Math.min(x, x - c[0] * 5), y, Math.max(x, x - c[0] * 5) + 1, y + 1, 0xAAE8F0E8);
            g.fill(x, Math.min(y, y - c[1] * 5), x + 1, Math.max(y, y - c[1] * 5) + 1, 0xAAE8F0E8);
        }
        // your eye meeting the eyepiece: dark for a moment, and then the picture
        float blink = 1f - Mth.clamp(ms / 220f, 0f, 1f);
        if (blink > 0f) g.fill(0, 0, w, h, (int) (blink * blink * 255f) << 24);
    }

    /**
     * The First-person Model mod draws your own body in first person: while you look through the camcorder, it
     * leaves it out (the camera held up to your eye would fill the shot), the way it does for a spyglass. Asked
     * through its own API, only if it's installed.
     */
    public static void hookFirstPersonModel() {
        if (!net.neoforged.fml.ModList.get().isLoaded("firstperson")) return;
        try {
            Class<?> handler = Class.forName("dev.tr7zw.firstperson.api.ActivationHandler");
            Object ours = java.lang.reflect.Proxy.newProxyInstance(handler.getClassLoader(), new Class<?>[] {handler}, (self, method, args) ->
                    switch (method.getName()) {
                        case "preventFirstperson" -> filming();
                        case "hashCode" -> System.identityHashCode(self);
                        case "equals" -> args != null && args.length == 1 && self == args[0];
                        case "toString" -> "Ambient Woods camcorder";
                        default -> null;
                    });
            Class.forName("dev.tr7zw.firstperson.api.FirstPersonAPI").getMethod("registerPlayerHandler", Object.class).invoke(null, ours);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            com.faceless.Faceless.LOGGER.warn("Couldn't hook the camcorder into First-person Model", e);
        }
    }

    /** Your hand (and the camera in it) isn't in the shot. */
    public static void onRenderHand(net.neoforged.neoforge.client.event.RenderHandEvent event) {
        if (viewfinder()) event.setCanceled(true);
    }

    /** A little zoom while filming. */
    public static void onComputeFov(ViewportEvent.ComputeFov event) {
        if (FootageReplay.playing()) return;
        // (it closes in as the camera comes up, and opens out as it's lowered)
        PlayerPose.State s = PlayerPose.state(Minecraft.getInstance().player);
        float in = s == null ? (filming() ? 1f : 0f) : s.cam((float) event.getPartialTick());
        if (in > 0f && Minecraft.getInstance().options.getCameraType().isFirstPerson()) event.setFOV(event.getFOV() * Mth.lerp(in, 1f, 0.82f));
    }
}
