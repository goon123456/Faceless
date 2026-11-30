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
        sound(from, SoundEvents.LEVER_CLICK, 0.35f, 1.8f);
        for (ServerPlayer to : from.getServer().getPlayerList().getPlayers()) {
            if (to == from || to.level() != from.level() || !listening(to, channel)) continue;
            double d = to.distanceTo(from);
            String heard = garble(text, (d - CLEAR) / (LOST - CLEAR), to.getRandom());
            to.sendSystemMessage(prefix(channel).append(Component.literal(from.getGameProfile().getName() + ": ").withStyle(ChatFormatting.GREEN))
                    .append(Component.literal(heard).withStyle(ChatFormatting.GRAY)));
            crackle(to, 0.35f);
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
        sound(p, SoundEvents.LEVER_CLICK, volume, 1.9f);
    }

    private static void sound(ServerPlayer p, SoundEvent s, float volume, float pitch) {
        p.connection.send(new ClientboundSoundPacket(net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(s), SoundSource.PLAYERS, p.getX(), p.getEyeY(), p.getZ(), volume, pitch, p.getRandom().nextLong()));
    }

    // ================================================================ what else is on the channel

    /** Once a second, for each haunted player in the overworld. */
    public static void tick(ServerPlayer player, HauntData data, long now, int stage) {
        if (stage < 1 || player.isSpectator()) return;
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
