package com.faceless.haunt;

import com.faceless.ai.FacelessAI;
import com.faceless.ai.NamedMind;
import com.faceless.entity.AtHome;
import com.faceless.entity.FacelessEntity;
import com.faceless.entity.NamedProxy;
import com.faceless.entity.ProxyEntity;
import com.faceless.registry.ModEntities;
import com.faceless.world.ProxyHouse;
import com.faceless.world.ProxyHouseStructure;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * The named ones at home. Fifteen of them live in five kinds of house out in the woods (world/ProxyHouse), and when
 * somebody comes near one, whoever of that household isn't dead, or out on business, is there, getting on with things:
 * asleep of a morning, busy by day, round the table at supper, up half the night. They talk to each other, and what
 * they say is worth hearing: if one says they're being sent after you tonight, they are. Now and then one goes out for
 * a walk, and you can follow: to chop wood, to sit where nobody can hear them, to leave something for whoever finds it,
 * or to meet him.
 *
 * <p>At home they don't know you're there. They can find out: by seeing you (how far off, how light it is where you're
 * standing, whether you're crouched, whether they're facing that way) or by hearing you (running, walking close by,
 * doors, breaking things). Half sure, they stop and call out, and may come and look. Sure, two of them come after you,
 * until you've lost them. Anybody they're fond of, or who's one of his, is just asked in.
 */
public final class Homes extends SavedData {
    /** Somebody this near a house, and they're in; nobody this near any of them, and they're not. */
    private static final int NEAR = 60, FAR = 78;
    /** How much noticing it takes before they wonder, and before they're sure. */
    public static final float WONDER = 40f, SURE = 100f;
    private static final long DAY = 24000L;

    // ================================================================ where the houses are

    private final Map<Long, Known> known = new LinkedHashMap<>();

    public record Known(ResourceKey<Level> level, ProxyHouse.Site site) {}

    public static Homes get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Homes::new, Homes::load, null), "faceless_homes");
    }

    private static Homes load(CompoundTag tag, HolderLookup.Provider provider) {
        Homes all = new Homes();
        for (Tag t : tag.getList("Houses", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            ProxyHouse h = ProxyHouse.byKey(c.getString("House"));
            ResourceLocation in = ResourceLocation.tryParse(c.getString("In"));
            if (h == null || in == null) continue;
            BlockPos at = BlockPos.of(c.getLong("At"));
            all.known.put(at.asLong(), new Known(ResourceKey.create(Registries.DIMENSION, in), new ProxyHouse.Site(h, at, Rotation.values()[Math.floorMod(c.getInt("Turn"), 4)])));
        }
        return all;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        ListTag list = new ListTag();
        for (Known k : known.values()) {
            CompoundTag c = new CompoundTag();
            c.putString("House", k.site.house().key);
            c.putString("In", k.level.location().toString());
            c.putLong("At", k.site.origin().asLong());
            c.putInt("Turn", k.site.turn().ordinal());
            list.add(c);
        }
        tag.put("Houses", list);
        return tag;
    }

    /** There's one here. */
    public static void add(ServerLevel level, ProxyHouse.Site site) {
        Homes all = get(level.getServer());
        if (all.known.putIfAbsent(site.origin().asLong(), new Known(level.dimension(), site)) == null) all.setDirty();
    }

    public static List<Known> houses(MinecraftServer server) {
        return List.copyOf(get(server).known.values());
    }

    /** Any that have come up in the world near this player. */
    private static void discover(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        ChunkPos c = p.chunkPosition();
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) {
            LevelChunk chunk = level.getChunkSource().getChunkNow(c.x + x, c.z + z);
            if (chunk == null) continue;
            for (var start : chunk.getAllStarts().values()) {
                if (!(start.getStructure() instanceof ProxyHouseStructure)) continue;
                for (var piece : start.getPieces()) if (piece instanceof ProxyHouseStructure.Piece house) add(level, house.site);
            }
        }
    }

    // ================================================================ who's in

    private static final class Household {
        final ProxyHouse.Site site;
        final HomePlans.Plan plan;
        final Map<NamedProxy, ProxyEntity> in = new EnumMap<>(NamedProxy.class);
        /** Not back before then. */
        final Map<NamedProxy, Long> away = new EnumMap<>(NamedProxy.class);
        /** What they're saying, how far they've got with it, and who to. */
        @Nullable
        List<HomePlans.Line> talk;
        List<NamedProxy> talkers = List.of();
        int said;
        long next, nextTalk, nextAI, nextOut, gathered, nextSupper;
        final List<HomePlans.Talk> told = new ArrayList<>();
        /** When they last caught somebody. */
        long caught = Long.MIN_VALUE / 2;

        Household(ProxyHouse.Site site) {
            this.site = site;
            this.plan = HomePlans.of(site.house());
        }

        boolean alert(long now) {
            return now - caught < DAY / 2;
        }

        boolean talking(NamedProxy n) {
            return talk != null && talkers.contains(n);
        }
    }

    private static final Map<Long, Household> LIVE = new LinkedHashMap<>();
    /** Whoever's at home anywhere, now. */
    private static final Map<NamedProxy, ProxyEntity> HOME = new EnumMap<>(NamedProxy.class);

    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        int t = server.getTickCount();
        if (t % 100 == 0) for (ServerPlayer p : server.getPlayerList().getPlayers()) discover(p);
        if (t % 20 == 0) second(server);
        if (LIVE.isEmpty()) return;
        long now = server.overworld().getGameTime();
        for (Household h : List.copyOf(LIVE.values())) {
            if (t % 5 == 0) for (ProxyEntity e : List.copyOf(h.in.values())) notice(h, e, now);
            talk(h, now);
        }
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        LIVE.clear();
        HOME.clear();
    }

    private static void second(MinecraftServer server) {
        HOME.values().removeIf(e -> e.isRemoved() || !e.isAlive() || e.named() == null || e.named().home() == null);
        long now = server.overworld().getGameTime();
        for (Known k : get(server).known.values()) {
            ServerLevel level = server.getLevel(k.level);
            if (level == null) continue;
            BlockPos mid = k.site.middle();
            boolean near = false;
            for (ServerPlayer p : level.players()) near |= !p.isSpectator() && flat(p.position(), mid.getCenter()) < NEAR;
            Household h = LIVE.get(k.site.origin().asLong());
            if (h == null) {
                if (!near || !level.isPositionEntityTicking(mid)) continue;
                LIVE.put(k.site.origin().asLong(), h = new Household(k.site));
                h.nextTalk = now + 20 * 8;
                h.nextOut = now + 20 * (50 + level.random.nextInt(60));
            }
            h.in.values().removeIf(e -> e.isRemoved() || !e.isAlive() || e.named() == null || e.named().home() == null);
            if (near && level.isPositionEntityTicking(mid)) come(level, h, now);
            for (ProxyEntity e : List.copyOf(h.in.values())) live(level, h, e, now);
            supper(level, h, now);
            if (h.in.isEmpty() && !near) LIVE.remove(k.site.origin().asLong());
        }
    }

    /** Two or more of them at the table: plates and forks, through the wall, for whoever's outside listening. */
    private static void supper(ServerLevel level, Household h, long now) {
        if (now < h.nextSupper || h.alert(now)) return;
        Vec3 table = null;
        int sat = 0;
        for (ProxyEntity e : h.in.values()) {
            AtHome a = e.named() == null ? null : e.named().home();
            if (a == null || a.mode != AtHome.Mode.SPOT || !a.there || part(level, h, e.who()) != 's') continue;
            sat++;
            table = e.position().add(0, 0.8, 0);
        }
        if (sat < 2) return;
        h.nextSupper = now + 20 * (10 + level.random.nextInt(5));
        var sound = net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(com.faceless.registry.ModSounds.SUPPER.get());
        long seed = level.random.nextLong();
        for (ServerPlayer p : level.players()) {
            if (h.site.holds(p.position()) || p.distanceToSqr(table) > 24 * 24) continue;
            p.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(sound, SoundSource.NEUTRAL, table.x, table.y, table.z, 1.5f, 1f, seed));
        }
    }

    private static double flat(Vec3 a, Vec3 b) {
        return Math.sqrt(Mth.square(a.x - b.x) + Mth.square(a.z - b.z));
    }

    /** Whoever lives here and isn't here, and could be: they are, from now on (and were all along, as far as anyone can tell). */
    private static void come(ServerLevel level, Household h, long now) {
        NamedProxies all = NamedProxies.get(level.getServer());
        for (NamedProxy who : h.plan.live()) {
            if (h.in.containsKey(who) || HOME.containsKey(who) || now < h.away.getOrDefault(who, 0L) || all.state(who) == NamedProxies.DEAD || !all.free(who, now)
                    || Partners.promised(level.getServer(), who) || Bonds.left(level.getServer(), who)) continue;
            char part = part(level, h, who);
            AtHome at = new AtHome(h.site);
            HomePlans.Spot spot = part == 'n' ? null : pick(level, h, who, part, null);
            Vec3 to = spot != null ? h.site.at(spot.at().x, spot.at().y, spot.at().z) : beside(h, who);
            boolean inside = !anySees(level, to.add(0, 1.2, 0));
            Vec3 from = to;
            if (!inside) {
                // (you're looking right at it: they've been out, and they're coming back)
                from = outside(level, h, 20, 34, true);
                if (from == null) continue;
            }
            ProxyEntity e = NamedProxies.spawn(level, who, BlockPos.containing(from), null, null);
            if (e == null || e.named() == null) continue;
            if (inside) e.moveTo(to.x, to.y, to.z, level.random.nextFloat() * 360f, 0f);
            e.named().settle(at);
            h.in.put(who, e);
            HOME.put(who, e);
            if (spot == null) toBed(level, h, e, at);
            else take(h, e, at, spot, now, level.random);
            if (inside && spot == null && h.plan.beds().containsKey(who)) {
                BlockPos b = h.plan.beds().get(who), bed = h.site.at(b.getX(), b.getY(), b.getZ());
                if (level.getBlockState(bed).getBlock() instanceof net.minecraft.world.level.block.BedBlock) e.startSleeping(bed);
            }
        }
    }

    /** At home, with nobody near enough to see them go: they can be sent for. */
    static boolean spare(NamedProxy who) {
        ProxyEntity e = HOME.get(who);
        if (e == null || e.isRemoved() || !e.isAlive() || e.named() == null || e.named().home() == null || e.getTarget() != null) return false;
        return !(e.level() instanceof ServerLevel level) || !anySees(level, e.getEyePosition()) && level.getNearestPlayer(e, 9) == null;
    }

    /** Sent for: they're not here any more. */
    static void release(NamedProxy who) {
        ProxyEntity e = HOME.get(who);
        if (e == null || e.named() == null) return;
        e.named().slipAway();
        gone(e);
    }

    /** The house whose corner's there, if there's (still) one known. */
    @Nullable
    static Known site(MinecraftServer server, long origin) {
        return get(server).known.get(origin);
    }

    /** Whoever's in, there. */
    static List<ProxyEntity> at(ProxyHouse.Site site) {
        Household h = LIVE.get(site.origin().asLong());
        if (h == null) return List.of();
        List<ProxyEntity> all = new ArrayList<>();
        for (ProxyEntity e : h.in.values()) if (e.isAlive() && !e.isRemoved() && e.named() != null && e.named().home() != null) all.add(e);
        return all;
    }

    /** Up, and with nothing better to do. */
    static boolean idle(ProxyEntity e) {
        for (Household h : LIVE.values()) if (h.in.get(e.who()) == e) return settled(h, e.who()) && !h.talking(e.who());
        return false;
    }

    /** Whatever they were in the middle of saying to each other: that's the end of that. */
    static void interrupt(ProxyEntity e) {
        for (Household h : LIVE.values()) if (h.in.get(e.who()) == e && h.talking(e.who())) hush(h);
    }

    /** Whoever they were after, they aren't now: back to what they were doing. */
    static void standDown(ProxyEntity e) {
        AtHome a = e.named() == null ? null : e.named().home();
        if (a == null) return;
        e.setTarget(null);
        e.setLastHurtByMob(null);
        e.getNavigation().stop();
        if (e.isSleeping()) a.rise(e);
        a.chasing = null;
        a.noticed.clear();
        a.startled = null;
        a.mode = AtHome.Mode.SPOT;
        a.to = null;
        a.until = 0;
    }

    /** Off from home, on business. */
    public static void gone(ProxyEntity e) {
        HOME.remove(e.who(), e);
        for (Household h : LIVE.values()) {
            if (!h.in.remove(e.who(), e)) continue;
            if (e.getServer() != null) h.away.put(e.who(), e.getServer().overworld().getGameTime() + 20 * 300);
            if (h.talking(e.who())) hush(h);
        }
    }

    /** Can anybody see this place from where they're looking (or are they right beside it)? */
    private static boolean anySees(ServerLevel level, Vec3 at) {
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator()) continue;
            double d = p.getEyePosition().distanceTo(at);
            if (d < 5 || d < 70 && p.getViewVector(1f).dot(at.subtract(p.getEyePosition()).normalize()) > 0.3 && clear(level, p.getEyePosition(), at, p)) return true;
        }
        return false;
    }

    /** Nothing between them that can't be seen through (glass can). */
    private static boolean clear(ServerLevel level, Vec3 a, Vec3 b, net.minecraft.world.entity.Entity who) {
        return level.clip(new ClipContext(a, b, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, who)).getType() == HitResult.Type.MISS;
    }

    // ================================================================ what they do all day

    /** What part of the day it is for this one: n in bed, d day, s supper, e evening and night. (Nobody goes to bed at quite the same time.) */
    static char part(ServerLevel level, NamedProxy who) {
        long t = Math.floorMod(level.getDayTime() - who.id * 137L % 900L, DAY);
        return t < 3400 || t > 23300 ? 'n' : t < 11000 ? 'd' : t < 13000 ? 's' : 'e';
    }

    /** The same, for whoever lives there: while there's somebody shut in the room they sleep in, they sit up instead. */
    private static char part(ServerLevel level, Household h, NamedProxy who) {
        char part = part(level, who);
        return part == 'n' && Captured.occupied(h.site) && h.plan.beds().containsKey(who) && Captured.inCell(h.site, beside(h, who)) ? 'e' : part;
    }

    /** Somewhere of the kind they'd be at this time of day, that nobody else has. {@code by}: near there, if there is one near there. */
    @Nullable
    private static HomePlans.Spot pick(ServerLevel level, Household h, NamedProxy who, char part, @Nullable Vec3 by) {
        List<HomePlans.Spot> can = new ArrayList<>();
        for (HomePlans.Spot s : h.plan.spots()) if (s.suits(who, part) && !taken(h, s, who) && !shut(h, s) && (by == null || near(s.at(), by))) can.add(s);
        return can.isEmpty() ? null : can.get(level.random.nextInt(can.size()));
    }

    /** Near enough to talk. */
    private static boolean near(Vec3 a, Vec3 b) {
        return flat(a, b) < 7 && Math.abs(a.y - b.y) < 2;
    }

    /** In the room they've got somebody locked in. */
    private static boolean shut(Household h, HomePlans.Spot s) {
        return Captured.occupied(h.site) && Captured.inCell(h.site, h.site.at(s.at().x, s.at().y, s.at().z));
    }

    private static boolean taken(Household h, HomePlans.Spot s, NamedProxy but) {
        Vec3 at = h.site.at(s.at().x, s.at().y, s.at().z);
        for (Map.Entry<NamedProxy, ProxyEntity> e : h.in.entrySet()) {
            AtHome a = e.getKey() == but || e.getValue().named() == null ? null : e.getValue().named().home();
            if (a != null && a.mode == AtHome.Mode.SPOT && a.to != null && a.to.distanceToSqr(at) < 1.0) return true;
        }
        return false;
    }

    private static void take(Household h, ProxyEntity e, AtHome a, HomePlans.Spot s, long now, RandomSource r) {
        a.go(AtHome.Mode.SPOT, h.site.at(s.at().x, s.at().y, s.at().z), h.site.at(s.look().x, s.look().y, s.look().z), s.pose(), s.doing(),
                now + 20 * (s.pose() == ProxyEntity.NOTHING ? 22 + r.nextInt(30) : 40 + r.nextInt(60)));
    }

    private static Vec3 beside(Household h, NamedProxy who) {
        BlockPos b = h.plan.beds().get(who);
        return b == null ? h.site.middle().getBottomCenter() : h.site.at(b.getX() + 0.5, b.getY() + 0.5, b.getZ() + 0.5);
    }

    private static void toBed(ServerLevel level, Household h, ProxyEntity e, AtHome a) {
        Vec3 bed = beside(h, e.who());
        a.go(AtHome.Mode.BED, bed, bed, ProxyEntity.NOTHING, "going to bed", Long.MAX_VALUE);
    }

    /** Once a second, for each of them that's in. */
    private static void live(ServerLevel level, Household h, ProxyEntity e, long now) {
        AtHome a = e.named().home();
        NamedProxy who = e.who();
        RandomSource r = level.random;
        ServerPlayer nearest = (ServerPlayer) level.getNearestPlayer(e.getX(), e.getY(), e.getZ(), FAR, p -> !p.isSpectator());
        // (nobody left round here, or they've fallen out of the world somehow: they're home again next time)
        if (nearest == null && !near(level, h) || e.getY() < level.getMinBuildHeight() - 4) {
            e.named().slipAway();
            h.in.remove(who, e);
            HOME.remove(who, e);
            return;
        }
        if (a.chasing != null) {
            chase(level, h, e, a, now);
            return;
        }
        if (e.getTarget() != null || e.named().parleying() || e.named().busy()) return;
        if (e.tickCount % 60 == 0) e.heal(1f);
        char part = part(level, h, who);
        if (a.mode == AtHome.Mode.OUT) {
            walk(level, h, e, a, now);
            return;
        }
        if (a.failed >= 3) {
            // no way there from here: they're there anyway, if nobody's looking; and if somebody is, they try something else
            a.failed = 0;
            if (a.to != null && !anySees(level, e.getEyePosition()) && !anySees(level, a.to.add(0, 1.2, 0))) {
                e.getNavigation().stop();
                e.moveTo(a.to.x, a.to.y, a.to.z, e.getYRot(), 0f);
            } else {
                a.until = 0;
            }
        }
        if (h.talking(who)) return;
        if (a.mode == AtHome.Mode.LOOK) {
            if (a.there && a.since > 60 || now > a.until) a.until = 0;
            else return;
        }
        // (with somebody about, nobody goes back to bed)
        boolean up = h.alert(now) && now - h.caught < 20 * 240;
        if (part == 'n' && !up) {
            if (a.mode != AtHome.Mode.BED) {
                e.setDoing(ProxyEntity.NOTHING);
                toBed(level, h, e, a);
            }
            return;
        }
        if (a.mode == AtHome.Mode.BED) {
            if (e.isSleeping()) a.rise(e);
            a.until = 0;
        }
        if (part == 'n') part = 'd';
        boolean right = part != 's' || h.plan.spots().stream().anyMatch(s -> s.who() == who && s.when().indexOf('s') >= 0 && a.to != null
                && h.site.at(s.at().x, s.at().y, s.at().z).distanceToSqr(a.to) < 0.5);
        if (now < a.until && right) return;
        // out for a walk? one at a time by day, two of a night; not with somebody about, and not in the rain much
        if (part != 's' && now >= h.nextOut && !h.alert(now) && (!level.isRaining() || r.nextInt(4) == 0)) {
            int out = 0;
            for (ProxyEntity o : h.in.values()) if (o.named() != null && o.named().home() != null && o.named().home().mode == AtHome.Mode.OUT) out++;
            if (out < (part == 'e' && h.in.size() > 2 ? 2 : 1) && setOut(level, h, e, a, null, now)) {
                h.nextOut = now + 20 * (120 + r.nextInt(150));
                return;
            }
        }
        HomePlans.Spot s = null;
        if (part == 's') {
            // (their own place at the table)
            for (HomePlans.Spot q : h.plan.spots()) if (q.who() == who && q.when().indexOf('s') >= 0 && !taken(h, q, who)) s = q;
        }
        if (s == null) s = pick(level, h, who, part, null);
        if (s == null) s = pick(level, h, who, part == 's' ? 'd' : 'e', null);
        e.setDoing(ProxyEntity.NOTHING);
        if (s == null) a.until = now + 200;
        else take(h, e, a, s, now, r);
    }

    private static boolean near(ServerLevel level, Household h) {
        for (ServerPlayer p : level.players()) if (!p.isSpectator() && flat(p.position(), h.site.middle().getCenter()) < FAR) return true;
        return false;
    }

    /** Busy with whatever it is: a hand moves, and you can hear it. */
    public static void fidget(ServerLevel level, ProxyEntity e, AtHome a) {
        if (a.since % 40 != 0 || a.mode != AtHome.Mode.SPOT || level.random.nextInt(3) != 0) return;
        String d = a.doing;
        SoundEvent s = null;
        float pitch = 0.9f + level.random.nextFloat() * 0.2f, loud = 0.35f;
        ItemStack bits = ItemStack.EMPTY;
        if (d.startsWith("eating") || d.contains("supper") || d.contains("kitchen table")) {
            s = SoundEvents.GENERIC_EAT;
            bits = new ItemStack(Items.BREAD);
        } else if (d.contains("knife") || d.contains("knives")) {
            s = com.faceless.registry.ModSounds.SHARPEN.get();
        } else if (d.contains("washing") || d.contains("scrubbing")) {
            s = SoundEvents.GENERIC_SWIM;
            loud = 0.2f;
        } else if (d.contains("cooking") || d.contains("soup") || d.contains("boiling")) s = SoundEvents.CAMPFIRE_CRACKLE;
        else if (d.contains("loom")) s = SoundEvents.UI_LOOM_TAKE_RESULT;
        else if (d.contains("firewood")) s = SoundEvents.WOOD_PLACE;
        else if (d.contains("read") || d.contains("writing") || d.contains("drawing") || d.contains("books") || d.contains("tapes") || d.contains("cutting something")) s = SoundEvents.BOOK_PAGE_TURN;
        else if (d.contains("working at the table")) s = SoundEvents.SHEEP_SHEAR;
        else if (d.contains("clapping") || d.contains("act for") || d.contains("lines on")) {
            e.gesture(level.random.nextBoolean() ? ProxyEntity.WAVE : ProxyEntity.SHRUG);
            return;
        } else return;
        if (a.pose == ProxyEntity.NOTHING) e.swing(InteractionHand.OFF_HAND);
        level.playSound(null, e.getX(), e.getEyeY() - 0.4, e.getZ(), s, SoundSource.NEUTRAL, loud, pitch);
        if (!bits.isEmpty()) {
            Vec3 m = e.getEyePosition().add(Vec3.directionFromRotation(10, e.getYHeadRot()).scale(0.4)).add(0, -0.2, 0);
            level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, bits), m.x, m.y, m.z, 4, 0.05, 0.05, 0.05, 0.03);
        }
    }

    // ================================================================ what they say to each other

    private static void hush(Household h) {
        for (NamedProxy n : h.talkers) {
            ProxyEntity e = h.in.get(n);
            if (e != null && e.named() != null && e.named().home() != null) e.named().home().talking = null;
        }
        h.talk = null;
        h.talkers = List.of();
    }

    private static boolean settled(Household h, NamedProxy n) {
        ProxyEntity e = h.in.get(n);
        AtHome a = e == null || e.named() == null ? null : e.named().home();
        return a != null && !e.isSleeping() && a.chasing == null && e.getTarget() == null && !e.named().talking() && a.mode == AtHome.Mode.SPOT;
    }

    /** Every tick: the next line of it, or the start of another. */
    private static void talk(Household h, long now) {
        if (h.talk == null) {
            if (now < h.nextTalk || now % 10 != 0) return;
            h.nextTalk = now + 20 * 5;
            begin(h, now, null);
            return;
        }
        // (they've been startled, or somebody's gone)
        for (NamedProxy n : h.talkers) {
            if (!settled(h, n) || h.in.get(n).named().home().startled != null && now < h.in.get(n).named().home().startledUntil) {
                hush(h);
                h.nextTalk = now + 20 * 25;
                return;
            }
        }
        if (h.said == 0) {
            // once they're both sat down
            boolean ready = true;
            for (NamedProxy n : h.talkers) ready &= h.in.get(n).named().home().there;
            if (!ready) {
                if (now - h.gathered > 20 * 25) {
                    hush(h);
                    h.nextTalk = now + 20 * 6;
                }
                return;
            }
        }
        if (now < h.next) return;
        if (h.said >= h.talk.size()) {
            hush(h);
            h.nextTalk = now + 20 * (14 + h.site.origin().hashCode() % 7 + (now % 16));
            return;
        }
        HomePlans.Line l = h.talk.get(h.said++);
        ProxyEntity e = h.in.get(l.who());
        Scenes.say(e, l.says(), null);
        for (NamedProxy n : h.talkers) {
            AtHome a = h.in.get(n).named().home();
            a.until = Math.max(a.until, now + 160);
            ProxyEntity other = null;
            if (n != l.who()) other = e;
            else for (NamedProxy o : h.talkers) if (o != n) other = h.in.get(o);
            a.talking = other;
        }
        h.next = now + 40 + l.says().length();
    }

    /** Two of them, near each other, with something to say that suits. {@code kind}: only that kind (for trying it out). */
    private static boolean begin(Household h, long now, @Nullable String kind) {
        ProxyEntity any = h.in.isEmpty() ? null : h.in.values().iterator().next();
        if (any == null || !(any.level() instanceof ServerLevel level) || h.alert(now) && now - h.caught < 20 * 45) return false;
        Vec3 mid = h.site.middle().getCenter();
        // (it's only worth saying if there's somebody to overhear it)
        boolean heard = false;
        ServerPlayer you = null;
        for (ServerPlayer p : level.players()) {
            double d = flat(p.position(), mid);
            if (p.isSpectator() || d > 48) continue;
            heard |= d < 34;
            if (!ProxyEntity.his(p) && (you == null || d < flat(you.position(), mid))) you = p;
        }
        if (!heard) return false;
        List<NamedProxy> dead = new ArrayList<>();
        for (NamedProxy n : h.plan.live()) if (NamedProxies.get(level.getServer()).state(n) == NamedProxies.DEAD) dead.add(n);
        List<HomePlans.Talk> all = new ArrayList<>(h.plan.talks());
        Collections.shuffle(all, new java.util.Random(level.random.nextLong()));
        all.sort(java.util.Comparator.comparingInt((HomePlans.Talk t) -> h.told.lastIndexOf(t)).thenComparing(t -> t.kind().equals("any") || t.kind().equals("supper") ? 1 : 0));
        for (HomePlans.Talk t : all) {
            if (kind != null && !t.kind().equals(kind)) continue;
            NamedProxy first = t.who().get(0);
            boolean fits = true;
            for (NamedProxy n : t.who()) fits &= settled(h, n) && part(level, h, n) != 'n';
            if (!fits) continue;
            char part = part(level, h, first);
            boolean suits = switch (t.kind()) {
                case "supper" -> part == 's';
                case "you" -> you != null;
                case "sent" -> you != null && part != 'd' && NamedProxies.hunted(you, now) && !Bonds.holds(you, first) && !Partners.promised(level.getServer(), first);
                case "dead" -> !dead.isEmpty();
                case "caught" -> h.alert(now);
                default -> true;
            };
            if (!suits || !gather(level, h, t.who(), now)) continue;
            if (t.kind().equals("sent") && !NamedProxies.tell(you, first, now + 20 * (240 + level.random.nextInt(240)))) continue;
            h.told.remove(t);
            h.told.add(t);
            String name = you == null ? "" : you.getGameProfile().getName(), gone = dead.isEmpty() ? "" : dead.get(level.random.nextInt(dead.size())).name;
            List<HomePlans.Line> lines = new ArrayList<>();
            for (HomePlans.Line l : t.lines()) lines.add(new HomePlans.Line(l.who(), l.says().replace("{you}", name).replace("{dead}", gone)));
            h.talkers = List.copyOf(new java.util.LinkedHashSet<>(t.who()));
            h.talk = lines;
            h.said = 0;
            h.gathered = h.next = now;
            boolean plain = t.kind().equals("any") || t.kind().equals("supper");
            if (plain && kind == null && h.talkers.size() == 2 && now >= h.nextAI && FacelessAI.enabled() && level.random.nextInt(3) == 0) think(level, h, part, now);
            return true;
        }
        return false;
    }

    /** Something nobody wrote for them, now and then: about whatever they're really doing. (What's written is what they say if it doesn't come.) */
    private static void think(ServerLevel level, Household h, char part, long now) {
        h.nextAI = now + 20 * 60 * 12;
        NamedProxy a = h.talkers.get(0), b = h.talkers.get(1);
        String house = switch (h.site.house()) {
            case CABIN -> "an old log cabin with a porch and a loft";
            case CLINIC -> "an abandoned clinic with a hole in the roof";
            case TENT -> "a faded circus tent with a stage, and a wagon beside it";
            case BURNT -> "a house that half burned down";
            case HOUSE -> "an ordinary family house out in the woods, painted, with the windows covered";
        };
        String scene = "They live together, with the others, in " + house + ". They're at home, and they think nobody can hear them. It's " + (part == 's' ? "supper time" : part == 'd' ? "the middle of the day" : "night")
                + (level.isRaining() ? " and raining" : "") + ". \"" + a.key + "\" is " + h.in.get(a).named().home().doing + "; \"" + b.key + "\" is " + h.in.get(b).named().home().doing
                + ". They talk the way people do who share a kitchen: about the house, the food, whose turn it is, something that happened this week, something one of them has noticed about the other. Nobody fights and nobody leaves.";
        List<NamedMind.Said> own = new ArrayList<>();
        for (HomePlans.Line l : h.talk) own.add(new NamedMind.Said(l.who() == a, l.says()));
        h.next = now + 20 * 10; // (they wait for it, up to the time it has)
        List<HomePlans.Line> was = h.talk;
        NamedMind.between(level.getServer(), a, b, scene, null, own, said -> {
            if (h.talk != was || h.said > 0) return;
            List<HomePlans.Line> lines = new ArrayList<>();
            for (NamedMind.Said s : said) lines.add(new HomePlans.Line(s.first() ? a : b, s.line()));
            h.talk = lines;
            h.next = level.getServer().overworld().getGameTime();
        });
    }

    /** They're near enough each other to talk, or there are places near each other for them and they go there. */
    private static boolean gather(ServerLevel level, Household h, List<NamedProxy> who, long now) {
        Vec3 first = h.in.get(who.get(0)).named().home().to;
        boolean close = first != null;
        for (NamedProxy n : who) {
            Vec3 at = h.in.get(n).named().home().to;
            close &= at != null && at.distanceTo(first) < 7.5 && Math.abs(at.y - first.y) < 2;
        }
        if (close) return true;
        char part = part(level, h, who.get(0));
        for (int tries = 0; tries < 8; tries++) {
            HomePlans.Spot a = pick(level, h, who.get(0), part, null);
            if (a == null) return false;
            Map<NamedProxy, HomePlans.Spot> got = new EnumMap<>(NamedProxy.class);
            got.put(who.get(0), a);
            for (NamedProxy n : new HashSet<>(who)) {
                if (n == who.get(0)) continue;
                for (int i = 0; i < 6 && !got.containsKey(n); i++) {
                    HomePlans.Spot b = pick(level, h, n, part, a.at());
                    if (b != null && got.values().stream().noneMatch(s -> s.at().distanceTo(b.at()) < 0.9)) got.put(n, b);
                }
            }
            if (got.size() < new HashSet<>(who).size()) continue;
            got.forEach((n, s) -> {
                ProxyEntity e = h.in.get(n);
                e.setDoing(ProxyEntity.NOTHING);
                take(h, e, e.named().home(), s, now, level.random);
            });
            return true;
        }
        return false;
    }

    // ================================================================ whether they know you're there

    /** Every quarter of a second, for each of them: what they can see and hear of anybody near. */
    private static void notice(Household h, ProxyEntity e, long now) {
        AtHome a = e.named() == null ? null : e.named().home();
        if (a == null || a.chasing != null || e.getTarget() != null || now < a.givenUp || !(e.level() instanceof ServerLevel level)) return;
        for (ServerPlayer p : level.players()) {
            Float had = a.noticed.get(p.getUUID());
            if (p.isSpectator() || p.isCreative() || !p.isAlive() || e.distanceToSqr(p) > 34 * 34) {
                if (had != null) a.noticed.remove(p.getUUID());
                continue;
            }
            float gain = Captured.shutIn(p) ? 0f : senses(level, e, p) * (h.alert(now) ? 1.5f : 1f) * (h.talking(e.who()) ? 0.7f : 1f);
            float all = Mth.clamp((had == null ? 0f : had) + (gain > 0.3f ? gain : -1.2f), 0f, SURE);
            add(level, h, e, a, p, all - (had == null ? 0f : had), now);
        }
    }

    /** How much more of this player they've noticed, in a quarter of a second. */
    static float senses(ServerLevel level, ProxyEntity e, ServerPlayer p) {
        double d = e.distanceTo(p);
        Vec3 eye = e.getEyePosition(), them = p.getEyePosition();
        boolean asleep = e.isSleeping(), open = d < 30 && (clear(level, eye, them, e) || clear(level, eye, p.position().add(0, 0.5, 0), e));
        double step = Math.hypot(p.getX() - p.xOld, p.getZ() - p.zOld);
        Vec3 v = p.getKnownMovement();
        boolean moving = Math.max(step, v == null ? 0 : v.horizontalDistance()) > 0.03;
        float gain = 0f;
        if (open && !asleep) {
            Vec3 to = them.subtract(eye).multiply(1, 0, 1).normalize();
            double facing = Vec3.directionFromRotation(0, e.getYHeadRot()).dot(to);
            // (out of the corner of an eye, if they're close)
            boolean aside = facing <= 0.3 && facing > -0.25 && d < 7;
            if (facing > 0.3 || aside || d < 1.8) {
                float light = level.getMaxLocalRawBrightness(BlockPos.containing(them)) / 15f;
                float seen = 0.12f + 0.88f * light;
                if (CarriedLight.carrying(p)) seen = 1.4f;
                if (p.isCrouching()) seen *= 0.35f;
                if (!moving) seen *= 0.6f;
                if (aside) seen *= 0.4f;
                if (p.hasEffect(MobEffects.INVISIBILITY)) seen *= 0.1f;
                gain += (float) (seen * 20 * Math.max(0, 1 - d / 30) * (d < 3 ? 2 : 1));
            }
        }
        // (right behind them: they feel it, sooner or later)
        if (open && !asleep && d < 3.5) gain += p.isCrouching() ? 0.7f : 1.7f;
        if (moving && p.onGround() && !p.isCrouching()) {
            float far = p.isSprinting() ? 14f : 6.5f, loud = p.isSprinting() ? 13f : 5f;
            if (d < far) gain += (float) (loud * (1 - d / far) * (open ? 1 : 0.7) * (asleep ? 0.5 : 1));
        }
        return gain;
    }

    /** They've made a noise there: anyone at home near enough hears it. */
    public static void noise(ServerPlayer p, Vec3 at, float loud, double far) {
        if (LIVE.isEmpty() || p.isCreative() || p.isSpectator()) return;
        long now = p.getServer().overworld().getGameTime();
        for (Household h : LIVE.values()) {
            for (ProxyEntity e : List.copyOf(h.in.values())) {
                AtHome a = e.level() != p.level() || e.named() == null ? null : e.named().home();
                double d = a == null ? far : Math.sqrt(e.distanceToSqr(at));
                if (d < far && a.chasing == null && e.getTarget() == null) add(p.serverLevel(), h, e, a, p, (float) (loud * (1 - d / far)) * (e.isSleeping() ? 0.7f : 1f), now);
            }
        }
    }

    private static void add(ServerLevel level, Household h, ProxyEntity e, AtHome a, ServerPlayer p, float more, long now) {
        if (now < a.givenUp) return;
        float all = Mth.clamp(a.noticed.getOrDefault(p.getUUID(), 0f) + more, 0f, SURE);
        a.noticed.put(p.getUUID(), all);
        if (all < WONDER || more <= 0) return;
        if (Captured.shutIn(p)) { // (they know who that is. what are they up to in there?)
            a.noticed.remove(p.getUUID());
            Captured.heard(p, e, h.site);
            return;
        }
        NamedProxy who = e.who();
        if (ProxyEntity.his(p) && !ProxyEntity.grudge(p) || Bonds.holds(p, who)) {
            if (Captured.held(p)) return; // (they never saw a thing)
            // a friend, or one of his
            if (e.isSleeping() || now < a.nextGreet || !clear(level, e.getEyePosition(), p.getEyePosition(), e)) return;
            a.nextGreet = now + 20 * 600;
            a.startled = p.getEyePosition();
            a.startledUntil = now + 50;
            if (h.talking(who)) hush(h);
            Scenes.say(e, HomePlans.say("friend", who, e.getRandom()), p);
            return;
        }
        if (all >= SURE && hunting(h, p) >= 2) {
            // (two of them are seeing to it)
            a.startled = p.getEyePosition();
            a.startledUntil = now + 40;
            if (e.isSleeping()) a.rise(e);
            return;
        }
        if (all >= SURE) {
            caught(level, h, e, p, now);
            return;
        }
        a.startled = p.getEyePosition();
        if (now < a.nextHear) return;
        a.nextHear = now + 20 * 14;
        if (e.isSleeping()) a.rise(e);
        a.startledUntil = now + 60 + e.getRandom().nextInt(30);
        if (h.talking(who)) hush(h);
        h.nextTalk = Math.max(h.nextTalk, now + 20 * 12);
        Scenes.say(e, HomePlans.say("hear", who, e.getRandom()), p);
        // and goes to see (not every time; and not all of them)
        boolean someone = false;
        for (ProxyEntity o : h.in.values()) someone |= o != e && o.named() != null && o.named().home() != null && o.named().home().mode == AtHome.Mode.LOOK;
        if (a.mode == AtHome.Mode.BED || !someone && a.mode != AtHome.Mode.OUT && e.getRandom().nextInt(3) != 0) {
            Vec3 toward = p.position().subtract(e.position()).multiply(1, 0, 1);
            Vec3 to = p.position().subtract(toward.normalize().scale(Math.min(3.5, toward.length() * 0.5)));
            a.go(AtHome.Mode.LOOK, to, p.getEyePosition(), ProxyEntity.NOTHING, "seeing what that noise was", now + 20 * 16);
        }
    }

    private static int hunting(Household h, ServerPlayer p) {
        int n = 0;
        for (ProxyEntity e : h.in.values()) if (e.named() != null && e.named().home() != null && e.named().home().chasing(p)) n++;
        return n;
    }

    /** Hit, at home: there's no doubt about it then. */
    public static void struck(ProxyEntity e, ServerPlayer p) {
        if (p.isCreative() || ProxyEntity.his(p) && !ProxyEntity.grudge(p)) return;
        for (Household h : LIVE.values()) if (h.in.get(e.who()) == e && e.level() instanceof ServerLevel level) caught(level, h, e, p, p.getServer().overworld().getGameTime());
    }

    /** They've seen you: this one, and one more of them, come after you. */
    private static void caught(ServerLevel level, Household h, ProxyEntity e, ServerPlayer p, long now) {
        AtHome a = e.named().home();
        if (a == null || a.chasing(p)) return;
        boolean fresh = now - h.caught > 20 * 20;
        h.caught = now;
        hush(h);
        h.nextTalk = now + 20 * 60;
        after(e, a, p, now);
        Scenes.say(e, HomePlans.say("caught", e.who(), e.getRandom()), p);
        if (!fresh) return;
        if (!Captured.held(p)) com.faceless.ai.Events.note(p, "named", "they were caught spying on " + e.who().name + " at the house in the woods where some of your people live");
        List<ProxyEntity> others = new ArrayList<>(h.in.values());
        others.remove(e);
        others.sort(java.util.Comparator.comparingDouble(o -> o.distanceToSqr(p)));
        boolean two = false;
        for (ProxyEntity o : others) {
            AtHome b = o.named() == null ? null : o.named().home();
            if (b == null || o.distanceToSqr(e) > 26 * 26 || Bonds.holds(p, o.who())) continue;
            if (o.isSleeping()) b.rise(o);
            b.startled = p.getEyePosition();
            b.startledUntil = now + 80;
            if (two) continue;
            two = true;
            Correspondence.later(p, 30, q -> {
                if (o.isAlive() && o.named() != null && o.named().home() == b && q.isAlive() && b.chasing == null && hunting(h, q) < 2) {
                    after(o, b, q, q.getServer().overworld().getGameTime());
                    Scenes.say(o, HomePlans.say("caught", o.who(), o.getRandom()), q);
                }
            });
        }
    }

    private static void after(ProxyEntity e, AtHome a, ServerPlayer p, long now) {
        a.rise(e);
        a.noticed.clear();
        a.startled = null;
        a.chasing = p.getUUID();
        a.chaseUntil = now + 20 * 45;
        a.lastSaw = now;
        if (e.wants(p) && e.canAttack(p)) e.setTarget(p);
    }

    /** Still after them? Not for ever, not far from home, and not once they've lost sight of them. */
    private static void chase(ServerLevel level, Household h, ProxyEntity e, AtHome a, long now) {
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(a.chasing);
        boolean there = p != null && p.isAlive() && p.level() == level && !p.isCreative() && !p.isSpectator();
        if (there && e.distanceToSqr(p) < 40 * 40 && clear(level, e.getEyePosition(), p.getEyePosition(), e)) a.lastSaw = now;
        boolean over = !there || Bonds.holds(p, e.who()) || now > a.chaseUntil || now - a.lastSaw > 20 * 7 || flat(e.position(), h.site.middle().getCenter()) > 52;
        if (!over) {
            if (e.getTarget() == null && !e.named().listening() && e.wants(p) && e.canAttack(p)) e.setTarget(p);
            return;
        }
        a.chasing = null;
        a.givenUp = now + 20 * 15;
        a.noticed.clear();
        e.setTarget(null);
        e.setLastHurtByMob(null);
        e.getNavigation().stop();
        a.mode = AtHome.Mode.SPOT;
        a.to = null;
        a.until = 0;
        if (there) Scenes.say(e, HomePlans.say("lost", e.who(), e.getRandom()), null);
    }

    // ================================================================ out for a walk

    static final String[] ERRANDS = {"wood", "alone", "leave", "him"};

    /** Somewhere in the trees round the house, with a way to it. */
    @Nullable
    private static Vec3 outside(ServerLevel level, Household h, int least, int most, boolean unseen) {
        BlockPos mid = h.site.middle();
        for (int i = 0; i < 24; i++) {
            double way = level.random.nextDouble() * Math.PI * 2, far = least + level.random.nextDouble() * (most - least);
            BlockPos q = SightingFinder.standingSpot(level, Mth.floor(mid.getX() + Math.cos(way) * far), Mth.floor(mid.getZ() + Math.sin(way) * far), mid.getY());
            if (q == null || Math.abs(q.getY() - mid.getY()) > 9 || !level.canSeeSky(q) && level.getBlockState(q.below()).is(BlockTags.PLANKS) || !unseen && !Adapt.nearTrees(level, q)) continue;
            Vec3 v = q.getBottomCenter();
            if (!unseen || !anySees(level, v.add(0, 1.6, 0))) return v;
        }
        return null;
    }

    private static boolean setOut(ServerLevel level, Household h, ProxyEntity e, AtHome a, @Nullable String what, long now) {
        Vec3 to = outside(level, h, 22, 38, false);
        if (to == null) return false;
        Vec3 door = h.site.doorstep().getBottomCenter();
        List<Vec3> way = new ArrayList<>();
        way.add(door);
        int legs = Math.max(1, (int) Math.round(door.distanceTo(to) / 11));
        for (int i = 1; i < legs; i++) {
            Vec3 m = door.lerp(to, i / (double) legs);
            // (round the house, not through it)
            if (h.site.box(2).isInside(BlockPos.containing(m))) continue;
            BlockPos q = SightingFinder.standingSpot(level, Mth.floor(m.x), Mth.floor(m.z), Mth.floor(m.y));
            if (q != null) way.add(q.getBottomCenter());
        }
        way.add(to);
        a.way = way;
        a.leg = 0;
        a.back = false;
        a.errand = what != null ? what : ERRANDS[level.random.nextInt(ERRANDS.length)];
        a.errandStep = 0;
        a.errandNext = 0;
        leg(a, now);
        return true;
    }

    private static final Map<String, String> ON = Map.of("wood", "going out to cut some wood", "alone", "going off somewhere by themselves", "leave", "going to leave something at the foot of a tree", "him", "going to meet him");

    private static void leg(AtHome a, long now) {
        Vec3 to = a.way.get(a.leg);
        int prev = a.back ? a.leg + 1 : a.leg - 1;
        // (at each stop they look back the way they came)
        Vec3 look = prev >= 0 && prev < a.way.size() ? a.way.get(prev).add(0, 1.4, 0) : to.add(0, 1.4, 0);
        a.go(AtHome.Mode.OUT, to, look, ProxyEntity.NOTHING, a.back ? "on the way home" : ON.getOrDefault(a.errand, "out for a walk"), now + 20 * 40);
    }

    /** Once a second while they're out. */
    private static void walk(ServerLevel level, Household h, ProxyEntity e, AtHome a, long now) {
        boolean last = !a.back && a.leg == a.way.size() - 1;
        if (!a.there) {
            if (now <= a.until && a.failed < 4) return;
            // can't get there: near enough, or give it up
            a.failed = 0;
            if (a.back && a.leg == 0) {
                home(a);
                return;
            }
        } else if (last) {
            if (!errand(level, e, a, now)) return;
        } else if (a.since < (a.back || a.leg == 0 ? 6 : 34)) {
            return;
        }
        if (last) a.back = true;
        if (a.back && a.leg == 0) {
            home(a);
            return;
        }
        e.setDoing(ProxyEntity.NOTHING);
        a.leg += a.back ? -1 : 1;
        leg(a, now);
    }

    private static void home(AtHome a) {
        a.mode = AtHome.Mode.SPOT;
        a.to = null;
        a.until = 0;
        a.way = List.of();
    }

    /** What they went out there to do. True: that's done. */
    private static boolean errand(ServerLevel level, ProxyEntity e, AtHome a, long now) {
        NamedProxy who = e.who();
        if (a.errandStep == 0) {
            a.errandStep = 1;
            a.errandNext = now + 30;
            switch (a.errand) {
                case "wood" -> {
                    BlockPos log = log(level, e.blockPosition());
                    if (log != null) a.look = log.getCenter();
                    a.doing = "cutting wood";
                }
                case "alone" -> {
                    a.pose = ProxyEntity.SITTING;
                    a.doing = "sitting by themselves";
                    a.look = e.position().add(e.getLookAngle().multiply(1, 0, 1).normalize().scale(6)).add(0, 0.6, 0);
                }
                case "him" -> meet(level, e, a);
                default -> {
                    BlockPos log = log(level, e.blockPosition());
                    if (log != null) a.look = Vec3.atBottomCenterOf(log);
                    a.doing = "leaving something at the foot of a tree";
                }
            }
            return false;
        }
        if (now < a.errandNext) return false;
        int n = a.errandStep++;
        switch (a.errand) {
            case "wood" -> {
                if (n > 14) return true;
                e.swing(InteractionHand.MAIN_HAND);
                level.playSound(null, a.look.x, a.look.y, a.look.z, com.faceless.registry.ModSounds.AXE_CHOP.get(), SoundSource.NEUTRAL, 2.2f, 0.94f + level.random.nextFloat() * 0.1f);
                a.errandNext = now + 18 + level.random.nextInt(22);
                return false;
            }
            case "leave" -> {
                if (n == 1) {
                    e.swing(InteractionHand.OFF_HAND);
                    for (ItemStack s : left(level.random)) {
                        var item = e.spawnAtLocation(s, 0.3f);
                        if (item != null) item.setDeltaMovement(a.look.subtract(e.position()).multiply(1, 0, 1).normalize().scale(0.12).add(0, 0.1, 0));
                    }
                    Scenes.say(e, "*puts something down between the roots, and looks round before they get up.", null);
                    a.errandNext = now + 70;
                    return false;
                }
                return true;
            }
            default -> {
                String[] lines = HomePlans.says(a.errand.equals("him") ? "him" : "alone", who);
                if (n > lines.length) return true;
                Scenes.say(e, lines[n - 1], null);
                a.errandNext = now + 70 + lines[n - 1].length() * 2L;
                return false;
            }
        }
    }

    @Nullable
    private static BlockPos log(ServerLevel level, BlockPos at) {
        BlockPos best = null;
        for (BlockPos q : BlockPos.betweenClosed(at.offset(-5, 0, -5), at.offset(5, 1, 5))) {
            if (level.getBlockState(q).is(BlockTags.LOGS) && (best == null || q.distSqr(at) < best.distSqr(at))) best = q.immutable();
        }
        return best;
    }

    private static List<ItemStack> left(RandomSource r) {
        List<ItemStack> all = new ArrayList<>(List.of(new ItemStack(Items.BREAD, 2 + r.nextInt(3)), new ItemStack(Items.ARROW, 6 + r.nextInt(8)), new ItemStack(Items.IRON_INGOT, 2 + r.nextInt(3)),
                new ItemStack(com.faceless.registry.ModItems.BATTERY.get(), 1 + r.nextInt(2)), new ItemStack(Items.TORCH, 6 + r.nextInt(8)), new ItemStack(Items.GOLDEN_APPLE),
                new ItemStack(com.faceless.registry.ModItems.FLARE.get()), new ItemStack(Items.EMERALD, 1 + r.nextInt(3))));
        Collections.shuffle(all, new java.util.Random(r.nextLong()));
        return all.subList(0, 2 + r.nextInt(2));
    }

    /** He's there, among the trees. (Only whoever followed them ever sees him.) */
    private static void meet(ServerLevel level, ProxyEntity e, AtHome a) {
        a.doing = "standing in the trees, talking to him";
        ServerPlayer p = (ServerPlayer) level.getNearestPlayer(e.getX(), e.getY(), e.getZ(), 64, q -> !q.isSpectator());
        double base = p == null ? level.random.nextDouble() * Math.PI * 2 : Math.atan2(e.getZ() - p.getZ(), e.getX() - p.getX());
        for (int i = 0; i < 14; i++) {
            // (beyond them from wherever you are, and off to one side: you can see the both of them)
            double way = base + (i % 2 == 0 ? 1 : -1) * (0.95 + i / 2 * 0.3), far = 4.2 + i % 3 * 0.6;
            BlockPos q = SightingFinder.standingSpot(level, Mth.floor(e.getX() + Math.cos(way) * far), Mth.floor(e.getZ() + Math.sin(way) * far), e.blockPosition().getY());
            if (q == null || Math.abs(q.getY() - e.getY()) > 2) continue;
            a.look = q.getBottomCenter().add(0, 2.6, 0);
            if (p == null || HauntManager.hasActiveSighting(p)) return;
            FacelessEntity him = ModEntities.FACELESS.get().create(level);
            if (him == null) return;
            him.moveTo(q.getX() + 0.5, q.getY(), q.getZ() + 0.5, 0f, 0f);
            him.init(p, Math.max(1, p.getData(com.faceless.registry.ModAttachments.HAUNT).stage(p.getServer().overworld().getGameTime())));
            him.hear(e);
            level.addFreshEntity(him);
            return;
        }
    }

    // ================================================================ for whoever runs the place

    /** One of them put up in front of you. */
    @Nullable
    public static ProxyHouse.Site raise(ServerPlayer p, ProxyHouse house) {
        net.minecraft.core.Direction front = p.getDirection().getOpposite();
        BlockPos mid = p.blockPosition().relative(p.getDirection(), Math.max(house.wide, house.deep) / 2 + 9);
        ProxyHouse.Site s = house.raise(p.serverLevel(), mid, front);
        if (s != null) add(p.serverLevel(), s);
        return s;
    }

    /** Get on with it: whoever's at home nearest starts talking ({@code out} null), or goes out on that errand. */
    public static String nudge(ServerPlayer p, @Nullable String out, @Nullable String kind) {
        Household best = null;
        for (Household h : LIVE.values()) if (!h.in.isEmpty() && (best == null || flat(p.position(), h.site.middle().getCenter()) < flat(p.position(), best.site.middle().getCenter()))) best = h;
        if (best == null) return "Nobody's at home anywhere near here.";
        long now = p.getServer().overworld().getGameTime();
        if (out == null) {
            hush(best);
            return begin(best, now, kind) ? "They're about to say something." : "Nobody there has anything like that to say just now.";
        }
        for (ProxyEntity e : best.in.values()) {
            AtHome a = e.named().home();
            if (a.mode == AtHome.Mode.OUT || a.chasing != null) continue;
            if (e.isSleeping()) a.rise(e);
            if (best.talking(e.who())) hush(best);
            if (setOut(p.serverLevel(), best, e, a, out, now)) return e.who().name + " is going out (" + out + ").";
        }
        return "Nobody there can go out just now.";
    }

    /** Every house that's been found, and who's in. */
    public static String describe(MinecraftServer server) {
        StringBuilder b = new StringBuilder();
        for (Known k : houses(server)) {
            BlockPos m = k.site.middle();
            b.append(b.isEmpty() ? "" : "\n").append(k.site.house().key).append(" at ").append(m.getX()).append(' ').append(m.getY()).append(' ').append(m.getZ());
            Household h = LIVE.get(k.site.origin().asLong());
            if (h == null || h.in.isEmpty()) {
                b.append(": nobody about");
                continue;
            }
            h.in.forEach((n, e) -> b.append("\n  ").append(n.name).append(": ").append(e.isSleeping() ? "in bed" : e.named().home().doing));
        }
        return b.isEmpty() ? "None found yet. /locate structure faceless:house_cabin (or clinic, tent, burnt, house) finds one." : b.toString();
    }

    /** (For the tests.) */
    @Nullable
    static ProxyEntity in(NamedProxy who) {
        return HOME.get(who);
    }

    static String why(ServerLevel level, ProxyHouse.Site site, NamedProxy who) {
        long now = level.getServer().overworld().getGameTime();
        NamedProxies all = NamedProxies.get(level.getServer());
        Household h = LIVE.get(site.origin().asLong());
        return "house " + (h == null ? "not lived in" : "with " + h.in.keySet() + " in, away " + h.away) + ", ticking " + level.isPositionEntityTicking(site.middle()) + ", state " + all.state(who)
                + ", free " + all.free(who, now) + ", promised " + Partners.promised(level.getServer(), who) + ", left " + Bonds.left(level.getServer(), who) + ", part " + part(level, who);
    }

    static void visitNow(ServerLevel level, ProxyHouse.Site site) {
        add(level, site);
        second(level.getServer());
    }

    static void forget(MinecraftServer server, ProxyHouse.Site site) {
        Household h = LIVE.remove(site.origin().asLong());
        if (h != null) for (ProxyEntity e : List.copyOf(h.in.values())) {
            HOME.remove(e.who(), e);
            e.named().slipAway();
        }
        get(server).known.remove(site.origin().asLong());
        get(server).setDirty();
    }
}
