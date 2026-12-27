package com.faceless.haunt;

import com.faceless.Faceless;
import com.faceless.entity.FacelessEntity;
import com.faceless.network.ScarePayload;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.Random;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The small things between sightings: sounds that aren't there, messages nobody sent,
 * and a world that is not quite how you left it. Nothing ever happens where you are looking.
 */
public final class Torment {
    private Torment() {}

    public static void tick(ServerPlayer player, HauntData data, int stage, long now) {
        RandomSource rand = player.getRandom();
        if (data.nextScare < 0) {
            data.nextScare = now + interval(stage, rand);
            return;
        }
        if (now < data.nextScare) return;
        if (Dread.resting(data, now)) {
            data.nextScare = now + 600; // a breather: nothing at all
            return;
        }
        data.nextScare = now + (long) (interval(stage, rand) / Him.pressure(data) / com.faceless.world.Woods.pressure(player) / Company.factor(player)); // (hated: more often; of use to him: less)

        if (HisMind.begin(player, data, stage, now)) return; // (he has something in mind)

        // Try a few kinds; world tampering can fail if there is nothing nearby to tamper with.
        // Withdrawn: no gifts or sweet nothings for now.
        Him.Tier tier = Him.tier(player);
        boolean lighter = Adapt.countering(player, data, Adapt.Strategy.LIGHTER, stage);
        for (int attempt = 0; attempt < 4; attempt++) {
            ScareKind kind = pick(data, stage, tier, lighter, rand);
            if (trigger(player, kind, stage)) {
                Dread.remember(data, kind);
                Dread.cue(data, kind.clientSide ? 3f : 6f);
                HisMind.noticed(player, data, kind, now);
                return;
            }
        }
    }

    /** Time until the next small torment: stretched by the rarity setting. */
    static long interval(int stage, RandomSource rand) {
        return baseInterval(stage, rand) * com.faceless.config.FacelessConfig.rarity();
    }

    private static long baseInterval(int stage, RandomSource rand) {
        return switch (stage) {
            case 0 -> 4800 + rand.nextInt(4800); // 4-8 min
            case 1 -> 3600 + rand.nextInt(3600); // 3-6 min
            case 2 -> 2400 + rand.nextInt(2400); // 2-4 min
            default -> 1200 + rand.nextInt(1800); // 1-2.5 min
        };
    }

    /**
     * What he does depends on the tension (faint sounds when calm, bolder things when it's high), and never the same
     * thing twice in a row. If you light everything up, your lights go out more often.
     */
    /** For the automated tests. */
    public static ScareKind pickForTest(HauntData data, int stage, Him.Tier tier, boolean lighter, RandomSource rand) {
        return pick(data, stage, tier, lighter, rand);
    }

    static ScareKind pick(HauntData data, int stage, Him.Tier tier, boolean lighter, RandomSource rand) {
        List<ScareKind> options = new ArrayList<>();
        for (ScareKind kind : ScareKind.values()) {
            if (kind == ScareKind.GIFT) continue; // (his favorite's gifts come on their own: see Favorite)
            if (kind == ScareKind.WAVE || kind == ScareKind.BECKON || kind == ScareKind.CHILD) continue; // (those are sightings)
            if (lighter && kind == ScareKind.TORCHES) {
                options.add(kind);
                options.add(kind);
                options.add(kind);
                continue;
            }
            if (kind.minStage <= stage && Dread.allowed(kind, data.tension)) options.add(kind);
        }
        List<ScareKind> fresh = new ArrayList<>(options);
        fresh.removeIf(k -> Dread.recentlyUsed(data, k));
        List<ScareKind> pool = fresh.isEmpty() ? options : fresh;
        return pool.isEmpty() ? ScareKind.FOOTSTEPS : pool.get(rand.nextInt(pool.size()));
    }

    public static boolean trigger(ServerPlayer player, ScareKind kind, int stage) {
        return trigger(player, kind, stage, false);
    }

    /**
     * {@code forced}: asked for by a command. He looks further afield, doesn't mind being seen doing it,
     * and when there's nothing to use, does the next best thing instead of nothing.
     */
    public static boolean trigger(ServerPlayer player, ScareKind kind, int stage, boolean forced) {
        // Incense, salt, a charm (see Wards): most of what he'd do to you there doesn't come. Most.
        if (!forced && com.faceless.world.Wards.sanctuary(player.serverLevel(), player.blockPosition())) {
            com.faceless.world.Wards.turnAway(player.serverLevel(), player.blockPosition(), false); // a shrine: nothing gets in
            return false;
        }
        if (!forced && player.getRandom().nextFloat() < 0.75f
                && com.faceless.world.Wards.turnAway(player.serverLevel(), player.blockPosition(), false)) return false;
        boolean done = run(player, kind, stage, forced);
        if (done) com.faceless.ai.Events.note(player, "scare:" + kind.name().toLowerCase(java.util.Locale.ROOT), "you " + did(kind));
        return done;
    }

    /** What he did, in his own (the AI's) words: "you walked right behind them". */
    private static String did(ScareKind kind) {
        return switch (kind) {
            case FOOTSTEPS -> "walked right behind them";
            case CAVE -> "made the caves breathe around them";
            case MUSIC_CUT -> "stopped their music";
            case KNOCK -> "knocked, close to them";
            case DRONE -> "hummed under everything they could hear";
            case WHISPER -> "whispered all around them";
            case BREATH -> "breathed on the back of their neck";
            case FAKE_CHAT -> "put words in a friend's mouth in their chat";
            case DOOR -> "opened a door near them";
            case STICKS -> "built them a figure of sticks";
            case TORCHES -> "put out their torches";
            case CHEST -> "rearranged one of their chests";
            case GIFT -> "left them something by their bed";
            case MARK -> "left your mark near them";
            case MIMIC -> "mimicked one of their friends";
            case STARE -> "made the animals around them stare";
            case FRIEND -> "beckoned to them, wearing a friend's face";
            case WAVE -> "waved to them from the edge of the trees";
            case BECKON -> "beckoned them into the woods";
            case CHILD -> "let them see you holding a child by the hand";
            case INVERT -> "turned their own legs against them: forward was back, left was right";
        };
    }

    private static boolean run(ServerPlayer player, ScareKind kind, int stage, boolean forced) {
        if (kind.clientSide) {
            com.faceless.network.Net.send(player, new ScarePayload(kind.ordinal()));
            return true;
        }
        return switch (kind) {
            case FAKE_CHAT -> fakeChat(player, stage);
            case DOOR -> openDoor(player, forced);
            case STICKS -> buildEffigy(player, forced);
            case TORCHES -> snuffTorches(player, stage, forced);
            case CHEST -> shuffleChest(player, forced);
            case GIFT -> (forced || Favorite.is(player.getData(com.faceless.registry.ModAttachments.HAUNT))) && Favorite.leaveGift(player);
            case MARK -> leaveMark(player, forced);
            case MIMIC -> mimic(player, forced);
            case STARE -> Watchers.start(player, forced);
            case FRIEND -> FakeFriend.appear(player, forced);
            case WAVE -> Gestures.makeRoom(player, forced) && Gestures.show(player, stage, FacelessEntity.Gesture.WAVE, forced);
            case BECKON -> Gestures.makeRoom(player, forced) && Gestures.show(player, stage, FacelessEntity.Gesture.BECKON, forced);
            case CHILD -> Gestures.makeRoom(player, forced) && Gestures.show(player, stage, FacelessEntity.Gesture.CHILD, forced);
            default -> false;
        };
    }

    // ---------------------------------------------------------------- a friend who isn't there

    private static final String[] MIMIC_LINES = {"come to the woods real quick", "where are you", "did you hear that",
            "i'm at your base", "come outside", "wait for me", "i found something in the trees", "turn around",
            "are you home?", "why did you leave", "follow me", "i'm right behind you", "open the door", "who's that with you",
            "don't go in the woods tonight", "come look at this", "hey", "where'd you go?"};

    /** The last few things each player said in chat (what he gives back in their voice). */
    private static final java.util.Map<UUID, java.util.ArrayDeque<String>> SAID = new java.util.concurrent.ConcurrentHashMap<>();

    public static void onChat(net.neoforged.neoforge.event.ServerChatEvent event) {
        String text = event.getRawText().trim();
        if (text.isEmpty() || text.startsWith("/") || text.length() > 80) return;
        var q = SAID.computeIfAbsent(event.getPlayer().getUUID(), k -> new java.util.ArrayDeque<>());
        q.addLast(text);
        while (q.size() > 12) q.removeFirst();
    }

    /** Something {@code who} really said lately, or null. */
    @javax.annotation.Nullable
    private static String saidBy(UUID who, RandomSource r) {
        var q = SAID.get(who);
        if (q == null || q.isEmpty()) return null;
        List<String> l = new ArrayList<>(q);
        return l.get(r.nextInt(l.size()));
    }

    private static final String[] CALLS = {"{you}?", "{you}, over here", "{you} come here quick", "{you}... help", "{you}, it's me",
            "{you} where are you", "hey {you}", "{you}, i'm out here", "{you} come look"};

    /** A voice from the trees: their name (or yours), their words (or your name), from out of sight, with something moving there. */
    static boolean voiceFromTrees(ServerPlayer player, String who, @javax.annotation.Nullable String words) {
        RandomSource r = player.getRandom();
        String you = player.getGameProfile().getName();
        String line = words != null ? words : CALLS[r.nextInt(CALLS.length)].replace("{you}", you);
        Vec3 back = player.getViewVector(1f).multiply(-1, 0, -1).normalize();
        double ang = (r.nextDouble() - 0.5) * 2.2;
        Vec3 dir = new Vec3(back.x * Math.cos(ang) - back.z * Math.sin(ang), 0, back.x * Math.sin(ang) + back.z * Math.cos(ang));
        Vec3 at = player.position().add(dir.scale(18 + r.nextInt(10)));
        player.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
                net.minecraft.core.Holder.direct(net.minecraft.sounds.SoundEvents.AZALEA_LEAVES_BREAK), net.minecraft.sounds.SoundSource.AMBIENT,
                at.x, player.getY() + 1, at.z, 0.6f, 0.7f, r.nextLong()));
        player.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
                com.faceless.registry.ModSounds.WHISPER, net.minecraft.sounds.SoundSource.AMBIENT,
                at.x, player.getY() + 1.4, at.z, 0.35f, 1.15f, r.nextLong()));
        String where = Math.abs(ang) > 0.9 ? "off to the side, in the trees" : "behind you, in the trees";
        player.displayClientMessage(Component.literal(who + " (" + where + "): \"" + line + "\"")
                .withStyle(net.minecraft.ChatFormatting.GRAY, net.minecraft.ChatFormatting.ITALIC), true);
        return true;
    }

    /**
     * Only on servers, and only with a friend who is far away (or somewhere else entirely): a line in
     * chat in their name that only you see, or their footsteps walking up behind you.
     */
    static boolean mimic(ServerPlayer player, boolean forced) {
        List<ServerPlayer> far = new ArrayList<>();
        for (ServerPlayer other : player.getServer().getPlayerList().getPlayers()) {
            if (other == player || other.isSpectator()) continue;
            if (other.level() != player.level() || other.distanceTo(player) > 96) far.add(other);
        }
        RandomSource r = player.getRandom();
        Component friendName;
        if (!far.isEmpty()) {
            ServerPlayer friend = far.get(r.nextInt(far.size()));
            friendName = friend.getDisplayName();
            // half the time: their own words (or your name), called from the trees in their voice
            if (r.nextBoolean()) return voiceFromTrees(player, friend.getGameProfile().getName(), r.nextBoolean() ? saidBy(friend.getUUID(), r) : null);
            String real = saidBy(friend.getUUID(), r);
            if (real != null && r.nextBoolean()) {
                player.sendSystemMessage(Component.translatable("chat.type.text", friendName, Component.literal(real)));
                return true;
            }
        } else if (player.getServer().getPlayerList().getPlayerCount() == 1 && r.nextInt(3) > 0) {
            // alone: your own voice, from out in the trees, saying something you said
            String mine = saidBy(player.getUUID(), r);
            return voiceFromTrees(player, player.getGameProfile().getName(), mine != null ? mine : "hello?");
        } else if (forced) {
            // Asked for by command: whoever there is (someone nearby, someone offline, or in the end, you).
            String name = FakeFriend.anyone(player);
            friendName = Component.literal(name);
        } else {
            return false;
        }
        if (r.nextBoolean()) {
            player.sendSystemMessage(Component.translatable("chat.type.text", friendName,
                    Component.literal(MIMIC_LINES[r.nextInt(MIMIC_LINES.length)])));
            return true;
        }
        // Footsteps: from the edge of hearing, up to just behind you, then nothing.
        Vec3 back = player.getViewVector(1f).multiply(-1, 0, -1).normalize();
        Vec3 side = new Vec3(-back.z, 0, back.x).scale(r.nextBoolean() ? 1 : -1);
        int steps = 7 + r.nextInt(4);
        for (int i = 0; i < steps; i++) {
            double dist = 12 - i * (9.0 / steps);
            int step = i;
            Correspondence.later(player, 8 + i * 9, p -> {
                Vec3 at = p.position().add(back.scale(dist)).add(side.scale(1.5 + step % 2 * 0.4));
                BlockPos below = BlockPos.containing(at.x, p.getY() - 0.5, at.z);
                var sound = p.level().getBlockState(below).getSoundType().getStepSound();
                p.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
                        net.minecraft.core.Holder.direct(sound), net.minecraft.sounds.SoundSource.PLAYERS,
                        at.x, p.getY(), at.z, 0.35f, 1f, p.getRandom().nextLong()));
            });
        }
        return true;
    }

    // ---------------------------------------------------------------- marks

    /** His mark on a tree near your home (or near you, if home is far): only into empty air, never where you're looking. */
    static boolean leaveMark(ServerPlayer player) {
        return leaveMark(player, false);
    }

    static boolean leaveMark(ServerPlayer player, boolean forced) {
        ServerLevel level = player.serverLevel();
        BlockPos home = PageManager.home(player);
        BlockPos place = Habits.favouriteNear(player.getData(com.faceless.registry.ModAttachments.HAUNT), player.blockPosition(), 64);
        BlockPos center = place != null && player.getRandom().nextBoolean() ? place
                : home.distSqr(player.blockPosition()) < 64 * 64 && level.isLoaded(home) ? home : player.blockPosition();
        RandomSource r = player.getRandom();
        for (int attempt = 0; attempt < 60; attempt++) {
            BlockPos p = center.offset(r.nextInt(41) - 20, r.nextInt(9) - 3, r.nextInt(41) - 20);
            if (!level.isLoaded(p) || !level.getBlockState(p).is(net.minecraft.tags.BlockTags.LOGS)) continue;
            Direction face = Direction.Plane.HORIZONTAL.getRandomDirection(r);
            BlockPos at = p.relative(face);
            if (!level.getBlockState(at).isAir() || !com.faceless.block.WallDecalBlock.canHang(level, at, face)) continue;
            if (isInView(player, Vec3.atCenterOf(at)) || at.distSqr(player.blockPosition()) < 6 * 6) continue;
            level.setBlock(at, com.faceless.block.MarkBlock.of(com.faceless.registry.ModBlocks.HIS_MARK.get(), face,
                    com.faceless.block.MarkDesign.random(r)), 3);
            return true;
        }
        if (!forced) return false;
        // Asked for: on the nearest tree, or failing that any wall near you, even where you can see it.
        for (int pass = 0; pass < 2; pass++) {
            BlockPos me = player.blockPosition();
            for (BlockPos p : BlockPos.withinManhattan(me, 16, 6, 16)) {
                BlockState s = level.getBlockState(p);
                if (pass == 0 ? !s.is(net.minecraft.tags.BlockTags.LOGS) : !s.isSolidRender(level, p)) continue;
                for (Direction face : Direction.Plane.HORIZONTAL) {
                    BlockPos at = p.relative(face);
                    if (at.distSqr(me) < 3 * 3 || !level.getBlockState(at).isAir() || !com.faceless.block.WallDecalBlock.canHang(level, at, face)) continue;
                    level.setBlock(at, com.faceless.block.MarkBlock.of(com.faceless.registry.ModBlocks.HIS_MARK.get(), face,
                            com.faceless.block.MarkDesign.random(r)), 3);
                    return true;
                }
            }
        }
        return false;
    }

    // ---------------------------------------------------------------- sweet nothings

    // ---------------------------------------------------------------- fake chat

    private static final String[] WHISPERS = {
            "behind you", "i see you", "don't turn around", "you can't leave", "it's dark out here",
            "why did you look", "closer", "he's in the trees", "you left the door open"};
    private static final String[] OWN_WORDS = {"help", "he's here", "i can't see his face", "don't look at it", "..."};

    private static boolean fakeChat(ServerPlayer player, int stage) {
        RandomSource r = player.getRandom();
        String name = player.getGameProfile().getName();
        List<ServerPlayer> others = new ArrayList<>(player.getServer().getPlayerList().getPlayers());
        others.remove(player);
        String someone = others.isEmpty() ? name : others.get(r.nextInt(others.size())).getGameProfile().getName();

        int roll = r.nextInt(stage >= 3 ? 5 : stage >= 2 ? 4 : 2);
        Component message = switch (roll) {
            case 0 -> Component.translatable("multiplayer.player.left", Component.literal(someone))
                    .withStyle(ChatFormatting.YELLOW);
            case 1 -> Him.line(WHISPERS[r.nextInt(WHISPERS.length)]);
            case 2 -> Component.literal("<" + name + "> " + OWN_WORDS[r.nextInt(OWN_WORDS.length)]);
            case 3 -> Component.translatable("multiplayer.player.joined", glitchName(r))
                    .withStyle(ChatFormatting.YELLOW);
            default -> Component.literal("<" + someone + "> " + "he has no face");
        };
        player.sendSystemMessage(message);
        return true;
    }

    /**
     * A constantly scrambling name. Vanilla scrambled text swaps in random characters from the
     * whole font (~50,000 glyphs) and has to draw and upload each new one, which lags hard.
     * Using our own font (assets/faceless/font/glitch.json) that holds only the ASCII sheet
     * keeps the pool to a few hundred glyphs that are cached almost immediately.
     */
    private static Component glitchName(RandomSource r) {
        return Component.literal("X".repeat(7 + r.nextInt(4)))
                .withStyle(style -> style.withObfuscated(true).withFont(Faceless.id("glitch")));
    }

    // ---------------------------------------------------------------- world tampering

    private static boolean openDoor(ServerPlayer player, boolean forced) {
        ServerLevel level = player.serverLevel();
        List<BlockPos> doors = scan(player, forced ? 32 : 14, forced ? 8 : 4, forced, state -> state.getBlock() instanceof DoorBlock door
                && door.type().canOpenByHand()
                && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER
                && !state.getValue(DoorBlock.OPEN));
        if (doors.isEmpty()) {
            if (!forced) return false;
            // No door anywhere near: you hear one open behind you anyway, and a moment later, close.
            Vec3 behind = player.position().subtract(player.getViewVector(1f).multiply(1, 0, 1).normalize().scale(7));
            soundAt(player, behind, net.minecraft.sounds.SoundEvents.WOODEN_DOOR_OPEN, 0.9f);
            Correspondence.later(player, 50, p -> soundAt(p, behind, net.minecraft.sounds.SoundEvents.WOODEN_DOOR_CLOSE, 0.9f));
            return true;
        }
        BlockPos pos = doors.get(player.getRandom().nextInt(doors.size()));
        BlockState state = level.getBlockState(pos);
        ((DoorBlock) state.getBlock()).setOpen(null, level, state, pos, true);
        return true;
    }

    private static boolean snuffTorches(ServerPlayer player, int stage, boolean forced) {
        ServerLevel level = player.serverLevel();
        // the flame in their hand, first (half the time, when it's his own idea); a flashlight he can do nothing about
        if ((forced || player.getRandom().nextBoolean()) && CarriedLight.snuff(player)) return true;
        List<BlockPos> torches = scan(player, forced ? 32 : 16, forced ? 10 : 6, forced, state -> state.is(Blocks.TORCH) || state.is(Blocks.WALL_TORCH)
                || state.is(Blocks.SOUL_TORCH) || state.is(Blocks.SOUL_WALL_TORCH));
        if (torches.isEmpty()) {
            if (!forced) return false;
            // Nothing to put out: the light goes out of your eyes instead, for a few seconds.
            soundAt(player, player.getEyePosition(), net.minecraft.sounds.SoundEvents.FIRE_EXTINGUISH, 0.6f);
            player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.DARKNESS, 120, 0, false, false));
            return true;
        }
        Collections.shuffle(torches, new Random(player.getRandom().nextLong()));
        int count = stage >= 3 ? 3 + player.getRandom().nextInt(4) : 1 + player.getRandom().nextInt(2);
        for (int i = 0; i < Math.min(count, torches.size()); i++) {
            level.removeBlock(torches.get(i), false); // no drop: it just went out
        }
        return true;
    }

    private static boolean shuffleChest(ServerPlayer player, boolean forced) {
        ServerLevel level = player.serverLevel();
        List<BlockPos> chests = scan(player, forced ? 32 : 16, forced ? 10 : 6, forced, state -> state.is(Blocks.CHEST) || state.is(Blocks.BARREL)
                || state.is(Blocks.TRAPPED_CHEST));
        Collections.shuffle(chests, new Random(player.getRandom().nextLong()));
        for (BlockPos pos : chests) {
            BlockEntity be = level.getBlockEntity(pos);
            if (!(be instanceof Container container)) continue;
            List<ItemStack> items = new ArrayList<>();
            int filled = 0;
            for (int i = 0; i < container.getContainerSize(); i++) {
                ItemStack stack = container.getItem(i);
                if (!stack.isEmpty()) filled++;
                items.add(stack.copy());
            }
            if (filled < (forced ? 1 : 2)) continue;
            Collections.shuffle(items, new Random(player.getRandom().nextLong()));
            for (int i = 0; i < items.size(); i++) container.setItem(i, items.get(i));
            container.setChanged();
            return true;
        }
        if (!forced) return false;
        // No chest with anything in it: your own things aren't where you left them.
        Proxy.shuffleInventory(player);
        return true;
    }

    /** A crude stick-figure totem of dark oak fences, left somewhere you will find it. */
    private static boolean buildEffigy(ServerPlayer player, boolean forced) {
        ServerLevel level = player.serverLevel();
        RandomSource r = player.getRandom();
        for (int attempt = 0; attempt < (forced ? 120 : 30); attempt++) {
            double angle = r.nextDouble() * Math.PI * 2;
            double dist = forced ? 5 + r.nextDouble() * 15 : 9 + r.nextDouble() * 9;
            int x = (int) Math.floor(player.getX() + Math.cos(angle) * dist);
            int z = (int) Math.floor(player.getZ() + Math.sin(angle) * dist);
            BlockPos base = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
            if (Math.abs(base.getY() - player.getBlockY()) > (forced ? 12 : 6)) continue;
            if (!level.getBlockState(base.below()).isFaceSturdy(level, base.below(), Direction.UP)) continue;
            if (!forced && isInView(player, Vec3.atCenterOf(base.above()))) continue;

            List<BlockPos> parts = new ArrayList<>();
            for (int y = 0; y < 3; y++) parts.add(base.above(y));
            BlockPos arms = base.above(1);
            for (Direction d : Direction.Plane.HORIZONTAL) parts.add(arms.relative(d));
            parts.add(base.above(3)); // the skull
            // Pure air only: never replace anything a player placed or planted.
            boolean clear = parts.stream().allMatch(p -> level.getBlockState(p).isAir());
            parts.remove(parts.size() - 1);
            if (!clear) continue;

            BlockState fence = Blocks.DARK_OAK_FENCE.defaultBlockState();
            for (BlockPos p : parts) level.setBlock(p, fence, Block.UPDATE_ALL);
            for (BlockPos p : parts) {
                level.setBlock(p, Block.updateFromNeighbourShapes(level.getBlockState(p), level, p), Block.UPDATE_ALL);
            }
            level.setBlock(base.above(3), Blocks.SKELETON_SKULL.defaultBlockState(), Block.UPDATE_ALL);
            return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- helpers

    /** Blocks near the player that match, are a few blocks away, and (unless {@code seen} is fine) not being looked at. */
    private static List<BlockPos> scan(ServerPlayer player, int radius, int height, boolean seen, Predicate<BlockState> match) {
        ServerLevel level = player.serverLevel();
        BlockPos center = player.blockPosition();
        List<BlockPos> found = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-radius, -height, -radius), center.offset(radius, height, radius))) {
            if (!match.test(level.getBlockState(p))) continue;
            if (p.distSqr(center) < 9) continue;
            if (!seen && isInView(player, Vec3.atCenterOf(p))) continue;
            found.add(p.immutable());
        }
        return found;
    }

    /** A sound only this player hears, at a point in the world. */
    private static void soundAt(ServerPlayer player, Vec3 at, net.minecraft.sounds.SoundEvent sound, float volume) {
        player.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
                net.minecraft.core.Holder.direct(sound), net.minecraft.sounds.SoundSource.BLOCKS, at.x, at.y, at.z, volume,
                0.9f + player.getRandom().nextFloat() * 0.15f, player.getRandom().nextLong()));
    }

    public static boolean isInView(ServerPlayer player, Vec3 point) {
        return isInView(player, point, 0.45);
    }

    /** As above, anywhere within the cone where the cosine of the angle off where they look is at least {@code minDot}. */
    public static boolean isInView(ServerPlayer player, Vec3 point, double minDot) {
        Vec3 eye = player.getEyePosition();
        Vec3 to = point.subtract(eye);
        // Far beyond what anyone can make out (and never trace a line across thousands of blocks of world).
        if (to.lengthSqr() > 128 * 128) return false;
        if (to.normalize().dot(player.getViewVector(1f).normalize()) < minDot) return false;
        HitResult hit = player.level().clip(new ClipContext(eye, point, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.MISS || hit.getLocation().distanceToSqr(point) < 1.0;
    }
}
