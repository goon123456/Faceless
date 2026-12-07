package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server -> client: how frightened this villager is (see village/Nerves), and of what ({@code target}, or -1). */
public record VillagerMoodPayload(int villager, int mood, int target) implements CustomPacketPayload {
    public static final Type<VillagerMoodPayload> TYPE = new Type<>(Faceless.id("villager_mood"));
    public static final StreamCodec<ByteBuf, VillagerMoodPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, VillagerMoodPayload::villager,
            ByteBufCodecs.VAR_INT, VillagerMoodPayload::mood,
            ByteBufCodecs.INT, VillagerMoodPayload::target,
            VillagerMoodPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
