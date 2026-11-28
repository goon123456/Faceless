package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server -> client, in the Dead Forest: how loud you are right now (0-100), whether that's quiet (0),
 * talking (1) or shouting (2), and where on the meter talking and shouting start.
 */
public record VoiceNoisePayload(int level, int state, int talkMark, int shoutMark) implements CustomPacketPayload {
    public static final Type<VoiceNoisePayload> TYPE = new Type<>(Faceless.id("voice_noise"));
    public static final StreamCodec<ByteBuf, VoiceNoisePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, VoiceNoisePayload::level,
            ByteBufCodecs.VAR_INT, VoiceNoisePayload::state,
            ByteBufCodecs.VAR_INT, VoiceNoisePayload::talkMark,
            ByteBufCodecs.VAR_INT, VoiceNoisePayload::shoutMark,
            VoiceNoisePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
