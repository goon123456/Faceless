package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server -> client: a tape of you asleep, played (see client/FootageReplay): your bed, which tape it is (0-3, nearer each time). */
public record SleepTapePayload(long bed, long seed, int which) implements CustomPacketPayload {
    public static final Type<SleepTapePayload> TYPE = new Type<>(Faceless.id("sleep_tape"));
    public static final StreamCodec<ByteBuf, SleepTapePayload> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, SleepTapePayload::bed,
            ByteBufCodecs.VAR_LONG, SleepTapePayload::seed, ByteBufCodecs.VAR_INT, SleepTapePayload::which, SleepTapePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
