package com.faceless.haunt;

import com.faceless.ai.Events;
import com.faceless.ai.Personas;
import com.faceless.config.FacelessConfig;
import com.faceless.entity.AtHome;
import com.faceless.entity.Named;
import com.faceless.entity.NamedProxy;
import com.faceless.entity.ProxyEntity;
import com.faceless.network.BlackoutPayload;
import com.faceless.network.BoltPayload;
import com.faceless.network.Net;
import com.faceless.registry.ModAttachments;
import com.faceless.registry.ModSounds;
import com.faceless.world.ProxyHouse;
import com.faceless.world.ProxyHouseStructure;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Taken alive. What would have killed them, from one of his proxies, sometimes only knocks them out: they come to on the
 * floor of a room in one of the houses his people live in (haunt/Homes), with nothing in their pockets and the door
 * bolted from the other side. He's coming for them, in a quarter of an hour or so, and then they're in his woods.
 *
 * <p>Out of there: work the bolt loose from the inside (whoever's near hears it, less if you're crouched, and comes to
 * look), or slip out past whoever's opened the door, and then through the house without being seen; or talk one of them
 * round, through the door; or a friend comes in and draws the bolt; or one of the named ones who's fond of you does.
 * What they were carrying is in a chest in the same house, and stays theirs until they come for it.
 *
 * <p>Nothing's built or broken for any of this: the door's just a door, and it's the hands on it that are stopped.
 */
public final class Captured {
    private Captured() {}

    /** How long until he comes; how much sooner for every time they're dragged back; how long before there's any chance of another time. */
    static final int KEPT_FOR = 20 * 60 * 14, SOONER = 20 * 120, REST = 24000 * 3;
    /** Any house further than this is too far to carry anyone (and how far round to look for one nobody's found yet, in structure regions). */
    private static final int FAR = 900, LOOK = 4;
    private static final long NOWHERE = Long.MIN_VALUE;
    /** So many goes at the bolt and it's loose (five a second, on their feet; crouched it takes twice as long). */
    static final int GOES = 110;

    /** What a house keeps people in, in its own blocks: the room (corner to corner), its door, where they wake, where to stand outside the door, and where their things go. */
    record Cell(BlockPos from, BlockPos to, BlockPos door, Vec3 wake, Vec3 outside, BlockPos things) {}

    private static final Map<ProxyHouse, Cell> CELLS = Map.of(
            ProxyHouse.CABIN, new Cell(new BlockPos(9, 1, 1), new BlockPos(11, 3, 7), new BlockPos(8, 1, 3), new Vec3(10.5, 1, 3.5), new Vec3(7.5, 1, 3.5), new BlockPos(1, 1, 7)),
            ProxyHouse.CLINIC, new Cell(new BlockPos(10, 1, 1), new BlockPos(13, 4, 8), new BlockPos(9, 1, 7), new Vec3(11.5, 1, 7.5), new Vec3(8.5, 1, 7.5), new BlockPos(4, 1, 1)),
            ProxyHouse.TENT, new Cell(new BlockPos(22, 2, 7), new BlockPos(24, 4, 12), new BlockPos(21, 2, 11), new Vec3(23.5, 2, 11.5), new Vec3(20.6, 2, 11.5), new BlockPos(6, 1, 15)),
            ProxyHouse.HOUSE, new Cell(new BlockPos(10, 5, 6), new BlockPos(13, 7, 9), new BlockPos(9, 5, 8), new Vec3(11.5, 5.07, 8.5), new Vec3(8.5, 5, 8.5), new BlockPos(6, 1, 1)));

    /** One player's: whether they're held, and where; and what was taken off them, until they get it back. */
    public static final class State {
        public boolean held;
        /** They've been put in the room (and aren't still being carried there). */
        boolean arrived;
        /** Which house (its corner), and which one their things are in. */
        long site, thingsAt;
        long since, due, rest;
        int tries;
        ListTag things = new ListTag();

        // (not saved)
        boolean taking, loose, warned, helped, spoken;
        long takingAt;
        float bolt;
        int workedAt = -1000, workedLast;
        @Nullable
        Boolean told;
        /** (Which house it'll be is still being worked out.) */
        @Nullable
        CompletableFuture<Optional<ProxyHouse.Site>> looking;

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putBoolean("held", held);
            t.putBoolean("arrived", arrived);
            t.putLongArray("T", new long[]{site, thingsAt, since, due, rest});
            t.putInt("tries", tries);
            t.put("things", things.copy());
            return t;
        }

        void load(CompoundTag t) {
            held = t.getBoolean("held");
            arrived = t.getBoolean("arrived");
            long[] l = t.getLongArray("T");
            if (l.length == 5) {
                site = l[0];
                thingsAt = l[1];
                since = l[2];
                due = l[3];
                rest = l[4];
            } else held = false;
            tries = t.getInt("tries");
            things = t.getList("things", Tag.TAG_COMPOUND);
        }
    }

    /** A house with somebody in its back room: whether the bolt's across, and who's at the door, and why. */
    private static final class Room {
        final ProxyHouse.Site site;
        final Cell cell;
        boolean bolted = true, open;
        @Nullable
        ProxyEntity at;
        String why = "";
        long until, limit, nextFood, nextLook;

        Room(ProxyHouse.Site site) {
            this.site = site;
            cell = CELLS.get(site.house());
        }
    }

    private static final Map<Long, Room> ROOMS = new HashMap<>();
    private static final TicketType<ChunkPos> TAKEN = TicketType.create("faceless_taken", Comparator.comparingLong(ChunkPos::toLong), 100);
    /** (For the tests: always, or never.) */
    @Nullable
    static Boolean surely;

    private static State of(ServerPlayer p) {
        return p.getData(ModAttachments.HAUNT).captured;
    }

    private static long now(MinecraftServer s) {
        return s.overworld().getGameTime();
    }

    public static boolean held(ServerPlayer p) {
        return of(p).held;
    }

    /** Shut in (or on the way there): nobody needs to go for them. */
    public static boolean shutIn(ServerPlayer p) {
        State c = of(p);
        return c.held && (c.taking || !c.loose);
    }

    /** That one's keeping them, and they could be talking through the door. */
    static boolean keeping(ServerPlayer p, ProxyEntity e) {
        State c = of(p);
        AtHome a = e.named() == null ? null : e.named().home();
        return c.held && !c.taking && a != null && a.site.origin().asLong() == c.site && e.getTarget() != p;
    }

    /** How long until he's here for them, for whoever's thinking about it. */
    static int minutesLeft(ServerPlayer p) {
        return (int) Math.max(1, (of(p).due - now(p.getServer())) / 1200);
    }

    /** Somebody's in the back room there. */
    static boolean occupied(ProxyHouse.Site site) {
        return ROOMS.containsKey(site.origin().asLong());
    }

    /** That place (in the world) is in the room they'd keep somebody in. */
    static boolean inCell(ProxyHouse.Site site, Vec3 at) {
        Cell c = CELLS.get(site.house());
        return c != null && BoundingBox.fromCorners(site.at(c.from.getX(), c.from.getY(), c.from.getZ()), site.at(c.to.getX(), c.to.getY(), c.to.getZ())).isInside(BlockPos.containing(at.add(0, 0.2, 0)));
    }

    private static BlockPos block(ProxyHouse.Site s, BlockPos p) {
        return s.at(p.getX(), p.getY(), p.getZ());
    }

    private static Vec3 point(ProxyHouse.Site s, Vec3 p) {
        return s.at(p.x, p.y, p.z);
    }

    private static double flat(Vec3 a, Vec3 b) {
        return Math.sqrt(Mth.square(a.x - b.x) + Mth.square(a.z - b.z));
    }

    private static void tell(ServerPlayer p, String line) {
        p.sendSystemMessage(Component.literal(line).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
    }

    // ================================================================ knocked out

    /** One of his would have killed them: maybe it only looks that way. */
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !(event.getSource().getEntity() instanceof ProxyEntity e) || !may(p)) return;
        boolean spying = e.named() != null && e.named().home() != null;
        int chance = surely != null ? surely ? 100 : 0 : p.getServer() instanceof net.minecraft.gametest.framework.GameTestServer ? 0 : FacelessConfig.captureChance();
        // (caught at their own window: they've not far to drag them)
        if (chance <= 0 || p.getRandom().nextInt(100) >= (spying ? Math.max(chance, 85) : chance)) return;
        ProxyHouse.Site site = spying && CELLS.containsKey(e.named().home().site.house()) ? e.named().home().site : house(p, e.who());
        if (site == null && maybe(p).isEmpty()) return;
        event.setCanceled(true);
        take(p, e, site);
    }

    private static boolean may(ServerPlayer p) {
        HauntData d = p.getData(ModAttachments.HAUNT);
        return p.level().dimension() == Level.OVERWORLD && !p.isCreative() && !p.isSpectator() && !d.captured.held && !d.forest.active && !d.ending.stopsHaunting()
                && !ProxyEntity.his(p) && (surely != null || now(p.getServer()) >= d.captured.rest);
    }

    /** Somewhere to take them: that one's own house if it's near, or the nearest that's been found, or the nearest there is. */
    @Nullable
    private static ProxyHouse.Site house(ServerPlayer p, @Nullable NamedProxy who) {
        ProxyHouse own = who == null ? null : HomePlans.home(who);
        ProxyHouse.Site best = null;
        double least = FAR;
        for (Homes.Known k : Homes.houses(p.getServer())) {
            if (k.level() != p.level().dimension() || !CELLS.containsKey(k.site().house())) continue;
            double d = flat(p.position(), k.site().middle().getCenter());
            if (d > FAR) continue;
            if (k.site().house() == own) d *= 0.4;
            if (d < least) {
                least = d;
                best = k.site();
            }
        }
        return best;
    }

    /** Where there might be one nobody's come across yet, nearest first: only places, and only going by the trees (which is quick to tell). */
    private static List<ChunkPos> maybe(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        List<ChunkPos> all = new ArrayList<>();
        var set = level.registryAccess().registryOrThrow(Registries.STRUCTURE_SET).get(com.faceless.Faceless.id("proxy_house"));
        if (set == null || !(set.placement() instanceof RandomSpreadStructurePlacement where) || !level.getServer().getWorldData().worldGenOptions().generateStructures()) return all;
        var state = level.getChunkSource().getGeneratorState();
        var biomes = level.getChunkSource().getGenerator().getBiomeSource();
        var woods = set.structures().get(0).structure().value().biomes();
        ChunkPos at = p.chunkPosition();
        for (int x = -LOOK; x <= LOOK; x++) for (int z = -LOOK; z <= LOOK; z++) {
            ChunkPos c = where.getPotentialStructureChunk(state.getLevelSeed(), at.x + x * where.spacing(), at.z + z * where.spacing());
            if (flat(p.position(), new Vec3(c.getMiddleBlockX(), 0, c.getMiddleBlockZ())) < FAR
                    && woods.contains(biomes.getNoiseBiome(QuartPos.fromBlock(c.getMiddleBlockX()), QuartPos.fromBlock(70), QuartPos.fromBlock(c.getMiddleBlockZ()), state.randomState().sampler()))) all.add(c);
        }
        all.sort(Comparator.comparingInt(at::distanceSquared));
        return all;
    }

    /** The nearest of those there really is one at. (The working out's done off to the side: it can take some seconds, and nobody else should have to stop for it.) */
    private static CompletableFuture<Optional<ProxyHouse.Site>> look(ServerLevel level, List<ChunkPos> left) {
        if (left.isEmpty()) return CompletableFuture.completedFuture(Optional.empty());
        ChunkPos c = left.get(0);
        // (asked for from this thread, it'd wait for the answer)
        return CompletableFuture.supplyAsync(() -> level.getChunkSource().getChunkFuture(c.x, c.z, ChunkStatus.STRUCTURE_STARTS, true), Util.backgroundExecutor())
                .thenCompose(f -> f).thenComposeAsync(got -> {
                    ChunkAccess chunk = got.orElse(null);
                    if (chunk != null) for (var start : chunk.getAllStarts().values()) {
                        if (!(start.getStructure() instanceof ProxyHouseStructure)) continue;
                        for (var piece : start.getPieces()) {
                            if (piece instanceof ProxyHouseStructure.Piece h && CELLS.containsKey(h.site.house())) return CompletableFuture.completedFuture(Optional.of(h.site));
                        }
                    }
                    return look(level, left.subList(1, left.size()));
                }, Util.backgroundExecutor());
    }

    /** For whoever runs the place: this one's taken now, to the nearest house. */
    static String takeNow(ServerPlayer p) {
        if (!may(p) && now(p.getServer()) >= of(p).rest) return "They can't be taken just now (creative, one of his, in another world, or held already).";
        if (of(p).held) return "They're already held.";
        ProxyHouse.Site site = house(p, null);
        if (site == null && maybe(p).isEmpty()) return "There's no house with a room for it within " + FAR + " blocks.";
        take(p, null, site);
        return site == null ? "Taken, to the nearest house there turns out to be." : "Taken to the " + site.house().key + ".";
    }

    /** They go down, and everything goes black; and by the time it isn't, they're somewhere else ({@code site}: there, or null for wherever's nearest). */
    static void take(ServerPlayer p, @Nullable ProxyEntity by, @Nullable ProxyHouse.Site site) {
        State c = of(p);
        c.held = true;
        c.arrived = false;
        c.site = NOWHERE;
        c.looking = site == null ? look(p.serverLevel(), maybe(p)) : null;
        c.tries = 0;
        c.bolt = 0f;
        c.warned = c.helped = c.spoken = false;
        p.setHealth(1f);
        p.clearFire();
        p.fallDistance = 0f;
        p.stopRiding();
        p.closeContainer();
        carry(p, c);
        if (site != null) to(p, c, site);
        for (ProxyEntity e : p.serverLevel().getEntitiesOfClass(ProxyEntity.class, p.getBoundingBox().inflate(48), e -> e.getTarget() == p)) e.setTarget(null);
        if (by != null) {
            ProxyEntity.forgive(p);
            Events.note(p, "named", (by.who() == null ? "one of your proxies" : by.who().name) + " knocked them out and took them to a house in the woods, and they're locked in there, waiting for you");
            if (by.named() != null) {
                NamedTalk.lived(p, by.who(), "you knocked them out and carried them off to be locked up");
                if (by.named().home() != null) Homes.standDown(by);
                else Correspondence.later(p, 30, q -> {
                    if (by.isAlive() && !by.isRemoved() && by.named() != null && !by.named().tame()) by.named().slipAway(); // (off with them)
                });
            }
        }
    }

    /** That's where they're being taken. */
    private static void to(ServerPlayer p, State c, ProxyHouse.Site site) {
        c.site = site.origin().asLong();
        Homes.add(p.serverLevel(), site);
        // whoever else is about: which way, and about how far
        Vec3 way = site.middle().getCenter().subtract(p.position());
        int far = Math.max(50, (int) Math.round(way.horizontalDistance() / 50) * 50);
        for (ServerPlayer o : p.getServer().getPlayerList().getPlayers()) {
            if (o == p || o.level() != p.level() || ProxyEntity.his(o)) continue;
            tell(o, p.getGameProfile().getName() + " has been taken. There are drag marks going " + compass(way) + ", and a house that way, " + far + " blocks or so.");
        }
    }

    private static String compass(Vec3 way) {
        String[] all = {"south", "south-west", "west", "north-west", "north", "north-east", "east", "south-east"};
        return all[Math.floorMod(Math.round((float) (Mth.atan2(-way.x, way.z) * Mth.RAD_TO_DEG) / 45f), 8)];
    }

    private static void carry(ServerPlayer p, State c) {
        c.taking = true;
        c.takingAt = now(p.getServer());
        Net.send(p, new BlackoutPayload(110));
        p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 9, false, false, false));
        p.level().playSound(null, p.blockPosition(), SoundEvents.PLAYER_BIG_FALL, SoundSource.PLAYERS, 0.8f, 0.7f);
    }

    /** On the way: as soon as the house is there to be put in, they're in it. */
    private static void carrying(ServerPlayer p, State c, long now) {
        long since = now - c.takingAt;
        if (c.looking != null) {
            if (since > 60 && since % 60 < 5) Net.send(p, new BlackoutPayload(110));
            if (!c.looking.isDone() && since < 20 * 20) return;
            Optional<ProxyHouse.Site> found = c.looking.isDone() && !c.looking.isCompletedExceptionally() ? c.looking.join() : Optional.empty();
            c.looking = null;
            found.ifPresent(s -> to(p, c, s));
            c.takingAt = Math.max(c.takingAt, now - 30);
            since = now - c.takingAt;
        }
        Homes.Known k = Homes.site(p.getServer(), c.site);
        ServerLevel level = k == null ? null : p.getServer().getLevel(k.level());
        if (level == null) {
            leftForDead(p, c, now);
            return;
        }
        if (since > 60 && since % 60 < 5) Net.send(p, new BlackoutPayload(110)); // (it's a long way)
        BoundingBox b = k.site().box(2);
        boolean ready = true;
        for (int x = b.minX() >> 4; x <= b.maxX() >> 4; x++) for (int z = b.minZ() >> 4; z <= b.maxZ() >> 4; z++) {
            ChunkPos at = new ChunkPos(x, z);
            level.getChunkSource().addRegionTicket(TAKEN, at, 2, at);
            ready &= level.getChunkSource().getChunkNow(x, z) != null;
        }
        if (since < 30 || !ready && since < 20 * 25) return;
        if (!ready || door(level, k.site()) == null) {
            leftForDead(p, c, now);
            return;
        }
        arrive(p, c, level, k.site(), now);
    }

    /** There's nowhere to put them after all (it's been pulled down): they come to where they fell. */
    private static void leftForDead(ServerPlayer p, State c, long now) {
        c.held = c.taking = false;
        c.rest = now + REST;
        p.setHealth(Math.min(p.getMaxHealth(), 6f));
        tell(p, "You come to on the ground. They must have thought you were dead.");
    }

    /** The lower half of the door, if there's still a door there. */
    @Nullable
    private static BlockPos door(ServerLevel level, ProxyHouse.Site site) {
        BlockPos at = block(site, CELLS.get(site.house()).door);
        BlockState s = level.getBlockState(at);
        return s.getBlock() instanceof DoorBlock && s.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER ? at : null;
    }

    private static void swing(ServerLevel level, ProxyHouse.Site site, boolean open) {
        BlockPos at = door(level, site);
        if (at == null) return;
        BlockState s = level.getBlockState(at);
        if (s.getValue(DoorBlock.OPEN) != open) ((DoorBlock) s.getBlock()).setOpen(null, level, s, at, open);
    }

    private static void sound(ServerLevel level, ProxyHouse.Site site, SoundEvent what, float loud, float pitch) {
        level.playSound(null, block(site, CELLS.get(site.house()).door), what, SoundSource.BLOCKS, loud, pitch);
    }

    private static void arrive(ServerPlayer p, State c, ServerLevel level, ProxyHouse.Site site, long now) {
        boolean first = !c.arrived;
        Room r = ROOMS.computeIfAbsent(c.site, k -> new Room(site));
        c.taking = c.loose = false;
        c.arrived = true;
        c.bolt = 0f;
        strip(p, c);
        if (first) {
            c.since = now;
            c.due = now + KEPT_FOR;
            r.nextFood = now + 20 * 110;
        }
        r.nextLook = Math.max(r.nextLook, now + 20 * 8);
        r.at = null;
        r.open = false;
        r.bolted = true;
        // (nobody's asleep in there, or sat on the end of the bed)
        for (ProxyEntity e : Homes.at(site)) {
            Homes.standDown(e);
            if (!inCell(site, e.position())) continue;
            Vec3 out = point(site, r.cell.outside);
            e.moveTo(out.x, out.y, out.z, e.getYRot(), 0f);
        }
        swing(level, site, false);
        Vec3 wake = point(site, r.cell.wake), d = block(site, r.cell.door).getCenter().subtract(wake);
        p.teleportTo(level, wake.x, wake.y, wake.z, (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90f, 12f);
        p.setDeltaMovement(Vec3.ZERO);
        p.fallDistance = 0f;
        if (first) {
            p.removeAllEffects();
            p.setHealth(Math.min(p.getMaxHealth(), 9f));
            p.getFoodData().setFoodLevel(Math.max(8, p.getFoodData().getFoodLevel()));
            p.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 140, 0, false, false, false));
        }
        sound(level, site, SoundEvents.IRON_TRAPDOOR_CLOSE, 0.7f, 0.7f);
        bolted(p, c, r);
        if (!first) return;
        Correspondence.later(p, 60, q -> {
            tell(q, "You wake up on a floor. Your pockets are empty, and the door's been bolted from the other side.");
            tell(q, "The bolt's loose in its bracket: keep using the door and it might come (quieter if you're crouched). Or talk to whoever's out there.");
        });
    }


    /** Whether, on their screen, the door will open. */
    private static void bolted(ServerPlayer p, State c, @Nullable Room r) {
        boolean on = r != null && c.held && !c.loose && r.bolted;
        if (c.told != null && c.told == on) return;
        c.told = on;
        Net.send(p, new BoltPayload(r == null ? BlockPos.ZERO : block(r.site, r.cell.door), on));
    }

    // ================================================================ their things

    private static void strip(ServerPlayer p, State c) {
        ListTag now = p.getInventory().save(new ListTag());
        p.getInventory().clearContent();
        c.things.addAll(now);
        c.thingsAt = c.site;
    }

    /** All of it, back where it was (or wherever there's room). */
    static void giveBack(ServerPlayer p) {
        State c = of(p);
        var inv = p.getInventory();
        for (Tag t : c.things) {
            CompoundTag tag = (CompoundTag) t;
            ItemStack s = ItemStack.parseOptional(p.registryAccess(), tag);
            if (s.isEmpty()) continue;
            int slot = tag.getByte("Slot") & 255;
            var list = slot < inv.items.size() ? inv.items : slot >= 100 && slot < 100 + inv.armor.size() ? inv.armor : slot >= 150 && slot < 150 + inv.offhand.size() ? inv.offhand : null;
            int in = slot >= 150 ? slot - 150 : slot >= 100 ? slot - 100 : slot;
            if (list != null && list.get(in).isEmpty()) list.set(in, s);
            else if (!inv.add(s)) p.drop(s, false);
        }
        c.things = new ListTag();
        p.inventoryMenu.broadcastChanges();
    }

    // ================================================================ while they're in there

    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % 5 != 0) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) step(p);
        rooms(server);
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        ROOMS.clear();
        Caring.clear();
    }

    static void rooms(MinecraftServer server) {
        if (ROOMS.isEmpty()) return;
        long now = now(server);
        for (Room r : List.copyOf(ROOMS.values())) {
            List<ServerPlayer> in = new ArrayList<>();
            boolean any = false;
            for (ServerLevel l : server.getAllLevels()) for (ServerPlayer p : l.players()) {
                State c = of(p);
                if (!c.held || c.site != r.site.origin().asLong()) continue;
                any = true;
                if (!c.taking && !c.loose) in.add(p);
            }
            Homes.Known k = Homes.site(server, r.site.origin().asLong());
            ServerLevel level = k == null ? null : server.getLevel(k.level());
            if (!any || level == null) ROOMS.remove(r.site.origin().asLong());
            else if (level.isLoaded(r.site.middle())) room(level, r, in, now);
        }
    }

    /** A quarter of a second, for one player: held, or with things still to fetch. */
    static void step(ServerPlayer p) {
        State c = of(p);
        long now = now(p.getServer());
        if (!c.held) {
            if (c.told == null || c.told) bolted(p, c, null);
            if (!c.things.isEmpty() && p.isAlive() && p.tickCount % 20 < 5) fetch(p, c);
            return;
        }
        if (!p.isAlive()) return;
        if (!c.taking && !c.arrived) carry(p, c); // (they left in the middle of it)
        if (c.taking) {
            carrying(p, c, now);
            return;
        }
        Homes.Known k = Homes.site(p.getServer(), c.site);
        if (k == null || p.level().dimension() != k.level()) {
            out(p, c, null, now);
            return;
        }
        ProxyHouse.Site site = k.site();
        Room r = ROOMS.computeIfAbsent(c.site, x -> new Room(site));
        boolean in = inCell(site, p.position());
        c.loose = !in;
        bolted(p, c, r);
        double far = flat(p.position(), site.middle().getCenter());
        if (far > 54 && (far > 90 || Homes.at(site).stream().noneMatch(e -> e.getTarget() == p))) {
            out(p, c, site, now);
            return;
        }
        if (now >= c.due) {
            collected(p, c, now);
            return;
        }
        if (!c.warned && now >= c.due - 20 * 180) {
            c.warned = true;
            p.playNotifySound(ModSounds.HUM.get(), SoundSource.HOSTILE, 0.7f, 0.7f);
            ProxyEntity e = nearest(p, site);
            if (e != null) Scenes.say(e, HomePlans.say("keep_soon", e.who(), e.getRandom()), p);
            else tell(p, "Something's humming, out in the trees. It's getting nearer.");
        }
        if (!in) return;
        // (nothing to use on the walls but their hands: it can be done, and it takes a good while, and it's loud)
        if (p.tickCount % 20 < 5) p.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, 45, 0, false, false, false));
        ServerLevel level = p.serverLevel();
        // the first thing anybody says to them
        if (!c.spoken && now - c.since > 20 * 9 && now - c.since < 20 * 90) {
            ProxyEntity e = nearest(p, site);
            if (e != null && !e.isSleeping()) {
                c.spoken = true;
                NamedTalk.open(p, e);
                Scenes.say(e, Bonds.holds(p, e.who()) ? HomePlans.say("friend", e.who(), e.getRandom()) : HomePlans.say("keep_wake", e.who(), e.getRandom()), p);
            }
        }
        // one of them's fond of them, and only waiting for a quiet moment; or one who doesn't live here has heard
        if (r.at != null || !r.bolted) return;
        if (now - c.since > 20 * 45) for (ProxyEntity e : Homes.at(site)) if (Bonds.holds(p, e.who()) && send(level, r, e, "free", now)) return;
        if (!c.helped && now - c.since > 20 * 150) {
            c.helped = true;
            comeFor(p, level, r);
        }
    }

    /** With nothing holding them, and things of theirs left in that house: they're there, by the chest; or, if there's no house any more, they turn up. */
    private static void fetch(ServerPlayer p, State c) {
        Homes.Known k = Homes.site(p.getServer(), c.thingsAt);
        if (k != null) {
            if (p.level().dimension() != k.level()) return;
            BlockPos at = block(k.site(), CELLS.get(k.site().house()).things);
            if (p.distanceToSqr(at.getCenter()) > 2.5 * 2.5 || p.level().getBlockEntity(at) instanceof Container) return;
        }
        giveBack(p);
        tell(p, k == null ? "Somebody's left your things where you'd find them." : "Your things are on the floor here, where the chest was.");
    }

    @Nullable
    private static ProxyEntity nearest(ServerPlayer p, ProxyHouse.Site site) {
        return Homes.at(site).stream().filter(e -> !e.isSleeping() && e.distanceToSqr(p) < 26 * 26).min(Comparator.comparingDouble(e -> e.distanceToSqr(p))).orElse(null);
    }

    /** That one goes to the door: to bring them something, to see what that noise was, or to let them out. */
    private static boolean send(ServerLevel level, Room r, ProxyEntity e, String why, long now) {
        AtHome a = e.named() == null ? null : e.named().home();
        if (r.at != null || a == null || a.chasing != null || a.mode == AtHome.Mode.OUT || e.getTarget() != null) return false;
        if (e.isSleeping()) a.rise(e);
        e.setDoing(ProxyEntity.NOTHING);
        Homes.interrupt(e);
        a.go(AtHome.Mode.LOOK, point(r.site, r.cell.outside), block(r.site, r.cell.door).getCenter(), ProxyEntity.NOTHING, "seeing to whoever's locked in the back room", now + 20 * 30);
        r.at = e;
        r.why = why;
        r.open = false;
        r.limit = now + 20 * 25;
        return true;
    }

    private static void room(ServerLevel level, Room r, List<ServerPlayer> in, long now) {
        ProxyEntity e = r.at;
        if (e == null) {
            if (in.isEmpty() || !r.bolted || now < r.nextFood) return;
            r.nextFood = now + 20 * 220;
            for (ProxyEntity x : Homes.at(r.site)) if (Homes.idle(x) && send(level, r, x, "food", now)) return;
            return;
        }
        AtHome a = e.named() == null ? null : e.named().home();
        boolean gone = e.isRemoved() || !e.isAlive() || a == null || a.chasing != null || a.mode != AtHome.Mode.LOOK;
        if (r.open) {
            if (!gone && now < r.until) return;
            if (!r.bolted) return; // (left open, for them)
            swing(level, r.site, false);
            sound(level, r.site, SoundEvents.IRON_TRAPDOOR_CLOSE, 0.6f, 0.7f);
            r.open = false;
            r.at = null;
            r.nextLook = now + 20 * 12;
            if (a != null && a.mode == AtHome.Mode.LOOK) a.until = 0;
            return;
        }
        if (r.why.equals("free") && (gone || now > r.limit) && e.isAlive() && !e.isRemoved()) {
            free(level, r, e, in); // (never mind how they got there)
            return;
        }
        if (gone || now > r.limit) {
            r.at = null;
            return;
        }
        if (!a.there && flat(e.position(), a.to) > 1.1) return;
        if (r.why.equals("free")) {
            free(level, r, e, in);
            return;
        }
        r.open = true;
        r.until = now + 55;
        a.until = Math.max(a.until, now + 70);
        a.since = 0;
        sound(level, r.site, SoundEvents.IRON_TRAPDOOR_OPEN, 0.6f, 0.7f);
        swing(level, r.site, true);
        ServerPlayer p = in.isEmpty() ? null : in.get(0);
        if (r.why.equals("food")) {
            Vec3 to = point(r.site, r.cell.wake).subtract(e.position()).normalize().scale(0.22);
            ItemEntity bread = new ItemEntity(level, e.getX(), e.getY() + 1.1, e.getZ(), new ItemStack(Items.BREAD, 2), to.x, 0.16, to.z);
            bread.setPickUpDelay(20);
            level.addFreshEntity(bread);
            e.gesture(ProxyEntity.OFFER);
            Scenes.say(e, HomePlans.say("keep_food", e.who(), e.getRandom()), p);
        } else {
            boolean at = false;
            for (ServerPlayer q : in) {
                State c = of(q);
                at |= q.getServer().getTickCount() - c.workedAt < 60 && c.bolt > 0;
            }
            Scenes.say(e, HomePlans.say(at ? "keep_door" : "keep_quiet", e.who(), e.getRandom()), p);
            if (at) for (ServerPlayer q : in) {
                of(q).bolt = 0f; // (and it's knocked back in, tight)
                NamedTalk.lately(q, e.who(), "you caught them working at the bolt on the door");
            }
        }
        if (p != null) NamedTalk.open(p, e);
    }

    // ================================================================ out of it

    /** They've been heard, from inside the room: somebody comes to look. */
    static void heard(ServerPlayer p, ProxyEntity e, ProxyHouse.Site site) {
        Room r = ROOMS.get(site.origin().asLong());
        long now = now(p.getServer());
        if (r == null || r.at != null || !r.bolted || now < r.nextLook || Bonds.holds(p, e.who())) return;
        if (send(p.serverLevel(), r, e, "look", now)) {
            r.nextLook = now + 20 * 20;
            Scenes.say(e, HomePlans.say("hear", e.who(), e.getRandom()), p);
        }
    }

    /** Somebody's hand on the door. */
    public static void onUse(PlayerInteractEvent.RightClickBlock event) {
        BlockState s = event.getLevel().getBlockState(event.getPos());
        if (s.getBlock() instanceof DoorBlock) {
            BlockPos at = s.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER ? event.getPos() : event.getPos().below();
            if (event.getLevel().isClientSide) {
                if (com.faceless.client.ClientHooks.bolted(at)) stop(event);
            } else if (event.getEntity() instanceof ServerPlayer p && use(p, at, event.getHand())) stop(event);
        } else if (s.getBlock() instanceof net.minecraft.world.level.block.BedBlock) {
            if (event.getEntity() instanceof ServerPlayer p && held(p)) {
                stop(event); // (it isn't theirs to wake up in for good)
                p.displayClientMessage(Component.literal("You couldn't sleep in here.").withStyle(ChatFormatting.GRAY), true);
            }
        } else if (event.getEntity() instanceof ServerPlayer p && !of(p).things.isEmpty()) {
            Homes.Known k = Homes.site(p.getServer(), of(p).thingsAt);
            if (k == null || k.level() != p.level().dimension() || !event.getPos().equals(block(k.site(), CELLS.get(k.site().house()).things))) return;
            giveBack(p);
            tell(p, "Your things are in here, under a coat. All of them.");
        }
    }

    private static void stop(PlayerInteractEvent.RightClickBlock event) {
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    /** True: that's all that happens (the door doesn't do what doors do). */
    static boolean use(ServerPlayer p, BlockPos door, InteractionHand hand) {
        for (Room r : ROOMS.values()) {
            if (!door.equals(block(r.site, r.cell.door)) || p.isSpectator()) continue;
            ServerLevel level = p.serverLevel();
            boolean iron = !((DoorBlock) level.getBlockState(door).getBlock()).type().canOpenByHand();
            if (hand != InteractionHand.MAIN_HAND) return r.bolted || iron;
            State c = of(p);
            if (r.bolted && c.held && !c.loose && c.site == r.site.origin().asLong()) {
                if (!r.open) work(p, c, r);
                return true;
            }
            if (r.bolted) {
                // from the outside, it's only a bolt
                r.bolted = false;
                r.at = null;
                sound(level, r.site, SoundEvents.IRON_TRAPDOOR_OPEN, 0.9f, 0.6f);
                for (ServerPlayer q : level.players()) {
                    State d = of(q);
                    if (q == p || !d.held || d.site != r.site.origin().asLong()) continue;
                    bolted(q, d, r);
                    tell(q, p.getGameProfile().getName() + " has drawn the bolt.");
                }
                if (r.open) return true; // (it's stood open already)
            }
            if (!iron) return false;
            swing(level, r.site, !level.getBlockState(door).getValue(DoorBlock.OPEN));
            Homes.noise(p, door.getCenter(), 34f, 11);
            return true;
        }
        return false;
    }

    private static void work(ServerPlayer p, State c, Room r) {
        int t = p.getServer().getTickCount();
        if (t - c.workedAt < 3) return;
        c.workedAt = t;
        int before = (int) c.bolt;
        c.bolt += p.isCrouching() ? 0.5f : 1f;
        ServerLevel level = p.serverLevel();
        if (t - c.workedLast >= 20 || t < c.workedLast) {
            c.workedLast = t;
            boolean low = p.isCrouching();
            sound(level, r.site, SoundEvents.CHAIN_STEP, low ? 0.25f : 0.6f, 0.7f + p.getRandom().nextFloat() * 0.2f);
            Homes.noise(p, block(r.site, r.cell.door).getCenter(), low ? 9f : 17f, low ? 7 : 10);
        }
        if (c.bolt < GOES) {
            if ((int) c.bolt == before) return;
            int bars = (int) (c.bolt / GOES * 20);
            p.displayClientMessage(Component.literal("The bolt's shifting ").withStyle(ChatFormatting.GRAY).append(Component.literal("|".repeat(bars)).withStyle(ChatFormatting.WHITE))
                    .append(Component.literal("|".repeat(20 - bars)).withStyle(ChatFormatting.DARK_GRAY)), true);
            return;
        }
        c.bolt = 0f;
        r.bolted = false;
        sound(level, r.site, SoundEvents.IRON_TRAPDOOR_OPEN, 0.35f, 0.6f);
        p.displayClientMessage(Component.literal("The bolt's back. The door will open now.").withStyle(ChatFormatting.WHITE), true);
        bolted(p, c, r);
    }

    /** They've said something to one of the ones keeping them, and it got through ({@code moved}: how far). */
    static void said(ServerPlayer p, ProxyEntity e, int moved) {
        if (!Bonds.through(p, e, moved)) return;
        Room r = ROOMS.get(of(p).site);
        if (r == null || !r.bolted) return;
        Bonds.lets(p, e);
        if (r.at != null) {
            if (r.open) swing(p.serverLevel(), r.site, false);
            if (r.at != e && r.at.named() != null && r.at.named().home() != null) r.at.named().home().until = 0;
            r.at = null;
            r.open = false;
        }
        if (!send(p.serverLevel(), r, e, "free", now(p.getServer()))) free(p.serverLevel(), r, e, List.of(p));
    }

    /** The door's open, and here are their things: whoever it is will say they never saw a thing. */
    private static void free(ServerLevel level, Room r, ProxyEntity e, List<ServerPlayer> in) {
        r.bolted = false;
        r.open = true;
        r.at = null;
        sound(level, r.site, SoundEvents.IRON_TRAPDOOR_OPEN, 0.5f, 0.6f);
        swing(level, r.site, true);
        AtHome a = e.named() == null ? null : e.named().home();
        if (a != null && a.mode == AtHome.Mode.LOOK) a.until = 0;
        e.gesture(ProxyEntity.OFFER);
        Scenes.say(e, a != null ? HomePlans.say("keep_free", e.who(), e.getRandom())
                : Personas.of(e.who()).mode() == Personas.Mode.SPEAKS ? "it's me. come on, quick, before they hear us." : "*holds the door open and beckons.", in.isEmpty() ? null : in.get(0));
        for (ServerPlayer p : in) {
            State c = of(p);
            bolted(p, c, r);
            if (c.thingsAt == c.site && !c.things.isEmpty()) {
                giveBack(p);
                tell(p, e.who().name + " has given you your things back.");
            }
            NamedTalk.lived(p, e.who(), "you let them out of the room they were locked in, behind his back");
            Events.note(p, "named", e.who().name + " unlocked the door and let them get away from the house where they were being kept for you");
        }
    }

    /** One of the named ones who's fond of them and doesn't live here has come to get them out. */
    private static void comeFor(ServerPlayer p, ServerLevel level, Room r) {
        NamedProxy who = Bonds.rescuer(p);
        if (who == null) return;
        Vec3 at = point(r.site, r.cell.outside);
        ProxyEntity e = NamedProxies.spawn(level, who, BlockPos.containing(at), null, null);
        if (e == null || e.named() == null) return;
        e.moveTo(at.x, at.y, at.z, e.getYRot(), 0f);
        e.named().visit(p, 20 * 180, Named.Why.HELP);
        free(level, r, e, List.of(p));
    }

    /** One of them has caught them out of the room: back in it. True: that was all that happened to them. */
    public static void onHurt(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !held(p) || event.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        State c = of(p);
        if (c.taking) event.setCanceled(true);
        else if (event.getSource().getEntity() instanceof ProxyEntity e) {
            event.setCanceled(true);
            if (c.loose) dragBack(p, c, e);
        }
    }

    private static void dragBack(ServerPlayer p, State c, ProxyEntity by) {
        long now = now(p.getServer());
        c.tries++;
        c.due = Math.max(now + 20 * 100, c.due - SOONER);
        carry(p, c);
        by.setTarget(null);
        for (ProxyEntity e : p.serverLevel().getEntitiesOfClass(ProxyEntity.class, p.getBoundingBox().inflate(48), e -> e.getTarget() == p)) e.setTarget(null);
        if (by.who() == null) return;
        NamedTalk.lately(p, by.who(), "they got out of the room, and you caught them and put them back");
        Correspondence.later(p, 90, q -> {
            if (!held(q) || !by.isAlive() || by.isRemoved()) return;
            NamedTalk.open(q, by);
            Scenes.say(by, HomePlans.say("keep_back", by.who(), by.getRandom()), q);
        });
    }

    /** Away, and nobody's after them any more. */
    private static void out(ServerPlayer p, State c, @Nullable ProxyHouse.Site site, long now) {
        c.held = c.loose = false;
        c.rest = now + REST;
        bolted(p, c, null);
        if (site == null) return;
        for (ProxyEntity e : Homes.at(site)) if (!Bonds.holds(p, e.who())) NamedTalk.lived(p, e.who(), "they were locked up in your house, and they got away");
        Events.note(p, "named", "they got out of the house where your people had locked them up");
        BlockPos home = p.getRespawnPosition() != null && p.getRespawnDimension() == p.level().dimension() ? p.getRespawnPosition() : p.serverLevel().getSharedSpawnPos();
        Vec3 way = home.getCenter().subtract(p.position());
        tell(p, "Nobody's following. " + (way.horizontalDistance() < 40 ? "You're nearly home." : "Home's " + compass(way) + " of here, " + Math.max(50, Math.round(way.horizontalDistance() / 50) * 50) + " blocks or so."));
        if (!c.things.isEmpty()) tell(p, "Your things are still in that house, in a " + (site.house() == ProxyHouse.TENT ? "barrel by the way in" : "chest") + ".");
    }

    /** Nobody came, and they didn't get out: he's here for them. */
    private static void collected(ServerPlayer p, State c, long now) {
        HauntData d = p.getData(ModAttachments.HAUNT);
        c.held = c.loose = false;
        c.rest = now + REST;
        bolted(p, c, null);
        Net.send(p, new BlackoutPayload(90));
        p.playNotifySound(ModSounds.TELEPORT.get(), SoundSource.HOSTILE, 0.9f, 0.6f);
        Correspondence.later(p, 25, q -> {
            if (!q.isAlive() || d.forest.active) return;
            tell(q, "The door opens, and it isn't any of them.");
            if (!DeadForest.enter(q, q.getData(ModAttachments.HAUNT))) tell(q, "Then it's quiet again, and the door's been left open.");
        });
    }

    /** Dead, in the end, of something or other: they aren't held any more. */
    public static void onDied(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !held(p)) return;
        State c = of(p);
        c.held = c.taking = c.loose = false;
        c.rest = now(p.getServer()) + REST;
    }

    /** Back at home, without their things: where those are. */
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || event.isEndConquered() || held(p) || of(p).things.isEmpty()) return;
        Homes.Known k = Homes.site(p.getServer(), of(p).thingsAt);
        if (k == null || k.level() != p.level().dimension()) return;
        Vec3 way = k.site().middle().getCenter().subtract(p.position());
        tell(p, "What they took off you is still in that house: " + compass(way) + " of here, " + Math.max(50, Math.round(way.horizontalDistance() / 50) * 50) + " blocks or so.");
    }

    /** For whoever runs the place: let go, there and then, with everything they had. */
    static String letGo(ServerPlayer p) {
        State c = of(p);
        boolean was = c.held;
        c.held = c.taking = c.loose = false;
        c.rest = 0;
        bolted(p, c, null);
        giveBack(p);
        return was ? "They're free, with everything that was taken off them." : "They weren't being held. (Anything of theirs that was still at a house, they have back.)";
    }

    // (for the tests)

    static Room roomFor(ProxyHouse.Site site) {
        return ROOMS.get(site.origin().asLong());
    }

    static boolean isBolted(ProxyHouse.Site site) {
        Room r = roomFor(site);
        return r != null && r.bolted;
    }

    /** Somebody would come now, if they heard something. */
    static void listenOut(ProxyHouse.Site site) {
        roomFor(site).nextLook = 0;
    }

    static void forgetRooms() {
        ROOMS.clear();
    }

    static Cell cell(ProxyHouse h) {
        return CELLS.get(h);
    }
}
