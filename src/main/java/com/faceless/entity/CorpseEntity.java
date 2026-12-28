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
    // (how long a body lasts: see FacelessConfig.bodyTicks; it looks rotten from halfway)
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
    /** Cut open (the wrists; an animal's throat): it's bleeding out. */
    private static final EntityDataAccessor<Boolean> CUT = SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.BOOLEAN);
    /** Run through on one of his trees: how (see ImpaleWay). */
    private static final EntityDataAccessor<Byte> WAY = SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.BYTE);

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
    /** Run through on a branch, it's bled onto the ground under it (once). */
    private boolean pooled;

    /** Client: where it was last drawn (in the world), when, and whether over someone's shoulder. */
    @Nullable public double[][] lastDrawn;
    public int lastDrawnTick = -100;
    public boolean lastDrawnCarried;
    /** Client: a pose it's easing out of (lifted off the ground, or off a shoulder), how far along, and over how long. */
    @Nullable public double[][] blendFrom;
    public int blendAge, blendLength;
    /** Client: how what hangs off the shoulder swings (forward and back, side to side) as it lags behind the carrier. */
    public float swingF, swingS, swingFo, swingSo;
    private float swingFv, swingSv, lastYaw;
    private double lastVx, lastVz;
    private int carriedTicks, clientCarrier = -1;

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
        builder.define(CUT, false);
        builder.define(WAY, (byte) 0);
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

    public com.faceless.death.ImpaleWay way() {
        return com.faceless.death.ImpaleWay.of(entityData.get(WAY));
    }

    public void setWay(com.faceless.death.ImpaleWay way) {
        entityData.set(WAY, (byte) way.ordinal());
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
        return kind() == PERSON;
    }

    private static final String PERSON = "faceless:person";
    /** What it was, read out of its looks once (every frame drawn asks). */
    @Nullable private CompoundTag kindFrom;
    private String kind = "";

    /** Whose body this is, if it was a player's (else null). */
    @Nullable
    public UUID owner() {
        String skin = looks().getString("skin");
        if (!skin.startsWith("player:")) return null;
        try {
            return UUID.fromString(skin.substring("player:".length()));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** A person's skin, or a mob's kind ("minecraft:villager"). */
    public String kind() {
        CompoundTag l = looks();
        if (l != kindFrom) {
            kindFrom = l;
            kind = l.getString("kind");
            if (kind.equals(PERSON)) kind = PERSON;
        }
        return kind;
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

    /** Cut open (see death/BloodWork): bleeding out, a level at a time, till there's none left. */
    public boolean cut() {
        return entityData.get(CUT);
    }

    public void setCut(boolean cut) {
        entityData.set(CUT, cut);
    }

    /** Where its blood runs out: a person's cut wrists (the lower hand), anything else's lowest point. */
    public Vec3 bleedPoint() {
        double[][] p = level().isClientSide ? poseNow : Ragdoll.points(entityData.get(POSE));
        if (p == null) return position();
        int best = -1;
        if (shape().person()) {
            best = p[1][Ragdoll.HAND_L] < p[1][Ragdoll.HAND_R] ? Ragdoll.HAND_L : Ragdoll.HAND_R;
        } else {
            for (int i = 0; i < p[0].length; i++) if (best < 0 || p[1][i] < p[1][best]) best = i;
        }
        return new Vec3(p[0][best], p[1][best] - 0.05, p[2][best]);
    }

    /**
     * Run through on a branch: where the point of it comes out of them (out of a person's chest, a creature's side),
     * and where blood drips off it. Null if it isn't.
     */
    @Nullable
    public Vec3 spikeTip() {
        if (lie() != Lie.IMPALED || carried()) return null;
        Built made = built();
        if (made.holds().isEmpty()) return null;
        double[] at = made.holds().get(0);
        Ragdoll.Shape shape = made.shape();
        var way = way();
        double[][] pts = level().isClientSide && poseNow != null ? poseNow : Ragdoll.points(poseInfo());
        if (shape.person() && pts != null && way != com.faceless.death.ImpaleWay.CHEST && way != com.faceless.death.ImpaleWay.CROWN) {
            double hx = (pts[0][Ragdoll.HIP_L] + pts[0][Ragdoll.HIP_R]) / 2, hy = (pts[1][Ragdoll.HIP_L] + pts[1][Ragdoll.HIP_R]) / 2,
                    hz = (pts[2][Ragdoll.HIP_L] + pts[2][Ragdoll.HIP_R]) / 2;
            double sx = (pts[0][Ragdoll.SH_L] + pts[0][Ragdoll.SH_R]) / 2, sy = (pts[1][Ragdoll.SH_L] + pts[1][Ragdoll.SH_R]) / 2,
                    sz = (pts[2][Ragdoll.SH_L] + pts[2][Ragdoll.SH_R]) / 2;
            double y0 = Math.toRadians(getYRot());
            return switch (way) {
                // (down the stake from between their legs; off the underside of them; off the point out of their throat)
                case STAKE -> new Vec3(hx, hy - 0.15, hz);
                case BACK -> new Vec3(Mth.lerp(0.7, sx, hx), Mth.lerp(0.7, sy, hy) - 0.2, Mth.lerp(0.7, sz, hz));
                default -> new Vec3(sx - Math.sin(y0) * 0.45, sy + 0.05, sz + Math.cos(y0) * 0.45);
            };
        }
        double surface = shape.person() ? shape.torsoR * made.scale() : made.w() / 2.0;
        double a = Math.toRadians(getYRot()), out = surface + 0.3;
        return new Vec3(at[1] - Math.sin(a) * out, at[2] - 0.03, at[3] + Math.cos(a) * out);
    }

    /** Bled onto the ground under it yet (run through on a branch)? */
    public boolean pooled() {
        return pooled;
    }

    public void setPooled() {
        pooled = true;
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
            case IMPALED -> EntityDimensions.fixed(0.7f, 1.8f);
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
                if (lastDrawnCarried && lastDrawn != null && tickCount - lastDrawnTick <= 2) {
                    // off a shoulder (onto the ground, a hook, a branch): eased from where it was drawn last
                    ease(lastDrawn, 5);
                }
                lastDrawnCarried = false;
                posePrev = poseNow == null ? p : poseNow;
                poseNow = p;
                poseFresh = true;
            } else {
                // picked up: lifted from where it lay up onto the shoulder (drawn there from now on)
                if (poseNow != null) ease(poseNow, 8);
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

    private void ease(double[][] from, int ticks) {
        double[][] copy = new double[3][];
        for (int k = 0; k < 3; k++) copy[k] = from[k].clone();
        blendFrom = copy;
        blendAge = 0;
        blendLength = ticks;
    }

    /** Client, every tick while it's carried: how what hangs off the shoulder swings, lagging behind the carrier's moves. */
    private void swingTick() {
        Entity by = carried() ? carrier() : null;
        if (!(by instanceof net.minecraft.world.entity.LivingEntity c)) {
            if (clientCarrier >= 0) com.faceless.death.Carrying.CLIENT_CARRIED.remove(clientCarrier, this);
            clientCarrier = -1;
            carriedTicks = 0;
            swingF = swingS = swingFo = swingSo = swingFv = swingSv = 0;
            return;
        }
        clientCarrier = c.getId();
        com.faceless.death.Carrying.CLIENT_CARRIED.put(clientCarrier, this);
        double vx = c.getX() - c.xo, vz = c.getZ() - c.zo;
        float yaw = c.yBodyRot;
        if (carriedTicks++ == 0) {
            lastVx = vx;
            lastVz = vz;
            lastYaw = yaw;
        }
        double ax = vx - lastVx, az = vz - lastVz;
        float turn = Mth.wrapDegrees(yaw - lastYaw);
        lastVx = vx;
        lastVz = vz;
        lastYaw = yaw;
        double a = Math.toRadians(yaw);
        double forward = -ax * Math.sin(a) + az * Math.cos(a), right = -ax * Math.cos(a) - az * Math.sin(a);
        // it swings against every push (and lags behind a turn), then settles back
        float tf = (float) Mth.clamp(-forward * 11, -0.6, 0.6), ts = (float) Mth.clamp(-right * 11 - turn * 0.012, -0.6, 0.6);
        swingFo = swingF;
        swingSo = swingS;
        swingFv = (swingFv + (tf - swingF) * 0.2f) * 0.85f;
        swingSv = (swingSv + (ts - swingS) * 0.2f) * 0.85f;
        swingF += swingFv;
        swingS += swingSv;
    }

    @Override
    public void onClientRemoval() {
        super.onClientRemoval();
        if (clientCarrier >= 0) com.faceless.death.Carrying.CLIENT_CARRIED.remove(clientCarrier, this);
    }

    /** What its ragdoll is (its shape, size, what holds it up), as sent. */
    public CompoundTag poseInfo() {
        return entityData.get(POSE);
    }

    /** What its ragdoll's built like, as sent: read out once each time it's sent, not every frame. */
    public record Built(Ragdoll.Shape shape, double scale, float w, float h, java.util.List<double[]> holds, @Nullable BlockPos anchor) {}

    @Nullable private CompoundTag builtFrom;
    @Nullable private Built built;

    public Built built() {
        CompoundTag t = poseInfo();
        if (t != builtFrom || built == null) {
            builtFrom = t;
            built = new Built(Ragdoll.Shape.values()[Mth.clamp(t.getByte("shape"), 0, Ragdoll.Shape.values().length - 1)], t.getDouble("scale"),
                    t.getFloat("w"), t.getFloat("h"), Ragdoll.holds(t), t.contains("anchor") ? BlockPos.of(t.getLong("anchor")) : null);
        }
        return built;
    }

    /** Client: the skin it's drawn in (see client/CorpseRenderer), what that was read from, and when. */
    @Nullable public Object worn, wornFrom;
    public int wornAt;

    /** Server: starts this body's ragdoll (at the moment it died, standing; or hanging, or on its branch). */
    public void startRagdoll(Ragdoll rd) {
        ragdoll = rd;
        savedRagdoll = null;
        entityData.set(POSE, sent(rd));
    }

    /** Its ragdoll as sent: with the branch block it's on, if it's on one (the client draws the branch on from the tree's limb there). */
    private CompoundTag sent(Ragdoll rd) {
        CompoundTag tag = rd.save();
        if (anchor != null && lie() == Lie.IMPALED) tag.putLong("anchor", anchor.asLong());
        return tag;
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
                    ax = anchor.getX() + 0.5; ay = anchor.getY() + (hook ? 0.42 : 0.05); az = anchor.getZ() + 0.5;
                } else {
                    ax = getX(); ay = getY() + (hook ? 1.75 : h + 0.9); az = getZ();
                }
                if (hook) {
                    rd = onHook(shape, w, h, yaw, ax, ay, az);
                } else if (shape.person()) {
                    // hanged from the branch by the neck
                    rd = Ragdoll.standing(shape, w, h, yaw, ax, ay - h - 0.75, az, false);
                    rd.rope(Ragdoll.HEAD, ax, ay, az);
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
                    ax = getX(); ay = getY() + 1.2; az = getZ();
                }
                var way = way();
                if (!shape.person() || way == com.faceless.death.ImpaleWay.CHEST || way == com.faceless.death.ImpaleWay.CROWN) {
                    rd = runThrough(shape, w, h, yaw, ax, ay, az, r);
                } else {
                    rd = impaled(way, shape, w, h, yaw, ax, ay, az);
                }
            }
            default -> {
                rd = Ragdoll.standing(shape, w, h, yaw, getX(), getY(), getZ(), Ragdoll.onItsBack(shape, w, h));
                double[] d = fallDirection(lie, yaw);
                rd.collapse(d[0], d[1], r);
            }
        }
        return rd;
    }

    /**
     * On a meat hook, the hook's point at {@code (hx, hy, hz)} driven into the upper back. An animal hangs from it head
     * up, its hind end down and its legs dangling; a person hangs from it slumped, head and arms forward.
     */
    private static Ragdoll onHook(Ragdoll.Shape shape, double w, double h, double yaw, double hx, double hy, double hz) {
        double a = Math.toRadians(yaw);
        if (shape == Ragdoll.Shape.BOX) {
            double tilt = Math.toRadians(66);
            double[] f0 = {-Math.sin(a), 0, Math.cos(a)};
            double[] right = {-Math.cos(a), 0, -Math.sin(a)};
            double[] front = {f0[0] * Math.cos(tilt), Math.sin(tilt), f0[2] * Math.cos(tilt)};
            double[] up = {-f0[0] * Math.sin(tilt), Math.cos(tilt), -f0[2] * Math.sin(tilt)};
            double[] back = {-front[0], -front[1], -front[2]};
            // the hook just under its back, over the shoulders (a quarter of the way back from the front)
            double ly = h - Math.min(0.16, h * 0.18), lz = -w * 0.25;
            double[] b = {hx - up[0] * ly - back[0] * lz, hy - up[1] * ly - back[1] * lz, hz - up[2] * ly - back[2] * lz};
            Ragdoll rd = Ragdoll.standing(shape, w, h, yaw, b[0], b[1], b[2], false);
            double[][] p = Ragdoll.boxPoints(w, h, b, right, up, back);
            rd.place(p);
            // held fast on it (it turns on the hook a little, as it's drawn); the first hold is the hook itself
            rd.hold(2, hx, hy, hz, Math.sqrt(sq(p[0][2] - hx) + sq(p[1][2] - hy) + sq(p[2][2] - hz)));
            rd.pin(2);
            rd.pin(3);
            rd.pin(0);
            return rd;
        }
        // a person: the point in the upper back, between the shoulder blades
        double k = shape == Ragdoll.Shape.PERSON ? 0.9375 / 16 : h / shape.height;
        double[] back = {Math.sin(a), 0, -Math.cos(a)};
        double ly = (shape.shY - 1.5) * k, lz = shape.torsoR * k;
        Ragdoll rd = Ragdoll.standing(shape, w, h, yaw, hx - back[0] * lz, hy - ly, hz - back[2] * lz, false);
        rd.rope(Ragdoll.SH_L, hx, hy, hz);
        rd.rope(Ragdoll.SH_R, hx, hy, hz);
        // slumping forward on it
        rd.push(Ragdoll.HEAD, -back[0] * 0.06, -0.02, -back[2] * 0.06);
        return rd;
    }

    /**
     * Run through on a branch, its point at {@code (ax, ay, az)}: in at a person's back and out of their chest (they
     * face {@code yaw}, along the branch, away from the trunk), or through a creature's side. Held fast on it, slumped
     * a little; the head drops, arms and legs hang.
     */
    private static Ragdoll runThrough(Ragdoll.Shape shape, double w, double h, double yaw, double ax, double ay, double az,
                                      net.minecraft.util.RandomSource r) {
        if (shape == Ragdoll.Shape.BOX) {
            // broadside on it, its right side away from the trunk, its head end sagging
            double a = Math.toRadians(yaw - 90);
            double[] f0 = {-Math.sin(a), 0, Math.cos(a)};
            double[] right = {-Math.cos(a), 0, -Math.sin(a)};
            double sag = Math.toRadians(16 + r.nextInt(14));
            double[] front = {f0[0] * Math.cos(sag), -Math.sin(sag), f0[2] * Math.cos(sag)};
            double[] up = {f0[0] * Math.sin(sag), Math.cos(sag), f0[2] * Math.sin(sag)};
            double[] back = {-front[0], -front[1], -front[2]};
            double[] b = {ax - up[0] * h / 2, ay - up[1] * h / 2, az - up[2] * h / 2};
            Ragdoll rd = Ragdoll.standing(shape, w, h, yaw - 90, b[0], b[1], b[2], false);
            double[][] p = Ragdoll.boxPoints(w, h, b, right, up, back);
            rd.place(p);
            // the first hold is where it's held (everything's drawn moving about it); then it's held fast
            rd.hold(0, ax, ay, az, Math.sqrt(sq(p[0][0] - ax) + sq(p[1][0] - ay) + sq(p[2][0] - az)));
            for (int i : new int[] {0, 3, 5, 6}) rd.pin(i);
            return rd;
        }
        double k = shape == Ragdoll.Shape.PERSON ? 0.9375 / 16 : h / shape.height;
        Ragdoll rd = Ragdoll.standing(shape, w, h, yaw, ax, ay - (shape.shY - 3) * k, az, false);
        double a = Math.toRadians(yaw);
        double fx = -Math.sin(a), fz = Math.cos(a);
        // slumped forward on it a little (turned about its left, through the wound)
        double[][] p = rd.points();
        turn(p, ax, ay, az, fz, 0, -fx, Math.toRadians(5 + r.nextInt(7)));
        rd.place(p);
        rd.hold(Ragdoll.SH_L, ax, ay, az, Math.sqrt(sq(p[0][Ragdoll.SH_L] - ax) + sq(p[1][Ragdoll.SH_L] - ay) + sq(p[2][Ragdoll.SH_L] - az)));
        for (int i : new int[] {Ragdoll.HIP_L, Ragdoll.HIP_R, Ragdoll.SH_L, Ragdoll.SH_R}) rd.pin(i);
        // the head drops forward onto the chest, but only so far (it hangs, chin down, it doesn't fold right over): held
        // within reach of a point well above the neck, as far as a head dropped about forty degrees is
        double hn = (shape.headY - shape.neckY) * k;
        double ux = (p[0][Ragdoll.SH_L] + p[0][Ragdoll.SH_R]) / 2 - (p[0][Ragdoll.HIP_L] + p[0][Ragdoll.HIP_R]) / 2;
        double uy = (p[1][Ragdoll.SH_L] + p[1][Ragdoll.SH_R]) / 2 - (p[1][Ragdoll.HIP_L] + p[1][Ragdoll.HIP_R]) / 2;
        double uz = (p[2][Ragdoll.SH_L] + p[2][Ragdoll.SH_R]) / 2 - (p[2][Ragdoll.HIP_L] + p[2][Ragdoll.HIP_R]) / 2;
        double ul = Math.sqrt(ux * ux + uy * uy + uz * uz);
        ux /= ul; uy /= ul; uz /= ul;
        double rise = (shape.neckY - shape.shY) * k + 4 * hn;
        double nx = (p[0][Ragdoll.SH_L] + p[0][Ragdoll.SH_R]) / 2, ny = (p[1][Ragdoll.SH_L] + p[1][Ragdoll.SH_R]) / 2;
        double nz = (p[2][Ragdoll.SH_L] + p[2][Ragdoll.SH_R]) / 2;
        rd.hold(Ragdoll.HEAD, nx + ux * rise, ny + uy * rise, nz + uz * rise, 3.27 * hn);
        rd.push(Ragdoll.HEAD, fx * 0.05 + (r.nextDouble() - 0.5) * 0.03, -0.02, fz * 0.05 + (r.nextDouble() - 0.5) * 0.03);
        // arms and legs just hang
        for (int i : new int[] {Ragdoll.HAND_L, Ragdoll.HAND_R, Ragdoll.FOOT_L, Ragdoll.FOOT_R}) {
            rd.push(i, fx * 0.02 + (r.nextDouble() - 0.5) * 0.03, 0, fz * 0.02 + (r.nextDouble() - 0.5) * 0.03);
        }
        return rd;
    }

    /**
     * A person run through some other way than through the chest (see ImpaleWay), the branch block at {@code (ax, ay,
     * az)} (its middle), pointing out {@code yaw}: sat on its upturned point, the stake up through them; laid face up
     * over its end, it up through the small of their back, head, arms and legs left to hang; or against the trunk, it
     * through their neck. Pinned on it; the rest hangs.
     */
    private static Ragdoll impaled(com.faceless.death.ImpaleWay way, Ragdoll.Shape shape, double w, double h, double yaw, double ax, double ay,
                                   double az) {
        double k = shape == Ragdoll.Shape.PERSON ? 0.9375 / 16 : h / shape.height;
        double a = Math.toRadians(yaw);
        double ox = -Math.sin(a), oz = Math.cos(a); // (out along the branch)
        Ragdoll rd;
        switch (way) {
            case STAKE -> {
                // the crotch half a block over the branch's end and a little past it (it bends up into them: see
                // client/CorpseRenderer), the stake up through them; upright, and stays so (as someone alive on it: ImpaleWay.feetOut)
                double o = way.feetOut();
                rd = Ragdoll.standing(shape, w, h, yaw, ax + ox * o, ay + 0.5 - shape.hipY * k, az + oz * o, false);
                for (int i : new int[] {Ragdoll.HIP_L, Ragdoll.HIP_R, Ragdoll.SH_L, Ragdoll.SH_R, Ragdoll.HEAD}) rd.pin(i);
            }
            case BACK -> {
                // laid out: head toward the end of the branch, feet toward the trunk, face up, the belly over the point
                rd = Ragdoll.standing(shape, w, h, yaw + 180, ax, ay, az, false);
                double[][] p = rd.points();
                Ragdoll.Frame f = Ragdoll.frame(shape, p);
                double[] up = {ox, 0, oz}, back = {0, -1, 0};
                double[] right = {up[1] * back[2] - up[2] * back[1], up[2] * back[0] - up[0] * back[2], up[0] * back[1] - up[1] * back[0]};
                // (the belly past the branch's point, so it bends up into their back; their back just over the limb)
                double belly = (shape.shY - shape.hipY) * k * 0.3;
                double cx = ax + up[0] * (0.7 - belly), cy = ay + 0.12 + shape.torsoR * k, cz = az + up[2] * (0.7 - belly);
                for (int i = 0; i < p[0].length; i++) {
                    double vx = p[0][i] - f.ox(), vy = p[1][i] - f.oy(), vz = p[2][i] - f.oz();
                    double lr = vx * f.right()[0] + vy * f.right()[1] + vz * f.right()[2];
                    double lu = vx * f.up()[0] + vy * f.up()[1] + vz * f.up()[2];
                    double lb = vx * f.back()[0] + vy * f.back()[1] + vz * f.back()[2];
                    p[0][i] = cx + right[0] * lr + up[0] * lu + back[0] * lb;
                    p[1][i] = cy + right[1] * lr + up[1] * lu + back[1] * lb;
                    p[2][i] = cz + right[2] * lr + up[2] * lu + back[2] * lb;
                }
                rd.place(p);
                for (int i : new int[] {Ragdoll.HIP_L, Ragdoll.HIP_R, Ragdoll.SH_L, Ragdoll.SH_R}) rd.pin(i);
                // (and down they go: head back, arms and legs)
                rd.push(Ragdoll.HEAD, 0, -0.05, 0);
                for (int i : new int[] {Ragdoll.HAND_L, Ragdoll.HAND_R, Ragdoll.FOOT_L, Ragdoll.FOOT_R}) rd.push(i, 0, -0.04, 0);
            }
            default -> {
                // THROAT: their back to the trunk, the branch through their neck, feet off the ground
                // (out from the trunk enough that the back of their head isn't in it: see ImpaleWay.feetOut)
                double x = ax + ox * way.feetOut(), z = az + oz * way.feetOut();
                rd = Ragdoll.standing(shape, w, h, yaw, x, ay - shape.neckY * k, z, false);
                for (int i : new int[] {Ragdoll.HEAD, Ragdoll.SH_L, Ragdoll.SH_R}) rd.pin(i);
            }
        }
        return rd;
    }

    /** Turns points {@code p} {@code angle} radians about the line through {@code (cx, cy, cz)} along unit {@code (kx, ky, kz)}. */
    private static void turn(double[][] p, double cx, double cy, double cz, double kx, double ky, double kz, double angle) {
        double c = Math.cos(angle), s = Math.sin(angle);
        for (int i = 0; i < p[0].length; i++) {
            double vx = p[0][i] - cx, vy = p[1][i] - cy, vz = p[2][i] - cz;
            double dot = kx * vx + ky * vy + kz * vz;
            double ox = ky * vz - kz * vy, oy = kz * vx - kx * vz, oz = kx * vy - ky * vx;
            p[0][i] = cx + vx * c + ox * s + kx * dot * (1 - c);
            p[1][i] = cy + vy * c + oy * s + ky * dot * (1 - c);
            p[2][i] = cz + vz * c + oz * s + kz * dot * (1 - c);
        }
    }

    private static double sq(double v) {
        return v * v;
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
        for (double dy : PROBE_UP) {
            for (double[] d : PROBE_OUT) {
                Vec3 p = at.add(d[0], dy, d[1]);
                BlockPos b = BlockPos.containing(p);
                if (!level().getBlockState(b).isSolidRender(level(), b)) return p;
            }
        }
        return at.add(0, 0.35, 0);
    }

    private static final double[] PROBE_UP = {0.35, 1.0, 1.7};
    private static final double[][] PROBE_OUT = {{0, 0}, {0.7, 0}, {-0.7, 0}, {0, 0.7}, {0, -0.7}};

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
        rd.place(com.faceless.death.Carrying.drape(shape, rd.scale, size[0], size[1], x, y, z, yaw, 0, 0, 0, 0, crouching, true));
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
            if (blendFrom != null && ++blendAge > blendLength) blendFrom = null;
            swingTick();
            com.faceless.death.CorpseEffects.clientTick(this);
            return;
        }
        age++;
        if (carried()) {
            Entity by = carrier();
            if (by instanceof Player p && p.isAlive() && !p.isSpectator() && !p.isRemoved()) {
                ride(p); // over their shoulder: nothing to work out (each player's game draws it there)
                // cut open, it leaves a trail
                if (cut() && blood > 0 && stage() == FRESH && age % 50 == 0) {
                    com.faceless.death.Bleeding.drip((ServerLevel) level(), position(), getRandom());
                }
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
            entityData.set(POSE, sent(ragdoll));
        }
        if (ragdoll.tick(level()) && ragdoll.worthSending()) {
            entityData.set(POSE, sent(ragdoll));
            follow();
        }
        if (age % 20 == 0) com.faceless.death.Corpses.everySecond(this, (ServerLevel) level());
        rot();
    }

    private void rot() {
        if (preserved || isRemoved() || carried() || lie().anchored()) return; // (not in someone's arms, nor hung up)
        // (villagers last as long as players: there's work to do with them)
        int gone = com.faceless.config.FacelessConfig.bodyTicks(owner() != null || "minecraft:villager".equals(kind()));
        if (age >= gone / 2 && stage() == FRESH) entityData.set(STAGE, ROTTING);
        if (age >= gone) rotAway();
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
        if (ragdoll != null && source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION) && source.getSourcePosition() != null) {
            // thrown: away from the blast, up into the air, limbs everywhere
            Vec3 d = position().subtract(source.getSourcePosition());
            double k = Mth.clamp(1.2 - d.length() / 8, 0.15, 1);
            d = d.lengthSqr() > 1e-4 ? d.normalize() : new Vec3(0, 1, 0);
            ragdoll.pushAll(d.x * 0.6 * k, 0.35 + 0.35 * k, d.z * 0.6 * k);
            for (int i = 0; i < ragdoll.n; i++) ragdoll.push(i, (random.nextDouble() - 0.5) * 0.3 * k + d.x * 0.6 * k, 0.4 * k + random.nextDouble() * 0.2 * k,
                    (random.nextDouble() - 0.5) * 0.3 * k + d.z * 0.6 * k);
            return false;
        }
        if (ragdoll != null && (source.getDirectEntity() != null || source.getEntity() != null)) {
            // the part that's hit goes the way the blow went (an arrow, the way it flew; a fist, away from whoever threw it)
            Entity by = source.getDirectEntity() != null ? source.getDirectEntity() : source.getEntity();
            Vec3 d = by instanceof net.minecraft.world.entity.projectile.Projectile pr && pr.getDeltaMovement().lengthSqr() > 1e-4
                    ? pr.getDeltaMovement().normalize() : position().subtract(by.position()).multiply(1, 0, 1);
            if (d.lengthSqr() > 1e-4) d = d.normalize();
            double power = lie().anchored() ? 0.25 : 0.3 + Math.min(0.3, amount * 0.03);
            Vec3 at = by instanceof Player p ? hitPoint(p) : by.position();
            ragdoll.hit(at.x, at.y, at.z, d.x * power, lie().anchored() ? 0 : 0.12, d.z * power);
        }
        return false;
    }

    /** Where on the body {@code p} is looking (or the middle of it, if they're not quite). */
    private Vec3 hitPoint(Player p) {
        Vec3 eye = p.getEyePosition(), look = p.getViewVector(1f);
        Vec3 mid = getBoundingBox().getCenter();
        double t = Math.max(0, mid.subtract(eye).dot(look));
        return eye.add(look.scale(t));
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || carried()) return InteractionResult.PASS;
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (com.faceless.death.Corpses.interact((net.minecraft.server.level.ServerPlayer) player, this)) return InteractionResult.CONSUME;
        if (!person()) {
            // only people carry things on them (a creature's body from before that still holds some: they fall out)
            if (!items.isEmpty()) spill();
            return InteractionResult.PASS;
        }
        if (player.getUUID().equals(owner()) && com.faceless.death.Corpses.takeBack((net.minecraft.server.level.ServerPlayer) player, this) > 0) {
            // their own body: their things go back where they had them
            level().playSound(null, getX(), getY() + 0.5, getZ(), net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_GENERIC.value(),
                    net.minecraft.sounds.SoundSource.PLAYERS, 0.8f, 1f);
            if (items.isEmpty()) {
                player.displayClientMessage(Component.literal("You take back your things, just as you had them."), true);
                return InteractionResult.CONSUME;
            }
            player.displayClientMessage(Component.literal("You take back what you can. The rest is still on you there."), true);
        }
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
        entityData.set(CUT, tag.getBoolean("Cut"));
        entityData.set(WAY, tag.getByte("Way"));
        pooled = tag.getBoolean("Pooled");
        NonNullList<ItemStack> list = NonNullList.withSize(items.getContainerSize(), ItemStack.EMPTY);
        net.minecraft.world.ContainerHelper.loadAllItems(tag, list, registryAccess());
        for (int i = 0; i < list.size(); i++) items.setItem(i, list.get(i));
        refreshDimensions();
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.put("Looks", looks());
        tag.putByte("Lie", entityData.get(LIE));
        tag.putByte("Way", entityData.get(WAY));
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
        if (cut()) tag.putBoolean("Cut", true);
        if (pooled) tag.putBoolean("Pooled", true);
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
