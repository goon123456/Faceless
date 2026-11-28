package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server -> client: you took a page he wrote just for you. Show {@code text} on it. */
public record NotePayload(String text) implements CustomPacketPayload {
    public static final Type<NotePayload> TYPE = new Type<>(Faceless.id("note"));
    public static final StreamCodec<ByteBuf, NotePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(1024), NotePayload::text,
            NotePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
