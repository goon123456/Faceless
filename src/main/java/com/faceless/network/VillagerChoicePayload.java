package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client -> server: the button picked while talking to a villager ("bye" for walking away). */
public record VillagerChoicePayload(int villager, String key) implements CustomPacketPayload {
    public static final Type<VillagerChoicePayload> TYPE = new Type<>(Faceless.id("villager_choice"));
    public static final StreamCodec<ByteBuf, VillagerChoicePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, VillagerChoicePayload::villager,
            ByteBufCodecs.stringUtf8(256), VillagerChoicePayload::key,
            VillagerChoicePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
