package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server -> client: that door (its lower half) is bolted against you, or no door is (so it doesn't swing open on your screen first). */
public record BoltPayload(BlockPos door, boolean bolted) implements CustomPacketPayload {
    public static final Type<BoltPayload> TYPE = new Type<>(Faceless.id("bolt"));
    public static final StreamCodec<ByteBuf, BoltPayload> CODEC =
            StreamCodec.composite(BlockPos.STREAM_CODEC, BoltPayload::door, ByteBufCodecs.BOOL, BoltPayload::bolted, BoltPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
