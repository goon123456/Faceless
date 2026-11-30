package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Where rain water is lying under grass and flowers near you, and how deep at each (1 a puddle, 2 a pool). The plants themselves are untouched; your side draws the water. */
public record WetPayload(List<BlockPos> spots, byte[] depths) implements CustomPacketPayload {
    public static final Type<WetPayload> TYPE = new Type<>(Faceless.id("wet"));
    public static final StreamCodec<ByteBuf, WetPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list()), WetPayload::spots, ByteBufCodecs.BYTE_ARRAY, WetPayload::depths, WetPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
