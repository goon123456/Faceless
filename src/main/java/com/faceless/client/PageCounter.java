package com.faceless.client;

import com.faceless.Faceless;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/** "3 / 8" with a little scrap of paper, in the top-left corner. Shakes when a new page is taken. */
public final class PageCounter {
    private static final ResourceLocation ICON = Faceless.id("textures/entity/page.png");
    private static final RandomSource RAND = RandomSource.create();
    private static final int TOTAL = 8;

    private static int count;
    private static boolean visible;
    private static long changedAt;

    private PageCounter() {}

    public static void update(int newCount, boolean started) {
        if (newCount != count) changedAt = System.currentTimeMillis();
        count = newCount;
        visible = started;
    }

    public static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null) return;
        if (ForestClient.active()) {
            renderForest(g, mc);
            return;
        }
        if (!visible) return;

        float sinceChange = (System.currentTimeMillis() - changedAt) / 1000f;
        boolean fresh = sinceChange < 2.5f;
        int jx = fresh ? RAND.nextInt(3) - 1 : 0, jy = fresh ? RAND.nextInt(3) - 1 : 0;
        int x = 6 + jx, y = 6 + jy;

        RenderSystem.enableBlend();
        g.blit(ICON, x, y - 2, 14, 14, 0f, 0f, 32, 32, 32, 32);

        String text = count + " / " + TOTAL;
        // Pale like the paper; flashes dark red right after you take one.
        int color = 0xE8DCC4;
        if (fresh) {
            float t = Mth.clamp(sinceChange / 2.5f, 0f, 1f);
            int r = (int) Mth.lerp(t, 0xB0, 0xE8), gg = (int) Mth.lerp(t, 0x20, 0xDC), b = (int) Mth.lerp(t, 0x18, 0xC4);
            color = (r << 16) | (gg << 8) | b;
        }
        g.drawString(mc.font, text, x + 17, y + 1, 0xFF000000 | color, true);
    }

    private static int lastForestPages = -1;

    /** Inside the forest: forest pages, plus the flashlight battery as a little bar. */
    private static void renderForest(GuiGraphics g, Minecraft mc) {
        int fp = ForestClient.pages();
        if (fp != lastForestPages) {
            if (lastForestPages >= 0) changedAt = System.currentTimeMillis();
            lastForestPages = fp;
        }
        boolean fresh = (System.currentTimeMillis() - changedAt) < 2500;
        int jx = fresh ? RAND.nextInt(3) - 1 : 0, jy = fresh ? RAND.nextInt(3) - 1 : 0;
        int x = 6 + jx, y = 6 + jy;

        RenderSystem.enableBlend();
        g.blit(ICON, x, y - 2, 14, 14, 0f, 0f, 32, 32, 32, 32);
        String text = ForestClient.exitOpen() ? "Find the door" : fp + " / " + TOTAL;
        g.drawString(mc.font, text, x + 17, y + 1, fresh ? 0xFFB02018 : 0xFFE8DCC4, true);

        // Battery: ten cells, red when low.
        int battery = ForestClient.battery();
        int cells = (int) Math.ceil(battery / 10f);
        int by = y + 16;
        g.fill(x, by, x + 44, by + 6, 0xA0000000);
        int cellColor = battery < 15 ? 0xFFB02018 : battery < 35 ? 0xFFD8A030 : 0xFFE8DCC4;
        for (int i = 0; i < 10; i++) {
            if (i < cells) g.fill(x + 2 + i * 4, by + 1, x + 5 + i * 4, by + 5, cellColor);
        }
    }
}
