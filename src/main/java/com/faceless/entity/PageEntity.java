package com.faceless.entity;

import com.faceless.haunt.DeadForest;
import com.faceless.haunt.PageManager;
import com.faceless.network.NotePayload;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * A page pinned to a tree. Only the player it was left for can see or take it.
 * Never saved to disk: the page's real location lives in that player's HauntData,
 * and the entity is recreated whenever they come near.
 */
public class PageEntity extends Entity {
    private static final EntityDataAccessor<Integer> FACE = SynchedEntityData.defineId(PageEntity.class, EntityDataSerializers.INT);

    @Nullable private UUID ownerId;
    /** Which Dead Forest page this is (0-7), or -1 for an overworld page. Server side only. */
    private int forestIndex = -1;

    public void setForestIndex(int index) {
        this.forestIndex = index;
    }

    public int getForestIndex() {
        return forestIndex;
    }

    /** A reply he wrote just for you, or null for a story page. Server side only. */
    @Nullable private String note;

    public void setNote(@Nullable String note) {
        this.note = note;
    }

    @Nullable
    public String getNote() {
        return note;
    }

    public PageEntity(EntityType<? extends PageEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    public void init(ServerPlayer owner, Direction face) {
        this.ownerId = owner.getUUID();
        this.entityData.set(FACE, face.get3DDataValue());
    }

    public Direction getFace() {
        return Direction.from3DDataValue(entityData.get(FACE));
    }

    public boolean isOwner(Player player) {
        return ownerId != null && ownerId.equals(player.getUUID());
    }

    @Nullable
    public UUID ownerId() {
        return ownerId;
    }

    /** A story page: everyone sees it and anyone can take it. (His notes, and the woods' pages, are only for one.) */
    private boolean shared() {
        return note == null && forestIndex < 0;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(FACE, Direction.SOUTH.get3DDataValue());
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide || ownerId == null) return;
        if (shared()) {
            // stays while anyone is around to see it (PageManager puts it back when someone comes near)
            if (tickCount % 20 == 0 && level().getNearestPlayer(this, 128) == null) discard();
            return;
        }
        ServerPlayer owner = ((ServerLevel) level()).getServer().getPlayerList().getPlayer(ownerId);
        if (owner == null || owner.level() != level() || owner.distanceToSqr(this) > 128 * 128) discard();
    }

    @Override
    public boolean broadcastToPlayer(ServerPlayer player) {
        return shared() || isOwner(player);
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (player instanceof ServerPlayer sp && (shared() || isOwner(sp))) take(sp);
        return InteractionResult.CONSUME;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (!level().isClientSide && source.getEntity() instanceof ServerPlayer sp && (shared() || isOwner(sp))) {
            take(sp);
        }
        return false;
    }

    private void take(ServerPlayer player) {
        if (isRemoved()) return;
        if (note != null) {
            discard();
            com.faceless.network.Net.send(player, new NotePayload(note));
            return;
        }
        if (forestIndex >= 0) DeadForest.collectPage(player, this);
        else PageManager.collect(player, this);
    }

    /**
     * To every player, as far as other mods can tell, this isn't there: minimap radars (Xaero's,
     * FTB Chunks...) and look-at tooltips skip anything "invisible to" the player. Its real
     * invisible flag stays off, so it is still drawn exactly as before.
     */
    @Override
    public boolean isInvisibleTo(net.minecraft.world.entity.player.Player player) {
        return true;
    }

    @Override public boolean isPickable() { return true; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean shouldBeSaved() { return false; }
    @Override protected void readAdditionalSaveData(CompoundTag tag) {}
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}
}
