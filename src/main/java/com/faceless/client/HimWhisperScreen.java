package com.faceless.client;

import com.faceless.network.HimUsePayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** Playing as him: what you whisper to the one you were looking at (Enter sends it, Esc doesn't). */
public final class HimWhisperScreen extends Screen {
    private final int target;
    private final String name;
    private EditBox box;

    HimWhisperScreen(Player target) {
        super(Component.literal("Whisper"));
        this.target = target.getId();
        this.name = target.getName().getString();
    }

    @Override
    protected void init() {
        box = new EditBox(font, width / 2 - 130, height / 2 - 10, 260, 20, Component.literal("What he says"));
        box.setMaxLength(500);
        box.setHint(Component.literal("what he whispers...").withStyle(s -> s.withColor(0x707078)));
        addRenderableWidget(box);
        setInitialFocus(box);
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            if (!box.getValue().isBlank()) PacketDistributor.sendToServer(new HimUsePayload("whisper", box.getValue(), target));
            onClose();
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, "Whisper to " + name, width / 2, height / 2 - 26, 0xFFC81E1E);
        g.drawCenteredString(font, "Enter to send, Esc to cancel", width / 2, height / 2 + 16, 0xFF8C8C96);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
