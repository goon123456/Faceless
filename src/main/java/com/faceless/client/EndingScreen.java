package com.faceless.client;

import com.faceless.haunt.Ending;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.RandomSource;

/** The full-screen card at the end of the story: a title, a few lines, and how to undo it if it's real. */
public class EndingScreen extends Screen {
    private final Ending ending;
    private final String title, body;
    private final RandomSource rand = RandomSource.create();
    private int age;

    public EndingScreen(int ending, String partner) {
        super(Component.literal("The end"));
        this.ending = ending >= 0 && ending < Ending.values().length ? Ending.values()[ending] : Ending.NONE;
        this.title = EndingLore.title(this.ending);
        this.body = EndingLore.text(this.ending, partner);
    }

    @Override
    public void tick() {
        age++;
    }

    @Override
    public boolean isPauseScreen() {
        return true;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return age > 60;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0xFF000000);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        float t = age + partialTick;
        int alpha = (int) Math.min(255, t * 6);
        if (alpha < 8) return;
        int a = alpha << 24;
        StaticEffect.drawNoise(g, 0.05f + rand.nextFloat() * 0.03f);

        int w = Math.min(300, width - 40);
        List<FormattedCharSequence> lines = font.split(Component.literal(body), w);
        int blockH = 30 + lines.size() * (font.lineHeight + 2) + 40;
        int y = Math.max(16, (height - blockH) / 2);

        g.pose().pushPose();
        g.pose().translate(width / 2f, y, 0);
        g.pose().scale(2f, 2f, 1f);
        int jx = rand.nextInt(30) == 0 ? rand.nextInt(3) - 1 : 0;
        g.drawCenteredString(font, title, jx, 0, a | 0x9A1010);
        g.pose().popPose();
        y += 30;

        for (FormattedCharSequence line : lines) {
            g.drawCenteredString(font, line, width / 2, y, a | 0xE8DCC4);
            y += font.lineHeight + 2;
        }
        y += 14;
        if (ending.real) {
            String undo = ending == Ending.PUT_ON_TREE
                    ? "(This ending is real. An op can undo it, or anyone can put a Totem of Undying in your body on his tree.)"
                    : "(This ending is real. An op can undo it.)";
            for (FormattedCharSequence line : font.split(Component.literal(undo), w)) {
                g.drawCenteredString(font, line, width / 2, y, a | 0x6A6058);
                y += font.lineHeight + 2;
            }
        }
        if (age > 80) g.drawCenteredString(font, "(click to continue)", width / 2, height - 24, 0xFF6A6058);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (age > 80) onClose();
        return true;
    }
}
