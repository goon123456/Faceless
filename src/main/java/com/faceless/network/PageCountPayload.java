package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server -> client: how many pages you hold, and whether the hunt for them has begun. */
public record PageCountPayload(int count, boolean started) implements CustomPacketPayload {
    public static final Type<PageCountPayload> TYPE = new Type<>(Faceless.id("page_count"));
    public static final StreamCodec<ByteBuf, PageCountPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, PageCountPayload::count,
            ByteBufCodecs.BOOL, PageCountPayload::started,
            PageCountPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
