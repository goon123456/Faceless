package com.faceless.entity;

import java.util.EnumSet;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * How one of the named ones goes about with somebody: at their side, not at their heels. They keep your pace, walking or
 * running, on the side they're already on; where there's no room for two they drop in behind; walk at them and they get
 * out of your way. Stood still, they don't stare: they look about, look at you, shift to another spot. Each keeps to
 * where it likes to be: some a step behind you, some always out in front.
 */
final class Beside extends Goal {
    private final ProxyEntity me;
    private Vec3 lastP = Vec3.ZERO, going = Vec3.ZERO;
    private double pace;
    private int still, path, side = 1, look, shift;
    @Nullable
    private Vec3 at, step;

    Beside(ProxyEntity me) {
        this.me = me;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        Named n = me.named();
        if (n == null || !n.tame() || me.getTarget() != null || n.errand.busy()) return false;
        if (n.goingHome()) return true;
        ServerPlayer p = n.partner();
        return p != null && p.level() == me.level() && p.isAlive();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        path = 0;
        still = 0;
        pace = 0;
        step = null;
        ServerPlayer p = me.named() == null ? null : me.named().partner();
        if (p != null) lastP = p.position();
    }

    @Override
    public void stop() {
        me.getNavigation().stop();
    }

    @Override
    public void tick() {
        Named n = me.named();
        if (n == null) return;
        if (n.goingHome()) {
            Player from = me.level().getNearestPlayer(me, 48);
            if (me.getNavigation().isDone()) {
                Vec3 to = from == null ? null : DefaultRandomPos.getPosAway(me, 16, 7, from.position());
                if (to != null) me.getNavigation().moveTo(to.x, to.y, to.z, 1.0);
            }
            return;
        }
        ServerPlayer p = n.partner();
        if (p == null) return;
        // how they're going, and how fast
        Vec3 moved = p.position().subtract(lastP).multiply(1, 0, 1);
        lastP = p.position();
        double v = Math.min(moved.length(), 0.6);
        pace = Mth.lerp(0.25, pace, v);
        if (v > 0.03) going = going.scale(0.8).add(moved.normalize().scale(0.2));
        still = pace < 0.03 ? still + 1 : 0;
        path--;

        if (n.waiting() || me.doing() == ProxyEntity.SITTING) {
            // (put back where they were told to stay, if something's moved them)
            if (n.spot != null && n.waiting() && me.position().distanceToSqr(n.spot) > 3 * 3) {
                if (path <= 0) {
                    path = 20;
                    me.getNavigation().moveTo(n.spot.x, n.spot.y, n.spot.z, 1.0);
                }
            } else {
                me.getNavigation().stop();
            }
            glance(n, p, me.distanceToSqr(p) < 10 * 10);
            return;
        }
        double d = me.distanceTo(p);
        if (still > 12 && d < 7) stand(n, p, d);
        else walk(n, p, d);
    }

    // ---- on the way somewhere

    private void walk(Named n, ServerPlayer p, double d) {
        step = null;
        if (d > 9 || n.talking()) me.getLookControl().setLookAt(p, 20f, 25f);
        else if (going.lengthSqr() > 0.05) glance(n, p, false);
        if (path > 0) return;
        path = 4;
        double base = n.gap < 0 ? 1.6 : n.gap > 0 ? 5 : 2.2;
        Vec3 dir = going.lengthSqr() < 0.05 ? p.position().subtract(me.position()).multiply(1, 0, 1).normalize() : going.normalize();
        Vec3 across = new Vec3(-dir.z, 0, dir.x), off = me.position().subtract(p.position());
        double which = off.dot(across), along = off.dot(dir);
        if (Math.abs(which) > 0.8) side = which > 0 ? 1 : -1;
        // (a step ahead is what comes out as level with them; and some like to be somewhere else)
        double ahead = 1.4, out = base;
        switch (me.manner()) {
            case ProxyEntity.PROWL -> ahead = -1.6;
            case ProxyEntity.BOLT -> ahead = 3.4;
            case ProxyEntity.DRIFT -> { ahead = 0; out = base + 1; }
            case ProxyEntity.LIMP -> ahead = -0.4;
            default -> {}
        }
        // (in their way: to the side first, never through them)
        boolean blocks = along > 0 && along < 3 && Math.abs(which) < 1.1;
        Vec3 to = room(p, across.scale(side * out).add(dir.scale(blocks ? 0.5 : ahead)));
        if (to == null) {
            to = room(p, across.scale(-side * out).add(dir.scale(ahead)));
            if (to != null && d < 6 && Math.abs(which) > 0.8) to = null; // (not across the front of them for the sake of it)
        }
        if (to == null) to = room(p, dir.scale(-base)); // (no room for two)
        if (to == null) to = p.position();
        // your pace, and a bit more or less to come level
        double behind = to.subtract(me.position()).dot(dir), far = Math.sqrt(me.position().distanceToSqr(to));
        double want = Mth.clamp(pace + Mth.clamp((far > 4 ? far : behind) * 0.05, -0.08, 0.16), 0.09, 0.42);
        if (d < 7 && far < 0.7) {
            at = null;
            if (pace < 0.03) me.getNavigation().stop();
            else me.getNavigation().setSpeedModifier(modifier(want));
            return;
        }
        at = to;
        if (!me.getNavigation().moveTo(to.x, to.y, to.z, modifier(want))) me.getNavigation().moveTo(p, modifier(Math.max(want, 0.2)));
    }

    /** What the game needs to be told for them to cover this much ground in a tick (how fast a creature goes is as the square of its speed). */
    private double modifier(double perTick) {
        double base = Math.max(0.05, me.getAttributeValue(Attributes.MOVEMENT_SPEED));
        return Mth.clamp(Math.sqrt(perTick / 2.2) / base, 0.5, 1.7);
    }

    /** That far off {@code p}, if there's somewhere there to stand that's more or less level with them. */
    @Nullable
    private Vec3 room(ServerPlayer p, Vec3 off) {
        BlockPos base = BlockPos.containing(p.getX() + off.x, p.getY() + 0.2, p.getZ() + off.z);
        for (int dy : new int[]{0, 1, -1, -2}) {
            BlockPos q = base.above(dy);
            if (Named.stands(p.serverLevel(), q)) return new Vec3(p.getX() + off.x, q.getY(), p.getZ() + off.z);
        }
        return null;
    }

    // ---- stood about

    private void stand(Named n, ServerPlayer p, double d) {
        RandomSource r = me.getRandom();
        double near = n.gap > 0 ? 3.5 : 1.25, far = n.gap > 0 ? 7 : n.gap < 0 ? 2.8 : 4.2;
        if (step == null && (d > far || d < near) && path <= 0) {
            // come up to them, or give them room
            Vec3 off = me.position().subtract(p.position()).multiply(1, 0, 1);
            if (off.lengthSqr() < 0.01) off = Vec3.directionFromRotation(0, r.nextFloat() * 360f);
            step = room(p, off.normalize().scale((near + far) / 2));
            if (step == null) step = d > far ? p.position() : DefaultRandomPos.getPosAway(me, 4, 2, p.position());
        } else if (step == null && !n.talking() && me.tickCount >= shift) {
            // shift about a bit (not the one who never moves)
            shift = me.tickCount + 160 + r.nextInt(300);
            if (me.manner() != ProxyEntity.RIGID && still > 100) {
                Vec3 off = me.position().subtract(p.position()).multiply(1, 0, 1).yRot((r.nextBoolean() ? 1 : -1) * (0.5f + r.nextFloat()));
                step = room(p, off.normalize().scale(near + 0.6 + r.nextDouble() * (far - near - 0.8)));
            }
        }
        if (step != null) {
            if (path <= 0) {
                path = 20;
                if (!me.getNavigation().moveTo(step.x, step.y, step.z, 0.85)) step = null;
            }
            if (step != null && (me.position().distanceToSqr(step) < 0.6 || me.getNavigation().isDone() && path < 14)) step = null;
            if (step == null) me.getNavigation().stop();
        } else {
            me.getNavigation().stop();
        }
        glance(n, p, true);
    }

    /** Where their eyes go: to whoever's talking; otherwise about them, and back to you now and then. */
    private void glance(Named n, ServerPlayer p, boolean often) {
        if (n.talking()) {
            me.getLookControl().setLookAt(p, 20f, 30f);
            return;
        }
        RandomSource r = me.getRandom();
        if (me.tickCount >= look) {
            look = me.tickCount + 40 + r.nextInt(90);
            at = null;
            int pick = r.nextInt(10);
            if (pick < (often ? 4 : 2)) {
                at = p.getEyePosition();
            } else if (pick < 7) {
                List<LivingEntity> near = me.level().getEntitiesOfClass(LivingEntity.class, me.getBoundingBox().inflate(14, 5, 14), x -> x != me && x != p && x.isAlive() && !x.isInvisible() && me.hasLineOfSight(x));
                if (!near.isEmpty()) at = near.get(r.nextInt(near.size())).getEyePosition();
            }
            if (at == null && (pick >= 5 || often)) at = me.getEyePosition().add(Vec3.directionFromRotation(r.nextInt(20) - 8, me.yBodyRot + r.nextInt(150) - 75).scale(8));
        }
        if (at != null && me.getEyePosition().distanceToSqr(at) > 1) me.getLookControl().setLookAt(at.x, at.y, at.z, 7f, 7f);
    }
}
