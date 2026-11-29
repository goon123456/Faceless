package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client -> server: a button on the admin panel (checked server-side: operators only). */
public record AdminActionPayload(String action, String target, String arg) implements CustomPacketPayload {
    public static final Type<AdminActionPayload> TYPE = new Type<>(Faceless.id("admin_action"));
    public static final StreamCodec<ByteBuf, AdminActionPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(64), AdminActionPayload::action,
            ByteBufCodecs.stringUtf8(64), AdminActionPayload::target,
            ByteBufCodecs.stringUtf8(2000), AdminActionPayload::arg,
            AdminActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
