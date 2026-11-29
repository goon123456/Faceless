package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server -> client: a backstab starts (or ends) between these two entities. */
public record BackstabPayload(int attacker, int victim, boolean start) implements CustomPacketPayload {
    public static final Type<BackstabPayload> TYPE = new Type<>(Faceless.id("backstab"));
    public static final StreamCodec<ByteBuf, BackstabPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, BackstabPayload::attacker,
            ByteBufCodecs.VAR_INT, BackstabPayload::victim,
            ByteBufCodecs.BOOL, BackstabPayload::start,
            BackstabPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
