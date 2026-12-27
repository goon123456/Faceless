package com.faceless.haunt;

import com.faceless.config.FacelessConfig;
import com.faceless.registry.ModAttachments;
import com.faceless.village.VillageLife;
import com.faceless.village.VillageRecords;
import com.faceless.village.VillagerSoul;
import com.faceless.village.Villagers;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * His obsession. Of everyone he haunts who isn't his, he fixes on the one who resists him hardest (fought him, ran
 * from his woods, warded their home against him, turned down his mask), one at a time. It grows over weeks of their
 * time in the world: first he only watches and writes; then his proxies are sent to follow them; then he grows
 * jealous of everything they keep close (their pets, the village they live in, the friends they spend their time
 * with, whoever sleeps beside them) and takes it away, by his own hand or his proxies'; and in the end he asks them
 * to come to him. He never harms them himself. They can give in (go to his tree at night with one of his gifts: see
 * Ending.KEPT) or break it (refuse him often enough and his love turns into a hunt to the death).
 *
 * <p>Kept with the world (one record in the overworld); the jobs he hands his proxies are on their missions
 * (see Proxy: STALK, DELIVER_GIFT, KILL_VILLAGE, and KILL_PLAYER for a rival).
 */
public final class Obsession {
    private Obsession() {}

    // ---------------------------------------------------------------- pace (seconds of the beloved's time in the world)

    /** One day of their time in the world (a Minecraft day is twenty minutes). */
    public static final int DAY_S = 1200;
    /** From when he chose them: watching and writing, then followed, then jealous, then possessive, then he asks. */
    public static final int[] STAGE_AT = {0, 4 * DAY_S, 8 * DAY_S, 14 * DAY_S, 21 * DAY_S};
    public static final int NOTICED = 0, WATCHED = 1, JEALOUS = 2, POSSESSIVE = 3, ASKS = 4;
    /** How much resisting it takes before he notices someone at all, and how long they must have been haunted. */
    public static final int RESISTS = 3, DAYS_FIRST = 7;
    /** Refusals that turn his love into a hunt. */
    public static final int BREAKS = 20;
    /** Time near something (seconds) before he takes it: a pet, a village, a friend at each step. */
    public static final int PET_AT = 40 * 60, VILLAGE_AT = 2 * DAY_S, RIVAL_STEP = DAY_S + DAY_S / 2;
    /** Tag on everything he gives: who it was for. */
    public static final String GIFT_TAG = "faceless_gift";

    // ---------------------------------------------------------------- the record

    /** A job for his proxies: what, about whom or where, how much. */
    public record Job(String type, String target, int goal, long made) {}

    public static final class Record extends SavedData {
        @Nullable public UUID beloved;
        public String name = "";
        public long chosenAt, nextChoice, nextLetter, nextGift, nextPetKill, nextCull, askedAt, nextDecorate;
        public int attention, refusals;
        public boolean asked;
        @Nullable public BlockPos tree;
        /** Rivals: time spent with the beloved, and how far it has gone (0-3). */
        public final Map<UUID, int[]> rivals = new HashMap<>();
        /** Time each of their pets has spent at their side. */
        public final Map<UUID, Integer> pets = new HashMap<>();
        @Nullable public UUID doomedPet;
        /** Time spent in each village (by its middle, roughly). */
        public final Map<Long, Integer> villages = new HashMap<>();
        /** Villages he has ordered emptied: middle -> how many are left to go. */
        public final Map<Long, Integer> culls = new HashMap<>();
        public final List<Job> jobs = new ArrayList<>();
        /** What he took from them, to give back as a gift (a pet's name, a villager's...). */
        public final List<String> remains = new ArrayList<>();

        static final Factory<Record> FACTORY = new Factory<>(Record::new, Record::load, null);

        static Record load(CompoundTag t, HolderLookup.Provider p) {
            Record r = new Record();
            if (t.hasUUID("beloved")) r.beloved = t.getUUID("beloved");
            r.name = t.getString("name");
            r.chosenAt = t.getLong("chosenAt");
            r.nextChoice = t.getLong("nextChoice");
            r.nextLetter = t.getLong("nextLetter");
            r.nextGift = t.getLong("nextGift");
            r.nextPetKill = t.getLong("nextPetKill");
            r.nextCull = t.getLong("nextCull");
            r.askedAt = t.getLong("askedAt");
            r.nextDecorate = t.getLong("nextDecorate");
            r.attention = t.getInt("attention");
            r.refusals = t.getInt("refusals");
            r.asked = t.getBoolean("asked");
            if (t.contains("tree")) r.tree = BlockPos.of(t.getLong("tree"));
            for (Tag e : t.getList("rivals", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) e;
                r.rivals.put(c.getUUID("id"), new int[] {c.getInt("time"), c.getInt("level"), c.getInt("since")});
            }
            for (Tag e : t.getList("pets", Tag.TAG_COMPOUND)) r.pets.put(((CompoundTag) e).getUUID("id"), ((CompoundTag) e).getInt("time"));
            if (t.hasUUID("doomed")) r.doomedPet = t.getUUID("doomed");
            for (Tag e : t.getList("villages", Tag.TAG_COMPOUND)) r.villages.put(((CompoundTag) e).getLong("at"), ((CompoundTag) e).getInt("time"));
            for (Tag e : t.getList("culls", Tag.TAG_COMPOUND)) r.culls.put(((CompoundTag) e).getLong("at"), ((CompoundTag) e).getInt("left"));
            for (Tag e : t.getList("jobs", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) e;
                r.jobs.add(new Job(c.getString("type"), c.getString("target"), c.getInt("goal"), c.getLong("made")));
            }
            for (Tag e : t.getList("remains", Tag.TAG_STRING)) r.remains.add(e.getAsString());
            return r;
        }

        @Override
        public CompoundTag save(CompoundTag t, HolderLookup.Provider p) {
            if (beloved != null) t.putUUID("beloved", beloved);
            t.putString("name", name);
            t.putLong("chosenAt", chosenAt);
            t.putLong("nextChoice", nextChoice);
            t.putLong("nextLetter", nextLetter);
            t.putLong("nextGift", nextGift);
            t.putLong("nextPetKill", nextPetKill);
            t.putLong("nextCull", nextCull);
            t.putLong("askedAt", askedAt);
            t.putLong("nextDecorate", nextDecorate);
            t.putInt("attention", attention);
            t.putInt("refusals", refusals);
            t.putBoolean("asked", asked);
            if (tree != null) t.putLong("tree", tree.asLong());
            ListTag rv = new ListTag();
            rivals.forEach((id, v) -> {
                CompoundTag c = new CompoundTag();
                c.putUUID("id", id);
                c.putInt("time", v[0]);
                c.putInt("level", v[1]);
                c.putInt("since", v[2]);
                rv.add(c);
            });
            t.put("rivals", rv);
            ListTag pt = new ListTag();
            pets.forEach((id, s) -> {
                CompoundTag c = new CompoundTag();
                c.putUUID("id", id);
                c.putInt("time", s);
                pt.add(c);
            });
            t.put("pets", pt);
            if (doomedPet != null) t.putUUID("doomed", doomedPet);
            ListTag vl = new ListTag();
            villages.forEach((at, s) -> {
                CompoundTag c = new CompoundTag();
                c.putLong("at", at);
                c.putInt("time", s);
                vl.add(c);
            });
            t.put("villages", vl);
            ListTag cl = new ListTag();
            culls.forEach((at, left) -> {
                CompoundTag c = new CompoundTag();
                c.putLong("at", at);
                c.putInt("left", left);
                cl.add(c);
            });
            t.put("culls", cl);
            ListTag jl = new ListTag();
            for (Job j : jobs) {
                CompoundTag c = new CompoundTag();
                c.putString("type", j.type());
                c.putString("target", j.target());
                c.putInt("goal", j.goal());
                c.putLong("made", j.made());
                jl.add(c);
            }
            t.put("jobs", jl);
            ListTag rm = new ListTag();
            for (String s : remains) rm.add(net.minecraft.nbt.StringTag.valueOf(s));
            t.put("remains", rm);
            return t;
        }

        /** How far it has gone: NOTICED .. ASKS. */
        public int stage() {
            int s = 0;
            for (int i = 0; i < STAGE_AT.length; i++) if (attention >= STAGE_AT[i]) s = i;
            return s;
        }

        void clear(long now) {
            beloved = null;
            name = "";
            attention = refusals = 0;
            asked = false;
            tree = null;
            rivals.clear();
            pets.clear();
            doomedPet = null;
            villages.clear();
            culls.clear();
            jobs.clear();
            remains.clear();
            nextChoice = now + 7 * 24000L; // (a week before he fixes on anyone else)
            setDirty();
        }
    }

    public static Record get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(Record.FACTORY, "ambientwoods_obsession");
    }

    public static boolean enabled() {
        return FacelessConfig.romance();
    }

    /** Is this the one he's obsessed with (so he'll never harm them himself)? */
    public static boolean isBeloved(ServerPlayer p) {
        return enabled() && p.getUUID().equals(get(p.getServer()).beloved);
    }

    /** He won't harm them: they're his. */
    public static boolean spares(ServerPlayer p) {
        return isBeloved(p) || HisHeart.spares(p.getData(ModAttachments.HAUNT));
    }

    // ---------------------------------------------------------------- who he picks

    /** How hard someone has resisted him: fought him, escaped his woods, warded their home, refused his mask, made him hate them. */
    public static int resistance(ServerPlayer p, HauntData d) {
        int score = d.foughtHim * 3 + d.escapes * 2 + Math.min(6, com.faceless.world.Wards.owned(p.serverLevel(), p.getUUID()));
        if (d.maskOffered && !d.proxy) score += 3;
        if (d.affection < 0) score += Math.min(4, -d.affection / 20);
        return score;
    }

    static boolean candidate(ServerPlayer p, HauntData d, long now) {
        return !p.isSpectator() && !d.young && d.heart < HisHeart.SPARES && !d.proxy && d.ending == Ending.NONE && !d.forest.active && !HimMode.active(p)
                && (d.daysHaunted(now) >= DAYS_FIRST || d.stageOverride >= 3 || FacelessConfig.pace() > 1 && d.storyDays(now) >= DAYS_FIRST) && p.level().dimension() == Level.OVERWORLD;
    }

    private static void choose(MinecraftServer server, Record r, long now) {
        if (now < r.nextChoice) return;
        r.nextChoice = now + 2400;
        ServerPlayer best = null;
        int most = RESISTS - 1;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            HauntData d = p.getData(ModAttachments.HAUNT);
            if (!candidate(p, d, now)) continue;
            int s = resistance(p, d);
            if (s > most) {
                most = s;
                best = p;
            }
        }
        if (best != null) choose(best, now);
    }

    /** He fixes on this one (an admin, or the one who resisted most). */
    public static void choose(ServerPlayer p, long now) {
        Record r = get(p.getServer());
        r.clear(now);
        r.beloved = p.getUUID();
        r.name = p.getGameProfile().getName();
        r.chosenAt = now;
        r.nextLetter = now + 24000L / 2;
        r.nextGift = now + 24000L * 3;
        r.nextDecorate = now + 24000L * 2;
        r.setDirty();
    }

    // ---------------------------------------------------------------- every second

    public static void onServerTick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        ServerLevel level = server.overworld();
        long now = level.getGameTime();
        if (now % 20 != 0) return;
        Record r = get(server);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) p.getData(ModAttachments.HAUNT).beloved = enabled() && p.getUUID().equals(r.beloved);
        if (!enabled()) return;
        if (r.beloved == null) {
            choose(server, r, now);
            return;
        }
        ServerPlayer b = server.getPlayerList().getPlayer(r.beloved);
        // villages he ordered emptied go on being emptied, whether they're here or not
        if (now % 200 == 0) cull(server, r, now);
        if (b == null) return;
        HauntData d = b.getData(ModAttachments.HAUNT);
        // (theirs now, or his: it's over)
        if (d.proxy || d.ending != Ending.NONE) {
            r.clear(now);
            return;
        }
        if (b.isSpectator() || b.level().dimension() != Level.OVERWORLD) return;
        int before = r.stage();
        r.attention += FacelessConfig.pace() > 1 ? 20 : 1; // (fast-forward: weeks in about twenty minutes)
        int stage = r.stage();
        if (stage != before) onStage(b, r, stage, now);
        if (r.attention % 60 == 0) r.setDirty();

        if (now >= r.nextLetter) letter(b, r, stage, now);
        if (stage >= WATCHED) watchers(b, r, now);
        if (stage >= JEALOUS) {
            if (now % 400 == 0) pets(b, r, now);
            if (now % 400 == 0) village(b, r, now);
            rivals(b, r, stage, now);
            if (now >= r.nextGift) gift(b, r, now);
        }
        if (stage >= ASKS) asking(b, r, now);
        if (now % 40 == 0) offerings(b, r, now);
        if (stage >= WATCHED && now >= r.nextDecorate) decorate(b, r, now);
        if (now % 600 == 0) expireJobs(b, r, now);
    }

    private static void onStage(ServerPlayer b, Record r, int stage, long now) {
        r.setDirty();
        switch (stage) {
            case WATCHED -> Correspondence.later(b, 200, p -> Him.whisper(p, "i've had them follow you. don't be frightened. they won't touch you."));
            case JEALOUS -> Correspondence.later(b, 200, p -> Him.whisper(p, "you give so much of yourself away. to animals. to people who don't see you."));
            case POSSESSIVE -> Correspondence.later(b, 200, p -> Him.whisper(p, "no one else. do you understand. no one else."));
            case ASKS -> ask(b, r, now);
            default -> {}
        }
    }

    // ---------------------------------------------------------------- his letters

    private static final String[][] LETTERS = {
            {"i watched you sleep. you turn to the wall. you shouldn't. i'm never there.",
             "you were by the water today. you didn't see me. i was close enough to hear you breathe.",
             "they say you're difficult. i think you're the only one who's ever looked back."},
            {"the ones in my mask are watching over you now. if you see them, wave. they'll tell me.",
             "you walked further today than you have all week. i noticed. i always notice.",
             "everyone else runs. you burn things and stay. i've never wanted anything before."},
            {"you were happy with that animal. i was not.",
             "you spend your nights with people who will forget you. i won't.",
             "i don't like how they look at you. i'm going to do something about it."},
            {"there is nothing left you need but me. i've been making sure of it.",
             "every one of them was in the way. you'll see that, in time.",
             "you're angry. good. you're thinking of me."},
            {"come to my tree. bring what i gave you. stand there until i come.",
             "i've waited longer for you than for anything. come to my tree at night.",
             "you can keep running. or you can come to me, and it all stops."},
    };

    private static void letter(ServerPlayer b, Record r, int stage, long now) {
        RandomSource rand = b.getRandom();
        r.nextLetter = now + 24000L * (2 + rand.nextInt(2)) * Math.max(1, FacelessConfig.rarity() / 2);
        r.setDirty();
        String fallback = LETTERS[stage][rand.nextInt(LETTERS[stage].length)];
        String brief = "Write them a short, unsettling love letter (2-4 sentences, all lowercase). You are obsessed with them, possessive and "
                + "tender in a way that is frightening, never sexual. " + switch (stage) {
                    case NOTICED -> "You have only started watching them; say something you saw them do.";
                    case WATCHED -> "Your masked proxies follow them now on your orders; say so, gently.";
                    case JEALOUS -> "You are jealous of the animals and people they keep close, and hint that you'll take them away.";
                    case POSSESSIVE -> "You have been killing what they love so there is only you; you are not sorry.";
                    default -> "Ask them to come to your tree at night and bring one of your gifts.";
                };
        com.faceless.ai.FacelessAI.compose(b, com.faceless.ai.FacelessAI.Channel.NOTE, brief, () -> fallback,
                text -> leaveByBed(b, book(text, "for you"), true));
    }

    static ItemStack book(String text, String title) {
        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        List<Filterable<Component>> pages = new ArrayList<>();
        for (String page : Him.splitPages(text, 220)) pages.add(Filterable.passThrough(Component.literal(page)));
        book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough(title), " ", 0, pages, true));
        book.set(DataComponents.CUSTOM_NAME, Component.literal(" " + title).withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC));
        return book;
    }

    /** Left by their bed while they weren't looking (or in their pocket, if it can't be). {@code quiet}: no music box. */
    static void leaveByBed(ServerPlayer b, ItemStack stack, boolean quiet) {
        ServerLevel level = b.getServer().overworld();
        BlockPos home = PageManager.home(b);
        if (level.isLoaded(home) && !Torment.isInView(b, Vec3.atCenterOf(home)) && b.level() == level) {
            ItemEntity item = new ItemEntity(level, home.getX() + 0.5, home.getY() + 0.7, home.getZ() + 0.5, stack);
            item.setDeltaMovement(Vec3.ZERO);
            item.setUnlimitedLifetime();
            level.addFreshEntity(item);
            if (!quiet) Him.musicBox(b, Vec3.atCenterOf(home));
        } else if (!b.getInventory().add(stack)) {
            b.drop(stack, false);
        }
    }

    // ---------------------------------------------------------------- his gifts

    /** One of his gifts for them: something of what he took, withered flowers, something useful, or something about them. */
    public static List<ItemStack> giftFor(ServerPlayer b, Record r) {
        RandomSource rand = b.getRandom();
        List<ItemStack> out = new ArrayList<>();
        int kind = !r.remains.isEmpty() && rand.nextInt(2) == 0 ? 0 : 1 + rand.nextInt(3);
        switch (kind) {
            case 0 -> {
                String what = r.remains.remove(0);
                r.setDirty();
                if (what.startsWith("player:")) {
                    // what's left of someone who was in the way
                    ItemStack head = new ItemStack(Items.PLAYER_HEAD);
                    String who = what.substring(7);
                    head.set(DataComponents.PROFILE, new ResolvableProfile(new com.mojang.authlib.GameProfile(Util.nilUuid(), who)));
                    out.add(named(head, who + ". they won't bother you now."));
                } else if (what.startsWith("villager:")) {
                    out.add(named(new ItemStack(Items.EMERALD), what.substring(9) + " won't be trading any more."));
                    out.add(named(new ItemStack(Items.BONE, 2), "the rest"));
                } else {
                    ItemStack tag = new ItemStack(Items.NAME_TAG);
                    tag.set(DataComponents.CUSTOM_NAME, Component.literal(what));
                    out.add(tag);
                    out.add(named(new ItemStack(Items.BONE), "it looked at you the way i do."));
                }
            }
            case 1 -> {
                out.add(named(new ItemStack(Items.WITHER_ROSE, 3 + rand.nextInt(4)), "for you"));
                out.add(named(new ItemStack(Items.DEAD_BUSH, 2), "they were alive when i picked them"));
            }
            case 2 -> {
                switch (rand.nextInt(4)) {
                    case 0 -> out.add(named(new ItemStack(Items.DIAMOND, 3 + rand.nextInt(4)), "you deserve better than what you have"));
                    case 1 -> out.add(named(new ItemStack(Items.GOLDEN_APPLE, 2), "eat. i need you well."));
                    case 2 -> out.add(named(new ItemStack(Items.ENCHANTED_GOLDEN_APPLE), "so nothing takes you before i do"));
                    default -> out.add(named(new ItemStack(Items.TOTEM_OF_UNDYING), "you don't get to die. not without me."));
                }
            }
            default -> {
                HauntData d = b.getData(ModAttachments.HAUNT);
                BlockPos home = PageManager.home(b);
                StringBuilder s = new StringBuilder();
                s.append("things i know about you:\n\n");
                s.append("you sleep at ").append(home.getX()).append(" ").append(home.getY()).append(" ").append(home.getZ()).append(".\n");
                int deaths = b.getStats().getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.DEATHS));
                s.append(deaths == 0 ? "you've never died. good.\n" : "you've died " + deaths + " time" + (deaths == 1 ? "" : "s") + ". i was there for some of them.\n");
                if (!r.rivals.isEmpty()) {
                    ServerPlayer rival = null;
                    for (UUID id : r.rivals.keySet()) if ((rival = b.getServer().getPlayerList().getPlayer(id)) != null) break;
                    if (rival != null) s.append("you spend too long with ").append(rival.getGameProfile().getName()).append(".\n");
                }
                s.append(d.escapes > 0 ? "you got out of my woods " + d.escapes + " time" + (d.escapes == 1 ? "" : "s") + ". i let you.\n" : "");
                s.append("\ni have more pages of you than this.");
                out.add(book(s.toString(), "you"));
            }
        }
        for (ItemStack s : out) tag(s, b.getUUID());
        return out;
    }

    private static ItemStack named(ItemStack s, String name) {
        s.set(DataComponents.CUSTOM_NAME, Component.literal(" " + name).withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC));
        return s;
    }

    /** Marks a gift as his, for this person (so he knows it when they bring it to his tree, or throw it away). */
    public static void tag(ItemStack s, UUID forWhom) {
        CompoundTag t = s.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        t.putString(GIFT_TAG, forWhom.toString());
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
    }

    @Nullable
    public static UUID giftFor(ItemStack s) {
        CustomData data = s.get(DataComponents.CUSTOM_DATA);
        if (data == null || !data.contains(GIFT_TAG)) return null;
        try {
            return UUID.fromString(data.copyTag().getString(GIFT_TAG));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** A gift is due: a proxy is sent with it, or (with nobody to send) it's simply there by their bed one morning. */
    private static void gift(ServerPlayer b, Record r, long now) {
        r.nextGift = now + 24000L * (2 + b.getRandom().nextInt(3)) * Math.max(1, FacelessConfig.rarity() / 2);
        r.setDirty();
        if (hasJob(r, "DELIVER_GIFT")) return;
        r.jobs.add(new Job("DELIVER_GIFT", r.name, 1, now));
    }

    // ---------------------------------------------------------------- he decorates their home

    /**
     * While they're away (and their home is loaded: someone else is near it, or they're not far), he dresses it for
     * them: candles on the floor round their bed, dead brush and lilies of the valley outside, as for a grave. Only ever into empty air,
     * on something they can stand on; nothing of theirs is moved or replaced.
     */
    private static void decorate(ServerPlayer b, Record r, long now) {
        ServerLevel level = b.getServer().overworld();
        BlockPos home = PageManager.home(b);
        if (b.level() == level && b.blockPosition().distSqr(home) < 48 * 48 || !level.isLoaded(home)) return;
        r.nextDecorate = now + 24000L * (2 + b.getRandom().nextInt(2));
        r.setDirty();
        RandomSource rand = b.getRandom();
        int candles = 0, roses = 0;
        for (int i = 0; i < 200 && (candles < 4 || roses < 5); i++) {
            int x = home.getX() + rand.nextInt(15) - 7, z = home.getZ() + rand.nextInt(15) - 7;
            // (outside: on the ground under the open sky; inside: anywhere about the bed's own height)
            BlockPos at = rand.nextBoolean() ? new BlockPos(x, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z), z)
                    : new BlockPos(x, home.getY() + rand.nextInt(3) - 1, z);
            if (!level.isLoaded(at) || !level.getBlockState(at).isAir() || Villagers.watched(level, at)) continue;
            BlockPos under = at.below();
            boolean indoors = !level.canSeeSky(at);
            if (indoors && candles < 4 && at.distSqr(home) < 5 * 5 && level.getBlockState(under).isFaceSturdy(level, under, net.minecraft.core.Direction.UP)) {
                var candle = net.minecraft.world.level.block.Blocks.BLACK_CANDLE.defaultBlockState()
                        .setValue(net.minecraft.world.level.block.CandleBlock.CANDLES, 1 + rand.nextInt(3))
                        .setValue(net.minecraft.world.level.block.CandleBlock.LIT, true);
                if (candle.canSurvive(level, at)) {
                    level.setBlock(at, candle, 3);
                    candles++;
                }
            } else if (!indoors && roses < 5) {
                // (dead brush and lilies of the valley, for a grave: not his wither roses, which would hurt them, and he never does)
                var rose = (rand.nextInt(3) == 0 ? net.minecraft.world.level.block.Blocks.LILY_OF_THE_VALLEY : net.minecraft.world.level.block.Blocks.DEAD_BUSH).defaultBlockState();
                if (rose.canSurvive(level, at)) {
                    level.setBlock(at, rose, 3);
                    roses++;
                }
            }
        }
        if (candles + roses > 0) {
            leaveByBed(b, book("i made it nicer for you. you'll see when you're home.", "home"), true);
        }
    }

    // ---------------------------------------------------------------- what they leave at his tree

    /**
     * Something they've put down at one of his trees, for him: he takes it when nobody's looking, and it tells him
     * something. Flowers or food soothe him; something precious, or meat and bone, please him (and he gives back
     * sooner); something to hurt him or keep him out (a weapon, fire, light, salt, incense, a charm) insults him. His
     * own gifts brought back are for giving in (see asking), not this.
     */
    private static void offerings(ServerPlayer b, Record r, long now) {
        ServerLevel level = b.serverLevel();
        BlockPos tree = r.tree != null ? r.tree : com.faceless.world.SpindlyTrees.nearest(level, b.blockPosition(), 48);
        if (tree == null || b.blockPosition().distSqr(tree) > 48 * 48) return;
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, new AABB(tree).inflate(5, 4, 5),
                i -> i.getOwner() == b && giftFor(i.getItem()) == null && i.getAge() > 60)) {
            if (Torment.isInView(b, item.position())) continue; // (he takes it while they're not looking)
            ItemStack s = item.getItem();
            item.discard();
            Feeling f = feeling(s);
            switch (f) {
                case SOOTHED -> {
                    r.refusals = Math.max(0, r.refusals - 2);
                    r.nextLetter = Math.min(r.nextLetter, now + 2400);
                    Him.whisper(b, "you brought me something.");
                }
                case PLEASED -> {
                    r.refusals = Math.max(0, r.refusals - 3);
                    r.nextGift = Math.min(r.nextGift, now + 1200);
                    Him.whisper(b, "you understand me. i'll give you something back.");
                }
                case INSULTED -> {
                    Him.whisper(b, "you'd bring that to me. here.");
                    refuse(b, 2);
                }
                default -> Him.whisper(b, "...i'll keep it.");
            }
            r.setDirty();
            return; // (one a visit)
        }
    }

    public enum Feeling { SOOTHED, PLEASED, INSULTED, KEPT }

    /** What an offering means to him. */
    public static Feeling feeling(ItemStack s) {
        var item = s.getItem();
        if (s.is(net.minecraft.tags.ItemTags.SWORDS) || s.is(net.minecraft.tags.ItemTags.AXES) || item == Items.BOW || item == Items.CROSSBOW
                || item == Items.TORCH || item == Items.LANTERN || item == Items.SOUL_TORCH || item == Items.FLINT_AND_STEEL || item == Items.FIRE_CHARGE
                || item == Items.TNT || item instanceof net.minecraft.world.item.BlockItem bi && com.faceless.world.Wards.is(bi.getBlock().defaultBlockState())) {
            return Feeling.INSULTED;
        }
        if (item == Items.DIAMOND || item == Items.EMERALD || item == Items.GOLD_INGOT || item == Items.NETHERITE_INGOT || item == Items.TOTEM_OF_UNDYING
                || item == Items.BONE || item == Items.ROTTEN_FLESH || item == Items.SKELETON_SKULL || item == Items.PLAYER_HEAD
                || s.is(net.minecraft.tags.ItemTags.MEAT)) {
            return Feeling.PLEASED;
        }
        if (s.is(net.minecraft.tags.ItemTags.FLOWERS) || s.has(DataComponents.FOOD)) return Feeling.SOOTHED;
        return Feeling.KEPT;
    }

    // ---------------------------------------------------------------- watched: his proxies follow them

    /** His villagers, one a night, stand watching them from the edge of things, never coming closer. */
    private static final Map<UUID, Long> WATCHING = new HashMap<>();

    public static boolean watching(Villager v) {
        return WATCHING.containsKey(v.getUUID());
    }

    private static void watchers(ServerPlayer b, Record r, long now) {
        ServerLevel level = b.serverLevel();
        // a player proxy, sometimes, every couple of days
        // (a player proxy, now and then: every couple of days or so)
        if (now % 2400 == 0 && b.getRandom().nextInt(18) == 0 && !hasJob(r, "STALK")) r.jobs.add(new Job("STALK", r.name, 0, now));
        boolean night = Villagers.night(level);
        // the one watching now: it stays where they can see it, never closer; at dawn, it goes home
        for (var it = WATCHING.entrySet().iterator(); it.hasNext();) {
            var e = it.next();
            if (!(level.getEntity(e.getKey()) instanceof Villager v) || !v.isAlive() || !night || now > e.getValue()) {
                it.remove();
                continue;
            }
            double dist = v.distanceTo(b);
            v.getNavigation().stop();
            v.getLookControl().setLookAt(b, 30f, 30f);
            if ((dist > 40 || dist < 10) && !Torment.isInView(b, v.position()) && !Villagers.watched(level, v.blockPosition())) {
                BlockPos to = edgeNear(level, b, 16, 26);
                if (to != null) v.teleportTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5);
            }
        }
        if (!night || !WATCHING.isEmpty() || now % 200 != 0 || b.getRandom().nextInt(3) != 0) return;
        Villager v = recruit(level, b);
        if (v == null) return;
        BlockPos to = edgeNear(level, b, 16, 26);
        if (to == null || Villagers.watched(level, v.blockPosition())) return;
        VillagerSoul s = Villagers.soul(v);
        if (s.dayPos == null) s.dayPos = v.blockPosition();
        if (v.isSleeping()) v.stopSleeping();
        v.teleportTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5);
        VillageLife.mask(v, true);
        s.masked = true;
        WATCHING.put(v.getUUID(), now + 24000L / 3);
    }

    /** One of his villagers near them (or, failing that, one he makes his: there's always someone who'll take the mask). */
    @Nullable
    private static Villager recruit(ServerLevel level, ServerPlayer b) {
        Villager plain = null;
        for (Villager v : level.getEntitiesOfClass(Villager.class, b.getBoundingBox().inflate(128), v -> !v.isBaby() && v.isAlive())) {
            if (v.isTrading() || Backstab.inScene(v)) continue;
            VillagerSoul s = Villagers.soul(v);
            if (s.his()) return v;
            if (plain == null) plain = v;
        }
        if (plain == null) return null;
        Villagers.soul(plain).kind = VillagerSoul.HIS;
        return plain;
    }

    /** Somewhere open, standing room, between {@code near} and {@code far} blocks from them, out of their sight. */
    @Nullable
    static BlockPos edgeNear(ServerLevel level, ServerPlayer b, int near, int far) {
        RandomSource rand = b.getRandom();
        for (int i = 0; i < 24; i++) {
            double a = rand.nextDouble() * Math.PI * 2, d = near + rand.nextDouble() * (far - near);
            int x = (int) Math.floor(b.getX() + Math.cos(a) * d), z = (int) Math.floor(b.getZ() + Math.sin(a) * d);
            BlockPos at = new BlockPos(x, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
            if (!level.isLoaded(at) || !level.getBlockState(at).isAir() || !level.getBlockState(at.above()).isAir()) continue;
            if (!level.getBlockState(at.below()).isSolid() || Torment.isInView(b, Vec3.atCenterOf(at))) continue;
            return at;
        }
        return null;
    }

    // ---------------------------------------------------------------- jealous: pets

    private static void pets(ServerPlayer b, Record r, long now) {
        ServerLevel level = b.serverLevel();
        AABB near = b.getBoundingBox().inflate(10);
        for (Mob m : level.getEntitiesOfClass(Mob.class, near, m -> m instanceof OwnableEntity o && b.getUUID().equals(o.getOwnerUUID()) && m.isAlive())) {
            int t = r.pets.merge(m.getUUID(), 20, Integer::sum);
            if (t >= PET_AT && r.doomedPet == null && now >= r.nextPetKill) {
                r.doomedPet = m.getUUID();
                r.setDirty();
            }
        }
        if (r.doomedPet == null || !level.isNight()) return;
        if (!(level.getEntity(r.doomedPet) instanceof Mob pet) || !pet.isAlive()) return;
        // not while anyone could see it happen
        for (ServerPlayer p : level.players()) if (p.distanceTo(pet) < 48 && Torment.isInView(p, pet.position().add(0, 0.5, 0))) return;
        String name = pet.hasCustomName() ? pet.getCustomName().getString() : pet.getType().getDescription().getString().toLowerCase(Locale.ROOT);
        killQuietly(pet);
        r.remains.add(name);
        r.pets.remove(pet.getUUID());
        r.doomedPet = null;
        r.nextPetKill = now + 24000L * 3;
        r.setDirty();
        Correspondence.later(b, 600, p -> Him.whisper(p, "it looked at you the way i look at you."));
    }

    static void killQuietly(LivingEntity e) {
        ServerLevel level = (ServerLevel) e.level();
        var torn = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(Butcher.TORN);
        e.invulnerableTime = 0;
        e.hurt(new DamageSource(torn), Float.MAX_VALUE);
        if (e.isAlive()) e.kill();
    }

    // ---------------------------------------------------------------- jealous: the village they live in

    private static void village(ServerPlayer b, Record r, long now) {
        ServerLevel level = b.serverLevel();
        if (!level.isCloseToVillage(b.blockPosition(), 2)) return;
        List<Villager> folk = level.getEntitiesOfClass(Villager.class, b.getBoundingBox().inflate(48), v -> !Villagers.soul(v).his());
        if (folk.size() < 3) return;
        BlockPos mid = Villagers.center(folk.get(0));
        long key = BlockPos.asLong(mid.getX() >> 6 << 6, 0, mid.getZ() >> 6 << 6);
        int t = r.villages.merge(key, 20, Integer::sum);
        r.setDirty();
        if (t < VILLAGE_AT || r.culls.containsKey(mid.asLong()) || now < r.nextCull || r.stage() < POSSESSIVE && t < VILLAGE_AT * 2) return;
        // they're everything you have time for: they go. all of them.
        int count = level.getEntitiesOfClass(Villager.class, new AABB(mid).inflate(64), v -> !Villagers.soul(v).his()).size();
        r.culls.put(mid.asLong(), Math.min(16, count));
        r.villages.put(key, 0);
        r.nextCull = now + 24000L * 4;
        r.jobs.add(new Job("KILL_VILLAGE", mid.getX() + " " + mid.getY() + " " + mid.getZ(), Math.min(16, count), now));
        Correspondence.later(b, 400, p -> Him.whisper(p, "they're always talking to you. they won't be."));
    }

    /**
     * Villages he's ordered emptied, with no proxy of his doing it: his own villagers there do it, at night, one at a
     * time, the knife from behind; or, if he has none there, he takes them himself, one by one, when nobody's looking.
     */
    private static void cull(MinecraftServer server, Record r, long now) {
        if (r.culls.isEmpty()) return;
        ServerLevel level = server.overworld();
        if (!level.isNight()) return;
        for (var e : new ArrayList<>(r.culls.entrySet())) {
            BlockPos mid = BlockPos.of(e.getKey());
            if (!level.isLoaded(mid)) continue;
            // (a proxy of his has it in hand)
            if (proxyOnIt(server, mid)) continue;
            if (level.getRandom().nextInt(3) != 0) continue;
            List<Villager> left = level.getEntitiesOfClass(Villager.class, new AABB(mid).inflate(64), v -> v.isAlive() && !Villagers.soul(v).his() && !v.isBaby());
            if (left.isEmpty() || e.getValue() <= 0) {
                r.culls.remove(e.getKey());
                r.setDirty();
                continue;
            }
            Villager victim = null;
            for (Villager v : left) if (!Villagers.watched(level, v.blockPosition())) victim = v;
            if (victim == null) continue;
            Villager his = null;
            for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(mid).inflate(80), v -> Villagers.soul(v).his() && v.isAlive())) his = v;
            String name = Villagers.soul(victim).name;
            if (his != null && !Backstab.inScene(his) && Backstab.start(his, victim, true) == null) {
                // (the knife: the same scene a proxy's backstab is)
            } else {
                VillageRecords.get(server).addMissing(new VillageRecords.Missing(name, Villagers.jobWord(victim), mid, now));
                killQuietly(victim);
            }
            r.remains.add("villager:" + name);
            r.culls.put(e.getKey(), e.getValue() - 1);
            r.setDirty();
        }
    }

    private static boolean proxyOnIt(MinecraftServer server, BlockPos mid) {
        String where = mid.getX() + " " + mid.getY() + " " + mid.getZ();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            HauntData d = p.getData(ModAttachments.HAUNT);
            if (d.proxy && "KILL_VILLAGE".equals(d.missionType) && where.equals(d.missionTarget)) return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- jealous: the people they spend their time with

    private static void rivals(ServerPlayer b, Record r, int stage, long now) {
        for (ServerPlayer o : b.serverLevel().players()) {
            if (o == b || o.isSpectator() || o.getData(ModAttachments.HAUNT).proxy || o.distanceTo(b) > 12) continue;
            jealous(b, r, o, 1, stage, now);
        }
    }

    /** {@code o} has had {@code seconds} more of their time. At each step of it, worse. */
    public static void jealous(ServerPlayer b, Record r, ServerPlayer o, int seconds, int stage, long now) {
        int[] v = r.rivals.computeIfAbsent(o.getUUID(), k -> new int[3]);
        v[0] += seconds;
        int level = Math.min(3, v[0] / RIVAL_STEP);
        if (level == 3 && stage < POSSESSIVE) level = 2; // (not to the death, not yet)
        if (level <= v[1]) return;
        v[1] = level;
        r.setDirty();
        String them = b.getGameProfile().getName();
        switch (level) {
            case 1 -> {
                Him.whisper(o, "stay away from " + them + ".");
                Him.add(o, -15, null);
                HauntManager.spawnSighting(o, Math.max(2, o.getData(ModAttachments.HAUNT).stage(now)), true);
            }
            case 2 -> {
                Him.whisper(o, "i told you. now they're watching you.");
                r.jobs.add(new Job("STALK", o.getGameProfile().getName(), 0, now));
                leaveByBed(o, book("you keep taking what's mine. " + them + " is mine. i won't ask again.", "mine"), true);
            }
            case 3 -> {
                Him.whisper(o, them + " was never yours.");
                v[2] = (int) (now / 20);
                r.jobs.add(new Job("KILL_PLAYER", o.getGameProfile().getName(), 1, now));
            }
            default -> {}
        }
    }

    /** A rival he wanted dead has died: marked, after; and back to the start of it (he still remembers). */
    public static void onDeath(net.neoforged.neoforge.event.entity.living.LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer dead) || !enabled()) return;
        Record r = get(dead.getServer());
        int[] v = r.rivals.get(dead.getUUID());
        if (v == null || v[1] < 3) return;
        v[0] = RIVAL_STEP;
        v[1] = 1;
        r.remains.add("player:" + dead.getGameProfile().getName());
        r.jobs.removeIf(j -> j.type().equals("KILL_PLAYER") && j.target().equals(dead.getGameProfile().getName()));
        r.setDirty();
        Him.set(dead, -100); // (his enemy, now and after)
    }

    // ---------------------------------------------------------------- sleeping beside someone; talking to others

    public static void onWake(net.neoforged.neoforge.event.entity.player.PlayerWakeUpEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer b) || !isBeloved(b)) return;
        Record r = get(b.getServer());
        if (r.stage() < JEALOUS) return;
        long now = b.getServer().overworld().getGameTime();
        ServerLevel level = b.serverLevel();
        // another player who slept beside them: a long way along, all at once
        for (ServerPlayer o : level.players()) {
            if (o != b && !o.getData(ModAttachments.HAUNT).proxy && o.distanceTo(b) < 8) jealous(b, r, o, RIVAL_STEP, r.stage(), now);
        }
        // a villager who slept beside them: gone in the night, in pieces
        for (Villager v : level.getEntitiesOfClass(Villager.class, b.getBoundingBox().inflate(8), v -> v.isSleeping() && !Villagers.soul(v).his())) {
            r.remains.add("villager:" + Villagers.soul(v).name);
            killQuietly(v);
            Correspondence.later(b, 60, p -> Him.whisper(p, "you shouldn't sleep so close to them."));
            r.setDirty();
            break;
        }
    }

    public static void onChat(net.neoforged.neoforge.event.ServerChatEvent event) {
        ServerPlayer b = event.getPlayer();
        if (!isBeloved(b)) return;
        Record r = get(b.getServer());
        long now = b.getServer().overworld().getGameTime();
        String msg = event.getRawText().toLowerCase(Locale.ROOT);
        // telling him no
        if (msg.matches(".*\\b(go away|leave me alone|i hate you|never|no one wants you|get away from me|stop following me)\\b.*")) refuse(b, 1);
        if (r.stage() < JEALOUS) return;
        for (ServerPlayer o : b.serverLevel().players()) {
            if (o == b || o.getData(ModAttachments.HAUNT).proxy) continue;
            boolean named = msg.contains(o.getGameProfile().getName().toLowerCase(Locale.ROOT));
            if (named || o.distanceTo(b) < 64) jealous(b, r, o, named ? 240 : 60, r.stage(), now);
        }
    }

    /** Spoken to someone else over voice chat (see voice/VoiceHandler): the ones near enough to hear. */
    public static void spokeTo(ServerPlayer b, int seconds) {
        if (!isBeloved(b)) return;
        Record r = get(b.getServer());
        if (r.stage() < JEALOUS) return;
        long now = b.getServer().overworld().getGameTime();
        for (ServerPlayer o : b.serverLevel().players()) {
            if (o != b && !o.getData(ModAttachments.HAUNT).proxy && o.distanceTo(b) < 32) jealous(b, r, o, seconds, r.stage(), now);
        }
    }

    // ---------------------------------------------------------------- the jobs he hands his proxies

    private static boolean hasJob(Record r, String type) {
        for (Job j : r.jobs) if (j.type().equals(type)) return true;
        return false;
    }

    /**
     * A proxy of his has nothing to do: the first of his jobs about the one he's obsessed with that they can do. True
     * if they were given one.
     */
    public static boolean offerJob(ServerPlayer proxy, HauntData data, long now) {
        if (!enabled()) return false;
        Record r = get(proxy.getServer());
        for (Job j : new ArrayList<>(r.jobs)) {
            if (j.target().equalsIgnoreCase(proxy.getGameProfile().getName())) continue; // (not about themselves)
            Proxy.Mission m = Proxy.Mission.byName(j.type());
            if (m == null) continue;
            String target = j.target();
            int goal = j.goal();
            if (m == Proxy.Mission.STALK && goal <= 0) goal = 90 + 30 * Proxy.level(data);
            r.jobs.remove(j);
            r.setDirty();
            if (m == Proxy.Mission.DELIVER_GIFT) {
                ServerPlayer b = r.beloved == null ? null : proxy.getServer().getPlayerList().getPlayer(r.beloved);
                if (b == null) {
                    r.jobs.add(j); // (later: when they're here)
                    return false;
                }
                for (ItemStack s : giftFor(b, r)) if (!proxy.getInventory().add(s)) proxy.drop(s, false);
            }
            Proxy.assignJob(proxy, data, now, m, target, goal);
            return true;
        }
        return false;
    }

    /** Jobs no proxy has taken in a day: done another way (his villagers, or he does it himself). */
    private static void expireJobs(ServerPlayer b, Record r, long now) {
        for (Job j : new ArrayList<>(r.jobs)) {
            if (now - j.made() < 24000L * 2) continue; // (two days for one of his proxies to take it)
            r.jobs.remove(j);
            r.setDirty();
            switch (j.type()) {
                case "DELIVER_GIFT" -> {
                    for (ItemStack s : giftFor(b, r)) leaveByBed(b, s, false);
                }
                case "KILL_PLAYER" -> {
                    ServerPlayer o = b.getServer().getPlayerList().getPlayerByName(j.target());
                    // nobody went: he goes himself, at night
                    if (o != null && o.serverLevel().isNight() && !isBeloved(o) && Butcher.tear(o)) continue;
                    r.jobs.add(new Job(j.type(), j.target(), j.goal(), now - 24000L * 2 + 1200)); // (try again in a minute)
                }
                default -> {} // (the watching his villagers already do; a village his villagers already empty)
            }
        }
    }

    // ---------------------------------------------------------------- he asks; giving in; breaking it

    private static void ask(ServerPlayer b, Record r, long now) {
        r.asked = true;
        r.askedAt = now;
        ServerLevel level = b.getServer().overworld();
        BlockPos tree = com.faceless.world.SpindlyTrees.nearest(level, PageManager.home(b), 200);
        if (tree == null) {
            var grown = com.faceless.death.HisTree.growNear(level, PageManager.home(b), b.getRandom());
            if (grown != null) {
                tree = grown.base();
                com.faceless.world.SpindlyTrees.remember(level, tree);
            }
        }
        r.tree = tree;
        r.setDirty();
        String where = tree == null ? "the oldest tree near your bed" : tree.getX() + " " + tree.getY() + " " + tree.getZ();
        leaveByBed(b, book("come to my tree. " + where + ".\n\nat night. bring something i gave you, and put it down at its "
                + "foot, and wait.\n\nit all stops when you come to me.\n\nor keep running. i'll keep taking.", "come to me"), false);
        Correspondence.later(b, 100, p -> Him.whisper(p, "i left you a letter. read it."));
    }

    /** Once he's asked: by his tree, at night, one of his gifts at its foot, and they've waited there. Then he comes. */
    private static final Map<UUID, Integer> WAITED = new HashMap<>();

    private static void asking(ServerPlayer b, Record r, long now) {
        if (!r.asked || r.tree == null) return;
        ServerLevel level = b.serverLevel();
        boolean there = level.isNight() && b.blockPosition().distSqr(r.tree) < 6 * 6;
        boolean offered = there && !level.getEntitiesOfClass(ItemEntity.class, new AABB(r.tree).inflate(5),
                i -> b.getUUID().equals(giftFor(i.getItem()))).isEmpty();
        int waited = offered ? WAITED.merge(b.getUUID(), 1, Integer::sum) : 0;
        if (!offered) WAITED.remove(b.getUUID());
        if (waited == 3) Him.whisper(b, "you came.");
        if (waited == 8) HauntManager.spawnSighting(b, 3, true);
        if (waited >= 12) {
            WAITED.remove(b.getUUID());
            giveIn(b);
        }
    }

    /** They've given in. (Also for the admin panel.) */
    public static void giveIn(ServerPlayer b) {
        Record r = get(b.getServer());
        long now = b.getServer().overworld().getGameTime();
        Him.whisper(b, "there. it's quiet now.");
        r.clear(now);
        Correspondence.later(b, 60, p -> Endings.play(p, Ending.KEPT));
    }

    /** They pushed him away: a ward, a proxy of his killed, a gift thrown in the fire, a cruel word. */
    public static void refuse(ServerPlayer b, int amount) {
        if (!isBeloved(b)) return;
        Record r = get(b.getServer());
        r.refusals += amount;
        r.setDirty();
        if (r.refusals >= BREAKS && r.stage() >= JEALOUS) breakIt(b);
    }

    /** It breaks: his love turns into a hunt to the death. */
    public static void breakIt(ServerPlayer b) {
        Record r = get(b.getServer());
        long now = b.getServer().overworld().getGameTime();
        r.clear(now);
        HauntData d = b.getData(ModAttachments.HAUNT);
        d.beloved = false;
        Him.set(b, -100);
        d.nextTear = now; // (he doesn't wait to start)
        Him.whisper(b, "then no one will have you.");
        Correspondence.later(b, 80, p -> HauntManager.spawnSighting(p, 3, true));
    }

    /** A gift of his destroyed (in fire, lava, a cactus...) by the one it was for. */
    public static void onGiftGone(net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent event) {
        if (!(event.getEntity() instanceof ItemEntity item) || event.getLevel().isClientSide()) return;
        if (item.getRemovalReason() != Entity.RemovalReason.KILLED) return;
        UUID who = giftFor(item.getItem());
        if (who == null || !(event.getLevel() instanceof ServerLevel level)) return;
        ServerPlayer b = level.getServer().getPlayerList().getPlayer(who);
        if (b != null && b.distanceTo(item) < 16) refuse(b, 2);
    }

    /** One of his killed by them (a proxy, or one of his villagers): refusing him. */
    public static void onKill(net.neoforged.neoforge.event.entity.living.LivingDeathEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer b) || !isBeloved(b)) return;
        LivingEntity dead = event.getEntity();
        boolean his = dead instanceof ServerPlayer p && p.getData(ModAttachments.HAUNT).proxy
                || dead instanceof Villager v && Villagers.soul(v).his();
        if (his) refuse(b, 3);
    }

    /** For the commands and the admin panel: where it stands, in a line. */
    public static String describe(MinecraftServer server) {
        Record r = get(server);
        if (r.beloved == null) return "He isn't obsessed with anyone" + (enabled() ? "." : " (the dark romance is switched off).");
        String[] names = {"noticed", "watched", "jealous", "possessive", "asking them to come to him"};
        return "He's obsessed with " + r.name + ": " + names[r.stage()] + " (" + r.attention / DAY_S + " days in), refusals " + r.refusals + "/" + BREAKS
                + ", rivals " + r.rivals.size() + ", jobs waiting " + r.jobs.size() + ".";
    }

    /** For the admin panel and commands: on to the next step now. */
    public static String step(ServerPlayer b) {
        Record r = get(b.getServer());
        if (!b.getUUID().equals(r.beloved)) choose(b, b.getServer().overworld().getGameTime());
        int stage = r.stage();
        if (stage >= ASKS) return describe(b.getServer());
        r.attention = STAGE_AT[stage + 1];
        r.nextLetter = r.nextGift = r.nextDecorate = 0;
        onStage(b, r, stage + 1, b.getServer().overworld().getGameTime());
        r.setDirty();
        return describe(b.getServer());
    }

    public static void end(MinecraftServer server) {
        get(server).clear(server.overworld().getGameTime());
    }

    /** (For tests and the admin panel.) Looks for the one who resists him most, now. */
    public static void pickNow(MinecraftServer server) {
        Record r = get(server);
        r.nextChoice = 0;
        if (r.beloved == null) choose(server, r, server.overworld().getGameTime());
    }

    private static final class Util {
        static UUID nilUuid() {
            return new UUID(0L, 0L);
        }
    }
}
