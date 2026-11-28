package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client -> server: a Faceless player pressed the step key (teleport a little way, if nobody is watching). */
public record StepPayload() implements CustomPacketPayload {
    public static final Type<StepPayload> TYPE = new Type<>(Faceless.id("step"));
    public static final StreamCodec<ByteBuf, StepPayload> CODEC = StreamCodec.unit(new StepPayload());

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
