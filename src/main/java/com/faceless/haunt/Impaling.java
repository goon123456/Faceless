package com.faceless.haunt;

import com.faceless.Faceless;
import com.faceless.config.FacelessConfig;
import com.faceless.death.ImpaleWay;
import com.faceless.entity.CorpseEntity;
import com.faceless.network.ImpalePayload;
import com.faceless.network.JumpscarePayload;
import com.faceless.network.Net;
import com.faceless.world.SpindlyTree;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * When he truly hates you (and only rarely): his jumpscare, and then nothing. The screen goes black and everything's
 * gone, even your hotbar; something heavy is dragged over the ground; a wet sound; red at the edges of your eyes; and
 * slowly you can see again. You're run through on the low branch of the nearest of his trees to where he took you,
 * feet off the ground (if he has no trees anywhere yet, one grows there and then).
 *
 * <p>Pull yourself free: four tries (client/ImpaleScreen, a timing bar whose mark narrows each time). Every miss tears
 * you further; the fourth is the last. Get free and you drop to the foot of the tree, hurt and bleeding, your things
 * still on you. Don't, and you stay on the branch like the others he's left there, your things in your body.
 */
public final class Impaling {
    private Impaling() {}

    public static final ResourceKey<DamageType> IMPALED = ResourceKey.create(Registries.DAMAGE_TYPE, Faceless.id("impaled"));
    public static final int TRIES = 4;
    /** Ticks from the start: black (and the dragging) until the branch; the fade back; the first try. */
    private static final int STAB = 75, TRY_AT = 150, GIVE_UP = 20 * 40, STAKE_DEATH = 280;

    private static final class Pin {
        final SpindlyTree.Grown tree;
        final Level level;
        /** How they're on it; the branch block it's at (see hangAt); which way it points out; branches still through them. */
        final ImpaleWay way;
        final BlockPos anchor;
        final Direction dir;
        int left;
        int age, tries;
        int waitTry = -1, lastTry;
        Pin(SpindlyTree.Grown tree, Level level, ImpaleWay way, BlockPos anchor, Direction dir) {
            this.tree = tree;
            this.level = level;
            this.way = way;
            this.anchor = anchor;
            this.dir = dir;
            this.left = way.count();
            this.tries = way.tries();
        }
    }

    private static final Map<UUID, Pin> PINS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST = new ConcurrentHashMap<>();

    /** Is {@code player} on one of his branches right now? */
    public static boolean pinned(ServerPlayer player) {
        return PINS.containsKey(player.getUUID());
    }

    /**
     * His jumpscare for {@code player}: if he hates them, now and then (at most every couple of days), this instead.
     * Use wherever he'd jumpscare someone.
     */
    public static void jumpscare(ServerPlayer player, int strength) {
        if (wants(player) && start(player)) return;
        Net.send(player, JumpscarePayload.now(strength)); // (it's for something they've just done: it doesn't wait)
    }

    /** Would he do this to them now, instead of what he'd otherwise do? (Hates them; overworld; not too lately; one time in three.) */
    public static boolean wants(ServerPlayer player) {
        if (player.isCreative() || player.isSpectator() || player.level().dimension() != Level.OVERWORLD || pinned(player)) return false;
        if (Him.tier(player) != Him.Tier.HOSTILE) return false;
        long now = player.getServer().overworld().getGameTime();
        long last = LAST.getOrDefault(player.getUUID(), -HauntData.DAY * 10);
        if (now - last < HauntData.DAY * 2L * FacelessConfig.rarity() / Math.max(1, FacelessConfig.pace())) return false;
        return player.getRandom().nextInt(3) == 0;
    }

    /** Starts it, some way or other (see ImpaleWay). */
    public static boolean start(ServerPlayer player) {
        return start(player, null);
    }

    /** Which way, mostly: through the chest the most, the stake (no getting off it) the least. */
    private static ImpaleWay pick(net.minecraft.util.RandomSource r) {
        int n = r.nextInt(100);
        return n < 30 ? ImpaleWay.CHEST : n < 50 ? ImpaleWay.CROWN : n < 70 ? ImpaleWay.BACK : n < 88 ? ImpaleWay.THROAT : ImpaleWay.STAKE;
    }

    /** Starts it ({@code way}, or any): onto the nearest of his trees (one grows if he has none), and they're on it. False if there's nowhere. */
    public static boolean start(ServerPlayer player, @Nullable ImpaleWay way) {
        ServerLevel level = player.serverLevel();
        // the nearest of his trees to where he took them (one with its low branch free)
        var r = player.getRandom();
        if (way == null) way = pick(r);
        // (one with the room for it, if there's one near; else any)
        SpindlyTree.Grown tree = nearestTree(level, player.blockPosition(), way, r);
        if (tree == null) tree = nearestTree(level, player.blockPosition());
        // (none of his trees anywhere yet: one grows, there and then)
        for (int i = 0; i < 40 && tree == null; i++) {
            double a = r.nextDouble() * Math.PI * 2, far = 6 + r.nextDouble() * 18;
            int x = (int) Math.floor(player.getX() + Math.cos(a) * far), z = (int) Math.floor(player.getZ() + Math.sin(a) * far);
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (Math.abs(y - player.getBlockY()) > 10) continue;
            tree = SpindlyTree.grow(level, new BlockPos(x, y, z), r, true);
        }
        if (tree == null) return false;
        com.faceless.world.SpindlyTrees.remember(level, tree.base());
        Pin pin = place(level, tree, way, r);
        Faceless.LOGGER.debug("Impaling {}: wanted {}, got {} at {} facing {}", player.getName().getString(), way, pin.way, pin.anchor, pin.dir);
        PINS.put(player.getUUID(), pin);
        LAST.put(player.getUUID(), player.getServer().overworld().getGameTime());
        Net.send(player, new JumpscarePayload(5));
        Net.send(player, new ImpalePayload(ImpalePayload.START, pin.tries, 0f, pin.way.ordinal(), pin.left));
        player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 60, 0, false, false));
        com.faceless.ai.Events.note(player, "impaled", "you ran them through on one of your trees and left them there to pull themselves off");
        return true;
    }

    /**
     * The nearest of his trees to {@code from} whose low branch (the one straight out from the trunk, a body's height
     * up) is there and has nobody on it already; null if he has none.
     */
    @Nullable
    static SpindlyTree.Grown nearestTree(ServerLevel level, BlockPos from) {
        return nearestTree(level, from, ImpaleWay.CHEST, null);
    }

    /** As above, one where there's the room to put someone on it {@code way}. */
    @Nullable
    static SpindlyTree.Grown nearestTree(ServerLevel level, BlockPos from, ImpaleWay way, @Nullable net.minecraft.util.RandomSource r) {
        java.util.List<BlockPos> tried = new java.util.ArrayList<>();
        for (int n = 0; n < 24; n++) {
            BlockPos base = nearestExcept(level, from, tried);
            if (base == null) return null;
            tried.add(base);
            level.getChunk(base); // (load it: it may be a long way off)
            for (int up = 1; up <= 5; up++) {
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    BlockPos near = base.above(up).relative(d), tip = base.above(up).relative(d, 2);
                    if (!level.getBlockState(near).is(com.faceless.registry.ModBlocks.SPINDLY_BRANCH.get())
                            || !level.getBlockState(tip).is(com.faceless.registry.ModBlocks.SPINDLY_BRANCH.get())) continue;
                    if (!level.getBlockState(tip.relative(d)).isAir() || !level.getBlockState(tip.relative(d).below()).isAir()) continue;
                    if (!free(level, tip)) continue;
                    SpindlyTree.Grown tree = new SpindlyTree.Grown(base, tip, d, 0, java.util.List.of());
                    if (way != ImpaleWay.CHEST && r != null && place(level, tree, way, r).way != way) continue;
                    return tree;
                }
            }
        }
        return null;
    }

    @Nullable
    private static BlockPos nearestExcept(ServerLevel level, BlockPos from, java.util.List<BlockPos> not) {
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        for (BlockPos b : com.faceless.world.SpindlyTrees.all(level)) {
            if (not.contains(b)) continue;
            double d = b.distSqr(from);
            if (d < bestD) {
                bestD = d;
                best = b;
            }
        }
        return best;
    }

    /**
     * Where on {@code tree} they go, {@code way} (or, if there isn't the room for that, through the chest on the low
     * branch): the branch block it's at, and which way it points.
     */
    private static Pin place(ServerLevel level, SpindlyTree.Grown tree, ImpaleWay way, net.minecraft.util.RandomSource r) {
        BlockPos tip = tree.impale();
        Direction out = tree.out();
        switch (way) {
            case CROWN -> {
                var perch = SpindlyTree.crownPerch(level, tree.base(), r, b -> free(level, b));
                if (perch != null) return new Pin(tree, level, way, perch.branch(), perch.out());
            }
            case STAKE -> {
                if (air(level, tip.relative(out), tip.relative(out).above(), tip.relative(out).above(2))) return new Pin(tree, level, way, tip, out);
            }
            case BACK -> {
                if (air(level, tip.relative(out), tip.relative(out, 2), tip.relative(out).above())) return new Pin(tree, level, way, tip, out);
            }
            case THROAT -> {
                BlockPos near = tip.relative(out.getOpposite());
                if (air(level, near.below())) return new Pin(tree, level, way, near, out);
            }
            default -> {}
        }
        return new Pin(tree, level, ImpaleWay.CHEST, tip, out);
    }

    /** Nobody's on the branch at {@code at} (or near enough to be in the way): not one of his bodies, and nobody still alive on it. */
    private static boolean free(ServerLevel level, BlockPos at) {
        if (!level.getEntitiesOfClass(CorpseEntity.class, new net.minecraft.world.phys.AABB(at).inflate(1.5)).isEmpty()) return false;
        for (Pin pin : PINS.values()) if (pin.level == level && pin.anchor.closerThan(at, 2.5)) return false;
        return true;
    }

    private static boolean air(ServerLevel level, BlockPos... at) {
        for (BlockPos p : at) if (!level.getBlockState(p).isAir()) return false;
        return true;
    }

    /**
     * Where they hang (their feet), by how: off the end of the branch, it through their chest (run onto the point, not
     * into the wood); sat on its upturned point; laid face up over its end (their eyes where their head hangs off the
     * far side: see client/ImpalePose); against the trunk under it, it through their neck.
     */
    private static Vec3 hangAt(Pin pin) {
        BlockPos b = pin.anchor;
        Vec3 c = Vec3.atCenterOf(b), out = Vec3.atLowerCornerOf(pin.dir.getNormal());
        double o = pin.way.feetOut();
        return new Vec3(c.x + out.x * o, b.getY() + pin.way.feetUp(), c.z + out.z * o);
    }

    /** Which way they face on it (their feet's way, laid on their back), and how far down they're looking. */
    private static float yawOf(Pin pin) {
        return (pin.way == ImpaleWay.BACK ? pin.dir.getOpposite() : pin.dir).toYRot();
    }

    private static float pitchOf(Pin pin) {
        return switch (pin.way) {
            case STAKE -> 62f;
            case BACK -> 28f;
            case THROAT -> 30f;
            default -> 32f;
        };
    }

    public static void onServerTick(ServerTickEvent.Post event) {
        if (PINS.isEmpty()) return;
        for (var it = PINS.entrySet().iterator(); it.hasNext();) {
            var e = it.next();
            ServerPlayer p = event.getServer().getPlayerList().getPlayer(e.getKey());
            Pin pin = e.getValue();
            if (p == null || !p.isAlive() || p.level() != pin.level) {
                if (p != null) {
                    seen(p, false);
                    p.setForcedPose(null);
                }
                it.remove();
                continue;
            }
            tick(p, pin);
        }
    }

    private static void tick(ServerPlayer p, Pin pin) {
        pin.age++;
        Vec3 at = hangAt(pin);
        // held there: on the branch, not moving
        if (pin.age >= 40) {
            float yaw = yawOf(pin);
            if (pin.age == 40) p.teleportTo(p.serverLevel(), at.x, at.y, at.z, yaw, pitchOf(pin)); // (looking at it)
            else if (p.position().distanceToSqr(at) > 0.01) p.teleportTo(p.serverLevel(), at.x, at.y, at.z, yaw, p.getXRot());
            if (pin.age == 41 || pin.age % 100 == 0) seen(p, true); // (and again now and then, for anyone who's come near since)
            p.setYBodyRot(yaw);
            if (pin.age == 40) {
                p.setYHeadRot(yaw);
                // upright as they're held (in amongst the wood, the game would have them crawling)
                p.setForcedPose(net.minecraft.world.entity.Pose.STANDING);
            }
            p.setDeltaMovement(Vec3.ZERO);
            p.fallDistance = 0;
        }
        if (pin.age == STAB) {
            // the branch goes through
            hurtTo(p, Math.max(4f, p.getHealth() * 0.6f));
            com.faceless.death.Bleeding.spray(p.serverLevel(), p.position().add(0, 1.3, 0), Vec3.directionFromRotation(0, pin.dir.toYRot()), 20, p.getRandom());
        }
        if (pin.age > STAB && pin.age % 30 == 0) com.faceless.death.Bleeding.drip(p.serverLevel(), p.position().add(0, 0.9, 0), p.getRandom());
        // through the throat: you can't breathe, and it's getting worse
        if (pin.way == ImpaleWay.THROAT && pin.age > STAB && pin.age % 60 == 0 && p.getHealth() > 1f) hurtTo(p, p.getHealth() - 1f);
        // on the stake there's no getting off: a little while, and then it's over
        if (pin.way == ImpaleWay.STAKE) {
            if (pin.age == STAKE_DEATH) die(p);
            return;
        }
        if (pin.age == TRY_AT || (pin.waitTry > 0 && pin.age == pin.waitTry)) {
            pin.waitTry = -1;
            pin.lastTry = pin.age;
            Net.send(p, new ImpalePayload(ImpalePayload.TRY, pin.tries, zone(pin.tries) * pin.way.zoneScale(), pin.way.ordinal(), pin.left));
        }
        // (no answer for a long while: that's a miss)
        if (pin.lastTry > 0 && pin.waitTry < 0 && pin.age - pin.lastTry > GIVE_UP) attempt(p, false);
    }

    /** How wide the mark is, by tries left: narrower each time. */
    static float zone(int tries) {
        return switch (tries) {
            case 4 -> 0.20f;
            case 3 -> 0.15f;
            case 2 -> 0.11f;
            default -> 0.08f;
        };
    }

    /** Their try, from the timing bar. */
    public static void attempt(ServerPlayer p, boolean free) {
        Pin pin = PINS.get(p.getUUID());
        if (pin == null || pin.waitTry > 0 || pin.lastTry <= 0) return;
        if (free) {
            if (pin.left > 1) {
                // off one of them (up in the crown): the next
                pin.left--;
                p.level().playSound(null, p.blockPosition(), com.faceless.registry.ModSounds.IMPALE_STAB.get(), net.minecraft.sounds.SoundSource.PLAYERS, 0.5f, 0.7f);
                com.faceless.death.Bleeding.spray(p.serverLevel(), p.position().add(0, 0.9, 0), Vec3.directionFromRotation(0, pin.dir.toYRot()), 6, p.getRandom());
                seen(p, true);
                pin.waitTry = pin.age + 30;
                pin.lastTry = pin.age;
                return;
            }
            release(p, pin);
            return;
        }
        pin.tries--;
        p.level().playSound(null, p.blockPosition(), com.faceless.registry.ModSounds.IMPALE_STAB.get(), net.minecraft.sounds.SoundSource.PLAYERS, 0.6f, 1.15f);
        com.faceless.death.Bleeding.spray(p.serverLevel(), p.position().add(0, 1.3, 0), Vec3.directionFromRotation(0, pin.dir.toYRot()), 8, p.getRandom());
        if (pin.tries <= 0) {
            die(p);
            return;
        }
        // each miss tears you further: a third of what's left, more each time
        hurtTo(p, Math.max(1f, p.getHealth() * (pin.tries / (pin.tries + 1.4f))));
        pin.waitTry = pin.age + 30;
        pin.lastTry = pin.age;
    }

    /** The last of it. */
    private static void die(ServerPlayer p) {
        DamageSource s = new DamageSource(p.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(IMPALED));
        p.hurt(s, Float.MAX_VALUE);
        if (!p.isAlive()) return; // (the body: see bodyOnBranch, called from Corpses)
        p.setHealth(0f);
    }

    /** Tells everyone near that {@code p} is (or isn't) on a branch, and how: they see it through them. */
    private static void seen(ServerPlayer p, boolean on) {
        Pin pin = PINS.get(p.getUUID());
        int way = pin == null ? 0 : pin.way.ordinal(), left = pin == null ? 1 : pin.left;
        for (ServerPlayer o : p.serverLevel().players()) {
            if (o.distanceToSqr(p) < 160 * 160) Net.send(o, new com.faceless.network.ImpaledPayload(p.getId(), on, way, left));
        }
    }

    private static void release(ServerPlayer p, Pin pin) {
        PINS.remove(p.getUUID());
        p.setForcedPose(null);
        seen(p, false);
        Net.send(p, new ImpalePayload(ImpalePayload.END, 0, 0f, 0, 0));
        // off the end of the branch, and down to the ground under it
        Direction out = pin.dir;
        Vec3 h = hangAt(pin).add(Vec3.atLowerCornerOf(out.getNormal()).scale(0.6));
        BlockPos b = BlockPos.containing(h);
        ServerLevel level = p.serverLevel();
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, b.getX(), b.getZ());
        p.teleportTo(level, b.getX() + 0.5, y, b.getZ() + 0.5, out.toYRot(), 20f);
        hurtTo(p, Math.min(p.getHealth(), 6f));
        level.playSound(null, p.blockPosition(), com.faceless.registry.ModSounds.IMPALE_STAB.get(), net.minecraft.sounds.SoundSource.PLAYERS, 0.8f, 0.8f);
        com.faceless.death.Bleeding.spray(level, p.position().add(0, 1.0, 0), Vec3.directionFromRotation(0, out.toYRot()), 14, p.getRandom());
        p.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 20 * 60, 1, false, false));
        p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 20 * 30, 1, false, false));
        p.addEffect(new MobEffectInstance(MobEffects.HUNGER, 20 * 40, 0, false, false));
        // bleeding: a little at a time for half a minute, never quite to death
        for (int i = 1; i <= 10; i++) {
            Correspondence.later(p, i * 60, q -> {
                if (q.getHealth() > 2f) hurtTo(q, q.getHealth() - 1f);
                com.faceless.death.Bleeding.drip(q.serverLevel(), q.position().add(0, 0.8, 0), q.getRandom());
            });
        }
        Him.whisper(p, p.getRandom().nextBoolean() ? "not yet, then." : "you'll be back on it.");
    }

    /** Takes them down to {@code health} (never up), as a wound, without the knock-back of a hit. */
    private static void hurtTo(ServerPlayer p, float health) {
        if (health >= p.getHealth()) return;
        p.setHealth(health);
        p.hurtMarked = false;
        p.level().broadcastEntityEvent(p, (byte) 2); // (the red flash of a hurt)
    }

    /**
     * They died on the branch: their body stays on it, like his others, their things in it (Corpses does the rest).
     * Called from Corpses.onDeath with the body it's made. True if it was this.
     */
    public static boolean bodyOnBranch(ServerPlayer dead, CorpseEntity body) {
        Pin pin = PINS.remove(dead.getUUID());
        if (pin == null) return false;
        dead.setForcedPose(null);
        seen(dead, false);
        Net.send(dead, new ImpalePayload(ImpalePayload.END, 0, 0f, 0, 0));
        body.setLie(CorpseEntity.Lie.IMPALED);
        body.setWay(pin.way);
        body.setAnchor(pin.anchor);
        BlockPos at = pin.anchor;
        body.moveTo(at.getX() + 0.5, at.getY() - 0.7, at.getZ() + 0.5, pin.dir.toYRot(), 0f);
        return true;
    }

    public static void forget(UUID player) {
        PINS.remove(player);
    }
}
