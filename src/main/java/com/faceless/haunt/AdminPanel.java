package com.faceless.haunt;

import com.faceless.Faceless;
import com.faceless.config.FacelessConfig;
import com.faceless.network.AdminStatePayload;
import com.faceless.network.JumpscarePayload;
import com.faceless.network.Net;
import com.faceless.registry.ModAttachments;
import java.util.Locale;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * /faceless admin: everything an admin can do to (and for) the players, from one panel (the screen is
 * client/AdminScreen). Every button arrives here as an action; nothing happens unless the one who
 * pressed it is an operator. After each one, the panel gets everyone's state back.
 */
public final class AdminPanel {
    private AdminPanel() {}

    /** Pages switched off for someone by an admin (they can still take anyone's page). */
    public static final long PAGES_PAUSED = Long.MAX_VALUE - 1;
    private static final long DAY = HauntData.DAY;

    public static int open(ServerPlayer admin) {
        CompoundTag state = state(admin, "");
        state.putBoolean("open", true); // (only this one opens the screen; the rest just refresh it)
        Net.send(admin, new AdminStatePayload(state));
        return 1;
    }

    /** A button was pressed. */
    public static void handle(ServerPlayer admin, String action, String target, String arg) {
        if (action.equals("settings")) {
            // the settings screen (see config/Settings): whoever runs the world; anyone else is told there are none
            Net.send(admin, new AdminStatePayload(com.faceless.config.Settings.handle(admin, target, arg == null ? "" : arg)));
            return;
        }
        if (!admin.hasPermissions(2)) {
            // (no one's details for someone who isn't an operator: just why nothing happens)
            CompoundTag denied = new CompoundTag();
            denied.putString("status", "Only server operators can use this panel.");
            Net.send(admin, new AdminStatePayload(denied));
            return;
        }
        String status;
        try {
            status = run(admin, action, target, arg == null ? "" : arg);
        } catch (RuntimeException e) {
            Faceless.LOGGER.warn("Admin panel: {} failed", action, e);
            status = "That didn't work (" + e.getClass().getSimpleName() + ").";
        }
        Net.send(admin, new AdminStatePayload(state(admin, status == null ? "" : status)));
    }

    /** What a button does (no operator check, no reply sent: see {@link #handle}; public for the game tests). Its status line. */
    @Nullable
    public static String run(ServerPlayer admin, String action, String target, String arg) {
        MinecraftServer server = admin.getServer();
        long now = server.overworld().getGameTime();
        switch (action) {
            case "refresh":
                return null;
            case "set_rarity":
                FacelessConfig.setRarity(Integer.parseInt(arg));
                return "Event spacing: " + FacelessConfig.rarity() + " (1 = often, 5 = normal, 20 = rarely).";
            case "set_quiet":
                FacelessConfig.setQuietDays(Integer.parseInt(arg));
                return "New players get " + FacelessConfig.quietDays() + " quiet days.";
            case "set_subtle":
                FacelessConfig.setSubtle(Boolean.parseBoolean(arg));
                return FacelessConfig.subtle() ? "Hints: minimal." : "Hints: shown.";
            case "say_all":
                if (arg.isBlank()) return "Write something first.";
                for (ServerPlayer p : server.getPlayerList().getPlayers()) Him.whisper(p, arg);
                return "He whispered it to everyone.";
            case "become":
                return HimMode.toggle(admin);
            case "fakechat_all": {
                String[] a = arg.split("\\|", 2);
                if (a.length < 2 || a[1].isBlank()) return "Write something first.";
                for (ServerPlayer p : server.getPlayerList().getPlayers()) fakeChat(p, a[0], a[1]);
                return "Everyone saw <" + a[0] + "> say it.";
            }
            case "quest_save": {
                String[] a = arg.split("\\|", 3);
                if (a.length < 3 || a[2].isBlank()) return "Write the quest first.";
                int mode = Integer.parseInt(a[1]);
                ItemStack reward = rewardItem(admin, mode);
                if (reward == null) return "Hold the reward in your hand first.";
                if (!QuestBook.get(server).add(new QuestBook.Entry(a[2].trim(), Long.parseLong(a[0]), mode, reward))) {
                    return "That's as many as can be saved (" + QuestBook.MAX + "). Delete one first.";
                }
                HimMode.questsChanged(server);
                return "Saved (reward: " + QuestBook.describe(mode, reward) + ").";
            }
            case "quest_delete":
                if (!QuestBook.get(server).remove(Integer.parseInt(arg))) return "That quest is already gone.";
                HimMode.questsChanged(server);
                return "Deleted.";
            default:
                break;
        }

        ServerPlayer p = player(server, target);
        if (p == null) return "Pick a player first (they may have left).";
        HauntData d = p.getData(ModAttachments.HAUNT);
        String who = p.getGameProfile().getName();
        int stage = d.stage(now);

        switch (action) {
            // ------------------------------------------------ him
            case "stalk":
                return HauntManager.spawnSighting(p, Math.max(1, stage), true) ? "He's watching " + who + " from the trees."
                        : "He couldn't find anywhere to stand near " + who + ". Somewhere more open?";
            case "scare": {
                ScareKind kind = ScareKind.valueOf(arg);
                return Torment.trigger(p, kind, Math.max(2, stage), true) ? "Scared " + who + " (" + name(arg) + ")."
                        : "That scare couldn't happen where " + who + " is.";
            }
            case "cheesepull":
                return Butcher.tear(p, p.getRandom().nextBoolean() ? Butcher.Kind.WAIST : Butcher.Kind.SPLIT)
                        ? "He's behind " + who + "." : "He's already busy with " + who + ".";
            case "tear":
                return Butcher.tear(p, Butcher.Kind.valueOf(arg)) ? "He's behind " + who + "." : "He's already busy with " + who + ".";
            case "jumpscare": {
                // (which kind, if they chose: 1 the rush, 2 behind them, 3 his hands, 4 the fake-out, 5 the crawl, 6 above them,
                // 7 the blink; see client/Jumpscares)
                int which = arg.isEmpty() ? 0 : Math.max(0, Math.min(7, Integer.parseInt(arg)));
                Net.send(p, new JumpscarePayload(4 | which << 4));
                return "He's coming for " + who + (which == 2 ? " (when they turn round)." : which == 4 ? " (when they think it's over)."
                        : which == 6 ? " (from over their head)." : ".");
            }
            case "nightmare":
                return Nightmare.begin(p) ? who + " is in one of his nightmares: he's behind them in the dark. Keep him in sight but "
                        + "don't stare, and in half a minute or so they wake up." : "No room for him near " + who + ".";
            case "call":
                // at the edge of the trees, beckoning them over: walk to him and he leads them to one of his trees
                if (!Torment.trigger(p, ScareKind.BECKON, Math.max(2, stage), true)) {
                    return HauntManager.hasActiveSighting(p) ? "He's busy with " + who + " right now (a hunt, a meeting, or worse)."
                            : "Nowhere for him to stand near " + who + ". Somewhere more open?";
                }
                Him.whisper(p, "come to the trees.");
                return "He's at the edge of the trees, calling " + who + " over.";
            case "calm":
                d.nextSighting = now + DAY;
                d.nextScare = now + DAY;
                d.tension = 0;
                return "He'll leave " + who + " alone for a day.";
            case "stage":
                d.stageOverride = Math.max(-1, Math.min(3, Integer.parseInt(arg)));
                d.nextSighting = now + 100;
                d.nextScare = now + 600;
                return d.stageOverride < 0 ? who + "'s stage follows the days again." : who + " is at stage " + d.stageOverride + " now.";

            // ------------------------------------------------ the woods
            case "forest_in":
                if (d.forest.active) return who + " is already in the woods.";
                return DeadForest.enter(p, d) ? who + " is in the woods now." : "The woods didn't load (see the server log).";
            case "forest_out":
                if (!d.forest.active) return who + " isn't in the woods.";
                DeadForest.finish(p, d, true);
                return who + " is home, with their things.";
            case "forest_door":
                return DeadForest.openExitNear(p, d.forest) ? "The way out is right in front of " + who + "." : who + " isn't in the woods.";
            case "forest_light":
                if (!d.forest.active) return who + " isn't in the woods.";
                d.forest.battery = DeadForest.MAX_BATTERY;
                DeadForest.syncHud(p, d.forest);
                return who + "'s flashlight is full.";

            // ------------------------------------------------ villages
            case "v_his":
                return com.faceless.village.VillageLife.toggleHis(admin);
            case "v_mask":
                return com.faceless.village.VillageLife.toggleWatch(admin);
            case "v_hunt": {
                var v = com.faceless.village.VillageLife.lookedAt(admin);
                return v == null ? "Look at a villager first (within 8 blocks)." : com.faceless.village.VillagerHunt.force(v, p);
            }
            case "v_take":
                return com.faceless.village.VillageLife.takeNow(p);
            case "sanity":
                Sanity.set(p, d, Integer.parseInt(arg));
                return who + "'s sanity: " + arg + (d.sanity >= 70 ? " (fine)." : d.sanity >= 45 ? " (hearing things)." : d.sanity >= 25 ? " (seeing things)." : " (gone: the lights go out on them).");
            case "v_sus":
                d.suspicion = Math.max(0, Math.min(100, Integer.parseInt(arg)));
                return "The villagers' suspicion of " + who + ": " + (d.suspicion >= 60 ? "they're sure they're his."
                        : d.suspicion >= 25 ? "they suspect them." : "none.");

            // ------------------------------------------------ pages
            case "page_near":
                if (p.level().dimension() != Level.OVERWORLD) return who + " has to be in the overworld.";
                if (!PageManager.placeNear(p, d, now)) return "No tree or wall near " + who + " for a page.";
                return "A page is waiting near " + who + "." + (PageManager.canTake(d) ? "" : " (They can't take pages, but anyone else can.)");
            case "page_here": {
                if (admin.level() != p.level() || p.level().dimension() != Level.OVERWORLD) return "You both have to be in the overworld.";
                HitResult hit = admin.pick(64, 1f, false);
                if (!(hit instanceof BlockHitResult bhr) || hit.getType() != HitResult.Type.BLOCK) return "Look at a tree or a wall first.";
                return PageManager.placeAt(p, d, bhr.getBlockPos(), bhr.getDirection(), now)
                        ? "Page nailed where you're looking (for " + who + ")." : "Look at the side of a block, with air in front of it.";
            }
            case "page_remove":
                if (!d.hasPage) return who + " has no page waiting.";
                PageManager.removePage(p, d, now);
                return "Took " + who + "'s page down.";
            case "page_count":
                d.pagesCollected = Math.max(0, Math.min(PageManager.TOTAL - 1, Integer.parseInt(arg)));
                PageManager.syncCounter(p, d);
                return who + " has " + d.pagesCollected + " of " + PageManager.TOTAL + " pages.";
            case "page_pause":
                PageManager.removePage(p, d, now);
                d.nextPage = PAGES_PAUSED;
                return "No more pages for " + who + " until you resume them.";
            case "page_resume":
                if (d.nextPage == Long.MAX_VALUE && !d.proxy) return "He gave up on " + who + " (no pages after that ending).";
                d.nextPage = now + 100;
                return "Pages resumed for " + who + ": one in a few seconds.";
            case "page_goto": {
                if (!d.hasPage) return who + " has no page waiting.";
                ServerLevel overworld = server.overworld();
                Direction face = Direction.from3DDataValue(d.pageFace);
                BlockPos front = new BlockPos(d.pageX, d.pageY, d.pageZ).relative(face, 2);
                admin.teleportTo(overworld, front.getX() + 0.5, front.getY(), front.getZ() + 0.5, face.getOpposite().toYRot(), 0f);
                return "This is " + who + "'s page.";
            }

            // ------------------------------------------------ quests
            case "proxy_on":
                if (d.proxy) return who + " is already his.";
                Proxy.become(p, d, now);
                return who + " is his proxy now.";
            case "proxy_off":
                if (!d.proxy) return who + " isn't his proxy.";
                Proxy.release(p, d, now);
                return who + " is free of him (and haunted again).";
            case "mission": {
                String[] a = arg.split("\\|", 3);
                Proxy.Mission m = Proxy.Mission.valueOf(a[0]);
                int mode = Integer.parseInt(a[2]);
                ItemStack reward = rewardItem(admin, mode);
                if (reward == null) return "Hold the reward in your hand first.";
                Proxy.adminAssign(p, d, now, m, Long.parseLong(a[1]), "", mode, reward);
                return who + ": \"" + Proxy.orderFor(d) + "\" (reward: " + QuestBook.describe(mode, reward) + ")";
            }
            case "custom": {
                String[] a = arg.split("\\|", 3);
                if (a.length < 3 || a[2].isBlank()) return "Write the quest first.";
                int mode = Integer.parseInt(a[1]);
                ItemStack reward = rewardItem(admin, mode);
                if (reward == null) return "Hold the reward in your hand first.";
                Proxy.adminAssign(p, d, now, Proxy.Mission.CUSTOM, Long.parseLong(a[0]), a[2].trim(), mode, reward);
                return "Quest given to " + who + " (reward: " + QuestBook.describe(mode, reward) + ").";
            }
            case "quest_saved": {
                var list = QuestBook.get(server).entries();
                int i = Integer.parseInt(arg);
                if (i < 0 || i >= list.size()) return "That quest is gone.";
                QuestBook.Entry e = list.get(i);
                Proxy.adminAssign(p, d, now, Proxy.Mission.CUSTOM, e.deadline(), e.text(), e.rewardMode(), e.reward());
                return "Quest given to " + who + " (reward: " + QuestBook.describe(e.rewardMode(), e.reward()) + ").";
            }
            case "quest_progress": {
                if (Proxy.Mission.byName(d.missionType) == null) return who + " has no quest right now.";
                int n = Math.max(0, Integer.parseInt(arg));
                if (d.missionGoal > 0 && n >= d.missionGoal) {
                    Proxy.adminComplete(p, d, now);
                    return who + "'s quest is finished (rewarded).";
                }
                d.missionProgress = n;
                return who + " has done " + d.missionProgress + " of " + d.missionGoal + ".";
            }
            case "quest_goal": {
                if (Proxy.Mission.byName(d.missionType) == null) return who + " has no quest right now.";
                d.missionGoal = Math.max(Math.max(1, d.missionProgress + 1), Integer.parseInt(arg));
                return who + " needs " + d.missionGoal + " now (" + d.missionProgress + " done).";
            }
            case "jobs_done": {
                boolean was = Favorite.is(d);
                d.missionsDone = Math.max(0, Math.min(99999, Integer.parseInt(arg)));
                if (!was && d.missionsDone >= Favorite.JOBS) {
                    if (!d.proxy) Proxy.become(p, d, now);
                    Favorite.become(p, d, now);
                    return who + " has done " + d.missionsDone + " jobs: they're his favorite now.";
                }
                return who + " has done " + d.missionsDone + " of " + Favorite.JOBS + " jobs for him (level " + Proxy.level(d) + ").";
            }
            case "vq_progress": {
                if (d.vqType.isEmpty()) return who + " has no work from his villagers right now.";
                int n = Integer.parseInt(arg);
                boolean finishing = n >= d.vqCount;
                com.faceless.village.VillagerQuests.adminProgress(p, n);
                return finishing ? who + "'s villager job is finished (rewarded)." : who + " has done " + d.vqProgress + " of " + d.vqCount + " for his villager.";
            }
            case "quest_done":
                return Proxy.adminComplete(p, d, now) ? who + " did well (rewarded)." : who + " has no quest right now.";
            case "quest_fail":
                return Proxy.adminFail(p, d, now) ? who + " failed him (punished)." : who + " has no quest right now.";
            case "quest_cancel":
                return Proxy.adminCancel(p, d, now) ? "Quest taken back from " + who + "." : who + " has no quest right now.";

            // ------------------------------------------------ his words
            case "say":
                if (arg.isBlank()) return "Write something first.";
                Him.whisper(p, arg);
                return "Whispered to " + who + ".";
            case "note":
                if (arg.isBlank()) return "Write something first.";
                return PageManager.leaveNote(p, arg) ? "A note is nailed to a tree near " + who + "." : "No tree or wall near " + who + " for a note.";
            case "book":
                if (arg.isBlank()) return "Write something first.";
                return Notes.slipCustom(p, arg) ? "A book is in a chest near " + who + "." : "No chest or barrel (with room) near " + who + ".";
            case "title": {
                if (arg.isBlank()) return "Write something first.";
                boolean big = arg.length() <= 22;
                p.connection.send(new ClientboundSetTitlesAnimationPacket(10, 70, 25));
                p.connection.send(new ClientboundSetTitleTextPacket(big ? Component.literal(arg).withStyle(ChatFormatting.DARK_RED) : Component.literal(" ")));
                if (!big) p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(arg).withStyle(ChatFormatting.DARK_RED)));
                return "On " + who + "'s screen.";
            }
            // ------------------------------------------------ what he thinks of them, and how it ends
            case "affection":
                Him.set(p, Math.max(-100, Math.min(Him.CEILING, Integer.parseInt(arg))));
                return "He's " + name(Him.tier(p).name()) + " toward " + who + " (" + d.affection + ": " + name(Him.standing(d).name()) + ").";
            case "talk":
                Him.startDialogue(p);
                return "He's talking to " + who + ".";
            case "favorite":
                d.missionsDone = Math.max(d.missionsDone, Favorite.JOBS);
                if (!d.proxy) Proxy.become(p, d, now);
                Favorite.become(p, d, now);
                return who + " is his favorite now.";
            case "unfavorite":
                if (!Favorite.is(d)) return who + " isn't his favorite.";
                d.missionsDone = Favorite.JOBS - 1; // (one job short: still his proxy, no longer the favorite)
                return who + " isn't his favorite any more (still his proxy).";
            case "tape": {
                BlockPos bed = p.getRespawnPosition() != null && p.getRespawnDimension() == p.level().dimension()
                        && p.level().getBlockState(p.getRespawnPosition()).getBlock() instanceof net.minecraft.world.level.block.BedBlock
                        ? p.getRespawnPosition() : null;
                if (bed == null) return who + " has no bed to be filmed in.";
                SleepTapes.leave(p, d, bed, now);
                return "A tape on " + who + "'s pillow (tape " + Math.min(SleepTapes.LAST + 1, d.tapes) + " of 4).";
            }
            case "gift":
                Favorite.leaveGiftNow(p);
                return "Something is waiting by " + who + "'s bed (or in their pocket).";
            case "fought":
                d.foughtHim = d.foughtHim > 0 ? 0 : 1;
                return d.foughtHim > 0 ? who + " has fought him: the last trip ends on his tree." : who + " never fought him.";
            case "lasttrip":
                d.escapes = Math.max(d.escapes, Endings.LAST_TRIP - 1);
                return who + "'s next trip into his woods has no door.";
            case "ending": {
                Ending e = Ending.valueOf(arg);
                if (e == Ending.SET_FREE) Endings.setFree(p, "someone");
                else Endings.play(p, e);
                return who + ": " + name(e.name()) + ".";
            }
            case "obsess":
                Obsession.choose(p, now);
                return Obsession.describe(p.getServer());
            case "obsess_step":
                return Obsession.step(p);
            case "obsess_givein":
                if (!Obsession.isBeloved(p)) return "He isn't obsessed with " + who + ".";
                Obsession.giveIn(p);
                return who + " went to him.";
            case "obsess_break":
                if (!Obsession.isBeloved(p)) return "He isn't obsessed with " + who + ".";
                Obsession.breakIt(p);
                return "His love for " + who + " has turned into a hunt.";
            case "obsess_end":
                Obsession.end(p.getServer());
                return "He isn't obsessed with anyone now.";
            case "undo_ending":
                return Endings.undo(p) ? who + "'s ending is undone." : who + " hasn't had an ending.";
            case "fakechat": {
                String[] a = arg.split("\\|", 2);
                if (a.length < 2 || a[1].isBlank()) return "Write something first.";
                fakeChat(p, a[0], a[1]);
                return who + " saw <" + a[0] + "> say it.";
            }
            default:
                return "Unknown button: " + action;
        }
    }

    /** A chat line that looks exactly like someone said it (only this player sees it). */
    private static void fakeChat(ServerPlayer to, String from, String text) {
        to.sendSystemMessage(Component.translatable("chat.type.text", from, Component.literal(text)));
    }

    /** The reward the admin chose: 0 his usual, 1 (a copy of) what's in their hand, 2 nothing. Null: hand is empty. */
    @Nullable
    private static ItemStack rewardItem(ServerPlayer admin, int mode) {
        if (mode != 1) return ItemStack.EMPTY;
        ItemStack hand = admin.getMainHandItem();
        return hand.isEmpty() ? null : hand.copy();
    }

    @Nullable
    private static ServerPlayer player(MinecraftServer server, String id) {
        try {
            return id == null || id.isEmpty() ? null : server.getPlayerList().getPlayer(UUID.fromString(id));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String name(String constant) {
        return constant.toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    // ================================================================ what the panel shows

    static CompoundTag state(ServerPlayer admin, String status) {
        MinecraftServer server = admin.getServer();
        long now = server.overworld().getGameTime();
        CompoundTag t = new CompoundTag();
        t.putBoolean("him", HimMode.active(admin));
        ListTag names = new ListTag();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) names.add(StringTag.valueOf(p.getGameProfile().getName()));
        t.put("names", names);
        ListTag endings = new ListTag();
        for (Ending e : Ending.values()) if (e != Ending.NONE) endings.add(StringTag.valueOf(e.name()));
        t.put("endings", endings);
        t.putString("obsession", Obsession.describe(server));
        ListTag saved = new ListTag();
        for (QuestBook.Entry e : QuestBook.get(server).entries()) {
            CompoundTag q = new CompoundTag();
            q.putString("text", e.text());
            q.putLong("time", e.deadline());
            q.putString("reward", QuestBook.describe(e.rewardMode(), e.reward()));
            saved.add(q);
        }
        t.put("saved", saved);
        ListTag players = new ListTag();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            HauntData d = p.getData(ModAttachments.HAUNT);
            CompoundTag c = new CompoundTag();
            c.putString("name", p.getGameProfile().getName());
            c.putString("id", p.getUUID().toString());
            c.putInt("stage", d.stageOverride);
            c.putInt("pages", d.pagesCollected);
            c.putBoolean("proxy", d.proxy);
            c.putBoolean("paused", d.nextPage == PAGES_PAUSED);
            c.putBoolean("forest", d.forest.active);
            c.putBoolean("quest", Proxy.Mission.byName(d.missionType) != null);
            c.putInt("qDone", d.missionProgress);
            c.putInt("qGoal", d.missionGoal);
            c.putInt("jobs", d.missionsDone);
            c.putBoolean("vq", !d.vqType.isEmpty());
            c.putInt("vqDone", d.vqProgress);
            c.putInt("vqGoal", d.vqCount);
            c.putInt("affection", d.affection);
            c.putBoolean("ended", d.ending != Ending.NONE);
            ListTag info = new ListTag();
            for (String line : info(p, d, now)) info.add(StringTag.valueOf(line));
            c.put("info", info);
            players.add(c);
        }
        t.put("players", players);
        ListTag scares = new ListTag();
        for (ScareKind k : ScareKind.values()) scares.add(StringTag.valueOf(k.name()));
        t.put("scares", scares);
        ListTag missions = new ListTag();
        for (Proxy.Mission m : Proxy.Mission.values()) if (m != Proxy.Mission.CUSTOM) missions.add(StringTag.valueOf(m.name()));
        t.put("missions", missions);
        t.putInt("rarity", FacelessConfig.rarity());
        t.putInt("quiet", FacelessConfig.quietDays());
        t.putBoolean("subtle", FacelessConfig.subtle());
        t.putString("status", status);
        return t;
    }

    /** The selected player's card, in plain words. */
    private static java.util.List<String> info(ServerPlayer p, HauntData d, long now) {
        java.util.List<String> out = new java.util.ArrayList<>();
        int stage = d.stage(now);
        out.add("Haunted for " + d.daysHaunted(now) + " days, stage " + stage + (d.stageOverride >= 0 ? " (set)" : ""));
        String pages;
        long quiet = d.firstTick < 0 ? FacelessConfig.quietDays() * DAY : d.firstTick + FacelessConfig.quietDays() * DAY - now;
        if (!PageManager.canTake(d)) {
            pages = d.proxy ? "none while they serve him" : d.forest.active ? "in the woods"
                    : d.ending.stopsHaunting() ? "his story with them is over" : "he gave up on them";
        } else if (d.hasPage) {
            double dist = Math.sqrt(p.blockPosition().distSqr(new BlockPos(d.pageX, d.pageY, d.pageZ)));
            pages = "one waiting " + (int) dist + " blocks away";
        } else if (d.nextPage == PAGES_PAUSED) {
            pages = "paused";
        } else if (d.stageOverride < 0 && quiet > 0) {
            pages = "quiet days: none for " + time(quiet);
        } else if (d.nextPage < 0) {
            pages = "the first one soon";
        } else {
            pages = "next in " + time(d.nextPage - now);
        }
        out.add("Pages " + d.pagesCollected + "/" + PageManager.TOTAL + ": " + pages);
        if (d.proxy) {
            Proxy.Mission m = Proxy.Mission.byName(d.missionType);
            if (m == null) {
                out.add("His proxy (" + d.missionsDone + " done); next job in " + time(d.nextMission - now));
            } else {
                out.add("Quest: \"" + Proxy.orderFor(d) + "\"");
                out.add((m == Proxy.Mission.CUSTOM ? "Yours to judge" : "Done " + d.missionProgress + "/" + d.missionGoal)
                        + ", " + time(d.missionDeadline - now) + " left");
                out.add("Reward: " + QuestBook.describe(d.questRewardMode, d.questReward));
                if (Partners.with(d) != null) out.add("Working with " + Partners.with(d).name);
            }
        } else {
            out.add("Not his proxy");
        }
        if (d.forest.active) {
            out.add("In the woods: " + d.forest.pages + "/" + ForestState.PAGES + " pages" + (d.forest.exitOpen ? ", door open" : ""));
        }
        out.add("He is " + name(Him.tier(p).name()) + " toward them (" + d.affection + ": " + name(Him.standing(d).name()) + "), tension " + (int) d.tension + ", sanity " + (int) d.sanity + (d.foughtHim > 0 ? ", they fought him" : "") + ", jobs " + d.missionsDone + "/" + Favorite.JOBS);
        if (d.ending != Ending.NONE) out.add("Ending: " + name(d.ending.name()));
        return out;
    }

    /** Ticks as real time: "4 min", "1 h 5 min". */
    private static String time(long ticks) {
        long min = Math.max(0, ticks) / 1200;
        if (min < 1) return "under a minute";
        if (min < 60) return min + " min";
        return min / 60 + " h " + min % 60 + " min";
    }
}
