package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server -> everyone near: player {@code entity} is (or no longer is) run through on one of his branches (see client/ImpalePose). */
public record ImpaledPayload(int entity, boolean on, int way, int left) implements CustomPacketPayload {
    public static final Type<ImpaledPayload> TYPE = new Type<>(Faceless.id("impaled"));
    public static final StreamCodec<ByteBuf, ImpaledPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, ImpaledPayload::entity, ByteBufCodecs.BOOL, ImpaledPayload::on,
                    ByteBufCodecs.VAR_INT, ImpaledPayload::way, ByteBufCodecs.VAR_INT, ImpaledPayload::left, ImpaledPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
