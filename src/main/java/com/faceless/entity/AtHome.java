package com.faceless.entity;

import com.faceless.haunt.HomePlans;
import com.faceless.haunt.Homes;
import com.faceless.world.ProxyHouse;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * One of the named ones while they're living at home (haunt/Homes): where they are in the house or what they've gone
 * out to the woods for, and getting there. What they do next, who they talk to and what they've noticed is worked out
 * in Homes; this is the part of it that walks, sits, climbs the ladder and goes to bed.
 */
public final class AtHome {
    /** Somewhere in the house; in bed; out in the woods; gone to see what that was. */
    public enum Mode { SPOT, BED, OUT, LOOK }

    /** They know their way about in there: how much harder they look for a way (rooms, stairs and doors take some finding). */
    public static final float THOROUGH = 5f;

    public final ProxyHouse.Site site;
    public final HomePlans.Plan plan;
    public Mode mode = Mode.SPOT;
    /** Where they're going, or are; what they look at there; how; and what it is they're doing. */
    @Nullable
    public Vec3 to;
    public Vec3 look = Vec3.ZERO;
    public byte pose = ProxyEntity.NOTHING;
    public String doing = "";
    /** Whether they've got there, how long ago; and until when (by the world's clock) they'll stay at it. */
    public boolean there;
    public int since;
    public long until;
    /** Who they're talking to (they look at them), and what's made them stop and look, till then. */
    @Nullable
    public Entity talking;
    @Nullable
    public Vec3 startled;
    public long startledUntil;
    /** How much of each player they've noticed: 40 is "who's there?", 100 is caught. When they last asked; when they last said hello. */
    public final Map<UUID, Float> noticed = new HashMap<>();
    public long nextHear, nextGreet;
    /** After this one, till then. */
    @Nullable
    public UUID chasing;
    public long chaseUntil, lastSaw;
    /** They've only just lost somebody: they won't be after them again before then. */
    public long givenUp;
    /** The walk they're on: the places on the way, how far along, and what it's for. */
    public List<Vec3> way = List.of();
    public int leg;
    public boolean back;
    public String errand = "";
    public int errandStep;
    public long errandNext;

    private int stuck, climbing;
    private Vec3 stuckAt = Vec3.ZERO;
    /** They've tried and can't get there. */
    public int failed;

    public AtHome(ProxyHouse.Site site) {
        this.site = site;
        this.plan = HomePlans.of(site.house());
    }

    public void go(Mode mode, Vec3 to, Vec3 look, byte pose, String doing, long until) {
        this.mode = mode;
        this.to = to;
        this.look = look;
        this.pose = pose;
        this.doing = doing;
        this.until = until;
        there = false;
        since = 0;
        stuck = 0;
    }

    public boolean asleep(ProxyEntity me) {
        return me.isSleeping();
    }

    public boolean chasing(Entity e) {
        return chasing != null && chasing.equals(e.getUUID());
    }

    /** Up in the loft (if there is one). */
    private boolean up(Vec3 p) {
        HomePlans.Ladder l = plan.ladder();
        return l != null && site.holds(p) && p.y - site.origin().getY() >= l.top().getY() - 0.6;
    }

    /** One step nearer. True: they're there. */
    private boolean walk(ProxyEntity me, Vec3 goal, double speed, double near) {
        HomePlans.Ladder l = plan.ladder();
        boolean up = l != null && up(me.position());
        if (l != null && (climbing != 0 || up != up(goal))) {
            climb(me, l, climbing != 0 ? climbing > 0 : !up, speed);
            return false;
        }
        double dx = goal.x - me.getX(), dz = goal.z - me.getZ(), flat = Math.sqrt(dx * dx + dz * dz), dy = goal.y - me.getY();
        if (flat < near && Math.abs(dy) < 1.7) return true;
        path(me, goal, speed);
        return false;
    }

    private void path(ProxyEntity me, Vec3 goal, double speed) {
        double dx = goal.x - me.getX(), dz = goal.z - me.getZ();
        if (me.getNavigation().isDone() && Math.abs(goal.y - me.getY()) < 1.3 && (dx * dx + dz * dz < 2.2 * 2.2 || dx * dx + dz * dz < 5 * 5 && clear(me, goal))) {
            me.getMoveControl().setWantedPosition(goal.x, goal.y, goal.z, speed); // (a path only goes to the next block to it; or, from the edge of a step, nowhere)
        }
        if (me.getNavigation().isDone() || me.tickCount % 40 == 0 && me.position().distanceToSqr(stuckAt) < 0.3) me.getNavigation().moveTo(goal.x, goal.y, goal.z, speed);
        if (me.horizontalCollision) through(me);
        if (me.tickCount % 10 != 0) return;
        if (me.position().distanceToSqr(stuckAt) > 0.6 * 0.6) {
            stuckAt = me.position();
            stuck = 0;
        } else if (++stuck > 10) {
            stuck = 0;
            failed++;
        }
    }

    /** Nothing in between, at knee height or at their chest. */
    private static boolean clear(ProxyEntity me, Vec3 goal) {
        for (double up : new double[]{0.6, 1.4}) {
            if (me.level().clip(new ClipContext(me.position().add(0, up, 0), goal.add(0, up, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, me)).getType() != HitResult.Type.MISS) return false;
        }
        return true;
    }

    /** Caught on the edge of a door that's standing open: over a bit, into the gap. */
    private static void through(ProxyEntity me) {
        BlockPos at = me.blockPosition();
        for (BlockPos p : new BlockPos[]{at, at.north(), at.south(), at.east(), at.west()}) {
            var s = me.level().getBlockState(p);
            if (!(s.getBlock() instanceof DoorBlock) || !s.getValue(DoorBlock.OPEN)) continue;
            // (the door's flat against one side of the way through, which goes the way it faces)
            var gap = s.getCollisionShape(me.level(), p);
            if (gap.isEmpty()) continue;
            boolean along = s.getValue(DoorBlock.FACING).getAxis() == Direction.Axis.X;
            var b = gap.bounds();
            double low = along ? b.minZ : b.minX, high = along ? b.maxZ : b.maxX;
            double want = (along ? p.getZ() : p.getX()) + (low > 0.5 ? low / 2 : (1 + high) / 2), off = want - (along ? me.getZ() : me.getX());
            if (Math.abs(off) < 0.02 || Math.abs(off) > 1.1) continue;
            double step = Mth.clamp(off, -0.08, 0.08);
            me.move(MoverType.SELF, along ? new Vec3(0, 0, step) : new Vec3(step, 0, 0));
            return;
        }
    }

    /** Over to the ladder, up it (or down it), and off at the other end. */
    private void climb(ProxyEntity me, HomePlans.Ladder l, boolean up, double speed) {
        Vec3 from = middle(up ? l.foot() : l.top()), off = middle(up ? l.top() : l.foot()), rungs = site.at(l.x() + 0.5, 0, l.z() + 0.5);
        if (climbing == 0) {
            double dx = from.x - me.getX(), dz = from.z - me.getZ();
            if (dx * dx + dz * dz > 0.9 * 0.9 || Math.abs(from.y - me.getY()) > 1.2) {
                path(me, from, speed);
                return;
            }
            climbing = up ? 1 : -1;
            me.getNavigation().stop();
        }
        me.getNavigation().stop();
        me.setDeltaMovement(Vec3.ZERO);
        me.fallDistance = 0f;
        turn(me, rungs, 30f);
        double y = me.getY();
        boolean ended = up ? y >= off.y - 0.02 : y <= off.y + 0.02;
        double hx = ended ? off.x : rungs.x, hz = ended ? off.z : rungs.z;
        double dx = hx - me.getX(), dz = hz - me.getZ(), flat = Math.sqrt(dx * dx + dz * dz);
        if (flat > 0.12) {
            me.setPos(me.getX() + dx / flat * 0.12, ended ? off.y : y, me.getZ() + dz / flat * 0.12);
            return;
        }
        if (ended) {
            me.setPos(off.x, off.y, off.z);
            climbing = 0;
            return;
        }
        me.setPos(rungs.x, up ? Math.min(y + 0.11, off.y) : Math.max(y - 0.11, off.y), rungs.z);
        if (me.tickCount % 9 == 0) me.playSound(net.minecraft.sounds.SoundEvents.LADDER_STEP, 0.35f, 0.9f);
    }

    private Vec3 middle(BlockPos p) {
        return site.at(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
    }

    static void turn(ProxyEntity me, Vec3 at, float by) {
        float yaw = (float) (Mth.atan2(at.z - me.getZ(), at.x - me.getX()) * Mth.RAD_TO_DEG) - 90f;
        me.setYRot(Mth.approachDegrees(me.getYRot(), yaw, by));
        me.setYBodyRot(me.getYRot());
    }

    /** Up out of bed, or off their chair. */
    public void rise(ProxyEntity me) {
        if (me.isSleeping()) me.stopSleeping();
        if (me.doing() != ProxyEntity.NOTHING) me.setDoing(ProxyEntity.NOTHING);
        there = false;
        since = 0;
        climbing = 0;
    }

    /** The walking, sitting and sleeping, while nothing else (a fight, a job, someone they're with) wants their legs. */
    static final class Life extends Goal {
        private final ProxyEntity me;

        Life(ProxyEntity me) {
            this.me = me;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
        }

        @Override
        public boolean canUse() {
            Named n = me.named();
            return n != null && n.home() != null && !n.tame() && !n.busy() && !n.parleying() && me.getTarget() == null && !me.sorry();
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void stop() {
            Named n = me.named();
            if (n != null && n.home() != null) n.home().rise(me);
            else if (me.isSleeping()) me.stopSleeping();
            me.getNavigation().stop();
        }

        @Override
        public void tick() {
            Named n = me.named();
            AtHome h = n == null ? null : n.home();
            if (h == null || !(me.level() instanceof ServerLevel level)) return;
            long now = level.getServer().overworld().getGameTime();
            if (n.talking() && h.climbing == 0) { // (somebody's come up and spoken to them)
                me.getNavigation().stop();
                return;
            }
            if (h.startled != null && now < h.startledUntil && h.climbing == 0 && !me.isSleeping()) {
                me.getNavigation().stop();
                me.getLookControl().setLookAt(h.startled.x, h.startled.y, h.startled.z, 14f, 30f);
                if (me.doing() != ProxyEntity.SITTING) turn(me, h.startled, 9f);
                return;
            }
            if (h.to == null) return;
            if (h.mode == Mode.BED) {
                bed(h);
                return;
            }
            if (!h.there) {
                me.setDoing(ProxyEntity.NOTHING);
                double pace = h.mode == Mode.OUT ? 0.72 : h.mode == Mode.LOOK ? 0.8 : 0.62;
                if (!h.walk(me, h.to, pace, h.mode == Mode.SPOT ? 1.5 : 1.0)) return;
                me.getNavigation().stop();
                if (h.mode == Mode.SPOT) {
                    // the last step of it, exactly: into the chair, up to the table
                    Vec3 left = h.to.subtract(me.position());
                    if (left.lengthSqr() > 0.05 * 0.05) {
                        double far = left.length(), step = Math.min(far, 0.13);
                        me.setDeltaMovement(Vec3.ZERO);
                        me.setPos(me.getX() + left.x / far * step, me.getY() + left.y / far * step, me.getZ() + left.z / far * step);
                        if (h.pose == ProxyEntity.SITTING && far < 0.8) turn(me, h.look, 18f);
                        return;
                    }
                }
                h.there = true;
                h.since = 0;
                h.failed = 0;
            }
            h.since++;
            me.getNavigation().stop();
            Entity with = h.talking != null && h.talking.isAlive() ? h.talking : null;
            boolean down = h.pose == ProxyEntity.SITTING || h.pose == ProxyEntity.CARVING;
            if (with != null) me.getLookControl().setLookAt(with, 12f, 30f);
            else me.getLookControl().setLookAt(h.look.x, h.look.y, h.look.z, 12f, 30f);
            if (down || with == null) turn(me, h.look, 12f);
            me.setDoing(h.since > 4 ? h.pose : ProxyEntity.NOTHING);
            if (with == null && h.since > 20) Homes.fidget(level, me, h);
        }

        private void bed(AtHome h) {
            if (me.isSleeping()) {
                me.setDeltaMovement(Vec3.ZERO);
                me.setYHeadRot(me.yBodyRot);
                return;
            }
            me.setDoing(ProxyEntity.NOTHING);
            if (!h.walk(me, h.to, 0.55, 1.9)) return;
            me.getNavigation().stop();
            BlockPos bed = h.site.at(h.plan.beds().get(me.who()).getX(), h.plan.beds().get(me.who()).getY(), h.plan.beds().get(me.who()).getZ());
            if (!(me.level().getBlockState(bed).getBlock() instanceof net.minecraft.world.level.block.BedBlock)) {
                h.failed++; // (somebody's had their bed)
                h.mode = Mode.SPOT;
                h.there = true;
                return;
            }
            me.startSleeping(bed);
            h.there = true;
            h.since = 0;
            h.failed = 0;
        }
    }

    /** Whether they'd go for this one: only somebody they've caught at it. */
    boolean after(LivingEntity e) {
        return chasing(e);
    }
}
