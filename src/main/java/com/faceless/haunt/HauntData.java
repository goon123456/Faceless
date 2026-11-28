package com.faceless.haunt;

import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.neoforged.neoforge.common.util.INBTSerializable;

/** How far along a single player's haunting is. Stored on the player, kept through death. */
public class HauntData implements INBTSerializable<CompoundTag> {
    public static final long DAY = 24000L;

    /** Overworld game time when this player was first seen. -1 = not yet. */
    public long firstTick = -1;
    /** Game time of the next attempted sighting. -1 = not scheduled. */
    public long nextSighting = -1;
    /** Forced stage for testing (/faceless stage). -1 = use days survived. */
    public int stageOverride = -1;
    public int sightings;
    /** Game time of the next small torment (sound, chat, tampering). -1 = not scheduled. */
    public long nextScare = -1;

    // ---- pages
    public int pagesCollected;
    public long nextPage = -1;
    /** The single uncollected page waiting for this player, if any. */
    public boolean hasPage;
    public int pageX, pageY, pageZ, pageFace;
    public long pagePlaced;
    public boolean pageWhispered;
    /** When all 8 are taken: game time of the next step of being taken. -1 = not happening. */
    public long takenAt = -1;
    public int takenStep;
    /** What the client was last told about the page counter (not saved; -1 forces a resend). */
    public int syncedPageState = -1;
    /** Game time of the next whisper from the waiting page (not saved). */
    public long nextPageWhisper;

    // ---- the Dead Forest
    public final ForestState forest = new ForestState();
    /** Times this player has escaped. Each escape makes the next haunting escalate faster. */
    public int escapes;

    // ---- romance
    /** -100 (he hates you) .. 100 (he will never let you go). */
    public int affection;
    /** The little shrine he builds you once he's curious: a stump, a candle, and a barrel for offerings. */
    public boolean hasShrine;
    public int shrineX, shrineY, shrineZ;
    // Not saved: pacing.
    public long nextShrineVisit;
    public long nextDialogue;
    public long nextProtect;
    public long nextShrineTry;
    public long nextSignScan;
    public long nextChatReply;
    public long nextVoiceReply;
    /** Game time of his last whisper in chat; he keeps listening for a minute after. */
    public long lastWhisper = -100000;

    /**
     * Signs near the shrine that have already been answered (his own included), as "x,y,z#texthash".
     * Saved, so old signs are never answered twice. Oldest are forgotten past 256.
     */
    public final Set<String> answeredSigns = new LinkedHashSet<>();

    public void markSignAnswered(String key) {
        answeredSigns.add(key);
        Iterator<String> it = answeredSigns.iterator();
        while (answeredSigns.size() > 256 && it.hasNext()) {
            it.next();
            it.remove();
        }
    }

    /**
     * 0: days 0-2, only signs.  1: days 3-4, distant treeline sightings.
     * 2: days 5-7, closer and more often.  3: day 8+, he punishes staring.
     */
    public int stage(long now) {
        if (stageOverride >= 0) return stageOverride;
        if (firstTick < 0) return 0;
        // He remembers: after each escape, the days count for more.
        long days = (long) ((now - firstTick) / (double) DAY * (1.0 + escapes * 0.6));
        if (days < 3) return 0;
        if (days < 5) return 1;
        if (days < 8) return 2;
        return 3;
    }

    public long daysHaunted(long now) {
        return firstTick < 0 ? 0 : (now - firstTick) / DAY;
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider provider) {
        CompoundTag tag = new CompoundTag();
        tag.putLong("first", firstTick);
        tag.putLong("next", nextSighting);
        tag.putInt("override", stageOverride);
        tag.putInt("sightings", sightings);
        tag.putLong("nextScare", nextScare);
        tag.putInt("pages", pagesCollected);
        tag.putLong("nextPage", nextPage);
        tag.putBoolean("hasPage", hasPage);
        tag.putIntArray("pagePos", new int[] {pageX, pageY, pageZ, pageFace});
        tag.putLong("pagePlaced", pagePlaced);
        tag.putBoolean("pageWhispered", pageWhispered);
        tag.put("forest", forest.save());
        tag.putInt("escapes", escapes);
        tag.putInt("affection", affection);
        tag.putBoolean("hasShrine", hasShrine);
        tag.putIntArray("shrine", new int[] {shrineX, shrineY, shrineZ});
        ListTag signs = new ListTag();
        for (String key : answeredSigns) signs.add(StringTag.valueOf(key));
        tag.put("answeredSigns", signs);
        return tag;
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag) {
        firstTick = tag.getLong("first");
        nextSighting = tag.getLong("next");
        stageOverride = tag.getInt("override");
        sightings = tag.getInt("sightings");
        nextScare = tag.contains("nextScare") ? tag.getLong("nextScare") : -1;
        pagesCollected = tag.getInt("pages");
        nextPage = tag.contains("nextPage") ? tag.getLong("nextPage") : -1;
        hasPage = tag.getBoolean("hasPage");
        int[] pos = tag.getIntArray("pagePos");
        if (pos.length == 4) {
            pageX = pos[0]; pageY = pos[1]; pageZ = pos[2]; pageFace = pos[3];
        } else {
            hasPage = false;
        }
        pagePlaced = tag.getLong("pagePlaced");
        pageWhispered = tag.getBoolean("pageWhispered");
        forest.load(tag.getCompound("forest"));
        escapes = tag.getInt("escapes");
        affection = tag.getInt("affection");
        hasShrine = tag.getBoolean("hasShrine");
        int[] shrine = tag.getIntArray("shrine");
        if (shrine.length == 3) {
            shrineX = shrine[0]; shrineY = shrine[1]; shrineZ = shrine[2];
        } else {
            hasShrine = false;
        }
        answeredSigns.clear();
        ListTag signs = tag.getList("answeredSigns", Tag.TAG_STRING);
        for (int i = 0; i < signs.size(); i++) answeredSigns.add(signs.getString(i));
    }
}
