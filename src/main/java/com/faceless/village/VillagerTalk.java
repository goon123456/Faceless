package com.faceless.village;

import com.faceless.config.FacelessConfig;
import com.faceless.haunt.Correspondence;
import com.faceless.haunt.HauntData;
import com.faceless.haunt.HimMode;
import com.faceless.item.MaskItem;
import com.faceless.network.Net;
import com.faceless.network.VillagerTalkPayload;
import com.faceless.registry.ModAttachments;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.trading.MerchantOffer;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Talking to villagers. Right-click one and, before any trading, they talk: about the woods, about
 * you, about what's been happening, each in their own voice (their job), more frightened the bolder
 * he gets with you. They know if you live here, if people have gone missing, if they suspect you're
 * his. And one villager in a great many is his: odd by day, masked at the edge of the village by night.
 */
public final class VillagerTalk {
    private VillagerTalk() {}

    /** Who is talking to which villager, and when they last said anything. */
    private record Talk(int villager, long at) {}

    private static final Map<UUID, Talk> TALKING = new ConcurrentHashMap<>();
    /** What each player heard lately (so the same villager doesn't repeat themselves). */
    private static final Map<UUID, Deque<String>> HEARD = new ConcurrentHashMap<>();
    /** What you could say back to what they last said (see VillagerReplies), if anything. */
    private static final Map<UUID, List<VillagerReplies.Reply>> REPLIES = new ConcurrentHashMap<>();

    // ================================================================ starting and ending

    public static void onInteract(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getTarget() instanceof Villager v) || !(event.getEntity() instanceof ServerPlayer p)) return;
        if (Captives.is(v)) return; // (see Captives)
        if (!wantsToTalk(p, v, event.getHand())) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        open(p, v);
    }

    private static boolean wantsToTalk(ServerPlayer p, Villager v, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || !FacelessConfig.villagerTalk()) return false;
        if (!p.connection.hasChannel(VillagerTalkPayload.TYPE)) return false; // no mod on their side: plain trading
        if (v.isBaby() || !v.isAlive() || v.isSleeping() || p.isSpectator() || HimMode.active(p)) return false;
        if (v.isTrading() && v.getTradingPlayer() != p) return false;
        ItemStack held = p.getMainHandItem();
        return !held.is(Items.NAME_TAG) && !held.is(Items.LEAD) && !(held.getItem() instanceof SpawnEggItem);
    }

    static void open(ServerPlayer p, Villager v) {
        VillagerSoul s = Villagers.soul(v);
        end(p); // anyone else they were talking to
        v.setTradingPlayer(p); // they stop what they're doing and turn to you
        TALKING.put(p.getUUID(), new Talk(v.getId(), now(p)));
        VillagerChat.forget(p.getUUID());
        say(p, v, s, greeting(p, v, s));
    }

    /** The conversation is over: the villager goes back to their day. */
    static void end(ServerPlayer p) {
        Talk t = TALKING.remove(p.getUUID());
        if (t == null) return;
        Entity e = p.serverLevel().getEntity(t.villager());
        if (e instanceof Villager v && v.getTradingPlayer() == p) v.setTradingPlayer(null);
    }

    /** Every second: conversations people walked away from (or logged out of) end. */
    static void cleanup(MinecraftServer server, long now) {
        for (Iterator<Map.Entry<UUID, Talk>> it = TALKING.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Talk> e = it.next();
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            Entity ent = p == null ? null : p.serverLevel().getEntity(e.getValue().villager());
            boolean gone = !(ent instanceof Villager v) || !v.isAlive() || v.distanceToSqr(p) > 10 * 10;
            if (gone || now - e.getValue().at() > 20 * 90) {
                it.remove();
                if (ent instanceof Villager v && v.getTradingPlayer() == p) v.setTradingPlayer(null);
            }
        }
    }

    public static void onLogout(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            end(p);
            HEARD.remove(p.getUUID());
            REPLIES.remove(p.getUUID());
        }
    }

    /** A closed world takes its conversations with it. */
    public static void onServerStopped(net.neoforged.neoforge.event.server.ServerStoppedEvent event) {
        TALKING.clear();
        HEARD.clear();
        REPLIES.clear();
        Unwell.clear();
    }

    // ================================================================ choices

    public static void onChoice(ServerPlayer p, int villagerId, String key) {
        Talk t = TALKING.get(p.getUUID());
        Entity e = p.serverLevel().getEntity(villagerId);
        if (t == null || t.villager() != villagerId || !(e instanceof Villager v) || !v.isAlive() || v.distanceToSqr(p) > 8 * 8) {
            end(p);
            return;
        }
        TALKING.put(p.getUUID(), new Talk(villagerId, now(p)));
        VillagerSoul s = Villagers.soul(v);
        RandomSource r = p.getRandom();
        if (key.startsWith("say:")) {
            // typed: they answer (see VillagerChat); a moment's quiet while they think
            String typed = key.substring(4);
            if (typed.isBlank()) return;
            Bloodshed.Tone tone = Bloodshed.tone(typed);
            Bloodshed.View before = Bloodshed.view(p, v, s);
            VillagerChat.said(p, v, s, typed, answer -> {
                if (!TALKING.containsKey(p.getUUID()) || !v.isAlive()) return;
                Bloodshed.felt(p, v, s, tone);
                if (Bloodshed.runsFrom(v, s, tone, before)) {
                    // that's it: they're off
                    send(p, v, s, answer, List.of());
                    end(p);
                    VillageLife.panic(v, p);
                } else if (Bloodshed.view(p, v, s).stance() == Bloodshed.Stance.COLD) {
                    send(p, v, s, answer, List.of());
                    end(p);
                } else say(p, v, s, answer, false);
            });
            return;
        }
        if (key.startsWith("reply")) {
            List<VillagerReplies.Reply> rs = REPLIES.get(p.getUUID());
            int i;
            try { i = Integer.parseInt(key.substring(5)); } catch (NumberFormatException ex) { i = -1; }
            if (rs != null && i >= 0 && i < rs.size()) say(p, v, s, VillagerReplies.answer(rs.get(i), r), false);
            else say(p, v, s, VillagerQuests.pick(VillagerLines.ALREADY, r));
            return;
        }
        switch (key) {
            case "woods" -> say(p, v, s, woods(p, v, s));
            case "me" -> say(p, v, s, aboutYou(p, v, s));
            case "news" -> say(p, v, s, news(p, v, s));
            case "cough" -> say(p, v, s, Unwell.ask(p, v, s), false);
            case "know" -> say(p, v, s, VillagerQuests.pick(VillagerLines.HIS_KNOW, r));
            case "who" -> say(p, v, s, VillagerQuests.pick(VillagerLines.NIGHT_WHO, r));
            case "want" -> {
                String offer = VillagerQuests.offer(p, v, s);
                if (offer == null) say(p, v, s, VillagerQuests.pick(VillagerLines.ALREADY, r));
                else if (!VillagerQuests.offered(p)) say(p, v, s, offer); // (there's work already: what it was, and what's left)
                else send(p, v, s, offer, List.of("accept|I'll do it", "decline|No"));
            }
            case "accept" -> say(p, v, s, VillagerQuests.accept(p));
            case "decline" -> say(p, v, s, VillagerQuests.decline(p));
            case "give" -> say(p, v, s, VillagerQuests.deliver(p, v));
            case "trade" -> trade(p, v, s);
            case "sorry", "calm", "spare", "threat" -> afraidChoice(p, v, s, key);
            default -> end(p); // "bye", or anything unknown
        }
    }

    /** The buttons you get with someone who's afraid of you. */
    private static void afraidChoice(ServerPlayer p, Villager v, VillagerSoul s, String key) {
        RandomSource r = p.getRandom();
        Bloodshed.View view = Bloodshed.view(p, v, s);
        boolean killer = view.stance() == Bloodshed.Stance.WITNESS || view.stance() == Bloodshed.Stance.KNOWN;
        switch (key) {
            case "sorry" -> say(p, v, s, Bloodshed.fill(VillagerQuests.pick(killer ? VillagerLines.SORRY_KILLER
                    : view.stance() == Bloodshed.Stance.BEG ? VillagerLines.CALM_BEG : VillagerLines.SORRY_THREAT, r), view), false);
            case "calm" -> say(p, v, s, Bloodshed.fill(VillagerQuests.pick(view.stance() == Bloodshed.Stance.BEG ? VillagerLines.CALM_BEG
                    : VillagerLines.CALM_KILLER, r), view), false);
            case "spare" -> {
                send(p, v, s, Bloodshed.spare(p, v, s), List.of());
                end(p);
                VillageLife.panic(v, p);
            }
            default -> { // "threat": a step closer, saying nothing
                Bloodshed.felt(p, v, s, Bloodshed.Tone.THREAT);
                send(p, v, s, VillagerQuests.pick(VillagerLines.FLEE, r), List.of());
                end(p);
                VillageLife.panic(v, p);
            }
        }
    }

    /** Off to trading, unless they won't trade with you. */
    private static void trade(ServerPlayer p, Villager v, VillagerSoul s) {
        HauntData d = p.getData(ModAttachments.HAUNT);
        RandomSource r = p.getRandom();
        Bloodshed.View view = Bloodshed.view(p, v, s);
        switch (view.stance()) {
            case WITNESS, KNOWN, THREATENED, COLD -> {
                send(p, v, s, Bloodshed.fill(VillagerQuests.pick(view.stance() == Bloodshed.Stance.COLD ? VillagerLines.COLD
                        : view.stance() == Bloodshed.Stance.THREATENED ? VillagerLines.REFUSE_SURE : VillagerLines.REFUSE_KILLER, r), view), List.of());
                end(p);
                return;
            }
            case BEG -> {
                send(p, v, s, VillagerQuests.pick(VillagerLines.TAKE_ANYTHING, r), List.of());
                end(p);
                Bloodshed.cheapen(v);
                v.mobInteract(p, InteractionHand.MAIN_HAND);
                if (v.getTradingPlayer() != p) for (MerchantOffer o : v.getOffers()) o.resetSpecialPriceDiff();
                return;
            }
            default -> {}
        }
        if (MaskItem.wearing(p)) {
            send(p, v, s, VillagerQuests.pick(VillagerLines.REFUSE_MASK, r), List.of());
            end(p);
            return;
        }
        if (Villagers.suspicion(d) == 2 && frightened(v, s)) {
            send(p, v, s, VillagerQuests.pick(VillagerLines.REFUSE_SURE, r), List.of());
            end(p);
            return;
        }
        end(p);
        // The ones who suspect you charge you more.
        List<MerchantOffer> raised = new ArrayList<>();
        if (d.suspicion >= 25) {
            for (MerchantOffer o : v.getOffers()) {
                int extra = (int) Math.ceil(o.getBaseCostA().getCount() * d.suspicion / 100.0);
                if (extra > 0) {
                    o.addToSpecialPriceDiff(extra);
                    raised.add(o);
                }
            }
        }
        v.mobInteract(p, InteractionHand.MAIN_HAND);
        if (v.getTradingPlayer() != p) for (MerchantOffer o : raised) o.resetSpecialPriceDiff(); // trading didn't start
    }

    /** The ones who scare easily: the cleric, the odd one, the jobless, and one in three of the rest. */
    private static boolean frightened(Villager v, VillagerSoul s) {
        Villagers.Voice voice = Villagers.voice(v);
        return voice == Villagers.Voice.PIOUS || voice == Villagers.Voice.ODD || voice == Villagers.Voice.PLAIN || Math.floorMod(s.seed, 3) == 0;
    }

    // ================================================================ what they say

    private static String greeting(ServerPlayer p, Villager v, VillagerSoul s) {
        HauntData d = p.getData(ModAttachments.HAUNT);
        RandomSource r = p.getRandom();
        if (s.his() && s.masked) return pick(p, VillagerLines.NIGHT_GREET);
        if (MaskItem.wearing(p)) return pick(p, VillagerLines.ME_MASKED);
        String felt = Bloodshed.greeting(p, v, s, Bloodshed.view(p, v, s));
        if (felt != null) return felt;
        String cough = Unwell.greeting(p, v, s);
        if (cough != null) return cough;
        if (s.his() && r.nextBoolean()) return pick(p, VillagerLines.HIS_GREET);
        int mood = Villagers.mood(p);
        String recalled = VillageGossip.recall(p, s, mood);
        if (recalled != null) return recalled;
        if (Villagers.suspicion(d) == 2 && r.nextBoolean()) return pick(p, VillagerLines.ME_SURE);
        if (Villagers.neighbour(p, v) && r.nextInt(3) == 0) return pick(p, VillagerLines.ME_NEIGHBOUR[mood]);
        return pick(p, VillagerLines.GREET[Villagers.voice(v).ordinal()][mood]);
    }

    private static String woods(ServerPlayer p, Villager v, VillagerSoul s) {
        if (s.his() && p.getRandom().nextBoolean()) return pick(p, VillagerLines.HIS_WOODS);
        return pick(p, VillagerLines.WOODS[Villagers.voice(v).ordinal()][Villagers.mood(p)]);
    }

    private static String aboutYou(ServerPlayer p, Villager v, VillagerSoul s) {
        HauntData d = p.getData(ModAttachments.HAUNT);
        RandomSource r = p.getRandom();
        VillageRecords.Freed freed = VillageRecords.get(p.getServer()).freedNear(v.blockPosition(), 128);
        if (freed != null && freed.by().equals(p.getUUID()) && r.nextInt(3) != 0) {
            return pick(p, VillagerLines.ME_GRATEFUL).replace("{freed}", freed.name());
        }
        if (MaskItem.wearing(p)) return pick(p, VillagerLines.ME_MASKED);
        Bloodshed.View view = Bloodshed.view(p, v, s);
        if (view.stance() != Bloodshed.Stance.NONE && view.stance() != Bloodshed.Stance.RUMOUR) {
            String felt = Bloodshed.greeting(p, v, s, view);
            if (felt != null) return felt;
        }
        if (s.his()) return pick(p, VillagerLines.HIS_ME);
        int suspicion = Villagers.suspicion(d);
        if (suspicion == 2) return pick(p, VillagerLines.ME_SURE);
        if (suspicion == 1 && r.nextBoolean()) return pick(p, VillagerLines.ME_SUSPECT);
        if (Villagers.voice(v) == Villagers.Voice.ODD && r.nextInt(3) == 0) return pick(p, VillagerLines.ME_ODD);
        List<String[]> pools = new ArrayList<>();
        int mood = Villagers.mood(p);
        pools.add(Villagers.neighbour(p, v) ? VillagerLines.ME_NEIGHBOUR[mood] : VillagerLines.ME_VISITOR[mood]);
        if (d.sickStage > 0) pools.add(Unwell.about());
        if (d.escapes > 0) pools.add(VillagerLines.ME_ESCAPED);
        if (d.pagesCollected >= 2) pools.add(VillagerLines.ME_PAGES);
        return pick(p, pools.get(r.nextInt(pools.size())));
    }

    private static String news(ServerPlayer p, Villager v, VillagerSoul s) {
        RandomSource r = p.getRandom();
        if (s.his()) return pick(p, VillagerLines.HIS_NEWS);
        Bloodshed.View view = Bloodshed.view(p, v, s);
        switch (view.stance()) {
            case BEG -> { return Bloodshed.fill(pick(p, VillagerLines.BEG), view); }
            case WITNESS, KNOWN -> { return Bloodshed.fill(pick(p, VillagerLines.NEWS_KNOWN), view); }
            case RUMOUR -> { if (r.nextInt(3) != 0) return Bloodshed.fill(pick(p, VillagerLines.RUMOUR), view); }
            default -> {}
        }
        long now = now(p);
        VillageRecords records = VillageRecords.get(p.getServer());
        var center = Villagers.center(v);
        int mood = Villagers.mood(p);
        VillageRecords.Missing missing = records.missingNear(center, 128);
        if (missing != null && now - missing.when() < HauntData.DAY * 6 && r.nextInt(4) != 0) {
            int count = records.missingCountNear(center, 128);
            String[] pool = count >= 2 && r.nextBoolean() ? VillagerLines.NEWS_MANY_MISSING : VillagerLines.NEWS_MISSING;
            return pick(p, pool).replace("{missing}", missing.name()).replace("{count}", Integer.toString(count));
        }
        VillageRecords.Freed freed = records.freedNear(center, 128);
        if (freed != null && now - freed.when() < HauntData.DAY * 8 && r.nextBoolean()) {
            return pick(p, VillagerLines.NEWS_FREED).replace("{freed}", freed.name());
        }
        if (mood >= 1 && Villagers.neighbour(p, v) && r.nextBoolean()) return pick(p, VillagerLines.NEWS_NEIGHBOUR);
        if (mood >= 1 && r.nextInt(3) != 0) return pick(p, VillagerLines.NEWS_RUMOUR[mood]);
        return pick(p, VillagerLines.MUNDANE[Villagers.voice(v).ordinal()]);
    }

    /** The buttons under what they said. */
    private static List<String> options(ServerPlayer p, Villager v, VillagerSoul s) {
        HauntData d = p.getData(ModAttachments.HAUNT);
        List<String> o = new ArrayList<>();
        if (s.his() && s.masked) {
            o.add("who|Who are you?");
            if (VillagerQuests.owesFetch(d, v)) o.add("give|Give what he asked for");
            else o.add("want|What does he want?");
            o.add("bye|Goodbye");
            return o;
        }
        Bloodshed.View view = Bloodshed.view(p, v, s);
        switch (view.stance()) {
            case BEG -> {
                o.add("spare|Go. I'll let you live");
                o.add("threat|Step closer");
                if (!v.getOffers().isEmpty()) o.add("trade|Trade");
                o.add("bye|Goodbye");
                return o;
            }
            case WITNESS, KNOWN, THREATENED -> {
                o.add("sorry|I'm sorry");
                if (view.stance() != Bloodshed.Stance.THREATENED) o.add("calm|I won't hurt you");
                o.add("threat|Step closer");
                o.add("bye|Goodbye");
                return o;
            }
            case COLD -> {
                o.add("bye|Goodbye");
                return o;
            }
            default -> {}
        }
        o.add("woods|Ask about the woods");
        o.add("me|Ask about me");
        o.add("news|Any news?");
        if (d.sickStage > 0) o.add("cough|I've got this cough");
        if (s.his() && Correspondence.hasShownHimself(d, now(p))) o.add("know|You know him, don't you?");
        if (!v.getOffers().isEmpty()) o.add("trade|Trade");
        o.add("bye|Goodbye");
        return o;
    }

    private static void say(ServerPlayer p, Villager v, VillagerSoul s, String line) {
        say(p, v, s, line, true);
    }

    /** What they say, and the buttons: anything you could say back to it first (unless {@code answerable} is off), then the usual. */
    private static void say(ServerPlayer p, Villager v, VillagerSoul s, String line, boolean answerable) {
        List<String> buttons = new ArrayList<>();
        List<VillagerReplies.Reply> rs = answerable && !(s.his() && s.masked) ? VillagerReplies.to(line, Villagers.mood(p)) : List.of();
        if (rs.isEmpty()) REPLIES.remove(p.getUUID());
        else {
            REPLIES.put(p.getUUID(), rs);
            buttons.addAll(VillagerReplies.buttons(rs));
        }
        buttons.addAll(options(p, v, s));
        send(p, v, s, line, buttons);
    }

    private static void send(ServerPlayer p, Villager v, VillagerSoul s, String line, List<String> options) {
        String text = line.replace("{player}", p.getGameProfile().getName()).replace("{name}", s.name)
                .replace("{job}", Villagers.jobWord(v));
        if (!text.isEmpty()) VillagerChat.note(p, s.name, text);
        String who = s.his() && s.masked ? s.name + ", in his mask" : Villagers.title(v, s);
        Net.send(p, new VillagerTalkPayload(v.getId(), who, text, options));
        // a villager's murmur (and from his, at night, only silence)
        if (!(s.his() && s.masked)) {
            v.level().playSound(null, v, options.isEmpty() ? SoundEvents.VILLAGER_NO : SoundEvents.VILLAGER_AMBIENT, SoundSource.NEUTRAL,
                    0.8f, 0.9f + p.getRandom().nextFloat() * 0.2f);
        }
    }

    /** A line from the pool they haven't said to you lately. */
    private static String pick(ServerPlayer p, String[] pool) {
        Deque<String> heard = HEARD.computeIfAbsent(p.getUUID(), k -> new ArrayDeque<>());
        List<String> fresh = new ArrayList<>();
        for (String line : pool) if (!heard.contains(line)) fresh.add(line);
        String line = (fresh.isEmpty() ? List.of(pool) : fresh).get(p.getRandom().nextInt(fresh.isEmpty() ? pool.length : fresh.size()));
        heard.addLast(line);
        while (heard.size() > 24) heard.removeFirst();
        return line;
    }

    private static long now(ServerPlayer p) {
        return p.getServer().overworld().getGameTime();
    }
}
