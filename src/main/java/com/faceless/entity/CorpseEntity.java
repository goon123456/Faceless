package com.faceless.entity;

import com.faceless.death.Ragdoll;
import com.faceless.registry.ModEntities;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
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
 * Bodies can also hang from a tree, from a meat hook, or be impaled on a branch, and they can be carried
 * over someone's shoulder (see death/Carrying): still a body in the world, riding along with them.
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
    /** Where its ragdoll's points are (see {@link Ragdoll}): sent to everyone as it falls, so they all see the same body. */
    private static final EntityDataAccessor<CompoundTag> POSE = SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.COMPOUND_TAG);
    /** Whoever has it over their shoulder (an entity id), or -1. */
    private static final EntityDataAccessor<Integer> CARRIER = SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.INT);

    public final Inside items = new Inside(this);
    private int age;
    private boolean preserved;
    /** How much blood is left in them: a cauldron's worth, three levels. */
    private int blood = 3;
    @Nullable private BlockPos anchor;
    /** The server's ragdoll (made on its first tick from what was saved, or anew). */
    @Nullable private Ragdoll ragdoll;
    @Nullable private CompoundTag savedRagdoll;
    /** Client: the ragdoll's points as last sent, and before that (drawn in between). */
    @Nullable private double[][] poseNow, posePrev;
    private boolean poseFresh;
    /** Who killed them (a player), if anyone: his proxies' work is checked against it. */
    @Nullable private UUID killer;
    /** Left for him by one of his proxies: he takes it the moment nobody's looking. */
    @Nullable private UUID forHim;
    /** The job of his it was counted for (when that job was given), so it's never counted twice. */
    private long countedFor = -1;
    /** Server: seconds in a row nobody's had it in sight (he only takes what nobody's watching). */
    public int unseen;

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
        builder.define(POSE, new CompoundTag());
        builder.define(CARRIER, -1);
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

    /** How much blood is in them to start with (cauldron levels: a chicken one, a person three). */
    public void setBlood(int levels) {
        blood = Math.max(0, levels);
        entityData.set(DRAINED, blood == 0);
    }

    @Nullable
    public UUID killer() {
        return killer;
    }

    public void setKiller(@Nullable UUID killer) {
        this.killer = killer;
    }

    @Nullable
    public UUID forHim() {
        return forHim;
    }

    /** Left for him (by {@code proxy}): gone the moment nobody's looking. */
    public void leaveForHim(@Nullable UUID proxy) {
        forHim = proxy;
    }

    public long countedFor() {
        return countedFor;
    }

    public void countFor(long jobStart) {
        countedFor = jobStart;
    }

    /** How wide and tall it was, standing (a person: like a player). */
    public double[] size() {
        if (person()) return new double[] {0.6, 1.8};
        shape(); // (measured now, if it never was)
        double w = looks().getFloat("w"), h = looks().getFloat("h");
        return new double[] {w > 0 ? w : 0.6, h > 0 ? h : 1.8};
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
            case IMPALED -> EntityDimensions.fixed(1.0f, 1.2f);
            default -> EntityDimensions.fixed(1.2f, 0.5f);
        };
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (LIE.equals(key)) refreshDimensions();
        if (POSE.equals(key) && level().isClientSide) {
            double[][] p = Ragdoll.points(entityData.get(POSE));
            if (p != null) {
                posePrev = poseNow == null ? p : poseNow;
                poseNow = p;
                poseFresh = true;
            } else {
                // (picked up: drawn over someone's shoulder now, and set down later somewhere else entirely)
                poseNow = null;
                posePrev = null;
            }
        }
    }

    // ================================================================ its ragdoll

    /** Client: what its ragdoll looks like right now (points in the world, between the last two the server sent), or null. */
    @Nullable
    public double[][] pose(float partial) {
        if (poseNow == null) return null;
        double[][] a = posePrev, b = poseNow;
        int n = b[0].length;
        if (a == null || a[0].length != n) a = b;
        double[][] out = new double[3][n];
        for (int k = 0; k < 3; k++) for (int i = 0; i < n; i++) out[k][i] = a[k][i] + (b[k][i] - a[k][i]) * partial;
        return out;
    }

    /** What its ragdoll is (its shape, size, what holds it up), as sent. */
    public CompoundTag poseInfo() {
        return entityData.get(POSE);
    }

    /** Server: starts this body's ragdoll (at the moment it died, standing; or hanging, or on its branch). */
    public void startRagdoll(Ragdoll rd) {
        ragdoll = rd;
        savedRagdoll = null;
        entityData.set(POSE, rd.save());
    }

    @Nullable
    public Ragdoll ragdoll() {
        return ragdoll;
    }

    /** What it's built like: from what it was when it died (or, for a body from before, by making one to measure). */
    public Ragdoll.Shape shape() {
        CompoundTag l = looks();
        if (person()) return Ragdoll.Shape.PERSON;
        if (l.contains("shape")) return Ragdoll.Shape.values()[Math.floorMod(l.getByte("shape"), Ragdoll.Shape.values().length)];
        measure();
        return Ragdoll.Shape.values()[Math.floorMod(looks().getByte("shape"), Ragdoll.Shape.values().length)];
    }

    private void measure() {
        CompoundTag l = looks().copy();
        Ragdoll.Shape shape = Ragdoll.Shape.BOX;
        float w = 0.9f, h = 0.9f;
        Entity e = EntityType.byString(kind()).map(t -> t.create(level())).orElse(null);
        if (e instanceof net.minecraft.world.entity.LivingEntity living) {
            try {
                living.load(l.getCompound("data"));
            } catch (RuntimeException ignored) {
                // its size is enough
            }
            shape = Ragdoll.shapeOf(living);
            w = living.getBbWidth();
            h = living.getBbHeight();
        }
        l.putByte("shape", (byte) shape.ordinal());
        l.putFloat("w", w);
        l.putFloat("h", h);
        setLooks(l);
    }

    /** A ragdoll for a body that hasn't one: lying (already fallen), hanging, hooked or impaled, as it is. */
    private Ragdoll makeRagdoll() {
        Ragdoll.Shape shape = shape();
        double[] size = size();
        double w = size[0], h = size[1];
        double yaw = getYRot();
        var r = getRandom();
        Lie lie = lie();
        Ragdoll rd;
        double ax, ay, az;
        switch (lie) {
            case HANGING, HOOKED -> {
                boolean hook = lie == Lie.HOOKED;
                if (anchor != null) {
                    ax = anchor.getX() + 0.5; ay = anchor.getY() + (hook ? 0.35 : 0.05); az = anchor.getZ() + 0.5;
                } else {
                    ax = getX(); ay = getY() + (hook ? 1.75 : h + 0.9); az = getZ();
                }
                if (shape.person() && hook) {
                    // on the hook through the top of the back
                    rd = Ragdoll.standing(shape, w, h, yaw, ax, ay - 1.75 * h / 1.8, az, false);
                    rd.rope(Ragdoll.SH_L, ax, ay, az);
                    rd.rope(Ragdoll.SH_R, ax, ay, az);
                } else if (shape.person()) {
                    // strung up from the branch by the ankles, head down
                    rd = Ragdoll.standing(shape, w, h, yaw, ax, ay - 0.3, az, true);
                    rd.rope(Ragdoll.FOOT_L, ax, ay, az);
                    rd.rope(Ragdoll.FOOT_R, ax, ay, az);
                } else {
                    // a creature hangs by its feet
                    rd = Ragdoll.standing(shape, w, h, yaw, ax, ay - 0.35 - h, az, true);
                    for (int i = 0; i < 8; i++) if ((i & 2) == 0) rd.rope(i, ax, ay, az);
                }
                rd.push(0, (r.nextDouble() - 0.5) * 0.05, 0, (r.nextDouble() - 0.5) * 0.05);
            }
            case IMPALED -> {
                if (anchor != null) {
                    ax = anchor.getX() + 0.5; ay = anchor.getY() + 0.5; az = anchor.getZ() + 0.5;
                } else {
                    ax = getX(); ay = getY() + 1.0; az = getZ();
                }
                if (shape.person()) {
                    double hipY = shape == Ragdoll.Shape.PERSON ? shape.hipY * 0.9375 / 16 : shape.hipY * h / shape.height;
                    rd = Ragdoll.standing(shape, w, h, yaw, ax, ay - hipY, az, false);
                    rd.pin(Ragdoll.HIP_L);
                    rd.pin(Ragdoll.HIP_R);
                    // folded over the branch: head and arms down in front, legs down behind
                    double a = Math.toRadians(yaw);
                    double fx = -Math.sin(a), fz = Math.cos(a);
                    for (int i : new int[] {Ragdoll.SH_L, Ragdoll.SH_R, Ragdoll.HEAD, Ragdoll.HAND_L, Ragdoll.HAND_R}) rd.push(i, fx * 0.12, -0.05, fz * 0.12);
                    for (int i : new int[] {Ragdoll.FOOT_L, Ragdoll.FOOT_R}) rd.push(i, -fx * 0.12, 0.02, -fz * 0.12);
                } else {
                    rd = Ragdoll.standing(shape, w, h, yaw, ax, ay - 0.35 - h, az, true);
                    for (int i = 0; i < 8; i++) if ((i & 2) == 0) rd.rope(i, ax, ay, az);
                }
            }
            default -> {
                rd = Ragdoll.standing(shape, w, h, yaw, getX(), getY(), getZ(), false);
                double[] d = fallDirection(lie, yaw);
                rd.collapse(d[0], d[1], r);
            }
        }
        return rd;
    }

    /** Which way a body falls, for how it ends up lying: back, face down, or onto a side. */
    public double[] fallDirection(Lie lie, double yaw) {
        double a = Math.toRadians(yaw);
        double s = Math.sin(a), c = Math.cos(a);
        return switch (lie) {
            case FACE -> new double[] {-s, c};
            case SIDE -> getUUID().getLeastSignificantBits() % 2 == 0 ? new double[] {-c, -s} : new double[] {c, s};
            default -> new double[] {s, -c};
        };
    }

    /**
     * Lit by the light just above where it lies (its middle might be right down against the ground), or, if that's
     * inside something (a body folded around a tree), the nearest open air beside it.
     */
    @Override
    public Vec3 getLightProbePosition(float partial) {
        Vec3 at = getPosition(partial);
        for (double dy : new double[] {0.35, 1.0, 1.7}) {
            for (double[] d : new double[][] {{0, 0}, {0.7, 0}, {-0.7, 0}, {0, 0.7}, {0, -0.7}}) {
                Vec3 p = at.add(d[0], dy, d[1]);
                BlockPos b = BlockPos.containing(p);
                if (!level().getBlockState(b).isSolidRender(level(), b)) return p;
            }
        }
        return at.add(0, 0.35, 0);
    }

    /** Server: the hitbox goes where the body is. */
    private void follow() {
        double[] f = ragdoll.footprint();
        if (Math.abs(f[0] - getX()) + Math.abs(f[1] - getY()) + Math.abs(f[2] - getZ()) > 0.01) setPos(f[0], f[1], f[2]);
    }

    // ================================================================ carried

    /** Whoever has it over their shoulder, or null. */
    @Nullable
    public Entity carrier() {
        int id = entityData.get(CARRIER);
        return id < 0 ? null : level().getEntity(id);
    }

    public boolean carried() {
        return entityData.get(CARRIER) >= 0;
    }

    /** Server: lifted over {@code by}'s shoulder (off the ground, a hook or a branch). */
    public void pickUp(Player by) {
        entityData.set(CARRIER, by.getId());
        setLie(Lie.BACK);
        anchor = null;
        ragdoll = null;
        savedRagdoll = null;
        double[] size = size();
        entityData.set(POSE, Ragdoll.info(shape(), size[0], size[1]));
        ride(by);
    }

    private void ride(Entity by) {
        setPos(by.getX(), by.getY() + 0.9, by.getZ());
        setYRot(by instanceof net.minecraft.world.entity.LivingEntity l ? l.yBodyRot : by.getYRot());
    }

    /**
     * Server: off the shoulder of whoever had it, falling from just where it lay over it ({@code by}: who set it down,
     * nudging it forward; or null, dropped where it was).
     */
    public void setDown(@Nullable Player by) {
        double x = getX(), y = getY() - 0.9, z = getZ(), yaw = getYRot();
        boolean crouching = false;
        Vec3 moving = Vec3.ZERO;
        if (by != null) {
            x = by.getX(); y = by.getY(); z = by.getZ();
            yaw = by.yBodyRot;
            crouching = by.isCrouching();
            moving = by.getDeltaMovement();
        }
        entityData.set(CARRIER, -1);
        setLie(getRandom().nextInt(3) == 0 ? Lie.FACE : Lie.BACK);
        anchor = null;
        Ragdoll.Shape shape = shape();
        double[] size = size();
        Ragdoll rd = Ragdoll.standing(shape, size[0], size[1], yaw, x, y, z, false);
        rd.place(com.faceless.death.Carrying.drape(shape, rd.scale, size[0], size[1], x, y, z, yaw, 0, 0, crouching, true));
        double a = Math.toRadians(yaw);
        double nudge = by != null ? 0.06 : 0;
        rd.pushAll(-Math.sin(a) * nudge + Mth.clamp(moving.x, -0.3, 0.3), 0.02, Math.cos(a) * nudge + Mth.clamp(moving.z, -0.3, 0.3));
        startRagdoll(rd);
        follow();
    }

    /** Server: off someone's shoulder and onto a hook, or hung from a branch ({@code lie} HOOKED or HANGING). */
    public void hangFrom(Lie lie, BlockPos at, float yaw) {
        entityData.set(CARRIER, -1);
        setYRot(yaw);
        setLie(lie);
        anchor = at.immutable();
        startRagdoll(makeRagdoll());
        follow();
    }

    // ================================================================ every tick

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            // nothing new from the server this tick: it's lying still
            if (!poseFresh) posePrev = poseNow;
            poseFresh = false;
            com.faceless.death.CorpseEffects.clientTick(this);
            return;
        }
        age++;
        if (carried()) {
            Entity by = carrier();
            if (by instanceof Player p && p.isAlive() && !p.isSpectator() && !p.isRemoved()) {
                ride(p); // over their shoulder: nothing to work out (each player's game draws it there)
                rot();
                return;
            }
            setDown(null); // they're gone (dead, or left): it drops where they were
        }
        if (ragdoll == null) {
            // (a body from before: as it was saved; or made now, already fallen)
            ragdoll = savedRagdoll == null ? null : Ragdoll.load(savedRagdoll, getYRot());
            savedRagdoll = null;
            if (ragdoll == null) {
                ragdoll = makeRagdoll();
                if (!lie().anchored() && age > 1) ragdoll.settle(level(), 200);
            }
            entityData.set(POSE, ragdoll.save());
        }
        if (ragdoll.tick(level())) {
            entityData.set(POSE, ragdoll.save());
            follow();
        }
        if (age % 20 == 0) com.faceless.death.Corpses.everySecond(this, (ServerLevel) level());
        rot();
    }

    private void rot() {
        if (preserved || isRemoved()) return;
        if (age >= ROTS && stage() == FRESH) entityData.set(STAGE, ROTTING);
        if (age >= GONE) rotAway();
    }

    /** Gone: whatever they still held spills onto the ground. */
    public void rotAway() {
        spill();
        discard();
    }

    /** His now: gone, and everything they had with them. */
    public void taken() {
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
        if (ragdoll != null) ragdoll.letGo();
    }

    // ================================================================ touching it

    @Override
    public boolean isPickable() {
        return !isRemoved() && !carried();
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide || isRemoved() || carried()) return false;
        // only someone in creative can get rid of a body by hitting it
        if (source.getEntity() instanceof Player p && p.isCreative()) {
            spill();
            discard();
            return true;
        }
        // anyone else just shoves it (a hanging one swings)
        if (source.getEntity() instanceof Entity by && ragdoll != null) {
            Vec3 d = position().subtract(by.position()).multiply(1, 0, 1);
            if (d.lengthSqr() > 1e-4) d = d.normalize().scale(lie().anchored() ? 0.18 : 0.08);
            ragdoll.pushAll(d.x, lie().anchored() ? 0 : 0.04, d.z);
        }
        return false;
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || carried()) return InteractionResult.PASS;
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
        savedRagdoll = tag.contains("Ragdoll") ? tag.getCompound("Ragdoll") : null;
        ragdoll = null;
        killer = tag.hasUUID("Killer") ? tag.getUUID("Killer") : null;
        forHim = tag.hasUUID("ForHim") ? tag.getUUID("ForHim") : null;
        countedFor = tag.contains("CountedFor") ? tag.getLong("CountedFor") : -1;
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
        if (ragdoll != null) tag.put("Ragdoll", ragdoll.save());
        else if (savedRagdoll != null) tag.put("Ragdoll", savedRagdoll);
        if (killer != null) tag.putUUID("Killer", killer);
        if (forHim != null) tag.putUUID("ForHim", forHim);
        if (countedFor >= 0) tag.putLong("CountedFor", countedFor);
        NonNullList<ItemStack> list = NonNullList.withSize(items.getContainerSize(), ItemStack.EMPTY);
        for (int i = 0; i < list.size(); i++) list.set(i, items.getItem(i));
        net.minecraft.world.ContainerHelper.saveAllItems(tag, list, registryAccess());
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
