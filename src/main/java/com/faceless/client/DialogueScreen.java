package com.faceless.client;

import com.faceless.network.DialogueChoicePayload;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * He's close enough to speak. His words type out through the static; you answer with one of three
 * choices. With no choices it's just his reply: click anywhere to let him go.
 */
public class DialogueScreen extends Screen {
    private static final int TEXT = 0xFFE8DCC4;
    private final String line;
    private final List<String> options;
    private final RandomSource rand = RandomSource.create();
    private int age;
    private boolean answered;

    public DialogueScreen(String line, List<String> options) {
        super(Component.literal("..."));
        this.line = line;
        this.options = options;
    }

    @Override
    protected void init() {
        int w = Math.min(320, width - 40);
        int y = height / 2 + 30;
        for (int i = 0; i < options.size(); i++) {
            final int choice = i;
            addRenderableWidget(Button.builder(Component.literal(options.get(i)), b -> choose(choice))
                    .bounds((width - w) / 2, y + i * 24, w, 20).build());
        }
    }

    private void choose(int choice) {
        if (answered) return;
        answered = true;
        PacketDistributor.sendToServer(new DialogueChoicePayload(choice));
        onClose();
    }

    @Override
    public void tick() {
        age++;
    }

    /** Escape counts as looking away from him. */
    @Override
    public void onClose() {
        if (!options.isEmpty() && !answered) {
            answered = true;
            PacketDistributor.sendToServer(new DialogueChoicePayload(-1));
        }
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return true; // time stops while he speaks (in singleplayer)
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0xE0000000);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        StaticEffect.drawNoise(g, 0.08f + rand.nextFloat() * 0.06f);

        // His words appear a few letters at a time.
        int shown = Math.min(line.length(), (int) ((age + partialTick) * 1.6f));
        String visible = line.substring(0, shown);
        int w = Math.min(320, width - 40);
        int y = height / 2 - 50;
        for (String paragraph : visible.split("\n", -1)) {
            for (FormattedCharSequence seq : font.split(Component.literal(paragraph), w)) {
                int jx = rand.nextInt(40) == 0 ? rand.nextInt(3) - 1 : 0;
                g.drawCenteredString(font, seq, width / 2 + jx, y, TEXT);
                y += font.lineHeight + 2;
            }
        }
        if (options.isEmpty() && shown >= line.length()) {
            g.drawCenteredString(font, Component.literal("(click to let him go)"), width / 2, height / 2 + 40, 0xFF6A6058);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (options.isEmpty()) {
            onClose();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
