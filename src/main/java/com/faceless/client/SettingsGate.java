package com.faceless.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;

/**
 * Hides the settings from curious players. The real settings screen only opens inside your own
 * singleplayer world; anywhere else (on a server, or from the title screen) it just says the mod
 * has no settings. A server owner edits config/ambientwoods-common.toml instead (see the README).
 */
public final class SettingsGate {
    private SettingsGate() {}

    public static Screen open(ModContainer container, Screen parent) {
        Minecraft mc = Minecraft.getInstance();
        boolean ownWorld = mc.hasSingleplayerServer() && mc.getSingleplayerServer() != null
                && !mc.getSingleplayerServer().isPublished() && mc.player != null;
        return ownWorld ? new ConfigurationScreen(container, parent) : new NoSettings(parent);
    }

    /** "This mod has no settings." Nothing to see here. */
    private static final class NoSettings extends Screen {
        private final Screen parent;

        NoSettings(Screen parent) {
            super(Component.literal("Ambient Woods"));
            this.parent = parent;
        }

        @Override
        protected void init() {
            addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                    .bounds(width / 2 - 100, height / 2 + 20, 200, 20).build());
        }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            super.render(g, mouseX, mouseY, partialTick);
            g.drawCenteredString(font, title, width / 2, height / 2 - 30, 0xFFFFFF);
            g.drawCenteredString(font, Component.translatable("faceless.no_settings"), width / 2, height / 2 - 12, 0xA0A0A0);
        }

        @Override
        public void onClose() {
            Minecraft.getInstance().setScreen(parent);
        }
    }
}
