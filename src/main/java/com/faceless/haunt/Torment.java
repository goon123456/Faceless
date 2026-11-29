package com.faceless.haunt;

import com.faceless.Faceless;
import com.faceless.network.ScarePayload;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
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
        data.nextScare = now + interval(stage, rand);

        // Try a few kinds; world tampering can fail if there is nothing nearby to tamper with.
        // Withdrawn: no gifts or sweet nothings for now.
        Romance.Tier tier = Trust.withdrawn(data, now) ? Romance.Tier.WARY : Romance.tier(player);
        boolean lighter = Adapt.countering(player, data, Adapt.Strategy.LIGHTER, stage);
        for (int attempt = 0; attempt < 4; attempt++) {
            ScareKind kind = pick(data, stage, tier, lighter, rand);
            if (trigger(player, kind, stage)) {
                Dread.remember(data, kind);
                Dread.cue(data, kind.clientSide ? 3f : 6f);
                return;
            }
        }
    }

    /** Time until the next small torment: stretched by the rarity setting. */
    private static long interval(int stage, RandomSource rand) {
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

    /** What he does depends on how he feels about you: the fonder he is, the more gifts and sweet nothings. */
    /**
     * What he does depends on how he feels about you (the fonder, the more gifts and sweet nothings),
     * on the tension (faint sounds when calm, bolder things when it's high), and never the same thing
     * twice in a row. If you light everything up, your lights go out more often.
     */
    /** For the automated tests. */
    public static ScareKind pickForTest(HauntData data, int stage, Romance.Tier tier, boolean lighter, RandomSource rand) {
        return pick(data, stage, tier, lighter, rand);
    }

    static ScareKind pick(HauntData data, int stage, Romance.Tier tier, boolean lighter, RandomSource rand) {
        List<ScareKind> options = new ArrayList<>();
        boolean fond = tier.ordinal() >= Romance.Tier.FOND.ordinal();
        boolean curious = tier.ordinal() >= Romance.Tier.CURIOUS.ordinal();
        for (ScareKind kind : ScareKind.values()) {
            if (kind == ScareKind.GIFT || kind == ScareKind.SWEET) {
                if (curious) for (int i = 0; i < tier.ordinal() - 1; i++) options.add(kind); // weight grows with affection
                continue;
            }
            if (fond && kind == ScareKind.CHEST) continue; // he wouldn't mess with your things anymore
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
        if (kind.clientSide) {
            com.faceless.network.Net.send(player, new ScarePayload(kind.ordinal()));
            return true;
        }
        return switch (kind) {
            case FAKE_CHAT -> fakeChat(player, stage);
            case DOOR -> openDoor(player);
            case STICKS -> buildEffigy(player);
            case TORCHES -> snuffTorches(player, stage);
            case CHEST -> shuffleChest(player);
            case GIFT -> Romance.leaveGiftByBed(player);
            case SWEET -> sweetNothing(player);
            case MARK -> leaveMark(player);
            case MIMIC -> mimic(player, false);
            case STARE -> Watchers.start(player);
            case FRIEND -> FakeFriend.appear(player);
            default -> false;
        };
    }

    // ---------------------------------------------------------------- a friend who isn't there

    private static final String[] MIMIC_LINES = {"come to the woods real quick", "where are you", "did you hear that",
            "i'm at your base", "come outside", "wait for me", "i found something in the trees", "turn around",
            "are you home?", "why did you leave", "follow me", "i'm right behind you", "open the door", "who's that with you",
            "don't go in the woods tonight", "come look at this", "hey", "where'd you go?"};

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
            friendName = far.get(r.nextInt(far.size())).getDisplayName();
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
        return false;
    }

    // ---------------------------------------------------------------- sweet nothings

    private static final String[] CURIOUS_LINES = {
            "you hum when you think no one is listening.", "i like your little house.", "you missed a spot. by the door.",
            "you're very small from up here.", "goodnight."};
    private static final String[] FOND_LINES = {
            "you looked so tired today. sleep. i'll watch.", "i moved closer while you were mining. you didn't notice.",
            "i keep all of your footprints.", "you're the only one who looks back.", "i like it when you say my name. say it more.",
            "your torches are too bright. i can't see you properly."};
    private static final String[] OBSESSED_LINES = {
            "mine.", "i counted your heartbeats again.", "don't go too far. i don't like it when you go too far.",
            "everyone else is so loud. you're quiet. you're perfect.", "i will always find you. always. always.",
            "there's no one else. there was never anyone else."};

    private static boolean sweetNothing(ServerPlayer player) {
        RandomSource r = player.getRandom();
        String[] pool = switch (Romance.tier(player)) {
            case OBSESSED -> OBSESSED_LINES;
            case FOND -> FOND_LINES;
            case CURIOUS -> CURIOUS_LINES;
            default -> null;
        };
        if (pool == null) return false;
        Romance.whisper(player, pool[r.nextInt(pool.length)]);
        com.faceless.network.Net.send(player, new ScarePayload(ScareKind.WHISPER.ordinal()));
        return true;
    }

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
            case 1 -> Romance.line(WHISPERS[r.nextInt(WHISPERS.length)]);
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

    private static boolean openDoor(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        List<BlockPos> doors = scan(player, 14, 4, state -> state.getBlock() instanceof DoorBlock door
                && door.type().canOpenByHand()
                && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER
                && !state.getValue(DoorBlock.OPEN));
        if (doors.isEmpty()) return false;
        BlockPos pos = doors.get(player.getRandom().nextInt(doors.size()));
        BlockState state = level.getBlockState(pos);
        ((DoorBlock) state.getBlock()).setOpen(null, level, state, pos, true);
        return true;
    }

    private static boolean snuffTorches(ServerPlayer player, int stage) {
        ServerLevel level = player.serverLevel();
        List<BlockPos> torches = scan(player, 16, 6, state -> state.is(Blocks.TORCH) || state.is(Blocks.WALL_TORCH)
                || state.is(Blocks.SOUL_TORCH) || state.is(Blocks.SOUL_WALL_TORCH));
        if (torches.isEmpty()) return false;
        Collections.shuffle(torches, new Random(player.getRandom().nextLong()));
        int count = stage >= 3 ? 3 + player.getRandom().nextInt(4) : 1 + player.getRandom().nextInt(2);
        for (int i = 0; i < Math.min(count, torches.size()); i++) {
            level.removeBlock(torches.get(i), false); // no drop: it just went out
        }
        return true;
    }

    private static boolean shuffleChest(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        List<BlockPos> chests = scan(player, 16, 6, state -> state.is(Blocks.CHEST) || state.is(Blocks.BARREL)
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
            if (filled < 2) continue;
            Collections.shuffle(items, new Random(player.getRandom().nextLong()));
            for (int i = 0; i < items.size(); i++) container.setItem(i, items.get(i));
            container.setChanged();
            return true;
        }
        return false;
    }

    /** A crude stick-figure totem of dark oak fences, left somewhere you will find it. */
    private static boolean buildEffigy(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        RandomSource r = player.getRandom();
        for (int attempt = 0; attempt < 30; attempt++) {
            double angle = r.nextDouble() * Math.PI * 2;
            double dist = 9 + r.nextDouble() * 9;
            int x = (int) Math.floor(player.getX() + Math.cos(angle) * dist);
            int z = (int) Math.floor(player.getZ() + Math.sin(angle) * dist);
            BlockPos base = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
            if (Math.abs(base.getY() - player.getBlockY()) > 6) continue;
            if (!level.getBlockState(base.below()).isFaceSturdy(level, base.below(), Direction.UP)) continue;
            if (isInView(player, Vec3.atCenterOf(base.above()))) continue;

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

    /** Blocks near the player that match, are a few blocks away, and are not currently being looked at. */
    private static List<BlockPos> scan(ServerPlayer player, int radius, int height, Predicate<BlockState> match) {
        ServerLevel level = player.serverLevel();
        BlockPos center = player.blockPosition();
        List<BlockPos> found = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-radius, -height, -radius), center.offset(radius, height, radius))) {
            if (!match.test(level.getBlockState(p))) continue;
            if (p.distSqr(center) < 9) continue;
            if (isInView(player, Vec3.atCenterOf(p))) continue;
            found.add(p.immutable());
        }
        return found;
    }

    static boolean isInView(ServerPlayer player, Vec3 point) {
        Vec3 eye = player.getEyePosition();
        Vec3 to = point.subtract(eye);
        if (to.normalize().dot(player.getViewVector(1f).normalize()) < 0.45) return false;
        HitResult hit = player.level().clip(new ClipContext(eye, point, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.MISS || hit.getLocation().distanceToSqr(point) < 1.0;
    }
}
