package com.faceless.haunt;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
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

    /** Romance is hard: leftover fractions of affection, the last kind thing you did, and when each kind of gift last counted. */
    public float affectionCarry;
    public long lastKindness;
    public final Map<String, Long> giftDay = new HashMap<>();

    // ---- proxy (see Proxy)
    public boolean proxy, maskOffered;
    public long nextMaskOffer;
    /** The current mission (a Proxy.Mission name, or empty), who or what it's about, and how far along it is. */
    public String missionType = "", missionTarget = "";
    public int missionGoal, missionProgress, missionsDone;
    public long missionDeadline, nextMission, sickUntil, huntedUntil, nextLostTime;
    /** When the current mission was given; what he has already said about it (bits, see ProxyTalk); when he next speaks. */
    public long missionStart, nextProxyTalk;
    /** What finishing the current quest pays: 0 his usual reward, 1 {@link #questReward}, 2 nothing (an admin chose). */
    public int questRewardMode;
    public net.minecraft.world.item.ItemStack questReward = net.minecraft.world.item.ItemStack.EMPTY;
    /** What he remembers about them, for good ("kind|text": ai/Memories). */
    public final java.util.List<String> facts = new java.util.ArrayList<>();
    /** An admin playing as him (see HimMode); kept so a crash can't leave them flying and unkillable. */
    public boolean beingHim;
    /** How sure the villagers are that you're one of his (0-100). Only his proxies earn it. */
    public int suspicion;
    /** When he may next take someone from the village you live in (-1: not yet decided). */
    public long nextTaking = -1;
    /** You killed one of his villagers: he comes for you the first night after. */
    public boolean vengeance;
    /** Work a villager proxy gave you: "fetch" or "lights" ("" for none). */
    public String vqType = "";
    public String vqItem = "";
    public int vqCount, vqProgress, vqDone;
    public long vqDeadline;
    @javax.annotation.Nullable public UUID vqFrom;
    public String vqFromName = "";
    @javax.annotation.Nullable public net.minecraft.core.BlockPos vqCenter;
    public int missionNotes;
    /** How angry he is with his proxy for working with their face showing (see Proxy.scold). */
    public int proxyAnger;
    /** Not saved: the last time he scolded them (so one bad moment isn't punished five times over). */
    public long lastScold;
    // ---- trust (see Trust): his pace, his secret, his calls, his things
    public long withdrawnUntil, paceDay, secretSince, nextCall, shrineLostAt, lastDefended;
    public long nextNightmare, nextTear;
    public int gesturesToday, chasesToday;
    public boolean secretWitnessed;
    /** Not saved: a call in progress, and whoever just broke the shrine. */
    public long callUntil, wreckerUntil;
    /** A conversation with him in progress: until then, what you type goes only to him. Not saved. */
    public long conversationUntil;
    public int callX, callY, callZ, meetSeconds;
    @javax.annotation.Nullable public UUID wrecker;

    // ---- the dread director, his counters, and noise (see Dread, Adapt, Noise)
    public float tension;
    public long breatherUntil, nextAlert, nextAdaptFade;
    public String recentScares = "";
    public int nightInside, nightOutside, litSeconds, darkSeconds, woodsSeconds, openSeconds, lookAways, stares;
    public int countersAnnounced;
    /** Not saved: noise fades within seconds anyway. */
    public float noise;

    /** Habits: seconds spent in each 8x8x8 cell (see Habits). */
    public final Map<Long, Integer> habits = new HashMap<>();
    public long nextHabitFade, nextHabitWhisper;
    /** Not saved. */
    public boolean wasAtHabit;
    public long nextMimic;
    /** Seconds the lure target has stood in the right place (not saved). */
    public int lureSeconds;

    // ---- endings
    /** Which ending this player got (see {@link Ending}); NONE while the story is still going. */
    public Ending ending = Ending.NONE;
    /** The other player in a two-player ending (family, matchmaker), for the ending card. */
    public String endingPartner = "";
    /** Erased: everything he took, kept so it can be given back. Null when nothing is held. */
    @javax.annotation.Nullable public CompoundTag erasedBackup;
    /** Killed: the game mode to give back if it's undone. */
    public int killedFromMode;
    /** Where your shrine was when the ending happened; a Totem of Undying left there undoes it. */
    public boolean hasRescueSpot;
    public int rescueX, rescueY, rescueZ;
    /** How much each friend raised his affection for you by writing or talking about you (matchmaker). */
    public final Map<UUID, Integer> friendCredit = new HashMap<>();
    /** Seconds spent near each other player (family ending, jealousy). */
    public final Map<UUID, Integer> closeness = new HashMap<>();
    /** Seconds spent close to another player while he's obsessed with you. */
    public int jealousy;
    public int jealousyStage;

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
        long days = (long) storyDays(now);
        if (days < 3) return 0;
        if (days < 5) return 1;
        if (days < 8) return 2;
        return 3;
    }

    /**
     * How far the story has gone, in "story days": real days, slowed by the rarity setting.
     * He remembers: after each escape, the days count for more.
     */
    public double storyDays(long now) {
        if (firstTick < 0) return 0;
        return (now - firstTick) / (double) DAY * (1.0 + escapes * 0.6) / com.faceless.config.FacelessConfig.rarity();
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
        tag.putString("ending", ending.name());
        tag.putString("endingPartner", endingPartner);
        if (erasedBackup != null) tag.put("erasedBackup", erasedBackup);
        tag.putInt("killedFromMode", killedFromMode);
        tag.putBoolean("hasRescueSpot", hasRescueSpot);
        tag.putIntArray("rescue", new int[] {rescueX, rescueY, rescueZ});
        tag.put("friendCredit", saveMap(friendCredit));
        tag.put("closeness", saveMap(closeness));
        tag.putInt("jealousy", jealousy);
        tag.putInt("jealousyStage", jealousyStage);
        tag.putFloat("affectionCarry", affectionCarry);
        CompoundTag px = new CompoundTag();
        px.putBoolean("proxy", proxy);
        px.putBoolean("maskOffered", maskOffered);
        px.putLong("nextMaskOffer", nextMaskOffer);
        px.putString("mission", missionType);
        px.putString("target", missionTarget);
        px.putInt("goal", missionGoal);
        px.putInt("progress", missionProgress);
        px.putInt("done", missionsDone);
        px.putLong("deadline", missionDeadline);
        px.putLong("nextMission", nextMission);
        px.putLong("sickUntil", sickUntil);
        px.putLong("huntedUntil", huntedUntil);
        px.putLong("nextLostTime", nextLostTime);
        px.putLong("missionStart", missionStart);
        px.putLong("nextTalk", nextProxyTalk);
        px.putInt("notes", missionNotes);
        px.putInt("anger", proxyAnger);
        px.putInt("rewardMode", questRewardMode);
        if (!questReward.isEmpty()) px.put("reward", questReward.save(provider));
        tag.put("proxy", px);
        tag.putBoolean("beingHim", beingHim);
        CompoundTag village = new CompoundTag();
        village.putInt("suspicion", suspicion);
        village.putLong("nextTaking", nextTaking);
        village.putBoolean("vengeance", vengeance);
        village.putString("qType", vqType);
        village.putString("qItem", vqItem);
        village.putInt("qCount", vqCount);
        village.putInt("qProgress", vqProgress);
        village.putInt("qDone", vqDone);
        village.putLong("qDeadline", vqDeadline);
        if (vqFrom != null) village.putUUID("qFrom", vqFrom);
        village.putString("qFromName", vqFromName);
        if (vqCenter != null) village.putLong("qCenter", vqCenter.asLong());
        tag.put("village", village);
        net.minecraft.nbt.ListTag factList = new net.minecraft.nbt.ListTag();
        for (String f : facts) factList.add(net.minecraft.nbt.StringTag.valueOf(f));
        tag.put("facts", factList);
        long[] hk = new long[habits.size()];
        int[] hv = new int[habits.size()];
        int i = 0;
        for (Map.Entry<Long, Integer> e : habits.entrySet()) {
            hk[i] = e.getKey();
            hv[i++] = e.getValue();
        }
        tag.putLongArray("habitCells", hk);
        tag.putIntArray("habitTimes", hv);
        tag.putLong("nextHabitFade", nextHabitFade);
        tag.putLong("nextHabitWhisper", nextHabitWhisper);
        CompoundTag dr = new CompoundTag();
        dr.putFloat("tension", tension);
        dr.putLong("breatherUntil", breatherUntil);
        dr.putLong("nextAlert", nextAlert);
        dr.putLong("nextAdaptFade", nextAdaptFade);
        dr.putString("recent", recentScares);
        dr.putIntArray("seconds", new int[] {nightInside, nightOutside, litSeconds, darkSeconds, woodsSeconds, openSeconds, lookAways, stares});
        dr.putInt("announced", countersAnnounced);
        tag.put("dread", dr);
        CompoundTag tr = new CompoundTag();
        tr.putLong("withdrawnUntil", withdrawnUntil);
        tr.putLong("paceDay", paceDay);
        tr.putLong("secretSince", secretSince);
        tr.putLong("nextCall", nextCall);
        tr.putLong("shrineLostAt", shrineLostAt);
        tr.putLong("lastDefended", lastDefended);
        tr.putLong("nextNightmare", nextNightmare);
        tr.putLong("nextTear", nextTear);
        tr.putInt("gestures", gesturesToday);
        tr.putInt("chases", chasesToday);
        tr.putBoolean("secretWitnessed", secretWitnessed);
        tag.put("trust", tr);
        tag.putLong("lastKindness", lastKindness);
        CompoundTag gifts = new CompoundTag();
        giftDay.forEach(gifts::putLong);
        tag.put("giftDay", gifts);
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
        ending = Ending.byName(tag.getString("ending"));
        endingPartner = tag.getString("endingPartner");
        erasedBackup = tag.contains("erasedBackup") ? tag.getCompound("erasedBackup") : null;
        killedFromMode = tag.getInt("killedFromMode");
        int[] rescue = tag.getIntArray("rescue");
        hasRescueSpot = tag.getBoolean("hasRescueSpot") && rescue.length == 3;
        if (hasRescueSpot) {
            rescueX = rescue[0]; rescueY = rescue[1]; rescueZ = rescue[2];
        }
        loadMap(tag.getCompound("friendCredit"), friendCredit);
        loadMap(tag.getCompound("closeness"), closeness);
        jealousy = tag.getInt("jealousy");
        jealousyStage = tag.getInt("jealousyStage");
        affectionCarry = tag.getFloat("affectionCarry");
        CompoundTag px = tag.getCompound("proxy");
        proxy = px.getBoolean("proxy");
        maskOffered = px.getBoolean("maskOffered");
        nextMaskOffer = px.getLong("nextMaskOffer");
        missionType = px.getString("mission");
        missionTarget = px.getString("target");
        missionGoal = px.getInt("goal");
        missionProgress = px.getInt("progress");
        missionsDone = px.getInt("done");
        missionDeadline = px.getLong("deadline");
        nextMission = px.getLong("nextMission");
        sickUntil = px.getLong("sickUntil");
        huntedUntil = px.getLong("huntedUntil");
        nextLostTime = px.getLong("nextLostTime");
        missionStart = px.getLong("missionStart");
        nextProxyTalk = px.getLong("nextTalk");
        missionNotes = px.getInt("notes");
        proxyAnger = px.getInt("anger");
        questRewardMode = px.getInt("rewardMode");
        questReward = px.contains("reward") ? net.minecraft.world.item.ItemStack.parseOptional(provider, px.getCompound("reward"))
                : net.minecraft.world.item.ItemStack.EMPTY;
        beingHim = tag.getBoolean("beingHim");
        CompoundTag village = tag.getCompound("village");
        suspicion = village.getInt("suspicion");
        nextTaking = village.contains("nextTaking") ? village.getLong("nextTaking") : -1;
        vengeance = village.getBoolean("vengeance");
        vqType = village.getString("qType");
        vqItem = village.getString("qItem");
        vqCount = village.getInt("qCount");
        vqProgress = village.getInt("qProgress");
        vqDone = village.getInt("qDone");
        vqDeadline = village.getLong("qDeadline");
        vqFrom = village.hasUUID("qFrom") ? village.getUUID("qFrom") : null;
        vqFromName = village.getString("qFromName");
        vqCenter = village.contains("qCenter") ? net.minecraft.core.BlockPos.of(village.getLong("qCenter")) : null;
        facts.clear();
        for (net.minecraft.nbt.Tag f : tag.getList("facts", net.minecraft.nbt.Tag.TAG_STRING)) facts.add(f.getAsString());
        habits.clear();
        long[] hk = tag.getLongArray("habitCells");
        int[] hv = tag.getIntArray("habitTimes");
        for (int i = 0; i < Math.min(hk.length, hv.length); i++) habits.put(hk[i], hv[i]);
        nextHabitFade = tag.getLong("nextHabitFade");
        nextHabitWhisper = tag.getLong("nextHabitWhisper");
        CompoundTag dr = tag.getCompound("dread");
        tension = dr.getFloat("tension");
        breatherUntil = dr.getLong("breatherUntil");
        nextAlert = dr.getLong("nextAlert");
        nextAdaptFade = dr.getLong("nextAdaptFade");
        recentScares = dr.getString("recent");
        int[] sec = dr.getIntArray("seconds");
        if (sec.length == 8) {
            nightInside = sec[0]; nightOutside = sec[1]; litSeconds = sec[2]; darkSeconds = sec[3];
            woodsSeconds = sec[4]; openSeconds = sec[5]; lookAways = sec[6]; stares = sec[7];
        }
        countersAnnounced = dr.getInt("announced");
        CompoundTag tr = tag.getCompound("trust");
        withdrawnUntil = tr.getLong("withdrawnUntil");
        paceDay = tr.getLong("paceDay");
        secretSince = tr.getLong("secretSince");
        nextCall = tr.getLong("nextCall");
        shrineLostAt = tr.getLong("shrineLostAt");
        lastDefended = tr.getLong("lastDefended");
        nextNightmare = tr.getLong("nextNightmare");
        nextTear = tr.getLong("nextTear");
        gesturesToday = tr.getInt("gestures");
        chasesToday = tr.getInt("chases");
        secretWitnessed = tr.getBoolean("secretWitnessed");
        lastKindness = tag.getLong("lastKindness");
        giftDay.clear();
        CompoundTag gifts = tag.getCompound("giftDay");
        for (String k : gifts.getAllKeys()) giftDay.put(k, gifts.getLong(k));
    }

    private static CompoundTag saveMap(Map<UUID, Integer> map) {
        CompoundTag tag = new CompoundTag();
        map.forEach((id, v) -> tag.putInt(id.toString(), v));
        return tag;
    }

    private static void loadMap(CompoundTag tag, Map<UUID, Integer> map) {
        map.clear();
        for (String key : tag.getAllKeys()) {
            try {
                map.put(UUID.fromString(key), tag.getInt(key));
            } catch (IllegalArgumentException ignored) {
                // not a player id; skip it
            }
        }
    }
}
