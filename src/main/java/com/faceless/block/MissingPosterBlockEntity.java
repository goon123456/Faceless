package com.faceless.block;

import com.faceless.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Remembers whose name is on the poster, and tells the clients so they can draw it. */
public class MissingPosterBlockEntity extends BlockEntity {
    private String name = "";
    /** Whose face is in the photo: their full profile (with skin), saved when the poster went up. */
    @javax.annotation.Nullable private net.minecraft.world.item.component.ResolvableProfile profile;

    public MissingPosterBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.MISSING_POSTER_ENTITY.get(), pos, state);
    }

    public String getName() {
        return name;
    }

    @javax.annotation.Nullable
    public net.minecraft.world.item.component.ResolvableProfile getProfile() {
        return profile;
    }

    /** The missing player: their name for the bottom, their face for the photo. */
    public void setMissing(com.mojang.authlib.GameProfile who) {
        this.profile = new net.minecraft.world.item.component.ResolvableProfile(who);
        setName(who.getName());
    }

    public void setName(String name) {
        this.name = name == null ? "" : name;
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putString("name", name);
        if (profile != null) {
            net.minecraft.world.item.component.ResolvableProfile.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, profile)
                    .resultOrPartial(e -> {}).ifPresent(t -> tag.put("profile", t));
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        name = tag.getString("name");
        profile = tag.contains("profile")
                ? net.minecraft.world.item.component.ResolvableProfile.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, tag.get("profile"))
                        .resultOrPartial(e -> {}).orElse(null)
                : null;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
