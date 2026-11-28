package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server -> client: Dead Forest progress for the HUD (pages, flashlight battery, door open). */
public record ForestHudPayload(boolean active, int pages, int battery, boolean exitOpen) implements CustomPacketPayload {
    public static final Type<ForestHudPayload> TYPE = new Type<>(Faceless.id("forest_hud"));
    public static final StreamCodec<ByteBuf, ForestHudPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, ForestHudPayload::active,
            ByteBufCodecs.VAR_INT, ForestHudPayload::pages,
            ByteBufCodecs.VAR_INT, ForestHudPayload::battery,
            ByteBufCodecs.BOOL, ForestHudPayload::exitOpen,
            ForestHudPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
