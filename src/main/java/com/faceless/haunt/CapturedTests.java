package com.faceless.haunt;

import com.faceless.entity.NamedProxy;
import com.faceless.entity.ProxyEntity;
import com.faceless.registry.ModAttachments;
import com.faceless.world.ProxyHouse;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Being taken alive (run by FacelessGameTests). Each gives back what's wrong, or null. */
public final class CapturedTests {
    private CapturedTests() {}

    private static boolean fits(ServerLevel level, Vec3 at) {
        return level.noCollision(EntityType.PLAYER.getDimensions().makeBoundingBox(at).deflate(0.02).move(0, 0.04, 0));
    }

    /** Every room they'd keep somebody in: there's a door, places to stand on both sides of it, somewhere for their things, and no other way out. */
    @Nullable
    public static String rooms(ServerLevel level, BlockPos mid) {
        List<String> wrong = new ArrayList<>();
        int turn = 1;
        for (ProxyHouse h : ProxyHouse.values()) {
            Captured.Cell c = Captured.cell(h);
            if (c == null) continue;
            HomesTests.ground(level, mid, 26, false);
            ProxyHouse.Site s = h.site(mid.getX(), mid.getY(), mid.getZ(), Rotation.values()[turn++ % 4]);
            ProxyHouse.build(level, s, null, level.random);
            BlockPos door = s.at(c.door().getX(), c.door().getY(), c.door().getZ());
            if (!(level.getBlockState(door).getBlock() instanceof DoorBlock d)) {
                wrong.add(h.key + ": no door, but " + level.getBlockState(door));
                continue;
            }
            d.setOpen(null, level, level.getBlockState(door), door, false);
            Vec3 wake = s.at(c.wake().x, c.wake().y, c.wake().z), out = s.at(c.outside().x, c.outside().y, c.outside().z);
            if (!fits(level, wake) || fits(level, wake.add(0, -0.6, 0))) wrong.add(h.key + ": nowhere to wake up at " + c.wake());
            if (!fits(level, out) || fits(level, out.add(0, -0.6, 0))) wrong.add(h.key + ": nowhere to stand outside the door");
            if (!Captured.inCell(s, wake) || Captured.inCell(s, out)) wrong.add(h.key + ": which side of the door is which?");
            BlockPos things = s.at(c.things().getX(), c.things().getY(), c.things().getZ());
            if (!(level.getBlockEntity(things) instanceof Container)) wrong.add(h.key + ": their things aren't in anything, but " + level.getBlockState(things));
            if (Captured.inCell(s, things.getCenter())) wrong.add(h.key + ": their things are in there with them");
            // as far as anybody could get from there, by walking and jumping, with the door shut
            Set<BlockPos> been = new HashSet<>();
            ArrayDeque<BlockPos> next = new ArrayDeque<>();
            BlockPos from = BlockPos.containing(wake.add(0, 0.2, 0));
            next.add(from);
            been.add(from);
            while (!next.isEmpty()) {
                BlockPos at = next.poll();
                if (!Captured.inCell(s, at.getBottomCenter())) {
                    wrong.add(h.key + ": there's another way out, by " + at.subtract(s.origin()) + " in " + s.turn());
                    break;
                }
                boolean stood = !open(level, at.below()); // (nobody jumps off nothing)
                if (!stood && open(level, at.below()) && been.add(at.below())) next.add(at.below());
                for (Direction way : Direction.Plane.HORIZONTAL) for (int up = stood ? 1 : 0; up >= -2; up--) {
                    BlockPos to = at.relative(way).above(up);
                    if (been.contains(to) || !open(level, to) || !open(level, to.above()) || up == 1 && !open(level, at.above(2))) continue;
                    been.add(to);
                    next.add(to);
                }
            }
        }
        HomesTests.ground(level, mid, 26, true);
        return wrong.isEmpty() ? null : String.join("; ", wrong);
    }

    private static boolean open(ServerLevel level, BlockPos at) {
        return level.getBlockState(at).getCollisionShape(level, at).isEmpty();
    }

    /** Knocked out, and what comes of it: the room, the bolt, whoever hears, being dragged back, and being let go. */
    @Nullable
    public static String taken(ServerPlayer p, BlockPos mid) {
        ServerLevel level = p.serverLevel();
        MinecraftServer server = level.getServer();
        long was = level.getDayTime();
        HomesTests.ground(level, mid, 26, false);
        ProxyHouse.Site s = ProxyHouse.CABIN.site(mid.getX(), mid.getY(), mid.getZ(), Rotation.NONE);
        ProxyHouse.build(level, s, null, level.random);
        for (NamedProxy n : NamedProxy.values()) NamedProxies.clear(server, n);
        NamedProxies.reset(server);
        Bonds.forgetAll(p);
        Captured.State c = p.getData(ModAttachments.HAUNT).captured;
        List<Homes.Known> others = Homes.houses(server);
        try {
            level.setDayTime(16000);
            BlockPos off = s.doorstep().relative(s.front(), 8);
            p.moveTo(off.getX() + 0.5, off.getY(), off.getZ() + 0.5, s.front().toYRot(), 0f);
            Homes.visitNow(level, s);
            p.getInventory().clearContent();
            p.getInventory().setItem(3, new ItemStack(Items.DIAMOND_PICKAXE));
            p.getInventory().setItem(20, new ItemStack(Items.COBBLESTONE, 40));
            p.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
            p.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.TORCH, 5));
            // the blow that would have done it, from one of them who's caught you there
            ProxyEntity toby = Homes.in(NamedProxy.TOBY);
            if (toby == null) return "Toby isn't at home: " + Homes.why(level, s, NamedProxy.TOBY);
            Captured.surely = true;
            p.invulnerableTime = 0;
            p.hurt(level.damageSources().mobAttack(toby), 90f);
            if (!p.isAlive() || p.getHealth() <= 0f) return "that killed them";
            if (!c.held || !c.taking) return "they're not being taken anywhere";
            if (toby.wants(p)) return "Toby's still after them";
            p.invulnerableTime = 0;
            p.hurt(level.damageSources().cactus(), 5f);
            if (p.getHealth() < 1f) return "they can be hurt on the way there";
            // there
            c.takingAt -= 100;
            Captured.step(p);
            if (c.taking || !Captured.inCell(s, p.position())) return "they're not in the room, but at " + p.position() + " (taking " + c.taking + ")";
            if (!p.getInventory().isEmpty() || c.things.size() != 4) return "their things: " + c.things.size() + " kept, " + (p.getInventory().isEmpty() ? "none" : "some") + " still on them";
            HauntData back = new HauntData();
            CompoundTag saved = p.getData(ModAttachments.HAUNT).serializeNBT(level.registryAccess());
            back.deserializeNBT(level.registryAccess(), saved);
            if (!back.captured.held || back.captured.things.size() != 4 || back.captured.site != c.site || back.captured.due != c.due) return "it isn't saved";
            Captured.step(p);
            BlockPos door = s.at(8, 1, 3);
            if (!Captured.isBolted(s) || level.getBlockState(door).getValue(DoorBlock.OPEN)) return "the door isn't shut";
            if (!Captured.use(p, door, InteractionHand.MAIN_HAND) || level.getBlockState(door).getValue(DoorBlock.OPEN)) return "the door just opens";
            for (NamedProxy n : HomePlans.of(ProxyHouse.CABIN).live()) {
                ProxyEntity e = Homes.in(n);
                if (e != null && Captured.inCell(s, e.position())) return n.key + " is in there with them";
            }
            // somebody hears that
            Captured.listenOut(s);
            Homes.noise(p, door.getCenter(), 200f, 12);
            ProxyEntity comes = null;
            for (ProxyEntity e : Homes.at(s)) if (e.named().home().doing.contains("locked")) comes = e;
            if (comes == null) return "nobody comes to see what the noise is";
            if (comes.getTarget() != null || comes.named().home().chasing != null) return "they go for them, through the door";
            Vec3 at = s.at(7.5, 1, 3.5);
            comes.moveTo(at.x, at.y, at.z, 0f, 0f);
            c.workedAt = server.getTickCount();
            if (c.bolt <= 0) return "nothing's happened to the bolt";
            Captured.rooms(server);
            if (!level.getBlockState(door).getValue(DoorBlock.OPEN)) return "they don't open the door";
            if (c.bolt != 0f) return "they don't mind about the bolt";
            // out past them, and seen; and caught
            Captured.step(p);
            p.moveTo(s.at(5.5, 1, 6.5).x, s.at(5.5, 1, 6.5).y, s.at(5.5, 1, 6.5).z, 0f, 0f);
            Captured.step(p);
            if (Captured.shutIn(p) || !Captured.held(p)) return "they're out of the room, and still in the house";
            Homes.struck(comes, p);
            if (!comes.wants(p)) return comes.who().key + " doesn't come after them";
            long due = c.due;
            float hp = p.getHealth();
            p.invulnerableTime = 0;
            p.hurt(level.damageSources().mobAttack(comes), 90f);
            if (p.getHealth() < hp || !c.taking || c.tries != 1 || c.due >= due) return "they aren't dragged back";
            c.takingAt -= 100;
            Captured.step(p);
            if (!Captured.inCell(s, p.position()) || !Captured.isBolted(s) || level.getBlockState(door).getValue(DoorBlock.OPEN)) return "they aren't put back";
            // the bolt, all the way
            for (int i = 0; i < Captured.GOES * 2 && Captured.isBolted(s); i++) {
                c.workedAt = -1000;
                Captured.use(p, door, InteractionHand.MAIN_HAND);
            }
            if (Captured.isBolted(s) || Captured.use(p, door, InteractionHand.MAIN_HAND)) return "the bolt never gives";
            // talked round: the door's open, and here are their things
            c.takingAt = 0;
            Captured.forgetRooms();
            Captured.step(p);
            ProxyEntity hoodie = Homes.in(NamedProxy.HOODIE);
            if (hoodie == null || !Captured.keeping(p, hoodie)) return "Hoodie isn't keeping them";
            Captured.said(p, hoodie, 1);
            if (!Captured.isBolted(s)) return "one word, and they let them out";
            Captured.said(p, hoodie, 3);
            Captured.said(p, hoodie, 3);
            hoodie.moveTo(at.x, at.y, at.z, 0f, 0f);
            Captured.rooms(server);
            if (Captured.isBolted(s) || !level.getBlockState(door).getValue(DoorBlock.OPEN)) return "Hoodie doesn't open the door";
            if (!Bonds.holds(p, NamedProxy.HOODIE)) return "Hoodie would still hurt them";
            if (!p.getInventory().getItem(3).is(Items.DIAMOND_PICKAXE) || p.getInventory().getItem(20).getCount() != 40 || !p.getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE)
                    || p.getOffhandItem().getCount() != 5 || !c.things.isEmpty()) return "they don't get everything back";
            // and away
            for (ProxyEntity e : Homes.at(s)) e.setTarget(null);
            p.moveTo(mid.getX() + 0.5, mid.getY(), mid.getZ() + 60.5, 0f, 0f);
            Captured.step(p);
            if (Captured.held(p)) return "they've got away, and they're still held";
            if (Homes.site(server, s.origin().asLong()) == null) return "the house has been forgotten";
            return null;
        } finally {
            Captured.surely = null;
            Captured.letGo(p);
            Captured.forgetRooms();
            Bonds.forgetAll(p);
            Homes.forget(server, s);
            for (NamedProxy n : NamedProxy.values()) NamedProxies.clear(server, n);
            NamedProxies.reset(server);
            level.setDayTime(was);
            level.updateSkyBrightness();
            level.getEntities((net.minecraft.world.entity.Entity) null, new AABB(mid).inflate(30), e -> e instanceof net.minecraft.world.entity.item.ItemEntity).forEach(net.minecraft.world.entity.Entity::discard);
            HomesTests.ground(level, mid, 26, true);
        }
    }

    /** What the named ones say about a cough; and one who cares comes with something for it. */
    @Nullable
    public static String caring(ServerPlayer p, BlockPos at) {
        for (NamedProxy n : NamedProxy.values()) for (String topic : new String[]{"cough", "tonic"}) {
            String[] all = HomePlans.says(topic, n);
            if (all.length < 2) return n.key + " has nothing to say about a " + topic;
            for (String l : all) {
                if (l.isBlank() || l.length() > 150) return n.key + ": too long, or nothing: " + l;
                var mode = com.faceless.ai.Personas.of(n).mode();
                if (mode == com.faceless.ai.Personas.Mode.SILENT && !l.startsWith("*")) return n.key + " never speaks, but: " + l;
                if (mode == com.faceless.ai.Personas.Mode.SPEAKS && l.startsWith("*")) return n.key + " speaks, but: " + l;
            }
        }
        ServerLevel level = p.serverLevel();
        HauntData d = p.getData(ModAttachments.HAUNT);
        long now = level.getServer().overworld().getGameTime();
        for (NamedProxy n : NamedProxy.values()) NamedProxies.clear(level.getServer(), n);
        NamedProxies.reset(level.getServer());
        Bonds.forgetAll(p);
        try {
            d.sickStage = 2;
            d.sickUntil = now + HauntData.DAY;
            d.nextTonic = 0;
            Caring.tick(p, d, now);
            if (d.nextTonic <= now) return "they've heard about it before it's started";
            // nobody cares yet
            ProxyEntity toby = NamedProxies.spawn(level, NamedProxy.TOBY, at.offset(3, 0, 0), null, null);
            if (toby == null || toby.named() == null) return "no Toby";
            toby.named().visit(p, 2000, com.faceless.entity.Named.Why.VISIT);
            p.setOnGround(true);
            Caring.tick(p, d, d.nextTonic);
            if (p.getInventory().countItem(com.faceless.registry.ModItems.BITTER_TONIC.get()) != 0) return "Toby brings something for somebody he doesn't know";
            Bonds.of(p, NamedProxy.TOBY).trust = 80;
            Bonds.of(p, NamedProxy.TOBY).peaceUntil = now + HauntData.DAY * 9;
            if (!Bonds.cares(p, NamedProxy.TOBY)) return "Toby doesn't care, at 80";
            p.setOnGround(true);
            Caring.tick(p, d, d.nextTonic);
            if (p.getInventory().countItem(com.faceless.registry.ModItems.BITTER_TONIC.get()) != 1) return "Toby's right there, and hasn't got anything for that cough";
            if (d.nextTonic < now + HauntData.DAY / 2) return "and again, straight away";
            // come specially
            d.tonicFrom = NamedProxy.TOBY;
            Bonds.arrived(p, toby, com.faceless.entity.Named.Why.VISIT);
            if (p.getInventory().countItem(com.faceless.registry.ModItems.BITTER_TONIC.get()) != 2 || d.tonicFrom != null) return "he's come with it, and doesn't hand it over";
            Sickness.cure(p, d);
            Caring.tick(p, d, now);
            if (d.nextTonic != 0) return "they're well, and it's still on the way";
            return null;
        } finally {
            Sickness.cure(p, d);
            Bonds.forgetAll(p);
            Caring.clear();
            for (NamedProxy n : NamedProxy.values()) NamedProxies.clear(level.getServer(), n);
            NamedProxies.reset(level.getServer());
        }
    }
}
