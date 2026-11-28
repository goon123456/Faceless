package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server -> client: you just took page number {@code index} (0-7). Show it.
 * {@code love}: he's fond of you, so it's a love letter instead of a warning.
 */
public record OpenPagePayload(int index, boolean love) implements CustomPacketPayload {
    public static final Type<OpenPagePayload> TYPE = new Type<>(Faceless.id("open_page"));
    public static final StreamCodec<ByteBuf, OpenPagePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, OpenPagePayload::index,
            ByteBufCodecs.BOOL, OpenPagePayload::love,
            OpenPagePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
