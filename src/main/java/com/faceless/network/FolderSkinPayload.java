package com.faceless.network;

import com.faceless.Faceless;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server -> client, on joining: one skin from the server's skins folder (a small PNG). */
public record FolderSkinPayload(String name, byte[] png) implements CustomPacketPayload {
    public static final Type<FolderSkinPayload> TYPE = new Type<>(Faceless.id("folder_skin"));
    public static final StreamCodec<ByteBuf, FolderSkinPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(64), FolderSkinPayload::name,
            ByteBufCodecs.byteArray(64 * 1024), FolderSkinPayload::png,
            FolderSkinPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
