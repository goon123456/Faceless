package com.faceless.client;

import com.faceless.network.VillagerChoicePayload;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Talking to a villager, in the style of an NPC dialogue window: their name across the top, the
 * villager themselves on the left (they follow your mouse), what they say in a speech bubble, and
 * what you can say back as buttons underneath. Escape, the × or Goodbye ends it; Trade opens their trades.
 */
public class VillagerTalkScreen extends Screen {
    // the classic light grey window
    private static final int OUTLINE = 0xFF1E1E1E, FACE = 0xFFC6C6C6, LIGHT = 0xFFFFFFFF, SHADE = 0xFF555555, TITLE = 0xFF404040;
    private static final int PORTRAIT = 0xFF4B4B4B, BUBBLE = 0xFFEDE9E5, BUBBLE_SHADE = 0xFF9C9C9C, TEXT = 0xFF1C1C1C;
    private static final int MARGIN = 8, TOP = 22, PORTRAIT_SIZE = 100, TAIL = 11, BUTTON_H = 20, GAP = 4;

    private final int villager;
    private String who, line;
    private final List<String[]> options = new ArrayList<>();
    private int age;
    private boolean done;
    /** Where you type your own words; what's in it (kept when the window's redrawn); waiting on their answer to it. */
    private net.minecraft.client.gui.components.EditBox input;
    private String typed = "";
    private boolean thinking;

    public VillagerTalkScreen(int villager, String who, String line, List<String> options) {
        super(Component.literal(who));
        this.villager = villager;
        set(who, line, options);
    }

    public int villager() {
        return villager;
    }

    /** They answered: new words, new choices, same window. */
    public void update(String who, String line, List<String> options) {
        thinking = false;
        set(who, line, options);
        age = 0;
        if (minecraft != null) rebuildWidgets();
    }

    private void set(String who, String line, List<String> options) {
        this.who = who;
        this.line = line;
        this.options.clear();
        for (String o : options) {
            int bar = o.indexOf('|');
            this.options.add(bar < 0 ? new String[] {o, o} : new String[] {o.substring(0, bar), o.substring(bar + 1)});
        }
        if (this.options.isEmpty()) this.options.add(new String[] {"bye", "Goodbye"});
    }

    // ================================================================ layout

    private int panelW() {
        return Math.min(380, width - 16);
    }

    private int bubbleX() {
        return left() + MARGIN + PORTRAIT_SIZE + TAIL + 2;
    }

    private int bubbleW() {
        return left() + panelW() - MARGIN - bubbleX();
    }

    private List<FormattedCharSequence> wrapped() {
        return font.split(Component.literal(line), Math.max(40, bubbleW() - 14));
    }

    private int contentH() {
        return Math.max(PORTRAIT_SIZE, wrapped().size() * (font.lineHeight + 1) + 14);
    }

    private int rows() {
        return (options.size() + 2) / 3;
    }

    private int panelH() {
        return TOP + contentH() + MARGIN + rows() * (BUTTON_H + GAP) + BUTTON_H + MARGIN;
    }

    private int left() {
        return (width - panelW()) / 2;
    }

    private int top() {
        return Math.max(4, (height - panelH()) / 2);
    }

    @Override
    protected void init() {
        int x = left(), w = panelW();
        int y = top() + TOP + contentH() + MARGIN;
        int bw = (w - 2 * MARGIN - 2 * GAP) / 3;
        for (int i = 0; i < options.size(); i++) {
            String[] o = options.get(i);
            int col = i % 3, row = i / 3;
            addRenderableWidget(new TalkButton(x + MARGIN + col * (bw + GAP), y + row * (BUTTON_H + GAP), bw, BUTTON_H,
                    Component.literal(o[1]), () -> choose(o[0])));
        }
        addRenderableWidget(new CloseButton(x + w - 15, top() + 5, () -> choose("bye")));
        // ...or say something of your own
        int iy = y + rows() * (BUTTON_H + GAP), sayW = 50;
        input = new net.minecraft.client.gui.components.EditBox(font, x + MARGIN, iy, w - 2 * MARGIN - sayW - GAP, BUTTON_H,
                Component.literal("Say something"));
        input.setMaxLength(200);
        input.setValue(typed);
        input.setHint(Component.literal("Say something...").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        input.setResponder(t -> typed = t);
        addRenderableWidget(input);
        addRenderableWidget(new TalkButton(x + w - MARGIN - sayW, iy, sayW, BUTTON_H, Component.literal("Say"), this::sayTyped));
        setInitialFocus(input);
    }

    private void sayTyped() {
        String t = typed.trim();
        if (t.isEmpty() || done || thinking) return;
        PacketDistributor.sendToServer(new VillagerChoicePayload(villager, "say:" + t));
        typed = "";
        if (input != null) input.setValue("");
        thinking = true;
        line = "...";
        age = 0;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if ((key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || key == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) && input != null && input.isFocused()) {
            sayTyped();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    private void choose(String key) {
        if (done) return;
        PacketDistributor.sendToServer(new VillagerChoicePayload(villager, key));
        if (key.equals("bye") || key.equals("trade")) {
            done = true;
            onClose();
        }
    }

    @Override
    public void tick() {
        age++;
    }

    /** Escape: you walked away. */
    @Override
    public void onClose() {
        if (!done) {
            done = true;
            PacketDistributor.sendToServer(new VillagerChoicePayload(villager, "bye"));
        }
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ================================================================ drawing

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0x50000000); // the world stays visible behind it, a little dimmed
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        int x = left(), y = top(), w = panelW(), h = panelH();
        window(g, x, y, w, h);
        g.drawString(font, who, x + (w - font.width(who)) / 2, y + 8, TITLE, false);

        // the villager themselves, in a dark frame
        int px = x + MARGIN, py = y + TOP, ch = contentH();
        int pTop = py + (ch - PORTRAIT_SIZE) / 2;
        g.fill(px, pTop, px + PORTRAIT_SIZE, pTop + PORTRAIT_SIZE, OUTLINE);
        g.fill(px + 1, pTop + 1, px + PORTRAIT_SIZE - 1, pTop + PORTRAIT_SIZE - 1, PORTRAIT);
        if (minecraft != null && minecraft.level != null && minecraft.level.getEntity(villager) instanceof LivingEntity v) {
            // close up: head and shoulders, like a portrait (they follow your mouse)
            InventoryScreen.renderEntityInInventoryFollowsMouse(g, px + 1, pTop + 1, px + PORTRAIT_SIZE - 1, pTop + PORTRAIT_SIZE - 1,
                    80, 0.45f, mouseX, mouseY, v);
        }

        // what they say, in a speech bubble pointing at them
        int bx = bubbleX(), bw = bubbleW();
        bubble(g, bx, py, bw, ch, pTop + PORTRAIT_SIZE / 2 - 6);
        if (thinking) {
            // they're thinking of what to say: three dots, bobbing one after another
            float t = age + partialTick;
            for (int i = 0; i < 3; i++) {
                float phase = (t * 0.25f - i * 0.7f) % ((float) Math.PI * 2f);
                if (phase < 0) phase += (float) Math.PI * 2f;
                int lift = phase < Math.PI ? Math.round((float) Math.sin(phase) * 3f) : 0;
                int dx = bx + 9 + i * 7, dy = py + 10 - lift;
                g.fill(dx, dy, dx + 4, dy + 4, TEXT);
            }
            for (var child : renderables) child.render(g, mouseX, mouseY, partialTick);
            return;
        }
        int shown = (int) ((age + partialTick) * 2.2f);
        int ty = py + 7, used = 0;
        for (FormattedCharSequence seq : wrapped()) {
            if (used >= shown) break;
            StringBuilder b = new StringBuilder();
            seq.accept((index, style, cp) -> {
                b.appendCodePoint(cp);
                return true;
            });
            String s = b.toString();
            g.drawString(font, s.substring(0, Math.min(s.length(), shown - used)), bx + 7, ty, TEXT, false);
            used += s.length();
            ty += font.lineHeight + 1;
        }
        for (var child : renderables) child.render(g, mouseX, mouseY, partialTick);
    }

    /** The light grey window: black rim, rounded corners, white top-left edge, dark bottom-right edge. */
    private static void window(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x + 2, y, x + w - 2, y + h, OUTLINE);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, OUTLINE);
        g.fill(x, y + 2, x + w, y + h - 2, OUTLINE);
        g.fill(x + 1, y + 2, x + w - 1, y + h - 2, FACE);
        g.fill(x + 2, y + 1, x + w - 2, y + h - 1, FACE);
        g.fill(x + 2, y + 2, x + w - 3, y + 4, LIGHT);
        g.fill(x + 2, y + 2, x + 4, y + h - 3, LIGHT);
        g.fill(x + 3, y + h - 4, x + w - 2, y + h - 2, SHADE);
        g.fill(x + w - 4, y + 3, x + w - 2, y + h - 2, SHADE);
        g.fill(x + 4, y + 4, x + w - 4, y + h - 4, FACE);
    }

    /** A rounded off-white bubble with a soft shadow, and a tail pointing left at {@code tailY}. */
    private static void bubble(GuiGraphics g, int x, int y, int w, int h, int tailY) {
        rounded(g, x + 2, y + 2, w, h, BUBBLE_SHADE);
        tail(g, x + 1, tailY + 2, BUBBLE_SHADE);
        rounded(g, x, y, w, h, BUBBLE);
        tail(g, x, tailY, BUBBLE);
    }

    private static void rounded(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x + 3, y, x + w - 3, y + h, color);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, color);
        g.fill(x, y + 3, x + w, y + h - 3, color);
    }

    private static void tail(GuiGraphics g, int x, int cy, int color) {
        for (int dy = -7; dy <= 7; dy++) {
            int len = Math.round(TAIL * (1f - Math.abs(dy) / 7.5f));
            if (len > 0) g.fill(x - len, cy + dy, x + 1, cy + dy + 1, color);
        }
    }

    // ================================================================ buttons

    /** A light grey button with dark text, like the window. */
    private final class TalkButton extends AbstractButton {
        private final Runnable action;

        TalkButton(int x, int y, int w, int h, Component message, Runnable action) {
            super(x, y, w, h, message);
            this.action = action;
        }

        @Override
        public void onPress() {
            action.run();
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            boolean hot = isHoveredOrFocused();
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            g.fill(x, y, x + w, y + h, OUTLINE);
            g.fill(x + 1, y + 1, x + w - 1, y + h - 1, hot ? 0xFFE4E4E4 : 0xFFD2D2D2);
            g.fill(x + 1, y + 1, x + w - 1, y + 2, LIGHT);
            g.fill(x + 1, y + h - 3, x + w - 1, y + h - 1, hot ? 0xFFAAAAAA : 0xFF8F8F8F);
            String text = font.plainSubstrByWidth(getMessage().getString(), w - 6);
            g.drawString(font, text, x + (w - font.width(text)) / 2, y + (h - 8) / 2 - 1, TITLE, false);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }

    /** The × in the corner. */
    private final class CloseButton extends AbstractButton {
        private final Runnable action;

        CloseButton(int x, int y, Runnable action) {
            super(x, y, 11, 11, Component.literal("Close"));
            this.action = action;
        }

        @Override
        public void onPress() {
            action.run();
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            String x = "×";
            g.drawString(font, x, getX() + (getWidth() - font.width(x)) / 2, getY() + 2, isHoveredOrFocused() ? 0xFF000000 : TITLE, false);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }
}
