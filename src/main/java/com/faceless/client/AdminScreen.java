package com.faceless.client;

import com.faceless.network.AdminActionPayload;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * /faceless admin: dark see-through panels, one per kind of thing you can do, that you can drag around
 * (by the title) and fold up (click the title). Hover anything to see what it does. Pick a player
 * on the left; every button acts on them. The server does the work (haunt/AdminPanel) and only for
 * operators.
 */
public final class AdminScreen extends Screen {
    private static final int W = 134, ROW = 12, FIELD = 16, HEAD = 14, GAP = 6;
    private static final int BG = 0xEC101014, HEAD_BG = 0xF0181820, TEXT = 0xFFE6E6E6, DIM = 0xFF8C8C96, HOVER = 0x38FFFFFF;
    private static final long DAY = 24000;
    private static final long[] DEADLINES = {DAY / 4, DAY / 2, DAY, 2 * DAY, 3 * DAY, 5 * DAY, 7 * DAY};
    private static final String[] DEADLINE_NAMES = {"1/4 day (5 min)", "1/2 day (10 min)", "1 day (20 min)", "2 days", "3 days", "5 days", "7 days"};

    // remembered while the game runs: where you left the panels, what's folded, who's picked, drafts
    private static final Map<String, int[]> POS = new HashMap<>();
    private static final Set<String> FOLDED = new HashSet<>();
    private static final List<String> ORDER = new ArrayList<>();
    private static String selected = "";
    private static int deadline = 2, reward = 0, fakeFrom = 0;
    private static final String[] REWARDS = {"his usual", "item in my hand", "nothing"};
    private static String messageDraft = "", questDraft = "";

    private CompoundTag state;
    private final List<Panel> panels = new ArrayList<>();
    private final Set<String> expanded = new HashSet<>();
    private EditBox message, quest, jobs;
    private Panel dragging;
    private int dragDx, dragDy, pressX, pressY, ticks;
    private static boolean firstLayout = true;
    private String status = "Pick a player, then a button. Hover anything to see what it does.";

    private AdminScreen(CompoundTag state) {
        super(Component.literal("Faceless admin"));
        this.state = state;
    }

    /** From the server: open the panel (after /faceless admin) or refresh it if it's up. */
    public static void show(CompoundTag state) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof AdminScreen open) open.update(state);
        else if (state.getBoolean("open")) mc.setScreen(new AdminScreen(state));
    }

    private void update(CompoundTag s) {
        state = s;
        String st = s.getString("status");
        if (!st.isEmpty()) status = st;
        build();
    }

    @Override
    protected void init() {
        message = new EditBox(font, 0, 0, W - 8, FIELD - 4, Component.literal("What he says"));
        message.setMaxLength(1000);
        message.setHint(Component.literal("what he says...").withStyle(s -> s.withColor(0x707078)));
        message.setValue(messageDraft);
        quest = new EditBox(font, 0, 0, W - 8, FIELD - 4, Component.literal("Custom quest"));
        quest.setMaxLength(200);
        quest.setHint(Component.literal("your quest, in his words...").withStyle(s -> s.withColor(0x707078)));
        quest.setValue(questDraft);
        jobs = new EditBox(font, 0, 0, W - 8, FIELD - 4, Component.literal("Jobs done"));
        jobs.setMaxLength(5);
        jobs.setFilter(t -> t.matches("\\d*"));
        jobs.setHint(Component.literal("type a number of jobs...").withStyle(s -> s.withColor(0x707078)));
        addRenderableWidget(message);
        addRenderableWidget(quest);
        addRenderableWidget(jobs);
        build();
    }

    @Override
    public void removed() {
        if (message != null) messageDraft = message.getValue();
        if (quest != null) questDraft = quest.getValue();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void tick() {
        if (++ticks % 40 == 0) send("refresh", ""); // keep the player cards current
    }

    // ================================================================ what's on the panels

    private static final class Row {
        final String text, tip;
        final Runnable click, left, right;
        final int color, height;
        final String field; // a text box sits here
        String text2, tip2; // a second item in the right half (two to a row)
        Runnable delete; // a small x at the right end

        Row(String text, String tip, Runnable click, Runnable left, Runnable right, int color, int height, String field) {
            this.text = text;
            this.tip = tip;
            this.click = click;
            this.left = left;
            this.right = right;
            this.color = color;
            this.height = height;
            this.field = field;
        }
    }

    private final class Panel {
        final String id, title;
        final int accent;
        int x, y;
        final List<Row> rows = new ArrayList<>();

        Panel(String id, String title, int accent) {
            this.id = id;
            this.title = title;
            this.accent = accent;
        }

        int height() {
            if (FOLDED.contains(id)) return HEAD;
            int h = HEAD + 3;
            for (Row r : rows) h += r.height;
            return h;
        }

        void button(String text, String tip, Runnable click) {
            rows.add(new Row(text, tip, click, null, null, TEXT, ROW, null));
        }

        void danger(String text, String tip, Runnable click) {
            rows.add(new Row(text, tip, click, null, null, 0xFFFF6A6A, ROW, null));
        }

        void info(String text, int color) {
            rows.add(new Row(text, null, null, null, null, color, ROW, null));
        }

        void spinner(String text, String tip, Runnable left, Runnable right) {
            rows.add(new Row(text, tip, null, left, right, TEXT, ROW, null));
        }

        void expand(String key, String text, String tip) {
            boolean open = expanded.contains(key);
            rows.add(new Row((open ? "▾ " : "▸ ") + text, tip, () -> {
                if (!expanded.remove(key)) expanded.add(key);
                build();
            }, null, null, TEXT, ROW, null));
        }

        /** A saved quest: click to give it, the x at the end to delete it. */
        void quest(String text, String tip, Runnable give, Runnable delete) {
            Row r = new Row(text, tip, give, null, null, TEXT, ROW, null);
            r.delete = delete;
            rows.add(r);
        }

        /** Two buttons side by side (long lists take half the room). */
        void pair(String a, String tipA, Runnable clickA, String b, String tipB, Runnable clickB) {
            Row r = new Row(a, tipA, null, clickA, clickB == null ? () -> {} : clickB, TEXT, ROW, null);
            r.text2 = b;
            r.tip2 = b == null ? tipA : tipB;
            rows.add(r);
        }

        void field(String which, String tip) {
            rows.add(new Row("", tip, null, null, null, TEXT, FIELD, which));
        }
    }

    private Panel panel(String id, String title, int accent) {
        Panel p = new Panel(id, title, accent);
        panels.add(p);
        return p;
    }

    private void build() {
        panels.clear();
        ListTag players = state.getList("players", Tag.TAG_COMPOUND);
        CompoundTag sel = null;
        for (int i = 0; i < players.size(); i++) if (players.getCompound(i).getString("id").equals(selected)) sel = players.getCompound(i);
        if (sel == null && !players.isEmpty()) {
            sel = players.getCompound(0);
            selected = sel.getString("id");
        }
        String who = sel == null ? "them" : sel.getString("name");

        Panel ps = panel("players", "PLAYERS", 0xFFE6E6E6);
        for (int i = 0; i < players.size(); i++) {
            CompoundTag c = players.getCompound(i);
            boolean on = c.getString("id").equals(selected);
            String id = c.getString("id"), name = c.getString("name");
            ps.rows.add(new Row((on ? "▶ " : "   ") + name, "Pick " + name + ". Every button acts on whoever is picked.",
                    () -> {
                        selected = id;
                        build();
                    }, null, null, on ? 0xFFFFD27A : TEXT, ROW, null));
        }
        if (sel != null) {
            ps.info("", DIM);
            for (Tag t : sel.getList("info", Tag.TAG_STRING)) {
                for (FormattedCharSequence line : font.split(Component.literal(t.getAsString()), W - 10)) {
                    ps.rows.add(new Row(plain(line), null, null, null, null, 0xFFB4B4BE, 10, null));
                }
            }
        }

        Panel him = panel("him", "SLENDER MAN", 0xFFC81E1E);
        boolean being = state.getBoolean("him");
        him.rows.add(new Row(being ? "■ Stop being him" : "■ Become him", being
                ? "Back to being yourself (your own hotbar back, no more flying)."
                : "You turn into him: everyone sees Slender Man where you stand, nothing can hurt you, you can fly, "
                        + "and your hotbar becomes his abilities: scroll or press a number to pick one, click to use it on whoever "
                        + "you look at. (Also /faceless become.)", act("become", ""), null, null, 0xFFFF5050, ROW, null));
        him.button("Stalk them", "He appears near " + who + ", watching from the treeline.", act("stalk", ""));
        him.expand("scares", "Scares", "Open the list of his scares. Click one to play it on " + who + " right now.");
        if (expanded.contains("scares")) {
            ListTag kinds = state.getList("scares", Tag.TAG_STRING);
            for (int i = 0; i < kinds.size(); i += 2) {
                String a = kinds.getString(i), b = i + 1 < kinds.size() ? kinds.getString(i + 1) : null;
                him.pair("  " + nice(a), scareTip(a, who), act("scare", a),
                        b == null ? null : nice(b), b == null ? null : scareTip(b, who), b == null ? null : act("scare", b));
            }
        }
        him.button("Jumpscare", "He comes for " + who + ": his own body, right in their face, with a scream. Only they see it. Most ways are built up to "
                + "first (their lamps burn low, the world goes quiet, their heartbeat). Which way is picked at random (the seven below).", act("jumpscare", ""));
        him.pair("  rush", "He's standing far off down the way " + who + " is looking. The picture cuts and he's nearer, and again; then he comes down on them.", act("jumpscare", "1"),
                "behind them", "Breathing at " + who + "'s back, and nothing else, until they turn round: he's bent down to their face, head on one side. If they won't turn, he turns them.", act("jumpscare", "2"));
        him.pair("  hands", "His long fingers come past " + who + "'s face from behind and close over their eyes. When they open, he's in front of them.", act("jumpscare", "3"),
                "fake-out", "It all builds up on " + who + ", then lets go. Nothing. Then he's standing at the very edge of what they can see; looking at him sets him off.", act("jumpscare", "4"));
        him.pair("  crawl", "He's down on all fours on the ground ahead of " + who + " and comes at them in sudden starts, then rears up in their face. (Needs some open ground ahead.)", act("jumpscare", "5"),
                "above", "Something creaks over " + who + "'s head. He's hanging there upside down, and drops on them.", act("jumpscare", "6"));
        him.button("  blink", who + "'s eyes close by themselves for a moment. The second time they open, he's bent over them, perfectly still and silent, for a long second.", act("jumpscare", "7"));
        him.button("Nightmare", "Puts " + who + " in one of his nightmares, right now: everything goes black around them and he's standing "
                + "close by, behind them if he can be. He only moves while they look away (they hear him step closer); staring at him "
                + "too long, or letting him reach them, and he has them (his face, a scream). Keep him in sight without staring "
                + "(glance, look away, glance back), or get 40 blocks away, and after half a minute or so they wake up. "
                + "Nobody gets hurt. (Also /faceless nightmare.)", act("nightmare", ""));
        him.button("Call to the trees", "He stands at the edge of the trees near " + who + ", beckoning them over (\"come to the trees.\"). "
                + "If they walk to him (not run), he leads them to one of his trees.", act("call", ""));
        int stage = sel == null ? -1 : sel.getInt("stage");
        him.spinner("Stage  ◀ " + (stage < 0 ? "auto" : String.valueOf(stage)) + " ▶",
                "How bold he is with " + who + ": 0 only signs, 1 far off in the trees, 2 closer, 3 punishes staring. "
                        + "Auto follows the days. Click the left or right side.",
                act("stage", String.valueOf(Math.max(-1, stage - 1))), act("stage", String.valueOf(Math.min(3, stage + 1))));
        him.expand("sanity", "Sanity", "How sane " + who + " is. It falls in the dark and near him, and comes back in daylight, with company and with sleep."
                + " The lower it is, the more they hear and see things that aren't there (only they do).");
        if (expanded.contains("sanity")) {
            him.button("    Sane (100)", "Back to normal: nothing that isn't there.", act("sanity", "100"));
            him.button("    Shaken (60)", "They start hearing things: steps, doors, something behind them.", act("sanity", "60"));
            him.button("    Seeing things (35)", "Things come at them out of the dark and vanish; ore that's only stone; doors open by themselves.", act("sanity", "35"));
            him.button("    Gone (5)", "All of it, often; the lights go out around them; the edges of their sight darken with their heartbeat.", act("sanity", "5"));
        }
        him.button("Leave them alone", "He backs off from " + who + " for a day: no sightings, no scares, tension reset.", act("calm", ""));
        him.danger("Cheese pull", "He comes up behind " + who + " and tears them in half. They really die.", act("cheesepull", ""));
        him.expand("tears", "Tear apart", "Pick how he tears " + who + " apart. They really die.");
        if (expanded.contains("tears")) {
            him.danger("    at the waist", "Torn in two at the waist. They really die.", act("tear", "WAIST"));
            him.danger("    split down the middle", "Split in two, head to toe. They really die.", act("tear", "SPLIT"));
            him.danger("    head off", "Their head comes off. They really die.", act("tear", "HEAD"));
        }

        Panel woods = panel("woods", "THE WOODS", 0xFF3CB371);
        woods.button("Send into the woods", "Takes " + who + " to the Dead Forest right now (as if they'd found all eight pages).", act("forest_in", ""));
        woods.button("Let them out", "Brings " + who + " home from the woods straight away, with all their things.", act("forest_out", ""));
        woods.button("Door in front of them", "Opens the way out of the woods a few steps in front of " + who + ". They walk through it to leave.", act("forest_door", ""));
        woods.button("Refill their flashlight", "Gives " + who + "'s flashlight in the woods a full battery.", act("forest_light", ""));

        Panel pages = panel("pages", "PAGES", 0xFFE8D9A8);
        pages.button("Page near them now", "Nails one of his pages to a tree (or wall) near " + who + ", somewhere they aren't looking.", act("page_near", ""));
        pages.button("Page where I look", "Nails " + who + "'s page to the block you're looking at (the side facing you). Anyone can still take it.", act("page_here", ""));
        pages.button("Take their page down", "Removes the page waiting for " + who + ". The next one comes in about a day.", act("page_remove", ""));
        int count = sel == null ? 0 : sel.getInt("pages");
        pages.spinner("Taken  ◀ " + count + "/8 ▶", "How many pages " + who + " has. Eight takes them to the woods, so this goes up to seven. Click the left or right side.",
                act("page_count", String.valueOf(Math.max(0, count - 1))), act("page_count", String.valueOf(Math.min(7, count + 1))));
        boolean paused = sel != null && sel.getBoolean("paused");
        pages.button(paused ? "Resume their pages" : "Pause their pages", paused
                ? "Pages start coming for " + who + " again (the first in a few seconds)."
                : "No more pages are left for " + who + " until you resume. They can still take other people's pages.",
                act(paused ? "page_resume" : "page_pause", ""));
        pages.button("Take me to their page", "Teleports you right in front of the page waiting for " + who + ".", act("page_goto", ""));

        Panel quests = panel("quests", "QUESTS", 0xFF9B6BFF);
        boolean proxy = sel != null && sel.getBoolean("proxy");
        quests.button(proxy ? "Release them" : "Make them his proxy", proxy
                ? who + " stops working for him (and he starts haunting them again)."
                : who + " becomes his proxy: he stops haunting them and gives them work instead. Any quest you give does this too.",
                act(proxy ? "proxy_off" : "proxy_on", ""));
        quests.spinner("Time ◀ " + DEADLINE_NAMES[deadline] + " ▶", "How long they get for the next quest you give (an in-game day is 20 minutes). Click the left or right side.",
                () -> {
                    deadline = Math.max(0, deadline - 1);
                    build();
                }, () -> {
                    deadline = Math.min(DEADLINES.length - 1, deadline + 1);
                    build();
                });
        quests.spinner("Reward ◀ " + REWARDS[reward] + " ▶", "What they get for the next quest you give: his usual reward, "
                + "a copy of whatever you're holding when you give it, or nothing. Click the left or right side.", () -> {
                    reward = (reward + REWARDS.length - 1) % REWARDS.length;
                    build();
                }, () -> {
                    reward = (reward + 1) % REWARDS.length;
                    build();
                });
        quests.expand("missions", "His missions", "Open his missions. Click one to give it to " + who + ", with the time above.");
        if (expanded.contains("missions")) {
            for (Tag t : state.getList("missions", Tag.TAG_STRING)) {
                String m = t.getAsString();
                quests.button("    " + nice(m), missionTip(m), act("mission", m + "|" + DEADLINES[deadline] + "|" + reward));
            }
        }
        quests.field("quest", "Type what he wants from them, in his words. They'll hear it from him, and it goes in their journal.");
        quests.button("Give this quest", "Gives " + who + " the quest you typed above, with the time above. You decide when it's done: use the buttons below.",
                () -> send("custom", DEADLINES[deadline] + "|" + reward + "|" + quest.getValue()));
        quests.button("Save this quest", "Keeps the quest you typed (with the time and reward above) to give again later, to anyone. "
                + "Saved quests are kept with the world, for every admin, and show up on his hotbar too.",
                () -> send("quest_save", DEADLINES[deadline] + "|" + reward + "|" + quest.getValue()));
        ListTag saved = state.getList("saved", Tag.TAG_COMPOUND);
        quests.expand("saved", "Saved quests (" + saved.size() + ")", "Your saved quests. Click one to give it to " + who + "; the x deletes it.");
        if (expanded.contains("saved")) {
            if (saved.isEmpty()) quests.info("    none yet", DIM);
            for (int i = 0; i < saved.size(); i++) {
                CompoundTag q = saved.getCompound(i);
                String text = q.getString("text"), idx = String.valueOf(i);
                quests.quest("  " + font.plainSubstrByWidth(text, W - 26), "\"" + text + "\"\nTime: " + days(q.getLong("time"))
                        + "\nReward: " + q.getString("reward") + "\n\nClick to give it to " + who + ". The x deletes it.",
                        act("quest_saved", idx), () -> send("quest_delete", idx));
            }
        }
        if (sel != null && sel.getBoolean("quest")) {
            int done = sel.getInt("qDone"), goal = sel.getInt("qGoal");
            quests.spinner("Done  ◀ " + done + "/" + goal + " ▶", "How much of their current quest " + who + " has done. Reaching the full amount "
                    + "finishes it (with the reward). Click the left or right side.",
                    act("quest_progress", String.valueOf(Math.max(0, done - 1))), act("quest_progress", String.valueOf(done + 1)));
            quests.spinner("Needed  ◀ " + goal + " ▶", "How much the current quest needs in all. Click the left or right side.",
                    act("quest_goal", String.valueOf(Math.max(1, goal - 1))), act("quest_goal", String.valueOf(goal + 1)));
        }
        if (sel != null) {
            int done = sel.getInt("jobs"), fav = com.faceless.haunt.Favorite.JOBS;
            quests.spinner("Total jobs  ◀ " + done + "/" + fav + " ▶", "How many jobs " + who + " has finished for him in all. Every 3 is a level "
                    + "(he trusts them with more); at " + fav + " they're his favorite. Click the left or right side, or type a number below.",
                    act("jobs_done", String.valueOf(Math.max(0, done - 1))), act("jobs_done", String.valueOf(done + 1)));
            quests.field("jobs", "Type how many jobs " + who + " has done for him in all (" + fav + " makes them his favorite), then click Set.");
            quests.button("Set total jobs", "Sets " + who + "'s total jobs done to the number you typed above.",
                    () -> { if (!jobs.getValue().isEmpty()) send("jobs_done", jobs.getValue()); });
        }
        if (sel != null && sel.getBoolean("vq")) {
            int vd = sel.getInt("vqDone"), vg = sel.getInt("vqGoal");
            quests.spinner("Villager job  ◀ " + vd + "/" + vg + " ▶", "How much of the job one of his villagers gave " + who
                    + " is done. Click the left or right side.",
                    act("vq_progress", String.valueOf(Math.max(0, vd - 1))), act("vq_progress", String.valueOf(Math.min(vg, vd + 1))));
        }
        quests.button("Mark done", "Says " + who + " did it: he praises them and gives them a reward.", act("quest_done", ""));
        quests.danger("Mark failed", "Says " + who + " failed: their sickness gets a stage worse and he hunts them for a night.", act("quest_fail", ""));
        quests.button("Take it back", "Cancels " + who + "'s quest. No reward, no punishment.", act("quest_cancel", ""));

        Panel words = panel("words", "SPEAK AS HIM", 0xFFA8A8B4);
        words.field("message", "Type what he says. Then pick how they get it below.");
        words.button("Whisper to them", "Shows up in " + who + "'s chat as his whisper, with his hum behind them.", () -> send("say", message.getValue()));
        words.button("Whisper to everyone", "Every player gets it as his whisper.", () -> send("say_all", message.getValue()));
        words.button("Note on a tree", "Nails it to a tree near " + who + " as a page only they can see and read.", () -> send("note", message.getValue()));
        words.button("Book in a chest", "Slips it into a chest or barrel near " + who + " (the one they're looking at, if any) as a book.", () -> send("book", message.getValue()));
        words.button("On their screen", "Shows it in big red letters across " + who + "'s screen.", () -> send("title", message.getValue()));
        ListTag names = state.getList("names", Tag.TAG_STRING);
        if (!names.isEmpty()) {
            fakeFrom = Math.floorMod(fakeFrom, names.size());
            String from = names.getString(fakeFrom);
            words.info("  as someone else:", DIM);
            words.spinner("From ◀ " + from + " ▶", "Whose name the fake chat line shows. Click the left or right side.", () -> {
                fakeFrom--;
                build();
            }, () -> {
                fakeFrom++;
                build();
            });
            words.button("Fake chat to them", "The text above appears in " + who + "'s chat as if " + from + " said it (only " + who + " sees it).",
                    () -> send("fakechat", from + "|" + message.getValue()));
            words.button("Fake chat to everyone", "Everyone sees " + from + " say the text above (except it was you).",
                    () -> send("fakechat_all", from + "|" + message.getValue()));
        }

        Panel settings = panel("settings", "SETTINGS", 0xFF4A9BE8);
        int rarity = state.getInt("rarity"), quiet = state.getInt("quiet");
        settings.spinner("Spacing ◀ " + rarity + " ▶", "How far apart everything he does is, for everyone: 1 often, 5 normal, 20 rarely. Pages come about "
                        + "a day apart at 5. Saved to the config.", () -> send("set_rarity", String.valueOf(rarity - 1)), () -> send("set_rarity", String.valueOf(rarity + 1)));
        settings.spinner("Quiet days ◀ " + quiet + " ▶", "How many in-game days a new player gets before he starts (no pages either). Saved to the config.",
                () -> send("set_quiet", String.valueOf(quiet - 1)), () -> send("set_quiet", String.valueOf(quiet + 1)));
        boolean subtle = state.getBoolean("subtle");
        settings.button("Hints: " + (subtle ? "minimal" : "shown"), "Whether players see small hints on screen (like \"a door has opened\" and the page counter).",
                () -> send("set_subtle", String.valueOf(!subtle)));

        Panel regard = panel("regard", "HIM & ENDINGS", 0xFFB0B0C0);
        int affection = sel == null ? 0 : sel.getInt("affection");
        regard.spinner("Regard ◀ " + affection + " ▶", "What he thinks of " + who + ", from -100 (hates them) to " + com.faceless.haunt.Him.CEILING
                        + " (wary: as warm as he ever gets). Below -40 he's hostile. Steps of 1 (hold Shift for 10); click the left or right side.",
                () -> send("affection", String.valueOf(Math.max(-100, affection - (hasShiftDown() ? 10 : 1)))),
                () -> send("affection", String.valueOf(Math.min(com.faceless.haunt.Him.CEILING, affection + (hasShiftDown() ? 10 : 1)))));
        regard.button("Talk to them", "He starts one of his conversations with " + who + " (they pick their answers).", act("talk", ""));
        regard.button("Make them his favorite", "Counts " + who + " as having done " + com.faceless.haunt.Favorite.JOBS + " jobs for him (they become"
                + " his proxy if they aren't): rare gifts by their bed, and lighter punishments.", act("favorite", ""));
        regard.button("No longer his favorite", "Takes away " + who + "'s place as his favorite (one job short of it): no more gifts,"
                + " punishments as heavy as anyone's. They stay his proxy.", act("unfavorite", ""));
        regard.button("A gift by their bed", "Leaves " + who + " one of his favorite's gifts by their bed (or in their pocket).", act("gift", ""));
        regard.button("A tape of them sleeping", "Leaves a tape on " + who + "'s pillow: their house at night, filmed nearer each time (4 in all).", act("tape", ""));
        regard.button("Fought him: yes / no", "Whether " + who + " has ever hurt him. If they have, the last trip ends on his tree;"
                + " if not, they wake up wearing his mask.", act("fought", ""));
        regard.button("Next trip: no door", "Counts " + who + " as having escaped three times: the next trip into his woods has no door.", act("lasttrip", ""));
        regard.button("Obsession: " + who, state.getString("obsession") + " Click to make " + who + " the one he's obsessed with (starting over"
                + " from the beginning).", act("obsess", ""));
        regard.button("    Obsession: next step", "Moves his obsession with " + who + " on a step: watched, then jealous (he takes their pets, their"
                + " village, their friends), then possessive, then he asks them to come to his tree.", act("obsess_step", ""));
        regard.danger("    They give in", who + " goes to him: the Kept ending (real; Undo brings them back).", act("obsess_givein", ""));
        regard.danger("    They break it", "His love for " + who + " turns into a hunt to the death: he hates them, and comes for them.", act("obsess_break", ""));
        regard.button("    End the obsession", "He stops being obsessed with anyone (he may pick someone else in a week).", act("obsess_end", ""));
        regard.expand("endings", "Play an ending", "Open the endings. Click one to give it to " + who + " right now.");
        if (expanded.contains("endings")) {
            for (Tag t : state.getList("endings", Tag.TAG_STRING)) {
                String e = t.getAsString();
                boolean real = e.equals("PUT_ON_TREE") || e.equals("BECOMING_HIS") || e.equals("KEPT");
                if (real) regard.danger("    " + nice(e), endingTip(e), act("ending", e));
                else regard.button("    " + nice(e), endingTip(e), act("ending", e));
            }
        }
        regard.button("Undo their ending", "Takes back " + who + "'s ending: whatever it took away comes back, and the story goes on.", act("undo_ending", ""));

        Panel village = panel("villages", "VILLAGES", 0xFFC8A060);
        village.button("Make this villager his", "The villager you're looking at becomes one of his (click again to undo): an ordinary "
                + "villager by day who says odd things, masked at the edge of their village at night, with work to give.", act("v_his", ""));
        village.button("Put their mask on", "The villager you're looking at (one of his) puts his mask on and stands watch right where they are,"
                + " until dawn. Click again to take it off.", act("v_mask", ""));
        village.danger("Send them after " + who, "The villager you're looking at (one of his) comes for " + who + ": a little closer every time "
                + who + " looks away, perfectly still while watched. If they reach " + who + "'s back: the knife, and " + who + " dies.", act("v_hunt", ""));
        village.danger("He takes a villager", "He takes a villager from the village around " + who + ", right now. Missing posters go up nearby "
                + "and the other villagers talk about it.", act("v_take", ""));
        village.pair("Trusted", "The villagers don't suspect " + who + " of anything.", act("v_sus", "0"),
                "Suspected", "The villagers suspect " + who + " is his: whispers as they pass, the golem watches them, higher prices.", act("v_sus", "40"));
        village.button("They're sure", "The villagers are sure " + who + " is his: they run from " + who + " at night, the most frightened won't "
                + "trade, and the golem attacks if " + who + " wears his mask in the village.", act("v_sus", "80"));

        layout();
    }

    private static String days(long ticks) {
        for (int i = 0; i < DEADLINES.length; i++) if (DEADLINES[i] == ticks) return DEADLINE_NAMES[i];
        return String.format(Locale.ROOT, "%.1f days", ticks / (double) DAY);
    }

    private static String endingTip(String e) {
        return switch (e) {
            case "PUT_ON_TREE" -> "Their body goes on his tree near their bed, and they become a spectator. Undo (or a Totem of Undying put in"
                    + " their body) brings them back.";
            case "BECOMING_HIS" -> "They wake at home with his mask bound to their face, and work for him now. Undo frees them.";
            case "SET_FREE" -> "They stop being his proxy, as if someone took the mask from them: he leaves them alone after.";
            case "KEPT" -> "The dark romance's ending: they went to him, and he keeps them. They become a spectator and missing posters go up."
                    + " Undo brings them home.";
            default -> "Plays this ending.";
        };
    }

    /** Panels keep where you put them; new ones go in rows across the screen. */
    private void layout() {
        for (Panel p : panels) if (!ORDER.contains(p.id)) ORDER.add(p.id);
        panels.sort((a, b) -> Integer.compare(ORDER.indexOf(a.id), ORDER.indexOf(b.id)));
        int x = GAP, y = 24, rowH = 0;
        for (Panel p : panels) {
            int[] at = POS.get(p.id);
            if (at == null) {
                if (x + W > width - GAP && x > GAP) {
                    x = GAP;
                    y += rowH + GAP + 24; // (room for the panels above to grow a little)
                    rowH = 0;
                }
                at = new int[]{x, y};
                POS.put(p.id, at);
                x += W + GAP;
                rowH = Math.max(rowH, p.height());
            }
            p.x = Mth.clamp(at[0], 0, Math.max(0, width - W));
            p.y = Mth.clamp(at[1], -(p.height() - HEAD - 20), Math.max(0, height - HEAD - 16));
        }
        // The first time, on a small screen: fold what doesn't fit (from the last one back; never the players).
        if (firstLayout) {
            firstLayout = false;
            for (int i = panels.size() - 1; i > 0; i--) {
                boolean overflow = false;
                for (Panel p : panels) overflow |= p.y + p.height() > height - 16;
                if (!overflow) break;
                FOLDED.add(panels.get(i).id);
            }
        }
    }

    // ================================================================ drawing

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0x58000000);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        g.drawString(font, "FACELESS", GAP, 8, 0xFFC81E1E);
        g.drawString(font, "// admin   click a title to fold it, drag it to move it, scroll over it to slide it", GAP + font.width("FACELESS") + 4, 8, DIM);
        placeFields();
        Row hover = null;
        Panel hoverPanel = null;
        int z = 0;
        for (Panel p : panels) {
            // each panel a layer above the last (text and boxes are drawn in batches: without this, words
            // from a panel underneath would show through the one on top)
            g.pose().pushPose();
            g.pose().translate(0, 0, z += 30);
            drawPanel(g, p, mouseX, mouseY);
            g.pose().popPose();
            g.flush();
            Row r = rowAt(p, mouseX, mouseY);
            if (r != null) {
                hover = r;
                hoverPanel = p;
            }
        }
        g.fill(0, height - 14, width, height, 0xC0000000);
        g.drawString(font, status, GAP, height - 11, 0xFFE6E6E6);
        if (hover != null) {
            String tip = hover.text2 != null && hoverPanel != null && mouseX >= hoverPanel.x + W / 2 ? hover.tip2 : hover.tip;
            if (tip != null) g.renderTooltip(font, font.split(Component.literal(tip), 200), mouseX, mouseY);
        }
    }

    private void drawPanel(GuiGraphics g, Panel p, int mx, int my) {
        int h = p.height();
        g.fill(p.x, p.y, p.x + W, p.y + h, BG);
        g.fill(p.x, p.y, p.x + W, p.y + HEAD, HEAD_BG);
        g.fill(p.x, p.y + HEAD - 1, p.x + W, p.y + HEAD, p.accent);
        g.drawString(font, p.title, p.x + 5, p.y + 3, p.accent);
        g.drawString(font, FOLDED.contains(p.id) ? "+" : "-", p.x + W - 9, p.y + 3, DIM);
        if (FOLDED.contains(p.id)) return;
        int y = p.y + HEAD + 2;
        for (Row r : p.rows) {
            boolean active = r.click != null || r.left != null;
            boolean over = active && mx >= p.x && mx < p.x + W && my >= y && my < y + r.height;
            if (over) {
                if (r.text2 != null) {
                    boolean right = mx >= p.x + W / 2;
                    int x0 = right ? p.x + W / 2 : p.x + 1, x1 = right ? p.x + W - 1 : p.x + W / 2;
                    g.fill(x0, y, x1, y + r.height, HOVER);
                    g.fill(x0, y, x0 + 2, y + r.height, p.accent);
                } else {
                    g.fill(p.x + 1, y, p.x + W - 1, y + r.height, HOVER);
                    g.fill(p.x + 1, y, p.x + 3, y + r.height, p.accent);
                }
            }
            if (r.delete != null) {
                boolean onX = mx >= p.x + W - 14 && mx < p.x + W && my >= y && my < y + r.height;
                if (onX) g.fill(p.x + W - 14, y, p.x + W - 1, y + r.height, 0x60FF3030);
                g.drawString(font, "x", p.x + W - 10, y + (r.height - 8) / 2, 0xFFFF6A6A, false);
            }
            if (r.field != null) {
                EditBox box = box(r.field);
                box.render(g, mx, my, 0f);
            } else {
                g.drawString(font, r.text, p.x + 6, y + (r.height - 8) / 2, r.color, false);
                if (r.text2 != null) g.drawString(font, r.text2, p.x + W / 2 + 4, y + (r.height - 8) / 2, r.color, false);
            }
            y += r.height;
        }
    }

    private EditBox box(String which) {
        return which.equals("message") ? message : which.equals("jobs") ? jobs : quest;
    }

    /** The text boxes sit in their rows (and hide with a folded panel). */
    private void placeFields() {
        message.visible = false;
        quest.visible = false;
        jobs.visible = false;
        for (Panel p : panels) {
            if (FOLDED.contains(p.id)) continue;
            int y = p.y + HEAD + 2;
            for (Row r : p.rows) {
                if (r.field != null) {
                    EditBox box = box(r.field);
                    box.visible = true;
                    box.setX(p.x + 4);
                    box.setY(y + 2);
                    box.setWidth(W - 8);
                }
                y += r.height;
            }
        }
    }

    // ================================================================ mouse

    private Panel panelAt(double mx, double my) {
        for (int i = panels.size() - 1; i >= 0; i--) {
            Panel p = panels.get(i);
            if (mx >= p.x && mx < p.x + W && my >= p.y && my < p.y + p.height()) return p;
        }
        return null;
    }

    private Row rowAt(Panel p, double mx, double my) {
        if (FOLDED.contains(p.id) || mx < p.x || mx >= p.x + W || panelAt(mx, my) != p) return null;
        int y = p.y + HEAD + 2;
        for (Row r : p.rows) {
            if (my >= y && my < y + r.height) return r;
            y += r.height;
        }
        return null;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        Panel p = panelAt(mx, my);
        if (p == null) {
            setFocused(null);
            return super.mouseClicked(mx, my, button);
        }
        ORDER.remove(p.id); // to the front
        ORDER.add(p.id);
        panels.remove(p);
        panels.add(p);
        if (my < p.y + HEAD) {
            if (button == 1) {
                if (!FOLDED.remove(p.id)) FOLDED.add(p.id);
            } else {
                dragging = p;
                dragDx = (int) mx - p.x;
                dragDy = (int) my - p.y;
                pressX = (int) mx;
                pressY = (int) my;
            }
            return true;
        }
        Row r = rowAt(p, mx, my);
        if (r == null) return true;
        if (r.field != null) {
            EditBox box = box(r.field);
            setFocused(box);
            return box.mouseClicked(mx, my, button);
        }
        setFocused(null);
        if (r.delete != null && mx >= p.x + W - 14) {
            r.delete.run();
        } else if (r.left != null) {
            (mx < p.x + W / 2.0 ? r.left : r.right).run();
        } else if (r.click != null) {
            r.click.run();
        }
        return true;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging != null) {
            int x = Mth.clamp((int) mx - dragDx, 0, Math.max(0, width - W));
            int y = Mth.clamp((int) my - dragDy, 0, Math.max(0, height - HEAD - 16));
            POS.put(dragging.id, new int[]{x, y});
            dragging.x = x;
            dragging.y = y;
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        Panel p = panelAt(mx, my);
        if (p == null) return super.mouseScrolled(mx, my, scrollX, scrollY);
        int y = Mth.clamp(p.y + (int) Math.round(scrollY * 18), -(p.height() - HEAD - 20), height - HEAD - 16);
        POS.put(p.id, new int[]{p.x, y});
        p.y = y;
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        // a click on the title (not a drag) folds or unfolds it
        if (dragging != null && Math.abs(mx - pressX) < 3 && Math.abs(my - pressY) < 3 && !FOLDED.remove(dragging.id)) FOLDED.add(dragging.id);
        dragging = null;
        return super.mouseReleased(mx, my, button);
    }

    // ================================================================ talking to the server

    private Runnable act(String action, String arg) {
        return () -> send(action, arg);
    }

    private void send(String action, String arg) {
        PacketDistributor.sendToServer(new AdminActionPayload(action, selected, arg == null ? "" : arg));
    }

    // ================================================================ words

    private static String nice(String constant) {
        String s = constant.toLowerCase(Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String plain(FormattedCharSequence seq) {
        StringBuilder sb = new StringBuilder();
        seq.accept((index, style, cp) -> {
            sb.appendCodePoint(cp);
            return true;
        });
        return sb.toString();
    }

    private static String scareTip(String kind, String who) {
        return switch (kind) {
            case "FOOTSTEPS" -> "Footsteps right behind " + who + ".";
            case "CAVE" -> "A cave noise around " + who + ".";
            case "MUSIC_CUT" -> "The music stops dead for " + who + ".";
            case "KNOCK" -> "Knocking, close to " + who + ".";
            case "DRONE" -> "A low drone only " + who + " hears.";
            case "WHISPER" -> "His whispers around " + who + ".";
            case "BREATH" -> "Breathing right behind " + who + ".";
            case "FAKE_CHAT" -> "A fake chat message for " + who + ".";
            case "DOOR" -> "A door near " + who + " opens by itself.";
            case "STICKS" -> "Sticks arranged near " + who + ".";
            case "TORCHES" -> "Torches around " + who + " go out.";
            case "CHEST" -> "A chest near " + who + " gets rearranged.";
            case "GIFT" -> "He leaves " + who + " a gift by their bed.";
            case "SWEET" -> "Something sweet whispered to " + who + ".";
            case "MARK" -> "His mark appears on a tree or wall near " + who + ".";
            case "MIMIC" -> "Something mimics " + who + "'s friend's voice or steps.";
            case "STARE" -> "He stares at " + who + " until they look away.";
            case "FRIEND" -> "A fake friend beckons " + who + " from the edge of the trees.";
            case "WAVE" -> "He waves at " + who + " from the edge of the trees, then walks away into them.";
            case "BECKON" -> "He beckons " + who + " over; walk to him and he leads them to one of his trees.";
            case "CHILD" -> "He stands at the edge of the trees holding a child's hand, then they walk away together.";
            default -> "Plays the " + nice(kind).toLowerCase(Locale.ROOT) + " scare on " + who + ".";
        };
    }

    private static String missionTip(String m) {
        return switch (m) {
            case "KILL_VILLAGERS" -> "Silence some villagers.";
            case "KILL_PLAYER" -> "Kill another player (needs someone else online).";
            case "MARK_TREES" -> "Mark trees with his sign (the charcoal).";
            case "POST_SIGNS" -> "Post warning signs where people live.";
            case "NAIL_PAGES" -> "Nail his pages up where people live.";
            case "BUILD_ALTAR" -> "Build him an altar (the journal has the drawing).";
            case "BUILD_TOTEMS" -> "Build a circle of stick totems.";
            case "LURE" -> "Lure another player into the trees at night (needs someone else online).";
            case "STEAL" -> "Steal something from someone else's chest.";
            case "BRING_BODY" -> "Kill a villager and carry the body to one of his marks (he takes it).";
            case "HANG_BODY" -> "Kill a villager and hang the body from a tree by their village.";
            case "BRING_BLOOD" -> "Bring blood (bottles or a bucket) and pour it out under his mark.";
            case "BREAK_WARDS" -> "Break what another player has put up to keep him out (incense, salt, charms, chimes).";
            case "SACRIFICE" -> "The impossible one: 64 diamonds inside a circle of six totems. Fail and he takes them to the woods.";
            default -> "Gives this mission.";
        };
    }
}
