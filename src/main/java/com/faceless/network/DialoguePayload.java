package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server -> client: he says {@code line}; you may answer with one of {@code options} (none = just his words). */
public record DialoguePayload(String line, List<String> options) implements CustomPacketPayload {
    public static final Type<DialoguePayload> TYPE = new Type<>(Faceless.id("dialogue"));
    public static final StreamCodec<ByteBuf, DialoguePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, DialoguePayload::line,
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list(4)), DialoguePayload::options,
            DialoguePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
