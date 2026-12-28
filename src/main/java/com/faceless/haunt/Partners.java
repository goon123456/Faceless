package com.faceless.haunt;

import com.faceless.block.MarkBlock;
import com.faceless.block.MarkDesign;
import com.faceless.block.WallDecalBlock;
import com.faceless.config.FacelessConfig;
import com.faceless.entity.FacelessEntity;
import com.faceless.entity.NamedProxy;
import com.faceless.entity.ProxyEntity;
import com.faceless.registry.ModAttachments;
import com.faceless.registry.ModBlocks;
import com.faceless.registry.ModItems;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Now and then he doesn't send his proxy to work alone: one of the named ones (entity/NamedProxy) goes with them, and
 * he picks which. It's the real one, the only one there is in the world, with whatever wounds it has: it can die of it.
 *
 * <p>They walk out of the trees to you, keep near you, fight what you fight and what fights you, and do some of the
 * work (up to about half: see {@link #help}). They go back to the trees when the job's over, or when they're too badly
 * hurt. They never touch anyone who's his, nor (unless that's the job, or you or they were hit first) any other player.
 * Hit them and they'll take it twice; the third time they're done with you. (What goes on in their own head for this is
 * in entity/Named.)
 */
public final class Partners {
    private Partners() {}

    /** Further from you than this, they turn up near you again. */
    private static final int FAR = 36;

    // ================================================================ who goes

    /** Work there's a second pair of hands for. (Not following someone unseen, not smiling someone into the trees, not a gift.) */
    static boolean suits(@Nullable Proxy.Mission m) {
        return m != null && switch (m) {
            case CRAFT_KIT, SACRIFICE, LURE, STALK, DELIVER_GIFT -> false;
            default -> true;
        };
    }

    /** A job's just been given: so often (a setting; about one job in three), someone's sent along. */
    static void maybe(ServerPlayer player, HauntData data) {
        if (!suits(Proxy.Mission.byName(data.missionType)) || player.level().getDifficulty() == Difficulty.PEACEFUL) return;
        if (player.getRandom().nextInt(100) >= FacelessConfig.partnerChance()) return;
        send(player, data, null);
    }

    /** This one (or, null, whichever he feels like) goes with them on the job they have. Null: there was nobody to send. */
    @Nullable
    public static NamedProxy send(ServerPlayer player, HauntData data, @Nullable NamedProxy who) {
        MinecraftServer server = player.getServer();
        long now = server.overworld().getGameTime();
        NamedProxies all = NamedProxies.get(server);
        if (who == null) {
            List<NamedProxy> free = new ArrayList<>();
            for (NamedProxy n : NamedProxy.values()) if (all.free(n, now) && !promised(server, n) && !Bonds.left(server, n)) free.add(n);
            if (free.isEmpty()) return null;
            who = free.get(player.getRandom().nextInt(free.size()));
        } else if (all.state(who) == NamedProxies.DEAD) {
            return null;
        }
        data.partner = who.id;
        data.partnerHelped = 0;
        data.partnerNext = now + 20 * 11; // (a few seconds after he's told them)
        String name = said(who);
        String line = switch (player.getRandom().nextInt(4)) {
            case 0 -> "you're not going alone this time. " + name + " is coming with you.";
            case 1 -> "i'm sending " + name + " with you. don't slow them down.";
            case 2 -> "take " + name + " with you. they've done this before.";
            default -> name + " goes with you. do it together.";
        };
        int id = who.id;
        Correspondence.later(player, 130, p -> {
            if (p.getData(ModAttachments.HAUNT).partner == id) Him.whisper(p, line);
        });
        com.faceless.ai.Events.note(player, "partner", "you sent " + who.name + " to do the work with them");
        return who;
    }

    /** Someone who's here is to work with this one: nobody else gets them meanwhile. */
    public static boolean promised(MinecraftServer server, NamedProxy who) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (p.getData(ModAttachments.HAUNT).partner == who.id) return true;
        return false;
    }

    /** Who's on the job with them, if anyone. */
    @Nullable
    public static NamedProxy with(HauntData data) {
        return data.proxy && Proxy.Mission.byName(data.missionType) != null ? NamedProxy.byId(data.partner) : null;
    }

    /** The job's over (or taken back, or there's another): they go. */
    static void over(ServerPlayer player, HauntData data, boolean done) {
        NamedProxy who = NamedProxy.byId(data.partner);
        data.partner = 0;
        data.partnerHelped = 0;
        if (who == null) return;
        ProxyEntity e = NamedProxies.find(player.getServer(), who);
        if (e == null || e.named() == null || !e.named().with(player)) return;
        if (done) NamedTalk.regard(player, who, 1);
        if (done) Bonds.closer(player, who, 5, false);
        if (done) NamedTalk.lived(player, who, "you did a job for him together");
        if (done && e.level() == player.level() && e.distanceToSqr(player) < 40 * 40) say(player, who, WORDS.get(who).bye());
        e.named().goHome();
    }

    // ================================================================ every second

    public static void tick(ServerPlayer player, HauntData data, long now) {
        if (data.partner == 0) return;
        NamedProxy who = with(data);
        MinecraftServer server = player.getServer();
        if (who == null || NamedProxies.get(server).state(who) == NamedProxies.DEAD) {
            data.partner = 0;
            return;
        }
        ProxyEntity e = NamedProxies.find(server, who);
        if (e == null) {
            if (now >= data.partnerNext && player.isAlive() && !player.isSpectator()) arrive(player, data, who, now);
            return;
        }
        if (e.named() != null && e.named().home() != null) e.named().goWith(player); // (up from the table, and out)
        if (e.named() == null || !e.named().with(player)) {
            data.partner = 0; // (someone else has them)
            return;
        }
        if (!player.isAlive() || player.isSpectator()) return;
        double far = e.level() == player.level() ? e.distanceTo(player) : Double.MAX_VALUE;
        if (far > (e.named().waiting() ? 80 : FAR) && e.level() == player.level()) {
            catchUp(player, e);
            return;
        }
        if (far < FAR && now >= data.partnerNext && e.getTarget() == null && !e.named().waiting() && !e.named().busy()) help(player, data, e, now);
        if (far < 16 && e.getTarget() == null && e.named().remarks()) NamedTalk.remark(player, e);
    }

    /** Out of the trees, a little way off, where you aren't looking; and over to you. */
    private static void arrive(ServerPlayer player, HauntData data, NamedProxy who, long now) {
        if (player.level().getDifficulty() == Difficulty.PEACEFUL || com.faceless.world.Wards.covers(player.serverLevel(), player.blockPosition())) return;
        Vec3 at = SightingFinder.find(player, 12, 24, false, false, false);
        if (at == null) return; // (nowhere yet: again in a second)
        ProxyEntity e = NamedProxies.recall(player.serverLevel(), who, BlockPos.containing(at));
        if (e == null || e.named() == null) {
            data.partner = 0;
            return;
        }
        e.named().goWith(player);
        data.partnerNext = now + 20 * 25;
    }

    /** They've lost you, or you've gone a long way in a hurry: near you again, from where you aren't looking. */
    private static void catchUp(ServerPlayer player, ProxyEntity e) {
        Vec3 at = SightingFinder.find(player, 10, 20, false, false, false);
        if (at == null) return;
        e.setTarget(null);
        e.getNavigation().stop();
        e.teleportTo(at.x, at.y, at.z);
        e.named().waitHere(false);
    }

    // ================================================================ what they do about the work

    /** Up to about half of it's theirs to do. */
    static int share(HauntData data) {
        return data.missionGoal / 2;
    }

    /**
     * Their part of the job, a bit at a time, while you're dressed for it: a villager here and there (by day they wait for
     * you to start), his mark on a tree, a page or a sign where people live, something out of someone's chest, or the
     * things you need for it put in your hand.
     */
    private static void help(ServerPlayer player, HauntData data, ProxyEntity e, long now) {
        Proxy.Mission m = Proxy.Mission.byName(data.missionType);
        ServerLevel level = player.serverLevel();
        if (m == null || !Proxy.geared(player, data) || com.faceless.world.Wards.covers(level, player.blockPosition())) return;
        RandomSource r = e.getRandom();
        NamedProxy who = e.who();
        boolean some = data.partnerHelped < share(data);
        switch (m) {
            case KILL_VILLAGERS -> {
                if (some && started(level, data)) villager(player, data, e, now + 20 * 15);
            }
            case KILL_VILLAGE -> {
                if (started(level, data)) villager(player, data, e, now + 20 * 4);
            }
            case BRING_BODY, HANG_BODY -> {
                // (one, for you to carry; and only by night, near where they live)
                if (data.partnerHelped == 0 && !level.isDay()) villager(player, data, e, now + 20 * 30);
            }
            case MARK_TREES -> {
                if (some && mark(level, e)) did(player, data, m, now + 20 * (12 + r.nextInt(12)));
            }
            case NAIL_PAGES -> {
                if (some && nail(player, level, e)) did(player, data, m, now + 20 * (20 + r.nextInt(20)));
            }
            case POST_SIGNS -> {
                if (some && post(player, level, e)) did(player, data, m, now + 20 * (20 + r.nextInt(20)));
            }
            case STEAL -> {
                if (!some || !Proxy.nearPeople(player, e.blockPosition(), false)) return;
                ResourceLocation id = ResourceLocation.tryParse(data.missionTarget);
                if (id == null) return;
                hand(player, e, new ItemStack(BuiltInRegistries.ITEM.get(id)));
                did(player, data, m, now + 20 * (20 + r.nextInt(20)));
            }
            case BUILD_ALTAR -> once(player, data, e, new ItemStack(ModBlocks.DEAD_LOG.get(), 3), new ItemStack(ModBlocks.DARK_STONE_BRICKS.get(), 4));
            case BUILD_TOTEMS -> once(player, data, e, new ItemStack(ModBlocks.STICK_TOTEM.get(), Math.max(1, share(data))));
            case BRING_BLOOD -> once(player, data, e, new ItemStack(ModItems.BLOOD_BOTTLE.get(), Math.max(1, share(data))));
            default -> {}
        }
    }

    private static boolean started(ServerLevel level, HauntData data) {
        return !level.isDay() || data.missionProgress > 0;
    }

    private static void did(ServerPlayer player, HauntData data, Proxy.Mission m, long next) {
        data.partnerHelped++;
        data.partnerNext = next;
        Proxy.progress(player, data, m, 1);
    }

    private static void once(ServerPlayer player, HauntData data, ProxyEntity e, ItemStack... things) {
        if (data.partnerHelped > 0 || e.distanceToSqr(player) > 7 * 7) return;
        data.partnerHelped = 1;
        for (ItemStack s : things) hand(player, e, s);
    }

    /** Tossed over to you. */
    private static void hand(ServerPlayer player, ProxyEntity e, ItemStack what) {
        Component line = Component.literal(e.who().name + " hands you " + what.getCount() + " x ").append(what.getHoverName()).append(".")
                .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC);
        e.getLookControl().setLookAt(player, 60f, 60f);
        e.swing(InteractionHand.MAIN_HAND);
        ItemEntity item = new ItemEntity(e.level(), e.getX(), e.getEyeY() - 0.3, e.getZ(), what);
        Vec3 to = player.position().subtract(e.position());
        item.setDeltaMovement(to.x * 0.09, 0.2, to.z * 0.09);
        item.setPickUpDelay(10);
        e.level().addFreshEntity(item);
        player.sendSystemMessage(line);
    }

    /** One of the villagers near them. */
    private static void villager(ServerPlayer player, HauntData data, ProxyEntity e, long next) {
        Villager best = null;
        for (Villager v : e.level().getEntitiesOfClass(Villager.class, e.getBoundingBox().inflate(20, 8, 20), v -> !v.isBaby() && foe(player, e, v))) {
            if (best == null || v.distanceToSqr(e) < best.distanceToSqr(e)) best = v;
        }
        if (best == null) return;
        data.partnerNext = next;
        e.setTarget(best);
    }

    /** His mark, on a trunk by them that hasn't one (only ever drawn into air). */
    private static boolean mark(ServerLevel level, ProxyEntity e) {
        BlockPos c = e.blockPosition();
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-3, 1, -3), c.offset(3, 1, 3))) {
            if (!level.getBlockState(p).is(BlockTags.LOGS)) continue;
            boolean done = false;
            for (BlockPos q : BlockPos.betweenClosed(p.offset(-1, -1, -1), p.offset(1, 2, 1))) done |= level.getBlockState(q).is(ModBlocks.HIS_MARK.get());
            if (done) continue;
            BlockPos at = free(level, p, e);
            if (at == null) continue;
            level.setBlock(at, MarkBlock.of(ModBlocks.HIS_MARK.get(), face(p, at), MarkDesign.random(e.getRandom())), 3);
            level.playSound(null, at, SoundEvents.GRAVEL_HIT, SoundSource.HOSTILE, 0.6f, 1.4f);
            busy(e, at);
            return true;
        }
        return false;
    }

    /** One of his pages, on a wall by them, where people live. */
    private static boolean nail(ServerPlayer player, ServerLevel level, ProxyEntity e) {
        BlockPos c = e.blockPosition();
        if (!Proxy.nearPeople(player, c)) return false;
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-3, 1, -3), c.offset(3, 1, 3))) {
            BlockState s = level.getBlockState(p);
            if (!s.is(BlockTags.LOGS) && !s.is(BlockTags.PLANKS) && !s.is(Blocks.COBBLESTONE) && !s.is(BlockTags.TERRACOTTA)) continue;
            BlockPos at = free(level, p, e);
            if (at == null) continue;
            level.setBlock(at, ModBlocks.NAILED_PAGES.get().defaultBlockState().setValue(WallDecalBlock.FACING, face(p, at)), 3);
            hammer(player, level, e, at);
            busy(e, at);
            return true;
        }
        return false;
    }

    private static final String[][] WARNINGS = {{"DON'T GO", "IN THE TREES"}, {"HE SEES", "YOUR WINDOWS"}, {"STAY INSIDE", "AFTER DARK"}, {"HE TOOK", "MY BROTHER"}, {"LEAVE", "BEFORE WINTER"}};

    /** A sign put up on the ground by them, where people live (in pure air, on something solid). */
    private static boolean post(ServerPlayer player, ServerLevel level, ProxyEntity e) {
        BlockPos c = e.blockPosition();
        if (!Proxy.nearPeople(player, c)) return false;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos at = c.relative(d);
            if (!level.getBlockState(at).isAir() || !level.getBlockState(at.above()).isAir() || !level.getBlockState(at.below()).isSolid()) continue;
            if (!level.getEntitiesOfClass(LivingEntity.class, new AABB(at)).isEmpty()) continue;
            BlockState s = Blocks.DARK_OAK_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION, e.getRandom().nextInt(16));
            if (!s.canSurvive(level, at)) continue;
            level.setBlock(at, s, 3);
            if (level.getBlockEntity(at) instanceof SignBlockEntity sign) {
                String[] w = WARNINGS[e.getRandom().nextInt(WARNINGS.length)];
                SignText text = new SignText().setColor(DyeColor.RED);
                for (int i = 0; i < w.length; i++) text = text.setMessage(i + 1, Component.literal(w[i]));
                sign.setText(text, true);
                sign.setText(text, false);
                player.getData(ModAttachments.HAUNT).markSignAnswered(Correspondence.signKey(at, Correspondence.signText(sign)));
            }
            hammer(player, level, e, at);
            busy(e, at);
            return true;
        }
        return false;
    }

    /** The side of {@code block} nearest them with nothing but air against it, or null. */
    @Nullable
    private static BlockPos free(ServerLevel level, BlockPos block, ProxyEntity e) {
        BlockPos best = null;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos at = block.relative(d);
            if (!level.getBlockState(at).isAir() || !WallDecalBlock.canHang(level, at, d)) continue;
            if (best == null || at.distToCenterSqr(e.position()) < best.distToCenterSqr(e.position())) best = at;
        }
        return best;
    }

    private static Direction face(BlockPos block, BlockPos at) {
        return Direction.getNearest(at.getX() - block.getX(), 0, at.getZ() - block.getZ());
    }

    /** Nailed up: three blows, the arm going with each. */
    private static void hammer(ServerPlayer player, ServerLevel level, ProxyEntity e, BlockPos at) {
        for (int i = 0; i < 3; i++) {
            Correspondence.later(player, i * 9, p -> {
                if (!e.isAlive()) return;
                e.swing(InteractionHand.MAIN_HAND);
                level.playSound(null, at, com.faceless.registry.ModSounds.HAMMER.get(), SoundSource.HOSTILE, 1f, 0.95f + level.random.nextFloat() * 0.1f);
            });
        }
    }

    private static void busy(ProxyEntity e, BlockPos at) {
        e.getNavigation().stop();
        e.getLookControl().setLookAt(Vec3.atCenterOf(at));
        e.swing(InteractionHand.MAIN_HAND);
    }

    // ================================================================ who they go for

    /** Someone they'd lift a hand to on your account. */
    public static boolean foe(ServerPlayer player, ProxyEntity e, @Nullable LivingEntity x) {
        if (x == null || x == player || x == e || !x.isAlive() || x.level() != e.level() || x.distanceToSqr(player) > 30 * 30) return false;
        if (x instanceof ProxyEntity || x instanceof FacelessEntity || x instanceof ArmorStand) return false;
        if (x instanceof OwnableEntity o && player.getUUID().equals(o.getOwnerUUID())) return false;
        if (x instanceof Villager v && (com.faceless.village.Villagers.soul(v).his() || com.faceless.village.Captives.is(v))) return false;
        if (x instanceof Animal a && !(a instanceof Mob mob && mob.getTarget() == player)) return false; // (you can see to your own dinner)
        if (x instanceof ServerPlayer p && (p.isCreative() || p.isSpectator() || ProxyEntity.his(p))) return false;
        return e.canAttack(x);
    }

    /** What you're fighting, or what's fighting you. */
    @Nullable
    public static LivingEntity fight(ServerPlayer player, ProxyEntity e) {
        LivingEntity by = player.getLastHurtByMob();
        if (by != null && player.tickCount - player.getLastHurtByMobTimestamp() < 100 && foe(player, e, by)) return by;
        LivingEntity at = player.getLastHurtMob();
        if (at != null && player.tickCount - player.getLastHurtMobTimestamp() < 100 && foe(player, e, at)) return at;
        return null;
    }

    /** The one you've both been sent for (any other player, they leave alone). */
    public static boolean quarry(ServerPlayer player, ServerPlayer other) {
        HauntData data = player.getData(ModAttachments.HAUNT);
        return Proxy.Mission.byName(data.missionType) == Proxy.Mission.KILL_PLAYER && other.getGameProfile().getName().equals(data.missionTarget)
                && other.distanceToSqr(player) < 30 * 30 && Proxy.geared(player, data);
    }

    /** Whose work this was: the player who did it, or the one whose partner did (if they're near, and dressed for it). */
    @Nullable
    public static ServerPlayer worker(@Nullable Entity killer) {
        if (killer instanceof ServerPlayer p) return p;
        if (!(killer instanceof ProxyEntity e) || e.named() == null) return null;
        ServerPlayer p = e.named().partner();
        return p != null && p.level() == e.level() && p.distanceToSqr(e) < 64 * 64 && Proxy.geared(p, p.getData(ModAttachments.HAUNT)) ? p : null;
    }

    /** (Theirs, not yours: it counts toward their share.) */
    static void credit(HauntData data, @Nullable Entity killer) {
        if (killer instanceof ProxyEntity) data.partnerHelped++;
    }

    // ================================================================ when it goes wrong

    /** Too badly hurt to go on: he calls them back, and they live. */
    public static void hurt(ServerPlayer player, NamedProxy who) {
        player.getData(ModAttachments.HAUNT).partner = 0;
        Him.whisper(player, said(who) + " is bleeding too much. i've called them back. finish it alone.");
    }

    public static void died(ServerPlayer player, NamedProxy who, boolean byYou) {
        player.getData(ModAttachments.HAUNT).partner = 0;
        if (byYou) {
            Him.whisper(player, "you killed " + said(who) + ". i gave them to you to work with.");
            Him.earn(player, -8);
        } else {
            Him.whisper(player, said(who) + " is dead. there won't be another. finish it alone.");
        }
        com.faceless.ai.Events.note(player, "partner", who.name + ", who you sent to work with them, was killed" + (byYou ? " by them" : ""));
    }

    /** You've hit them: twice they let it go. {@code times}: how many that makes. */
    public static void struck(ServerPlayer player, NamedProxy who, int times) {
        boolean quiet = who.line == null;
        NamedTalk.regard(player, who, -1);
        if (times == 1) say(player, who, quiet ? "*stops and looks at you." : "watch where you swing that.");
        else if (times == 2) say(player, who, quiet ? "*steps right up to you and doesn't move." : "once more and i hit back.");
        else {
            player.getData(ModAttachments.HAUNT).partner = 0;
            say(player, who, quiet ? "*shakes their head slowly." : "that's three. i'm not working with you.");
            Him.earn(player, -2);
        }
    }

    // ================================================================ what they say

    /** Hello, something while you work, and goodbye. (A line starting with * is something they do: some of them never speak.) */
    private record Words(String hello, String work, String bye) {}

    private static final Map<NamedProxy, Words> WORDS = new EnumMap<>(NamedProxy.class);

    static {
        words(NamedProxy.TOBY, "h-he said i go with you. d-don't wait for me, i'll k-keep up.", "it's f-fine. i don't f-feel the cold.", "th-that was quick. s-see you.");
        words(NamedProxy.HABIT, "he lent me to you, rabbit. try to keep up.", "give me the parts you don't want to do.", "that was fun, rabbit. we'll do it again.");
        words(NamedProxy.JEFF, "you're the one i'm with? fine. stay out of my way.", "nobody around here locks their windows.", "i'm done. get some sleep.");
        words(NamedProxy.CLOCKWORK, "we've got a deadline. move.", "we've been standing here for forty seconds.", "done, and with time left over.");
        words(NamedProxy.ALEX, "i'm not here to talk. keep walking.", "i've got eleven rounds left. don't make me use them on nothing.", "you never saw me. and delete the tape.");
        words(NamedProxy.JUDGE, "he's told me what they did. let's go.", "i've read the names. they're all guilty.", "that's the sentence carried out.");
        words(NamedProxy.RUNNER, "*bounces from foot to foot, waiting for you to move.", "*looks at the road, then at you, then at the road.", "*is already running for the trees.");
        words(NamedProxy.NATHAN, "*puts the axe over one shoulder and waits for you.", "*counts the houses on their fingers.", "*lifts the axe to you and walks off.");
        words(NamedProxy.XVIRUS, "stay upwind of me.", "don't touch my hands. or anything i've touched.", "wash before you eat anything.");
        words(NamedProxy.HOODIE, "*nods at you once.", "*looks back over one shoulder at the trees.", "*puts up a hand and walks off.");
        words(NamedProxy.CAT_HUNTER, "loki says you smell all right. we'll come along.", "don't feed him. he's had two mice today.", "come on, loki. home.");
        words(NamedProxy.EYELESS_JACK, "*turns their head toward the sound of your boots.", "*wipes the scalpel on a sleeve.", "*walks into the trees without a sound.");
        words(NamedProxy.JANE, "stay awake and we'll both get through this.", "i haven't slept since tuesday.", "go home. lock the door behind you.");
        words(NamedProxy.LIU, "i'll help you. if we find my brother, he's mine.", "white hoodie, black hair. shout if you see him.", "he wasn't here either.");
        words(NamedProxy.NINA, "we both got masks! well, you did. come on!", "do you think jeff's ever been to this one?", "aw. already?");
        words(NamedProxy.KAGEKAO, "heh. he picked us? heh heh.", "race you to the next one. heh.", "heh. bye bye.");
        words(NamedProxy.LAUGHING_JACK, "a new friend! want some candy? no? more for them.", "i brought enough for the whole village.", "party's over! keep the wrappers.");
        words(NamedProxy.PAINTER, "i'm nearly out of red. this should do.", "stay like that a second. good. i'll paint it later.", "that's enough red for a whole wall.");
        words(NamedProxy.SCARS, "*looks you up and down and grunts.", "*picks at a loose stitch and watches the road.", "*limps off toward the trees.");
        words(NamedProxy.MASKY, "*taps the pipe against one leg and waits for you.", "*points the pipe at the road ahead.", "*turns and walks off without looking back.");
        words(NamedProxy.DEADHEAD, "*drags the chain up beside you and stops.", "*winds the chain round one fist.", "*drags the chain back toward the trees.");
        words(NamedProxy.FIREBRAND, "*flicks the lighter open, and shut again.", "*holds a hand over the flame and leaves it there.", "*shuts the lighter and goes.");
        words(NamedProxy.SWAIN, "we've a full house tonight. after you.", "you missed your cue. i covered for you.", "and that's the curtain. good night.");
        words(NamedProxy.OBSERVER, "we'll walk beside you. we were behind you anyway.", "you've checked your pockets four times today.", "we have all of it on tape.");
        words(NamedProxy.CURSOR, "*flickers, and is standing next to you.", "*points ahead. the arm gets there after the hand.", "*flickers twice and turns to go.");
        words(NamedProxy.PERSOLUS, "he got me down all those stairs for this. well, come on.", "slow down. this leg's older than you are.", "good. i'm going back up.");
        words(NamedProxy.PUPPETEER, "he's tied you to me for tonight.", "lift your left arm. good. just checking.", "there. i've let go of you.");
        words(NamedProxy.ANN, "you hold the list. i'll hold the shears.", "you look pale. are you eating?", "that's all my patients. go home and rest.");
    }

    private static void words(NamedProxy who, String hello, String work, String bye) {
        WORDS.put(who, new Words(hello, work, bye));
    }

    /** (For the tests: everyone has something to say, or do.) */
    public static boolean hasWords(NamedProxy who) {
        return WORDS.containsKey(who);
    }

    /** They've got to you. */
    public static void hello(ServerPlayer player, NamedProxy who) {
        say(player, who, WORDS.get(who).hello());
        ProxyEntity e = NamedProxies.find(player.getServer(), who);
        if (e != null) NamedTalk.open(player, e); // (they're listening)
    }

    /** You've used them, empty-handed or not: a word; sneaking, they wait where they are, or come on again. */
    public static void talk(ServerPlayer player, ProxyEntity e) {
        NamedProxy who = e.who();
        e.getLookControl().setLookAt(player, 60f, 60f);
        if (!player.isShiftKeyDown()) {
            if (FacelessConfig.namedTalk()) NamedTalk.greet(player, e);
            else say(player, who, WORDS.get(who).work());
            return;
        }
        boolean wait = !e.named().waiting();
        e.named().waitHere(wait);
        player.displayClientMessage(Component.literal(who.name + (wait ? " waits here." : " comes with you.")).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), true);
    }

    private static void say(ServerPlayer player, NamedProxy who, String line) {
        ProxyEntity e = NamedProxies.find(player.getServer(), who);
        if (e != null) Scenes.bubble(e, line);
        player.sendSystemMessage(line.startsWith("*") ? Component.literal(who.name + " " + line.substring(1)).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC)
                : Component.literal("<" + who.name + "> " + line).withStyle(ChatFormatting.GRAY));
    }

    /** Their name as he says it. */
    static String said(NamedProxy who) {
        return who.name.toLowerCase(Locale.ROOT);
    }
}
