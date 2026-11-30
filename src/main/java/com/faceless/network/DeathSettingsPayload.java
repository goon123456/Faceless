package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server -> client, on joining and when a setting changes: whether this world has bodies and blood (so the client hides the old red flash and fall), true darkness, and rain drawn as real drops. */
public record DeathSettingsPayload(boolean corpses, boolean blood, boolean darkness, boolean rain, boolean thunder) implements CustomPacketPayload {
    public static final Type<DeathSettingsPayload> TYPE = new Type<>(Faceless.id("death_settings"));
    public static final StreamCodec<ByteBuf, DeathSettingsPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, DeathSettingsPayload::corpses,
            ByteBufCodecs.BOOL, DeathSettingsPayload::blood,
            ByteBufCodecs.BOOL, DeathSettingsPayload::darkness,
            ByteBufCodecs.BOOL, DeathSettingsPayload::rain,
            ByteBufCodecs.BOOL, DeathSettingsPayload::thunder,
            DeathSettingsPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
