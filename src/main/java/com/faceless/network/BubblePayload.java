package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server -> client: someone has said something; it hangs over their head for a while. (Starting with *: they did something.) */
public record BubblePayload(int entity, String text, int ticks) implements CustomPacketPayload {
    public static final Type<BubblePayload> TYPE = new Type<>(Faceless.id("bubble"));
    public static final StreamCodec<ByteBuf, BubblePayload> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, BubblePayload::entity,
            ByteBufCodecs.stringUtf8(512), BubblePayload::text, ByteBufCodecs.VAR_INT, BubblePayload::ticks, BubblePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
