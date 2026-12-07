package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client -> server: I've a page up in front of my face (or I've put it down), so the others can see me reading it. */
public record ReadingPayload(boolean reading) implements CustomPacketPayload {
    public static final Type<ReadingPayload> TYPE = new Type<>(Faceless.id("reading"));
    public static final StreamCodec<ByteBuf, ReadingPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.BOOL, ReadingPayload::reading, ReadingPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
