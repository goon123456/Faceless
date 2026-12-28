package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server -> client: the sickness, felt. {@code what} 0: a cough (the view jolts); 1: static, for {@code ticks}; 2: shaking hands, for {@code ticks}; 3: how hot their fever is now, {@code ticks} being 0 (none) to 100. */
public record SickPayload(int what, int ticks) implements CustomPacketPayload {
    public static final Type<SickPayload> TYPE = new Type<>(Faceless.id("sick"));
    public static final StreamCodec<ByteBuf, SickPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, SickPayload::what, ByteBufCodecs.VAR_INT, SickPayload::ticks, SickPayload::new);

    public static final int COUGH = 0, STATIC = 1, TREMOR = 2, FEVER = 3;

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
