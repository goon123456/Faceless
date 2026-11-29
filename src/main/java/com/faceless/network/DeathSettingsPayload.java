package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server -> client, on joining: whether this world has bodies and blood (so the client hides the old red flash and fall). */
public record DeathSettingsPayload(boolean corpses, boolean blood, boolean darkness) implements CustomPacketPayload {
    public static final Type<DeathSettingsPayload> TYPE = new Type<>(Faceless.id("death_settings"));
    public static final StreamCodec<ByteBuf, DeathSettingsPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, DeathSettingsPayload::corpses,
            ByteBufCodecs.BOOL, DeathSettingsPayload::blood,
            ByteBufCodecs.BOOL, DeathSettingsPayload::darkness,
            DeathSettingsPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
