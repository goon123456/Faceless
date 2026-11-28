package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client -> server: the answer the player picked (index into the options), or -1 for walking away. */
public record DialogueChoicePayload(int choice) implements CustomPacketPayload {
    public static final Type<DialogueChoicePayload> TYPE = new Type<>(Faceless.id("dialogue_choice"));
    public static final StreamCodec<ByteBuf, DialogueChoicePayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, DialogueChoicePayload::choice, DialogueChoicePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
