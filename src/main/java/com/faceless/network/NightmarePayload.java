package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server -> client: a nightmare lasts this many ticks (0 = you wake up). */
public record NightmarePayload(int ticks) implements CustomPacketPayload {
    public static final Type<NightmarePayload> TYPE = new Type<>(Faceless.id("nightmare"));
    public static final StreamCodec<ByteBuf, NightmarePayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, NightmarePayload::ticks, NightmarePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
