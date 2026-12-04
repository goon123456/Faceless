package com.faceless.haunt;

import com.faceless.item.MaskItem;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.npc.AbstractVillager;

/**
 * He talks to his proxies, the way a master talks to the one who works for him: the orders, reminders as
 * time runs out, remarks while they work, what he thinks of where they are and what they're doing, and
 * answers when they speak to him. Cold, demanding, possessive; now and then, approving.
 */
public final class ProxyTalk {
    private ProxyTalk() {}

    // What he's already said about the current mission (HauntData.missionNotes).
    private static final int HALFWAY = 1, ALMOST = 2, HALF_TIME = 4, LAST_DAY = 8, LAST_HOUR = 16;

    /** Every few minutes, something. */
    private static long nextIn(RandomSource r) {
        return 20L * 60 * 3 + r.nextInt(20 * 60 * 3);
    }

    // ================================================================ orders and progress

    static void onAssign(ServerPlayer player, HauntData data) {
        long now = player.getServer().overworld().getGameTime();
        data.nextProxyTalk = now + nextIn(player.getRandom());
        if (!Proxy.geared(player, data)) {
            String what = !MaskItem.wearing(player) && Proxy.needsHood(data) && !Proxy.wearingHood(player) ? "your mask and your hood"
                    : !MaskItem.wearing(player) ? "your mask" : "your hood";
            Correspondence.later(player, 60, p -> Him.whisper(p, "and put on " + what + " before you start. no one sees your face."));
        }
    }

    /** Some of it is done (and it counted). Not a running count: just how it feels to him. */
    static void onProgress(ServerPlayer player, HauntData data) {
        RandomSource r = player.getRandom();
        int goal = Math.max(1, data.missionGoal), done = data.missionProgress;
        if (goal >= 3 && done * 2 >= goal && (data.missionNotes & HALFWAY) == 0) {
            data.missionNotes |= HALFWAY;
            say(player, r, "halfway. don't slow down.", "good. keep going.", "you're getting faster at this.");
        } else if (goal >= 2 && goal - done == 1 && (data.missionNotes & ALMOST) == 0) {
            data.missionNotes |= ALMOST;
            say(player, r, "almost. finish it.", "nearly. don't stop now.", "one last thing and you can rest.");
        } else if (r.nextInt(5) == 0) {
            say(player, r, "yes.", "good.", "again.", "i saw that.", "quietly.");
        }
    }

    static void onLevelUp(ServerPlayer player, HauntData data) {
        Correspondence.later(player, 80, p -> say(p, p.getRandom(),
                "you've done well. so i'll ask more of you now. and give you less time.",
                "you're better at this than the last one. the work will be harder from now on.",
                "i trust you more. that's not good news for you."));
    }

    // ================================================================ every second

    static void tick(ServerPlayer player, HauntData data, long now) {
        RandomSource r = player.getRandom();
        Proxy.Mission m = Proxy.Mission.byName(data.missionType);
        if (m != null && data.missionStart > 0 && data.missionDeadline > data.missionStart) {
            long total = data.missionDeadline - data.missionStart, left = data.missionDeadline - now;
            if (left <= 1200 && (data.missionNotes & LAST_HOUR) == 0) {
                data.missionNotes |= LAST_HOUR | LAST_DAY | HALF_TIME;
                say(player, r, "the sun is going down on your time.", "i'm already waiting for you.", "hurry.");
                return;
            }
            if (left <= HauntData.DAY && total > HauntData.DAY * 3 / 2 && (data.missionNotes & LAST_DAY) == 0) {
                data.missionNotes |= LAST_DAY | HALF_TIME;
                say(player, r, "one day left. don't make me come for you.", "by tomorrow. you remember what happens if not.",
                        "a day. that's all you have left.");
                return;
            }
            if (left <= total / 2 && (data.missionNotes & HALF_TIME) == 0) {
                data.missionNotes |= HALF_TIME;
                say(player, r, "half your time is gone.", "you're taking your time. i'm counting it.", "time's passing. i'm still waiting.");
                return;
            }
        }
        if (data.nextProxyTalk == 0) data.nextProxyTalk = now + nextIn(r);
        if (now < data.nextProxyTalk || player.isSleeping()) return;
        data.nextProxyTalk = now + nextIn(r);
        remark(player, data, m, now);
    }

    /** Something about where you are and what you're doing. */
    private static void remark(ServerPlayer player, HauntData data, Proxy.Mission m, long now) {
        RandomSource r = player.getRandom();
        var level = player.serverLevel();
        List<String> lines = new ArrayList<>();
        // what's going on around you comes first
        if (player.getHealth() < player.getMaxHealth() * 0.35f) {
            say(player, r, "don't die. i'm not finished with you.", "careful. i still need you.", "you're bleeding. stop being careless.");
            return;
        }
        if (Sickness.sick(data)) {
            say(player, r, "you still feel it, don't you. good.", "that cough is my disappointment.", "it passes when i say it passes.");
            return;
        }
        if (Thirst.stage(data, now) != Thirst.Stage.FINE) {
            say(player, r, "you're shaking. you know what you need.", "go and drink. then come back to work.",
                    "you can't do without it now. neither can i.");
            return;
        }
        ServerPlayer near = null;
        for (ServerPlayer other : level.players()) {
            if (other != player && !other.isSpectator() && other.distanceTo(player) < 24) near = other;
        }
        if (near != null && r.nextBoolean()) {
            String n = near.getGameProfile().getName();
            say(player, r, n + " doesn't know what you are. keep it that way.", "smile at " + n + ". they trust you.",
                    "be careful around " + n + ". they ask too many questions.", "does " + n + " know where you go at night?");
            return;
        }
        if (m != null && !Proxy.geared(player, data) && r.nextBoolean()) {
            say(player, r, "where is your face?", "you're not dressed for my work.", "put it on. i don't like seeing you without it.");
            return;
        }
        if (!level.getEntitiesOfClass(AbstractVillager.class, player.getBoundingBox().inflate(32)).isEmpty() && r.nextBoolean()) {
            say(player, r, "they lock their doors at night. it doesn't help them.", "listen to them. they think they're safe.",
                    "so many little houses.");
            return;
        }
        boolean night = !level.isDay(), outside = level.canSeeSky(player.blockPosition().above());
        if (m == null) {
            lines.add("rest. i'll have something for you soon.");
            lines.add("don't wander too far. i'll need you.");
            lines.add("i'm thinking about what you'll do next.");
            lines.add("you're quiet when you're not working. i like that.");
            if (night) lines.add("the night is ours. stay where i can see you.");
        } else {
            switch (m) {
                case KILL_VILLAGERS -> { lines.add("they won't miss them. the village will."); lines.add("quietly. at night."); }
                case STALK -> { lines.add("closer. they don't know how close you are."); lines.add("tell me what they do when they think they're alone."); }
                case DELIVER_GIFT -> { lines.add("don't open it. it isn't yours."); lines.add("leave it where they'll find it when they wake."); }
                case KILL_VILLAGE -> { lines.add("every one. even the ones who beg."); lines.add("when it's quiet there, i'll walk through it."); }
                case KILL_PLAYER -> { lines.add(data.missionTarget + " is getting careless."); lines.add("you know where " + data.missionTarget + " sleeps."); }
                case MARK_TREES -> { lines.add("my sign. on every tree you pass."); lines.add("press harder. i want it to last."); }
                case POST_SIGNS -> { lines.add("let them read it and wonder who wrote it."); lines.add("where they'll see it in the morning."); }
                case NAIL_PAGES -> { lines.add("my pages, where they sleep."); lines.add("they'll take them down. that's fine. they'll have read them."); }
                case BUILD_ALTAR -> { lines.add("i want to see it finished."); lines.add("dead wood. my mark on top. you have the drawing."); }
                case BUILD_TOTEMS -> { lines.add("close together. a circle."); lines.add("they're for me. make them stand straight."); }
                case LURE -> { lines.add("bring " + data.missionTarget + " to the trees. smile at them."); lines.add("tell " + data.missionTarget + " you found something in the woods."); }
                case STEAL -> { lines.add("they won't notice. and if they do, they'll blame each other."); lines.add("take it while they sleep."); }
                case BRING_BODY -> { lines.add("carry it carefully. it's mine."); lines.add("under my mark. then walk away and don't look back."); }
                case HANG_BODY -> { lines.add("where they'll see it in the morning."); lines.add("let them wonder who's next."); }
                case BRING_BLOOD -> { lines.add("a hook. a cauldron. a sharp edge."); lines.add("don't drink it all yourself."); }
                case BREAK_WARDS -> { lines.add("the smoke. the salt. i can't come in. you can."); lines.add("break it all. then i'll visit.");
                    lines.add("they think it keeps them safe. show them."); }
                case SACRIFICE -> { lines.add("sixty-four. not sixty-three."); lines.add("dig. i know you can find them."); lines.add("the circle is waiting."); }
                case CUSTOM -> { lines.add("do what i asked."); lines.add("i'll know when it's done."); lines.add("i haven't forgotten what i asked of you."); }
            }
            lines.add("i'm watching you work.");
            lines.add("you work well when you're afraid.");
            if (night && outside) lines.add("the dark suits you.");
        }
        if (level.isRaining() && outside) lines.add("the rain hides your footsteps. use it.");
        if (!outside && player.getY() < 40) lines.add("come up. i can't see you down there.");
        if (MaskItem.wearing(player)) lines.add("i like you better with my face on.");
        Him.whisper(player, lines.get(r.nextInt(lines.size())));
    }

    // ================================================================ when they speak to him

    /** His answer to his proxy (when there's no AI to write one), or null to answer as he would anyone. */
    public static String reply(String message, ServerPlayer player, HauntData data) {
        RandomSource r = player.getRandom();
        String t = " " + message.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9' ]", " ").replaceAll("\\s+", " ").trim() + " ";
        Proxy.Mission m = Proxy.Mission.byName(data.missionType);
        long now = player.getServer().overworld().getGameTime();
        if (has(t, "what do you want", "what now", "mission", "task", "job", "orders", "what should i do", "what do i do", "anything for me")) {
            return m == null ? pick(r, "nothing yet. wait for me.", "rest. i'll tell you when.", "not now. soon.")
                    : Proxy.shortOrder(data) + (r.nextBoolean() ? " your journal has the rest." : "");
        }
        if (has(t, "done", "finished", "did it", "i did", "completed")) {
            if (m == null) return pick(r, "i know. i was watching.", "yes. you did.");
            return pick(r, "no you haven't.", "not yet. i'm still waiting.", "you're not finished. don't lie to me.");
        }
        if (has(t, "how long", "how much time", "deadline", "time left")) {
            if (m == null) return "no time at all. there's nothing to do yet.";
            double days = Math.max(0, data.missionDeadline - now) / (double) HauntData.DAY;
            return days < 1 ? "less than a day. hurry." : String.format(Locale.ROOT, "about %d days. don't waste them.", Math.round(days));
        }
        if (has(t, " no ", "won't", "wont", "refuse", "i quit", "not doing", "make me")) {
            return pick(r, "you don't say no to me.", "say that again. i dare you.", "you belong to me. you'll do it.");
        }
        if (has(t, "tired", " rest", "break", "sleepy", "exhausted")) {
            return m == null ? "then rest. while i let you." : pick(r, "you rest when i say.", "after. finish first.");
        }
        if (has(t, "sorry", "my bad", "forgive")) return pick(r, "do better.", "don't be sorry. be faster.");
        if (has(t, "mask", "hood")) return pick(r, "wear it. always, when you work.", "it's your face now.");
        if (has(t, "love you", "i like you", "miss you", "marry")) return pick(r, "not like that. you work for me.", "that isn't what this is.");
        if (has(t, " why ")) return pick(r, "because i asked.", "you don't need to know why.");
        if (has(t, "who are you", "your name", "what are you")) return pick(r, "your master. that's all you need.", "the one you work for.");
        if (has(t, " hi ", " hello ", " hey ", " yo ", " sup ")) return pick(r, "work.", "you called?", "i'm here. what is it.");
        if (r.nextBoolean()) {
            return pick(r, "less talking. more work.", "i'm listening. i'm always listening.", "is that why you called me?",
                    "get back to work.", "don't waste my time.");
        }
        return null;
    }

    // ================================================================ helpers

    private static boolean has(String t, String... words) {
        for (String w : words) if (t.contains(w)) return true;
        return false;
    }

    private static String pick(RandomSource r, String... lines) {
        return lines[r.nextInt(lines.length)];
    }

    private static void say(ServerPlayer player, RandomSource r, String... lines) {
        Him.whisper(player, pick(r, lines));
    }
}
