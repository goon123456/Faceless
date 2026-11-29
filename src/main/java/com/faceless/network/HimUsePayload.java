package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client -> server: one of his abilities, used on whoever they're looking at (-1: no one). Checked server-side. */
public record HimUsePayload(String ability, String arg, int target) implements CustomPacketPayload {
    public static final Type<HimUsePayload> TYPE = new Type<>(Faceless.id("him_use"));
    public static final StreamCodec<ByteBuf, HimUsePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(32), HimUsePayload::ability,
            ByteBufCodecs.stringUtf8(1000), HimUsePayload::arg,
            ByteBufCodecs.VAR_INT, HimUsePayload::target,
            HimUsePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
