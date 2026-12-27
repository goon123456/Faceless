package com.faceless.haunt;

import com.faceless.entity.AtHome;
import com.faceless.entity.NamedProxy;
import com.faceless.entity.ProxyEntity;
import com.faceless.registry.ModEntities;
import com.faceless.world.ProxyHouse;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;

/** The houses, and the life in them (run by FacelessGameTests). Each gives back what's wrong, or null. */
public final class HomesTests {
    private HomesTests() {}

    /** It's all written down: a bed each, somewhere to be at every time of day, something to say; and nobody talks who doesn't live there. */
    @Nullable
    public static String written() {
        int live = 0;
        for (ProxyHouse h : ProxyHouse.values()) {
            HomePlans.Plan p = HomePlans.of(h);
            if (p == null) return h.key + " isn't in homes.txt";
            for (NamedProxy n : p.live()) {
                live++;
                if (!p.beds().containsKey(n)) return n.key + " has no bed";
                for (char part : new char[]{'d', 's', 'e'}) {
                    if (part != 's' && p.spots().stream().noneMatch(s -> s.suits(n, part))) return n.key + " has nothing to do at " + part;
                }
                for (String topic : new String[]{"hear", "caught", "lost", "friend", "alone", "him"}) {
                    if (HomePlans.says(topic, n)[0].equals("*looks round.")) return n.key + " has nothing to say for " + topic;
                }
            }
            for (HomePlans.Talk t : p.talks()) {
                if (t.lines().size() < 2) return h.key + ": a talk with nothing in it";
                for (HomePlans.Line l : t.lines()) if (!t.who().contains(l.who()) || !p.live().contains(l.who())) return l.who().key + " doesn't belong in: " + l.says();
            }
        }
        return live == 15 ? null : "fifteen of them have homes: " + live;
    }

    static void ground(ServerLevel level, BlockPos mid, int out, boolean clear) {
        for (int x = -out; x <= out; x++) for (int z = -out; z <= out; z++) {
            for (int y = 0; y < 22; y++) {
                BlockPos q = mid.offset(x, y, z);
                if (!level.getBlockState(q).isAir()) level.setBlock(q, Blocks.AIR.defaultBlockState(), 2 | 16);
            }
            for (int y = -4; y < 0; y++) level.setBlock(mid.offset(x, y, z), clear ? Blocks.AIR.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState(), 2 | 16);
        }
    }

    /** Every house, built: into open air and nothing else, footings down to the ground, and everywhere anybody has to be in it can be got to. */
    @Nullable
    public static String built(ServerLevel level, BlockPos mid) {
        List<String> wrong = new ArrayList<>();
        int turn = 0;
        for (ProxyHouse h : ProxyHouse.values()) {
            ground(level, mid, 26, false);
            ProxyHouse.Site s = h.site(mid.getX(), mid.getY(), mid.getZ(), Rotation.values()[turn++ % 4]);
            HomePlans.Plan plan = HomePlans.of(h);
            // (something in the way, where the wall's going to be; and lower ground at one corner)
            BoundingBox b = s.box(0);
            BlockPos flower = null;
            for (BlockPos q : BlockPos.betweenClosed(b.minX() + 1, mid.getY(), b.minZ() + 1, b.maxX() - 1, mid.getY(), b.maxZ() - 1)) if (flower == null && s.at(4, 0, 4).equals(q)) flower = q.immutable();
            level.setBlock(flower, Blocks.POPPY.defaultBlockState(), 2 | 16);
            BlockPos low = s.at(2, 0, 2);
            level.setBlock(low.below(), Blocks.AIR.defaultBlockState(), 2 | 16);
            level.setBlock(low.below(2), Blocks.AIR.defaultBlockState(), 2 | 16);
            ProxyHouse.build(level, s, null, level.random);
            if (!level.getBlockState(flower).is(Blocks.POPPY)) wrong.add(h.key + ": built over a flower");
            if (h != ProxyHouse.TENT && level.getBlockState(low.below(2)).isAir()) wrong.add(h.key + ": nothing under the floor where the ground's lower");
            level.setBlock(flower, level.getBlockState(s.at(5, 0, 4)).isAir() ? Blocks.STONE.defaultBlockState() : level.getBlockState(s.at(5, 0, 4)), 2 | 16);
            ProxyHouse.build(level, s, null, level.random); // (twice makes no difference)
            for (NamedProxy n : plan.live()) {
                BlockPos bed = plan.beds().get(n);
                if (!(level.getBlockState(s.at(bed.getX(), bed.getY(), bed.getZ())).getBlock() instanceof BedBlock)) wrong.add(h.key + ": no bed for " + n.key);
            }
            ProxyEntity e = ModEntities.PROXY.get().create(level);
            e.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.FOLLOW_RANGE).setBaseValue(40); // (what any of them has)
            e.getNavigation().setMaxVisitedNodesMultiplier(com.faceless.entity.AtHome.THOROUGH);
            BlockPos door = s.doorstep();
            for (HomePlans.Spot q : plan.spots()) {
                Vec3 at = s.at(q.at().x, q.at().y, q.at().z);
                String where = h.key + " " + q.at() + " (" + (q.who() == null ? "*" : q.who().key) + ", " + q.doing() + ")";
                if (q.pose() != ProxyEntity.SITTING && !level.noCollision(e.getDimensions(Pose.STANDING).makeBoundingBox(at).deflate(0.05, 0.02, 0.05).move(0, 0.05, 0))) wrong.add(where + ": something's in the way");
                if (level.noCollision(e.getDimensions(Pose.STANDING).makeBoundingBox(at).deflate(0.1).move(0, -0.75, 0))) wrong.add(where + ": there's nothing under them");
                HomePlans.Ladder l = plan.ladder();
                boolean up = l != null && q.at().y >= l.top().getY() - 0.6;
                reach(level, e, up ? s.at(l.top().getX(), l.top().getY(), l.top().getZ()) : door, at, where, wrong);
            }
            HomePlans.Ladder l = plan.ladder();
            if (l != null) {
                reach(level, e, door, s.at(l.foot().getX(), l.foot().getY(), l.foot().getZ()).getBottomCenter(), h.key + ": the foot of the ladder", wrong);
                for (int y = l.foot().getY(); y < l.top().getY(); y++) if (!level.getBlockState(s.at(l.x(), y, l.z())).is(Blocks.LADDER)) wrong.add(h.key + ": no rung at " + y);
            }
            for (NamedProxy n : plan.live()) {
                BlockPos bed = plan.beds().get(n);
                boolean up = l != null && bed.getY() >= l.top().getY();
                reach(level, e, up ? s.at(l.top().getX(), l.top().getY(), l.top().getZ()) : door, s.at(bed.getX(), bed.getY(), bed.getZ()).getBottomCenter(), h.key + ": " + n.key + "'s bed", wrong);
            }
            e.discard();
        }
        ground(level, mid, 26, true);
        return wrong.isEmpty() ? null : wrong.size() + " things: " + String.join("; ", wrong);
    }

    private static void reach(ServerLevel level, ProxyEntity e, BlockPos from, Vec3 to, String where, List<String> wrong) {
        e.moveTo(from.getX() + 0.5, from.getY(), from.getZ() + 0.5, 0f, 0f);
        e.setOnGround(true);
        var path = e.getNavigation().createPath(BlockPos.containing(to), 1);
        var end = path == null ? null : path.getEndNode();
        if (end == null || Math.hypot(end.x + 0.5 - to.x, end.z + 0.5 - to.z) > 1.6 || Math.abs(end.y - to.y) > 1.7) {
            wrong.add(where + ": can't be got to" + (end == null ? "" : " (as far as " + end.x + " " + end.y + " " + end.z + " for " + BlockPos.containing(to).toShortString() + ")"));
        }
    }

    /** Somebody comes near, and they're in; what they can see and hear; and being caught. */
    @Nullable
    public static String life(ServerPlayer p, BlockPos mid) {
        ServerLevel level = p.serverLevel();
        long was = level.getDayTime();
        ground(level, mid, 26, false);
        ProxyHouse.Site s = ProxyHouse.CABIN.site(mid.getX(), mid.getY(), mid.getZ(), Rotation.NONE);
        ProxyHouse.build(level, s, null, level.random);
        for (NamedProxy n : NamedProxy.values()) NamedProxies.clear(level.getServer(), n);
        NamedProxies.reset(level.getServer());
        try {
            level.setDayTime(12600);
            BlockPos off = s.doorstep().relative(s.front(), 12);
            p.moveTo(off.getX() + 0.5, off.getY(), off.getZ() + 0.5, s.front().toYRot(), 0f); // (looking away)
            Homes.visitNow(level, s);
            for (NamedProxy n : HomePlans.of(ProxyHouse.CABIN).live()) {
                ProxyEntity e = Homes.in(n);
                if (e == null || e.named() == null || e.named().home() == null) return n.key + " isn't at home: " + Homes.why(level, s, n);
                if (!s.holds(e.position())) return n.key + " isn't in the house: " + e.position();
                if (e.wants(p)) return n.key + " goes for somebody they haven't noticed";
                if (!NamedProxies.get(level.getServer()).free(n, level.getServer().overworld().getGameTime())) return n.key + " can't be sent for, though nobody'd see them go";
            }
            // sent for, from the supper table: gone from there, and wherever they were wanted
            ProxyEntity masky = NamedProxies.spawn(level, NamedProxy.MASKY, off.above(0).east(3), null, null);
            if (masky == null || Homes.in(NamedProxy.MASKY) != null) return "Masky can't be in two places";
            Homes.visitNow(level, s);
            if (Homes.in(NamedProxy.MASKY) != null) return "Masky came home while they were out";
            masky.named().dismiss();
            // what they notice
            ProxyEntity toby = Homes.in(NamedProxy.TOBY);
            toby.moveTo(off.getX() + 0.5, off.getY(), off.getZ() - 7.5, 0f, 0f);
            toby.setYHeadRot(0f);
            level.setDayTime(6000);
            level.updateSkyBrightness();
            float plain = Homes.senses(level, toby, p);
            p.setPose(Pose.CROUCHING);
            p.setShiftKeyDown(true);
            float low = Homes.senses(level, toby, p);
            toby.setYHeadRot(180f);
            float behind = Homes.senses(level, toby, p);
            if (!(plain > low && low > 0 && behind == 0)) return "seen standing " + plain + ", crouched " + low + ", from behind " + behind;
            p.setShiftKeyDown(false);
            p.setPose(Pose.STANDING);
            // half sure, then sure
            Homes.noise(p, toby.position(), 60f, 10);
            AtHome a = toby.named().home();
            if (a.noticed.getOrDefault(p.getUUID(), 0f) < Homes.WONDER || a.startled == null || toby.getTarget() != null) return "a noise by them makes them look round, and no more: " + a.noticed;
            Homes.noise(p, toby.position(), 90f, 10);
            if (!a.chasing(p) || !toby.wants(p)) return "and another, and they've caught you";
            ProxyEntity hoodie = Homes.in(NamedProxy.HOODIE);
            if (hoodie == null || hoodie.wants(p)) return "the other one hasn't seen anything itself yet";
            return null;
        } finally {
            Homes.forget(level.getServer(), s);
            for (NamedProxy n : NamedProxy.values()) NamedProxies.clear(level.getServer(), n);
            NamedProxies.reset(level.getServer());
            level.setDayTime(was);
            level.updateSkyBrightness();
            ground(level, mid, 26, true);
        }
    }
}
