package com.faceless.entity;

import com.faceless.registry.ModEntities;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * A body. Whatever died (a cow, a villager, a player) lies where it fell, holding what it had; you
 * search it to take its things. It rots: darker after a day, gone after three (its things spill out).
 * Bodies can also hang from a tree, from a meat hook, or be impaled on a branch, and his proxies can
 * carry them (see death/Corpses).
 *
 * {@link #looks()} describes it for the client: "kind" (an entity type id, or "faceless:person"),
 * "data" (a mob's appearance), "skin" and "profile" (a person's skin), "slim", "masked", "name".
 */
public class CorpseEntity extends Entity {
    /** How the body lies. */
    public enum Lie { BACK, FACE, SIDE, HANGING, HOOKED, IMPALED;
        public boolean anchored() {
            return this == HANGING || this == HOOKED || this == IMPALED;
        }
        public static Lie of(int i) {
            return values()[Math.floorMod(i, values().length)];
        }
    }

    /** How fresh: a day to start rotting, three to be gone. */
    public static final int ROTS = 24000, GONE = 72000;
    public static final byte FRESH = 0, ROTTING = 1;

    private static final EntityDataAccessor<CompoundTag> LOOKS = SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<Byte> LIE = SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> STAGE = SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Boolean> DRAINED = SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.BOOLEAN);
    /** The game time it died (so a body that falls is only seen falling once). */
    private static final EntityDataAccessor<Long> DIED = SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.LONG);

    public final Inside items = new Inside(this);
    private int age;
    private boolean preserved;
    /** How much blood is left in them: a cauldron's worth, three levels. */
    private int blood = 3;
    @Nullable private BlockPos anchor;

    public CorpseEntity(EntityType<? extends CorpseEntity> type, Level level) {
        super(type, level);
    }

    public static CorpseEntity create(Level level) {
        return new CorpseEntity(ModEntities.CORPSE.get(), level);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(LOOKS, new CompoundTag());
        builder.define(LIE, (byte) Lie.BACK.ordinal());
        builder.define(STAGE, FRESH);
        builder.define(DRAINED, false);
        builder.define(DIED, 0L);
    }

    // ================================================================ what it is

    public CompoundTag looks() {
        return entityData.get(LOOKS);
    }

    public void setLooks(CompoundTag looks) {
        entityData.set(LOOKS, looks.copy());
    }

    public Lie lie() {
        return Lie.of(entityData.get(LIE));
    }

    public void setLie(Lie lie) {
        entityData.set(LIE, (byte) lie.ordinal());
        refreshDimensions();
    }

    public byte stage() {
        return entityData.get(STAGE);
    }

    public boolean drained() {
        return entityData.get(DRAINED);
    }

    public long died() {
        return entityData.get(DIED);
    }

    public void setDied(long gameTime) {
        entityData.set(DIED, gameTime);
    }

    public boolean person() {
        return "faceless:person".equals(looks().getString("kind"));
    }

    /** A person's skin, or a mob's kind ("minecraft:villager"). */
    public String kind() {
        return looks().getString("kind");
    }

    /** "Steve", "Elsie the Farmer", "Cow". */
    public Component name() {
        String n = looks().getString("name");
        if (!n.isEmpty()) return Component.literal(n);
        EntityType<?> type = EntityType.byString(kind()).orElse(null);
        return type == null ? Component.literal("Someone") : type.getDescription();
    }

    public void setPreserved(boolean preserved) {
        this.preserved = preserved;
    }

    public boolean preserved() {
        return preserved;
    }

    public int age() {
        return age;
    }

    @Nullable
    public BlockPos anchor() {
        return anchor;
    }

    public void setAnchor(@Nullable BlockPos anchor) {
        this.anchor = anchor == null ? null : anchor.immutable();
    }

    public int blood() {
        return blood;
    }

    /** One level of blood out of them (into a cauldron). Pale once there's none left. */
    public boolean bleedOne() {
        if (blood <= 0) return false;
        blood--;
        if (blood == 0) entityData.set(DRAINED, true);
        return true;
    }

    // ================================================================ size

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        return switch (lie()) {
            case HANGING, HOOKED -> EntityDimensions.fixed(0.6f, 1.8f);
            case IMPALED -> EntityDimensions.fixed(1.0f, 1.0f);
            default -> EntityDimensions.fixed(0.9f, 0.45f);
        };
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (LIE.equals(key)) refreshDimensions();
    }

    // ================================================================ every tick

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            com.faceless.death.CorpseEffects.clientTick(this);
            return;
        }
        age++;
        if (!lie().anchored()) {
            // a body falls like anything else, and slides to a stop
            if (!onGround()) setDeltaMovement(getDeltaMovement().add(0, -0.04, 0));
            move(MoverType.SELF, getDeltaMovement());
            setDeltaMovement(getDeltaMovement().multiply(0.6, 0.98, 0.6));
            if (onGround()) setDeltaMovement(getDeltaMovement().multiply(0.5, 0, 0.5));
        }
        if (age % 20 == 0) com.faceless.death.Corpses.everySecond(this, (ServerLevel) level());
        if (!preserved) {
            if (age >= ROTS && stage() == FRESH) entityData.set(STAGE, ROTTING);
            if (age >= GONE) rotAway();
        }
    }

    /** Gone: whatever they still held spills onto the ground. */
    public void rotAway() {
        spill();
        discard();
    }

    public void spill() {
        if (level().isClientSide) return;
        for (int i = 0; i < items.getContainerSize(); i++) {
            ItemStack st = items.removeItemNoUpdate(i);
            if (!st.isEmpty()) Containers.dropItemStack(level(), getX(), getY() + 0.3, getZ(), st);
        }
    }

    /** No longer held up (the hook or branch is gone): it drops and lies there. */
    public void letFall() {
        setLie(getRandom().nextInt(4) == 0 ? Lie.FACE : Lie.BACK);
        anchor = null;
        setDeltaMovement(Vec3.ZERO);
    }

    // ================================================================ touching it

    @Override
    public boolean isPickable() {
        return !isRemoved();
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        // only someone in creative can get rid of a body by hitting it
        if (!level().isClientSide && source.getEntity() instanceof Player p && p.isCreative() && !isRemoved()) {
            spill();
            discard();
            return true;
        }
        return false;
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (com.faceless.death.Corpses.interact((net.minecraft.server.level.ServerPlayer) player, this)) return InteractionResult.CONSUME;
        player.openMenu(new SimpleMenuProvider((id, inv, p) -> ChestMenu.sixRows(id, inv, items),
                Component.translatable("container.faceless.corpse", name())));
        return InteractionResult.CONSUME;
    }

    // ================================================================ saving

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        setLooks(tag.getCompound("Looks"));
        entityData.set(LIE, tag.getByte("Lie"));
        entityData.set(STAGE, tag.getByte("Stage"));
        entityData.set(DRAINED, tag.getBoolean("Drained"));
        entityData.set(DIED, tag.getLong("Died"));
        age = tag.getInt("Age");
        preserved = tag.getBoolean("Preserved");
        blood = tag.contains("Blood") ? tag.getInt("Blood") : 3;
        anchor = tag.contains("Anchor") ? BlockPos.of(tag.getLong("Anchor")) : null;
        NonNullList<ItemStack> list = NonNullList.withSize(items.getContainerSize(), ItemStack.EMPTY);
        net.minecraft.world.ContainerHelper.loadAllItems(tag, list, registryAccess());
        for (int i = 0; i < list.size(); i++) items.setItem(i, list.get(i));
        refreshDimensions();
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.put("Looks", looks());
        tag.putByte("Lie", entityData.get(LIE));
        tag.putByte("Stage", stage());
        tag.putBoolean("Drained", drained());
        tag.putLong("Died", died());
        tag.putInt("Age", age);
        tag.putBoolean("Preserved", preserved);
        tag.putInt("Blood", blood);
        if (anchor != null) tag.putLong("Anchor", anchor.asLong());
        NonNullList<ItemStack> list = NonNullList.withSize(items.getContainerSize(), ItemStack.EMPTY);
        for (int i = 0; i < list.size(); i++) list.set(i, items.getItem(i));
        net.minecraft.world.ContainerHelper.saveAllItems(tag, list, registryAccess());
    }

    /** Everything about this body, to carry it (and set it down again later as the same body). */
    public CompoundTag carry() {
        CompoundTag tag = new CompoundTag();
        addAdditionalSaveData(tag);
        return tag;
    }

    public static CorpseEntity fromCarried(Level level, CompoundTag tag) {
        CorpseEntity c = create(level);
        c.readAdditionalSaveData(tag);
        return c;
    }

    /** What's inside: searchable only while you're next to the body (and it's still there). */
    public static final class Inside extends SimpleContainer {
        private final CorpseEntity body;

        Inside(CorpseEntity body) {
            super(54);
            this.body = body;
        }

        @Override
        public boolean stillValid(Player player) {
            return body.isAlive() && !body.isRemoved() && player.distanceToSqr(body) < 8 * 8;
        }

        @Override
        public void setChanged() {
            super.setChanged();
            // a dead proxy's mask, taken off their body, comes off their face too
            if (body.person() && body.looks().getBoolean("masked") && countItem(com.faceless.registry.ModItems.MASK.get()) == 0
                    && body.looks().getBoolean("maskInside")) {
                CompoundTag l = body.looks().copy();
                l.putBoolean("masked", false);
                body.setLooks(l);
            }
        }
    }
}
