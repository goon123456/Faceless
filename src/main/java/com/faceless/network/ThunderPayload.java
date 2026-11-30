package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Lightning has struck at this place, far off (see world/Storms): your side lights the sky that way and brings the thunder in when it would reach you. {@code seed}: so everyone's flicker is the same. */
public record ThunderPayload(double x, double z, int seed) implements CustomPacketPayload {
    public static final Type<ThunderPayload> TYPE = new Type<>(Faceless.id("thunder"));
    public static final StreamCodec<ByteBuf, ThunderPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, ThunderPayload::x, ByteBufCodecs.DOUBLE, ThunderPayload::z, ByteBufCodecs.VAR_INT, ThunderPayload::seed, ThunderPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
