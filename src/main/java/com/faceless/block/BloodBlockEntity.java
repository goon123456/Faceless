package com.faceless.block;

import com.faceless.registry.ModBlocks;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The splatters in one block of blood. Each is one of the hand-made designs (textures/block/splatter/, hundreds of
 * them), placed with its own turn, size and middle. A big one (a pool, a long spray) is put into every block it
 * reaches, each drawing only its own part, so it lies across them in one piece. A block can hold blood on its floor
 * and on the walls beside it at once.
 *
 * Every splatter dries on its own clock (red, darker, brown, faint, gone, over about a day), so a pool lying across
 * several blocks dries evenly. Rain ages it four times as fast, and washes it down walls.
 */
public class BloodBlockEntity extends BlockEntity {
    /** The kinds of design (the order of {@link SplatterMasks#NAMES}). */
    public static final byte SPRAY = 0, POOL = 1, SOAKED = 2, EDGE = 3, CORNER = 4, WALL = 5, RUN = 6;
    /** On the floor; otherwise the face of the wall it's on (north/south/west/east, as Direction 3D values). */
    public static final byte FLOOR = 1;
    /** Flips: as drawn, mirrored side to side, or turned over its diagonal (keeps a corner piece's corner). */
    public static final byte AS_IS = 0, MIRROR = 1, TRANSPOSE = 2;
    /** Most splatters one block keeps (the oldest goes). */
    public static final int MAX = 8;
    /** How long a splatter lasts, in ticks (about a day; a quarter of that in steady rain). */
    public static final int LIFETIME = 24000;
    /** A pool spreads out to its full size over this long (ticks). */
    public static final int SPREAD = 400;

    /**
     * One splatter: its design ({@code kind}, {@code design}), where it lies ({@link #FLOOR} or a wall face), how it's
     * flipped and turned (radians), its middle ({@code cx, cy}: across this block, 0..1, possibly past it; on a wall,
     * across to the right and down), its size (blocks across), when it landed, and how washed this block was then.
     */
    public record Splat(byte kind, short design, byte plane, byte flip, float rot, float cx, float cy, float size, long born, float washAtBirth) {
        public boolean onFloor() {
            return plane == FLOOR;
        }

        public Direction face() {
            return Direction.from3DDataValue(plane);
        }

        /** The same splatter, seen from the block {@code (da, db)} along from this one. */
        public Splat shifted(int da, int db) {
            return new Splat(kind, design, plane, flip, rot, cx - da, cy - db, size, born, washAtBirth);
        }

        Splat washedAt(float wash) {
            return new Splat(kind, design, plane, flip, rot, cx, cy, size, born, wash);
        }
    }

    private final List<Splat> splats = new ArrayList<>();
    /** How much extra ageing the rain has done here so far (ticks). */
    private float wash;

    /** Client only (see BloodRenderer): the last tick it was looked at, how rain-soaked it looks, extra rain since the last sync, how low the floor is. */
    public long clientCheckedAt = Long.MIN_VALUE;
    public float clientWet;
    public float clientRain;
    public float clientFloorY;

    public BloodBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.BLOOD_ENTITY.get(), pos, state);
    }

    // ---------------------------------------------------------------- the designs

    public static int designs(int kind) {
        return SplatterMasks.MASKS[kind].length;
    }

    public static String kindName(int kind) {
        return SplatterMasks.NAMES[kind];
    }

    /** Which eighths of a design have blood in them (bit {@code row * 8 + col}). */
    public static long mask(int kind, int design) {
        long[] m = SplatterMasks.MASKS[kind];
        return m[Math.floorMod(design, m.length)];
    }

    // ---------------------------------------------------------------- the splatters

    public List<Splat> splats() {
        return Collections.unmodifiableList(splats);
    }

    public boolean isEmpty() {
        return splats.isEmpty();
    }

    /** How old a splatter looks (ticks), counting what the rain has done. */
    public float age(Splat s, long now) {
        return (now - s.born()) + (wash + clientRain - s.washAtBirth());
    }

    public void add(Splat s) {
        splats.add(s.washedAt(wash));
        while (splats.size() > MAX) splats.remove(0);
        changed();
    }

    /** Rain: it ages faster. */
    public void washBy(float ticks) {
        wash += ticks;
        setChanged();
    }

    /** Gets rid of the splatters that have dried away; true if any went. */
    public boolean prune(long now) {
        boolean any = splats.removeIf(s -> age(s, now) >= LIFETIME);
        if (any) changed();
        return any;
    }

    /** Something next to it ({@code side} of it) changed: the blood that was on it goes if it's no longer there. */
    public boolean dropUnsupported(BlockGetter level, BlockPos pos, Direction side) {
        boolean any = splats.removeIf(s -> supportSide(s) == side && !BloodBlock.holds(level, pos, s.onFloor() ? Direction.UP : s.face()));
        if (any) changed();
        return any;
    }

    /** Which side of this block the splatter's lying on. */
    private static Direction supportSide(Splat s) {
        return s.onFloor() ? Direction.DOWN : s.face().getOpposite();
    }

    public boolean has(byte kind, byte plane) {
        for (Splat s : splats) if (s.kind() == kind && s.plane() == plane) return true;
        return false;
    }

    public boolean hasWall(Direction face) {
        for (Splat s : splats) if (!s.onFloor() && s.face() == face) return true;
        return false;
    }

    private void changed() {
        setChanged();
        if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
    }

    // ---------------------------------------------------------------- saving, and sending to players

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ListTag list = new ListTag();
        for (Splat s : splats) {
            CompoundTag c = new CompoundTag();
            c.putByte("kind", s.kind());
            c.putShort("design", s.design());
            c.putByte("plane", s.plane());
            c.putByte("flip", s.flip());
            c.putFloat("rot", s.rot());
            c.putFloat("cx", s.cx());
            c.putFloat("cy", s.cy());
            c.putFloat("size", s.size());
            c.putLong("born", s.born());
            c.putFloat("wash", s.washAtBirth());
            list.add(c);
        }
        tag.put("splats", list);
        tag.putFloat("wash", wash);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        splats.clear();
        for (Tag t : tag.getList("splats", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            if (!c.contains("design")) continue; // (from before the designs)
            byte kind = c.getByte("kind");
            if (kind < 0 || kind >= SplatterMasks.MASKS.length) continue;
            byte plane = c.getByte("plane");
            if (plane < FLOOR || plane > 5) continue;
            splats.add(new Splat(kind, c.getShort("design"), plane, c.getByte("flip"), c.getFloat("rot"), c.getFloat("cx"), c.getFloat("cy"),
                    c.getFloat("size"), c.getLong("born"), c.getFloat("wash")));
        }
        wash = tag.getFloat("wash");
        clientRain = 0;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        saveAdditional(tag, registries);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
