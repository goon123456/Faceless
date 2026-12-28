package com.faceless.haunt;

import com.faceless.block.WallDecalBlock;
import com.faceless.entity.FacelessEntity;
import com.faceless.item.MaskItem;
import com.faceless.network.JumpscarePayload;
import com.faceless.network.Net;
import com.faceless.network.NotePayload;
import com.faceless.registry.ModAttachments;
import com.faceless.registry.ModBlocks;
import com.faceless.registry.ModItems;
import com.faceless.registry.ModSounds;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SignBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * His proxies: people he has chosen to act for him in the world.
 *
 * If he barely knows you (wary or curious) and you've taken his pages, one day he leaves a blank
 * white mask where you'll find it. Put it on and you're his. He stops haunting you and starts
 * giving you work: killing, marking the world with his sign, building for him, luring people into
 * the woods, stealing. Do it and you're rewarded: the dark doesn't hide anything from you, monsters
 * leave you alone while you're masked. Fail, and you get sick, and for a night he hunts you.
 */
public final class Proxy {
    private Proxy() {}

    public enum Mission {
        KILL_VILLAGERS(false, 0), KILL_PLAYER(true, 1), MARK_TREES(false, 0), POST_SIGNS(false, 0), NAIL_PAGES(false, 0),
        BUILD_ALTAR(false, 0), BUILD_TOTEMS(false, 0), LURE(true, 1), STEAL(false, 0),
        /** Kill a villager, carry the body to one of his marks, and leave it there for him. */
        BRING_BODY(false, 1),
        /** Kill a villager and string the body up from a tree by their village, for the others to find. */
        HANG_BODY(false, 2),
        /** Blood (bottles, or a bucket), poured out under his mark. */
        BRING_BLOOD(false, 1),
        /** Someone's put incense, salt, charms or chimes round their home (see world/Wards): break them. */
        BREAK_WARDS(false, 1),
        /** Only ever given by an admin (a command): sixty-four diamonds in a circle of his totems, in one day. */
        SACRIFICE(false, Integer.MAX_VALUE),
        /** Only from an admin (the admin panel): whatever they wrote, in his name. They decide when it's done. */
        CUSTOM(false, Integer.MAX_VALUE),
        /** (His obsession: see Obsession.) Follow someone, close but never seen, for so many seconds. */
        STALK(true, 0),
        /** (His obsession.) Bring the one he's obsessed with his gift: drop it by their bed, or at their feet. */
        DELIVER_GIFT(true, 0),
        /** The first thing he asks of everyone: make your own mask, hood and knife (he gives you nothing but the journal). */
        CRAFT_KIT(false, Integer.MAX_VALUE),
        /** Empty a village: every villager in it, at the place he gives (the nearest village; or, for his obsession, theirs). */
        KILL_VILLAGE(false, 2);

        /** Needs another player on the server. */
        public final boolean multiplayer;
        /** He only trusts you with this from this level on (see {@link #level}). */
        public final int minLevel;

        Mission(boolean multiplayer, int minLevel) {
            this.multiplayer = multiplayer;
            this.minLevel = minLevel;
        }

        public boolean adminOnly() {
            return this == SACRIFICE || this == CUSTOM || this == CRAFT_KIT;
        }

        /** Only handed out for his obsession (with someone, or somewhere, to do it to), never picked at random. */
        public boolean obsession() {
            return this == STALK || this == DELIVER_GIFT;
        }

        @Nullable
        public static Mission byName(String name) {
            try {
                return name == null || name.isEmpty() ? null : valueOf(name.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
    }

    /**
     * What he gives a proxy he trusts, one more each level (see {@link #level}); the journal lists the ones you have.
     * The first is every proxy's from the start.
     */
    public static final String[] PERKS = {
            "In his mask you see in the dark, and monsters leave you be.",
            "You can eat rotten flesh: it feeds you well and never sickens you.",
            "At night, in his mask, you're fast.",
            "In his mask, iron golems leave you be.",
            "At night, in his mask, you're strong.",
            "At night, in his mask, you're hard to hurt.",
            "He won't let you die: once every three days, what would kill you doesn't."};

    /** How far he trusts you, from 0 (new) to 6 (his hardest work): one step every three jobs done. */
    public static int level(HauntData data) {
        return Math.min(6, data.missionsDone / 3);
    }

    /** How long a mission may take: a week at first, a single day for the hardest work. */
    public static long deadline(int level) {
        return HauntData.DAY * (7 - Math.min(6, level));
    }

    /** How long a lure target must stand in the trees with you: longer the more he trusts you. */
    static int lureSecondsNeeded(HauntData data) {
        return 10 + 5 * level(data);
    }
    /** Things worth stealing that turn up in village chests. */
    private static final Item[] STEALABLE = {Items.BREAD, Items.EMERALD, Items.IRON_INGOT, Items.WHEAT, Items.APPLE};

    // ================================================================ becoming one

    /** Called every second for every player in the overworld. True = this player is his proxy (skip the haunting). */
    public static boolean tick(ServerPlayer player, HauntData data, long now) {
        if (!data.proxy) {
            maybeOfferMask(player, data, now);
            if (MaskItem.wearing(player) && takesSomeonesPlace(player, data, now)) return true;
            if (data.maskOffered && MaskItem.wearing(player)) become(player, data, now);
            return data.proxy;
        }
        if (MaskItem.wearing(player)) {
            // The dark hides nothing from a masked proxy.
            Sickness.keep(player, MobEffects.NIGHT_VISION, 20 * 20, 20 * 12); // (under ten seconds of it left, it flickers)
            // What he gives those he trusts (see PERKS), at night, in his mask.
            int lvl = level(data);
            if (player.serverLevel().isNight() || player.level().dimension() != net.minecraft.world.level.Level.OVERWORLD) {
                if (lvl >= 2) Sickness.keep(player, MobEffects.MOVEMENT_SPEED, 20 * 6, 25);
                if (lvl >= 4) Sickness.keep(player, MobEffects.DAMAGE_BOOST, 20 * 6, 25);
                if (lvl >= 5) Sickness.keep(player, MobEffects.DAMAGE_RESISTANCE, 20 * 6, 25);
            }
        }
        Sickness.tick(player, data, now);
        Thirst.tick(player, data, now);
        hunted(player, data, now);
        missionTick(player, data, now);
        Partners.tick(player, data, now);
        ProxyTalk.tick(player, data, now);
        maybeLoseTime(player, data, now);
        return true;
    }

    /** Wary or curious, a few pages taken, no ending: he might choose you. */
    public static boolean eligible(HauntData data, long now) {
        Him.Tier tier = Him.Tier.of(data.affection);
        return data.ending == Ending.NONE && !data.forest.active && !data.beloved
                && tier == Him.Tier.WARY
                && (data.pagesCollected >= 2 || data.escapes > 0) && data.storyDays(now) >= 2;
    }

    private static void maybeOfferMask(ServerPlayer player, HauntData data, long now) {
        if (data.maskOffered || !eligible(data, now)) return;
        RandomSource r = player.getRandom();
        if (data.nextMaskOffer == 0) {
            data.nextMaskOffer = now + (HauntData.DAY / 2 + r.nextInt((int) HauntData.DAY)) * com.faceless.config.FacelessConfig.rarity();
            return;
        }
        if (now < data.nextMaskOffer) return;
        offerMask(player, data);
    }

    /** He leaves a blank mask just behind you. */
    public static void offerMask(ServerPlayer player, HauntData data) {
        ItemStack mask = new ItemStack(ModItems.MASK.get());
        mask.set(DataComponents.CUSTOM_NAME, Component.literal(" wear it.").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        Vec3 behind = player.position().subtract(player.getViewVector(1f).multiply(1, 0, 1).normalize().scale(2.5));
        ItemEntity item = new ItemEntity(player.serverLevel(), behind.x, player.getY() + 0.3, behind.z, mask);
        item.setDeltaMovement(Vec3.ZERO);
        item.setUnlimitedLifetime();
        player.serverLevel().addFreshEntity(item);
        data.maskOffered = true;
        Him.whisper(player, "i left you a face. turn around. put it on.");
    }

    public static void become(ServerPlayer player, HauntData data, long now) {
        data.proxy = true;
        data.exposure = 0f; // (from now on it's for failing him)
        data.hasPage = false;
        PageManager.forget(player, data);
        Him.whisper(player, "good. you work for me now.");
        player.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 160, 0, false, false));
        Net.send(player, new JumpscarePayload(1));
        // All he gives is the journal. The face he left to tempt you was his: it goes back to him, and the first
        // thing he asks is that you make your own (and the hood, and the knife).
        takeHisMask(player);
        if (!player.getInventory().hasAnyMatching(st -> st.is(ModItems.JOURNAL.get()))) give(player, new ItemStack(ModItems.JOURNAL.get()));
        player.awardRecipesByKey(kitRecipes());
        assign(player, data, now, Mission.CRAFT_KIT);
        data.nextMission = now + 200;
        data.nextProxyTalk = now + 20 * 90;
        Thirst.start(data, now);
    }

    /** The mask he left for them ("wear it."): it crumbles once it's done its work. */
    private static void takeHisMask(ServerPlayer player) {
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            Component name = st.get(DataComponents.CUSTOM_NAME);
            if (st.is(ModItems.MASK.get()) && name != null && name.getString().equals(" wear it.")) {
                inv.setItem(i, ItemStack.EMPTY);
                player.level().playSound(null, player.blockPosition(), SoundEvents.TURTLE_EGG_BREAK, SoundSource.PLAYERS, 0.7f, 0.6f);
                player.displayClientMessage(Component.literal("The mask crumbles in your hands.").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC), true);
            }
        }
    }

    /** The recipes of the three things a proxy makes first (the hood in every colour of wool). */
    static List<net.minecraft.resources.ResourceLocation> kitRecipes() {
        List<net.minecraft.resources.ResourceLocation> list = new ArrayList<>();
        list.add(com.faceless.Faceless.id("mask"));
        list.add(com.faceless.Faceless.id("knife"));
        list.add(com.faceless.Faceless.id("hood"));
        for (int c = 1; c < com.faceless.item.HoodItem.COLOURS.length; c++) list.add(com.faceless.Faceless.id("hood_" + com.faceless.item.HoodItem.COLOURS[c]));
        return list;
    }

    /** How many of the three (mask, hood, knife) they have, worn or carried. */
    static int kitCount(ServerPlayer player) {
        int n = 0;
        var inv = player.getInventory();
        if (inv.hasAnyMatching(st -> st.is(ModItems.MASK.get()))) n++;
        if (inv.hasAnyMatching(st -> st.is(ModItems.HOOD.get()))) n++;
        if (inv.hasAnyMatching(st -> st.is(ModItems.KNIFE.get()))) n++;
        return n;
    }

    /** (For the game tests.) */
    public static int kitCountForTest(ServerPlayer player) {
        return kitCount(player);
    }

    /** No longer his (an op can do this). */
    public static void release(ServerPlayer player, HauntData data, long now) {
        data.proxy = false;
        data.maskOffered = false;
        data.nextMaskOffer = 0;
        Partners.over(player, data, false);
        data.missionType = "";
        Sickness.cure(player, data);
        Thirst.stop(player, data);
        data.huntedUntil = 0;
        if (data.nextPage == Long.MAX_VALUE) data.nextPage = -1;
        data.firstTick = now;
    }

    // ================================================================ someone to take your place

    private static final String FROM = "faceless_from";
    /** When each player last handed a mask over. */
    private static final java.util.Map<java.util.UUID, Long> HANDED = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * A proxy's only way out: someone to wear the mask in their place. Holding a mask, they put it on a villager (it's
     * one of his now), or hold it out to another player: whoever puts on a mask handed over by a proxy takes their place.
     */
    public static void onInteract(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND) return;
        long now = player.getServer().overworld().getGameTime();
        Long handed = HANDED.get(player.getUUID());
        if (handed != null && now - handed < 30) {
            // (the same click, held: not straight into a conversation with whoever just took the mask)
            event.setCanceled(true);
            event.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
            return;
        }
        HauntData data = player.getData(com.faceless.registry.ModAttachments.HAUNT);
        ItemStack held = player.getMainHandItem();
        if (!data.proxy || !held.is(ModItems.MASK.get())) return;
        if (event.getTarget() instanceof net.minecraft.world.entity.npc.Villager v && !v.isBaby()) {
            var soul = com.faceless.village.Villagers.soul(v);
            if (soul.his()) return; // (already his)
            soul.kind = com.faceless.village.VillagerSoul.HIS;
            soul.edge = null;
            com.faceless.village.VillageLife.mask(v, true);
            held.shrink(1);
            v.level().playSound(null, v.blockPosition(), com.faceless.registry.ModSounds.MASK_ON.get(), SoundSource.NEUTRAL, 1f, 0.95f);
            HANDED.put(player.getUUID(), now);
            Endings.setFree(player, com.faceless.village.Villagers.title(v, soul));
        } else if (event.getTarget() instanceof ServerPlayer other) {
            HauntData od = other.getData(com.faceless.registry.ModAttachments.HAUNT);
            if (od.proxy || od.ending != Ending.NONE) {
                player.displayClientMessage(Component.literal(other.getGameProfile().getName() + " can't take your place.")
                        .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC), true);
            } else {
                ItemStack mask = held.split(1);
                net.minecraft.world.item.component.CustomData.update(DataComponents.CUSTOM_DATA, mask,
                        t -> t.putUUID(FROM, player.getUUID()));
                give(other, mask);
                HANDED.put(player.getUUID(), now);
                other.sendSystemMessage(Component.literal(player.getGameProfile().getName() + " holds out a pale mask to you.")
                        .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
                player.displayClientMessage(Component.literal("you gave it to " + other.getGameProfile().getName()
                        + ". if they wear it, you're free.").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC), true);
            }
        } else {
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
    }

    /** They've put on a mask a proxy handed them: they're his now, and the one who gave it to them is free. */
    private static boolean takesSomeonesPlace(ServerPlayer player, HauntData data, long now) {
        ItemStack head = player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD);
        var custom = head.get(DataComponents.CUSTOM_DATA);
        if (custom == null || !custom.contains(FROM)) return false;
        java.util.UUID from = custom.copyTag().getUUID(FROM);
        net.minecraft.world.item.component.CustomData.update(DataComponents.CUSTOM_DATA, head, t -> t.remove(FROM));
        ServerPlayer giver = player.getServer().getPlayerList().getPlayer(from);
        if (giver == null || !giver.getData(com.faceless.registry.ModAttachments.HAUNT).proxy) return false;
        become(player, data, now);
        Endings.setFree(giver, player.getGameProfile().getName());
        return true;
    }

    // ================================================================ from the admin panel

    /**
     * An admin gives this player work in his name: one of his missions, or (CUSTOM) whatever they wrote.
     * Not his proxy yet? Then they are now. A deadline of 0 keeps the mission's own.
     */
    public static void adminAssign(ServerPlayer player, HauntData data, long now, Mission m, long deadline, String text,
                                   int rewardMode, ItemStack reward) {
        if (!data.proxy) become(player, data, now);
        if (m != Mission.CUSTOM) {
            assign(player, data, now, m);
            if (deadline > 0) data.missionDeadline = now + deadline;
            data.questRewardMode = rewardMode;
            data.questReward = reward.copy();
            return;
        }
        Partners.over(player, data, false);
        data.questRewardMode = rewardMode;
        data.questReward = reward.copy();
        data.missionType = m.name();
        data.missionTarget = text.length() > 200 ? text.substring(0, 200) : text;
        data.missionGoal = 1;
        data.missionProgress = 0;
        data.missionStart = now;
        data.missionNotes = 0;
        data.lureSeconds = 0;
        data.missionDeadline = now + (deadline > 0 ? deadline : HauntData.DAY);
        Him.whisper(player, data.missionTarget);
        ProxyTalk.onAssign(player, data);
        com.faceless.config.FacelessConfig.hint(player, Component.literal("(your journal has the details)").withStyle(ChatFormatting.DARK_GRAY));
    }

    /** The admin says it's done: praise and a reward, as if they'd finished it themselves. */
    public static boolean adminComplete(ServerPlayer player, HauntData data, long now) {
        if (!data.proxy || Mission.byName(data.missionType) == null) return false;
        complete(player, data, now);
        return true;
    }

    /** The admin says they failed: his usual punishment. */
    public static boolean adminFail(ServerPlayer player, HauntData data, long now) {
        if (!data.proxy || Mission.byName(data.missionType) == null) return false;
        fail(player, data, now);
        return true;
    }

    /** Taken back, no reward and no punishment; the next one comes in half a day. */
    public static boolean adminCancel(ServerPlayer player, HauntData data, long now) {
        if (Mission.byName(data.missionType) == null) return false;
        Partners.over(player, data, false);
        data.missionType = "";
        data.missionTarget = "";
        data.missionProgress = 0;
        data.missionGoal = 0;
        data.nextMission = now + HauntData.DAY / 2;
        Him.whisper(player, "never mind. i'll find something else for you.");
        return true;
    }

    // ================================================================ missions

    /** Which missions he can give right now. Some need another player online; some only come once he trusts you. */
    public static List<Mission> available(boolean othersOnline, int level) {
        List<Mission> list = new ArrayList<>();
        for (Mission m : Mission.values()) {
            if (!m.adminOnly() && !m.obsession() && m.minLevel <= level && (!m.multiplayer || othersOnline)) list.add(m);
        }
        return list;
    }

    @Nullable
    private static ServerPlayer randomOther(ServerPlayer player) {
        List<ServerPlayer> others = new ArrayList<>();
        for (ServerPlayer p : player.getServer().getPlayerList().getPlayers()) {
            if (p != player && !p.isSpectator() && !p.getData(ModAttachments.HAUNT).proxy) others.add(p);
        }
        return others.isEmpty() ? null : others.get(player.getRandom().nextInt(others.size()));
    }

    /** Someone else (not his) who has things up to keep him out: the one with the most. */
    @Nullable
    private static ServerPlayer wardedOther(ServerPlayer player) {
        ServerPlayer best = null;
        int most = 0;
        for (ServerPlayer p : player.getServer().getPlayerList().getPlayers()) {
            if (p == player || p.isSpectator() || p.getData(ModAttachments.HAUNT).proxy) continue;
            int n = com.faceless.world.Wards.owned(p.serverLevel(), p.getUUID());
            if (n > most) {
                most = n;
                best = p;
            }
        }
        return best;
    }

    /**
     * A proxy breaks something that was keeping him out (incense burner, salt, charm, chimes): for that mission, it
     * counts, unless it was their own (or they're asked for one person's and it's someone else's).
     */
    public static void onBreakWard(net.neoforged.neoforge.event.level.BlockEvent.BreakEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player) || !com.faceless.world.Wards.is(event.getState())) return;
        HauntData data = player.getData(ModAttachments.HAUNT);
        if (!data.proxy || Mission.byName(data.missionType) != Mission.BREAK_WARDS) return;
        java.util.UUID owner = com.faceless.world.Wards.owner(player.serverLevel(), event.getPos());
        if (player.getUUID().equals(owner)) return; // putting your own up to knock down doesn't count
        if (!data.missionTarget.isEmpty() && owner != null) {
            ServerPlayer target = player.getServer().getPlayerList().getPlayerByName(data.missionTarget);
            if (target != null && !target.getUUID().equals(owner)) return;
        }
        progress(player, data, Mission.BREAK_WARDS, 1);
    }

    /** Gives a new mission (a random one, or {@code forced}). */
    public static void assign(ServerPlayer player, HauntData data, long now, @Nullable Mission forced) {
        Partners.over(player, data, false); // (whoever was on the last one with them)
        RandomSource r = player.getRandom();
        ServerPlayer other = randomOther(player);
        Mission m = forced;
        int lvl = level(data);
        ServerPlayer warded = wardedOther(player);
        if (m == null || (m.multiplayer && other == null)) {
            List<Mission> options = available(other != null, lvl);
            if (warded == null) options.remove(Mission.BREAK_WARDS); // (nobody's keeping him out)
            m = options.get(r.nextInt(options.size()));
        }
        data.missionType = m.name();
        data.missionProgress = 0;
        data.missionTarget = "";
        data.questRewardMode = 0;
        data.questReward = ItemStack.EMPTY;
        data.missionStart = now;
        data.missionNotes = 0;
        data.missionDeadline = now + (m == Mission.SACRIFICE ? HauntData.DAY : deadline(lvl));
        data.lureSeconds = 0;
        // The longer you've been his, the more he asks.
        switch (m) {
            case KILL_VILLAGERS -> data.missionGoal = 2 + lvl + r.nextInt(2);
            case MARK_TREES -> data.missionGoal = 5 + 2 * lvl + r.nextInt(3);
            case POST_SIGNS, NAIL_PAGES -> data.missionGoal = 3 + lvl;
            case BUILD_TOTEMS -> data.missionGoal = 4 + lvl;
            case KILL_PLAYER, LURE -> {
                data.missionGoal = 1;
                data.missionTarget = other.getGameProfile().getName();
            }
            case STEAL -> {
                data.missionGoal = 1 + 2 * lvl;
                data.missionTarget = BuiltInRegistries.ITEM.getKey(STEALABLE[r.nextInt(STEALABLE.length)]).toString();
            }
            case BREAK_WARDS -> {
                // as many as they have, up to what he trusts you with (asked for by an admin with nobody warded: anyone's)
                int theirs = warded == null ? 99 : com.faceless.world.Wards.owned(warded.serverLevel(), warded.getUUID());
                data.missionGoal = Math.max(1, Math.min(theirs, 2 + lvl));
                data.missionTarget = warded == null ? "" : warded.getGameProfile().getName();
            }
            case BRING_BODY -> data.missionGoal = 1 + lvl / 3;
            case HANG_BODY -> data.missionGoal = 1 + lvl / 4;
            case BRING_BLOOD -> {
                // a bucket (a whole cauldron's worth), or so many bottles
                boolean bucket = r.nextInt(3) == 0;
                data.missionTarget = bucket ? "bucket" : "bottles";
                data.missionGoal = bucket ? 3 : 2 + lvl;
            }
            case STALK, DELIVER_GIFT, KILL_VILLAGE -> {
                // (an admin asked for it: about the one he's obsessed with, or where this proxy is)
                Obsession.Record rec = Obsession.get(player.getServer());
                String who = rec.name.isEmpty() && other != null ? other.getGameProfile().getName() : rec.name;
                BlockPos here = player.blockPosition();
                if (m == Mission.KILL_VILLAGE) {
                    BlockPos village = nearestVillage(player);
                    if (village == null) { // (nowhere to send them: something smaller)
                        assign(player, data, now, Mission.KILL_VILLAGERS);
                        return;
                    }
                    data.missionTarget = village.getX() + " " + village.getY() + " " + village.getZ();
                    int there = player.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.npc.Villager.class,
                            new net.minecraft.world.phys.AABB(village).inflate(64, 128, 64)).size();
                    data.missionGoal = there > 0 ? there : 6 + r.nextInt(5); // (an estimate till they get there and see)
                    data.missionDeadline = now + Math.max(deadline(lvl), HauntData.DAY * 3); // (it's a long night's work)
                } else {
                    data.missionTarget = who;
                    data.missionGoal = m == Mission.STALK ? 90 + 30 * lvl : 1;
                    if (m == Mission.DELIVER_GIFT && rec.beloved != null && player.getServer().getPlayerList().getPlayer(rec.beloved) instanceof ServerPlayer b) {
                        for (ItemStack s : Obsession.giftFor(b, rec)) if (!player.getInventory().add(s)) player.drop(s, false);
                    }
                }
                where(player, data);
            }
            case CRAFT_KIT -> {
                data.missionGoal = 3;
                data.missionDeadline = now + HauntData.DAY * 3;
            }
            case SACRIFICE -> {
                data.missionGoal = SACRIFICE_DIAMONDS;
                data.missionTarget = BuiltInRegistries.ITEM.getKey(Items.DIAMOND).toString();
            }
            default -> data.missionGoal = 1;
        }
        Him.whisper(player, shortOrder(data));
        ProxyTalk.onAssign(player, data);
        com.faceless.config.FacelessConfig.hint(player, Component.literal("(your journal has the details)").withStyle(ChatFormatting.DARK_GRAY));
        Partners.maybe(player, data);
    }

    /** One of his obsession's jobs (see Obsession.offerJob): about this person, or this place, this much of it. */
    public static void assignJob(ServerPlayer player, HauntData data, long now, Mission m, String target, int goal) {
        Partners.over(player, data, false);
        data.missionType = m.name();
        data.missionProgress = 0;
        data.missionTarget = target;
        data.missionGoal = Math.max(1, goal);
        data.questRewardMode = 0;
        data.questReward = ItemStack.EMPTY;
        data.missionStart = now;
        data.missionNotes = 0;
        data.missionDeadline = now + deadline(level(data));
        data.lureSeconds = 0;
        where(player, data);
        Him.whisper(player, shortOrder(data));
        ProxyTalk.onAssign(player, data);
        com.faceless.config.FacelessConfig.hint(player, Component.literal("(your journal has the details)").withStyle(ChatFormatting.DARK_GRAY));
        Partners.maybe(player, data);
    }

    /** The village to empty: the one they're in (or nearest, if one's about), else the nearest on the map, or null. */
    @Nullable
    static BlockPos nearestVillage(ServerPlayer player) {
        var level = player.serverLevel();
        var near = level.getEntitiesOfClass(net.minecraft.world.entity.npc.Villager.class, player.getBoundingBox().inflate(160),
                v -> !com.faceless.village.Villagers.soul(v).his());
        if (near.size() >= 3) {
            near.sort(java.util.Comparator.comparingDouble(v -> v.distanceToSqr(player)));
            return com.faceless.village.Villagers.center(near.get(0));
        }
        BlockPos found = level.findNearestMapStructure(net.minecraft.tags.StructureTags.VILLAGE, player.blockPosition(), 48, false);
        return found == null ? null : new BlockPos(found.getX(), level.getSeaLevel() + 1, found.getZ());
    }

    /** Where the job is, for the journal: the village, or the bed (and, as of when they look, the whereabouts) of whoever it's about. */
    static void where(ServerPlayer player, HauntData data) {
        Mission m = Mission.byName(data.missionType);
        data.missionHasPos = false;
        if (m == null) return;
        if (m == Mission.KILL_VILLAGE) {
            String[] xyz = data.missionTarget.split(" ");
            if (xyz.length == 3) {
                data.missionX = Integer.parseInt(xyz[0]);
                data.missionY = Integer.parseInt(xyz[1]);
                data.missionZ = Integer.parseInt(xyz[2]);
                data.missionHasPos = true;
            }
            return;
        }
        if (m != Mission.STALK && m != Mission.DELIVER_GIFT && m != Mission.KILL_PLAYER) return;
        ServerPlayer who = player.getServer().getPlayerList().getPlayerByName(data.missionTarget);
        if (who == null) return;
        BlockPos at = m == Mission.DELIVER_GIFT ? PageManager.home(who) : who.blockPosition();
        data.missionX = at.getX();
        data.missionY = at.getY();
        data.missionZ = at.getZ();
        data.missionHasPos = true;
    }

    /** The impossible one: how many diamonds, and how many of his totems around them. */
    public static final int SACRIFICE_DIAMONDS = 64, SACRIFICE_TOTEMS = 6;

    /** The order in his words (for the AI and anyone outside this package). */
    public static String orderFor(HauntData data) {
        return shortOrder(data);
    }

    /** What he whispers when he gives the order. */
    static String shortOrder(HauntData data) {
        Mission m = Mission.byName(data.missionType);
        if (m == null) return "...";
        return switch (m) {
            case KILL_VILLAGERS -> "the villagers talk about the woods. silence " + data.missionGoal + " of them.";
            case KILL_PLAYER -> "find " + data.missionTarget + ". make them stop.";
            case MARK_TREES -> "mark " + data.missionGoal + " trees with my sign.";
            case POST_SIGNS -> "post " + data.missionGoal + " warnings where people live.";
            case NAIL_PAGES -> "nail " + data.missionGoal + " of my pages up where people live.";
            case BUILD_ALTAR -> "build me an altar. i drew it for you.";
            case BUILD_TOTEMS -> "make a circle of " + data.missionGoal + " totems.";
            case LURE -> "bring " + data.missionTarget + " to the trees at night. i'll do the rest.";
            case STEAL -> data.missionGoal > 1 ? "take " + data.missionGoal + " " + itemName(data.missionTarget) + " from other people's chests."
                    : "take " + itemName(data.missionTarget) + " from someone else's chest.";
            case BRING_BODY -> data.missionGoal > 1 ? "bring me " + data.missionGoal + " of them. leave them under my mark."
                    : "kill one of them and bring me the body. leave it under my mark.";
            case HANG_BODY -> data.missionGoal > 1 ? "hang " + data.missionGoal + " of them from the trees by their village. let the others see."
                    : "hang one of them from a tree by their village. let the others see.";
            case BRING_BLOOD -> "bucket".equals(data.missionTarget) ? "bring me a bucket of blood. pour it out under my mark."
                    : "bring me " + data.missionGoal + " bottles of blood. pour them out under my mark.";
            case BREAK_WARDS -> data.missionTarget.isEmpty() ? "they burn things to keep me out. break " + data.missionGoal + " of them."
                    : data.missionTarget + " burns things to keep me out. break " + data.missionGoal + " of them.";
            case SACRIFICE -> "bring me sixty-four diamonds. lay them inside a circle of my totems. you have one day.";
            case CUSTOM -> data.missionTarget.isEmpty() ? "..." : data.missionTarget;
            case STALK -> "follow " + data.missionTarget + ". close. never let them see you.";
            case DELIVER_GIFT -> "take " + data.missionTarget + " what i gave you. leave it by their bed.";
            case KILL_VILLAGE -> "there's a village that talks about me too much. empty it. every one.";
            case CRAFT_KIT -> "that face was mine. make your own. a mask, a hood, a knife. then we begin.";
        };
    }

    /** The journal page: the order, a sketch if it's something to build, and how it's going. */
    public static String journalText(HauntData data, long now) {
        Mission m = Mission.byName(data.missionType);
        StringBuilder sb = new StringBuilder();
        if (!data.proxy) return "The pages are blank.\n\nThey're waiting for someone.";
        if (m == null) {
            sb.append("Nothing yet.\n\nWait. He'll tell you.");
        } else {
            sb.append(shortOrder(data)).append("\n\n");
            switch (m) {
                case KILL_VILLAGERS -> sb.append("Villagers silenced: ");
                case KILL_PLAYER -> sb.append("Done: ");
                case MARK_TREES -> sb.append("Use the charcoal on tree trunks. Marked: ");
                case POST_SIGNS -> sb.append("Place signs in or near a village, or within 40 blocks of a bed (yours counts). Posted: ");
                case NAIL_PAGES -> sb.append("Place nailed pages in or near a village, or within 40 blocks of a bed (yours counts). Nailed: ");
                case BUILD_ALTAR -> sb.append("""
                        Three dead logs stacked up.
                        His mark or a mask on the top one.
                        Four dark stone bricks around the foot.

                             [mask]
                             [log]
                             [log]
                        [st] [log] [st]

                        Stand next to it when it's done. Built: """);
                case BUILD_TOTEMS -> sb.append("Place stick totems close together (within 7 blocks of you), then stand among them. Totems: ");
                case LURE -> sb.append("Stay within 6 blocks of them, outside, near trees, at night, for ").append(lureSecondsNeeded(data))
                        .append(" seconds. Done: ");
                case STEAL -> sb.append("Open chests near villagers or near someone else's bed and take it. Taken: ");
                case BRING_BODY -> sb.append("""
                        A villager you kill yourself.
                        Sneak and use an empty hand to lift the body.
                        Carry it to one of his marks (or his altar)
                        and set it down there. He'll take it.

                        Left for him: """);
                case HANG_BODY -> sb.append("""
                        A villager you kill yourself, by their village.
                        Lift the body (sneak, empty hand), then use
                        the underside of a branch, or the leaves
                        above you, to string it up (or a meat hook).

                        Hung: """);
                case BRING_BLOOD -> sb.append("""
                        Hang a body on a meat hook over a cauldron
                        and cut it with a knife or a sword (its
                        wrists; an animal's throat): it bleeds into
                        the cauldron. Fill bottles (or a bucket, once
                        it's full) and pour them out on his mark.

                        Bottles poured (a bucket is three): """);
                case BREAK_WARDS -> sb.append("""
                        Incense burners, salt on the ground, charms
                        on the walls, wind chimes. Break them (your
                        own don't count). He can't see you in there
                        while they stand, so be quick.

                        Broken: """);
                case SACRIFICE -> sb.append("Stand among at least ").append(SACRIFICE_TOTEMS).append(" of his stick totems ")
                        .append("(within 7 blocks of you) and drop the diamonds on the ground there. When ").append(SACRIFICE_DIAMONDS)
                        .append(" lie there, he takes them. If you can't, he takes you to the woods. Laid: ");
                case CUSTOM -> sb.append("He'll know when it's done.");
                case STALK -> sb.append("""
                        Stay between 6 and 24 blocks from them,
                        where they can't see you. Every second
                        counts; seen, and you lose some of it.

                        Seconds: """);
                case DELIVER_GIFT -> sb.append("""
                        His gift is in your pack (marked in red).
                        Drop it within 4 blocks of their bed, or
                        at their feet. Don't keep it.

                        Delivered: """);
                case KILL_VILLAGE -> sb.append("Every villager there (within 64 blocks of the place). Killed: ");
                case CRAFT_KIT -> sb.append("""
                        He gives you nothing. Make them yourself
                        (they're in your recipe book now):

                        The mask: 5 bone meal, like a helmet
                        with a chin (3 across the top, 2 at
                        the sides, 1 under the middle).

                        The hood: 8 wool of one colour, like a
                        chestplate. Any colour. He doesn't care.

                        The knife: an iron ingot above and to
                        the right of a stick.

                        Made: """);
            }
            if (m == Mission.CRAFT_KIT) sb.append(data.missionProgress).append(" / ").append(data.missionGoal);
            else if (m != Mission.CUSTOM) {
                sb.append(data.missionProgress).append(" / ").append(data.missionGoal);
                sb.append("\n\nWear his mask").append(needsHood(data) ? " and the hood" : "").append(" while you work, or it doesn't count.");
            }
            if (data.missionHasPos) {
                sb.append("\n\n").append(m == Mission.KILL_VILLAGE ? "The village: " : m == Mission.DELIVER_GIFT ? "Their bed: " : "Last seen at: ")
                        .append(data.missionX).append(" ").append(data.missionY).append(" ").append(data.missionZ);
            }
            var partner = Partners.with(data);
            if (partner != null) sb.append("\n\nGoing with you: ").append(partner.name).append(". They'll fight beside you and do some of it. If they die, they're dead for good. (Use them: a word. Sneak and use them: wait here, or come on.)");
            long left = Math.max(0, data.missionDeadline - now);
            sb.append("\n\nTime left: about ").append(String.format(Locale.ROOT, "%.1f", left / (double) HauntData.DAY)).append(" days.");
        }
        sb.append("\n\nDone for him so far: ").append(data.missionsDone);
        int lvl = level(data);
        sb.append("\n\nWhat he's given you:");
        for (int i = 0; i <= lvl; i++) sb.append("\n- ").append(PERKS[i]);
        if (lvl < 6) sb.append("\n(").append(3 * (lvl + 1) - data.missionsDone).append(" more jobs and he'll give you more.)");
        if (data.proxyFails > 0) {
            sb.append("\n\n").append(switch (data.proxyFails) {
                case 1 -> "You failed him once. He hasn't forgotten. A job done makes up for it.";
                case 2 -> "You've failed him twice. He took things back.";
                default -> "You've failed him three times. Once more and he kills you, and you're no longer his.";
            });
        }
        if (Sickness.sick(data)) sb.append("\n\nYou are sick. Finish his work and it eases. A bitter tonic holds it back for a while: dandelion, a wild flower and a brown mushroom in a bottle of water, boiled over a fire.");
        String thirst = Thirst.journal(data, now);
        if (!thirst.isEmpty()) sb.append("\n\n").append(thirst);
        return sb.toString();
    }

    public static void openJournal(ServerPlayer player) {
        HauntData data = player.getData(ModAttachments.HAUNT);
        if (data.proxy) where(player, data); // (where they are now)
        Net.send(player, new NotePayload(journalText(data, player.getServer().overworld().getGameTime())));
    }

    private static void missionTick(ServerPlayer player, HauntData data, long now) {
        Mission m = Mission.byName(data.missionType);
        if (m == null) {
            // his obsession's work comes first
            if (now >= data.nextMission && !Obsession.offerJob(player, data, now)) assign(player, data, now, null);
            return;
        }
        if (now > data.missionDeadline) {
            fail(player, data, now);
            return;
        }
        if (player.tickCount % 100 == 0) {
            if (m == Mission.BUILD_ALTAR && findAltar(player.serverLevel(), player.blockPosition(), 6) != null) progress(player, data, m, 1);
            if (m == Mission.BUILD_TOTEMS) {
                int totems = countTotems(player.serverLevel(), player.blockPosition(), 7);
                if (totems > data.missionProgress) {
                    if (!geared(player, data)) {
                        scold(player, data, now);
                    } else {
                        data.missionProgress = Math.min(totems, data.missionGoal);
                        if (totems >= data.missionGoal) complete(player, data, now);
                        else ProxyTalk.onProgress(player, data);
                    }
                }
            }
            if (m == Mission.SACRIFICE) sacrifice(player, data, now);
            if (m == Mission.CRAFT_KIT) {
                // (nothing to wear yet, so no scolding for a bare face: having all three is the whole job)
                int have = kitCount(player);
                if (have >= 3) complete(player, data, now);
                else if (have != data.missionProgress) {
                    data.missionProgress = have;
                    com.faceless.config.FacelessConfig.hint(player, Component.literal(have + " / 3").withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC));
                }
            }
        }
        if (m == Mission.LURE) lure(player, data, now);
        if (m == Mission.STALK) stalk(player, data);
        if (m == Mission.DELIVER_GIFT && player.tickCount % 100 == 0) delivered(player, data);
    }

    /** Close to them, and never seen: a second's work. Seen: some of it lost. */
    private static void stalk(ServerPlayer player, HauntData data) {
        ServerPlayer target = player.getServer().getPlayerList().getPlayerByName(data.missionTarget);
        if (target == null || target.level() != player.level()) return;
        double d = target.distanceTo(player);
        if (d > 24 || d < 6) return;
        if (Torment.isInView(target, player.getEyePosition()) && SightingFinder.canSee(target, player.getEyePosition())) {
            data.missionProgress = Math.max(0, data.missionProgress - 5);
            return;
        }
        progress(player, data, Mission.STALK, 1);
    }

    /** His gift, dropped by this proxy, lying by their bed or at their feet. */
    private static void delivered(ServerPlayer player, HauntData data) {
        ServerPlayer target = player.getServer().getPlayerList().getPlayerByName(data.missionTarget);
        if (target == null) return;
        BlockPos bed = PageManager.home(target);
        for (var level : new ServerLevel[] {player.serverLevel()}) {
            var near = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, player.getBoundingBox().inflate(32), i ->
                    target.getUUID().equals(Obsession.giftFor(i.getItem())) && player.getUUID().equals(i.getOwner() == null ? null : i.getOwner().getUUID()));
            for (var item : near) {
                if (item.blockPosition().distSqr(bed) < 16 || item.distanceTo(target) < 4) {
                    item.setUnlimitedLifetime();
                    progress(player, data, Mission.DELIVER_GIFT, 1);
                    return;
                }
            }
        }
    }

    /** Some of the mission got done. */
    public static void progress(ServerPlayer player, HauntData data, Mission m, int amount) {
        if (!data.proxy || Mission.byName(data.missionType) != m) return;
        long now = player.getServer().overworld().getGameTime();
        if (m != Mission.BREAK_WARDS && com.faceless.world.Wards.turnAway(player.serverLevel(), player.blockPosition(), false)) {
            // someone's burning incense here, or poured salt, or hung a charm: he can't see what you do
            player.displayClientMessage(net.minecraft.network.chat.Component.literal("Something here keeps him out. It doesn't count.")
                    .withStyle(net.minecraft.ChatFormatting.DARK_GRAY), true);
            return;
        }
        if (!geared(player, data)) {
            scold(player, data, now); // they saw your face: it doesn't count
            return;
        }
        if (data.proxyAnger > 0 && now - data.lastScold > 20 * 60) data.proxyAnger--; // doing it properly calms him
        Sickness.workDone(data, now);
        data.missionProgress = Math.min(data.missionGoal, data.missionProgress + amount);
        if (data.missionProgress >= data.missionGoal) {
            complete(player, data, now);
        } else {
            com.faceless.config.FacelessConfig.hint(player, Component.literal(data.missionProgress + " / " + data.missionGoal)
                    .withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC));
            ProxyTalk.onProgress(player, data);
        }
    }

    // ================================================================ his face, and the hood

    /** The hood is part of it once he's given you one (after your second job), or once you own one. */
    static boolean needsHood(HauntData data) {
        return data.missionsDone >= 1; // (they made it themselves, first thing)
    }

    public static boolean wearingHood(ServerPlayer player) {
        return player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).getItem() instanceof com.faceless.item.HoodItem;
    }

    /** Masked (and hooded, once he's given you the hood): dressed for his work. */
    public static boolean geared(ServerPlayer player, HauntData data) {
        return MaskItem.wearing(player) && (!needsHood(data) || wearingHood(player));
    }

    /**
     * Working for him with your face showing. It doesn't count, and he gets angrier each time: a warning,
     * then the dark and his face, then the sickness, then a night of him hunting you. (One bad moment is
     * one offence: further ones within 20 seconds don't add to it.) Doing the work properly calms him.
     */
    static void scold(ServerPlayer player, HauntData data, long now) {
        boolean noMask = !MaskItem.wearing(player);
        if (data.lastScold != 0 && now - data.lastScold < 20 * 20) return;
        data.lastScold = now;
        data.proxyAnger = Math.min(Favorite.is(data) ? 2 : 4, data.proxyAnger + 1); // (his favorite: only ever a warning)
        String what = noMask && needsHood(data) && !wearingHood(player) ? "your mask. your hood." : noMask ? "your mask." : "your hood.";
        switch (data.proxyAnger) {
            case 1 -> Him.whisper(player, "not like that. they saw you. " + what + " it doesn't count.");
            case 2 -> {
                Him.whisper(player, "i told you. " + what + " wear them when you work for me.");
                player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 140, 0, false, false));
                Net.send(player, new com.faceless.network.ScarePayload(ScareKind.BREATH.ordinal()));
            }
            case 3 -> {
                Him.whisper(player, "you shame me. everyone saw your face.");
                Net.send(player, new JumpscarePayload(2));
                Sickness.worsen(player, data, now);
            }
            default -> {
                Him.whisper(player, "enough. tonight you'll remember whose you are.");
                Net.send(player, new JumpscarePayload(3));
                Sickness.worsen(player, data, now);
                data.huntedUntil = Math.max(data.huntedUntil, now + HauntData.DAY / 2);
                data.proxyAnger = 3; // stays furious: the next time is this again
            }
        }
    }

    private static void complete(ServerPlayer player, HauntData data, long now) {
        Mission done = Mission.byName(data.missionType);
        com.faceless.ai.Events.note(player, "quest_done", "they did the work you gave them");
        Partners.over(player, data, true);
        data.missionType = "";
        data.proxyAnger = 0;
        int before = level(data);
        data.missionsDone++;
        Sickness.jobDone(player, data, now);
        data.nextMission = now + 6000 + player.getRandom().nextInt(6000);
        player.level().playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8f, 0.5f);
        if (done == Mission.SACRIFICE) {
            // The impossible, done. He is, for once, pleased; and he lets you rest.
            Him.whisper(player, "...you did it. no one has ever done it. rest now. i won't need you for a while.");
            give(player, new ItemStack(Items.TOTEM_OF_UNDYING));
            give(player, new ItemStack(Items.ENCHANTED_GOLDEN_APPLE, 2));
            data.nextMission = now + HauntData.DAY * 3;
        } else {
            String[] praise = {"good.", "you did well. i was watching.", "yes. like that.", "you're learning."};
            Him.whisper(player, praise[player.getRandom().nextInt(praise.length)]);
            // (an admin may have chosen the reward: an item of theirs, or nothing)
            if (data.questRewardMode == 1 && !data.questReward.isEmpty()) give(player, data.questReward.copy());
            else if (data.questRewardMode != 2) {
                give(player, reward(player, data));
                for (ItemStack more : pay(player, data)) give(player, more); // and he pays, better the more he trusts you
                give(player, new ItemStack(ModItems.BLACK_BOTTLE.get(), black(level(data)))); // and in what they've come to need
            }
        }
        data.proxyFails = Math.max(0, data.proxyFails - 1); // making up for a failure
        Him.earn(player, 2); // being of use is the only thing that moves him
        if (level(data) > before) {
            ProxyTalk.onLevelUp(player, data);
            int lvl = level(data);
            Him.whisper(player, "i'm giving you something.");
            com.faceless.config.FacelessConfig.hint(player, Component.literal(PERKS[lvl]).withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
            for (ItemStack gift : levelGift(player, lvl)) give(player, gift);
        }
        ageGear(player, data);
        if (data.missionsDone == Favorite.JOBS) Favorite.become(player, data, now);
    }

    /** How worn his proxy's mask and hood look: new, then worn after 3 jobs, then marked after 7. */
    public static int gearWear(int missionsDone) {
        return missionsDone >= 7 ? 2 : missionsDone >= 3 ? 1 : 0;
    }

    /** The mask and hood you carry (or wear) age with the work you do for him. */
    public static void ageGear(ServerPlayer player, HauntData data) {
        int wear = gearWear(data.missionsDone);
        boolean changed = false;
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if ((s.is(ModItems.MASK.get()) || s.is(ModItems.HOOD.get())) && com.faceless.item.HoodItem.wear(s) < wear) {
                com.faceless.item.HoodItem.setWear(s, wear);
                changed = true;
            }
        }
        if (changed && wear == 1) Him.whisper(player, "your mask is cracking. it suits you.");
        if (changed && wear == 2) Him.whisper(player, "i put my mark on your things. so everyone knows whose you are.");
    }

    /**
     * What he gives for a job done: charcoal after the first (making their own mask, hood and knife),
     * then useful things for the work, better the more he trusts you. Charcoal only if you've none left.
     */
    static ItemStack reward(ServerPlayer player, HauntData data) {
        if (data.missionsDone == 1) return named(new ItemStack(ModItems.CHARCOAL.get()), "for my marks"); // (their first job: making their own things)
        int lvl = level(data);
        if (!player.getInventory().hasAnyMatching(s -> s.is(ModItems.CHARCOAL.get())) && player.getRandom().nextInt(3) == 0) {
            return new ItemStack(ModItems.CHARCOAL.get());
        }
        return switch (player.getRandom().nextInt(5)) {
            case 0 -> new ItemStack(Items.ENDER_PEARL, 4 + lvl);
            case 1 -> new ItemStack(ModBlocks.DARK_STONE_BRICKS.get(), 32);
            case 2 -> new ItemStack(ModBlocks.STICK_TOTEM.get(), 4 + lvl);
            case 3 -> new ItemStack(Items.DIAMOND, 2 + lvl);
            default -> new ItemStack(Items.GOLDEN_APPLE, 1 + lvl / 2);
        };
    }

    /**
     * His pay for a job, on top of {@link #reward}: plain things at first (iron, food, gold), then diamonds and
     * emeralds, enchanted books, and for those he trusts most, netherite. More of it, and better, each level.
     */
    static List<ItemStack> pay(ServerPlayer player, HauntData data) {
        RandomSource r = player.getRandom();
        int lvl = level(data);
        List<ItemStack> out = new ArrayList<>();
        for (int roll = 0; roll < 1 + (lvl + 1) / 2; roll++) {
            // each roll is from one of the kinds of thing he trusts you with so far (the newest most often)
            int kind = r.nextInt(3) == 0 ? r.nextInt(lvl + 1) : Math.max(0, lvl - r.nextInt(2));
            out.add(switch (kind) {
                case 0 -> r.nextBoolean() ? new ItemStack(Items.IRON_INGOT, 4 + r.nextInt(4)) : new ItemStack(Items.COOKED_BEEF, 6 + r.nextInt(4));
                case 1 -> r.nextBoolean() ? new ItemStack(Items.GOLD_INGOT, 4 + r.nextInt(4)) : new ItemStack(Items.ARROW, 16 + r.nextInt(16));
                case 2 -> r.nextBoolean() ? new ItemStack(Items.EMERALD, 6 + r.nextInt(6)) : new ItemStack(Items.DIAMOND, 1 + r.nextInt(2));
                case 3 -> book(player, 15);
                case 4 -> r.nextBoolean() ? new ItemStack(Items.DIAMOND, 3 + r.nextInt(3)) : new ItemStack(Items.EXPERIENCE_BOTTLE, 12 + r.nextInt(8));
                case 5 -> r.nextInt(3) == 0 ? new ItemStack(Items.NETHERITE_SCRAP, 1 + r.nextInt(2)) : book(player, 30);
                default -> r.nextInt(4) == 0 ? new ItemStack(Items.NETHERITE_INGOT) : r.nextBoolean() ? new ItemStack(Items.NETHERITE_SCRAP, 2)
                        : new ItemStack(Items.ENCHANTED_GOLDEN_APPLE);
            });
        }
        return out;
    }

    public static List<ItemStack> payForTest(ServerPlayer player, HauntData data) {
        return pay(player, data);
    }

    /** How many bottles of the black a finished job pays: one, two from the third step of trust, three at the last. */
    public static int black(int level) {
        return level >= 6 ? 3 : level >= 3 ? 2 : 1;
    }

    /** A book with an enchantment on it, as from a table of {@code power} levels. */
    private static ItemStack book(ServerPlayer player, int power) {
        return net.minecraft.world.item.enchantment.EnchantmentHelper.enchantItem(player.getRandom(), new ItemStack(Items.BOOK), power,
                player.registryAccess(), java.util.Optional.empty());
    }

    /** Something he gives once, for each step of trust. */
    static List<ItemStack> levelGift(ServerPlayer player, int lvl) {
        return switch (lvl) {
            case 1 -> List.of(new ItemStack(Items.IRON_INGOT, 16), new ItemStack(Items.GOLDEN_APPLE, 2));
            case 2 -> List.of(new ItemStack(Items.DIAMOND, 4), new ItemStack(Items.ENDER_PEARL, 8));
            case 3 -> List.of(new ItemStack(Items.TOTEM_OF_UNDYING), book(player, 30));
            case 4 -> List.of(new ItemStack(Items.DIAMOND, 8), new ItemStack(Items.ENCHANTED_GOLDEN_APPLE));
            case 5 -> List.of(new ItemStack(Items.NETHERITE_SCRAP, 4), new ItemStack(Items.GOLD_INGOT, 4), book(player, 30));
            case 6 -> List.of(new ItemStack(Items.NETHERITE_INGOT, 2), new ItemStack(Items.TOTEM_OF_UNDYING), new ItemStack(Items.ENCHANTED_GOLDEN_APPLE, 2));
            default -> List.of();
        };
    }

    /** What he takes back from a proxy who's failed him twice running. */
    private static final Item[] HIS_TO_TAKE = {Items.NETHERITE_INGOT, Items.NETHERITE_SCRAP, Items.TOTEM_OF_UNDYING, Items.ENCHANTED_GOLDEN_APPLE,
            Items.DIAMOND, Items.ENCHANTED_BOOK, Items.EMERALD, Items.GOLDEN_APPLE, Items.GOLD_INGOT, Items.ENDER_PEARL, Items.EXPERIENCE_BOTTLE,
            Items.IRON_INGOT};

    /** He takes up to {@code stacks} of the best things they carry (what he's been paying them with). */
    static int takeBack(ServerPlayer player, int stacks) {
        var inv = player.getInventory();
        int taken = 0;
        for (Item want : HIS_TO_TAKE) {
            for (int i = 0; i < inv.getContainerSize() && taken < stacks; i++) {
                if (inv.getItem(i).is(want)) {
                    inv.setItem(i, ItemStack.EMPTY);
                    taken++;
                }
            }
        }
        return taken;
    }

    /**
     * Four failures he hasn't forgiven: he's finished with them. They're not his any more (no rank, nothing he gave
     * them by it), he hates them, and he kills them. They come back as anyone else he hunts.
     */
    static void castOut(ServerPlayer player, HauntData data, long now) {
        Him.whisper(player, "i'm finished with you. i'll find another.");
        Impaling.jumpscare(player, 4);
        release(player, data, now);
        data.missionsDone = 0;
        data.proxyFails = 0;
        data.proxyAnger = 0;
        Him.set(player, Him.Standing.HUNTED.from);
        com.faceless.ai.Events.note(player, "cast_out", "you cast them out for failing you, and killed them");
        if (player.isCreative() || player.isSpectator()) return;
        if (!Butcher.tear(player)) {
            player.hurt(new net.minecraft.world.damagesource.DamageSource(player.level().registryAccess()
                    .registryOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE).getHolderOrThrow(Butcher.TORN)), Float.MAX_VALUE);
        }
    }

    /** Too slow. He's disappointed, and that makes you ill; and for a night, he hunts you. */
    private static void fail(ServerPlayer player, HauntData data, long now) {
        com.faceless.ai.Events.note(player, "quest_failed", "they failed the work you gave them");
        Partners.over(player, data, false);
        if (Mission.byName(data.missionType) == Mission.SACRIFICE) {
            // The impossible one: you couldn't, so he takes you to where he lives.
            data.missionType = "";
            data.proxyAnger = 0;
            data.nextMission = now + HauntData.DAY;
            if (Favorite.is(data)) {
                Him.whisper(player, "you couldn't. no one could. not even you.");
                return;
            }
            Him.whisper(player, "you couldn't. i knew you couldn't. come and see where i live.");
            Net.send(player, JumpscarePayload.now(4));
            if (DeadForest.level(player.getServer()) != null) {
                // (him first, in your face; the dark, and his woods, a moment after: as when the last page is taken)
                Correspondence.later(player, 35, p -> {
                    Net.send(p, new com.faceless.network.BlackoutPayload(80));
                    DeadForest.enter(p, p.getData(ModAttachments.HAUNT));
                });
                return;
            }
            // (no forest to take you to: then the ordinary punishment, below)
        }
        data.missionType = "";
        data.nextMission = now + HauntData.DAY;
        if (Favorite.is(data)) {
            // his favorite: disappointment, a little sickness, no hunt
            Sickness.worsen(player, data, now);
            Him.whisper(player, "too slow. that isn't like you. don't let it happen again.");
            return;
        }
        // Each failure he hasn't forgiven (a job done forgives one) is worse than the last; the fourth is the end of you.
        data.proxyFails++;
        Him.earn(player, -4);
        if (data.proxyFails >= 4) {
            castOut(player, data, now);
            return;
        }
        Sickness.worsen(player, data, now);
        data.huntedUntil = now + HauntData.DAY / 2;
        Net.send(player, new JumpscarePayload(3));
        player.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 200, 0, false, false));
        switch (data.proxyFails) {
            case 1 -> Him.whisper(player, "you were too slow. i'm disappointed. you'll feel it. that's one.");
            case 2 -> {
                int taken = takeBack(player, 6);
                Him.whisper(player, taken > 0 ? "twice now. what i gave you, i can take." : "twice now. you have nothing worth taking. yet.");
            }
            default -> {
                Sickness.worsen(player, data, now);
                data.huntedUntil = now + HauntData.DAY;
                Him.whisper(player, "three times. once more and i'm finished with you. you know what i do with what i've finished with.");
            }
        }
    }

    // ================================================================ sickness and the hunt

    private static void hunted(ServerPlayer player, HauntData data, long now) {
        if (now >= data.huntedUntil || player.serverLevel().isDay() || player.getRandom().nextInt(45) != 0) return;
        if (!HauntManager.hasActiveSighting(player)) HauntManager.spawnSighting(player, 3, true);
    }

    // ================================================================ lost time

    /** Roughly once every couple of hours of play (at the default rarity), if it's safe to. */
    private static void maybeLoseTime(ServerPlayer player, HauntData data, long now) {
        if (now < data.nextLostTime) return;
        if (data.nextLostTime == 0) {
            data.nextLostTime = now + (HauntData.DAY * 2 + player.getRandom().nextInt((int) HauntData.DAY * 2)) * com.faceless.config.FacelessConfig.rarity() / 2;
            return;
        }
        if (!player.onGround() || player.isPassenger() || player.isSleeping() || player.hurtTime > 0
                || player.getHealth() < player.getMaxHealth() * 0.5f || player.isCreative()) return;
        data.nextLostTime = now + (HauntData.DAY * 2 + player.getRandom().nextInt((int) HauntData.DAY * 2)) * com.faceless.config.FacelessConfig.rarity() / 2;
        loseTime(player, data);
    }

    /**
     * You black out. When you come to, you're somewhere else, his mark is drawn on a tree beside you,
     * your things have been moved around, and (if you're alone in the world) time has passed.
     */
    public static void loseTime(ServerPlayer player, HauntData data) {
        Net.send(player, new com.faceless.network.BlackoutPayload(120));
        player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 80, 0, false, false));
        Correspondence.later(player, 50, p -> {
            ServerLevel level = p.serverLevel();
            RandomSource r = p.getRandom();
            BlockPos to = null;
            for (int attempt = 0; attempt < 16 && to == null; attempt++) {
                double angle = r.nextDouble() * Math.PI * 2, d = 50 + r.nextDouble() * 110;
                int x = (int) (p.getX() + Math.cos(angle) * d), z = (int) (p.getZ() + Math.sin(angle) * d);
                level.getChunk(x >> 4, z >> 4);
                int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                BlockPos ground = new BlockPos(x, y - 1, z);
                if (level.getFluidState(ground).isEmpty() && level.getBlockState(ground).isSolid()) to = new BlockPos(x, y, z);
            }
            if (to != null) p.teleportTo(level, to.getX() + 0.5, to.getY(), to.getZ() + 0.5, r.nextFloat() * 360f, 0f);
            markNearbyTree(p);
            shuffleInventory(p);
            // Alone in the world, an hour or two really has gone by.
            if (p.getServer().getPlayerList().getPlayerCount() == 1) {
                ServerLevel overworld = p.getServer().overworld();
                overworld.setDayTime(overworld.getDayTime() + 1000 + r.nextInt(1500));
            }
            p.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 160, 0, false, false));
            p.sendSystemMessage(Component.literal("You don't remember walking here.").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        });
    }

    /** His mark, fresh, on a tree trunk next to where you woke up (only ever drawn into air). */
    public static boolean markNearbyTree(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        BlockPos center = player.blockPosition();
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-6, -2, -6), center.offset(6, 4, 6))) {
            if (!level.getBlockState(p).is(BlockTags.LOGS)) continue;
            for (var face : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                BlockPos at = p.relative(face);
                if (level.getBlockState(at).isAir() && WallDecalBlock.canHang(level, at, face)) {
                    level.setBlock(at, com.faceless.block.MarkBlock.of(ModBlocks.HIS_MARK.get(), face,
                            com.faceless.block.MarkDesign.random(player.getRandom())), 3);
                    return true;
                }
            }
        }
        return false;
    }

    /** A few of your things aren't where you left them. */
    static void shuffleInventory(ServerPlayer player) {
        var inv = player.getInventory();
        RandomSource r = player.getRandom();
        for (int i = 0; i < 4; i++) {
            int a = r.nextInt(36), b = r.nextInt(36);
            ItemStack sa = inv.getItem(a);
            inv.setItem(a, inv.getItem(b));
            inv.setItem(b, sa);
        }
    }

    // ================================================================ the world: what counts

    /** Close to where people live: in or near a village (its houses, even with nobody about), a villager, or a bed. */
    public static boolean nearPeople(ServerPlayer proxy, BlockPos pos) {
        return nearPeople(proxy, pos, true);
    }

    /** {@code ownBed}: whether the proxy's own bed counts (it does for signs and pages, not for stealing). */
    public static boolean nearPeople(ServerPlayer proxy, BlockPos pos, boolean ownBed) {
        ServerLevel level = proxy.serverLevel();
        if (level.isCloseToVillage(pos, 3)) return true; // within about 48 blocks of a village's beds and workstations
        if (!level.getEntitiesOfClass(AbstractVillager.class, new net.minecraft.world.phys.AABB(pos).inflate(40)).isEmpty()) return true;
        for (ServerPlayer other : proxy.getServer().getPlayerList().getPlayers()) {
            if (other == proxy && !ownBed) continue;
            BlockPos bed = other.getRespawnPosition(); // anyone's (yours too, for signs and pages): where people sleep
            if (bed != null && other.getRespawnDimension() == level.dimension() && bed.distSqr(pos) < 40 * 40) return true;
        }
        return false;
    }

    /** Charcoal drew his mark somewhere. */
    public static void onMark(ServerPlayer player, BlockPos at, boolean onTree) {
        if (onTree) progress(player, player.getData(ModAttachments.HAUNT), Mission.MARK_TREES, 1);
    }

    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        HauntData data = player.getData(ModAttachments.HAUNT);
        if (!data.proxy) return;
        BlockState placed = event.getPlacedBlock();
        Mission m = Mission.byName(data.missionType);
        Mission kind = placed.getBlock() instanceof SignBlock ? Mission.POST_SIGNS : placed.is(ModBlocks.NAILED_PAGES.get()) ? Mission.NAIL_PAGES : null;
        if (kind == null || kind != m) return;
        if (nearPeople(player, event.getPos())) progress(player, data, kind, 1);
    }

    public static void onDeath(LivingDeathEvent event) {
        ServerPlayer killer = Partners.worker(event.getSource().getEntity()); // (their own work, or their partner's)
        if (killer == null) return;
        HauntData data = killer.getData(ModAttachments.HAUNT);
        if (!data.proxy) return;
        Partners.credit(data, event.getSource().getEntity());
        if (event.getEntity() instanceof AbstractVillager) progress(killer, data, Mission.KILL_VILLAGERS, 1);
        if (event.getEntity() instanceof AbstractVillager dead && Mission.byName(data.missionType) == Mission.KILL_VILLAGE && data.missionHasPos) {
            double dx = dead.getX() - data.missionX, dz = dead.getZ() - data.missionZ;
            if (dx * dx + dz * dz < 80 * 80) {
                // how many are left there, now they're here to count: it's done when there's nobody
                int left = killer.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.npc.Villager.class,
                        new net.minecraft.world.phys.AABB(new BlockPos(data.missionX, (int) dead.getY(), data.missionZ)).inflate(64, 64, 64),
                        o -> o != dead && o.isAlive()).size();
                data.missionGoal = data.missionProgress + 1 + left;
                progress(killer, data, Mission.KILL_VILLAGE, 1);
            }
        }
        if (event.getEntity() instanceof ServerPlayer victim && victim.getGameProfile().getName().equals(data.missionTarget)) {
            progress(killer, data, Mission.KILL_PLAYER, 1);
        }
    }

    /** A knife in the back does double damage. */
    public static void onDamage(LivingIncomingDamageEvent event) {
        if (event.getSource().is(Backstab.BACKSTAB)) return; // that one's already the end of them
        if (!(event.getSource().getEntity() instanceof LivingEntity attacker) || event.getSource().getDirectEntity() != attacker) return;
        if (!attacker.getMainHandItem().is(ModItems.KNIFE.get())) return;
        LivingEntity target = event.getEntity();
        if (fromBehind(target, attacker)) {
            event.setAmount(event.getAmount() * 2f);
        }
    }

    /** It went in: you hear it (from behind, deeper). */
    public static void onCut(net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post event) {
        if (event.getNewDamage() <= 0 || event.getSource().is(Backstab.BACKSTAB)) return; // (that scene has its own)
        if (!(event.getSource().getEntity() instanceof LivingEntity attacker) || event.getSource().getDirectEntity() != attacker) return;
        LivingEntity target = event.getEntity();
        if (!attacker.getMainHandItem().is(ModItems.KNIFE.get()) || target.level().isClientSide) return;
        target.level().playSound(null, target.getX(), target.getY() + target.getBbHeight() * 0.6, target.getZ(), ModSounds.KNIFE_HIT.get(), attacker.getSoundSource(),
                0.8f, (fromBehind(target, attacker) ? 0.82f : 0.97f) + target.getRandom().nextFloat() * 0.1f);
    }

    /** True if {@code attacker} is behind {@code target} (the target is facing away). */
    public static boolean fromBehind(LivingEntity target, LivingEntity attacker) {
        Vec3 facing = Vec3.directionFromRotation(0, target.getYHeadRot());
        Vec3 toAttacker = attacker.position().subtract(target.position()).multiply(1, 0, 1).normalize();
        return facing.dot(toAttacker) < -0.3;
    }

    /**
     * A proxy he trusts a little (level 1) can live on rotten flesh: it doesn't make them ill (the hunger it gives is
     * taken off again at once), and it feeds them as well as cooked meat.
     */
    public static void onEaten(net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !event.getItem().is(Items.ROTTEN_FLESH)) return;
        HauntData data = p.getData(ModAttachments.HAUNT);
        if (!data.proxy || level(data) < 1) return;
        p.removeEffect(MobEffects.HUNGER);
        p.getFoodData().eat(4, 0.8f); // (on top of its own four: a steak's worth altogether)
    }

    /** How long between the times he keeps his most trusted from dying. */
    public static final long SAVE_EVERY = HauntData.DAY * 3;

    /**
     * A proxy he trusts completely (level 6) and what would have killed them: not yet. Once every three days; not from
     * him (or his other proxies' knives), and not from the void or a command.
     */
    public static void onProxyDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        HauntData data = p.getData(ModAttachments.HAUNT);
        long now = p.getServer().overworld().getGameTime();
        var src = event.getSource();
        if (!data.proxy || level(data) < 6 || (data.proxySavedAt != 0 && now - data.proxySavedAt < SAVE_EVERY)) return;
        if (src.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY) || src.is(Butcher.TORN) || src.is(Butcher.BEHEADED)
                || src.is(Backstab.BACKSTAB)) return;
        event.setCanceled(true);
        data.proxySavedAt = now;
        p.setHealth(6f);
        p.removeAllEffects();
        p.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 20 * 12, 1));
        p.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 20 * 6, 3));
        p.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 20 * 20, 0));
        p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 80, 0, false, false));
        p.level().playSound(null, p.blockPosition(), com.faceless.registry.ModSounds.TELEPORT.get(), SoundSource.HOSTILE, 0.8f, 0.6f);
        Him.whisper(p, "not yet. you still have work to do.");
    }

    /** Monsters leave a masked proxy alone (and, once he trusts them enough, so do iron golems). */
    public static void onTarget(LivingChangeTargetEvent event) {
        if (event.getEntity() instanceof net.minecraft.world.entity.animal.IronGolem
                && event.getNewAboutToBeSetTarget() instanceof ServerPlayer g) {
            HauntData gd = g.getData(ModAttachments.HAUNT);
            if (gd.proxy && level(gd) >= 3 && MaskItem.wearing(g)) event.setCanceled(true);
            return;
        }
        if (event.getEntity() instanceof Mob && event.getEntity() instanceof Enemy
                && event.getNewAboutToBeSetTarget() instanceof ServerPlayer p
                && p.getData(ModAttachments.HAUNT).proxy && MaskItem.wearing(p)
                && !(event.getEntity() instanceof FacelessEntity)
                && !(event.getEntity() instanceof com.faceless.entity.ProxyEntity)) { // (his people know who's who without it: see ProxyEntity.wants)
            event.setCanceled(true);
        }
    }

    // ---- bodies and blood

    /** A body set down, hung from a branch or put on a hook by {@code player}: his work, maybe. */
    public static void onBodyPlaced(ServerPlayer player, com.faceless.entity.CorpseEntity body) {
        Deals.onBody(player, body); // (someone buying him off, perhaps)
        if (!body.isAlive()) return;
        HauntData data = player.getData(ModAttachments.HAUNT);
        Mission m = Mission.byName(data.missionType);
        if (!data.proxy || (m != Mission.BRING_BODY && m != Mission.HANG_BODY)) return;
        // a villager they killed themselves, since he asked (and not one that's already counted)
        if (!"minecraft:villager".equals(body.kind()) || !player.getUUID().equals(body.killer()) || body.died() < data.missionStart
                || body.forHim() != null || body.countedFor() == data.missionStart) {
            return;
        }
        ServerLevel level = player.serverLevel();
        if (m == Mission.BRING_BODY) {
            if (com.faceless.death.BloodWork.hisSignNear(level, body.blockPosition(), 4) == null) return;
            boolean counts = geared(player, data);
            progress(player, data, m, 1);
            if (counts) body.leaveForHim(player.getUUID());
        } else if ((body.lie() == com.faceless.entity.CorpseEntity.Lie.HANGING || body.lie() == com.faceless.entity.CorpseEntity.Lie.HOOKED)
                && body.anchor() != null // (from a branch, or on a meat hook: either way, hung up for the others to see)
                && nearPeople(player, body.anchor(), false)) {
            if (geared(player, data)) body.countFor(data.missionStart);
            progress(player, data, m, 1);
        }
    }

    /** Blood poured out under his mark by one of his proxies ({@code levels}: a bottle one, a bucket three). */
    public static void onOffering(ServerPlayer player, HauntData data, int levels, long now) {
        if (Mission.byName(data.missionType) == Mission.BRING_BLOOD) {
            progress(player, data, Mission.BRING_BLOOD, levels);
        } else if (data.proxyAnger > 0) {
            data.proxyAnger--; // it pleases him: a little less angry
            Him.whisper(player, "...better.");
        } else {
            Him.earn(player, 1); // an offering he didn't ask for
        }
    }

    // ---- stealing

    private record Opened(int count, boolean someoneElses) {}

    private static final Map<UUID, Opened> OPENED = new HashMap<>();

    public static void onOpen(PlayerContainerEvent.Open event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !(event.getContainer() instanceof ChestMenu)) return;
        HauntData data = p.getData(ModAttachments.HAUNT);
        if (!data.proxy || Mission.byName(data.missionType) != Mission.STEAL) return;
        OPENED.put(p.getUUID(), new Opened(count(p, data.missionTarget), nearPeople(p, p.blockPosition(), false)));
    }

    public static void onClose(PlayerContainerEvent.Close event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Opened opened = OPENED.remove(p.getUUID());
        HauntData data = p.getData(ModAttachments.HAUNT);
        int taken = opened == null ? 0 : count(p, data.missionTarget) - opened.count();
        if (opened != null && opened.someoneElses() && taken > 0) progress(p, data, Mission.STEAL, taken);
    }

    private static int count(ServerPlayer p, String itemId) {
        ResourceLocation id = ResourceLocation.tryParse(itemId);
        Item item = id == null ? Items.AIR : BuiltInRegistries.ITEM.get(id);
        return p.getInventory().countItem(item);
    }

    // ---- the impossible one

    /**
     * Diamonds lying on the ground among enough of his totems. When there are sixty-four, he takes them
     * (exactly sixty-four). Checked every five seconds.
     */
    private static void sacrifice(ServerPlayer player, HauntData data, long now) {
        ServerLevel level = player.serverLevel();
        if (countTotems(level, player.blockPosition(), 7) < SACRIFICE_TOTEMS) {
            data.missionProgress = 0; // only what lies inside his circle counts
            return;
        }
        List<ItemEntity> laid = level.getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(6, 3, 6),
                e -> e.isAlive() && e.getItem().is(Items.DIAMOND));
        int diamonds = 0;
        for (ItemEntity e : laid) diamonds += e.getItem().getCount();
        data.missionProgress = Math.min(diamonds, data.missionGoal);
        if (diamonds < data.missionGoal) return;
        if (!geared(player, data)) {
            scold(player, data, now);
            return;
        }
        int need = data.missionGoal;
        for (ItemEntity e : laid) {
            if (need <= 0) break;
            ItemStack stack = e.getItem().copy();
            int take = Math.min(need, stack.getCount());
            need -= take;
            stack.shrink(take);
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE, e.getX(), e.getY() + 0.2, e.getZ(), 6, 0.1, 0.1, 0.1, 0.01);
            if (stack.isEmpty()) e.discard();
            else e.setItem(stack);
        }
        level.playSound(null, player.blockPosition(), ModSounds.TELEPORT.get(), SoundSource.HOSTILE, 1.2f, 0.6f);
        Net.send(player, new JumpscarePayload(1));
        complete(player, data, now);
    }

    /** Diamonds a proxy throws down during the sacrifice stay where they fall for a minute (long enough for him). */
    public static void onToss(net.neoforged.neoforge.event.entity.item.ItemTossEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer p) || !event.getEntity().getItem().is(Items.DIAMOND)) return;
        HauntData data = p.getData(ModAttachments.HAUNT);
        if (data.proxy && Mission.byName(data.missionType) == Mission.SACRIFICE) event.getEntity().setPickUpDelay(20 * 60);
    }

    // ---- luring

    private static void lure(ServerPlayer player, HauntData data, long now) {
        ServerPlayer target = player.getServer().getPlayerList().getPlayerByName(data.missionTarget);
        ServerLevel level = player.serverLevel();
        boolean ok = target != null && target.level() == level && !level.isDay() && target.distanceToSqr(player) < 36
                && level.canSeeSky(target.blockPosition().above()) && nearTrees(level, target.blockPosition());
        data.lureSeconds = ok ? data.lureSeconds + 1 : 0;
        if (ok && data.lureSeconds == 5) Him.whisper(player, "keep them there.");
        if (data.lureSeconds < lureSecondsNeeded(data)) return;
        HauntData td = target.getData(ModAttachments.HAUNT);
        if (td.forest.active || td.ending != Ending.NONE) {
            data.lureSeconds = 0;
            return;
        }
        target.sendSystemMessage(Component.literal("Something tall was standing behind you.").withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC));
        DeadForest.enter(target, td);
        Posters.postMissing(target);
        progress(player, data, Mission.LURE, 1);
    }

    private static boolean nearTrees(ServerLevel level, BlockPos pos) {
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-6, -1, -6), pos.offset(6, 6, 6))) {
            if (level.getBlockState(p).is(BlockTags.LOGS)) return true;
        }
        return false;
    }

    // ---- building

    /**
     * An altar: three dead logs stacked, his mark or a mask hung on the top one, and at least four
     * dark stone bricks around its foot. Returns the bottom log, or null.
     */
    @Nullable
    public static BlockPos findAltar(Level level, BlockPos near, int radius) {
        for (BlockPos p : BlockPos.betweenClosed(near.offset(-radius, -2, -radius), near.offset(radius, 2, radius))) {
            if (!level.getBlockState(p).is(ModBlocks.DEAD_LOG.get())) continue;
            if (level.getBlockState(p.below()).is(ModBlocks.DEAD_LOG.get())) continue; // start from the bottom
            if (!level.getBlockState(p.above()).is(ModBlocks.DEAD_LOG.get()) || !level.getBlockState(p.above(2)).is(ModBlocks.DEAD_LOG.get())) continue;
            BlockPos top = p.above(2);
            boolean hung = false;
            for (var d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                BlockState s = level.getBlockState(top.relative(d));
                if ((s.is(ModBlocks.HIS_MARK.get()) || s.is(ModBlocks.MASK_HANGING.get())) && s.getValue(WallDecalBlock.FACING) == d) hung = true;
            }
            if (!hung) continue;
            int stones = 0;
            for (BlockPos q : BlockPos.betweenClosed(p.offset(-2, -1, -2), p.offset(2, 0, 2))) {
                BlockState s = level.getBlockState(q);
                if (s.is(ModBlocks.DARK_STONE_BRICKS.get()) || s.is(ModBlocks.CRACKED_DARK_STONE_BRICKS.get()) || s.is(ModBlocks.MARKED_STONE_BRICKS.get())) stones++;
            }
            if (stones >= 4) return p.immutable();
        }
        return null;
    }

    public static int countTotems(Level level, BlockPos near, int radius) {
        int n = 0;
        for (BlockPos p : BlockPos.betweenClosed(near.offset(-radius, -3, -radius), near.offset(radius, 4, radius))) {
            if (level.getBlockState(p).is(ModBlocks.STICK_TOTEM.get())) n++;
        }
        return n;
    }

    // ================================================================ helpers

    private static String itemName(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        return rl == null ? "something" : new ItemStack(BuiltInRegistries.ITEM.get(rl)).getHoverName().getString().toLowerCase(Locale.ROOT);
    }

    private static ItemStack named(ItemStack stack, String name) {
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(" " + name).withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC));
        return stack;
    }

    private static void give(ServerPlayer player, ItemStack stack) {
        if (!player.getInventory().add(stack)) player.drop(stack, false);
    }
}
