package com.faceless.network;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/**
 * Sends the mod's messages to players, skipping anyone whose game can't receive them
 * (a test player, or a connection still logging in), instead of crashing.
 */
public final class Net {
    private Net() {}

    public static void send(ServerPlayer player, CustomPacketPayload payload) {
        if (player.connection != null && player.connection.hasChannel(payload)) player.connection.send(payload);
    }

    public static void sendToAll(net.minecraft.server.MinecraftServer server, CustomPacketPayload payload) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) send(p, payload);
    }
}
