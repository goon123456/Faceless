package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server -> client: the screen goes completely black for {@code ticks}, then fades back. */
public record BlackoutPayload(int ticks) implements CustomPacketPayload {
    public static final Type<BlackoutPayload> TYPE = new Type<>(Faceless.id("blackout"));
    public static final StreamCodec<ByteBuf, BlackoutPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, BlackoutPayload::ticks, BlackoutPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
