package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server -> client: the impaling (haunt/Impaling). {@code phase}: START (black, the dragging, the branch, the red, the
 * slow fade back), TRY (the pull-free timing bar: {@code tries} left, the mark {@code zone} wide, 0..1), END (it's over).
 */
public record ImpalePayload(int phase, int tries, float zone) implements CustomPacketPayload {
    public static final int START = 0, TRY = 1, END = 2;
    public static final Type<ImpalePayload> TYPE = new Type<>(Faceless.id("impale"));
    public static final StreamCodec<ByteBuf, ImpalePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ImpalePayload::phase, ByteBufCodecs.VAR_INT, ImpalePayload::tries, ByteBufCodecs.FLOAT, ImpalePayload::zone,
            ImpalePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
