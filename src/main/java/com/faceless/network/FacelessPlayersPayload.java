package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server -> client: every player who has become Faceless (they're drawn as him). */
public record FacelessPlayersPayload(List<UUID> players) implements CustomPacketPayload {
    public static final Type<FacelessPlayersPayload> TYPE = new Type<>(Faceless.id("faceless_players"));
    public static final StreamCodec<ByteBuf, FacelessPlayersPayload> CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list(256)), FacelessPlayersPayload::players,
            FacelessPlayersPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
