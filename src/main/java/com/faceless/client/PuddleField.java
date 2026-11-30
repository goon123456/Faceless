package com.faceless.client;

import com.faceless.block.PuddleBlock;
import com.faceless.world.Ground;
import it.unimi.dsi.fastutil.bytes.ByteArrayList;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.List;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Where the standing water is, on this side of the game: every puddle block in the chunks round the camera (read
 * straight out of the world, a few chunks a tick, so it can't drift from what's really there), the water under
 * plants (the server's word: see world/Puddles), and the thin film of wet on the ground near you, which is in the
 * world nowhere: it's worked out here from how wet the server says the ground is and the lie of the land
 * (world/Ground: the same sums on every side, so everyone sees the same film). Also when each bit of water came and
 * went, so it can be drawn creeping in and drawing back instead of popping, and how full each is.
 */
public final class PuddleField {
    private PuddleField() {}

    /** Chunks out from the camera that are watched (4: a little over 64 blocks). */
    private static final int REACH = 4;
    private static final int SIDE = REACH * 2 + 1;
    /** Chunks looked through each tick: all 81 of them every 17 ticks. */
    private static final int PER_TICK = 5;
    /** Ticks water takes to creep in or draw back (the shader's 50, and a little). */
    static final int TURN = 55;
    static final int OLD = -100000, NEVER = Integer.MAX_VALUE;

    private static final Predicate<BlockState> IS_PUDDLE = s -> s.getBlock() instanceof PuddleBlock;
    private static final Long2ObjectOpenHashMap<long[]> BY_CHUNK = new Long2ObjectOpenHashMap<>();
    private static final LongOpenHashSet WATCHED = new LongOpenHashSet(); // chunks looked through at least once
    private static final LongOpenHashSet WET = new LongOpenHashSet();
    /** Every puddle block there is (the same as BY_CHUNK holds, in one set). */
    private static final LongOpenHashSet BLOCKS = new LongOpenHashSet();
    /** How full water was when it went (it draws back from there). */
    private static final Long2ByteOpenHashMap WAS_FULL = new Long2ByteOpenHashMap();
    private static final LongOpenHashSet ALL = new LongOpenHashSet();
    private static final Long2IntOpenHashMap BORN = new Long2IntOpenHashMap();
    private static final Long2IntOpenHashMap GONE = new Long2IntOpenHashMap();
    private static final LongArrayList FOUND = new LongArrayList();
    private static final ByteArrayList FOUND_DEPTH = new ByteArrayList();
    private static final Long2ObjectOpenHashMap<byte[]> DEPTH_BY_CHUNK = new Long2ObjectOpenHashMap<>();
    /** How full each bit of water is, in hundredths (a puddle 62, a pool 100, the film 10 to 60). */
    private static final Long2ByteOpenHashMap FULL = new Long2ByteOpenHashMap();
    private static final Long2ByteOpenHashMap WET_DEPTH = new Long2ByteOpenHashMap();

    // the film of wet: for each column near the camera, what the ground there needs (NaN: never), and where its film is lying now
    /** How far out from the camera the film is worked out (it fades from sight before that), and how many columns are looked at a tick. */
    static final int FILM_REACH = 28;
    private static final int FILM_SIDE = FILM_REACH * 2 + 1, FILM_PER_TICK = 96;
    private static final Long2FloatOpenHashMap NEEDS = new Long2FloatOpenHashMap();
    private static final Long2LongOpenHashMap FILM_AT = new Long2LongOpenHashMap();
    private static final Long2ByteOpenHashMap FILM = new Long2ByteOpenHashMap();
    private static final BlockPos.MutableBlockPos AT = new BlockPos.MutableBlockPos();
    private static final long NOWHERE = Long.MIN_VALUE;
    private static float wetness;
    private static int filmCursor;
    private static final LongOpenHashSet BEFORE = new LongOpenHashSet();
    @Nullable private static ClientLevel world;
    private static int cursor, ticks, version, centreX = Integer.MIN_VALUE, centreZ, settled;
    private static boolean stale = true;

    static {
        BORN.defaultReturnValue(OLD);
        GONE.defaultReturnValue(NEVER);
        NEEDS.defaultReturnValue(Float.NEGATIVE_INFINITY); // (not looked at yet)
        FILM_AT.defaultReturnValue(NOWHERE);
    }

    /** Goes up whenever the water has changed. */
    static int version() {
        return version;
    }

    static int ticks() {
        return ticks;
    }

    /** All the water there is now (not what's drawing back). */
    static LongOpenHashSet cells() {
        if (stale) {
            stale = false;
            ALL.clear();
            FULL.clear();
            for (Long2ObjectOpenHashMap.Entry<long[]> e : BY_CHUNK.long2ObjectEntrySet()) {
                long[] some = e.getValue();
                byte[] depths = DEPTH_BY_CHUNK.get(e.getLongKey());
                for (int i = 0; i < some.length; i++) {
                    ALL.add(some[i]);
                    FULL.put(some[i], (byte) (depths != null && depths[i] >= 2 ? 100 : 62));
                }
            }
            for (LongIterator it = WET.iterator(); it.hasNext();) {
                long pos = it.nextLong();
                ALL.add(pos);
                FULL.put(pos, (byte) (WET_DEPTH.get(pos) >= 2 ? 100 : 62));
            }
            // (the film last: where there's real water it isn't wanted)
            for (ObjectIterator<it.unimi.dsi.fastutil.longs.Long2ByteMap.Entry> it = FILM.long2ByteEntrySet().fastIterator(); it.hasNext();) {
                it.unimi.dsi.fastutil.longs.Long2ByteMap.Entry e = it.next();
                if (ALL.add(e.getLongKey())) FULL.put(e.getLongKey(), e.getByteValue());
            }
        }
        return ALL;
    }

    /** How full the water here is: 0..1 (the film of wet is the low end; water that has just gone is as full as it was). */
    static float fullness(long pos) {
        cells();
        byte full = FULL.get(pos);
        if (full == 0) full = WAS_FULL.get(pos);
        return full == 0 ? 0.62f : full / 100f;
    }

    /** Is this the film of wet (drawn only near you) and not a puddle? */
    static boolean film(long pos) {
        return FILM.containsKey(pos) && !WET.contains(pos) && !BLOCKS.contains(pos);
    }

    /** The server's word on how wet the ground of this dimension is. */
    public static void wetness(float now) {
        wetness = now;
    }

    /** Water that has just gone, and the tick it went: still drawn, drawing back. */
    static Long2IntOpenHashMap going() {
        return GONE;
    }

    static int born(long pos) {
        return BORN.get(pos);
    }

    static int gone(long pos) {
        return GONE.get(pos);
    }

    /** The server's list of water lying under plants near you. */
    public static void wet(List<BlockPos> spots, byte[] depths) {
        BEFORE.clear();
        BEFORE.addAll(WET);
        WET.clear();
        WET_DEPTH.clear();
        for (int i = 0; i < spots.size(); i++) {
            long pos = spots.get(i).asLong();
            WET.add(pos);
            WET_DEPTH.put(pos, i < depths.length ? depths[i] : (byte) 1);
        }
        boolean quietly = settled < 100; // (just arrived: it was all there already)
        // (water is one thing however it's known of: it has only come if there was none of any kind there, and only gone if none is left)
        for (LongIterator it = WET.iterator(); it.hasNext();) {
            long pos = it.nextLong();
            if (!BEFORE.remove(pos) && !quietly && !BLOCKS.contains(pos) && !FILM.containsKey(pos)) came(pos);
        }
        for (LongIterator it = BEFORE.iterator(); it.hasNext();) {
            long pos = it.nextLong();
            if (!BLOCKS.contains(pos) && !FILM.containsKey(pos)) went(pos);
        }
        changed();
    }

    private static void came(long pos) {
        GONE.remove(pos);
        WAS_FULL.remove(pos);
        BORN.put(pos, ticks);
    }

    private static void went(long pos) {
        BORN.remove(pos);
        GONE.put(pos, ticks);
        byte full = FULL.get(pos);
        if (full != 0) WAS_FULL.put(pos, full);
    }

    private static void changed() {
        stale = true;
        version++;
    }

    private static void clear() {
        BY_CHUNK.clear();
        WATCHED.clear();
        WET.clear();
        ALL.clear();
        BORN.clear();
        GONE.clear();
        DEPTH_BY_CHUNK.clear();
        BLOCKS.clear();
        WAS_FULL.clear();
        WET_DEPTH.clear();
        FULL.clear();
        NEEDS.clear();
        FILM_AT.clear();
        FILM.clear();
        wetness = 0f;
        cursor = settled = filmCursor = 0;
        centreX = Integer.MIN_VALUE;
        changed();
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level != world) {
            world = level;
            clear();
        }
        if (level == null || mc.isPaused()) return;
        ticks++;
        settled++;
        BlockPos eye = mc.gameRenderer.getMainCamera().getBlockPosition();
        int cx = SectionPos.blockToSectionCoord(eye.getX()), cz = SectionPos.blockToSectionCoord(eye.getZ());
        if (cx != centreX || cz != centreZ) {
            centreX = cx;
            centreZ = cz;
            forgetFar();
        }
        for (int i = 0; i < PER_TICK; i++) {
            int dx = cursor % SIDE - REACH, dz = cursor / SIDE - REACH;
            cursor = (cursor + 1) % (SIDE * SIDE);
            if (look(level, cx + dx, cz + dz)) changed();
        }
        film(level, eye);
        // what finished drawing back is forgotten (and the picture made again without it)
        if (!GONE.isEmpty()) {
            boolean any = false;
            for (ObjectIterator<Long2IntMap.Entry> it = GONE.long2IntEntrySet().fastIterator(); it.hasNext();) {
                Long2IntMap.Entry e = it.next();
                if (ticks - e.getIntValue() > TURN) {
                    WAS_FULL.remove(e.getLongKey());
                    it.remove();
                    any = true;
                }
            }
            if (any) changed();
        }
        if (ticks % 200 == 0 && !BORN.isEmpty()) {
            for (ObjectIterator<Long2IntMap.Entry> it = BORN.long2IntEntrySet().fastIterator(); it.hasNext();) {
                if (ticks - it.next().getIntValue() > TURN) it.remove();
            }
        }
    }

    private static void forgetFar() {
        boolean any = false;
        for (LongIterator it = BY_CHUNK.keySet().iterator(); it.hasNext();) {
            long key = it.nextLong();
            if (Math.abs(ChunkPos.getX(key) - centreX) > REACH || Math.abs(ChunkPos.getZ(key) - centreZ) > REACH) {
                for (long pos : BY_CHUNK.get(key)) BLOCKS.remove(pos);
                it.remove();
                DEPTH_BY_CHUNK.remove(key);
                any = true;
            }
        }
        for (LongIterator it = WATCHED.iterator(); it.hasNext();) {
            long key = it.nextLong();
            if (Math.abs(ChunkPos.getX(key) - centreX) > REACH || Math.abs(ChunkPos.getZ(key) - centreZ) > REACH) it.remove();
        }
        if (any) changed();
    }

    /** Looks through one chunk for puddle blocks. True if what's there has changed since last time. */
    private static boolean look(ClientLevel level, int cx, int cz) {
        long key = ChunkPos.asLong(cx, cz);
        LevelChunk chunk = level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
        FOUND.clear();
        FOUND_DEPTH.clear();
        if (chunk != null) {
            LevelChunkSection[] sections = chunk.getSections();
            int x0 = SectionPos.sectionToBlockCoord(cx), z0 = SectionPos.sectionToBlockCoord(cz);
            for (int i = 0; i < sections.length; i++) {
                LevelChunkSection section = sections[i];
                // (the section's own list of what kinds of block it holds says at once if there can be any)
                if (section == null || section.hasOnlyAir() || !section.maybeHas(IS_PUDDLE)) continue;
                int y0 = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(i));
                for (int y = 0; y < 16; y++) {
                    for (int z = 0; z < 16; z++) {
                        for (int x = 0; x < 16; x++) {
                            BlockState state = section.getBlockState(x, y, z);
                            if (!(state.getBlock() instanceof PuddleBlock)) continue;
                            FOUND.add(BlockPos.asLong(x0 + x, y0 + y, z0 + z));
                            FOUND_DEPTH.add((byte) (int) state.getValue(PuddleBlock.DEPTH));
                        }
                    }
                }
            }
        }
        boolean first = chunk != null && WATCHED.add(key);
        if (chunk == null) WATCHED.remove(key);
        long[] old = BY_CHUNK.get(key);
        if (old == null && FOUND.isEmpty()) return false;
        byte[] oldDepth = DEPTH_BY_CHUNK.get(key);
        if (old != null && old.length == FOUND.size()) {
            boolean same = true;
            for (int i = 0; i < old.length && same; i++) same = old[i] == FOUND.getLong(i) && oldDepth != null && oldDepth[i] == FOUND_DEPTH.getByte(i);
            if (same) return false;
        }
        BEFORE.clear();
        if (old != null) for (long pos : old) BEFORE.add(pos);
        for (int i = 0; i < FOUND.size(); i++) {
            long pos = FOUND.getLong(i);
            boolean fresh = !BEFORE.remove(pos);
            BLOCKS.add(pos);
            if (fresh && !first && !WET.contains(pos) && !FILM.containsKey(pos)) came(pos);
        }
        for (LongIterator it = BEFORE.iterator(); it.hasNext();) {
            long pos = it.nextLong();
            BLOCKS.remove(pos);
            if (chunk != null && !WET.contains(pos) && !FILM.containsKey(pos)) went(pos);
        }
        if (FOUND.isEmpty()) {
            BY_CHUNK.remove(key);
            DEPTH_BY_CHUNK.remove(key);
        } else {
            BY_CHUNK.put(key, FOUND.toLongArray());
            DEPTH_BY_CHUNK.put(key, FOUND_DEPTH.toByteArray());
        }
        return true;
    }

    // ================================================================ the film of wet

    /**
     * A few dozen columns round the camera a tick, in turn: where the ground is wetter than a column needs and the
     * rain can get at it, a film of wet lies on it (fuller the more it's over), unless there's a real puddle there.
     */
    private static void film(ClientLevel level, BlockPos eye) {
        if (wetness <= 0f && FILM.isEmpty() || !level.dimensionType().hasSkyLight()) return;
        boolean any = false;
        for (int i = 0; i < FILM_PER_TICK; i++) {
            int x = eye.getX() + filmCursor % FILM_SIDE - FILM_REACH, z = eye.getZ() + filmCursor / FILM_SIDE - FILM_REACH;
            filmCursor = (filmCursor + 1) % (FILM_SIDE * FILM_SIDE);
            any |= column(level, x, z);
        }
        // columns left behind as you move on: their film goes
        if (ticks % 40 == 0 && !FILM_AT.isEmpty()) {
            for (ObjectIterator<it.unimi.dsi.fastutil.longs.Long2LongMap.Entry> it = FILM_AT.long2LongEntrySet().fastIterator(); it.hasNext();) {
                it.unimi.dsi.fastutil.longs.Long2LongMap.Entry e = it.next();
                long key = e.getLongKey();
                if (Math.abs(ChunkPos.getX(key) - eye.getX()) <= FILM_REACH + 2 && Math.abs(ChunkPos.getZ(key) - eye.getZ()) <= FILM_REACH + 2) continue;
                FILM.remove(e.getLongValue());
                it.remove();
                any = true;
            }
            if (NEEDS.size() > FILM_SIDE * FILM_SIDE * 3) NEEDS.clear(); // (they're worked out again as they're come to)
        }
        if (any) changed();
    }

    private static boolean column(ClientLevel level, int x, int z) {
        long key = ChunkPos.asLong(x, z); // (a column's name: any two whole numbers packed into one)
        float needs = NEEDS.get(key);
        // the ground's own figure is worked out when the column is first come to, and again now and then (the ground changes)
        if (needs == Float.NEGATIVE_INFINITY || (ticks + x * 7 + z * 13 & 255) < 3) NEEDS.put(key, needs = Ground.threshold(level, x, z));
        long was = FILM_AT.get(key), now = NOWHERE;
        int full = 0;
        float over = wetness - needs;
        if (over >= 0f) { // (never, for a column that can't hold water: its figure isn't a number)
            int top = Ground.top(level, x, z);
            AT.set(x, top, z);
            BlockState here = level.getBlockState(AT);
            boolean room = here.isAir() || here.getBlock() instanceof BushBlock && here.getFluidState().isEmpty() && here.getCollisionShape(level, AT).isEmpty();
            if (room && Ground.open(level, AT)) {
                now = AT.asLong();
                // thin at first; past where a puddle would be it's a puddle's worth (till the server puts a real one down, or for good on a worn path, where it can't)
                full = over < Ground.PUDDLE ? Math.round(10 + 22 * over / Ground.PUDDLE) : Math.round(Math.min(62f, 32 + 100 * (over - Ground.PUDDLE)));
            }
        }
        if (now == was) {
            if (now == NOWHERE || Math.abs(FILM.get(now) - full) < 3) return false;
            FILM.put(now, (byte) full);
            return true;
        }
        if (was != NOWHERE) {
            FILM.remove(was);
            if (!WET.contains(was) && !BLOCKS.contains(was)) went(was); // (a puddle that has taken the film's place hasn't gone anywhere)
        }
        if (now == NOWHERE) {
            FILM_AT.remove(key);
        } else {
            FILM_AT.put(key, now);
            boolean there = WET.contains(now) || BLOCKS.contains(now);
            FILM.put(now, (byte) full);
            if (settled >= 100 && !there) came(now);
        }
        return true;
    }
}
