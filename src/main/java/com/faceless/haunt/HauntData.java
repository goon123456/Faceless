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

    // ---- what he thinks of you (see Him)
    /** His regard: -100 (he hates you) up to {@link Him#CEILING} (wary: as warm as he ever gets). */
    public int affection;
    /** Times you've hurt him. Fight him even once, and the last trip ends on his tree (see Endings). */
    public int foughtHim;
    // Not saved: pacing.
    public long nextDialogue;
    public long nextSignScan;
    public long nextChatReply;
    public long nextVoiceReply;
    /** Game time of his last whisper in chat; he keeps listening for a minute after. */
    public long lastWhisper = -100000;

    /**
     * Signs near where they sleep that have already been answered (his own included), as "x,y,z#texthash".
     * Saved, so old signs are never answered twice. Oldest are forgotten past 256.
     */
    public final Set<String> answeredSigns = new LinkedHashSet<>();

    /** Leftover fractions of a change in his regard (so small things still add up, slowly). */
    public float affectionCarry;

    // ---- proxy (see Proxy)
    public boolean proxy, maskOffered;
    public long nextMaskOffer;
    /** The current mission (a Proxy.Mission name, or empty), who or what it's about, and how far along it is. */
    public String missionType = "", missionTarget = "";
    /** Where the mission is (a village to empty, a bed, where someone was last seen), if it's anywhere. */
    public int missionX, missionY, missionZ;
    public boolean missionHasPos;
    /** He's obsessed with them (see Obsession; worked out every second, not saved). */
    public boolean beloved;
    /** They've said they're a child: no romance for them, from anyone (haunt/Bonds). */
    public boolean young;
    /** What he's come to feel for them (haunt/HisHeart): 0..100; how often he's let them go; until when he's hearing them out. */
    public int heart, heartToday, spared;
    public boolean heartLove, heartAsked, heartRefused;
    public long heartDay = -1, nextHeart, hearing;
    public int missionGoal, missionProgress, missionsDone;
    public long missionDeadline, nextMission, huntedUntil, nextLostTime;
    /** His sickness (see Sickness): how bad (0 well, up to 3), when it next eases a stage, and how long a drink of blood keeps it quiet. */
    public int sickStage;
    public long sickUntil, sickCalmUntil;
    /** How much of it an ordinary player has taken in (100: a stage worse), and how hot their fever is now (not saved). */
    public float exposure, fever;
    /** When one of the ones who care about them next brings something for it (0: they don't know yet); and who's on the way with it now (unsaved). */
    public long nextTonic;
    @javax.annotation.Nullable public com.faceless.entity.NamedProxy tonicFrom;
    /** Taken alive by his people, and shut in one of their houses; and their things, until they get them back (haunt/Captured). */
    public final Captured.State captured = new Captured.State();
    /** When they last poured blood out for him (not a proxy: it only pleases him so often). */
    public long lastOffering;
    /** Blood as a drug, for his proxies (see Thirst): their last drink, how much is in them, how used to it they are. */
    public long lastBlood, lastDoseWore, lastToleranceDrop, lastWithdrawalHit;
    public int bloodDose, bloodTolerance;
    public boolean thirstExplained;
    /** His favorite (see Favorite): when he next leaves them something. */
    public long nextFavoriteGift;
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
    /** Who he's sent to do the job with them (a NamedProxy's number; 0: nobody), how much that one's done, and when it next does something (see Partners). */
    public int partner, partnerHelped;
    public long partnerNext;
    /** How angry he is with his proxy for working with their face showing (see Proxy.scold). */
    /** A stranger who "left the game", to be found on one of his trees: their name, which skin, and from when (0: nobody). */
    public String strangerName = "";
    public int strangerSkin;
    public long strangerBodyAt;
    /** When he'll next set them against a friend (see Framing), and who he last blamed (until he's told them). */
    /** When he'll next leave a missing person's trail for them to follow (see MissingTrail). */
    public long nextTrail;
    /** A bargain with him (see Deals): how many he's kept, what's still owed on this one, and until when he's leaving them be. */
    public int dealsMade, dealBlood;
    public boolean dealBody;
    public long peaceUntil;
    public long nextFraming;
    public String framed = "";
    public int proxyAnger;
    /** Jobs failed (or refused) that haven't been made up for: at four he's finished with you (see Proxy.fail). */
    public int proxyFails;
    /** When he last kept his proxy from dying (see Proxy.onProxyDeath). */
    public long proxySavedAt;
    /** Not saved: the last time he scolded them (so one bad moment isn't punished five times over). */
    public long lastScold;
    public long nextNightmare, nextTear;
    /** The tapes of them sleeping (see SleepTapes): how many so far, and not before when. */
    public int tapes;
    public long nextTape;
    /** A conversation with him in progress: until then, what you type goes only to him. Not saved. */
    public long conversationUntil;

    // ---- the dread director, his counters, and noise (see Dread, Adapt, Noise)
    public float tension;
    /** How sane they are, 100 (fine) down to 0 (seeing things all the time): see Sanity. Hidden. */
    public float sanity = 100f;
    public long breatherUntil, nextAlert, nextAdaptFade;
    public String recentScares = "";
    public int nightInside, nightOutside, litSeconds, darkSeconds, woodsSeconds, openSeconds, lookAways, stares;
    public int countersAnnounced;
    /** Not saved: noise fades within seconds anyway. */
    public float noise;
    /** What he's learned of how you behave (see Tactics): how often you look behind you, which way you run after you've seen him, where you go to ground. */
    public int lookBacks, watchedSeconds, fleeLeft, fleeRight, fleeAhead;
    public final java.util.List<Long> refuges = new java.util.ArrayList<>();
    /** Not saved: last second's facing, seconds hidden (crouched, still, in the dark), sightings put off for it in a row. */
    public float lastYaw;
    public int hiddenSeconds, hidingDelays;

    /** What he's up to with them, what he's learned of them, and what he remembers (see HisMind). */
    public final HisMind.Mind mind = new HisMind.Mind();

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
    /** Whoever else the ending card names (who took your mask, when you were set free). */
    public String endingPartner = "";
    /** An ending from before (erased): everything he took, kept so it can be given back. Null when nothing is held. */
    @javax.annotation.Nullable public CompoundTag erasedBackup;
    /** Put on his tree: the game mode to give back if it's undone, and their body on the tree. */
    public int killedFromMode;
    @javax.annotation.Nullable public UUID treeBody;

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
        return (now - firstTick) / (double) DAY * (1.0 + escapes * 0.6) / com.faceless.config.FacelessConfig.rarity() * com.faceless.config.FacelessConfig.pace();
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
        tag.putInt("foughtHim", foughtHim);
        ListTag signs = new ListTag();
        for (String key : answeredSigns) signs.add(StringTag.valueOf(key));
        tag.put("answeredSigns", signs);
        tag.putString("ending", ending.name());
        tag.putString("endingPartner", endingPartner);
        if (erasedBackup != null) tag.put("erasedBackup", erasedBackup);
        tag.putInt("killedFromMode", killedFromMode);
        if (treeBody != null) tag.putUUID("treeBody", treeBody);
        tag.putFloat("affectionCarry", affectionCarry);
        CompoundTag px = new CompoundTag();
        px.putBoolean("proxy", proxy);
        px.putBoolean("maskOffered", maskOffered);
        px.putLong("nextMaskOffer", nextMaskOffer);
        px.putString("mission", missionType);
        px.putString("target", missionTarget);
        if (missionHasPos) px.putIntArray("where", new int[] {missionX, missionY, missionZ});
        px.putInt("goal", missionGoal);
        px.putInt("progress", missionProgress);
        px.putInt("done", missionsDone);
        px.putLong("deadline", missionDeadline);
        px.putLong("nextMission", nextMission);
        px.putLong("sickUntil", sickUntil);
        px.putInt("sickStage", sickStage);
        px.putLong("sickCalm", sickCalmUntil);
        px.putFloat("exposure", exposure);
        px.putLong("lastOffering", lastOffering);
        CompoundTag thirst = new CompoundTag();
        thirst.putLong("last", lastBlood);
        thirst.putLong("wore", lastDoseWore);
        thirst.putLong("toleranceDrop", lastToleranceDrop);
        thirst.putLong("withdrawalHit", lastWithdrawalHit);
        thirst.putInt("dose", bloodDose);
        thirst.putInt("tolerance", bloodTolerance);
        thirst.putBoolean("explained", thirstExplained);
        px.put("thirst", thirst);
        px.putLong("huntedUntil", huntedUntil);
        px.putLong("nextLostTime", nextLostTime);
        px.putLong("missionStart", missionStart);
        px.putLong("nextTalk", nextProxyTalk);
        px.putInt("notes", missionNotes);
        px.putInt("partner", partner);
        px.putInt("partnerHelped", partnerHelped);
        px.putLong("partnerNext", partnerNext);
        px.putInt("anger", proxyAnger);
        px.putInt("fails", proxyFails);
        px.putLong("savedAt", proxySavedAt);
        px.putInt("rewardMode", questRewardMode);
        px.putLong("nextFavoriteGift", nextFavoriteGift);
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
        tag.putLong("nextFraming", nextFraming);
        tag.putLong("nextTrail", nextTrail);
        tag.putInt("dealsMade", dealsMade);
        tag.putInt("dealBlood", dealBlood);
        tag.putBoolean("dealBody", dealBody);
        tag.putLong("peaceUntil", peaceUntil);
        tag.putBoolean("young", young);
        tag.put("captured", captured.save());
        tag.putLong("nextTonic", nextTonic);
        CompoundTag h = new CompoundTag();
        h.putIntArray("N", new int[]{heart, heartToday, spared});
        h.putLongArray("T", new long[]{heartDay, nextHeart});
        h.putBoolean("love", heartLove);
        h.putBoolean("asked", heartAsked);
        h.putBoolean("refused", heartRefused);
        tag.put("heart", h);
        if (!framed.isEmpty()) tag.putString("framed", framed);
        if (strangerBodyAt != 0) {
            tag.putString("strangerName", strangerName);
            tag.putInt("strangerSkin", strangerSkin);
            tag.putLong("strangerBodyAt", strangerBodyAt);
        }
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
        dr.putFloat("sanity", sanity);
        dr.putLong("breatherUntil", breatherUntil);
        dr.putLong("nextAlert", nextAlert);
        dr.putLong("nextAdaptFade", nextAdaptFade);
        dr.putString("recent", recentScares);
        dr.putIntArray("seconds", new int[] {nightInside, nightOutside, litSeconds, darkSeconds, woodsSeconds, openSeconds, lookAways, stares});
        dr.putInt("announced", countersAnnounced);
        dr.putIntArray("tactics", new int[] {lookBacks, watchedSeconds, fleeLeft, fleeRight, fleeAhead});
        long[] rf = new long[refuges.size()];
        for (int k = 0; k < rf.length; k++) rf[k] = refuges.get(k);
        dr.putLongArray("refuges", rf);
        tag.put("dread", dr);
        CompoundTag tr = new CompoundTag();
        tr.putLong("nextNightmare", nextNightmare);
        tr.putInt("tapes", tapes);
        tr.putLong("nextTape", nextTape);
        tr.putLong("nextTear", nextTear);
        tag.put("trust", tr); // (the name from before: only his timers in it now)
        tag.put("mind", mind.save());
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
        Him.enforceCeiling(this); // (from when he could be won over)
        foughtHim = tag.getInt("foughtHim");
        answeredSigns.clear();
        ListTag signs = tag.getList("answeredSigns", Tag.TAG_STRING);
        for (int i = 0; i < signs.size(); i++) answeredSigns.add(signs.getString(i));
        ending = Ending.byName(tag.getString("ending"));
        endingPartner = tag.getString("endingPartner");
        erasedBackup = tag.contains("erasedBackup") ? tag.getCompound("erasedBackup") : null;
        killedFromMode = tag.getInt("killedFromMode");
        treeBody = tag.hasUUID("treeBody") ? tag.getUUID("treeBody") : null;
        affectionCarry = tag.getFloat("affectionCarry");
        CompoundTag px = tag.getCompound("proxy");
        proxy = px.getBoolean("proxy");
        maskOffered = px.getBoolean("maskOffered");
        nextMaskOffer = px.getLong("nextMaskOffer");
        missionType = px.getString("mission");
        missionTarget = px.getString("target");
        int[] where = px.getIntArray("where");
        missionHasPos = where.length == 3;
        if (missionHasPos) {
            missionX = where[0];
            missionY = where[1];
            missionZ = where[2];
        }
        missionGoal = px.getInt("goal");
        missionProgress = px.getInt("progress");
        missionsDone = px.getInt("done");
        missionDeadline = px.getLong("deadline");
        nextMission = px.getLong("nextMission");
        sickUntil = px.getLong("sickUntil");
        // (from before the sickness had stages: sick is the first one)
        sickStage = px.contains("sickStage") ? px.getInt("sickStage") : sickUntil > 0 ? 1 : 0;
        sickCalmUntil = px.getLong("sickCalm");
        exposure = px.getFloat("exposure");
        lastOffering = px.getLong("lastOffering");
        CompoundTag thirst = px.getCompound("thirst");
        lastBlood = thirst.getLong("last");
        lastDoseWore = thirst.getLong("wore");
        lastToleranceDrop = thirst.getLong("toleranceDrop");
        lastWithdrawalHit = thirst.getLong("withdrawalHit");
        bloodDose = thirst.getInt("dose");
        bloodTolerance = thirst.getInt("tolerance");
        thirstExplained = thirst.getBoolean("explained");
        huntedUntil = px.getLong("huntedUntil");
        nextLostTime = px.getLong("nextLostTime");
        missionStart = px.getLong("missionStart");
        nextProxyTalk = px.getLong("nextTalk");
        missionNotes = px.getInt("notes");
        partner = px.getInt("partner");
        partnerHelped = px.getInt("partnerHelped");
        partnerNext = px.getLong("partnerNext");
        proxyAnger = px.getInt("anger");
        proxyFails = px.getInt("fails");
        proxySavedAt = px.getLong("savedAt");
        questRewardMode = px.getInt("rewardMode");
        nextFavoriteGift = px.getLong("nextFavoriteGift");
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
        nextFraming = tag.getLong("nextFraming");
        nextTrail = tag.getLong("nextTrail");
        dealsMade = tag.getInt("dealsMade");
        dealBlood = tag.getInt("dealBlood");
        dealBody = tag.getBoolean("dealBody");
        peaceUntil = tag.getLong("peaceUntil");
        young = tag.getBoolean("young");
        captured.load(tag.getCompound("captured"));
        nextTonic = tag.getLong("nextTonic");
        CompoundTag h = tag.getCompound("heart");
        int[] hn = h.getIntArray("N");
        long[] ht = h.getLongArray("T");
        if (hn.length == 3 && ht.length == 2) {
            heart = hn[0];
            heartToday = hn[1];
            spared = hn[2];
            heartDay = ht[0];
            nextHeart = ht[1];
        }
        heartLove = h.getBoolean("love");
        heartAsked = h.getBoolean("asked");
        heartRefused = h.getBoolean("refused");
        framed = tag.getString("framed");
        strangerName = tag.getString("strangerName");
        strangerSkin = tag.getInt("strangerSkin");
        strangerBodyAt = tag.getLong("strangerBodyAt");
        habits.clear();
        long[] hk = tag.getLongArray("habitCells");
        int[] hv = tag.getIntArray("habitTimes");
        for (int i = 0; i < Math.min(hk.length, hv.length); i++) habits.put(hk[i], hv[i]);
        nextHabitFade = tag.getLong("nextHabitFade");
        nextHabitWhisper = tag.getLong("nextHabitWhisper");
        CompoundTag dr = tag.getCompound("dread");
        tension = dr.getFloat("tension");
        sanity = dr.contains("sanity") ? dr.getFloat("sanity") : 100f;
        breatherUntil = dr.getLong("breatherUntil");
        nextAlert = dr.getLong("nextAlert");
        nextAdaptFade = dr.getLong("nextAdaptFade");
        recentScares = dr.getString("recent");
        int[] tac = dr.getIntArray("tactics");
        if (tac.length == 5) {
            lookBacks = tac[0]; watchedSeconds = tac[1]; fleeLeft = tac[2]; fleeRight = tac[3]; fleeAhead = tac[4];
        }
        refuges.clear();
        for (long l : dr.getLongArray("refuges")) refuges.add(l);
        int[] sec = dr.getIntArray("seconds");
        if (sec.length == 8) {
            nightInside = sec[0]; nightOutside = sec[1]; litSeconds = sec[2]; darkSeconds = sec[3];
            woodsSeconds = sec[4]; openSeconds = sec[5]; lookAways = sec[6]; stares = sec[7];
        }
        countersAnnounced = dr.getInt("announced");
        CompoundTag tr = tag.getCompound("trust");
        nextNightmare = tr.getLong("nextNightmare");
        tapes = tr.getInt("tapes");
        nextTape = tr.getLong("nextTape");
        nextTear = tr.getLong("nextTear");
        mind.load(tag.getCompound("mind"));
    }

}
