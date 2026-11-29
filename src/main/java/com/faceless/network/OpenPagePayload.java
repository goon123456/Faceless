package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server -> client: you just took page number {@code index} (0-7). Show it.
 */
public record OpenPagePayload(int index) implements CustomPacketPayload {
    public static final Type<OpenPagePayload> TYPE = new Type<>(Faceless.id("open_page"));
    public static final StreamCodec<ByteBuf, OpenPagePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, OpenPagePayload::index,
            OpenPagePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
