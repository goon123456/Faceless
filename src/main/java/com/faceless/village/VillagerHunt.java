package com.faceless.village;

import com.faceless.config.FacelessConfig;
import com.faceless.haunt.Backstab;
import com.faceless.haunt.Correspondence;
import com.faceless.haunt.HauntData;
import com.faceless.haunt.HimMode;
import com.faceless.haunt.Torment;
import com.faceless.registry.ModAttachments;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * One of his villagers may, some nights, come for someone who lives in their village and isn't his:
 * walking to you whenever you're not looking, stock still the moment you look, and if they reach your
 * back unseen, the knife (the same scene as a player's backstab). People doing their work are spared.
 */
public final class VillagerHunt {
    private VillagerHunt() {}

    /** Who they're after, until when, and whether an admin sent them (then nothing else matters). */
    private record Hunt(UUID victim, long until, boolean forced) {}

    private static final Map<UUID, Hunt> HUNTS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> NEXT_TRY = new ConcurrentHashMap<>();

    public static boolean hunting(Villager v) {
        return HUNTS.containsKey(v.getUUID());
    }

    /** How likely, on a given night, that they go after someone (more with events closer together). */
    static float nightlyChance() {
        return Math.min(0.6f, 0.25f * 5f / FacelessConfig.rarity());
    }

    /** Someone they could go after: lives in their village, isn't his, and he's bold with them by now. */
    static boolean prey(ServerPlayer p, Villager v, long now) {
        HauntData d = p.getData(ModAttachments.HAUNT);
        if (!vulnerable(p, d)) return false;
        if (!Villagers.neighbour(p, v) || !Correspondence.hasShownHimself(d, now) || d.stage(now) < 2) return false;
        // the ones doing their work, or who have done it well, are spared
        return !v.getUUID().equals(d.vqFrom) && d.vqDone < 2;
    }

    private static boolean vulnerable(ServerPlayer p, HauntData d) {
        return p.isAlive() && !p.isSpectator() && !p.isCreative() && !p.isSleeping() && !HimMode.active(p) && !d.beloved
                && !d.proxy && !d.forest.active && !d.ending.stopsHaunting();
    }

    /** Every second, for each of his villagers standing watch at night. */
    static void tick(Villager v, VillagerSoul s, ServerLevel level, long now) {
        if (Backstab.inScene(v) || v.isTrading()) return; // (not while someone's talking to them)
        Hunt h = HUNTS.get(v.getUUID());
        if (h == null) {
            maybeBegin(v, level, now);
            return;
        }
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(h.victim());
        // (sent by an admin, nothing else matters: only that they can still be got at)
        boolean still = p != null && p.level() == level && (h.forced() ? whyNot(p) == null : prey(p, v, now));
        if (!still || now > h.until() || (!h.forced() && !Villagers.night(level))) {
            stop(v, s, level);
            return;
        }
        // (the walking itself is every tick: see onServerTick)
    }

    /** Every tick: the ones on the hunt walk to you. Never seen moving: the moment they're in sight, they stop dead. */
    public static void onServerTick(ServerTickEvent.Post event) {
        if (HUNTS.isEmpty()) return;
        ServerLevel level = event.getServer().overworld();
        for (var e : HUNTS.entrySet()) {
            if (level.getEntity(e.getKey()) instanceof Villager v && v.isAlive()) walk(v, e.getValue(), level);
        }
    }

    /** Where each one's going and how (the way there, worked out now and then), and when its next step sounds. */
    private static final Map<UUID, Route> ROUTES = new ConcurrentHashMap<>();

    private static final class Route {
        @Nullable Path path;
        int index, age, nextStep;
        Vec3 aimedAt = Vec3.ZERO;
        /** Which way round they come at you (a side, fixed for the hunt: not always from behind). */
        float side = Float.NaN;
        /** Getting nowhere: ticks since they last got closer, and how close that was. */
        int stuck;
        double best = Double.MAX_VALUE;
    }

    private static void walk(Villager v, Hunt h, ServerLevel level) {
        if (Backstab.inScene(v) || v.isTrading()) return;
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(h.victim());
        if (p == null || p.level() != level || p.isSleeping()) return; // (asleep: it waits by the bed)
        Route r = ROUTES.computeIfAbsent(v.getUUID(), k -> new Route());
        double dist = v.distanceTo(p);
        if (dist < 2.6f) {
            face(v, p);
            if (!h.forced() && com.faceless.world.Wards.turnAway(level, p.blockPosition(), true)) {
                forget(v.getUUID()); // what they've put round themselves turns it away, this time
                return;
            }
            if (Backstab.start(v, p, true) == null) forget(v.getUUID());
            return;
        }
        // Incense, salt, a charm (see Wards): they won't go in where it reaches. They wait at the edge.
        if (!h.forced() && com.faceless.world.Wards.covers(level, p.blockPosition())
                && com.faceless.world.Wards.covers(level, v.blockPosition().relative(net.minecraft.core.Direction.getNearest(
                        p.getX() - v.getX(), 0, p.getZ() - v.getZ())))) {
            return;
        }
        // Where they're making for: some way round you (any side, picked for the hunt), close in. From afar they keep
        // to that side; near, straight at you.
        if (Float.isNaN(r.side)) r.side = (v.getRandom().nextFloat() - 0.5f) * 300f;
        Vec3 target = dist > 8 ? p.position().add(Vec3.directionFromRotation(0, p.getYRot() + 180f + r.side).scale(2.5)) : p.position();
        // stuck: no closer in two seconds, they go for anywhere near you they can get to instead (a new way round)
        if (dist < r.best - 0.3) {
            r.best = dist;
            r.stuck = 0;
        } else if (++r.stuck > 40) {
            r.stuck = 0;
            r.best = dist;
            r.side = (v.getRandom().nextFloat() - 0.5f) * 300f;
            r.path = null;
        }
        if (r.path == null || r.path.isDone() || ++r.age > 10 || target.distanceToSqr(r.aimedAt) > 2.25) {
            r.age = 0;
            r.aimedAt = target;
            r.path = v.getNavigation().createPath(BlockPos.containing(target), 1);
            if (r.path == null) r.path = v.getNavigation().createPath(p, 2);
            r.index = 0;
        }
        Vec3 aim = target;
        if (r.path != null) {
            while (r.index < r.path.getNodeCount()) {
                var node = r.path.getNode(r.index);
                double dx = node.x + 0.5 - v.getX(), dz = node.z + 0.5 - v.getZ();
                if (dx * dx + dz * dz > 0.35 * 0.35) break;
                r.index++;
            }
            if (r.index < r.path.getNodeCount()) {
                var node = r.path.getNode(r.index);
                aim = new Vec3(node.x + 0.5, node.y, node.z + 0.5);
            }
        }
        // a stroll while far off (just a villager about their business), then a run at you
        boolean rushing = dist < 12;
        double speed = rushing ? 0.3 : dist > 24 ? 0.2 : 0.15;
        v.setSprinting(rushing);
        if (step(v, level, aim.subtract(v.position()), speed)) {
            // they look where they're going, not at you (until they're on you)
            if (dist < 4) lookWhileWalking(v, p);
            else v.setYHeadRot(v.getYRot());
            if (++r.nextStep >= (rushing ? 4 : 7) && dist < 14) {
                r.nextStep = 0;
                BlockPos under = BlockPos.containing(v.getX(), v.getY() - 0.1, v.getZ());
                var sound = level.getBlockState(under).getSoundType(level, under, v).getStepSound();
                level.playSound(null, v.getX(), v.getY(), v.getZ(), sound, SoundSource.HOSTILE, rushing ? 0.5f : 0.3f, 0.9f);
            }
        } else if (r.path != null && r.index < r.path.getNodeCount() - 1) {
            r.index++; // (this way's blocked: on to the next bit of the way)
        }
    }

    /**
     * One step along {@code dir} ({@code speed} blocks): over the ground (up a block, or down a few), round what's in
     * the way, opening a wooden door if it's shut. False if there's no way on just now.
     */
    private static boolean step(Villager v, ServerLevel level, Vec3 dir, double speed) {
        Vec3 d = dir.multiply(1, 0, 1);
        if (d.lengthSqr() < 1e-6) return false;
        d = d.normalize();
        for (float turn : new float[] {0f, 0.5f, -0.5f, 1f, -1f, 1.5f, -1.5f}) {
            Vec3 hd = d.yRot(turn);
            double nx = v.getX() + hd.x * speed, nz = v.getZ() + hd.z * speed;
            if (turn == 0f && openDoor(v, level, nx + hd.x * 0.4, nz + hd.z * 0.4)) return false; // (it opens; next step it's through)
            Double y = groundAt(level, nx, nz, v.getY());
            if (y == null || y - v.getY() > 1.05 || v.getY() - y > 3.5) continue;
            if (!level.noCollision(v, v.getDimensions(v.getPose()).makeBoundingBox(nx, y + 0.01, nz))) continue;
            v.setPos(nx, y, nz);
            float yaw = (float) (Mth.atan2(hd.z, hd.x) * Mth.RAD_TO_DEG) - 90f;
            v.setYRot(Mth.approachDegrees(v.getYRot(), yaw, 20f));
            v.setYBodyRot(v.getYRot());
            return true;
        }
        return false;
    }

    /** A shut wooden door just ahead, at their feet or head: it opens (as if by itself). */
    private static boolean openDoor(Villager v, ServerLevel level, double x, double z) {
        for (int dy = 0; dy <= 1; dy++) {
            BlockPos at = BlockPos.containing(x, v.getY() + 0.5 + dy, z);
            var state = level.getBlockState(at);
            if (state.getBlock() instanceof net.minecraft.world.level.block.DoorBlock door && door.type().canOpenByHand()
                    && !state.getValue(net.minecraft.world.level.block.DoorBlock.OPEN)) {
                door.setOpen(v, level, state, at, true);
                return true;
            }
        }
        return false;
    }

    /** The ground at {@code (x, z)} near {@code around}: the top of something to stand on, with room above it; or null. */
    @Nullable
    private static Double groundAt(ServerLevel level, double x, double z, double around) {
        int top = Mth.floor(around) + 1;
        for (int y = top; y >= top - 4; y--) {
            BlockPos at = BlockPos.containing(x, y, z);
            if (!level.isLoaded(at)) return null;
            var below = level.getBlockState(at.below());
            var shape = below.getCollisionShape(level, at.below());
            if (shape.isEmpty() || !below.getFluidState().isEmpty() || shape.max(Direction.Axis.Y) > 1.0) continue;
            if (!level.getBlockState(at).getCollisionShape(level, at).isEmpty()) continue;
            return at.getY() - 1 + shape.max(Direction.Axis.Y);
        }
        return null;
    }

    /** Walking, its body goes the way it walks; its head stays turned to you. */
    private static void lookWhileWalking(Villager v, ServerPlayer p) {
        float at = (float) (Mth.atan2(p.getZ() - v.getZ(), p.getX() - v.getX()) * Mth.RAD_TO_DEG) - 90f;
        v.setYHeadRot(v.getYRot() + Mth.clamp(Mth.wrapDegrees(at - v.getYRot()), -75f, 75f));
    }

    private static void maybeBegin(Villager v, ServerLevel level, long now) {
        Long next = NEXT_TRY.get(v.getUUID());
        if (next != null && now < next) return;
        ServerPlayer prey = null;
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(v) < 64 * 64 && prey(p, v, now)) {
                prey = p;
                break;
            }
        }
        if (prey == null) return;
        NEXT_TRY.put(v.getUUID(), now + HauntData.DAY); // one try a night
        if (v.getRandom().nextFloat() >= nightlyChance()) return;
        HUNTS.put(v.getUUID(), new Hunt(prey.getUUID(), now + 20 * 150, false));
    }

    /** Admin: the villager (one of his) comes for {@code p} right now. What happened (or why it can't). */
    public static String force(Villager v, ServerPlayer p) {
        VillagerSoul s = Villagers.soul(v);
        if (!s.his()) return s.name + " isn't one of his. Make them his first (\"Make this villager his\").";
        String who = p.getGameProfile().getName();
        if (p.level() != v.level()) return who + " isn't in the same world as " + s.name + ".";
        String no = whyNot(p);
        if (no != null) return no;
        if (!s.masked) {
            s.dayPos = v.blockPosition();
            VillageLife.mask(v, true);
            s.masked = true;
        }
        HUNTS.put(v.getUUID(), new Hunt(p.getUUID(), p.serverLevel().getGameTime() + 20 * 150, true));
        return s.name + " is coming for " + who + ": strolling like any villager from afar, then running at them, from any side.";
    }

    /** Why a villager sent by an admin can't get at {@code p} (null: it can). */
    @Nullable
    private static String whyNot(ServerPlayer p) {
        String who = p.getGameProfile().getName();
        if (!p.isAlive()) return who + " is dead.";
        if (p.isSpectator() || p.isCreative()) return who + " can't be hurt in creative or spectator. Switch them to survival first.";
        if (HimMode.active(p)) return who + " is being him right now.";
        return null;
    }

    /** Back to their watch, when nobody's looking. */
    private static void stop(Villager v, VillagerSoul s, ServerLevel level) {
        HUNTS.remove(v.getUUID());
        ROUTES.remove(v.getUUID());
        if (s.edge != null && !Villagers.watched(level, v.blockPosition()) && !Villagers.watched(level, s.edge)) {
            v.teleportTo(s.edge.getX() + 0.5, s.edge.getY(), s.edge.getZ() + 0.5);
        }
    }

    public static void forget(UUID villager) {
        HUNTS.remove(villager);
        NEXT_TRY.remove(villager);
        ROUTES.remove(villager);
    }

    /** In sight: anywhere on their screen, even at a wide field of view (and not behind anything). */
    private static boolean seenBy(ServerPlayer p, Vec3 feet) {
        return Torment.isInView(p, feet.add(0, 1.6, 0), 0.1) || Torment.isInView(p, feet.add(0, 0.6, 0), 0.1);
    }

    private static void face(Villager v, ServerPlayer p) {
        float yaw = (float) (Mth.atan2(p.getZ() - v.getZ(), p.getX() - v.getX()) * Mth.RAD_TO_DEG) - 90f;
        v.setYRot(yaw);
        v.setYHeadRot(yaw);
        v.setYBodyRot(yaw);
    }
}
