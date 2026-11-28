package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server -> client: slam his face onto the victim's screen. */
public record JumpscarePayload(int strength) implements CustomPacketPayload {
    public static final Type<JumpscarePayload> TYPE = new Type<>(Faceless.id("jumpscare"));
    public static final StreamCodec<ByteBuf, JumpscarePayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, JumpscarePayload::strength, JumpscarePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
