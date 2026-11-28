package com.faceless.client;

import net.minecraft.client.Minecraft;

/**
 * Entry points the shared code calls when a packet arrives. Everything client-only stays behind
 * these simple static methods, so a dedicated server never has to load a screen class.
 */
public final class ClientHooks {
    private ClientHooks() {}

    public static void openPage(int index) {
        Minecraft.getInstance().setScreen(new PageScreen(index));
    }
}
