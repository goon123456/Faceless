package com.faceless.entity;

import com.faceless.ai.Deed;
import com.faceless.ai.Sights;
import com.faceless.haunt.NamedTalk;
import com.faceless.haunt.Partners;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * What one of the named ones has set out to do, a thing at a time ({@link Deed}): walk somebody to the village, get the
 * bread out of the chest and bring it back, go and see what's over there. A fight puts it off; it's gone back to after.
 * When there's something to tell about it, they tell it (haunt/NamedTalk). Nothing's ever dug up, built or placed.
 */
final class Errand {
    /** How long any one thing is kept at: they don't walk into a wall for ever. */
    private static final int LONG = 20 * 45;

    private final ProxyEntity me;
    private final Named n;
    private final Deque<Deed> todo = new ArrayDeque<>();
    @Nullable
    private Deed now;
    private UUID whose;
    /** Of the thing they're at: how long, how far in, and how long the last part's taken. */
    private int ticks, part, partTicks;
    @Nullable
    private Vec3 goal;
    @Nullable
    private ItemEntity item;
    @Nullable
    private BlockPos chest;
    @Nullable
    private LivingEntity prey;
    private Vec3 lastAt = Vec3.ZERO;
    private int stuck, path;

    Errand(ProxyEntity me, Named n) {
        this.me = me;
        this.n = n;
    }

    boolean busy() {
        return now != null;
    }

    /** What they're in the middle of, for whoever asks. */
    String describe() {
        if (now == null) return "";
        String w = now.what().isEmpty() ? "" : " " + now.what();
        return switch (now.act()) {
            case Deed.GO -> "walking over to" + w;
            case Deed.LEAD -> "showing them the way to" + w;
            case Deed.FETCH -> "getting" + w + " for them";
            case Deed.FOOD -> "getting some meat for them";
            case Deed.SCOUT -> "having a look at what's out there" + (w.isEmpty() ? "" : " (" + now.what() + ")");
            case Deed.HIDE -> "hiding";
            case Deed.RUN -> "running";
            default -> "";
        };
    }

    void drop() {
        todo.clear();
        end();
    }

    private void end() {
        now = null;
        goal = null;
        item = null;
        chest = null;
        prey = null;
    }

    /** All of these, in order, for {@code p}: and nothing they were at before. */
    void start(ServerPlayer p, List<Deed> deeds) {
        if (deeds.isEmpty()) return;
        drop();
        whose = p.getUUID();
        todo.addAll(deeds);
        next(p);
    }

    private void next(ServerPlayer p) {
        end();
        while (now == null && !todo.isEmpty()) begin(p, todo.poll());
    }

    // ================================================================ setting about it

    /** Done at once, if it can be; or {@code now}, and gone on with. */
    private void begin(ServerPlayer p, Deed d) {
        String a = d.act();
        // ("fetch the chest": what's in it)
        if ((a.equals(Deed.FETCH) || a.equals(Deed.GIVE)) && d.what().matches(".*\\b(?:chest|barrel|pockets?|box)\\b.*")) d = new Deed(a, d.what().replaceAll("\\b(?:the|a|that|in|out|of|from|what|s|chest|barrel|your|my|pockets?|box)\\b", " ").trim().isEmpty() ? "anything" : d.what());
        // (whatever it is, it isn't done sitting down, or from behind a tree)
        if (!a.equals(Deed.LOOK) && !a.equals(Deed.GIVE) && !a.equals(Deed.WAIT)) n.getUp();
        ServerLevel level = p.serverLevel();
        switch (a) {
            case Deed.WAIT -> n.waitHere(true);
            case Deed.COME -> n.waitHere(false);
            case Deed.STAND -> {}
            case Deed.SIT -> {
                // (over there, if it's by something)
                Sights.Sight by = d.what().isEmpty() ? null : Sights.find(Sights.of(me, p), d.what(), null);
                if (by == null || flat(me.position(), by.at()) < 3) {
                    n.sitDown();
                    return;
                }
                todo.addFirst(new Deed(Deed.SIT, ""));
                goal = by.at();
                set(new Deed(Deed.GO, d.what()));
            }
            case Deed.CLOSE, Deed.BACK -> {
                n.waitHere(false);
                n.gap = a.equals(Deed.CLOSE) ? -1 : 1;
            }
            case Deed.GUARD -> n.guard();
            case Deed.STOP -> {
                me.setTarget(null);
                n.leaveIt();
            }
            case Deed.LEAVE -> n.takesLeave();
            case Deed.GIVE -> {
                if (!give(p, d.what())) {
                    // (they haven't got one: but there might be one lying about)
                    if (!todo.isEmpty() || look(p, d.what()) == null && box(level, d.what()) == null) tell(p, "(they asked you for " + d.what() + " and you haven't got any)", "i haven't got any.|shows you two empty hands.");
                    else set(new Deed(Deed.FETCH, d.what()));
                }
            }
            case Deed.FIGHT -> {
                LivingEntity foe = foe(p, d.what());
                if (foe != null) {
                    n.waitHere(false);
                    me.setTarget(foe);
                }
            }
            case Deed.LOOK, Deed.GO -> {
                Sights.Sight s = Sights.find(Sights.of(me, p), d.what(), null);
                goal = s != null ? s.at() : d.what().isEmpty() || d.what().equals("there") ? pointed(p) : null;
                if (goal != null) set(d);
            }
            case Deed.LEAD -> {
                Sights.Sight s = Sights.find(Sights.of(me, p), d.what(), null);
                if (s == null) {
                    tell(p, "(you thought about how to get to " + d.what() + ", and you don't know the way from here)", "i don't know the way from here.|looks one way and then the other, and shakes their head.");
                    return;
                }
                goal = s.at();
                n.waitHere(false);
                set(d);
            }
            case Deed.FETCH -> {
                if (give(p, d.what())) return;
                item = look(p, d.what());
                if (item == null) chest = box(level, d.what());
                if (item == null && chest == null) {
                    tell(p, "(you had a look about for " + d.what() + ", on the ground and in the chests here, and there isn't any)", "there isn't any here.|looks about, and shrugs.");
                    return;
                }
                set(d);
            }
            case Deed.FOOD -> {
                if (give(p, "food")) return;
                for (Animal x : level.getEntitiesOfClass(Animal.class, me.getBoundingBox().inflate(24, 8, 24), x -> game(x))) {
                    if (prey == null || x.distanceToSqr(me) < prey.distanceToSqr(me)) prey = x;
                }
                if (prey == null) {
                    tell(p, "(you looked for something to hunt and there's nothing about)", "there's nothing to hunt here.|listens for a while, and shakes their head.");
                    return;
                }
                n.waitHere(false);
                set(d);
            }
            case Deed.SCOUT -> {
                Vec3 way = Sights.way(d.what());
                Sights.Sight s = way != null ? null : Sights.find(Sights.of(me, p), d.what(), null);
                if (way == null && s == null) way = p.getViewVector(1f).multiply(1, 0, 1);
                if (way != null && way.lengthSqr() < 0.01) way = new Vec3(0, 0, -1);
                goal = s != null ? s.at() : me.position().add(way.normalize().scale(30));
                n.waitHere(false);
                set(d);
            }
            case Deed.HIDE -> {
                goal = cover(level, p);
                n.waitHere(false);
                set(d);
            }
            case Deed.RUN -> {
                me.setTarget(null);
                n.leaveIt();
                set(d);
            }
            default -> {}
        }
    }

    private void set(Deed d) {
        now = d;
        ticks = part = partTicks = stuck = path = 0;
        lastAt = me.position();
    }

    private void on() {
        part++;
        partTicks = stuck = path = 0;
    }

    /** They've something to say about how it went. {@code plain}: what they say with no AI, and what they do if they never speak. */
    private void tell(ServerPlayer p, String note, String plain) {
        NamedTalk.report(p, me, note, plain);
    }

    // ================================================================ getting on with it

    private void tick() {
        Deed d = now;
        if (d == null || !(me.level() instanceof ServerLevel level)) return;
        ServerPlayer p = level.getPlayerByUUID(whose) instanceof ServerPlayer x && x.isAlive() ? x : null;
        if (p == null) {
            drop();
            return;
        }
        ticks++;
        partTicks++;
        if (me.position().distanceToSqr(lastAt) > 0.6 * 0.6) {
            lastAt = me.position();
            stuck = 0;
        } else {
            stuck++;
        }
        boolean done = switch (d.act()) {
            case Deed.LOOK -> looking();
            case Deed.GO -> going();
            case Deed.LEAD -> leading(p, d);
            case Deed.FETCH -> fetching(level, p, d);
            case Deed.FOOD -> hunting(level, p);
            case Deed.SCOUT -> scouting(level, p);
            case Deed.HIDE -> hiding(p);
            case Deed.RUN -> running(level, p);
            default -> true;
        };
        if (done && now == d) next(p);
    }

    private boolean looking() {
        me.getNavigation().stop();
        me.getLookControl().setLookAt(goal.add(0, 0.8, 0));
        if (partTicks == 8) me.gesture(ProxyEntity.POINT);
        return partTicks > 45;
    }

    private boolean going() {
        if (part == 0) {
            if (walk(goal, 1.0, 1.9) || ticks > LONG || stuck > 60) on();
            return false;
        }
        me.getLookControl().setLookAt(goal.add(0, 0.6, 0));
        return partTicks > (todo.isEmpty() ? 60 : 12);
    }

    /** Ahead, and stopping for them when they've dropped behind. */
    private boolean leading(ServerPlayer p, Deed d) {
        double behind = me.distanceTo(p), left = flat(me.position(), goal);
        if (behind > 40 || p.level() != me.level()) return true;
        if (left < 6 && behind < 12) {
            me.getNavigation().stop();
            tell(p, "(you've walked them to " + d.what() + ", and you're there now)", "here we are.|stops, and points.");
            return true;
        }
        // (they'd rather be back with you than stood on their own at the other end; and nobody's kept waiting an hour)
        if (stuck > 200 && behind < 10 || partTicks > 20 * 90) {
            tell(p, "(you were showing them the way to " + d.what() + " and you can't get any further this way)", "can't get through this way.|stops, and shakes their head at the way ahead.");
            return true;
        }
        if (behind > (part == 0 ? 9 : 5.5)) {
            if (part == 0) on();
            me.getNavigation().stop();
            stuck = 0;
            me.getLookControl().setLookAt(p, 30f, 30f);
            if (partTicks % 100 == 30) me.gesture(ProxyEntity.BECKON);
            return false;
        }
        if (part != 0) {
            part = 0;
            partTicks = 0;
        }
        walk(goal, p.isSprinting() ? 1.25 : 1.05, 3);
        return false;
    }

    private boolean fetching(ServerLevel level, ServerPlayer p, Deed d) {
        if (part == 0) {
            if (item != null) {
                if (!item.isAlive()) return true; // (somebody else has had it)
                if (walk(item.position(), 1.15, 1.4)) {
                    pocket(item);
                    on();
                }
            } else if (chest != null && (walk(Vec3.atBottomCenterOf(chest), 1.1, 2.1) || stuck > 30 && flat(me.position(), Vec3.atCenterOf(chest)) < 3.5)) {
                me.getNavigation().stop();
                me.getLookControl().setLookAt(Vec3.atCenterOf(chest));
                if (partTicks < 10000) partTicks = 10000; // (there: now the lid)
                if (partTicks == 10001) lid(level, true);
                if (partTicks == 10024) take(level, d.what());
                if (partTicks >= 10036) {
                    lid(level, false);
                    on();
                }
            }
            if (ticks > LONG || stuck > 120 && partTicks < 10000) {
                tell(p, "(you went to get " + d.what() + " for them, and couldn't reach it)", "couldn't get to it.|comes back with nothing, and shrugs.");
                return true;
            }
            return false;
        }
        return handing(p, d.what());
    }

    /** Back to them with it, and into their hands. */
    private boolean handing(ServerPlayer p, String what) {
        me.getLookControl().setLookAt(p, 30f, 30f);
        if (walk(p.position(), 1.15, 2.6) || partTicks > LONG) {
            me.getNavigation().stop();
            if (give(p, what) || give(p, "anything")) tell(p, "(you got " + what + " for them and you're giving it to them now)", "here.|holds it out to you.");
            return true;
        }
        return false;
    }

    private boolean hunting(ServerLevel level, ServerPlayer p) {
        if (part == 0) {
            if (prey == null) return true;
            if (prey.isAlive() && !prey.isRemoved()) {
                if (ticks > 20 * 20 || prey.distanceToSqr(p) > 32 * 32) return true;
                if (me.getTarget() != prey) {
                    if (++path > 4) return true;
                    me.setTarget(prey);
                }
                return false;
            }
            goal = prey.position();
            on();
        }
        if (part == 1) {
            // what it left
            if (partTicks < 25) return false;
            ItemEntity drop = null;
            for (ItemEntity i : level.getEntitiesOfClass(ItemEntity.class, new net.minecraft.world.phys.AABB(BlockPos.containing(goal)).inflate(4), i -> i.isAlive() && i.getItem().has(DataComponents.FOOD))) drop = i;
            if (drop == null || partTicks > 200) {
                if (n.pocket.isEmpty()) return true;
                on();
                return false;
            }
            if (walk(drop.position(), 1.15, 1.4)) pocket(drop);
            return false;
        }
        return handing(p, "food");
    }

    /** Off, a look round, and back to say what's there: what's really there. */
    private boolean scouting(ServerLevel level, ServerPlayer p) {
        if (part == 0) {
            if (walk(goal, 1.2, 3) || partTicks > 20 * 20 || stuck > 60 || me.distanceToSqr(p) > 44 * 44) {
                on();
                seen = null;
            }
            return false;
        }
        if (part == 1) {
            me.getNavigation().stop();
            float turn = me.yBodyRot + (partTicks % 40 < 20 ? -70 : 70);
            me.getLookControl().setLookAt(me.getEyePosition().add(Vec3.directionFromRotation(0, turn).scale(4)));
            if (partTicks == 40) seen = NamedTalk.seen(me, p);
            if (partTicks > 50) on();
            return false;
        }
        me.getLookControl().setLookAt(p, 30f, 30f);
        if (!walk(p.position(), 1.25, 3.5) && partTicks < 20 * 30) return false;
        tell(p, "(you've been to have a look " + (Sights.way(now.what()) != null ? now.what() + " of here" : "out there") + " and you're back. what you saw: " + (seen == null || seen.isEmpty() ? "nothing but trees and grass" : seen)
                + ". tell them what matters)", seen == null || seen.isEmpty() ? "nothing out there.|shakes their head." : "there's " + article(seen) + ".|points the way they came, and holds up a hand: careful.");
        return true;
    }

    @Nullable
    private String seen;

    private static String article(String seen) {
        String first = seen.split(" \\(")[0];
        return Character.isDigit(first.charAt(0)) ? first : ("aeiou".indexOf(first.charAt(0)) >= 0 ? "an " : "a ") + first;
    }

    private boolean hiding(ServerPlayer p) {
        if (part == 0) {
            if (goal == null || walk(goal, 1.3, 1.0) || partTicks > 200 || stuck > 40) {
                me.getNavigation().stop();
                me.setDoing(ProxyEntity.CROUCHING);
                on();
            }
            return false;
        }
        // (till they're called, or left)
        me.getNavigation().stop();
        me.getLookControl().setLookAt(p, 20f, 20f);
        if (partTicks > 20 * 120 || me.distanceToSqr(p) > 20 * 20) {
            me.setDoing(ProxyEntity.NOTHING);
            return true;
        }
        return false;
    }

    private boolean running(ServerLevel level, ServerPlayer p) {
        LivingEntity from = null;
        for (Mob m : level.getEntitiesOfClass(Mob.class, me.getBoundingBox().inflate(16), m -> m instanceof Enemy && !(m instanceof ProxyEntity))) {
            if (from == null || m.distanceToSqr(me) < from.distanceToSqr(me)) from = m;
        }
        if (me.getNavigation().isDone()) {
            Vec3 to = DefaultRandomPos.getPosAway(me, 14, 6, from != null ? from.position() : p.position());
            if (to != null) me.getNavigation().moveTo(to.x, to.y, to.z, 1.4);
        }
        return partTicks > 160 || from == null && partTicks > 60;
    }

    // ================================================================ bits of it

    private static double flat(Vec3 a, Vec3 b) {
        return Math.sqrt(Mth.square(a.x - b.x) + Mth.square(a.z - b.z));
    }

    /** On towards it, a stretch at a time if it's a long way. True: they're there. */
    private boolean walk(Vec3 to, double speed, double near) {
        double d = flat(me.position(), to);
        if (d <= near && Math.abs(me.getY() - to.y) < 3.5) {
            me.getNavigation().stop();
            return true;
        }
        if (--path > 0 && !me.getNavigation().isDone()) return false;
        path = 12;
        boolean goes = d < 26 && me.getNavigation().moveTo(to.x, to.y, to.z, speed);
        if (!goes || d >= 26) {
            Vec3 step = DefaultRandomPos.getPosTowards(me, 14, 7, to, Math.PI / 3);
            if (step != null) {
                me.getNavigation().moveTo(step.x, step.y, step.z, speed);
                path = 40;
            }
        }
        return false;
    }

    /** Where they're pointing with their eyes. */
    @Nullable
    private Vec3 pointed(ServerPlayer p) {
        HitResult hit = p.pick(30, 1f, false);
        return hit.getType() == HitResult.Type.MISS ? null : hit.getLocation();
    }

    /** Somewhere near that {@code p} can't see from where they are. */
    @Nullable
    private Vec3 cover(ServerLevel level, ServerPlayer p) {
        for (int i = 0; i < 30; i++) {
            Vec3 at = DefaultRandomPos.getPos(me, 10, 4);
            if (at == null || at.distanceToSqr(p.position()) > 16 * 16) continue;
            if (level.clip(new ClipContext(p.getEyePosition(), at.add(0, 0.9, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, me)).getType() != HitResult.Type.MISS) return at;
        }
        return null;
    }

    @Nullable
    private LivingEntity foe(ServerPlayer p, String what) {
        LivingEntity fight = Partners.fight(p, me);
        Sights.Sight s = what.isEmpty() ? null : Sights.find(Sights.of(me, p), what, Sights.Kind.BEING);
        if (s != null && s.entity() instanceof LivingEntity x && Partners.foe(p, me, x)) return x;
        if (fight != null) return fight;
        LivingEntity best = null;
        for (Mob m : me.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(16), m -> m instanceof Enemy && Partners.foe(p, me, m))) {
            if (best == null || m.distanceToSqr(p) < best.distanceToSqr(p)) best = m;
        }
        return best;
    }

    /** Nobody's, not a baby, and good to eat. */
    private boolean game(Animal x) {
        if (x.isBaby() || x.hasCustomName() || x.isLeashed() || x.isVehicle() || x instanceof OwnableEntity o && o.getOwnerUUID() != null) return false;
        return x instanceof net.minecraft.world.entity.animal.Cow || x instanceof net.minecraft.world.entity.animal.Pig || x instanceof net.minecraft.world.entity.animal.Sheep
                || x instanceof net.minecraft.world.entity.animal.Chicken || x instanceof net.minecraft.world.entity.animal.Rabbit;
    }

    @Nullable
    private ItemEntity look(ServerPlayer p, String what) {
        Sights.Sight s = Sights.find(Sights.of(me, p), what, Sights.Kind.ITEM);
        return s != null && s.entity() instanceof ItemEntity i && Sights.matches(i.getItem(), what) ? i : null;
    }

    /** A chest near by with one of those in it (one that's been opened before: nobody goes breaking into things). */
    @Nullable
    private BlockPos box(ServerLevel level, String what) {
        BlockPos from = me.blockPosition(), best = null;
        for (BlockPos q : BlockPos.betweenClosed(from.offset(-12, -3, -12), from.offset(12, 4, 12))) {
            if (!level.getBlockState(q).hasBlockEntity() || best != null && q.distSqr(from) >= best.distSqr(from)) continue;
            if (holds(level, q, what) >= 0) best = q.immutable();
        }
        return best;
    }

    private static int holds(ServerLevel level, BlockPos q, String what) {
        if (!(level.getBlockEntity(q) instanceof BaseContainerBlockEntity c) || c instanceof RandomizableContainerBlockEntity r && r.getLootTable() != null) return -1;
        for (int i = 0; i < c.getContainerSize(); i++) if (Sights.matches(c.getItem(i), what)) return i;
        return -1;
    }

    private void lid(ServerLevel level, boolean open) {
        level.blockEvent(chest, level.getBlockState(chest).getBlock(), 1, open ? 1 : 0);
        boolean barrel = level.getBlockState(chest).is(net.minecraft.world.level.block.Blocks.BARREL);
        level.playSound(null, chest, open ? barrel ? SoundEvents.BARREL_OPEN : SoundEvents.CHEST_OPEN : barrel ? SoundEvents.BARREL_CLOSE : SoundEvents.CHEST_CLOSE, SoundSource.BLOCKS, 0.5f, 0.95f);
        if (open) me.swing(InteractionHand.MAIN_HAND);
    }

    private void take(ServerLevel level, String what) {
        int i = holds(level, chest, what);
        if (i < 0 || !(level.getBlockEntity(chest) instanceof BaseContainerBlockEntity c)) return;
        ItemStack got = c.removeItem(i, 16);
        c.setChanged();
        n.keep(got);
    }

    /** Picked up off the ground. */
    private void pocket(ItemEntity i) {
        ItemStack got = i.getItem().copy();
        me.take(i, got.getCount());
        i.discard();
        n.keep(got);
    }

    /** Handed over, if they've got one on them. */
    private boolean give(ServerPlayer p, String what) {
        for (ItemStack s : new ArrayList<>(n.pocket)) {
            if (!Sights.matches(s, what)) continue;
            n.pocket.remove(s);
            me.getLookControl().setLookAt(p, 60f, 60f);
            me.gesture(ProxyEntity.OFFER);
            Vec3 from = me.getEyePosition().add(0, -0.35, 0), way = p.position().add(0, 1, 0).subtract(from);
            ItemEntity i = new ItemEntity(me.level(), from.x, from.y, from.z, s);
            i.setDeltaMovement(way.scale(0.13).add(0, 0.12, 0));
            i.setPickUpDelay(8);
            i.setTarget(p.getUUID()); // (it's for them)
            me.level().addFreshEntity(i);
            return true;
        }
        return false;
    }

    /** The legs of it: nothing else gets a say in where they go while they're at something. */
    static final class Run extends Goal {
        private final ProxyEntity me;

        Run(ProxyEntity me) {
            this.me = me;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            Named n = me.named();
            return n != null && n.errand.busy() && me.getTarget() == null && !n.parleying() && n.partner() != null;
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void start() {
            me.getNavigation().stop();
        }

        @Override
        public void tick() {
            Named n = me.named();
            if (n != null) n.errand.tick();
        }
    }

    @Override
    public String toString() {
        return now == null ? "nothing" : (now + " " + part).toLowerCase(Locale.ROOT);
    }
}
