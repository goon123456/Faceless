package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client -> server: what this game has that could be used to see in the dark (see client/Darkness: gamma, a mod, shaders). */
public record TamperPayload(int flags) implements CustomPacketPayload {
    public static final Type<TamperPayload> TYPE = new Type<>(Faceless.id("tamper"));
    public static final StreamCodec<ByteBuf, TamperPayload> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, TamperPayload::flags, TamperPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
