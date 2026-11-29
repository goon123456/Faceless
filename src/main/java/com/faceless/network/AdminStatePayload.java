package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server -> client: open (or refresh) the admin panel with everyone's state. */
public record AdminStatePayload(CompoundTag state) implements CustomPacketPayload {
    public static final Type<AdminStatePayload> TYPE = new Type<>(Faceless.id("admin_state"));
    public static final StreamCodec<ByteBuf, AdminStatePayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, AdminStatePayload::state, AdminStatePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
