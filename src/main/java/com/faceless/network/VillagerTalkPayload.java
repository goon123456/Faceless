package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server -> client: a villager says {@code line}. {@code who} is their name ("Elsie the Farmer");
 * {@code options} are "key|label" pairs for the buttons (none: the conversation is over).
 */
public record VillagerTalkPayload(int villager, String who, String line, List<String> options) implements CustomPacketPayload {
    public static final Type<VillagerTalkPayload> TYPE = new Type<>(Faceless.id("villager_talk"));
    public static final StreamCodec<ByteBuf, VillagerTalkPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, VillagerTalkPayload::villager,
            ByteBufCodecs.stringUtf8(64), VillagerTalkPayload::who,
            ByteBufCodecs.stringUtf8(600), VillagerTalkPayload::line,
            ByteBufCodecs.stringUtf8(96).apply(ByteBufCodecs.list(8)), VillagerTalkPayload::options,
            VillagerTalkPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
