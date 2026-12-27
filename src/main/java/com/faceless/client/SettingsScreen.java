package com.faceless.client;

import com.faceless.network.AdminActionPayload;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The mod's settings, in the game: Mods, this mod, Config, while you're in a world. Two pages. "Settings": every
 * switch and number, changed with a click and saved at once. "Service keys": the keys to the online services, typed
 * like passwords (shown as dots, never shown again once saved; only "set" or "not set").
 *
 * <p>The world's side decides who sees any of it: its owner in single player, an operator on a server. Anyone else gets
 * "This mod has no settings."
 */
public class SettingsScreen extends Screen {
    private static final String[][] KEYS = {
            {"openai", "ChatGPT (OpenAI) key", "Paid, and the best: asked first. platform.openai.com/api-keys"},
            {"free", "Free AI key", "Google Gemini: aistudio.google.com/apikey  OpenRouter: openrouter.ai/keys  NVIDIA: build.nvidia.com. Any other: its address, a space, then the key."},
            {"groq", "Groq key (free)", "Asked when the others can't answer. console.groq.com/keys"},
            {"assembly", "AssemblyAI key", "He understands what's said in voice chat. assemblyai.com/dashboard"}};
    private static final int PER_PAGE = 8;

    @Nullable private final Screen parent;
    @Nullable private CompoundTag state;
    private boolean keysPage;
    private int page;
    private final EditBox[] boxes = new EditBox[KEYS.length];
    private final String[] typed = {"", "", "", ""};

    public SettingsScreen(@Nullable Screen parent) {
        super(Component.literal("Ambient Woods"));
        this.parent = parent;
    }

    /** The world's answer: everything to show (or that there's nothing). */
    public static void update(CompoundTag state) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof SettingsScreen screen) {
            screen.state = state;
            screen.rebuildWidgets();
        } else if (state.getBoolean("open") && !state.getBoolean("denied")) {
            // (asked for with /faceless settings)
            SettingsScreen screen = new SettingsScreen(null);
            screen.state = state;
            mc.setScreen(screen);
        }
    }

    private static void send(String what, String arg) {
        PacketDistributor.sendToServer(new AdminActionPayload("settings", what, arg));
    }

    @Override
    protected void init() {
        if (state == null) send("get", "");
        int cx = width / 2, top = 46;
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose()).bounds(cx - 100, height - 28, 200, 20).build());
        if (state == null || state.getBoolean("denied")) return;
        addRenderableWidget(Button.builder(Component.literal("Settings"), b -> {
            keysPage = false;
            rebuildWidgets();
        }).bounds(cx - 152, 22, 150, 20).build()).active = keysPage;
        addRenderableWidget(Button.builder(Component.literal("Service keys"), b -> {
            keysPage = true;
            rebuildWidgets();
        }).bounds(cx + 2, 22, 150, 20).build()).active = !keysPage;
        if (keysPage) {
            CompoundTag keys = state.getCompound("keys");
            for (int i = 0; i < KEYS.length; i++) {
                final int k = i;
                int y = top + 14 + i * 36;
                EditBox box = new EditBox(font, cx - 150, y, 196, 18, Component.literal(KEYS[i][1]));
                box.setMaxLength(400);
                // (a password: what's typed shows as dots, here and nowhere else)
                box.setFormatter((text, from) -> FormattedCharSequence.forward("\u2022".repeat(text.length()), Style.EMPTY));
                box.setValue(typed[i]);
                box.setResponder(text -> typed[k] = text);
                box.setHint(Component.literal(keys.getBoolean(KEYS[i][0]) ? "set (type to replace)" : "not set").withStyle(s -> s.withColor(0x808080)));
                box.setTooltip(Tooltip.create(Component.literal(KEYS[i][2])));
                boxes[i] = addRenderableWidget(box);
                addRenderableWidget(Button.builder(Component.literal("Save"), b -> {
                    if (typed[k].isBlank()) return;
                    send("key:" + KEYS[k][0], typed[k].trim());
                    typed[k] = "";
                }).bounds(cx + 50, y - 1, 48, 20).build());
                Button clear = addRenderableWidget(Button.builder(Component.literal("Remove"), b -> {
                    typed[k] = "";
                    send("key:" + KEYS[k][0], "");
                }).bounds(cx + 100, y - 1, 52, 20).build());
                clear.active = keys.getBoolean(KEYS[i][0]);
            }
            return;
        }
        ListTag opts = state.getList("opts", Tag.TAG_COMPOUND);
        int pages = Math.max(1, (opts.size() + PER_PAGE - 1) / PER_PAGE);
        page = Math.min(page, pages - 1);
        for (int i = page * PER_PAGE, row = 0; i < opts.size() && row < PER_PAGE; i++, row++) {
            CompoundTag o = opts.getCompound(i);
            String id = o.getString("id");
            int y = top + row * 22;
            if (o.contains("on")) {
                boolean on = o.getBoolean("on");
                addRenderableWidget(Button.builder(Component.literal(on ? "On" : "Off").withStyle(s -> s.withColor(on ? 0x80FF80 : 0xFF8080)),
                        b -> send("set:" + id, String.valueOf(!on))).bounds(cx + 70, y, 82, 20).build());
            } else {
                int v = o.getInt("value"), min = o.getInt("min"), max = o.getInt("max");
                addRenderableWidget(Button.builder(Component.literal("-"), b -> send("set:" + id, String.valueOf(Math.max(min, v - (hasShiftDown() ? 10 : 1)))))
                        .bounds(cx + 70, y, 20, 20).build()).active = v > min;
                addRenderableWidget(Button.builder(Component.literal("+"), b -> send("set:" + id, String.valueOf(Math.min(max, v + (hasShiftDown() ? 10 : 1)))))
                        .bounds(cx + 132, y, 20, 20).build()).active = v < max;
            }
        }
        if (pages > 1) {
            addRenderableWidget(Button.builder(Component.literal("<"), b -> {
                page--;
                rebuildWidgets();
            }).bounds(cx - 152, height - 52, 20, 20).build()).active = page > 0;
            addRenderableWidget(Button.builder(Component.literal(">"), b -> {
                page++;
                rebuildWidgets();
            }).bounds(cx + 132, height - 52, 20, 20).build()).active = page < pages - 1;
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        int cx = width / 2, top = 46;
        g.drawCenteredString(font, title, cx, 8, 0xFFFFFF);
        if (state == null) {
            g.drawCenteredString(font, "...", cx, height / 2 - 12, 0xA0A0A0);
            return;
        }
        if (state.getBoolean("denied")) {
            g.drawCenteredString(font, Component.translatable("faceless.no_settings"), cx, height / 2 - 12, 0xA0A0A0);
            return;
        }
        if (keysPage) {
            CompoundTag keys = state.getCompound("keys");
            for (int i = 0; i < KEYS.length; i++) {
                boolean set = keys.getBoolean(KEYS[i][0]);
                g.drawString(font, KEYS[i][1], cx - 150, top + 2 + i * 36, 0xFFFFFF);
                g.drawString(font, set ? "set" : "not set", cx - 150 + font.width(KEYS[i][1]) + 8, top + 2 + i * 36, set ? 0x80FF80 : 0xA0A0A0);
            }
            g.drawCenteredString(font, "Keys are kept with this world, hidden. They are never shown again.", cx, top + 14 + KEYS.length * 36, 0xA0A0A0);
        } else {
            ListTag opts = state.getList("opts", Tag.TAG_COMPOUND);
            for (int i = page * PER_PAGE, row = 0; i < opts.size() && row < PER_PAGE; i++, row++) {
                CompoundTag o = opts.getCompound(i);
                int y = top + row * 22;
                g.drawString(font, o.getString("label"), cx - 150, y + 6, 0xE0E0E0);
                if (!o.contains("on")) g.drawCenteredString(font, String.valueOf(o.getInt("value")), cx + 111, y + 6, 0xFFFFFF);
            }
            int pages = Math.max(1, (opts.size() + PER_PAGE - 1) / PER_PAGE);
            if (pages > 1) g.drawCenteredString(font, (page + 1) + " / " + pages, cx, height - 46, 0xA0A0A0);
        }
        String status = state.getString("status");
        if (!status.isEmpty()) g.drawCenteredString(font, status, cx, height - 40 - (keysPage ? 0 : 20), 0xFFE080);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }
}
