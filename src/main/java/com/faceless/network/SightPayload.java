package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server -> client: whether you can really see in the dark (night vision, conduit power) just now. The world says, not your game. */
public record SightPayload(boolean sees) implements CustomPacketPayload {
    public static final Type<SightPayload> TYPE = new Type<>(Faceless.id("sight"));
    public static final StreamCodec<ByteBuf, SightPayload> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, SightPayload::sees, SightPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
