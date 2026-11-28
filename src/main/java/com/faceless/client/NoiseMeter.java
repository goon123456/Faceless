package com.faceless.client;

import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/** In the Dead Forest, with voice chat: a thin bar showing how loud you are, and where he starts to hear you. */
public final class NoiseMeter {
    private NoiseMeter() {}

    private static int level, state, talkMark = 37, shoutMark = 70;
    private static long lastUpdate;
    private static float shown;

    public static void update(int newLevel, int newState, int newTalk, int newShout) {
        level = newLevel;
        state = newState;
        talkMark = newTalk;
        shoutMark = newShout;
        lastUpdate = Util.getMillis();
    }

    public static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (!ForestClient.inForest() || mc.options.hideGui || lastUpdate == 0) return;
        long age = Util.getMillis() - lastUpdate;
        if (age > 2500) return; // nobody has spoken for a while: hide it
        int target = age > 400 ? 0 : level;
        shown += (target - shown) * 0.35f;

        int w = 70, h = 4;
        int x = 8, y = g.guiHeight() - 30;
        float fade = age > 1500 ? 1f - (age - 1500) / 1000f : 1f;
        int a = (int) (200 * fade) << 24;
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, a | 0x000000);
        g.fill(x, y, x + w, y + h, a | 0x1A1A1A);
        int color = state == 2 ? 0xB01010 : state == 1 ? 0xB08A20 : 0x6A6A6A;
        g.fill(x, y, x + Math.round(w * shown / 100f), y + h, a | color);
        // Where talking and shouting begin.
        g.fill(x + w * talkMark / 100, y - 2, x + w * talkMark / 100 + 1, y + h + 2, a | 0xC8B070);
        g.fill(x + w * shoutMark / 100, y - 2, x + w * shoutMark / 100 + 1, y + h + 2, a | 0xD02020);
        g.drawString(mc.font, state == 2 ? "he hears you" : state == 1 ? "too loud" : "quiet", x, y - 11,
                (a & 0xFF000000) | (state == 2 ? 0xD02020 : state == 1 ? 0xC8B070 : 0x8A8A8A), false);
    }
}
