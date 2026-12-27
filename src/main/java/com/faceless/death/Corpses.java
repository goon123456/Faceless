package com.faceless.death;

import net.minecraft.util.Mth;

import com.faceless.Faceless;
import com.faceless.config.FacelessConfig;
import com.faceless.entity.CorpseEntity;
import com.faceless.haunt.Backstab;
import com.faceless.haunt.Butcher;
import com.faceless.item.MaskItem;
import com.faceless.registry.ModAttachments;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Nothing vanishes when it dies any more: it leaves a body (see {@link CorpseEntity}) with its drops
 * inside, a pool of blood under it, and no red flash or puff of smoke. Only things with no real body
 * (slimes, blazes, ghosts, him) still vanish. Mob farms don't fill up with bodies: past a limit in one
 * place, the oldest bodies go first, and in a place where many died very recently things just drop.
 */
public final class Corpses {
    private Corpses() {}

    public static final TagKey<EntityType<?>> NO_CORPSE = TagKey.create(Registries.ENTITY_TYPE, Faceless.id("no_corpse"));
    /** At most this many bodies within 32 blocks of each other (the oldest go first). */
    private static final int AREA_LIMIT = 24;
    /** More deaths than this nearby in the last minute: a farm. Things just drop. */
    private static final int FARM_DEATHS = 8;

    /** The body each dying thing left, until its drops have gone into it (this same tick). */
    private static final Map<UUID, CorpseEntity> FRESH = new ConcurrentHashMap<>();
    /** A player's things as they had them the moment they died (so their body holds them the same way). */
    private static final Map<UUID, ItemStack[]> HAD = new ConcurrentHashMap<>();
    /** Mobs that died this tick, to take away at the end of it (before the game's own puff of smoke). */
    private static final List<LivingEntity> DYING = new ArrayList<>();

    public static boolean enabled() {
        return FacelessConfig.corpses();
    }

    // ================================================================ dying

    public static void onDeath(LivingDeathEvent event) {
        if (event.isCanceled() || !enabled()) return;
        LivingEntity dead = event.getEntity();
        if (!(dead.level() instanceof ServerLevel level) || !leavesBody(dead)) return;
        var source = event.getSource();
        if (source.is(Butcher.TORN) || source.is(Butcher.BEHEADED)) {
            // he tore them apart: their remains are already there (and what a player had goes in with them: see onDrops)
            if (dead instanceof Player p) HAD.put(p.getUUID(), had(p));
            return;
        }
        if (farmed(level, dead)) return;
        CorpseEntity body = bodyOf(dead);
        // died on his branch: the body stays on it, like his others (haunt/Impaling)
        if (dead instanceof net.minecraft.server.level.ServerPlayer sp && com.faceless.haunt.Impaling.bodyOnBranch(sp, body)) {
            level.addFreshEntity(body);
            FRESH.put(dead.getUUID(), body);
            HAD.put(sp.getUUID(), had(sp));
            Bleeding.pool(level, dead);
            return;
        }
        net.minecraft.server.level.ServerPlayer killer = com.faceless.haunt.Partners.worker(source.getEntity()); // (you, or the one he sent with you)
        if (killer != null) body.setKiller(killer.getUUID());
        boolean backstab = source.is(Backstab.BACKSTAB);
        CorpseEntity.Lie lie = lieFor(dead, backstab);
        body.setLie(lie);
        // it goes down where it stood, the way the blow pushed it, still moving the way it was
        Ragdoll.Shape shape = Ragdoll.shapeOf(dead);
        Ragdoll rd = Ragdoll.standing(shape, dead.getBbWidth(), dead.getBbHeight(), dead.yBodyRot, dead.getX(), dead.getY(),
                dead.getZ(), Ragdoll.onItsBack(shape, dead.getBbWidth(), dead.getBbHeight()));
        double[] way = body.fallDirection(lie, dead.yBodyRot);
        var from = source.getSourcePosition();
        if (from != null) {
            var away = dead.position().subtract(from).multiply(1, 0, 1);
            if (away.lengthSqr() > 1e-4) {
                away = away.normalize();
                way = new double[] {away.x, away.z};
            }
        }
        rd.collapse(way[0], way[1], dead.getRandom());
        // (most of the blow that killed it, and of the way it was running)
        var moving = dead.getDeltaMovement();
        double cap = shape.person() ? 0.25 : 0.2, part = shape.person() ? 0.45 : 0.35;
        rd.pushAll(Mth.clamp(moving.x * part, -cap, cap), Mth.clamp(moving.y, -1, shape.person() ? 0.12 : 0), Mth.clamp(moving.z * part, -cap, cap));
        body.startRagdoll(rd);
        makeRoom(level, dead);
        level.addFreshEntity(body);
        FRESH.put(dead.getUUID(), body);
        if (dead instanceof Player p) HAD.put(p.getUUID(), had(p));
        Bleeding.pool(level, dead);
        if (!(dead instanceof Player)) DYING.add(dead);
    }

    /**
     * A player's drops go into their body, just as they had them (see {@link #bodySlot}); anything else they dropped
     * (another mod's slots) in the spare places. A creature's are left where they fall.
     */
    public static void onDrops(LivingDropsEvent event) {
        CorpseEntity body = FRESH.remove(event.getEntity().getUUID());
        ItemStack[] had = HAD.remove(event.getEntity().getUUID());
        if (event.isCanceled() || !(event.getEntity() instanceof Player)) return;
        net.minecraft.world.Container into = body != null ? body.items : null;
        if (into == null && (event.getSource().is(Butcher.TORN) || event.getSource().is(Butcher.BEHEADED))) {
            // torn apart: what they had is on what's left of them (the piece with their chest and back on it)
            com.faceless.entity.RemainsEntity best = null;
            for (var piece : event.getEntity().level().getEntitiesOfClass(com.faceless.entity.RemainsEntity.class,
                    event.getEntity().getBoundingBox().inflate(24), r -> event.getEntity().getUUID().equals(r.owner()))) {
                var part = piece.part();
                boolean chest = part == com.faceless.entity.RemainsEntity.Part.TOP || part == com.faceless.entity.RemainsEntity.Part.LEFT
                        || part == com.faceless.entity.RemainsEntity.Part.BODY;
                if (best == null || chest) best = piece;
            }
            if (best != null) into = best.items;
        }
        if (into == null) return;
        boolean[] placed = new boolean[PLAYER_SLOTS];
        for (Iterator<ItemEntity> it = event.getDrops().iterator(); it.hasNext(); ) {
            ItemStack st = it.next().getItem();
            int at = -1;
            for (int k = 0; had != null && k < PLAYER_SLOTS && at < 0; k++) {
                if (!placed[k] && !had[k].isEmpty() && ItemStack.matches(had[k], st) && into.getItem(bodySlot(k)).isEmpty()) {
                    placed[k] = true;
                    at = bodySlot(k);
                }
            }
            for (int i = 0; i < SPARE.length && at < 0; i++) if (into.getItem(SPARE[i]).isEmpty()) at = SPARE[i];
            if (at < 0) continue; // (no room: it stays on the ground)
            into.setItem(at, st.copy());
            it.remove();
        }
        if (body == null) return;
        // (a creature's drops just fall on the ground by it, as they always have: only people carry things on their bodies)
        if (body.items.countItem(com.faceless.registry.ModItems.MASK.get()) > 0) {
            CompoundTag l = body.looks().copy();
            l.putBoolean("maskInside", true);
            body.setLooks(l);
        }
    }

    /** The end of every tick: the mobs that died go (their body's already there), with no puff of smoke. */
    public static void onServerTick(ServerTickEvent.Post event) {
        FRESH.clear();
        HAD.clear();
        if (DYING.isEmpty()) return;
        for (LivingEntity e : DYING) {
            if (!e.isRemoved() && e.isDeadOrDying()) e.remove(Entity.RemovalReason.KILLED);
        }
        DYING.clear();
    }

    public static boolean leavesBody(LivingEntity e) {
        if (e.getType().is(NO_CORPSE)) return false;
        if (e instanceof Player p) return !p.isSpectator();
        return true;
    }

    /** How they fall: people mostly on their backs, face down if stabbed in the back; animals on their side. */
    private static CorpseEntity.Lie lieFor(LivingEntity dead, boolean backstab) {
        if (backstab) return CorpseEntity.Lie.FACE;
        boolean humanish = dead instanceof Player || dead instanceof AbstractVillager || dead instanceof net.minecraft.world.entity.monster.AbstractIllager
                || dead instanceof net.minecraft.world.entity.monster.Zombie || dead instanceof net.minecraft.world.entity.monster.AbstractSkeleton
                || dead instanceof net.minecraft.world.entity.monster.piglin.AbstractPiglin || dead instanceof net.minecraft.world.entity.monster.Witch;
        if (!humanish) return CorpseEntity.Lie.SIDE;
        return dead.getRandom().nextInt(4) == 0 ? CorpseEntity.Lie.FACE : CorpseEntity.Lie.BACK;
    }

    // ================================================================ what the body looks like

    /** A body that looks like {@code dead}, where it fell. (Not yet in the world.) */
    public static CorpseEntity bodyOf(LivingEntity dead) {
        CorpseEntity body = CorpseEntity.create(dead.level());
        CompoundTag looks = new CompoundTag();
        if (dead instanceof Player p) {
            looks.putString("kind", "faceless:person");
            looks.putString("skin", "player:" + p.getUUID());
            ResolvableProfile.CODEC.encodeStart(NbtOps.INSTANCE, new ResolvableProfile(p.getGameProfile()))
                    .resultOrPartial(e -> {}).ifPresent(t -> looks.put("profile", t));
            looks.putBoolean("masked", MaskItem.wearing(p));
            looks.putString("name", p.getGameProfile().getName());
        } else {
            looks.putString("kind", EntityType.getKey(dead.getType()).toString());
            CompoundTag data = new CompoundTag();
            dead.saveWithoutId(data);
            for (String k : STRIP) data.remove(k);
            looks.put("data", data);
            looks.putByte("shape", (byte) Ragdoll.shapeOf(dead).ordinal());
            looks.putFloat("w", dead.getBbWidth());
            looks.putFloat("h", dead.getBbHeight());
            if (dead instanceof Villager v && v.getData(ModAttachments.VILLAGER).decided()) {
                looks.putString("name", com.faceless.village.Villagers.title(v, v.getData(ModAttachments.VILLAGER)));
            } else if (dead.hasCustomName()) {
                looks.putString("name", dead.getCustomName().getString());
            }
        }
        body.setLooks(looks);
        body.setBlood(BloodWork.bloodIn(dead.getBbWidth(), dead.getBbHeight(), dead instanceof Player || Ragdoll.shapeOf(dead).person()));
        body.moveTo(dead.getX(), dead.getY(), dead.getZ(), dead.yBodyRot, 0f);
        body.setDied(dead.level().getGameTime());
        return body;
    }

    /** What a body doesn't need to look like what it was. */
    private static final String[] STRIP = {"Brain", "Offers", "Gossips", "Inventory", "Attributes", "active_effects", "Leash",
            "Passengers", "UUID", "Pos", "Motion", "Rotation", "Health", "HurtTime", "HurtByTimestamp", "DeathTime", "AbsorptionAmount",
            "FallFlying", "FallDistance", "Fire", "Air", "OnGround", "Invulnerable", "PortalCooldown", "neoforge:attachments",
            "NeoForgeData", "CustomName", "CustomNameVisible", "LastRestock", "RestocksToday", "Xp", "FoodLevel", "LastGossipDecay",
            "AngerTime", "AngryAt", "listener", "sleeping_pos", "Paper", "Bukkit"};

    // ================================================================ keeping it reasonable

    /** Many deaths here in the last minute (a mob farm): no bodies, things just drop. */
    private static boolean farmed(ServerLevel level, LivingEntity dead) {
        if (dead instanceof Player) return false;
        long now = level.getGameTime();
        int recent = 0;
        for (CorpseEntity c : level.getEntitiesOfClass(CorpseEntity.class, dead.getBoundingBox().inflate(16))) {
            if (now - c.died() < 1200 && ++recent >= FARM_DEATHS) return true;
        }
        return false;
    }

    /** No more than so many bodies in one place: the oldest go (spilling what they held). */
    private static void makeRoom(ServerLevel level, LivingEntity dead) {
        List<CorpseEntity> near = level.getEntitiesOfClass(CorpseEntity.class, dead.getBoundingBox().inflate(32), c -> !c.preserved());
        if (near.size() < AREA_LIMIT) return;
        near.sort((a, b) -> Integer.compare(b.age(), a.age()));
        for (int i = 0; i <= near.size() - AREA_LIMIT; i++) near.get(i).rotAway();
    }

    // ================================================================ every second, per body

    /** Hooks and branches: still there? Hooked bodies bleed into a cauldron below. One left for him goes, unseen. */
    public static void everySecond(CorpseEntity body, ServerLevel level) {
        if (body.forHim() != null && takenByHim(body, level)) return;
        if (body.lie().anchored()) {
            var anchor = body.anchor();
            if (anchor == null) {
                if (!body.preserved()) body.letFall(); // (an admin's hanging body needs nothing to hang from)
                return;
            }
            if (!Anchors.holds(level, anchor, body.lie())) {
                body.letFall();
                return;
            }
            // run through on a branch: what ran off the point lies under it
            if (body.lie() == CorpseEntity.Lie.IMPALED && !body.pooled()) {
                body.setPooled();
                // (and the tree it's on is one he can lead someone to)
                var foot = com.faceless.world.SpindlyTree.footOf(level, anchor);
                if (foot != null) com.faceless.world.SpindlyTrees.remember(level, foot);
                var tip = body.spikeTip();
                if (tip != null) for (int i = 0; i < 3; i++) Bleeding.drip(level, tip.add((body.getRandom().nextDouble() - 0.5) * 0.3, 0,
                        (body.getRandom().nextDouble() - 0.5) * 0.3), body.getRandom());
            }
        }
        // cut open, it bleeds out: into a cauldron under its hook, or onto the ground
        if (body.cut()) BloodWork.drip(body, level);
    }

    /**
     * A body one of his proxies left for him: the moment nobody's had it in sight for a few seconds, it's gone (and
     * everything with it). True if it went.
     */
    private static boolean takenByHim(CorpseEntity body, ServerLevel level) {
        var at = body.position().add(0, 0.4, 0);
        for (var p : level.players()) {
            if (p.isSpectator() || p.distanceToSqr(body) > 64 * 64) continue;
            if (com.faceless.haunt.Torment.isInView((net.minecraft.server.level.ServerPlayer) p, at) || p.distanceToSqr(body) < 4) {
                body.unseen = 0;
                return false;
            }
        }
        if (++body.unseen < 3) return false;
        var proxy = level.getServer().getPlayerList().getPlayer(body.forHim());
        body.taken();
        if (proxy != null && proxy.distanceToSqr(body) < 48 * 48) com.faceless.haunt.Him.whisper(proxy, "mine now. good.");
        return true;
    }

    /** Right-click on a body: true if something other than searching it happened (lifting it, or cutting it open). */
    public static boolean interact(ServerPlayer player, CorpseEntity body) {
        return Carrying.tryPickUp(player, body) || BloodWork.tryCut(player, body);
    }

    // ================================================================ a player's things, as they had them

    /** Their hotbar and inventory (36), armour (feet to head, 4) and off hand (1). */
    public static final int PLAYER_SLOTS = 41;
    /** Places in a player's body for anything they had that wasn't in those (another mod's slots). */
    private static final int[] SPARE = {5, 6, 7, 8, 45, 46, 47, 48, 49, 50, 51, 52, 53};

    /**
     * Where player slot {@code k} goes in their body (six rows of nine), laid out like their own inventory screen:
     * armour (head to feet) and off hand along the top, then their inventory, their hotbar under it.
     */
    public static int bodySlot(int k) {
        if (k < 9) return 36 + k;         // hotbar: the fifth row
        if (k < 36) return k;             // inventory: rows two to four, as they were
        if (k < 40) return 3 - (k - 36);  // armour: head, chest, legs, feet
        return 4;                         // off hand
    }

    /** What's in player slot {@code k}. */
    private static ItemStack slot(net.minecraft.world.entity.player.Inventory inv, int k) {
        return k < 36 ? inv.items.get(k) : k < 40 ? inv.armor.get(k - 36) : inv.offhand.get(0);
    }

    private static void setSlot(net.minecraft.world.entity.player.Inventory inv, int k, ItemStack st) {
        if (k < 36) inv.items.set(k, st);
        else if (k < 40) inv.armor.set(k - 36, st);
        else inv.offhand.set(0, st);
    }

    /** A copy of everything they have, slot by slot. */
    private static ItemStack[] had(Player p) {
        ItemStack[] out = new ItemStack[PLAYER_SLOTS];
        for (int k = 0; k < PLAYER_SLOTS; k++) out[k] = slot(p.getInventory(), k).copy();
        return out;
    }

    /**
     * Their own body, found: everything goes back where they had it (armour on, hotbar as it was), wherever that place
     * is still free; the rest wherever there's room. What won't fit stays in the body. How many things they took back.
     */
    public static int takeBack(ServerPlayer owner, CorpseEntity body) {
        return takeBack(owner, body.items);
    }

    /** As above, out of whatever holds their things (their body, or what's left of it). */
    public static int takeBack(ServerPlayer owner, net.minecraft.world.Container items) {
        var inv = owner.getInventory();
        int took = 0;
        for (int k = 0; k < PLAYER_SLOTS; k++) {
            int at = bodySlot(k);
            ItemStack st = items.getItem(at);
            if (st.isEmpty() || !slot(inv, k).isEmpty()) continue;
            setSlot(inv, k, st);
            items.setItem(at, ItemStack.EMPTY);
            took++;
        }
        for (int i = 0; i < items.getContainerSize(); i++) {
            ItemStack st = items.getItem(i);
            if (st.isEmpty()) continue;
            int before = st.getCount();
            inv.add(st);
            if (st.getCount() < before) took++;
            items.setItem(i, st.isEmpty() ? ItemStack.EMPTY : st);
        }
        inv.setChanged();
        items.setChanged();
        return took;
    }
}
