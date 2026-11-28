package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server -> client: perform a client-side scare (see ScareKind). */
public record ScarePayload(int kind) implements CustomPacketPayload {
    public static final Type<ScarePayload> TYPE = new Type<>(Faceless.id("scare"));
    public static final StreamCodec<ByteBuf, ScarePayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, ScarePayload::kind, ScarePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
