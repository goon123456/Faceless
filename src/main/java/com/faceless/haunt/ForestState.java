package com.faceless.haunt;

import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/** One player's current trip through the Dead Forest. */
public class ForestState {
    public static final int PAGES = 8;

    public boolean active;
    /** Which version of his woods this trip is in (see ModDimensions.FORESTS). */
    public int variant;
    public int pages;
    /** Bit i set = forest page i has been taken. */
    public int takenMask;
    /** Planned page columns, and where each page actually hangs once resolved (resY = -1: not yet). */
    public final int[] spotX = new int[PAGES], spotZ = new int[PAGES];
    public final int[] resX = new int[PAGES], resY = new int[PAGES], resZ = new int[PAGES], resFace = new int[PAGES];
    public int battery;
    public boolean exitOpen;
    public int exitX, exitY, exitZ;
    /** Everything the player was carrying when taken. */
    @Nullable public ListTag stash;

    // Not saved: timing for the current session.
    /** 0 = none, 1 = caught, 2 = escaped. */
    public int pendingExit;
    public long pendingAt;
    public long hunterAt;
    public long nextAmbient;
    public long nextDoppel;
    public long nextHum;
    public int syncedHud = -1;
    /** Voice chat: when shouting can next make him lunge, seconds spent talking, last meter level sent. */
    public long nextNoise;
    public int talkTicks;
    public int syncedNoise;
    /** The last trip, with no door: he's come for them, and the hunt has stopped (see Endings). */
    public boolean cornered;
    /** His footsteps: when the next walk may start, steps left in this one, and where the next lands. */
    public long nextWalk, nextStepAt;
    public int stepsLeft;
    /** Seconds spent sprinting lately (running is loud). */
    public int sprintSeconds;
    public double stepX, stepY, stepZ;

    public ForestState() {
        reset();
    }

    public boolean isTaken(int i) {
        return (takenMask & (1 << i)) != 0;
    }

    public void reset() {
        active = false;
        pages = 0;
        takenMask = 0;
        battery = 0;
        exitOpen = false;
        stash = null;
        pendingExit = 0;
        syncedHud = -1;
        cornered = false;
        stepsLeft = 0;
        nextWalk = 0;
        nextNoise = 0;
        talkTicks = 0;
        for (int i = 0; i < PAGES; i++) resY[i] = -1;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("active", active);
        tag.putInt("variant", variant);
        tag.putInt("pages", pages);
        tag.putInt("taken", takenMask);
        tag.putIntArray("sx", spotX);
        tag.putIntArray("sz", spotZ);
        tag.putIntArray("rx", resX);
        tag.putIntArray("ry", resY);
        tag.putIntArray("rz", resZ);
        tag.putIntArray("rf", resFace);
        tag.putInt("battery", battery);
        tag.putBoolean("exitOpen", exitOpen);
        tag.putIntArray("exit", new int[] {exitX, exitY, exitZ});
        if (stash != null) tag.put("stash", stash);
        return tag;
    }

    public void load(CompoundTag tag) {
        variant = tag.getInt("variant");
        reset();
        active = tag.getBoolean("active");
        pages = tag.getInt("pages");
        takenMask = tag.getInt("taken");
        copy(tag.getIntArray("sx"), spotX);
        copy(tag.getIntArray("sz"), spotZ);
        copy(tag.getIntArray("rx"), resX);
        copy(tag.getIntArray("ry"), resY);
        copy(tag.getIntArray("rz"), resZ);
        copy(tag.getIntArray("rf"), resFace);
        battery = tag.getInt("battery");
        exitOpen = tag.getBoolean("exitOpen");
        int[] exit = tag.getIntArray("exit");
        if (exit.length == 3) {
            exitX = exit[0]; exitY = exit[1]; exitZ = exit[2];
        }
        if (tag.contains("stash", Tag.TAG_LIST)) stash = tag.getList("stash", Tag.TAG_COMPOUND);
    }

    private static void copy(int[] from, int[] to) {
        if (from.length == to.length) System.arraycopy(from, 0, to, 0, to.length);
    }
}
