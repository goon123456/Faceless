package com.faceless.haunt;

import com.faceless.config.FacelessConfig;
import com.faceless.entity.NamedProxy;
import com.faceless.entity.ProxyEntity;
import com.faceless.registry.ModAttachments;
import com.faceless.registry.ModEntities;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

/**
 * The named ones (entity/NamedProxy): who's been met, who's dead, and when one of them turns up.
 *
 * <p>There's one of each in a world. While one is about there's no second; once someone's killed it, that's the end of
 * it for everybody. One that kills you, or that you get away from, goes back into the trees with the wounds it has
 * (a quarter of its health back) and can come again.
 *
 * <p>Three ways to meet them. Sent: once he's taken against you (two pages in your pocket, or well on in the haunting,
 * or he hates you), every so often one comes for you, wherever you are. At night: one walks the woods, as his ordinary
 * people do. At a place: at about half of their camps, when you turn the dial of an old radio, up an old lookout
 * tower, when you look down an old well.
 */
public final class NamedProxies extends SavedData {
    public static final int UNMET = 0, MET = 1, DEAD = 2;
    /** One that's not been heard from for this long (its bit of the world put away, most likely) counts as gone. */
    private static final int STALE = 600;

    private static final class Rec {
        int state;
        /** The one that's about now, if any; and when it last said so. */
        @Nullable
        UUID active;
        long seen;
        /** The health it left with (below 0: it's never been hurt). */
        float hp = -1f;
        String killer = "";
        boolean petDead;
    }

    private final Map<Integer, Rec> recs = new HashMap<>();
    /** Their camps that have had their chance of one of the named ones (each camp gets the one). */
    private final Set<Long> camps = new HashSet<>();

    public static NamedProxies get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(NamedProxies::new, NamedProxies::load, null), "faceless_named");
    }

    private static NamedProxies load(CompoundTag tag, HolderLookup.Provider provider) {
        NamedProxies all = new NamedProxies();
        ListTag list = tag.getList("Named", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag t = list.getCompound(i);
            Rec r = new Rec();
            r.state = t.getInt("State");
            if (t.hasUUID("Active")) r.active = t.getUUID("Active");
            r.seen = t.getLong("Seen");
            r.hp = t.contains("Hp") ? t.getFloat("Hp") : -1f;
            r.killer = t.getString("Killer");
            r.petDead = t.getBoolean("PetDead");
            all.recs.put(t.getInt("Id"), r);
        }
        for (long c : tag.getLongArray("Camps")) all.camps.add(c);
        return all;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        ListTag list = new ListTag();
        recs.forEach((id, r) -> {
            CompoundTag t = new CompoundTag();
            t.putInt("Id", id);
            t.putInt("State", r.state);
            if (r.active != null) t.putUUID("Active", r.active);
            t.putLong("Seen", r.seen);
            t.putFloat("Hp", r.hp);
            t.putString("Killer", r.killer);
            t.putBoolean("PetDead", r.petDead);
            list.add(t);
        });
        tag.put("Named", list);
        tag.putLongArray("Camps", camps.stream().mapToLong(Long::longValue).toArray());
        return tag;
    }

    private Rec rec(NamedProxy who) {
        return recs.computeIfAbsent(who.id, k -> new Rec());
    }

    public int state(NamedProxy who) {
        return rec(who).state;
    }

    public String killer(NamedProxy who) {
        return rec(who).killer;
    }

    /** Whether one's about right now (as far as anyone's heard). */
    public boolean about(NamedProxy who, long now) {
        Rec r = rec(who);
        return r.state != DEAD && r.active != null && now - r.seen <= STALE;
    }

    /** Can this one turn up now: not dead, and not already about somewhere. */
    public boolean free(NamedProxy who, long now) {
        Rec r = rec(who);
        if (r.state == DEAD) return false;
        if (Homes.spare(who)) return true; // (at home, with nobody to see them go)
        if (r.active != null && now - r.seen > STALE) {
            r.active = null;
            setDirty();
        }
        return r.active == null;
    }

    // ---- what the ones that are about tell us (entity/Named)

    /** "Still here." False: there shouldn't be one of these here at all (it's dead, or there's another about), and it goes. */
    public static boolean keep(ProxyEntity e, NamedProxy who) {
        MinecraftServer server = e.getServer();
        if (server == null) return true;
        NamedProxies all = get(server);
        Rec r = all.rec(who);
        if (r.state == DEAD) return false;
        if (r.active == null) r.active = e.getUUID(); // (back from wherever its bit of the world was put away)
        else if (!r.active.equals(e.getUUID())) return false;
        r.state = MET;
        r.seen = server.overworld().getGameTime();
        r.hp = e.getHealth();
        all.setDirty();
        return true;
    }

    /** Gone back into the trees, with the wounds it has. */
    public static void left(ProxyEntity e, NamedProxy who) {
        MinecraftServer server = e.getServer();
        if (server == null) return;
        NamedProxies all = get(server);
        Rec r = all.rec(who);
        if (r.active != null && !r.active.equals(e.getUUID())) return;
        r.active = null;
        r.hp = e.getHealth();
        all.setDirty();
    }

    /** That's the end of that one, in this world, for everybody. */
    public static void died(ProxyEntity e, NamedProxy who, DamageSource source) {
        MinecraftServer server = e.getServer();
        if (server == null) return;
        NamedProxies all = get(server);
        Rec r = all.rec(who);
        if (r.active != null && !r.active.equals(e.getUUID())) return; // (not the real one)
        r.state = DEAD;
        r.active = null;
        r.hp = 0f;
        r.killer = source.getEntity() instanceof ServerPlayer p ? p.getGameProfile().getName() : "";
        all.setDirty();
        Component told = Component.literal(who.name + " is dead." + (r.killer.isEmpty() ? "" : " " + r.killer + " killed them."))
                .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) p.sendSystemMessage(told);
        if (source.getEntity() instanceof ServerPlayer p) com.faceless.ai.Events.note(p, "named", "they killed " + who.name + ", one of your people with a name");
    }

    public static void petDied(ProxyEntity e, NamedProxy who) {
        MinecraftServer server = e.getServer();
        if (server == null) return;
        NamedProxies all = get(server);
        all.rec(who).petDead = true;
        all.setDirty();
    }

    // ---- putting one in the world

    /**
     * This one, there, now: if it isn't dead and isn't already about. It comes back with what health it left with and
     * a quarter more. {@code home}: the camp fire it keeps to; {@code after}: who it's been sent for.
     */
    @Nullable
    public static ProxyEntity spawn(ServerLevel level, NamedProxy who, BlockPos at, @Nullable BlockPos home, @Nullable ServerPlayer after) {
        NamedProxies all = get(level.getServer());
        long now = level.getServer().overworld().getGameTime();
        if (!all.free(who, now)) return null;
        Homes.release(who);
        ProxyEntity e = ModEntities.PROXY.get().create(level);
        if (e == null) return null;
        e.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360f, 0f);
        e.become(who);
        Rec r = all.rec(who);
        if (r.hp > 0f) e.setHealth(Math.min(who.health, r.hp + who.health * 0.25f));
        if (home != null) e.restrictTo(home, 16);
        r.active = e.getUUID();
        r.state = MET;
        r.seen = now;
        all.setDirty();
        level.addFreshEntity(e);
        if (e.named() != null) {
            if (who.has(com.faceless.entity.Named.PET) && !r.petDead) e.named().bringPet(level);
            if (after != null) e.named().hunt(after);
        }
        return e;
    }

    /** The one that's about now, if its bit of the world is awake. */
    @Nullable
    public static ProxyEntity find(MinecraftServer server, NamedProxy who) {
        UUID id = get(server).rec(who).active;
        if (id == null) return null;
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getEntity(id) instanceof ProxyEntity e && e.isAlive() && !e.isRemoved() && e.who() == who) return e;
        }
        return null;
    }

    /**
     * This one, wanted there (haunt/Partners). If it was left behind in a bit of the world that's been put away, it's here
     * now instead, as it was (the one left there goes when it's next seen: see {@link #keep}).
     */
    @Nullable
    static ProxyEntity recall(ServerLevel level, NamedProxy who, BlockPos at) {
        NamedProxies all = get(level.getServer());
        if (Homes.spare(who)) Homes.release(who);
        if (find(level.getServer(), who) != null) return null;
        Rec r = all.rec(who);
        boolean same = r.active != null;
        float hp = r.hp;
        r.active = null;
        all.setDirty();
        ProxyEntity e = spawn(level, who, at, null, null);
        if (e != null && same && hp > 0f) e.setHealth(Math.min(who.health, hp));
        return e;
    }

    /** All of them back as if nobody had ever met one (and any that are about, gone). */
    public static void reset(MinecraftServer server) {
        NamedProxies all = get(server);
        all.recs.clear();
        all.camps.clear();
        all.setDirty();
        for (ServerLevel level : server.getAllLevels()) {
            for (ProxyEntity e : new ArrayList<>(level.getEntities(ModEntities.PROXY.get(), e -> e.who() != null))) {
                if (e.named() != null) e.named().dismiss();
                else e.discard();
            }
        }
    }

    /** For whoever runs the place: this one, a few steps in front of {@code p}, now. Says why not, if not. */
    public static Component summon(ServerPlayer p, NamedProxy who, BlockPos at) {
        ServerLevel level = p.serverLevel();
        NamedProxies all = get(level.getServer());
        if (all.state(who) == DEAD) return Component.literal(who.name + " is dead in this world. (/faceless named reset brings them all back.)");
        clear(level.getServer(), who);
        ProxyEntity e = spawn(level, who, at, null, null);
        return Component.literal(e == null ? "No room for " + who.name + " there." : who.name + " is here.");
    }

    /** For whoever runs the place: these two, in front of {@code p}, and the first about to turn on the second. */
    public static boolean quarrel(ServerPlayer p, NamedProxy a, NamedProxy b, BlockPos at) {
        ProxyEntity[] two = new ProxyEntity[2];
        for (int i = 0; i < 2; i++) {
            summon(p, i == 0 ? a : b, i == 0 ? at.offset(-2, 0, 0) : at.offset(2, 0, 0));
            two[i] = find(p.getServer(), i == 0 ? a : b);
            if (two[i] == null || two[i].named() == null) return false;
            two[i].named().hangAbout(p, 20 * 180);
        }
        Correspondence.later(p, 30, q -> {
            if (two[0].isAlive() && two[1].isAlive() && two[0].named() != null && two[1].named() != null) Scenes.quarrelling(q, two[0], two[1]);
        });
        return true;
    }

    /** Not about any more, wherever it was (it keeps its wounds). */
    public static void clear(MinecraftServer server, NamedProxy who) {
        for (ServerLevel l : server.getAllLevels()) {
            for (ProxyEntity e : new ArrayList<>(l.getEntities(ModEntities.PROXY.get(), e -> e.who() == who))) {
                left(e, who);
                if (e.named() != null) e.named().dismiss();
                else e.discard();
            }
        }
        get(server).rec(who).active = null;
    }

    // ---- when one turns up

    private static final Map<UUID, Long> NEXT_SENT = new ConcurrentHashMap<>(), NEXT_NIGHT = new ConcurrentHashMap<>(), NEXT_PLACE = new ConcurrentHashMap<>();

    /** Once a second, for each haunted player in the overworld. */
    public static void tick(ServerPlayer player, HauntData data, long now, int stage) {
        if (player.isSpectator() || player.isCreative() || ProxyEntity.his(player)) return;
        ServerLevel level = player.serverLevel();
        UUID id = player.getUUID();
        boolean defying = Bonds.defying(player);
        long sec = now / 20;
        if (stage >= 1 && now >= NEXT_PLACE.getOrDefault(id, 0L)) {
            if (sec % 5 == 0) camp(level, player, now);
            if (Landmarks.inLookout(level, player.blockPosition())) place(player, data, now, NamedProxy.Way.TOWER);
            else if (sec % 2 == 0 && Landmarks.wellBelow(level, player) != null) place(player, data, now, NamedProxy.Way.WELL);
        }
        if (data.pagesCollected >= 2 || stage >= 3 || Him.tier(player) == Him.Tier.HOSTILE || defying || HURRIED.contains(id)) {
            long next = NEXT_SENT.computeIfAbsent(id, k -> now + gap(player, 900));
            if (now >= next) {
                NEXT_SENT.put(id, now + gap(player, defying ? 500 : 900));
                HURRIED.remove(id);
                come(player, data, now, NamedProxy.Way.SENT);
            }
        }
        if (stage >= 2 && !level.isDay() && Adapt.nearTrees(level, player.blockPosition())) {
            long next = NEXT_NIGHT.computeIfAbsent(id, k -> now + gap(player, 700));
            if (now >= next) {
                NEXT_NIGHT.put(id, now + gap(player, 700));
                come(player, data, now, NamedProxy.Way.NIGHT);
            }
        }
    }

    private static final Set<UUID> HURRIED = ConcurrentHashMap.newKeySet();

    /** He sends the next one after them then, whatever he'd meant to do. */
    static void hurry(ServerPlayer p, long at) {
        NEXT_SENT.put(p.getUUID(), at);
        HURRIED.add(p.getUUID());
    }

    /** Who he's told to go after them next, if it's been settled (they were overheard saying so). */
    private static final Map<UUID, NamedProxy> TOLD = new ConcurrentHashMap<>();

    @Nullable
    private static NamedProxy promisedTo(ServerPlayer p, long now) {
        NamedProxy who = TOLD.remove(p.getUUID());
        return who != null && get(p.getServer()).free(who, now) && !Partners.promised(p.getServer(), who) && !Bonds.left(p.getServer(), who) ? who : null;
    }

    /** Whether he's sending people after this one at all. */
    static boolean hunted(ServerPlayer p, long now) {
        if (p.isCreative() || p.isSpectator() || ProxyEntity.his(p)) return false;
        HauntData d = p.getData(ModAttachments.HAUNT);
        return (d.pagesCollected >= 2 || d.stage(now) >= 3 || Him.tier(p) == Him.Tier.HOSTILE || Bonds.defying(p)) && !d.ending.stopsHaunting()
                && (d.stageOverride >= 0 || now - d.firstTick >= FacelessConfig.quietDays() * HauntData.DAY);
    }

    /** It's settled: this one comes for them, at about that time. False: somebody has that job already. */
    static boolean tell(ServerPlayer p, NamedProxy who, long at) {
        if (TOLD.putIfAbsent(p.getUUID(), who) != null) return false;
        hurry(p, at);
        return true;
    }

    private static long gap(ServerPlayer p, int seconds) {
        return (long) (20 * (seconds + p.getRandom().nextInt(seconds))) * FacelessConfig.rarity() / 2;
    }

    public static void forget(UUID player) {
        NEXT_SENT.remove(player);
        NEXT_NIGHT.remove(player);
        NEXT_PLACE.remove(player);
        HURRIED.remove(player);
        TOLD.remove(player);
    }

    /** Not while he's letting them rest, not inside a ward, and not while there's one of the named ones near already. */
    private static boolean clear(ServerPlayer player, HauntData data, long now) {
        ServerLevel level = player.serverLevel();
        if (Dread.resting(data, now) || com.faceless.world.Wards.covers(level, player.blockPosition())) return false;
        return level.getEntitiesOfClass(ProxyEntity.class, player.getBoundingBox().inflate(96), NamedProxies::roams).isEmpty();
    }

    /** One of the named ones who's come for somebody or something, not one that's only at home near here. */
    private static boolean roams(ProxyEntity e) {
        return e.who() != null && (e.named() == null || e.named().home() == null);
    }

    /** One of those you meet that {@code way}, that's still to be had. */
    @Nullable
    private static NamedProxy pick(ServerLevel level, NamedProxy.Way way, long now, RandomSource r) {
        NamedProxies all = get(level.getServer());
        List<NamedProxy> left = new ArrayList<>();
        for (NamedProxy n : NamedProxy.values()) if (n.way == way && all.free(n, now) && !Partners.promised(level.getServer(), n) && !Bonds.left(level.getServer(), n)) left.add(n);
        return left.isEmpty() ? null : left.get(r.nextInt(left.size()));
    }

    /** Sent for them, or walking the woods at night: out in the trees a good way off, out of sight. */
    private static boolean come(ServerPlayer player, HauntData data, long now, NamedProxy.Way way) {
        if (!clear(player, data, now)) return false;
        ServerLevel level = player.serverLevel();
        NamedProxy who = way == NamedProxy.Way.SENT ? promisedTo(player, now) : null;
        if (who == null) who = pick(level, way, now, player.getRandom());
        if (who == null) return false;
        // told to kill someone they care about: they come, but only to say so
        if (way == NamedProxy.Way.SENT && Bonds.holds(player, who)) return Bonds.of(player, who).trust >= Bonds.TRUCE && Bonds.visit(player, who, com.faceless.entity.Named.Why.SENT) != null;
        Vec3 at = way == NamedProxy.Way.NIGHT ? SightingFinder.find(player, 28, 40, true, false, false) : SightingFinder.find(player, 30, 44, false, false, false);
        if (at == null) return false;
        if (spawn(level, who, BlockPos.containing(at), null, way == NamedProxy.Way.SENT ? player : null) == null) return false;
        com.faceless.ai.Events.note(player, "named", way == NamedProxy.Way.SENT ? "you sent " + who.name + " after them"
                : who.name + ", one of your people, found them in the woods at night");
        return true;
    }

    /** Up a lookout, or looking down a well: one time in three, somebody's there with them. */
    private static void place(ServerPlayer player, HauntData data, long now, NamedProxy.Way way) {
        NEXT_PLACE.put(player.getUUID(), now + 20 * 120);
        if (player.getRandom().nextInt(3) != 0 || !clear(player, data, now)) return;
        ServerLevel level = player.serverLevel();
        NamedProxy who = pick(level, way, now, player.getRandom());
        if (who == null) return;
        BlockPos at = null;
        if (way == NamedProxy.Way.TOWER) {
            at = inCabin(level, player);
        } else {
            Vec3 v = SightingFinder.find(player, 5, 10, false, false, false);
            if (v != null) at = BlockPos.containing(v);
        }
        if (at == null || spawn(level, who, at, null, player) == null) return;
        com.faceless.ai.Events.note(player, "named", way == NamedProxy.Way.TOWER ? who.name + " was waiting for them up the old lookout tower"
                : who.name + " came up behind them while they looked down the old well");
    }

    /** Somewhere to stand on the cabin floor, behind them if there is anywhere behind them. */
    @Nullable
    private static BlockPos inCabin(ServerLevel level, ServerPlayer player) {
        BlockPos feet = player.blockPosition(), best = null;
        Vec3 look = player.getViewVector(1f);
        double bestScore = Double.MAX_VALUE;
        for (BlockPos q : BlockPos.betweenClosed(feet.offset(-3, 0, -3), feet.offset(3, 0, 3))) {
            if (q.distSqr(feet) < 3 || !level.getBlockState(q.below()).is(Blocks.SPRUCE_PLANKS)) continue;
            if (!level.getBlockState(q).getCollisionShape(level, q).isEmpty() || !level.getBlockState(q.above()).getCollisionShape(level, q.above()).isEmpty()) continue;
            double score = Vec3.atLowerCornerOf(q.subtract(feet)).normalize().dot(look);
            if (score < bestScore) {
                bestScore = score;
                best = q.immutable();
            }
        }
        return best;
    }

    /** They turned the dial on an old radio (haunt/Radio): one time in three, something heard it. */
    public static void radio(ServerPlayer player) {
        if (player.isSpectator() || player.isCreative() || ProxyEntity.his(player) || player.getRandom().nextInt(3) != 0) return;
        long now = player.getServer().overworld().getGameTime();
        HauntData data = player.getData(ModAttachments.HAUNT);
        if (data.stage(now) < 1 || !clear(player, data, now)) return;
        ServerLevel level = player.serverLevel();
        NamedProxy who = pick(level, NamedProxy.Way.RADIO, now, player.getRandom());
        if (who == null) return;
        Vec3 at = SightingFinder.find(player, 8, 16, false, false, false);
        if (at == null) at = SightingFinder.find(player, 8, 16, false, true, false);
        if (at == null || spawn(level, who, BlockPos.containing(at), null, player) == null) return;
        com.faceless.ai.Events.note(player, "named", who.name + " heard them turn the dial on the old radio, and came");
    }

    /** One of their camps with someone near it for the first time: about half of them have one of the named ones living there. */
    private static void camp(ServerLevel level, ServerPlayer player, long now) {
        List<ProxyEntity> people = level.getEntitiesOfClass(ProxyEntity.class, player.getBoundingBox().inflate(40),
                e -> e.isAlive() && e.hasRestriction() && e.who() == null && !e.isNoAi());
        if (people.isEmpty()) return;
        ProxyEntity one = people.get(0);
        BlockPos fire = one.getRestrictCenter();
        NamedProxies all = get(level.getServer());
        if (!all.camps.add(fire.asLong())) return;
        all.setDirty();
        if ((fire.asLong() * 0x9E3779B97F4A7C15L >>> 40 & 1L) != 0L) return;
        if (!level.getEntitiesOfClass(ProxyEntity.class, player.getBoundingBox().inflate(96), NamedProxies::roams).isEmpty()) return;
        NamedProxy who = pick(level, NamedProxy.Way.CAMP, now, player.getRandom());
        if (who != null) spawn(level, who, one.blockPosition(), fire, null);
    }
}
