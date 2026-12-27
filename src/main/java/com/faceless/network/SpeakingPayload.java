package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client -> server: you've opened your mouth (the chat box is up), or shut it. One that's come to kill you may wait to hear what it is. */
public record SpeakingPayload(boolean speaking) implements CustomPacketPayload {
    public static final Type<SpeakingPayload> TYPE = new Type<>(Faceless.id("speaking"));
    public static final StreamCodec<ByteBuf, SpeakingPayload> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, SpeakingPayload::speaking, SpeakingPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
