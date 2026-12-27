package com.faceless.haunt;

import com.faceless.death.TearCurve;
import com.faceless.Faceless;
import com.faceless.block.BloodBlock;
import com.faceless.config.FacelessConfig;
import com.faceless.entity.FacelessEntity;
import com.faceless.entity.RemainsEntity;
import com.faceless.network.Net;
import com.faceless.registry.ModBlocks;
import com.faceless.registry.ModEntities;
import com.faceless.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

/**
 * What he does to the people he hates. Rarely, at night, if he hates you, he comes up behind you and
 * tears you in half: a wet ripping sound, blood everywhere, and the two halves of you on the ground.
 * He prefers to do it while a friend is nearby, looking the other way.
 */
public final class Butcher {
    private Butcher() {}

    public static final ResourceKey<DamageType> TORN = ResourceKey.create(Registries.DAMAGE_TYPE, Faceless.id("torn"));
    public static final ResourceKey<DamageType> BEHEADED = ResourceKey.create(Registries.DAMAGE_TYPE, Faceless.id("beheaded"));

    /** The ways he does it. */
    public enum Kind { WAIST, SPLIT, HEAD }
    private static final DustParticleOptions BLOOD = new DustParticleOptions(new Vector3f(0.5f, 0f, 0.02f), 2.2f);
    private static final DustParticleOptions DRIP = new DustParticleOptions(new Vector3f(0.42f, 0f, 0.02f), 0.9f);
    private static final DustParticleOptions DARK_BLOOD = new DustParticleOptions(new Vector3f(0.28f, 0f, 0f), 1.6f);

    /** Blood on the ground at this column (only into air, on something solid). */
    private static void stain(ServerLevel level, int x, double y, int z, RandomSource r, net.minecraft.world.level.block.state.BlockState blood, int kind,
                              net.minecraft.core.Direction facing) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dy = 2; dy >= -3; dy--) {
            p.set(x, (int) Math.floor(y) + dy, z);
            // the big pool covers the drips that fell before it
            if (kind != BloodBlock.SPRAY && level.getBlockState(p).is(ModBlocks.BLOOD.get())) {
                level.removeBlock(p, false);
            }
            if (level.getBlockState(p).isAir() && !level.getBlockState(p.below()).isAir()
                    && !level.getBlockState(p.below()).is(ModBlocks.BLOOD.get())) {
                BloodBlock.splash(level, p.immutable(), r, kind, facing);
                return;
            }
        }
    }

    private static boolean in(boolean[][] grid, int dx, int dz) {
        return dx >= -5 && dx <= 5 && dz >= -5 && dz <= 5 && grid[dx + 5][dz + 5];
    }

    /** Every second. */
    public static void tick(ServerPlayer player, HauntData data, int stage, long now) {
        if (Him.tier(player) != Him.Tier.HOSTILE || stage < 1 || data.beloved || HisHeart.spares(data)) return; // (the one he's obsessed with, he never harms)
        if (!eligible(player, data, now)) return;
        if (data.nextTear == 0) {
            data.nextTear = now + HauntData.DAY * FacelessConfig.rarity(); // he's only just started hating you
            return;
        }
        if (now < data.nextTear || !player.serverLevel().isNight()) return;
        RandomSource r = player.getRandom();
        boolean witness = witness(player) != null;
        // With a friend nearby looking the other way: soon. Alone: rarely, some time in the night.
        // Hunted, he doesn't wait so long for his moment; marked, hardly at all.
        Him.Standing standing = Him.standing(data);
        int patience = standing == Him.Standing.MARKED ? 4 : standing == Him.Standing.HUNTED ? 2 : 1;
        if (Company.straggler(player)) patience = Math.max(patience, 3); // (fallen behind the others: that's the one)
        if (data.hearing == 0 && r.nextInt((witness ? 30 : 600) / patience) != 0) return;
        if (data.hearing > now) return; // (he's behind them, listening)
        // What they've put round themselves (see Wards) turns him away, once or twice: it costs most of the ward, and he's
        // back the night after.
        // Someone's looking right at them (see Company): not now.
        if (Company.watched(player)) return;
        boolean shrine = com.faceless.world.Wards.sanctuary(player.serverLevel(), player.blockPosition());
        if (com.faceless.world.Wards.turnAway(player.serverLevel(), player.blockPosition(), true)) {
            if (shrine) HauntManager.spawnSighting(player, 3, true); // he can't come in. he waits, just outside, where they can see
            data.nextTear = now + HauntData.DAY * FacelessConfig.rarity() / 2L;
            player.serverLevel().playSound(null, player.blockPosition(), com.faceless.registry.ModSounds.TELEPORT.get(),
                    net.minecraft.sounds.SoundSource.HOSTILE, 0.5f, 0.6f);
            return;
        }
        // (again in two days; hunted, the next day; marked, every night)
        // (most times, they get to say something first)
        if (HisHeart.hearsFirst(player, data, now)) return;
        // now and then, instead: his tree, and they have to pull themselves off it (see Impaling)
        if (Impaling.wants(player) && Impaling.start(player)) {
            data.nextTear = now + HauntData.DAY * FacelessConfig.rarity() * 2L / Math.min(patience, 2) / (patience >= 4 ? 2 : 1);
            return;
        }
        if (tear(player)) data.nextTear = now + HauntData.DAY * FacelessConfig.rarity() * 2L / Math.min(patience, 2) / (patience >= 4 ? 2 : 1);
    }

    private static boolean eligible(ServerPlayer player, HauntData data, long now) {
        return player.level().dimension() == Level.OVERWORLD && !player.isCreative() && !player.isSpectator()
                && player.isAlive() && !data.proxy && !data.forest.active && !data.ending.stopsHaunting()
                && !Dread.resting(data, now) && !player.isSleeping();
    }

    /** A friend close by, facing away from you (so they hear it before they see it). */
    static ServerPlayer witness(ServerPlayer victim) {
        for (ServerPlayer other : victim.serverLevel().players()) {
            if (other == victim || other.isSpectator()) continue;
            double d = other.distanceTo(victim);
            if (d < 3 || d > 20) continue;
            Vec3 toVictim = victim.position().subtract(other.position()).normalize();
            if (other.getViewVector(1f).dot(toVictim) < 0.3) return other;
        }
        return null;
    }

    // ================================================================ the tearing, step by step

    /** One tearing in progress. */
    private static final class Tear {
        final ServerLevel level;
        final UUID victim;   // null for the demo
        final UUID skin;
        final Vec3 origin;   // their feet
        final float yaw;     // the way they were facing
        final Entity standIn; // the demo dummy, if any
        FacelessEntity him;
        RemainsEntity top, bottom; // (waist: top, legs; split: left, right; head: head, body)
        Kind kind;
        int t;

        Tear(ServerLevel level, UUID victim, UUID skin, Vec3 origin, float yaw, Entity standIn) {
            this.level = level;
            this.victim = victim;
            this.skin = skin;
            this.origin = origin;
            this.yaw = yaw;
            this.standIn = standIn;
        }
    }

    private static final List<Tear> ACTIVE = new ArrayList<>();
    /** Feet to the top of the head, as the body is drawn (1.5 to the neck, half a block of head). */
    private static final double HEAD_TOP = 2.001;

    // Timeline, in ticks.
    private static final int GRAB = TearCurve.GRAB;  // the halves take the victim's place, held by his tendrils
    private static final int PULL = TearCurve.PULL;  // he starts to pull, in heaves (until then they fight him)
    private static final int SNAP = TearCurve.SNAP;  // they come apart
    private static final int GONE = TearCurve.GONE;  // and he's gone

    /** He comes up behind you, takes hold of you with his tendrils, and slowly tears you in half (also /faceless tear). */
    public static boolean tear(ServerPlayer victim) {
        return tear(victim, null);
    }

    /** The same, a particular way (null: any). */
    public static boolean tear(ServerPlayer victim, Kind kind) {
        for (Tear t : ACTIVE) if (victim.getUUID().equals(t.victim)) return false;
        Tear tear = new Tear(victim.serverLevel(), victim.getUUID(), victim.getUUID(), victim.position(), victim.getYRot(), null);
        tear.kind = pick(tear.level, kind);
        if (!begin(tear, victim)) return false;
        // (no jumpscare: it just goes dark, and they hear the rest)
        victim.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, SNAP + 20, 0, false, false, false));
        return true;
    }

    /**
     * Op test: the whole thing, staged on a stand-in wearing your skin a few blocks in front of you,
     * so you can watch it the way a friend would. Nobody dies.
     */
    public static boolean demo(ServerPlayer viewer, Kind kind) {
        ServerLevel level = viewer.serverLevel();
        Kind k = pick(level, kind); // chosen now: the stand-in is turned to suit it
        Vec3 look = viewer.getViewVector(1f).multiply(1, 0, 1).normalize();
        Vec3 at = viewer.position().add(look.scale(5));
        var dummy = ModEntities.DOPPELGANGER.get().create(level);
        if (dummy == null) return false;
        // Side-on to you, so you see it all (facing you, for a split down the middle); he comes up behind it.
        float facing = viewer.getYRot() + (k == Kind.SPLIT ? 180f : 90f);
        dummy.moveTo(at.x, viewer.getY(), at.z, facing, 0f);
        dummy.setYHeadRot(facing);
        dummy.setYBodyRot(facing);
        dummy.init(viewer, viewer);
        dummy.setCustomName(null);
        dummy.setDemo(true);
        level.addFreshEntity(dummy);
        Correspondence.later(viewer, 40, p -> {
            Tear tear = new Tear(level, null, p.getUUID(), new Vec3(at.x, p.getY(), at.z), facing, dummy);
            tear.kind = k;
            if (!begin(tear, p)) dummy.discard();
        });
        return true;
    }

    /** Which way: the one asked for, or any. */
    private static Kind pick(ServerLevel level, Kind kind) {
        return kind != null ? kind : Kind.values()[level.random.nextInt(Kind.values().length)];
    }

    /** A closed world takes its tearings with it (the list outlives the server; the next world must not step a dead one). */
    public static void onServerStopping(net.neoforged.neoforge.event.server.ServerStoppingEvent event) {
        for (Tear tear : ACTIVE) {
            if (tear.him != null) tear.him.discard();
            if (tear.top != null) tear.top.discard();
            if (tear.bottom != null) tear.bottom.discard();
            if (tear.standIn != null) tear.standIn.discard();
            ServerPlayer v = tear.victim == null ? null : event.getServer().getPlayerList().getPlayer(tear.victim);
            if (v != null) v.setInvisible(false);
        }
        ACTIVE.clear();
    }

    private static boolean begin(Tear tear, ServerPlayer anchor) {
        FacelessEntity him = ModEntities.FACELESS.get().create(tear.level);
        if (him == null) return false;
        Vec3 forward = Vec3.directionFromRotation(0f, tear.yaw);
        him.moveTo(tear.origin.x - forward.x * 1.1, tear.origin.y, tear.origin.z - forward.z * 1.1, tear.yaw, 0f);
        him.setYHeadRot(tear.yaw);
        him.setYBodyRot(tear.yaw);
        him.init(anchor, 3);
        him.setExecutioner(true); // everyone sees this one
        tear.level.addFreshEntity(him);
        tear.him = him;
        tear.level.playSound(null, him.getX(), him.getY() + 2, him.getZ(), ModSounds.TENDRIL_LASH.get(), SoundSource.HOSTILE, 2f, 0.7f);
        ACTIVE.add(tear);
        return true;
    }

    public static void onServerTick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
        if (ACTIVE.isEmpty()) return;
        for (Iterator<Tear> it = ACTIVE.iterator(); it.hasNext(); ) {
            Tear tear = it.next();
            if (step(tear)) it.remove();
        }
    }

    /** One tick of a tearing. True when it's over. */
    private static boolean step(Tear tear) {
        int t = tear.t++;
        ServerLevel level = tear.level;
        RandomSource r = level.random;
        ServerPlayer victim = tear.victim == null ? null : level.getServer().getPlayerList().getPlayer(tear.victim);
        boolean gone = tear.victim != null && (victim == null || !victim.isAlive() || victim.level() != level);
        if (gone && t < SNAP) t = tear.t = SNAP; // they got away somehow (left the game): finish it anyway

        // Held fast: no moving, no turning away.
        if (victim != null && t < SNAP) {
            victim.teleportTo(tear.origin.x, tear.origin.y, tear.origin.z);
            victim.setDeltaMovement(Vec3.ZERO);
        }

        Vec3 waist = tear.origin.add(0, 0.75, 0);
        Vec3 fwd = Vec3.directionFromRotation(0f, tear.yaw);
        Vec3 left = new Vec3(fwd.z, 0, -fwd.x); // the victim's left
        if (t == GRAB) {
            if (victim != null) victim.setInvisible(true);
            if (tear.standIn != null) tear.standIn.discard();
            switch (tear.kind) {
                case WAIST -> {
                    tear.top = half(level, tear.skin, RemainsEntity.Part.TOP, waist, tear.yaw);
                    tear.bottom = half(level, tear.skin, RemainsEntity.Part.BOTTOM, waist, tear.yaw);
                }
                case SPLIT -> {
                    tear.top = half(level, tear.skin, RemainsEntity.Part.LEFT, tear.origin, tear.yaw);
                    tear.bottom = half(level, tear.skin, RemainsEntity.Part.RIGHT, tear.origin, tear.yaw);
                }
                case HEAD -> {
                    tear.top = half(level, tear.skin, RemainsEntity.Part.HEAD, tear.origin.add(0, 1.5, 0), tear.yaw);
                    tear.bottom = half(level, tear.skin, RemainsEntity.Part.BODY, tear.origin, tear.yaw);
                }
            }
            if (tear.top != null && tear.bottom != null) {
                // Held before they're added, so everyone sees them held from the first frame.
                tear.top.hold(tear.bottom);
                tear.bottom.hold(null);
                level.addFreshEntity(tear.top);
                level.addFreshEntity(tear.bottom);
                if (tear.him != null) tear.him.grab(tear.top, tear.bottom);
            } else {
                tear.top = tear.bottom = null;
            }
            level.playSound(null, waist.x, waist.y, waist.z, ModSounds.TENDRIL_LASH.get(), SoundSource.HOSTILE, 2f, 0.6f);
        }
        if (t >= GRAB && t < SNAP && tear.top != null && tear.bottom != null) {
            // It comes in heaves (see TearCurve): hauled, holding, hauled further. What's being dragged down lags what's
            // being lifted by a moment, and he wrenches the two against each other as he pulls. (The tremble is drawn
            // on each player's own side, every frame: see client/RemainsPose.)
            double p = TearCurve.stretch(t), low = TearCurve.stretch(t - 2f);
            float strain = TearCurve.strain(t);
            double rise = TearCurve.lift(t);
            float wrench = (float) (9 * p + 3 * strain);
            Vec3 back = fwd.scale(-1);
            switch (tear.kind) {
                case WAIST -> {
                    // The top half up and bent back over his hands; the legs dragged down by the tendrils.
                    double lift = rise * 0.55;
                    tear.top.moveTo(waist.x - back.x * 0.08 * p, waist.y + lift + 0.7 * p, waist.z - back.z * 0.08 * p, tear.yaw + wrench, 0f);
                    tear.top.setTilt((float) (24 * p + 5 * strain));
                    tear.bottom.moveTo(waist.x - back.x * 0.08 * low, waist.y + lift - 0.45 * low, waist.z - back.z * 0.08 * low,
                            tear.yaw - wrench * 0.8f, 0f);
                    tear.bottom.setTilt((float) (-14 * low));
                }
                case SPLIT -> {
                    // Legs first: held up by the shoulders, the legs are dragged apart, so it tears from the
                    // crotch upward; each half swings out around the top of its head, and the head splits last.
                    // (Each piece is drawn turning about its feet, so the feet are placed where that swing puts them.)
                    double lift = rise * 0.6;
                    Vec3 headTop = tear.origin.add(0, HEAD_TOP + lift, 0);
                    double swing = Math.toRadians(28 * p + 2.5 * strain);
                    double apart = 0.2 * Mth.clamp((p - 0.7) / 0.3, 0, 1);
                    Vec3 hl = headTop.add(left.scale(apart)), hr = headTop.add(left.scale(-apart));
                    Vec3 fl = hl.add(left.scale(HEAD_TOP * Math.sin(swing))).add(0, -HEAD_TOP * Math.cos(swing), 0);
                    Vec3 fr = hr.add(left.scale(-HEAD_TOP * Math.sin(swing))).add(0, -HEAD_TOP * Math.cos(swing), 0);
                    tear.top.moveTo(fl.x, fl.y, fl.z, tear.yaw, 0f);
                    tear.bottom.moveTo(fr.x, fr.y, fr.z, tear.yaw, 0f);
                    // a sideways lean: positive tips a piece toward the victim's left, so the left half leans in (negative)
                    tear.top.setTilt((float) -Math.toDegrees(swing));
                    tear.bottom.setTilt((float) Math.toDegrees(swing));
                }
                case HEAD -> {
                    // The head pulled up and back and twisted round, the spine coming out after it; the body held down.
                    double lift = rise * 0.35;
                    Vec3 neck = tear.origin.add(0, 1.5 + lift, 0);
                    tear.top.moveTo(neck.x + back.x * 0.15 * p, neck.y + 0.8 * p, neck.z + back.z * 0.15 * p, tear.yaw + wrench * 2.2f, 0f);
                    tear.top.setTilt((float) (24 * p + 6 * strain));
                    tear.bottom.moveTo(tear.origin.x, tear.origin.y + lift - 0.2 * low, tear.origin.z, tear.yaw - wrench * 0.4f, 0f);
                    tear.bottom.setTilt((float) (-6 * low));
                }
            }
            tear.top.setStrain(strain);
            tear.bottom.setStrain(strain);
            if (t == PULL) {
                level.playSound(null, waist.x, waist.y + 0.5, waist.z, ModSounds.TEAR.get(), SoundSource.HOSTILE, 3f, 0.8f);
            }
            // The blood spreads from the cut only as it opens.
            float soaked = (float) Mth.clamp((p - 0.1) / 0.9, 0, 0.92); // (from when the gap is visibly open)
            tear.top.setBlood(soaked);
            tear.bottom.setBlood(soaked);
            if (t > PULL) {
                // Bleeding from the widening gap, more and more.
                Vec3 gap = tear.top.position().add(tear.bottom.position()).scale(0.5);
                if (tear.kind == Kind.SPLIT) gap = gap.add(0, 0.75 + 1.1 * p, 0); // the tear climbs from the crotch
                if (tear.kind == Kind.HEAD) gap = tear.top.position().add(tear.bottom.position().add(0, 1.5, 0)).scale(0.5);
                level.sendParticles(DRIP, gap.x, gap.y, gap.z, 1 + (int) (3 * p), tear.kind == Kind.SPLIT ? 0.05 : 0.15,
                        tear.kind == Kind.SPLIT ? 0.5 : 0.05, 0.15, 0.0);
                if (p > 0.6 && r.nextInt(3) == 0) {
                    level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.REDSTONE_BLOCK.defaultBlockState()),
                            gap.x, gap.y, gap.z, 2, 0.08, 0.05, 0.08, 0.02);
                }
                // and it pours onto the ground beneath them
                if (t % 12 == 0) {
                    var blood = ModBlocks.BLOOD.get().defaultBlockState();
                    stain(level, (int) Math.floor(tear.origin.x + r.nextGaussian() * 0.6), tear.origin.y,
                            (int) Math.floor(tear.origin.z + r.nextGaussian() * 0.6), r, blood, BloodBlock.SPRAY,
                            net.minecraft.core.Direction.from2DDataValue(r.nextInt(4)));
                }
            }
        }
        if (t == SNAP) {
            Vec3 at = tear.top != null ? tear.top.position().add(tear.bottom.position()).scale(0.5) : waist;
            if (tear.kind == Kind.SPLIT) at = at.add(0, 1.0, 0);
            gore(level, new Vec3(tear.origin.x, tear.origin.y, tear.origin.z), at, tear.yaw, r);
            if (tear.top != null) {
                tear.top.setBlood(1f);
                tear.top.release();
            }
            if (tear.bottom != null) {
                tear.bottom.setBlood(1f);
                tear.bottom.release();
            }
            if (tear.top != null && tear.bottom != null) {
                switch (tear.kind) {
                    // Everything he was pulling against is suddenly not there: they spring apart.
                    case WAIST -> {
                        tear.top.setDeltaMovement(fwd.scale(0.2).add(0, 0.24, 0));
                        tear.bottom.setDeltaMovement(fwd.scale(-0.07).add(0, -0.18, 0));
                    }
                    case SPLIT -> {
                        tear.top.setDeltaMovement(left.scale(0.26).add(0, 0.1, 0));
                        tear.bottom.setDeltaMovement(left.scale(-0.26).add(0, 0.1, 0));
                    }
                    case HEAD -> {
                        // The head comes away up in his hands, spine and all, and he lets it fall; the body folds forward.
                        tear.top.setDeltaMovement(fwd.scale(-0.05).add(0, 0.2, 0));
                        tear.bottom.setDeltaMovement(fwd.scale(0.05).add(0, -0.1, 0));
                    }
                }
            }
            if (tear.him != null) tear.him.grab(null, null);
            if (victim != null && victim.isAlive()) {
                victim.setInvisible(true); // no ordinary death: the pieces are what's left
                var type = tear.kind == Kind.HEAD ? BEHEADED : TORN;
                DamageSource torn = new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(type));
                victim.hurt(torn, Float.MAX_VALUE);
                if (victim.isAlive()) victim.setInvisible(false);
            }
        }
        if (t > SNAP && t < GONE && tear.top != null && tear.bottom != null) {
            // What's left pumps out of them, in beats, weaker each time.
            int since = t - SNAP;
            if (since % 9 == 3 && since < 34) {
                int much = 26 - since / 2;
                for (RemainsEntity piece : new RemainsEntity[] {tear.top, tear.bottom}) {
                    if (piece.part() == RemainsEntity.Part.HEAD) continue;
                    Vec3 cut = piece.position().add(0, piece.part() == RemainsEntity.Part.BODY ? 0.3 : 0.15, 0);
                    level.sendParticles(BLOOD, cut.x, cut.y, cut.z, much, 0.12, 0.08, 0.12, 0.09);
                    level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.REDSTONE_BLOCK.defaultBlockState()),
                            cut.x, cut.y, cut.z, much / 3, 0.1, 0.05, 0.1, 0.12);
                }
            }
        }
        if (t >= GONE) {
            if (tear.him != null) tear.him.discard();
            if (victim != null && victim.isAlive()) victim.setInvisible(false);
            return true;
        }
        return false;
    }

    /** One piece of them (not yet in the world). */
    private static RemainsEntity half(ServerLevel level, UUID skin, RemainsEntity.Part part, Vec3 at, float yaw) {
        RemainsEntity half = ModEntities.REMAINS.get().create(level);
        if (half == null) return null;
        half.setup(skin, part);
        half.moveTo(at.x, at.y, at.z, yaw, 0f);
        return half;
    }

    /** The moment they come apart: a burst of blood, a pool beneath, and spray thrown forward. */
    private static void gore(ServerLevel level, Vec3 feet, Vec3 tearPoint, float yaw, RandomSource r) {
        Vec3 away = Vec3.directionFromRotation(0f, yaw);
        Vec3 at = feet;
        level.sendParticles(BLOOD, tearPoint.x, tearPoint.y, tearPoint.z, 80, 0.25, 0.3, 0.25, 0.12);
        level.sendParticles(DARK_BLOOD, at.x + away.x * 1.2, at.y + 0.4, at.z + away.z * 1.2, 40, 0.8, 0.3, 0.8, 0.08);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.REDSTONE_BLOCK.defaultBlockState()),
                tearPoint.x, tearPoint.y, tearPoint.z, 35, 0.2, 0.2, 0.2, 0.25);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.NETHER_WART_BLOCK.defaultBlockState()),
                tearPoint.x, tearPoint.y, tearPoint.z, 25, 0.2, 0.2, 0.2, 0.2);

        // A big pool where it happened (soaked through in the middle, ragged at the edges), then spray thrown forward.
        var blood = ModBlocks.BLOOD.get().defaultBlockState();
        double heading = Math.atan2(away.z, away.x);
        int bx = (int) Math.floor(at.x), bz = (int) Math.floor(at.z);
        double size = 1.6 + r.nextDouble() * 0.7;
        boolean[][] soaked = new boolean[11][11];
        for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -5; dz <= 5; dz++) {
                // stretched the way they were thrown, with a ragged outline
                double along = dx * Math.cos(heading) + dz * Math.sin(heading);
                double across = -dx * Math.sin(heading) + dz * Math.cos(heading);
                double d = Math.sqrt(Math.pow((along - 0.4) / 1.4, 2) + across * across) + r.nextDouble() * 1.1 - 0.3;
                soaked[dx + 5][dz + 5] = d < size;
            }
        }
        // No dry holes inside the pool: fill any spot that's mostly surrounded by it.
        for (int pass = 0; pass < 2; pass++) {
            for (int dx = -4; dx <= 4; dx++) {
                for (int dz = -4; dz <= 4; dz++) {
                    int n = 0;
                    for (net.minecraft.core.Direction dir : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                        if (in(soaked, dx + dir.getStepX(), dz + dir.getStepZ())) n++;
                    }
                    if (n >= 3) soaked[dx + 5][dz + 5] = true;
                }
            }
        }
        for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -5; dz <= 5; dz++) {
                if (soaked[dx + 5][dz + 5]) {
                    stain(level, bx + dx, at.y, bz + dz, r, blood, BloodBlock.SOAKED, net.minecraft.core.Direction.NORTH);
                    continue;
                }
                // An edge faces the pool next to it; a corner faces the pool diagonal to it.
                net.minecraft.core.Direction side = null;
                for (net.minecraft.core.Direction dir : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                    if (in(soaked, dx + dir.getStepX(), dz + dir.getStepZ())) side = dir;
                }
                if (side != null) {
                    stain(level, bx + dx, at.y, bz + dz, r, blood, BloodBlock.EDGE, side);
                    continue;
                }
                // corner pieces: the soaked tile is diagonal; facing names the corner (north = north-west, clockwise)
                if (in(soaked, dx - 1, dz - 1)) stain(level, bx + dx, at.y, bz + dz, r, blood, BloodBlock.CORNER, net.minecraft.core.Direction.NORTH);
                else if (in(soaked, dx + 1, dz - 1)) stain(level, bx + dx, at.y, bz + dz, r, blood, BloodBlock.CORNER, net.minecraft.core.Direction.EAST);
                else if (in(soaked, dx + 1, dz + 1)) stain(level, bx + dx, at.y, bz + dz, r, blood, BloodBlock.CORNER, net.minecraft.core.Direction.SOUTH);
                else if (in(soaked, dx - 1, dz + 1)) stain(level, bx + dx, at.y, bz + dz, r, blood, BloodBlock.CORNER, net.minecraft.core.Direction.WEST);
            }
        }
        net.minecraft.core.Direction flight = net.minecraft.core.Direction.fromYRot(yaw);
        for (int i = 0; i < 12; i++) {
            double d = size * 1.4 + 1.5 + r.nextDouble() * 3.0;
            double a = heading + r.nextGaussian() * 0.6;
            stain(level, (int) Math.floor(at.x + Math.cos(a) * d), at.y, (int) Math.floor(at.z + Math.sin(a) * d), r, blood,
                    BloodBlock.SPRAY, flight);
        }

    }
}
