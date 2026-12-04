package com.faceless.village;

import com.faceless.registry.ModAttachments;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.gossip.GossipType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * What you do to the villagers, and what you say to them, they remember. Kill one in front of another and the one who saw
 * it runs, and is horrified when you catch up with them; the rest of the village hears who did it (only if somebody saw:
 * a killing nobody saw is just a body, and they wonder who). Kill most of a village and the few left beg you for their
 * lives. Hit one, threaten one, insult one: they remember that too, and act on it.
 */
public final class Bloodshed {
    private Bloodshed() {}

    /** How a villager feels about you, worst first. */
    public enum Stance { BEG, WITNESS, KNOWN, THREATENED, HIT, COLD, RUMOUR, NONE }

    /** How they feel, who it's about ({victim}), how many you've killed here ({count}), and how many of them are left. */
    public record View(Stance stance, String victim, int count, int alive) {
        public boolean afraid() {
            return stance == Stance.BEG || stance == Stance.WITNESS || stance == Stance.KNOWN || stance == Stance.THREATENED;
        }
    }

    static final int VILLAGE = 96, SEES = 24;

    private static long day(ServerLevel level) {
        return level.getDayTime() / 24000L;
    }

    // ================================================================ what happens

    /** An ordinary villager, killed by a player: whoever saw it runs, and remembers; the village keeps count. */
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof Villager v) || !(v.level() instanceof ServerLevel level)) return;
        if (!(event.getSource().getEntity() instanceof ServerPlayer killer) || Captives.is(v)) return;
        VillagerSoul s = Villagers.soul(v);
        if (s.his()) return; // (see VillageLife: they're grateful for that one)
        String name = killer.getGameProfile().getName();
        String victim = s.name.isEmpty() ? "them" : s.name;
        List<Villager> saw = level.getEntitiesOfClass(Villager.class, v.getBoundingBox().inflate(SEES),
                o -> o != v && o.isAlive() && !o.isSleeping() && !Villagers.soul(o).his() && (o.hasLineOfSight(v) || o.hasLineOfSight(killer)));
        long today = day(level);
        Villager loudest = null;
        for (Villager o : saw) {
            VillagerSoul os = Villagers.soul(o);
            os.witnessed(name, victim, today);
            VillageLife.panic(o, killer);
            if (!o.isBaby() && (loudest == null || o.distanceToSqr(v) < loudest.distanceToSqr(v))) loudest = o;
        }
        if (loudest != null) {
            String line = VillagerQuests.pick(VillagerLines.SCREAM, level.getRandom()).replace("{victim}", victim);
            level.playSound(null, loudest, SoundEvents.VILLAGER_HURT, SoundSource.NEUTRAL, 1.2f, 1.3f);
            Component c = Component.literal(Villagers.soul(loudest).name + ": “" + line + "”").withStyle(ChatFormatting.RED);
            for (ServerPlayer p : level.players()) if (p.distanceTo(loudest) < 32) p.displayClientMessage(c, true);
        }
        long now = level.getServer().overworld().getGameTime();
        VillageRecords.get(level.getServer()).addKilling(new VillageRecords.Killing(victim, killer.getUUID(), name,
                Villagers.center(v), now, !saw.isEmpty()));
    }

    /** Hit (and lived, maybe): they remember who. */
    public static void onHurt(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof Villager v) || !(v.level() instanceof ServerLevel level)) return;
        if (!(event.getSource().getEntity() instanceof ServerPlayer p) || Villagers.soul(v).his()) return;
        Villagers.soul(v).hitBy.put(p.getGameProfile().getName(), day(level));
    }

    /** Every second, for each player: villagers who are afraid of them keep away (unless they're talking to them). */
    static void tick(ServerPlayer p, ServerLevel level, long now) {
        if (now % 40 != 0 || p.isSpectator() || p.isCreative()) return;
        for (Villager v : level.getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(9),
                v -> v.isAlive() && !v.isSleeping() && v.getTradingPlayer() != p)) {
            VillagerSoul s = Villagers.soul(v);
            if (s.his()) continue;
            if (view(p, v, s).afraid()) VillageLife.panic(v, p);
        }
    }

    // ================================================================ how they feel about you

    public static View view(ServerPlayer p, Villager v, VillagerSoul s) {
        ServerLevel level = p.serverLevel();
        String name = p.getGameProfile().getName();
        long today = day(level);
        if (s.his()) return new View(Stance.NONE, "", 0, 0);
        BlockPos center = Villagers.center(v);
        VillageRecords records = VillageRecords.get(p.getServer());
        List<VillageRecords.Killing> mine = records.killingsNear(center, VILLAGE, p.getUUID(), false);
        VillagerSoul.Saw saw = s.sawKill(name);
        VillageRecords.Killing lastSeen = null;
        for (VillageRecords.Killing k : mine) if (k.seen()) lastSeen = k;
        boolean known = saw != null || lastSeen != null;
        if (known) {
            int alive = level.getEntitiesOfClass(Villager.class, new AABB(center).inflate(64),
                    o -> o.isAlive() && !o.isBaby() && !Villagers.soul(o).his()).size();
            String victim = saw != null ? saw.victim() : lastSeen.victim();
            if (begs(mine.size(), alive)) return new View(Stance.BEG, mine.get(mine.size() - 1).victim(), mine.size(), alive);
            if (saw != null) return new View(Stance.WITNESS, victim, mine.size(), alive);
            return new View(Stance.KNOWN, victim, mine.size(), alive);
        }
        Long threat = s.threatenedBy.get(name);
        if (threat != null && today - threat <= 5) return new View(Stance.THREATENED, "", 0, 0);
        Long hit = s.hitBy.get(name);
        if (hit != null && today - hit <= 3) return new View(Stance.HIT, "", 0, 0);
        if (cold(s, name, today)) return new View(Stance.COLD, "", 0, 0);
        long now = p.getServer().overworld().getGameTime();
        List<VillageRecords.Killing> all = records.killingsNear(center, VILLAGE, null, false).stream()
                .filter(k -> now - k.when() < 24000L * 8).toList();
        if (!all.isEmpty()) return new View(Stance.RUMOUR, all.get(all.size() - 1).victim(), all.size(), 0);
        return new View(Stance.NONE, "", 0, 0);
    }

    /** Have you killed most of them: so many, with so few left, that the rest beg? ({@code alive} counts the one you're talking to.) */
    public static boolean begs(int killed, int alive) {
        return killed >= 3 && alive <= Math.max(2, killed / 2);
    }

    private static boolean cold(VillagerSoul s, String name, long today) {
        Long when = s.insultDay.get(name);
        return when != null && today - when <= 1 && s.insults.getOrDefault(name, 0) >= 3;
    }

    /** What they'd say first, given how they feel (or null: nothing special). */
    @Nullable
    static String greeting(ServerPlayer p, Villager v, VillagerSoul s, View view) {
        String[] pool = switch (view.stance()) {
            case BEG -> view.alive() <= 1 && p.getRandom().nextBoolean() ? VillagerLines.BEG_LAST : VillagerLines.BEG;
            case WITNESS -> VillagerLines.WITNESS;
            case KNOWN -> VillagerLines.KNOWN;
            case THREATENED -> VillagerLines.THREATENED;
            case HIT -> p.getRandom().nextBoolean() ? VillagerLines.HIT : null;
            case COLD -> VillagerLines.COLD;
            case RUMOUR -> p.getRandom().nextInt(3) == 0 ? VillagerLines.RUMOUR : null;
            case NONE -> null;
        };
        if (pool == null && s.his()) {
            // one of his: if you've killed here, he's pleased with you
            var mine = VillageRecords.get(p.getServer()).killingsNear(Villagers.center(v), VILLAGE, p.getUUID(), false);
            if (!mine.isEmpty() && p.getRandom().nextBoolean()) return fill(VillagerQuests.pick(VillagerLines.HIS_APPROVES, p.getRandom()), mine.get(mine.size() - 1).victim(), mine.size());
        }
        return pool == null ? null : fill(VillagerQuests.pick(pool, p.getRandom()), view);
    }

    static String fill(String line, View view) {
        return fill(line, view.victim(), view.count());
    }

    static String fill(String line, String victim, int count) {
        return line.replace("{victim}", victim.isEmpty() ? "them" : victim).replace("{count}", Integer.toString(count));
    }

    /** Spared: they thank you and give you what they have (once), then get away from you. */
    static String spare(ServerPlayer p, Villager v, VillagerSoul s) {
        if (!s.gaveAll) {
            s.gaveAll = true;
            give(p, new ItemStack(Items.EMERALD, 2 + p.getRandom().nextInt(5)));
            for (MerchantOffer o : v.getOffers()) {
                if (p.getRandom().nextInt(3) == 0) give(p, o.getResult().copy());
            }
            return VillagerQuests.pick(VillagerLines.SPARED, p.getRandom());
        }
        return VillagerQuests.pick(VillagerLines.CALM_BEG, p.getRandom());
    }

    private static void give(ServerPlayer p, ItemStack stack) {
        if (stack.isEmpty()) return;
        if (!p.getInventory().add(stack)) p.drop(stack, false);
    }

    /** Begging: everything costs next to nothing (prices go back when they stop trading, as they always do). */
    static void cheapen(Villager v) {
        for (MerchantOffer o : v.getOffers()) {
            int cost = o.getBaseCostA().getCount();
            if (cost > 1) o.addToSpecialPriceDiff(-(cost - 1));
        }
    }

    // ================================================================ what you say to them

    public enum Tone { CONFESS, DEATH_NEWS, THREAT, INSULT, KIND, NONE }

    /** "I killed them", "I murdered everyone": owning up to it. */
    private static final Pattern CONFESS = Pattern.compile(
            "\\bi('?ve| have)? (just )?(killed|murdered|slaughtered|butchered|stabbed|massacred|got rid of|wiped out) ");
    /** "Everyone's dead", "they're all gone", "{name} is dead": news of a death. */
    private static final Pattern DEATH_NEWS = Pattern.compile(
            "\\b(dead|died|killed|murdered|gone|slaughtered|massacred)\\b.*|\\b(no one|nobody|noone)( is| '?s)? (left|alive)\\b");

    private static final Pattern KIND = Pattern.compile(
            "\\b(thanks?|thank you|sorry|apologi[sz]e|forgive me|(won'?t|will not|never|not going to|wouldn'?t|not gonna) (hurt|harm|kill)|mean no harm"
                    + "|(you'?re|you are|ur) (nice|kind|sweet|great|lovely|beautiful|amazing|awesome|cool|brave|wonderful)|love you|my friend"
                    + "|(i'?ll|i will) (protect|help|save|keep) you|you'?re safe|good (job|work)|well done)\\b");
    private static final Pattern THREAT = Pattern.compile(
            "\\b((i'?ll|i will|i'?m gonna|im gonna|i'?m going to|im going to|gonna|going to|i could|i can|let me|i want to|i wanna) .{0,20}?"
                    + "(kill|murder|hurt|stab|gut|burn|slit|end|skin|hang|eat|cut|beat|destroy|slaughter|butcher|strangle|choke|break|smash|crush|bury|torture|shoot) ?"
                    + "|(you'?re|you are|ur|your) (next|dead|dead meat|gonna die|going to die|finished)"
                    + "|(you'?ll|you will|you'?re going to|you'?re gonna|ur gonna|go) die"
                    + "|watch your back|sleep with one eye|i know where you (live|sleep)|kill (you|u|ya|everyone|all of you)|your (family|children|kids|wife|husband) (is|are|will)"
                    + "|i'?ll find you|(say|count) your prayers|you won'?t see (the )?(morning|tomorrow)|die\\b$)");
    private static final Pattern INSULT = Pattern.compile(
            "\\b(idiot|stupid|dumb|moron|imbecile|ugly|loser|shut up|stfu|fuck|fucking|shit|bitch|bastard|asshole|dick|prick|cunt|worthless|pathetic"
                    + "|hate you|freak|coward|trash|garbage|scum|disgusting|useless|clown|dumbass|retard|peasant|smell|stink|fat|big ?nose|nose ?face"
                    + "|go away|nobody likes you|piece of)\\b");

    public static Tone tone(String said) {
        String m = said.toLowerCase(Locale.ROOT).replace('\u2019', '\'');
        String unthreat = m.replaceAll("(won'?t|will not|never|not going to|wouldn'?t|not gonna|don'?t want to) (hurt|harm|kill)", "");
        if (CONFESS.matcher(m + " ").find() && !m.matches(".*\\b(didn'?t|did not|never)\\b.*")) return Tone.CONFESS;
        if (THREAT.matcher(unthreat).find()) return Tone.THREAT;
        if (DEATH_NEWS.matcher(m).find() && !m.trim().endsWith("?") && !KIND.matcher(m.replaceAll("\\bsorry\\b", "")).find()) return Tone.DEATH_NEWS;
        if (INSULT.matcher(m).find()) return Tone.INSULT;
        if (KIND.matcher(m).find()) return Tone.KIND;
        return Tone.NONE;
    }

    /** {@code p} said something with this tone to {@code v}: they remember it, and it spreads (prices, the golem, the others). */
    static void felt(ServerPlayer p, Villager v, VillagerSoul s, Tone tone) {
        ServerLevel level = p.serverLevel();
        String name = p.getGameProfile().getName();
        long today = day(level);
        switch (tone) {
            case THREAT -> {
                s.threatenedBy.put(name, today);
                v.getGossips().add(p.getUUID(), GossipType.MINOR_NEGATIVE, 25);
                if (brave(v, s)) {
                    // they call for the golem, who comes over to stand by them and stare at you
                    for (IronGolem g : level.getEntitiesOfClass(IronGolem.class, v.getBoundingBox().inflate(32))) {
                        g.getNavigation().moveTo(v, 0.9);
                        g.getLookControl().setLookAt(p, 30, 30);
                        break;
                    }
                }
            }
            case CONFESS -> {
                // they believe you: as good as seeing it, and they're frightened of you now
                var mine = VillageRecords.get(p.getServer()).killingsNear(Villagers.center(v), VILLAGE, p.getUUID(), false);
                if (!mine.isEmpty() && s.sawKill(name) == null) s.witnessed(name, mine.get(mine.size() - 1).victim(), today);
                s.threatenedBy.put(name, today);
                v.getGossips().add(p.getUUID(), GossipType.MAJOR_NEGATIVE, 20);
            }
            case INSULT -> {
                int n = s.insults.merge(name, 1, Integer::sum);
                s.insultDay.put(name, today);
                v.getGossips().add(p.getUUID(), GossipType.MINOR_NEGATIVE, 5 * n);
            }
            case KIND -> {
                int n = s.insults.getOrDefault(name, 0);
                if (n > 0) s.insults.put(name, n - 1);
                if (s.threatenedBy.containsKey(name) && p.getRandom().nextInt(3) == 0) s.threatenedBy.remove(name);
                if (s.sawKill(name) == null) v.getGossips().add(p.getUUID(), GossipType.MINOR_POSITIVE, 3);
            }
            case DEATH_NEWS, NONE -> {}
        }
    }

    /** (For the game tests.) */
    public static void feltForTest(ServerPlayer p, Villager v, VillagerSoul s, Tone tone) {
        felt(p, v, s, tone);
    }

    /** After a threat, the ones who frighten easily (and anyone who's seen you kill) run. */
    static boolean runsFrom(Villager v, VillagerSoul s, Tone tone, View view) {
        if (tone == Tone.CONFESS) return true;
        return tone == Tone.THREAT && (!brave(v, s) || view.stance() == Stance.WITNESS || view.stance() == Stance.BEG || view.stance() == Stance.KNOWN);
    }

    /** The crafters (and one in three of the farmers and scholars) don't scare easily. */
    static boolean brave(Villager v, VillagerSoul s) {
        Villagers.Voice voice = Villagers.voice(v);
        return voice == Villagers.Voice.CRAFTER || (voice == Villagers.Voice.GOSSIP || voice == Villagers.Voice.SCHOLAR) && Math.floorMod(s.seed, 3) == 1;
    }

    /** Their own answer to a threat, insult or kindness (no AI, or it didn't answer), or null if the tone's nothing special. */
    @Nullable
    static String answer(ServerPlayer p, Villager v, VillagerSoul s, Tone tone, View view) {
        var r = p.getRandom();
        String name = p.getGameProfile().getName();
        String line = switch (tone) {
            case THREAT -> view.stance() == Stance.WITNESS || view.stance() == Stance.KNOWN ? VillagerQuests.pick(VillagerLines.THREAT_WITNESS, r)
                    : view.stance() == Stance.BEG ? VillagerQuests.pick(VillagerLines.FLEE, r)
                    : VillagerQuests.pick(brave(v, s) ? VillagerLines.THREAT_BRAVE : VillagerLines.THREAT_AFRAID, r);
            case INSULT -> view.afraid() ? VillagerQuests.pick(VillagerLines.FLEE, r)
                    : s.insults.getOrDefault(name, 0) >= 3 ? VillagerQuests.pick(VillagerLines.COLD, r)
                    : VillagerQuests.pick(s.insults.getOrDefault(name, 0) >= 2 ? VillagerLines.INSULTED_AGAIN : VillagerLines.INSULTED, r);
            case KIND -> view.stance() == Stance.WITNESS || view.stance() == Stance.KNOWN ? VillagerQuests.pick(VillagerLines.SORRY_KILLER, r)
                    : view.stance() == Stance.BEG ? VillagerQuests.pick(VillagerLines.CALM_BEG, r)
                    : view.stance() == Stance.THREATENED ? VillagerQuests.pick(VillagerLines.SORRY_THREAT, r)
                    : VillagerQuests.pick(VillagerLines.KIND, r);
            case CONFESS -> view.stance() == Stance.BEG ? VillagerQuests.pick(VillagerLines.FLEE, r) : VillagerQuests.pick(VillagerLines.CONFESSED, r);
            case DEATH_NEWS -> view.stance() == Stance.WITNESS || view.stance() == Stance.KNOWN || view.stance() == Stance.BEG
                    ? VillagerQuests.pick(VillagerLines.DEATH_NEWS_KILLER, r)
                    : view.stance() == Stance.RUMOUR || village(p, v).dead() > 0 ? VillagerQuests.pick(VillagerLines.DEATH_NEWS_TRUE, r)
                    : VillagerQuests.pick(VillagerLines.DEATH_NEWS, r);
            case NONE -> null;
        };
        if (line == null) return null;
        Village here = village(p, v);
        return fill(line, view.victim().isEmpty() ? here.lastDead() : view.victim(), Math.max(view.count(), here.dead()));
    }

    /** For the AI: how they feel about you, and what you just said, in a sentence or two. */
    static String persona(String player, View view, Tone tone, VillagerSoul s, boolean brave) {
        StringBuilder b = new StringBuilder();
        String victim = view.victim().isEmpty() ? "a villager" : view.victim();
        switch (view.stance()) {
            case BEG -> b.append(player).append(" has murdered ").append(view.count()).append(" people in your village, including ").append(victim)
                    .append(". Only ").append(view.alive()).append(" of you are left. You are terrified and you beg them to spare your life. ");
            case WITNESS -> b.append("You saw ").append(player).append(" murder ").append(victim)
                    .append(" with your own eyes. You are horrified and frightened of them, and you want them to leave. ");
            case KNOWN -> b.append("The whole village knows ").append(player).append(" murdered ").append(victim)
                    .append(". You are afraid of them, and cold. ");
            case THREATENED -> b.append(player).append(" threatened to hurt you not long ago. You haven't forgotten, and you're wary. ");
            case HIT -> b.append(player).append(" hit you recently. You're hurt and angry about it. ");
            case COLD -> b.append(player).append(" has insulted you over and over. You're fed up and want them to go away. ");
            case RUMOUR -> b.append("Someone killed ").append(victim).append(" in the village recently and nobody knows who. Everyone's frightened. ");
            case NONE -> {}
        }
        int insults = s.insults.getOrDefault(player, 0);
        if (insults > 0 && view.stance() != Stance.COLD) b.append(player).append(" has insulted you ").append(insults).append(insults == 1 ? " time. " : " times. ");
        switch (tone) {
            case THREAT -> b.append("What they just said is a threat against you. React to it for real: ")
                    .append(brave ? "you're tough and you don't back down: answer angrily, warn them off (the iron golem, the bell, the others). "
                            : "you're frightened; plead, panic, or say you'll run. ");
            case INSULT -> b.append("What they just said is an insult. React like a real person would: hurt, offended, or snapping back, in your own voice. ");
            case KIND -> b.append("What they just said is kind (or an apology). React to that honestly, given everything above. ");
            case CONFESS -> b.append("They just confessed to killing someone. Believe them. React with horror and fear for your own life. ");
            case DEATH_NEWS -> b.append("They just told you someone (or everyone) is dead. This is terrible news about people you know: react with "
                    + "shock, grief, disbelief or fear, ask who or how, and compare it with what you know about the village (above). ");
            case NONE -> {}
        }
        return b.toString();
    }

    /** What a villager knows about their village just now: how many live here, who has died (killed, or taken) and how many. */
    public record Village(int alive, int dead, String lastDead, List<String> deadNames, int missing) {}

    static Village village(ServerPlayer p, Villager v) {
        BlockPos center = Villagers.center(v);
        ServerLevel level = p.serverLevel();
        int alive = level.getEntitiesOfClass(Villager.class, new AABB(center).inflate(64), o -> o.isAlive() && o != v && !o.isBaby()).size();
        VillageRecords records = VillageRecords.get(p.getServer());
        long now = p.getServer().overworld().getGameTime();
        List<String> names = records.killingsNear(center, VILLAGE, null, false).stream().filter(k -> now - k.when() < 24000L * 12)
                .map(VillageRecords.Killing::victim).toList();
        return new Village(alive, names.size(), names.isEmpty() ? "" : names.get(names.size() - 1), names, records.missingCountNear(center, 128));
    }

    /** The plain facts of the village, for the AI, so they answer what's really happened. */
    public static String facts(ServerPlayer p, Villager v) {
        Village here = village(p, v);
        StringBuilder b = new StringBuilder("Facts about your village right now: ");
        b.append(here.alive() == 0 ? "you are the only grown-up villager left alive. "
                : here.alive() == 1 ? "only one other grown-up villager is still alive besides you. "
                : "there are " + here.alive() + " other grown-up villagers living here. ");
        if (here.dead() > 0) b.append(here.dead()).append(here.dead() == 1 ? " villager was" : " villagers were").append(" killed lately: ")
                .append(String.join(", ", here.deadNames().subList(Math.max(0, here.deadNames().size() - 6), here.deadNames().size()))).append(". ");
        if (here.missing() > 0) b.append(here.missing()).append(" have gone missing (taken by the tall man, people whisper). ");
        return b.toString();
    }
}
