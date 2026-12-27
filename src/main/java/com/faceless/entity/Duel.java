package com.faceless.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.phys.Vec3;

/**
 * How they fight up close. Most of his people just come at you. The named ones have done this before: between blows they
 * don't stand there to be hit but go round you; a shield they go round the side of; somebody drawing a bow on them gets
 * nothing that keeps still to aim at; and now and then they're out of the way before your swing's landed.
 */
final class Duel extends MeleeAttackGoal {
    private final ProxyEntity me;
    private int round = 1, turn, dodged, shy;

    Duel(ProxyEntity me) {
        super(me, 1.15, false);
        this.me = me;
    }

    @Override
    public void tick() {
        super.tick();
        LivingEntity t = me.getTarget();
        Named n = me.named();
        if (n == null || t == null || !t.isAlive() || n.busyFighting() || !me.onGround()) return;
        double d = me.distanceTo(t);
        if (--turn <= 0) {
            turn = 14 + me.getRandom().nextInt(26);
            if (me.getRandom().nextInt(3) == 0 || !clear(t, round)) round = -round;
        }
        boolean faced = t.getViewVector(1f).dot(me.getEyePosition().subtract(t.getEyePosition()).normalize()) > 0.75;

        // (that one goes off: away from it, and in again when it's thought better of it)
        if (t instanceof net.minecraft.world.entity.monster.Creeper c && c.getSwellDir() > 0 && d < 6) {
            Vec3 off = me.position().add(me.position().subtract(t.position()).multiply(1, 0, 1).normalize().scale(7));
            me.getNavigation().moveTo(off.x, off.y, off.z, 1.35);
            return;
        }

        // out of the way of it
        if (t instanceof Player && t.swinging && t.swingTime <= 1 && faced && d < 4.2 && dodged++ >= shy) {
            dodged = 0;
            shy = 1 + me.getRandom().nextInt(4);
            Vec3 side = side(t, round);
            if (clear(t, round)) {
                me.setDeltaMovement(side.x * 0.42, 0.18, side.z * 0.42);
                me.hasImpulse = true;
                return;
            }
        }
        // nothing to aim at
        boolean aims = t.isUsingItem() && (t.getUseItem().getItem() instanceof BowItem || t.getUseItem().getItem() instanceof CrossbowItem);
        if (aims && faced && d > 4 && d < 22) {
            if (turn > 12) turn = 12;
            me.getNavigation().stop();
            me.getMoveControl().strafe(1f, round);
            face(t);
            return;
        }
        int until = getTicksUntilNextAttack();
        boolean shield = t.isBlocking() && faced && !n.breaksShield();
        // round them, till it's time for the next one (and round the side of a shield)
        if (d < 3.6 && (until > adjustedTickDelay(7) || shield)) {
            me.getNavigation().stop();
            me.getMoveControl().strafe(d < 2.2 ? -0.5f : d > 2.9 ? 0.45f : 0f, round * (shield ? 1f : 0.8f));
            face(t);
        }
    }

    private void face(LivingEntity t) {
        me.getLookControl().setLookAt(t, 30f, 30f);
        me.setYRot(Mth.rotateIfNecessary(me.getYRot(), (float) (Mth.atan2(t.getZ() - me.getZ(), t.getX() - me.getX()) * Mth.RAD_TO_DEG) - 90f, 30f));
    }

    private Vec3 side(LivingEntity t, int way) {
        Vec3 to = t.position().subtract(me.position()).multiply(1, 0, 1).normalize();
        return new Vec3(to.z, 0, -to.x).scale(way);
    }

    /** Ground there, and room (they don't sidestep off a cliff). */
    private boolean clear(LivingEntity t, int way) {
        Vec3 to = me.position().add(side(t, way).scale(1.6));
        BlockPos q = BlockPos.containing(to.x, me.getY() + 0.2, to.z);
        return me.level() instanceof ServerLevel level && (Named.stands(level, q) || Named.stands(level, q.below()));
    }
}
