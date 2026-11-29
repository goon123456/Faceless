package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server -> client: you are (or aren't) him now, and the saved quests for your hotbar. */
public record HimStatePayload(CompoundTag state) implements CustomPacketPayload {
    public static final Type<HimStatePayload> TYPE = new Type<>(Faceless.id("him_state"));
    public static final StreamCodec<ByteBuf, HimStatePayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, HimStatePayload::state, HimStatePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
