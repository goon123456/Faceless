package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server -> client: show the full-screen card for ending {@code ending} (an Ending ordinal). */
public record EndingPayload(int ending, String partner) implements CustomPacketPayload {
    public static final Type<EndingPayload> TYPE = new Type<>(Faceless.id("ending"));
    public static final StreamCodec<ByteBuf, EndingPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, EndingPayload::ending,
            ByteBufCodecs.stringUtf8(64), EndingPayload::partner,
            EndingPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
