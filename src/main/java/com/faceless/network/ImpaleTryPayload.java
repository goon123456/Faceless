package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client -> server: they tried to pull themselves off the branch; {@code free} if they timed it right. */
public record ImpaleTryPayload(boolean free) implements CustomPacketPayload {
    public static final Type<ImpaleTryPayload> TYPE = new Type<>(Faceless.id("impale_try"));
    public static final StreamCodec<ByteBuf, ImpaleTryPayload> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, ImpaleTryPayload::free, ImpaleTryPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
