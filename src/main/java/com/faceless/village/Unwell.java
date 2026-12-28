package com.faceless.village;

import com.faceless.haunt.HauntData;
import com.faceless.haunt.Sickness;
import com.faceless.registry.ModAttachments;
import com.faceless.registry.ModItems;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;

/**
 * A village and somebody with his sickness (see haunt/Sickness). A villager who hears you cough steps back from you, and
 * keeps their distance as you go by; they tell each other, and after that ones you've never met know about it too. The
 * cleric, and a few others with a kind streak, give you something for it. They forget again a few days after they last
 * heard you, and if you come back well they say so.
 */
public final class Unwell {
    private Unwell() {}

    /** How far a cough carries (with blood in it, further); how near is too near; how many days they remember it. */
    private static final double HEARD = 9, HEARD_BLOOD = 14, NEAR = 4.2;
    private static final int DAYS = 3, HELPS_AGAIN = 2;

    private static final Map<UUID, Long> NEXT_WORD = new ConcurrentHashMap<>(), NEXT_HELP = new ConcurrentHashMap<>();

    public static void clear() {
        NEXT_WORD.clear();
        NEXT_HELP.clear();
    }

    private static long day(ServerPlayer p) {
        return p.getServer().overworld().getGameTime() / HauntData.DAY;
    }

    private static int stage(ServerPlayer p) {
        return p.getData(ModAttachments.HAUNT).sickStage;
    }

    /** This one has heard about it, not too long ago. */
    static boolean knows(VillagerSoul s, ServerPlayer p) {
        Long when = s.coughs.get(p.getGameProfile().getName());
        return when != null && day(p) - when <= DAYS;
    }

    private static boolean minds(Villager v, VillagerSoul s) {
        return !s.his() && !s.masked && !v.isSleeping() && !v.isNoAi() && !Captives.is(v);
    }

    /** One of the ones who'd sooner help than stand back: the cleric, and one in five of the others. */
    static boolean kind(Villager v, VillagerSoul s) {
        return !v.isBaby() && !s.his() && (Villagers.voice(v) == Villagers.Voice.PIOUS || Math.floorMod(s.seed, 5) == 0);
    }

    // ================================================================ hearing it

    /** They've coughed. Whoever's near enough heard that. */
    public static void coughed(ServerPlayer p, boolean blood) {
        if (stage(p) <= 0 || p.isSpectator()) return;
        ServerLevel level = p.serverLevel();
        double far = blood ? HEARD_BLOOD : HEARD;
        Villager speaks = null;
        for (Villager v : level.getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(far), v -> v.distanceToSqr(p) < far * far)) {
            VillagerSoul s = Villagers.soul(v);
            if (!minds(v, s) || v.distanceToSqr(p) > 4 * 4 && !v.hasLineOfSight(p)) continue;
            s.coughs.put(p.getGameProfile().getName(), day(p));
            if (v.isTrading()) continue;
            if (!kind(v, s) && v.distanceToSqr(p) < 6 * 6) Nerves.stepBack(v, p);
            else v.getLookControl().setLookAt(p, 30f, 30f);
            if (!v.isBaby() && (speaks == null || v.distanceToSqr(p) < speaks.distanceToSqr(p))) speaks = v;
        }
        long now = level.getGameTime();
        if (speaks == null || now < NEXT_WORD.getOrDefault(p.getUUID(), 0L) || p.getRandom().nextInt(3) == 0) return;
        NEXT_WORD.put(p.getUUID(), now + 20 * 45);
        VillagerSoul s = Villagers.soul(speaks);
        aloud(p, s, kind(speaks, s) ? UnwellLines.KIND_HEARS : blood ? UnwellLines.HEARS_BLOOD : UnwellLines.HEARS);
    }

    private static void aloud(ServerPlayer p, VillagerSoul s, String[] pool) {
        p.sendSystemMessage(Component.literal("<" + s.name + "> ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(fill(p, s, pool)).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC)));
    }

    private static String fill(ServerPlayer p, VillagerSoul s, String[] pool) {
        return pool[p.getRandom().nextInt(pool.length)].replace("{player}", p.getGameProfile().getName()).replace("{name}", s.name);
    }

    // ================================================================ every second

    /** Every second, for a player in a world with villagers in it: they keep away, one of them helps, and word goes round. */
    static void tick(ServerPlayer p, HauntData d, ServerLevel level, long now) {
        if (p.level() != level || d.sickStage <= 0 || p.isSpectator() || d.captured.held) return;
        RandomSource r = p.getRandom();
        for (Villager v : level.getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(16))) {
            VillagerSoul s = Villagers.soul(v);
            if (!knows(s, p) || !minds(v, s) || v.isTrading()) continue;
            if (r.nextInt(30) == 0) pass(level, p, v, s);
            if (kind(v, s)) {
                if (v.distanceToSqr(p) < 6 * 6 && v.hasLineOfSight(p) && now >= NEXT_HELP.getOrDefault(p.getUUID(), 0L) && willing(p, v, s)) {
                    NEXT_HELP.put(p.getUUID(), now + 20 * 60 * 5);
                    aloud(p, s, UnwellLines.GIVES);
                    give(p, v, s);
                }
            } else if (v.distanceToSqr(p) < NEAR * NEAR && v.hasLineOfSight(p) && r.nextInt(2) == 0) Nerves.stepBack(v, p);
        }
    }

    /** One tells another. Whoever's close enough catches a bit of it. */
    private static void pass(ServerLevel level, ServerPlayer about, Villager v, VillagerSoul s) {
        if (v.isBaby()) return;
        List<Villager> others = level.getEntitiesOfClass(Villager.class, v.getBoundingBox().inflate(5), o -> o != v && !o.isBaby() && !o.isTrading() && minds(o, Villagers.soul(o)));
        others.removeIf(o -> knows(Villagers.soul(o), about));
        if (others.isEmpty()) return;
        Villager o = others.get(v.getRandom().nextInt(others.size()));
        VillagerSoul os = Villagers.soul(o);
        // (as old as it was when they heard it: it dies out)
        os.coughs.put(about.getGameProfile().getName(), s.coughs.get(about.getGameProfile().getName()));
        v.getLookControl().setLookAt(o, 30, 30);
        o.getLookControl().setLookAt(v, 30, 30);
        for (ServerPlayer p : level.players()) {
            if (p.distanceTo(v) > 9 || p.isSpectator()) continue;
            String heard = p == about ? s.name + ", to " + os.name + ": \u201c" + fill(p, s, UnwellLines.GOSSIP) + "\u201d"
                    : s.name + " whispers something to " + os.name + " about " + about.getGameProfile().getName() + "'s cough.";
            p.displayClientMessage(Component.literal(heard).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), true);
        }
    }

    // ================================================================ help

    /** They've something to give, haven't given it lately, and nothing against this one. */
    static boolean willing(ServerPlayer p, Villager v, VillagerSoul s) {
        if (!kind(v, s) || stage(p) <= 0 || Villagers.suspicion(p.getData(ModAttachments.HAUNT)) == 2) return false;
        Long last = s.helped.get(p.getGameProfile().getName());
        if (last != null && day(p) - last < HELPS_AGAIN) return false;
        Bloodshed.Stance stance = Bloodshed.view(p, v, s).stance();
        return stance == Bloodshed.Stance.NONE || stance == Bloodshed.Stance.RUMOUR;
    }

    private static void give(ServerPlayer p, Villager v, VillagerSoul s) {
        s.helped.put(p.getGameProfile().getName(), day(p));
        boolean cleric = Villagers.voice(v) == Villagers.Voice.PIOUS;
        v.getLookControl().setLookAt(p, 30f, 30f);
        BehaviorUtils.throwItem(v, new ItemStack(cleric ? ModItems.BITTER_TONIC.get() : ModItems.HERB_BOTTLE.get()), p.position().add(0, 1, 0));
    }

    // ================================================================ talking about it

    /** What they start with, if it's on their mind; or null. */
    @Nullable
    static String greeting(ServerPlayer p, Villager v, VillagerSoul s) {
        String who = p.getGameProfile().getName();
        int stage = stage(p);
        if (stage <= 0) {
            if (s.coughs.remove(who) == null || s.his()) return null;
            return fill(p, s, UnwellLines.BETTER);
        }
        if (s.his()) return p.getRandom().nextBoolean() ? fill(p, s, UnwellLines.HIS) : null;
        // (anybody can see it, by then)
        if (!knows(s, p) && stage < 2 || p.getRandom().nextInt(3) == 0) return null;
        return fill(p, s, kind(v, s) ? UnwellLines.KIND_GREETS : stage >= 2 ? UnwellLines.GREETS_BAD : UnwellLines.GREETS);
    }

    /** "What do people say about me", with that cough. */
    static String[] about() {
        return UnwellLines.ABOUT;
    }

    /** "I've got this cough": something for it, or who might have something, or what goes in it. */
    static String ask(ServerPlayer p, Villager v, VillagerSoul s) {
        if (stage(p) <= 0) return fill(p, s, UnwellLines.BETTER);
        if (s.his()) return fill(p, s, UnwellLines.HIS);
        s.coughs.put(p.getGameProfile().getName(), day(p));
        if (willing(p, v, s)) {
            give(p, v, s);
            return fill(p, s, Villagers.voice(v) == Villagers.Voice.PIOUS ? UnwellLines.CLERIC_GIVES : UnwellLines.HERBS_GIVEN);
        }
        if (kind(v, s) || p.getRandom().nextInt(3) == 0) return fill(p, s, UnwellLines.RECIPE);
        List<Villager> near = new ArrayList<>(p.serverLevel().getEntitiesOfClass(Villager.class, v.getBoundingBox().inflate(48), o -> o != v && willing(p, o, Villagers.soul(o))));
        near.sort(Comparator.comparing((Villager o) -> Villagers.voice(o) != Villagers.Voice.PIOUS).thenComparing(o -> o.distanceToSqr(v)));
        if (near.isEmpty()) return fill(p, s, UnwellLines.RECIPE);
        return fill(p, s, UnwellLines.ASK).replace("{who}", Villagers.title(near.get(0), Villagers.soul(near.get(0))));
    }

    /** For the AI that's answering as this one. */
    static String known(ServerPlayer p, Villager v, VillagerSoul s) {
        int stage = stage(p);
        if (stage <= 0 || !knows(s, p) && stage < 2) return "";
        String who = p.getGameProfile().getName();
        return who + " is ill: " + (stage >= 3 ? "coughing up blood, unsteady on their feet" : stage == 2 ? "a bad cough, with blood in it" : "a cough that won't go away")
                + ". People who go too near the woods get it, and nobody knows if it's catching. "
                + (kind(v, s) ? "You're worried about them and you'd like to help. " : "You'd rather they didn't stand so close. ")
                + "What helps for a while is dandelion, a daisy or a poppy, and a brown mushroom in a bottle of water, boiled. ";
    }

    /** Everything they can say about it (for the tests). */
    static Set<String[]> lines() {
        return Set.of(UnwellLines.HEARS, UnwellLines.HEARS_BLOOD, UnwellLines.KIND_HEARS, UnwellLines.GIVES, UnwellLines.GOSSIP, UnwellLines.BETTER, UnwellLines.HIS, UnwellLines.KIND_GREETS,
                UnwellLines.GREETS_BAD, UnwellLines.GREETS, UnwellLines.ABOUT, UnwellLines.CLERIC_GIVES, UnwellLines.HERBS_GIVEN, UnwellLines.RECIPE, UnwellLines.ASK);
    }
}
