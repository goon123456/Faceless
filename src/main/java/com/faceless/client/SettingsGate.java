package com.faceless.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.ModContainer;

/**
 * What the Mods list's "Config" button opens. Inside a world it's the settings screen (see {@link SettingsScreen}),
 * which shows the settings to whoever runs that world (its owner in single player, an operator on a server) and
 * tells anyone else the mod has none. With no world open there's nothing to set: the settings, and the service keys,
 * belong to a world.
 */
public final class SettingsGate {
    private SettingsGate() {}

    public static Screen open(ModContainer container, Screen parent) {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.getConnection() != null ? new SettingsScreen(parent) : new NoSettings(parent);
    }

    /** "This mod has no settings." Nothing to see here. */
    static final class NoSettings extends Screen {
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
