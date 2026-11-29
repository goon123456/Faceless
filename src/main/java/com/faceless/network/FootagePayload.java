package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server -> client: a dead man's tape, played (see client/FootageReplay): the run that ends at {@code tree}, the same run for {@code seed}. */
public record FootagePayload(long tree, long seed) implements CustomPacketPayload {
    public static final Type<FootagePayload> TYPE = new Type<>(Faceless.id("footage"));
    public static final StreamCodec<ByteBuf, FootagePayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_LONG, FootagePayload::tree, ByteBufCodecs.VAR_LONG, FootagePayload::seed, FootagePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
