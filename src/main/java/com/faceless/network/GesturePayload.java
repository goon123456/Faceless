package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server -> everyone near: something this player is doing that the others should see them do (see haunt/PlayerGestures):
 * a cough, the walkie-talkie lifted to their mouth, a page held up to read. {@code ticks} is how long (0: as long as
 * that one takes; for reading, 0 means they've stopped).
 */
public record GesturePayload(int player, int kind, int ticks) implements CustomPacketPayload {
    public static final Type<GesturePayload> TYPE = new Type<>(Faceless.id("gesture"));
    public static final StreamCodec<ByteBuf, GesturePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, GesturePayload::player,
            ByteBufCodecs.VAR_INT, GesturePayload::kind,
            ByteBufCodecs.VAR_INT, GesturePayload::ticks,
            GesturePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
