package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server -> client: something only you see or hear, for a while (see client/MindClient): {@code kind}, for {@code ticks}. */
public record MindPayload(int kind, int ticks) implements CustomPacketPayload {
    /** The lights dip and stutter (he's close). */
    public static final int FLICKER = 0;
    /** Him, at the edge of what you can see; gone when you look. */
    public static final int FAKE_HIM = 1;
    /** The names over other people's heads are wrong. */
    public static final int NAMES = 2;
    /** Your footsteps, a moment late, behind you. */
    public static final int STEPS = 3;
    /** What you're carrying is called something else. */
    public static final int ITEMS = 4;
    /** Not a trick: how far the haunting has got with you, 0..100 ({@code ticks} is the number). Your side sets the mood by it (see client/Ambience). */
    public static final int LEVEL = 5;
    /** He's there in a puddle's reflection, across the water from you: and nowhere else. */
    public static final int REFLECTION = 6;
    /** Footsteps come splashing across the water toward you, with nothing making them. */
    public static final int WATER_STEPS = 7;

    public static final Type<MindPayload> TYPE = new Type<>(Faceless.id("mind"));
    public static final StreamCodec<ByteBuf, MindPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, MindPayload::kind, ByteBufCodecs.VAR_INT, MindPayload::ticks, MindPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
