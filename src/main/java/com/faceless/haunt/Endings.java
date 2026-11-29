package com.faceless.haunt;

import com.faceless.config.FacelessConfig;
import com.faceless.entity.FacelessEntity;
import com.faceless.network.BlackoutPayload;
import com.faceless.network.DialoguePayload;
import com.faceless.network.EndingPayload;
import com.faceless.network.FacelessPlayersPayload;
import com.faceless.network.JumpscarePayload;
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
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * How it ends. When you reach the Dead Forest door he is waiting there, and he asks you to stay.
 * How he feels about you, and what you answer, decide the ending (see {@link Ending#choose}).
 *
 * In multiplayer: two players he's obsessed with make a love triangle; two fond players who spend
 * time together can both say yes; a friend who made him love you gets the matchmaker ending;
 * and if he's obsessed with you, he gets jealous of whoever you spend too much time with.
 *
 * Real endings keep what they take, so they can be undone: by an op ({@code /faceless undoending}),
 * or by anyone leaving a Totem of Undying in the player's shrine barrel.
 */
public final class Endings {
    private Endings() {}

    // ================================================================ the confession

    private enum Ask { DOOR, TRIANGLE, FAMILY_INVITE }

    /** A question waiting for an answer. {@code other} is the rival (triangle) or who invited you (family). */
    private record Question(Ask ask, @Nullable UUID other, int tries) {}

    /** Someone said yes and is waiting to hear whether {@code partner} says yes too. */
    private record FamilyWait(UUID partner, Ending fallback, long deadline) {}

    private static final Map<UUID, Question> ASKED = new HashMap<>();
    private static final Map<UUID, FamilyWait> WAITING = new HashMap<>();

    public static boolean enabled() {
        return !FacelessConfig.SPEC.isLoaded() || FacelessConfig.ENDINGS.get();
    }

    /** Called when you step into the door. True = he's stopping you there, don't leave yet. */
    public static boolean atDoor(ServerPlayer player, HauntData data) {
        ForestState f = data.forest;
        if (f.confessing) return true;
        if (!enabled() || (data.ending != Ending.NONE && data.ending != Ending.ERASED)) return false;
        confess(player, data);
        return true;
    }

    /** He's here. Everything stops, and he asks. */
    public static void confess(ServerPlayer player, HauntData data) {
        data.forest.confessing = true;
        // The hunt is over; it's just him now.
        if (DeadForest.isForest(player.level())) {
            FacelessEntity hunter = DeadForest.hunterFor(player);
            if (hunter != null) hunter.discard();
        }
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 20 * 60, 6, false, false));
        @Nullable ServerPlayer rival = rivalFor(player);
        ask(player, rival != null ? Ask.TRIANGLE : Ask.DOOR, rival != null ? rival.getUUID() : null, 0);
    }

    private static void ask(ServerPlayer player, Ask ask, @Nullable UUID other, int tries) {
        ASKED.put(player.getUUID(), new Question(ask, other, tries));
        String name = player.getGameProfile().getName();
        String otherName = other == null ? "" : nameOf(player.getServer(), other);
        Romance.Tier tier = Romance.tier(player);
        String line;
        List<String> options;
        switch (ask) {
            case TRIANGLE -> {
                line = name + ".\n\nyou found every page. you found the door.\n\nbut " + otherName
                        + " loves me too. i can only keep one of you.\n\nwho do i keep?";
                options = List.of("keep me", "keep " + otherName);
            }
            case FAMILY_INVITE -> {
                line = otherName + " said yes to me.\n\nthey want you there too.\n\nwill you stay with us both?";
                options = List.of("yes. together.", "no");
            }
            default -> {
                switch (tier) {
                    case HOSTILE -> {
                        line = "you ran. you hid. you threw my gifts in the dirt.\n\nwhy should i let you leave?";
                        options = List.of("let me go", "i'm sorry");
                    }
                    case WARY, CURIOUS -> {
                        line = "you found the door. i didn't think you would.\n\ndo you even remember me?";
                        options = List.of("of course i do", "no");
                    }
                    default -> {
                        line = name + ".\n\nyou found every page. you found the door.\n\nbut you don't have to go through it."
                                + "\n\nstay with me?";
                        options = List.of("yes", "no");
                    }
                }
            }
        }
        if (tries > 0) line = "...don't look away from me.\n\n" + line;
        com.faceless.network.Net.send(player, new DialoguePayload(line, options));
        com.faceless.network.Net.send(player, new ScarePayload(ScareKind.DRONE.ordinal()));
    }

    /** An answer from the dialogue screen. True if it was for one of these questions. */
    public static boolean onChoice(ServerPlayer player, int choice) {
        Question q = ASKED.remove(player.getUUID());
        if (q == null) return false;
        if (choice < 0) {
            // You looked away. He asks again, twice; then he takes it as a no.
            if (q.tries() < 2) {
                Correspondence.later(player, 40, p -> ask(p, q.ask(), q.other(), q.tries() + 1));
                return true;
            }
            choice = 1;
        }
        boolean first = choice == 0;
        MinecraftServer server = player.getServer();
        switch (q.ask()) {
            case DOOR -> answeredDoor(player, first);
            case TRIANGLE -> {
                ServerPlayer rival = q.other() == null ? null : server.getPlayerList().getPlayer(q.other());
                String name = player.getGameProfile().getName();
                if (first) {
                    play(player, Ending.FACELESS, "");
                    if (rival != null) {
                        Romance.set(rival, 20);
                        Correspondence.later(rival, 100, r -> Romance.whisper(r, "he chose " + name + ". not you. never you."));
                    }
                } else {
                    play(player, Ending.HEARTBROKEN, "");
                    if (rival != null) {
                        Romance.set(rival, 100);
                        Correspondence.later(rival, 100, r -> Romance.whisper(r, name + " gave you to me. find the door."));
                    }
                }
            }
            case FAMILY_INVITE -> {
                ServerPlayer inviter = q.other() == null ? null : server.getPlayerList().getPlayer(q.other());
                FamilyWait wait = inviter == null ? null : WAITING.remove(inviter.getUUID());
                if (inviter == null || wait == null) {
                    if (first) Romance.whisper(player, "too late. they already went.");
                    return true;
                }
                if (first) {
                    play(inviter, Ending.FAMILY, player.getGameProfile().getName());
                    play(player, Ending.FAMILY, inviter.getGameProfile().getName());
                } else {
                    Romance.whisper(inviter, "they said no. it's just us, then.");
                    play(inviter, wait.fallback(), "");
                }
            }
        }
        return true;
    }

    /** Wary players (who barely knew him) are a coin flip: erased, or simply let go. */
    public static boolean waryLetsGo(RandomSource random) {
        return random.nextBoolean();
    }

    private static void answeredDoor(ServerPlayer player, boolean yes) {
        Romance.Tier tier = Romance.tier(player);
        if (tier == Romance.Tier.WARY && waryLetsGo(player.getRandom())) {
            letGo(player);
            return;
        }
        Ending ending = Ending.choose(tier, yes);
        if (ending == Ending.FACELESS || ending == Ending.HOME) {
            @Nullable ServerPlayer partner = familyPartner(player);
            if (partner != null) {
                // Ask them too. Wait up to 30 seconds.
                long now = player.getServer().overworld().getGameTime();
                WAITING.put(player.getUUID(), new FamilyWait(partner.getUUID(), ending, now + 600));
                ask(partner, Ask.FAMILY_INVITE, player.getUUID(), 0);
                com.faceless.network.Net.send(player, new DialoguePayload("wait.\n\nsomeone else is deciding too.", List.of()));
                return;
            }
        }
        play(player, ending, "");
    }

    /** He steps aside, and you leave through the door like any other escape. No ending; he'll ask again next time. */
    private static void letGo(ServerPlayer player) {
        HauntData data = player.getData(ModAttachments.HAUNT);
        ForestState f = data.forest;
        player.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
        f.confessing = false;
        if (!f.active) return;
        Romance.whisper(player, "...go, then. i'll remember you.");
        f.pendingExit = 2;
        f.pendingAt = player.getServer().overworld().getGameTime() + 30;
        com.faceless.network.Net.send(player, new BlackoutPayload(110));
    }

    /** Another online player he's just as obsessed with, still waiting for their own ending. */
    @Nullable
    static ServerPlayer rivalFor(ServerPlayer player) {
        if (Romance.tier(player) != Romance.Tier.OBSESSED) return null;
        for (ServerPlayer other : player.getServer().getPlayerList().getPlayers()) {
            if (other == player || other.isSpectator()) continue;
            HauntData od = other.getData(ModAttachments.HAUNT);
            if (od.ending == Ending.NONE && Romance.tier(other) == Romance.Tier.OBSESSED && !ASKED.containsKey(other.getUUID())) {
                return other;
            }
        }
        return null;
    }

    /** Seconds two players must have spent together before they can share the family ending. */
    public static final int FAMILY_SECONDS = 20 * 60;

    /** A fond friend you've spent real time with, who can say yes alongside you. */
    @Nullable
    static ServerPlayer familyPartner(ServerPlayer player) {
        HauntData data = player.getData(ModAttachments.HAUNT);
        ServerPlayer best = null;
        int bestTime = FAMILY_SECONDS - 1;
        for (ServerPlayer other : player.getServer().getPlayerList().getPlayers()) {
            if (other == player || other.isSpectator() || ASKED.containsKey(other.getUUID())) continue;
            HauntData od = other.getData(ModAttachments.HAUNT);
            if (od.ending != Ending.NONE || od.forest.active) continue;
            if (Romance.tier(other).ordinal() < Romance.Tier.FOND.ordinal()) continue;
            int together = data.closeness.getOrDefault(other.getUUID(), 0);
            if (together > bestTime) {
                bestTime = together;
                best = other;
            }
        }
        return best;
    }

    // ================================================================ playing an ending

    /** Plays {@code ending} for this player: the scene, the card, and what it does to them. */
    public static void play(ServerPlayer player, Ending ending, String partner) {
        HauntData data = player.getData(ModAttachments.HAUNT);
        ASKED.remove(player.getUUID());
        WAITING.remove(player.getUUID());
        // (He stays at the door, the hunt paused, until the ending is applied.)
        player.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
        if (data.hasShrine) {
            data.hasRescueSpot = true;
            data.rescueX = data.shrineX + 1; // the barrel stands east of the stump
            data.rescueY = data.shrineY;
            data.rescueZ = data.shrineZ;
        }

        if (ending == Ending.KILLED) {
            // He doesn't ask again.
            com.faceless.network.Net.send(player, new JumpscarePayload(5));
            Correspondence.later(player, 30, p -> apply(p, p.getData(ModAttachments.HAUNT), ending, partner));
        } else {
            apply(player, data, ending, partner);
        }
    }

    private static void apply(ServerPlayer player, HauntData data, Ending ending, String partner) {
        boolean inForest = data.forest.active;
        // Gone for good (for now): the world starts looking for them.
        if (ending == Ending.KILLED || ending == Ending.ERASED || ending == Ending.TAKEN) Posters.postMissing(player);
        if (ending != Ending.TAKEN && inForest) DeadForest.finish(player, data, true, true);
        data.forest.confessing = false;
        com.faceless.network.Net.send(player, new BlackoutPayload(100));
        data.ending = ending;
        data.endingPartner = partner;
        String name = player.getGameProfile().getName();

        switch (ending) {
            case FACELESS -> {
                syncFaceless(player.getServer());
                Correspondence.later(player, 200, p -> Romance.whisper(p, "now no one can take you from me. press your step key when no one is looking."));
            }
            case HOME, FAMILY -> {
                Romance.set(player, 100);
                give(player, named(new ItemStack(Items.TRIPWIRE_HOOK), "the key to our house"));
            }
            case MATCHMAKER -> give(player, named(new ItemStack(Items.WITHER_ROSE), "thank you"));
            case TAKEN -> {
                ForestState f = data.forest;
                if (inForest) {
                    DeadForest.closeDoor(player, f);
                    f.battery = DeadForest.MAX_BATTERY;
                } else {
                    DeadForest.enter(player, data);
                    DeadForest.closeDoor(player, data.forest);
                }
            }
            case HEARTBROKEN -> {
                PageManager.forget(player, data);
                leaveInShrine(player, data, Romance.loveLetter(name,
                        "i heard you.\n\ni won't follow you any more.\n\ni hope the trees are kind to you.\n\ngoodbye, " + name + "."));
            }
            case ERASED -> erase(player, data);
            case KILLED -> {
                data.killedFromMode = player.gameMode.getGameModeForPlayer().getId();
                player.setGameMode(GameType.SPECTATOR);
                player.getServer().getPlayerList().broadcastSystemMessage(Component.literal(name + " was taken by the trees.")
                        .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC), false);
            }
            default -> {}
        }
        Correspondence.later(player, 40, p -> com.faceless.network.Net.send(p, new EndingPayload(ending.ordinal(), partner)));

        if (ending == Ending.FACELESS || ending == Ending.HOME || ending == Ending.FAMILY) matchmaker(player, data, partner);
    }

    /** He forgets you ever existed: everything you own, your bed, your place in the world. All kept for an undo. */
    private static void erase(ServerPlayer player, HauntData data) {
        var registries = player.registryAccess();
        CompoundTag backup = data.erasedBackup != null ? data.erasedBackup : new CompoundTag();
        ListTag inv = backup.getList("inventory", Tag.TAG_COMPOUND);
        inv.addAll(player.getInventory().save(new ListTag()));
        ListTag ender = backup.getList("ender", Tag.TAG_COMPOUND);
        ender.addAll(player.getEnderChestInventory().createTag(registries));
        backup.put("inventory", inv);
        backup.put("ender", ender);
        data.erasedBackup = backup;
        player.getInventory().clearContent();
        player.getEnderChestInventory().clearContent();
        player.setRespawnPosition(Level.OVERWORLD, null, 0f, false, false);

        // Somewhere far away and strange.
        ServerLevel overworld = player.getServer().overworld();
        RandomSource r = player.getRandom();
        BlockPos spawn = overworld.getSharedSpawnPos();
        BlockPos target = null;
        for (int attempt = 0; attempt < 12 && target == null; attempt++) {
            double angle = r.nextDouble() * Math.PI * 2, d = 800 + r.nextDouble() * 800;
            int x = spawn.getX() + (int) (Math.cos(angle) * d), z = spawn.getZ() + (int) (Math.sin(angle) * d);
            overworld.getChunk(x >> 4, z >> 4); // make sure the land is there
            int y = overworld.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            BlockPos ground = new BlockPos(x, y - 1, z);
            if (overworld.getFluidState(ground).isEmpty() || attempt == 11) target = new BlockPos(x, y, z);
        }
        player.teleportTo(overworld, target.getX() + 0.5, target.getY(), target.getZ() + 0.5, r.nextFloat() * 360f, 0f);

        // And he starts over, as if he'd never met you.
        data.affection = 0;
        data.hasShrine = false;
        data.firstTick = -1;
        data.nextSighting = -1;
        data.nextScare = -1;
        data.pagesCollected = 0;
        data.hasPage = false;
        data.nextPage = -1;
        data.escapes = 0;
        data.stageOverride = -1;
        data.answeredSigns.clear();
        data.friendCredit.clear();
    }

    /** The friend who did the most to bring this player and him together gets their own ending. */
    private static void matchmaker(ServerPlayer player, HauntData data, String partner) {
        MinecraftServer server = player.getServer();
        ServerPlayer best = null;
        int bestCredit = 5;
        for (Map.Entry<UUID, Integer> e : data.friendCredit.entrySet()) {
            ServerPlayer friend = server.getPlayerList().getPlayer(e.getKey());
            if (friend == null || friend == player || friend.getGameProfile().getName().equals(partner)) continue;
            if (e.getValue() > bestCredit) {
                bestCredit = e.getValue();
                best = friend;
            }
        }
        if (best == null) return;
        HauntData fd = best.getData(ModAttachments.HAUNT);
        String name = player.getGameProfile().getName();
        if (fd.ending == Ending.NONE) {
            fd.ending = Ending.MATCHMAKER;
            fd.endingPartner = name;
        }
        give(best, named(new ItemStack(Items.WITHER_ROSE), "thank you"));
        Correspondence.later(best, 80, f -> com.faceless.network.Net.send(f, new EndingPayload(Ending.MATCHMAKER.ordinal(), name)));
    }

    // ================================================================ undoing

    /** Undo whatever ending this player got. True if there was one. */
    public static boolean undo(ServerPlayer player) {
        HauntData data = player.getData(ModAttachments.HAUNT);
        Ending was = data.ending;
        if (was == Ending.NONE && data.erasedBackup == null) return false;
        long now = player.getServer().overworld().getGameTime();
        switch (was) {
            case KILLED -> {
                player.setGameMode(GameType.byId(data.killedFromMode == GameType.SPECTATOR.getId()
                        ? GameType.SURVIVAL.getId() : data.killedFromMode));
                PageManager.sendHome(player);
            }
            case TAKEN -> {
                if (data.forest.active) DeadForest.finish(player, data, true, true);
            }
            default -> {}
        }
        if (data.erasedBackup != null) restoreErased(player, data);
        data.ending = Ending.NONE;
        data.endingPartner = "";
        data.hasRescueSpot = false;
        if (data.nextPage == Long.MAX_VALUE) data.nextPage = -1; // pages come back after heartbreak
        data.firstTick = now;
        data.nextSighting = -1;
        data.nextScare = -1;
        if (was == Ending.FACELESS) syncFaceless(player.getServer());
        player.sendSystemMessage(Component.literal("Your ending was undone. The story goes on.")
                .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        return true;
    }

    private static void restoreErased(ServerPlayer player, HauntData data) {
        var registries = player.registryAccess();
        List<ItemStack> items = new ArrayList<>();
        for (String list : new String[] {"inventory", "ender"}) {
            ListTag tags = data.erasedBackup.getList(list, Tag.TAG_COMPOUND);
            for (int i = 0; i < tags.size(); i++) {
                ItemStack stack = ItemStack.parseOptional(registries, tags.getCompound(i));
                if (!stack.isEmpty()) items.add(stack);
            }
        }
        // Back into your pockets, then your ender chest, and anything left over at your feet.
        var ender = player.getEnderChestInventory();
        for (ItemStack stack : items) {
            if (player.getInventory().add(stack) && stack.isEmpty()) continue;
            for (int i = 0; i < ender.getContainerSize() && !stack.isEmpty(); i++) {
                if (ender.getItem(i).isEmpty()) {
                    ender.setItem(i, stack.copy());
                    stack.setCount(0);
                }
            }
            if (!stack.isEmpty()) player.drop(stack, false);
        }
        data.erasedBackup = null;
    }

    // ================================================================ every second

    public static void tick(ServerPlayer player, HauntData data, long now) {
        // Killed means killed: stay a spectator until it's undone.
        if (data.ending == Ending.KILLED && !player.isSpectator()) player.setGameMode(GameType.SPECTATOR);
        if (data.ending == Ending.TAKEN && !data.forest.active) DeadForest.enter(player, data);

        FamilyWait wait = WAITING.get(player.getUUID());
        if (wait != null && now >= wait.deadline()) {
            WAITING.remove(player.getUUID());
            ServerPlayer partner = player.getServer().getPlayerList().getPlayer(wait.partner());
            if (partner != null) ASKED.remove(partner.getUUID());
            Romance.whisper(player, "they didn't answer. it's just us, then.");
            play(player, wait.fallback(), "");
        }

        if (player.tickCount % 100 == 0 && (data.ending.real || data.erasedBackup != null)) checkRescue(player, data);
        if (!player.isSpectator() && player.level().dimension() == Level.OVERWORLD) together(player, data);
    }

    /** A Totem of Undying left in your shrine barrel by anyone undoes your ending. */
    private static void checkRescue(ServerPlayer player, HauntData data) {
        if (!data.hasRescueSpot) return;
        ServerLevel overworld = player.getServer().overworld();
        BlockPos barrel = new BlockPos(data.rescueX, data.rescueY, data.rescueZ);
        if (!overworld.isLoaded(barrel)) return;
        BlockEntity be = overworld.getBlockEntity(barrel);
        if (!(be instanceof Container c)) return;
        for (int i = 0; i < c.getContainerSize(); i++) {
            if (c.getItem(i).is(Items.TOTEM_OF_UNDYING)) {
                c.removeItem(i, 1);
                c.setChanged();
                overworld.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, barrel.getX() + 0.5, barrel.getY() + 1.2,
                        barrel.getZ() + 0.5, 40, 0.4, 0.6, 0.4, 0.3);
                overworld.playSound(null, barrel, SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 0.8f, 0.7f);
                String name = player.getGameProfile().getName();
                player.getServer().getPlayerList().broadcastSystemMessage(Component.literal(
                        "someone asked for " + name + " back. fine.").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), false);
                undo(player);
                return;
            }
        }
    }

    /** Time spent near other players: grows closeness (family), and his jealousy if he's obsessed. */
    private static void together(ServerPlayer player, HauntData data) {
        ServerPlayer nearest = null;
        double best = 12 * 12;
        for (ServerPlayer other : player.serverLevel().players()) {
            if (other == player || other.isSpectator()) continue;
            double d = other.distanceToSqr(player);
            if (d < 16 * 16) data.closeness.merge(other.getUUID(), 1, (a, b) -> Math.min(1_000_000, a + b));
            if (d < best) {
                best = d;
                nearest = other;
            }
        }
        boolean jealousType = data.ending == Ending.NONE && Romance.tier(player) == Romance.Tier.OBSESSED;
        if (!jealousType || nearest == null) {
            data.jealousy = Math.max(0, data.jealousy - 2);
            if (data.jealousy == 0) data.jealousyStage = 0;
            return;
        }
        data.jealousy++;
        jealous(player, data, nearest);
    }

    /** Seconds together before each step of his jealousy: a question, a warning, a scare, and then they're gone. */
    public static final int[] JEALOUSY_STEPS = {180, 360, 540, 720};

    private static void jealous(ServerPlayer player, HauntData data, ServerPlayer rival) {
        if (data.jealousyStage >= JEALOUSY_STEPS.length || data.jealousy < JEALOUSY_STEPS[data.jealousyStage]) return;
        int step = data.jealousyStage++;
        String you = player.getGameProfile().getName(), them = rival.getGameProfile().getName();
        switch (step) {
            case 0 -> Romance.whisper(player, "who is " + them + "?");
            case 1 -> Romance.whisper(player, them + " stands too close to you. i don't like it.");
            case 2 -> {
                Romance.whisper(player, "i told them to stay away from you.");
                Romance.whisper(rival, "stay away from " + you + ".");
                Torment.trigger(rival, player.getRandom().nextBoolean() ? ScareKind.KNOCK : ScareKind.BREATH, 3);
                com.faceless.network.Net.send(rival, new JumpscarePayload(2));
            }
            default -> {
                HauntData rd = rival.getData(ModAttachments.HAUNT);
                if (rd.forest.active || rd.ending != Ending.NONE || rival.level().dimension() != Level.OVERWORLD) {
                    data.jealousyStage--; // not now; try again later
                    data.jealousy -= 60;
                    return;
                }
                Romance.whisper(player, them + " won't bother you any more.");
                rival.sendSystemMessage(Component.literal("Something tall was standing behind you.")
                        .withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC));
                com.faceless.network.Net.send(rival, new BlackoutPayload(80));
                DeadForest.enter(rival, rd);
                Posters.postMissing(rival);
                data.jealousy = 0;
                data.jealousyStage = 0;
            }
        }
    }

    // ================================================================ becoming Faceless

    /** Tells every client who is drawn as him now. */
    public static void syncFaceless(MinecraftServer server) {
        com.faceless.network.Net.sendToAll(server, new FacelessPlayersPayload(facelessPlayers(server)));
    }

    public static List<UUID> facelessPlayers(MinecraftServer server) {
        List<UUID> list = new ArrayList<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.getData(ModAttachments.HAUNT).ending == Ending.FACELESS || HimMode.active(p)) list.add(p.getUUID());
        }
        return list;
    }

    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) syncFaceless(player.getServer());
    }

    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        ASKED.remove(player.getUUID());
        WAITING.remove(player.getUUID());
        player.getData(ModAttachments.HAUNT).forest.confessing = false;
        MinecraftServer server = player.getServer();
        // Update the others once this player is gone.
        server.execute(() -> syncFaceless(server));
    }

    private static final Map<UUID, Long> NEXT_STEP = new HashMap<>();

    /** A Faceless player's step: a short teleport forward, only while no one is looking at them. */
    public static void step(ServerPlayer player) {
        if ((player.getData(ModAttachments.HAUNT).ending != Ending.FACELESS && !HimMode.active(player)) || player.isSpectator()) return;
        long now = player.getServer().overworld().getGameTime();
        if (now < NEXT_STEP.getOrDefault(player.getUUID(), 0L)) return;
        for (ServerPlayer other : player.serverLevel().players()) {
            if (other != player && !other.isSpectator() && other.distanceToSqr(player) < 96 * 96
                    && FacelessEntity.isLookedAtBy(other, player)) {
                player.displayClientMessage(Component.literal("someone is watching you.")
                        .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC), true);
                return;
            }
        }
        ServerLevel level = player.serverLevel();
        Vec3 dir = player.getViewVector(1f).multiply(1, 0, 1).normalize();
        for (double d = 14; d >= 6; d -= 2) {
            Vec3 to = player.position().add(dir.scale(d));
            BlockPos base = BlockPos.containing(to);
            for (int dy = 3; dy >= -4; dy--) {
                BlockPos feet = base.above(dy);
                if (level.getBlockState(feet.below()).isSolid() && level.getBlockState(feet).isAir()
                        && level.getBlockState(feet.above()).isAir()) {
                    level.sendParticles(ParticleTypes.LARGE_SMOKE, player.getX(), player.getY() + 1, player.getZ(), 15, 0.3, 0.6, 0.3, 0.01);
                    player.teleportTo(to.x, feet.getY(), to.z);
                    NEXT_STEP.put(player.getUUID(), now + 100);
                    return;
                }
            }
        }
    }

    // ================================================================ helpers

    private static String nameOf(MinecraftServer server, UUID id) {
        ServerPlayer p = server.getPlayerList().getPlayer(id);
        return p == null ? "someone" : p.getGameProfile().getName();
    }

    private static ItemStack named(ItemStack stack, String name) {
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(" " + name).withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC));
        return stack;
    }

    private static void give(ServerPlayer player, ItemStack stack) {
        if (!player.getInventory().add(stack)) player.drop(stack, false);
    }

    private static void leaveInShrine(ServerPlayer player, HauntData data, ItemStack stack) {
        Container barrel = data.hasShrine && player.level().dimension() == Level.OVERWORLD ? Romance.shrineBarrel(player, data) : null;
        if (barrel != null) {
            for (int i = 0; i < barrel.getContainerSize(); i++) {
                if (barrel.getItem(i).isEmpty()) {
                    barrel.setItem(i, stack);
                    barrel.setChanged();
                    return;
                }
            }
        }
        give(player, stack);
    }
}
