package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server -> client: him, in their face (see client/Jumpscares). {@code strength}: how hard (1..5, the low four bits);
 * above that, which kind (0: whichever suits where they are); and perhaps {@link #NOW}.
 */
public record JumpscarePayload(int strength) implements CustomPacketPayload {
    /** Added to the strength: no build-up, he's there within a few ticks (something else is timed to this, or he's standing right there). */
    public static final int NOW = 0x1000;

    /** One that can't wait. */
    public static JumpscarePayload now(int strength) {
        return new JumpscarePayload(strength | NOW);
    }

    public static final Type<JumpscarePayload> TYPE = new Type<>(Faceless.id("jumpscare"));
    public static final StreamCodec<ByteBuf, JumpscarePayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, JumpscarePayload::strength, JumpscarePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
