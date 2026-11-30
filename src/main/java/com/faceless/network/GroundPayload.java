package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** How wet the ground of your dimension is (see world/Puddles): your side works out the film of wet on it from that. */
public record GroundPayload(float wetness) implements CustomPacketPayload {
    public static final Type<GroundPayload> TYPE = new Type<>(Faceless.id("ground"));
    public static final StreamCodec<ByteBuf, GroundPayload> CODEC = StreamCodec.composite(ByteBufCodecs.FLOAT, GroundPayload::wetness, GroundPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
