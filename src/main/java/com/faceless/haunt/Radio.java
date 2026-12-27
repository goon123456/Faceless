package com.faceless.haunt;

import com.faceless.config.FacelessConfig;
import com.faceless.entity.FacelessEntity;
import com.faceless.item.WalkieTalkieItem;
import com.faceless.registry.ModAttachments;
import com.faceless.registry.ModSounds;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.ServerChatEvent;

/**
 * The walkie-talkies (item/WalkieTalkieItem).
 *
 * <p>Talk in chat holding one and it goes out on its channel: everyone carrying one on that channel hears it, with a
 * crackle, wherever they are in the same world: broken up more the further off they are (a long way off, hardly a
 * word gets through). Nobody in another world hears it at all.
 *
 * <p>And when he's haunting you, the radio picks up other things. It hisses when he's close. Now and then, between
 * the static, a voice on your channel that isn't anyone's: one of his people, who knows where you are; someone you
 * know asking where you've gone (they never said it); or him, very quietly.
 */
public final class Radio {
    private Radio() {}

    /** Past this, words start to break up; by {@link #LOST} hardly any get through. */
    private static final double CLEAR = 300, LOST = 1500;

    private static final class State {
        long nextVoice, nextHiss;
    }

    private static final Map<UUID, State> STATES = new ConcurrentHashMap<>();

    /** The walkie-talkie in their hand (main hand first), or null. */
    @Nullable
    public static ItemStack held(ServerPlayer p) {
        for (InteractionHand h : InteractionHand.values()) {
            ItemStack s = p.getItemInHand(h);
            if (s.getItem() instanceof WalkieTalkieItem) return s;
        }
        return null;
    }

    /** Is one of theirs (anywhere on them) on this channel? */
    public static boolean listening(ServerPlayer p, int channel) {
        return channels(p).contains(channel);
    }

    /** Every channel they've a walkie-talkie on. */
    public static List<Integer> channels(ServerPlayer p) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.getItem() instanceof WalkieTalkieItem && !out.contains(WalkieTalkieItem.channel(s))) out.add(WalkieTalkieItem.channel(s));
        }
        return out;
    }

    public static void onChat(ServerChatEvent event) {
        ServerPlayer from = event.getPlayer();
        ItemStack radio = held(from);
        if (radio == null) return;
        int channel = WalkieTalkieItem.channel(radio);
        String text = event.getRawText();
        sound(from, ModSounds.RADIO_KEY.get(), 0.4f, 1f);
        PlayerGestures.show(from, PlayerGestures.RADIO_TALK, PlayerGestures.talkTicks(text));
        for (ServerPlayer to : from.getServer().getPlayerList().getPlayers()) {
            if (to == from || to.level() != from.level() || !listening(to, channel)) continue;
            double d = to.distanceTo(from);
            String heard = garble(text, (d - CLEAR) / (LOST - CLEAR), to.getRandom());
            to.sendSystemMessage(prefix(channel).append(Component.literal(from.getGameProfile().getName() + ": ").withStyle(ChatFormatting.GREEN))
                    .append(Component.literal(heard).withStyle(ChatFormatting.GRAY)));
            crackle(to, 0.35f);
            if (held(to) != null) PlayerGestures.show(to, PlayerGestures.RADIO_HEAR, PlayerGestures.talkTicks(text) + 10); // (they lift it to hear)
        }
        // and every radio set within earshot of it picks it up, on any channel
        for (ServerPlayer to : from.getServer().getPlayerList().getPlayers()) {
            if (to == from || to.level() != from.level() || listening(to, channel) || radioNear(to, 8) == null) continue;
            double d = to.distanceTo(from);
            to.sendSystemMessage(Component.literal("[radio set, " + channel + "] ").withStyle(ChatFormatting.DARK_GREEN)
                    .append(Component.literal(from.getGameProfile().getName() + ": ").withStyle(ChatFormatting.GREEN))
                    .append(Component.literal(garble(text, (d - CLEAR) / (LOST - CLEAR), to.getRandom())).withStyle(ChatFormatting.GRAY)));
            crackle(to, 0.3f);
        }
    }

    /** "[radio 3] " */
    public static MutableComponent prefix(int channel) {
        return Component.literal("[radio " + channel + "] ").withStyle(ChatFormatting.DARK_GREEN);
    }

    /** {@code text} as it comes through: {@code loss} 0 (all of it) .. 1 (next to nothing). */
    public static String garble(String text, double loss, RandomSource r) {
        loss = Math.max(0, Math.min(0.9, loss));
        if (loss <= 0) return text;
        StringBuilder b = new StringBuilder();
        for (char ch : text.toCharArray()) b.append(ch != ' ' && r.nextDouble() < loss ? (r.nextBoolean() ? '-' : '.') : ch);
        return b.toString();
    }

    private static void crackle(ServerPlayer p, float volume) {
        sound(p, ModSounds.TV_STATIC.get(), volume * 0.5f, 1.4f + p.getRandom().nextFloat() * 0.3f);
        sound(p, ModSounds.RADIO_KEY.get(), volume, 0.94f + p.getRandom().nextFloat() * 0.1f);
    }

    private static void sound(ServerPlayer p, SoundEvent s, float volume, float pitch) {
        p.connection.send(new ClientboundSoundPacket(net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(s), SoundSource.PLAYERS, p.getX(), p.getEyeY(), p.getZ(), volume, pitch, p.getRandom().nextLong()));
    }

    // ================================================================ what else is on the channel

    /** Once a second, for each haunted player in the overworld. */
    public static void tick(ServerPlayer player, HauntData data, long now, int stage) {
        if (stage < 1 || player.isSpectator()) return;
        shack(player, now);
        List<Integer> chans = channels(player);
        if (chans.isEmpty()) return;
        State s = STATES.computeIfAbsent(player.getUUID(), k -> new State());
        RandomSource r = player.getRandom();
        // he's close: it hisses
        boolean near = !player.serverLevel().getEntitiesOfClass(FacelessEntity.class, player.getBoundingBox().inflate(32), f -> f.isVictim(player)).isEmpty();
        if (near && now >= s.nextHiss) {
            s.nextHiss = now + 20 * (3 + r.nextInt(4));
            sound(player, ModSounds.TV_STATIC.get(), 0.45f, 0.7f + r.nextFloat() * 0.2f);
        }
        if (s.nextVoice == 0) s.nextVoice = now + gap(r);
        if (now < s.nextVoice) return;
        s.nextVoice = now + gap(r);
        if (Dread.resting(data, now) || com.faceless.world.Wards.covers(player.serverLevel(), player.blockPosition())) return;
        int ch = chans.get(r.nextInt(chans.size()));
        String name = player.getGameProfile().getName();
        Component said;
        if (stage < 2 || r.nextInt(3) == 0) {
            // just something, under the static
            said = prefix(ch).append(Component.literal(garble(pick(r, "is anyone on this channel", "hello? hello", "...can you hear...", "don't go in the woods",
                    "we're at the old tower. come quick"), 0.6, r)).withStyle(ChatFormatting.GRAY));
        } else {
            int who = r.nextInt(3);
            List<ServerPlayer> others = new ArrayList<>(player.getServer().getPlayerList().getPlayers());
            others.remove(player);
            if (who == 0 && !others.isEmpty()) {
                // someone you know (they never said it)
                String friend = others.get(r.nextInt(others.size())).getGameProfile().getName();
                said = prefix(ch).append(Component.literal(friend + ": ").withStyle(ChatFormatting.GREEN))
                        .append(Component.literal(pick(r, "where are you? i can't find you", "i'm by the trees. come here", "don't trust " + name,
                                "i'm at the tower. he's under it", "are you behind me? someone's behind me")).withStyle(ChatFormatting.GRAY));
            } else if (who == 1) {
                // one of his
                said = prefix(ch).append(Component.literal("???: ").withStyle(ChatFormatting.DARK_RED))
                        .append(Component.literal(pick(r, "we see you, " + name + ".", "you're on the wrong channel.", "keep walking. he likes it when you walk.",
                                "you dropped something. it's ours now.", "he's closer than the static says.")).withStyle(ChatFormatting.GRAY));
            } else {
                // him, very quietly
                said = prefix(ch).append(Component.literal(pick(r, "i can hear you breathing.", "turn it off. it won't help.", "every channel is mine.",
                        "you're not alone on this one.", name.toLowerCase(java.util.Locale.ROOT) + ".")).withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
            }
        }
        player.sendSystemMessage(said);
        crackle(player, 0.6f);
        com.faceless.ai.Events.note(player, "radio", "a voice came over their walkie-talkie that wasn't anyone's");
    }

    // ================================================================ the radio sets in the shacks

    /** A radio set within {@code r} blocks of them, or null. */
    @Nullable
    public static net.minecraft.core.BlockPos radioNear(ServerPlayer p, int r) {
        net.minecraft.core.BlockPos feet = p.blockPosition();
        for (net.minecraft.core.BlockPos q : net.minecraft.core.BlockPos.betweenClosed(feet.offset(-r, -3, -r), feet.offset(r, 3, r))) {
            if (p.level().getBlockState(q).is(com.faceless.registry.ModBlocks.RADIO.get())) return q.immutable();
        }
        return null;
    }

    private static final Map<UUID, Long> NEXT_TUNE = new ConcurrentHashMap<>(), NEXT_NUMBERS = new ConcurrentHashMap<>();

    /** They turned the dial: static, a scrap of something, and (not too often) the numbers. */
    public static void tune(ServerPlayer p, net.minecraft.core.BlockPos radio) {
        long now = p.getServer().overworld().getGameTime();
        sound(p, ModSounds.TV_STATIC.get(), 0.6f, 0.9f + p.getRandom().nextFloat() * 0.4f);
        sound(p, SoundEvents.LEVER_CLICK, 0.4f, 1.5f);
        if (now < NEXT_TUNE.getOrDefault(p.getUUID(), 0L)) {
            p.displayClientMessage(Component.literal("static").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC), true);
            return;
        }
        NEXT_TUNE.put(p.getUUID(), now + 20 * 90);
        numbers(p, radio);
        NamedProxies.radio(p);
    }

    /** A flat voice, between the static, reading out where something is: one of his trees, your own bed, the old tower. */
    public static void numbers(ServerPlayer p, net.minecraft.core.BlockPos radio) {
        net.minecraft.server.level.ServerLevel level = p.serverLevel();
        RandomSource r = p.getRandom();
        net.minecraft.core.BlockPos where = null;
        int pick = r.nextInt(10);
        if (pick < 5) where = com.faceless.world.SpindlyTrees.nearest(level, radio, 800);
        if (where == null && pick < 8 && p.getRespawnPosition() != null && p.getRespawnDimension() == level.dimension()) where = p.getRespawnPosition();
        if (where == null) {
            // somewhere out in the trees
            double a = r.nextDouble() * Math.PI * 2, far = 150 + r.nextInt(350);
            int x = radio.getX() + (int) (Math.cos(a) * far), z = radio.getZ() + (int) (Math.sin(a) * far);
            where = new net.minecraft.core.BlockPos(x, 64, z);
        }
        String spoken = say(where.getX()) + " ... " + say(where.getY()) + " ... " + say(where.getZ());
        p.sendSystemMessage(Component.literal("[radio set] ").withStyle(ChatFormatting.DARK_GREEN)
                .append(Component.literal("a flat voice, between the static: ").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC))
                .append(Component.literal(spoken).withStyle(ChatFormatting.GRAY)));
        p.sendSystemMessage(Component.literal("[radio set] ").withStyle(ChatFormatting.DARK_GREEN)
                .append(Component.literal("(" + where.getX() + ", " + where.getY() + ", " + where.getZ() + ")").withStyle(ChatFormatting.DARK_GRAY)));
        crackle(p, 0.6f);
        com.faceless.ai.Events.note(p, "radio", "a voice on an old radio set read them out coordinates");
    }

    /** "-118" as a voice on a numbers station reads it: "minus one one eight". */
    static String say(int n) {
        String[] digits = {"zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine"};
        StringBuilder b = new StringBuilder(n < 0 ? "minus " : "");
        String s = Integer.toString(Math.abs(n));
        for (int i = 0; i < s.length(); i++) b.append(i > 0 ? " " : "").append(digits[s.charAt(i) - '0']);
        return b.toString();
    }

    /** Near a radio set, now and then, without anyone touching it: the numbers come on by themselves. */
    private static void shack(ServerPlayer player, long now) {
        if (now % 200 >= 20) return; // (every ten seconds or so)
        net.minecraft.core.BlockPos radio = radioNear(player, 6);
        if (radio == null) return;
        if (now < NEXT_NUMBERS.getOrDefault(player.getUUID(), 0L)) {
            sound(player, ModSounds.TV_STATIC.get(), 0.25f, 0.8f);
            return;
        }
        NEXT_NUMBERS.put(player.getUUID(), now + 20 * (120 + player.getRandom().nextInt(180)));
        numbers(player, radio);
    }

    private static long gap(RandomSource r) {
        return (long) (20 * (240 + r.nextInt(420))) * FacelessConfig.rarity() / 2;
    }

    private static String pick(RandomSource r, String... lines) {
        return lines[r.nextInt(lines.length)];
    }

    public static void forget(UUID player) {
        STATES.remove(player);
    }
}
