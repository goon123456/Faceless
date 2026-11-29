package com.faceless.haunt;

import com.faceless.network.DialoguePayload;
import com.faceless.network.ScarePayload;
import com.faceless.registry.ModAttachments;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * He is a yandere. Sweet, possessive, and absolutely terrifying.
 *
 * Affection runs from -100 to 100 and is earned by how you treat him: holding his gaze, reading his
 * pages, answering kindly, leaving him gifts. It is lost by running, hurting him, and cruelty.
 */
public final class Romance {
    private Romance() {}

    public enum Tier {
        HOSTILE, WARY, CURIOUS, FOND, OBSESSED;

        public static Tier of(int affection) {
            if (affection < -40) return HOSTILE;
            if (affection < 10) return WARY;
            if (affection < 40) return CURIOUS;
            if (affection < 70) return FOND;
            return OBSESSED;
        }
    }

    /** Highest affection allowed: with romance off he never gets past wary. */
    public static int romanceCeiling() {
        return com.faceless.config.FacelessConfig.romance() ? 100 : 9;
    }

    /** Romance was turned off on a server where he already liked someone: he goes cold again. */
    public static void enforceCeiling(HauntData data) {
        if (data.affection > romanceCeiling()) data.affection = romanceCeiling();
    }

    public static Tier tier(ServerPlayer player) {
        return Tier.of(player.getData(ModAttachments.HAUNT).affection);
    }

    /** He is very hard to win: kindness counts for a third, cruelty for double. */
    public static final float GAIN_SCALE = 1f / 3f, LOSS_SCALE = 2f;

    /**
     * How a raw change becomes a real one. Fractions are carried over in {@code carry}, so small
     * kindnesses still add up, slowly. Returns {whole change, new carry}.
     */
    public static float[] scaled(int delta, float carry) {
        float exact = delta > 0 ? delta * GAIN_SCALE + carry : delta * LOSS_SCALE + carry;
        int whole = (int) exact; // toward zero
        return new float[] {whole, exact - whole};
    }

    /**
     * How far small gestures (gifts, kind words, letters, holding his gaze) can take him: the top of
     * "curious". Past that, only trust can (see Trust).
     */
    public static final int GESTURE_CAP = 39;

    /**
     * Change affection; {@code feedback} is shown faintly above the hotbar. Gains are cut hard,
     * losses doubled. Positive changes are gestures: they count toward his pace, do nothing while
     * he's withdrawn, and can't go past {@link #GESTURE_CAP}.
     */
    public static void add(ServerPlayer player, int delta, @Nullable String feedback) {
        if (delta == 0) return;
        if (delta > 0 && !com.faceless.config.FacelessConfig.romance()) return; // romance is off: nothing warms him
        HauntData data = player.getData(ModAttachments.HAUNT);
        long now = player.getServer().overworld().getGameTime();
        if (delta > 0) {
            data.lastKindness = now;
            Trust.gesture(player, data, now);
            if (Trust.withdrawn(data, now) || data.affection >= GESTURE_CAP) {
                if (feedback != null) {
                    com.faceless.config.FacelessConfig.hint(player, Component.literal("he noticed.")
                            .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
                }
                return;
            }
        }
        float[] r = scaled(delta, delta > 0 == data.affectionCarry >= 0 ? data.affectionCarry : 0f);
        data.affectionCarry = r[1];
        int whole = (int) r[0];
        if (delta > 0) whole = Math.min(whole, GESTURE_CAP - data.affection);
        change(player, data, whole, feedback, delta);
    }

    /** Trust: an exact change, not scaled and not capped like gestures (see Trust). */
    static void raw(ServerPlayer player, int delta) {
        HauntData data = player.getData(ModAttachments.HAUNT);
        change(player, data, delta, null, delta);
    }

    /** Set affection exactly (endings, commands): no scaling. */
    public static void set(ServerPlayer player, int value) {
        HauntData data = player.getData(ModAttachments.HAUNT);
        data.affectionCarry = 0f;
        change(player, data, Math.max(-100, Math.min(100, value)) - data.affection, null, value - data.affection);
    }

    private static void change(ServerPlayer player, HauntData data, int delta, @Nullable String feedback, int feelingSign) {
        Tier before = Tier.of(data.affection);
        int old = data.affection;
        data.affection = Math.max(-100, Math.min(Math.max(old, romanceCeiling()), old + delta));
        if (delta > 0) delta = data.affection - old; // capped by the romance switch
        Tier after = Tier.of(data.affection);
        if (delta == 0 && feedback != null) {
            // Too small to change anything yet; he noticed, though.
            com.faceless.config.FacelessConfig.hint(player, Component.literal(feedback)
                    .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
            return;
        }
        if (delta == 0) return;
        if (feedback != null) {
            com.faceless.config.FacelessConfig.hint(player, Component.literal(feedback)
                    .withStyle(delta > 0 ? ChatFormatting.DARK_RED : ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
        }
        if (after.ordinal() > before.ordinal()
                && Correspondence.hasShownHimself(data, player.getServer().overworld().getGameTime())) { // the slow burn
            whisper(player, switch (after) {
                case WARY -> "...";
                case CURIOUS -> "you're different.";
                case FOND -> "i think about you when you're not looking.";
                case OBSESSED -> "mine.";
                default -> "...";
            });
        }
    }

    /**
     * A slow, slightly out-of-tune music box from where he left you something. If that's far away,
     * you still hear it faintly, from that direction.
     */
    public static void musicBox(ServerPlayer player, Vec3 at) {
        if (player.level().dimension() != net.minecraft.world.level.Level.OVERWORLD) return;
        Vec3 from = at;
        double dist = player.position().distanceTo(at);
        if (dist > 14) from = player.position().add(at.subtract(player.position()).normalize().scale(12));
        player.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
                com.faceless.registry.ModSounds.MUSIC_BOX, SoundSource.HOSTILE, from.x, from.y + 1, from.z,
                dist > 14 ? 0.5f : 0.9f, 1f, player.getRandom().nextLong()));
    }

    /** A line from him in chat: grey, lowercase, from nowhere. Only you see it. */
    public static void whisper(ServerPlayer player, String text) {
        // For a minute after he speaks, he's listening for your answer in chat.
        HauntData data = player.getData(ModAttachments.HAUNT);
        long now = player.getServer().overworld().getGameTime();
        if (now - data.lastWhisper > 80) {
            // A soft, wrong-sounding hum just behind you (not for every line in a burst of them).
            Vec3 behind = player.position().subtract(player.getViewVector(1f).multiply(1, 0, 1).normalize().scale(2)).add(0, 1.5, 0);
            player.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
                    com.faceless.registry.ModSounds.HUM, SoundSource.HOSTILE, behind.x, behind.y, behind.z,
                    0.45f, 0.95f + player.getRandom().nextFloat() * 0.1f, player.getRandom().nextLong()));
        }
        data.lastWhisper = now;
        player.sendSystemMessage(line(text));
    }

    /** How his words look in chat: just a plain grey line, no name, seen by you alone. */
    public static Component line(String text) {
        return Component.literal(text).withStyle(ChatFormatting.GRAY);
    }

    // ================================================================ every second (overworld)

    public static void tick(ServerPlayer player, HauntData data, long now) {
        neglect(player, data, now);
        Tier tier = Tier.of(data.affection);
        if (tier.ordinal() >= Tier.CURIOUS.ordinal() && !data.hasShrine && now >= data.nextShrineTry) {
            data.nextShrineTry = now + 1200;
            buildShrine(player, data);
        }
        if (data.hasShrine && now >= data.nextShrineVisit) visitShrine(player, data, now);
        if (data.hasShrine) Correspondence.scanSigns(player, data, now);
        if (tier.ordinal() >= Tier.FOND.ordinal() && now >= data.nextProtect) protect(player, data, now);
    }

    /** A day without a single kindness, and his feelings fade a little (never below zero this way). */
    static void neglect(ServerPlayer player, HauntData data, long now) {
        if (data.lastKindness <= 0) data.lastKindness = now;
        if (data.affection <= 0 || now - data.lastKindness < HauntData.DAY) return;
        data.lastKindness = now; // next fade in another day
        data.affection = Math.max(0, data.affection - 3);
        com.faceless.config.FacelessConfig.hint(player, Component.literal("he thinks you've forgotten him.")
                .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
    }

    // ================================================================ the shrine

    public static boolean buildShrine(ServerPlayer player, HauntData data) {
        ServerLevel level = player.serverLevel();
        BlockPos home = PageManager.home(player);
        RandomSource r = player.getRandom();
        for (int attempt = 0; attempt < 40; attempt++) {
            double angle = r.nextDouble() * Math.PI * 2, d = 5 + r.nextDouble() * 7;
            int x = home.getX() + (int) Math.round(Math.cos(angle) * d);
            int z = home.getZ() + (int) Math.round(Math.sin(angle) * d);
            if (!level.isLoaded(new BlockPos(x, home.getY(), z))) continue;
            BlockPos stump = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
            BlockPos barrel = stump.east();
            if (Math.abs(stump.getY() - home.getY()) > 6) continue;
            if (!level.getBlockState(stump.below()).isSolid() || !level.getBlockState(barrel.below()).isSolid()) continue;
            // Only truly open ground: a 4x3x3 pocket of pure air (not even grass or flowers),
            // so he never removes anything a player built or planted.
            if (!isOpenAir(level, stump.offset(-1, 0, -1), stump.offset(2, 2, 1))) continue;
            if (Torment.isInView(player, Vec3.atCenterOf(stump))) continue;

            level.setBlock(stump, Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState(), Block.UPDATE_ALL);
            level.setBlock(stump.above(), Blocks.BLACK_CANDLE.defaultBlockState()
                    .setValue(CandleBlock.CANDLES, 3).setValue(CandleBlock.LIT, true), Block.UPDATE_ALL);
            level.setBlock(barrel, Blocks.BARREL.defaultBlockState(), Block.UPDATE_ALL);
            BlockPos rose = stump.west();
            if (level.getBlockState(rose).isAir() && level.getBlockState(rose.below()).is(net.minecraft.tags.BlockTags.DIRT)) {
                level.setBlock(rose, Blocks.WITHER_ROSE.defaultBlockState(), Block.UPDATE_ALL);
            }
            data.hasShrine = true;
            data.shrineX = stump.getX();
            data.shrineY = stump.getY();
            data.shrineZ = stump.getZ();
            data.nextShrineVisit = level.getGameTime() + 2400;
            whisper(player, "i made you a place near your bed. leave me things.");
            return true;
        }
        return false;
    }

    /** True if every block in the box is air: nothing there that anyone could miss. */
    public static boolean isOpenAir(ServerLevel level, BlockPos from, BlockPos to) {
        for (BlockPos p : BlockPos.betweenClosed(from, to)) {
            if (!level.isLoaded(p) || !level.getBlockState(p).isAir()) return false;
        }
        return true;
    }

    @Nullable
    public static Container shrineBarrel(ServerPlayer player, HauntData data) {
        BlockPos barrel = new BlockPos(data.shrineX, data.shrineY, data.shrineZ).east();
        if (!player.serverLevel().isLoaded(barrel)) return null;
        BlockEntity be = player.serverLevel().getBlockEntity(barrel);
        return be instanceof Container c ? c : null;
    }

    /** He visits when you're not watching: takes what he likes, throws back what he doesn't, leaves you something. */
    private static void visitShrine(ServerPlayer player, HauntData data, long now) {
        ServerLevel level = player.serverLevel();
        BlockPos stump = new BlockPos(data.shrineX, data.shrineY, data.shrineZ);
        if (!level.isLoaded(stump)) {
            data.nextShrineVisit = now + 600;
            return;
        }
        if (player.blockPosition().distSqr(stump) < 20 * 20 && Torment.isInView(player, Vec3.atCenterOf(stump))) {
            data.nextShrineVisit = now + 200; // not while you're watching
            return;
        }
        data.nextShrineVisit = now + (2400 + player.getRandom().nextInt(1200)) * (long) com.faceless.config.FacelessConfig.rarity();
        Container barrel = shrineBarrel(player, data);
        if (barrel == null) {
            data.hasShrine = false; // you destroyed it
            data.shrineLostAt = now;  // ...but you could still rebuild it (see Trust)
            add(player, -10, "he found what you did to his shrine.");
            return;
        }

        int total = 0;
        String best = null, worst = null;
        int bestValue = 0, worstValue = 0;
        for (int i = 0; i < barrel.getContainerSize(); i++) {
            ItemStack stack = barrel.getItem(i);
            if (stack.isEmpty() || stack.has(DataComponents.CUSTOM_NAME) && isHisGift(stack)) continue;
            if (Correspondence.isLetter(stack)) {
                // A letter for him: he takes it, reads it, and writes back. A blank book is left where it is.
                String text = Correspondence.bookText(stack);
                if (text.isEmpty()) continue;
                barrel.setItem(i, ItemStack.EMPTY);
                Correspondence.answerBook(player, stack, text);
                continue;
            }
            int value = giftValue(stack);
            if (value == 0) continue; // he ignores it
            // Each kind of gift only means something once a day; the same thing again, he leaves.
            String kind = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            if (value > 0 && now - data.giftDay.getOrDefault(kind, -HauntData.DAY) < HauntData.DAY) continue;
            if (value > 0) data.giftDay.put(kind, now);
            if (value < 0) {
                // Thrown back out at you.
                ItemEntity thrown = new ItemEntity(level, stump.getX() + 0.5, stump.getY() + 1.2, stump.getZ() + 0.5, stack.copy());
                thrown.setDeltaMovement((player.getRandom().nextDouble() - 0.5) * 0.6, 0.4, (player.getRandom().nextDouble() - 0.5) * 0.6);
                level.addFreshEntity(thrown);
            }
            barrel.setItem(i, ItemStack.EMPTY);
            total += value;
            if (value > bestValue) { bestValue = value; best = stack.getHoverName().getString(); }
            if (value < worstValue) { worstValue = value; worst = stack.getHoverName().getString(); }
        }
        total = Math.max(-15, Math.min(15, total));
        if (total != 0) {
            String feedback = total > 0
                    ? "he took the " + best.toLowerCase() + ". he liked it."
                    : "he threw the " + worst.toLowerCase() + " out of the barrel.";
            add(player, total, feedback);
        }

        // He leaves something back.
        Tier tier = Tier.of(player.getData(ModAttachments.HAUNT).affection);
        if (tier.ordinal() >= Tier.CURIOUS.ordinal() && !Trust.withdrawn(data, now)
                && player.getRandom().nextFloat() < 0.3f + 0.15f * (tier.ordinal() - 2)) {
            ItemStack gift = giftFor(player, tier);
            for (int i = 0; i < barrel.getContainerSize(); i++) {
                if (barrel.getItem(i).isEmpty()) {
                    barrel.setItem(i, gift);
                    musicBox(player, Vec3.atCenterOf(stump));
                    break;
                }
            }
        }
        barrel.setChanged();
        level.sendParticles(ParticleTypes.SMOKE, stump.getX() + 0.5, stump.getY() + 1.4, stump.getZ() + 0.5, 12, 0.3, 0.3, 0.3, 0.01);
    }

    /** How he feels about an offering. 0 = he ignores it and leaves it there. */
    public static int giftValue(ItemStack stack) {
        Item item = stack.getItem();
        if (item == Items.WITHER_ROSE) return 8;
        if (item == Items.SKELETON_SKULL || item == Items.WITHER_SKELETON_SKULL || item == Items.PLAYER_HEAD) return 6;
        if (item == Items.CAKE) return 5;
        if (item == Items.ENDER_PEARL || item == Items.ENDER_EYE) return 4;
        if (stack.is(ItemTags.FLOWERS)) return 3;
        if (stack.is(ItemTags.CANDLES)) return 3;
        if (item == Items.BONE || item == Items.PAPER || item == Items.FEATHER) return 2;
        if (item == Items.DIAMOND || item == Items.EMERALD || item == Items.GOLD_INGOT || item == Items.AMETHYST_SHARD) return 1;
        if (item == Items.ROTTEN_FLESH) return -1;
        if (item == Items.TORCH || item == Items.SOUL_TORCH || item == Items.LANTERN || item == Items.SOUL_LANTERN
                || item == Items.GLOWSTONE || item == Items.JACK_O_LANTERN) return -4;
        if (stack.is(ItemTags.AXES)) return -3;
        if (item == Items.BOW || item == Items.CROSSBOW) return -5;
        if (stack.is(ItemTags.SWORDS)) return -6;
        return 0;
    }

    private static boolean isHisGift(ItemStack stack) {
        return stack.has(DataComponents.CUSTOM_NAME) && stack.getHoverName().getString().startsWith(" ");
    }

    /** Something from him. Names start with a no-break space so he never takes his own gifts back. */
    public static ItemStack giftFor(ServerPlayer player, Tier tier) {
        RandomSource r = player.getRandom();
        String name = player.getGameProfile().getName();
        ItemStack gift;
        switch (tier) {
            case CURIOUS -> {
                Item[] pool = {Items.POPPY, Items.BONE, Items.FEATHER, Items.DEAD_BUSH};
                gift = named(new ItemStack(pool[r.nextInt(pool.length)]), "i found this.");
            }
            case FOND -> {
                int roll = r.nextInt(4);
                gift = switch (roll) {
                    case 0 -> named(new ItemStack(Items.WITHER_ROSE), "it doesn't die. like me.");
                    case 1 -> named(new ItemStack(Items.RABBIT_FOOT), "for luck. you'll need it.");
                    case 2 -> named(new ItemStack(Items.AMETHYST_SHARD), "shiny. like your eyes in the dark.");
                    default -> loveLetter(name, "i watched you sleep. you were smiling. what were you dreaming about?\n\nwas it me?");
                };
            }
            default -> {
                int roll = r.nextInt(20);
                gift = roll == 0 ? named(new ItemStack(Items.TOTEM_OF_UNDYING), "don't die. you're mine.")
                        : roll < 7 ? named(new ItemStack(Items.SKELETON_SKULL), "he was looking at you.")
                        : roll < 13 ? named(new ItemStack(Items.NAME_TAG), "yours")
                        : loveLetter(name, "i counted your footsteps today. 4,112.\n\ni'll count them tomorrow too.\n\nand the day after.\n\nand the day after.");
            }
        }
        return gift;
    }

    private static ItemStack named(ItemStack stack, String name) {
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(" " + name).withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC));
        return stack;
    }

    public static ItemStack loveLetter(String playerName, String text) {
        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        List<Filterable<Component>> pages = new ArrayList<>();
        for (String page : splitPages(text, 220)) pages.add(Filterable.passThrough(Component.literal(page)));
        book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(
                Filterable.passThrough("for " + playerName), " ", 0,
                pages, true));
        return named(book, "for " + playerName.toLowerCase());
    }

    /** Splits a letter into book pages of at most {@code max} characters, breaking between words. */
    public static List<String> splitPages(String text, int max) {
        List<String> pages = new ArrayList<>();
        String rest = text.trim();
        while (rest.length() > max) {
            int cut = rest.lastIndexOf("\n\n", max);
            if (cut < max / 2) cut = rest.lastIndexOf(' ', max);
            if (cut <= 0) cut = max;
            pages.add(rest.substring(0, cut).trim());
            rest = rest.substring(cut).trim();
        }
        if (!rest.isEmpty() || pages.isEmpty()) pages.add(rest);
        return pages;
    }

    /** A gift left on the ground beside your bed while you weren't looking. */
    public static boolean leaveGiftByBed(ServerPlayer player) {
        return leaveGiftByBed(player, false);
    }

    /** {@code forced} (a command): even if he barely knows you yet (as long as romance is on). */
    public static boolean leaveGiftByBed(ServerPlayer player, boolean forced) {
        Tier tier = tier(player);
        if (tier.ordinal() < Tier.CURIOUS.ordinal()) {
            if (!forced || !com.faceless.config.FacelessConfig.romance()) return false;
            tier = Tier.CURIOUS;
        }
        BlockPos home = PageManager.home(player);
        ServerLevel level = player.serverLevel();
        if (!level.isLoaded(home) || Torment.isInView(player, Vec3.atCenterOf(home))) {
            // You're watching your bed: it goes in his shrine instead, or just behind you.
            HauntData data = player.getData(ModAttachments.HAUNT);
            Container barrel = data.hasShrine ? shrineBarrel(player, data) : null;
            ItemStack gift = giftFor(player, tier);
            if (barrel != null) {
                for (int i = 0; i < barrel.getContainerSize(); i++) {
                    if (barrel.getItem(i).isEmpty()) {
                        barrel.setItem(i, gift);
                        barrel.setChanged();
                        musicBox(player, Vec3.atCenterOf(new BlockPos(data.shrineX, data.shrineY, data.shrineZ)));
                        whisper(player, "i left something in your barrel.");
                        return true;
                    }
                }
            }
            Vec3 behind = player.position().subtract(player.getViewVector(1f).multiply(1, 0, 1).normalize().scale(2));
            ItemEntity item = new ItemEntity(level, behind.x, player.getY() + 0.2, behind.z, gift);
            item.setDeltaMovement(Vec3.ZERO);
            item.setUnlimitedLifetime();
            level.addFreshEntity(item);
            return true;
        }
        BlockPos spot = home.above();
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos p = home.relative(d);
            if (level.getBlockState(p).canBeReplaced() && level.getBlockState(p.below()).isSolid()) {
                spot = p;
                break;
            }
        }
        ItemEntity item = new ItemEntity(level, spot.getX() + 0.5, spot.getY() + 0.1, spot.getZ() + 0.5, giftFor(player, tier));
        item.setDeltaMovement(Vec3.ZERO);
        item.setUnlimitedLifetime();
        level.addFreshEntity(item);
        musicBox(player, Vec3.atCenterOf(spot));
        return true;
    }

    // ================================================================ he protects you

    /** Anything that hunts you while he's fond of you simply stops existing. */
    private static void protect(ServerPlayer player, HauntData data, long now) {
        ServerLevel level = player.serverLevel();
        List<Monster> threats = level.getEntitiesOfClass(Monster.class, player.getBoundingBox().inflate(16),
                m -> m.getTarget() == player && !Torment.isInView(player, m.position().add(0, 1, 0)));
        if (threats.isEmpty()) return;
        Monster m = threats.get(0);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, m.getX(), m.getY() + 1, m.getZ(), 20, 0.3, 0.6, 0.3, 0.01);
        level.playSound(null, m.blockPosition(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 0.6f, 0.4f);
        m.discard();
        data.nextProtect = now + 600;
        if (player.getRandom().nextInt(3) == 0) whisper(player, "no one touches you.");
    }

    // ================================================================ talking

    private record Pending(Dialogues.Node node) {}

    private static final Map<UUID, Pending> PENDING = new HashMap<>();
    private static final Map<UUID, String> LAST_NODE = new HashMap<>();

    public static boolean canTalk(ServerPlayer player, long now) {
        HauntData data = player.getData(ModAttachments.HAUNT);
        return now >= data.nextDialogue && !PENDING.containsKey(player.getUUID());
    }

    /**
     * He's close enough to speak. His words arrive in chat, and for a little while after, whatever
     * you type goes only to him (your friends don't see it) and he answers (see Correspondence).
     */
    public static void startDialogue(ServerPlayer player) {
        HauntData data = player.getData(ModAttachments.HAUNT);
        long now = player.getServer().overworld().getGameTime();
        data.nextDialogue = now + 20 * 60 * 4; // every few minutes at most
        Dialogues.Node node = Dialogues.pick(Tier.of(data.affection), LAST_NODE.get(player.getUUID()), player.getRandom());
        LAST_NODE.put(player.getUUID(), node.id());
        whisper(player, node.line().replace("{name}", player.getGameProfile().getName()).replace("\n", " "));
        Correspondence.openConversation(player, data, now);
    }

    public static void onChoice(ServerPlayer player, int choice) {
        if (Endings.onChoice(player, choice)) return; // his question at the door
        Pending pending = PENDING.remove(player.getUUID());
        if (pending == null) return;
        Dialogues.Option[] options = pending.node().options();
        if (choice < 0 || choice >= options.length) {
            add(player, -2, "you looked away from him.");
            return;
        }
        Dialogues.Option option = options[choice];
        add(player, option.delta(), option.delta() > 0 ? "he liked that." : option.delta() < 0 ? "he didn't like that." : null);
        com.faceless.network.Net.send(player, new DialoguePayload(
                option.reply().replace("{name}", player.getGameProfile().getName()), List.of()));
    }
}
