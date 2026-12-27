package com.faceless.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Entity;
import org.joml.Matrix4f;

/**
 * What the named ones have just said, in white bubbles over their heads: the newest at the bottom, with a tail pointing
 * down at whoever said it, and the one before it pushed up above.
 */
final class Bubbles {
    private Bubbles() {}

    private static final int WIDE = 130, LINE = 10, PAD_X = 6, PAD_Y = 4, GAP = 3, TAIL = 5;

    private static final class Bubble {
        final List<FormattedCharSequence> lines;
        final int width, height;
        final long from, until;

        Bubble(Font font, String text, long now, int ticks) {
            boolean does = text.startsWith("*");
            Component c = does ? Component.literal(text.substring(1)).withStyle(ChatFormatting.ITALIC) : Component.literal(text);
            lines = font.split(c, WIDE);
            int w = 8;
            for (FormattedCharSequence l : lines) w = Math.max(w, font.width(l));
            width = w + PAD_X * 2;
            height = lines.size() * LINE - 1 + PAD_Y * 2;
            from = now;
            until = now + ticks;
        }
    }

    private static final Map<Integer, Deque<Bubble>> UP = new HashMap<>();

    static void say(int entity, String text, int ticks) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        long now = mc.level.getGameTime();
        UP.values().removeIf(q -> q.stream().allMatch(b -> b.until < now || b.from > now)); // (long gone; or from another world)
        Deque<Bubble> q = UP.computeIfAbsent(entity, k -> new ArrayDeque<>());
        q.addLast(new Bubble(mc.font, text, now, ticks));
        while (q.size() > 2) q.removeFirst();
    }

    private static boolean speaking;

    /** The chat box has gone up, or come down (network/SpeakingPayload). */
    static void onTick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.getConnection() == null) {
            speaking = false;
            UP.clear();
            return;
        }
        boolean now = mc.screen instanceof net.minecraft.client.gui.screens.ChatScreen;
        if (now == speaking) return;
        speaking = now;
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(new com.faceless.network.SpeakingPayload(now));
    }

    static boolean over(Entity e) {
        return UP.containsKey(e.getId());
    }

    /** Over {@code e}'s head, facing whoever's looking. */
    static void render(Entity e, float partial, PoseStack ps, MultiBufferSource buffers) {
        Deque<Bubble> q = UP.get(e.getId());
        if (q == null) return;
        Minecraft mc = Minecraft.getInstance();
        float now = e.level().getGameTime() + partial;
        for (Iterator<Bubble> it = q.iterator(); it.hasNext(); ) {
            Bubble b = it.next();
            if (now >= b.until || now < b.from - 1) it.remove();
        }
        if (q.isEmpty()) {
            UP.remove(e.getId());
            return;
        }
        double far = Math.sqrt(mc.getEntityRenderDispatcher().distanceToSqr(e));
        if (far > 48) return;
        // (a bit bigger the further off they are, so it can still be read)
        float scale = 0.02f * (float) Math.max(1, Math.min(2.2, far / 7));
        ps.pushPose();
        ps.translate(0, e.getBbHeight() + 0.28, 0);
        ps.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
        ps.scale(scale, -scale, scale);
        float bottom = -TAIL;
        boolean newest = true;
        for (Iterator<Bubble> it = q.descendingIterator(); it.hasNext(); ) {
            Bubble b = it.next();
            // it swells up out of nothing, and thins away at the end
            float in = Math.min(1f, (now - b.from + 0.5f) / 3f), size = 0.6f + 0.4f * in, alpha = Math.min(in, Math.min(1f, (b.until - now) / 6f)) * (newest ? 1f : 0.75f);
            ps.pushPose();
            ps.translate(0, bottom, 0);
            ps.scale(size, size, 1f);
            draw(mc.font, b, newest, alpha, ps, buffers);
            ps.popPose();
            bottom -= b.height + GAP;
            newest = false;
        }
        ps.popPose();
    }

    private static void draw(Font font, Bubble b, boolean tail, float alpha, PoseStack ps, MultiBufferSource buffers) {
        int a = (int) (alpha * 240);
        if (a < 12) return;
        Matrix4f m = ps.last().pose();
        VertexConsumer v = buffers.getBuffer(RenderType.textBackground());
        float x0 = -b.width / 2f, x1 = b.width / 2f, y0 = -b.height, y1 = 0;
        // round corners, in steps a pixel high
        int[] in = {4, 2, 1, 1};
        quad(v, m, x0, y0 + in.length, x1, y1 - in.length, a);
        for (int i = 0; i < in.length; i++) {
            quad(v, m, x0 + in[i], y0 + i, x1 - in[i], y0 + i + 1, a);
            quad(v, m, x0 + in[i], y1 - i - 1, x1 - in[i], y1 - i, a);
        }
        if (tail) for (int i = 0; i < TAIL; i++) quad(v, m, -TAIL + i, y1 + i, TAIL - i, y1 + i + 1, a);
        int ink = a << 24 | 0x202024;
        ps.pushPose();
        ps.translate(0, 0, 0.03f / 0.02f);
        Matrix4f t = ps.last().pose();
        float y = y0 + PAD_Y + 0.5f;
        for (FormattedCharSequence l : b.lines) {
            font.drawInBatch(l, -font.width(l) / 2f, y, ink, false, t, buffers, Font.DisplayMode.POLYGON_OFFSET, 0, LightTexture.FULL_BRIGHT);
            y += LINE;
        }
        ps.popPose();
    }

    private static void quad(VertexConsumer v, Matrix4f m, float x0, float y0, float x1, float y1, int a) {
        int c = a << 24 | 0xF7F7F7;
        v.addVertex(m, x0, y0, 0).setColor(c).setLight(LightTexture.FULL_BRIGHT);
        v.addVertex(m, x0, y1, 0).setColor(c).setLight(LightTexture.FULL_BRIGHT);
        v.addVertex(m, x1, y1, 0).setColor(c).setLight(LightTexture.FULL_BRIGHT);
        v.addVertex(m, x1, y0, 0).setColor(c).setLight(LightTexture.FULL_BRIGHT);
    }
}
