package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client -> server: take the mask off (sneak + right-click with an empty hand). */
public record MaskOffPayload() implements CustomPacketPayload {
    public static final Type<MaskOffPayload> TYPE = new Type<>(Faceless.id("mask_off"));
    public static final StreamCodec<ByteBuf, MaskOffPayload> CODEC = StreamCodec.unit(new MaskOffPayload());

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
