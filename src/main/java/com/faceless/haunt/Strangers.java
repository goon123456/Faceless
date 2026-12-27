package com.faceless.haunt;

import com.faceless.Faceless;
import com.faceless.entity.DoppelgangerEntity;
import com.faceless.registry.ModEntities;
import io.netty.buffer.Unpooled;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * People who aren't there. Someone you've never heard of "joins the game" (you alone see it, in chat and in the player
 * list); and a while later there's a player standing a way off, with that name over their head, in a skin you don't
 * know, watching you. Go toward them and they walk away and are gone, and they've "left the game". Nobody else saw
 * them, and nobody of that name was ever on the server.
 */
public final class Strangers {
    private Strangers() {}

    /** How many skins there are for them (assets/faceless/textures/entity/players). */
    public static final int SKINS = 36;
    private static final String[] FIRST = {"Shadow", "Pixel", "Mossy", "Ender", "Ghost", "Toast", "Pickle", "Nova", "Frost", "Ember", "Rusty", "Lunar",
            "Sleepy", "Quiet", "Cobalt", "Maple", "Onyx", "Dusty", "Hollow", "Velvet", "Kai", "Leo", "Mia", "Sam", "Jay", "Zoe", "Finn", "Ivy", "Max", "Noah",
            "Its", "The", "Not", "Lil", "Big", "Mr", "Just", "Real"};
    private static final String[] SECOND = {"Wolf", "Fox", "Crafter", "Miner", "Knight", "Panda", "Otter", "Builder", "Raven", "Walker", "Gamer", "Storm",
            "Bean", "Potato", "Cat", "Moth", "Owl", "Hunter", "Boi", "Kid", "Plays", "Dude", "Smith", "Wanderer", "Creeper", "Bee", "Toad", "Stone"};

    /** A username nobody has: the kind people really pick. */
    public static String name(RandomSource r, List<String> taken) {
        for (int attempt = 0; attempt < 20; attempt++) {
            String name = FIRST[r.nextInt(FIRST.length)] + (r.nextInt(5) == 0 ? "_" : "") + SECOND[r.nextInt(SECOND.length)];
            switch (r.nextInt(6)) {
                case 0 -> name += r.nextInt(100);
                case 1 -> name += 2000 + r.nextInt(14);
                case 2 -> name = "xX" + name + "Xx";
                case 3 -> name = name.toLowerCase(java.util.Locale.ROOT) + (r.nextBoolean() ? "_" : "") + r.nextInt(1000);
                default -> { }
            }
            if (name.length() > 16) continue;
            boolean used = false;
            for (String t : taken) if (t.equalsIgnoreCase(name)) used = true;
            if (!used) return name;
        }
        return "Player" + (100 + r.nextInt(900));
    }

    /**
     * Someone joins, for {@code player} alone, and stands watching them from a way off. False if there's nowhere for
     * them to stand (or one's already out there, unless {@code forced}: then they're replaced).
     */
    /** A stranger who joins and at once asks for help, from a way off: something to walk away from the others toward. */
    public static boolean askForHelp(ServerPlayer player) {
        if (!appear(player, false)) return false;
        for (DoppelgangerEntity them : player.serverLevel().getEntitiesOfClass(DoppelgangerEntity.class, player.getBoundingBox().inflate(64),
                d -> d.isVictim(player) && d.isStranger())) {
            String name = them.getCustomName() == null ? "" : them.getCustomName().getString();
            String[] calls = {"can someone come here? i need help", "hey can you come look at this", "i'm stuck. over here", "help. please. just one of you"};
            Correspondence.later(player, 60, p -> say(p, name, calls[p.getRandom().nextInt(calls.length)]));
            TALK.put(player.getUUID(), new Talk(them.getId(), name, System.currentTimeMillis(), 1));
            them.setActivity(0, null); // (standing, waiting for you)
        }
        return true;
    }

    public static boolean appear(ServerPlayer player, boolean forced) {
        ServerLevel level = player.serverLevel();
        if (level.dimension() != Level.OVERWORLD && !forced) return false;
        List<DoppelgangerEntity> out = level.getEntitiesOfClass(DoppelgangerEntity.class, player.getBoundingBox().inflate(128), d -> d.isVictim(player));
        if (!out.isEmpty()) {
            if (!forced) return false;
            out.forEach(DoppelgangerEntity::discard);
        }
        RandomSource r = player.getRandom();
        Vec3 pos = SightingFinder.find(player, 20, 34, false, true);
        if (pos == null && forced) pos = SightingFinder.find(player, 10, 30, false, true, false);
        if (pos == null) return false;
        DoppelgangerEntity them = ModEntities.DOPPELGANGER.get().create(level);
        if (them == null) return false;
        List<String> taken = new java.util.ArrayList<>();
        for (ServerPlayer p : player.getServer().getPlayerList().getPlayers()) taken.add(p.getGameProfile().getName());
        String name = name(r, taken);
        UUID id = UUID.randomUUID();
        // they join: in chat, and in the list of who's on
        player.sendSystemMessage(Component.translatable("multiplayer.player.joined", name).withStyle(ChatFormatting.YELLOW));
        list(player, id, name);
        them.moveTo(pos.x, pos.y, pos.z, r.nextFloat() * 360f, 0f);
        them.init(player, id, name);
        them.setStranger();
        them.setSkin(r.nextInt(SKINS));
        occupy(them, level, r);
        level.addFreshEntity(them);
        com.faceless.ai.Events.note(player, "stranger", "they saw a player called " + name + " who was never on the server");
        return true;
    }

    /** They're gone: and so is every sign they were here. (Some of them turn up again: see {@link #found}.) */
    public static void gone(ServerPlayer player, DoppelgangerEntity them, UUID id, String name) {
        player.connection.send(new ClientboundPlayerInfoRemovePacket(List.of(id)));
        if (!name.isEmpty()) player.sendSystemMessage(Component.translatable("multiplayer.player.left", name).withStyle(ChatFormatting.YELLOW));
        TALK.remove(player.getUUID());
        HauntData data = player.getData(com.faceless.registry.ModAttachments.HAUNT);
        // one in three of the ones who were people is found, a day or so on, on one of his trees
        if (!them.revealed() && !name.isEmpty() && data.strangerBodyAt == 0 && player.getRandom().nextInt(3) == 0) {
            data.strangerName = name;
            data.strangerSkin = Math.max(0, them.skin());
            data.strangerBodyAt = player.getServer().overworld().getGameTime() + HauntData.DAY * 6 / 10 + player.getRandom().nextInt((int) HauntData.DAY / 2);
        }
    }

    // ================================================================ what they're doing

    /** Something for them to be getting on with where they stand: stone to dig at, a tree to chop, or nothing (wandering, or only watching). */
    private static void occupy(DoppelgangerEntity them, ServerLevel level, RandomSource r) {
        net.minecraft.core.BlockPos at = them.blockPosition();
        net.minecraft.core.BlockPos tree = null, stone = null;
        for (net.minecraft.core.BlockPos p : net.minecraft.core.BlockPos.withinManhattan(at, 3, 2, 3)) {
            var state = level.getBlockState(p);
            if (p.distManhattan(at) < 1 || p.getY() > at.getY() + 1) continue;
            if (tree == null && state.is(net.minecraft.tags.BlockTags.LOGS)) tree = p.immutable();
            if (stone == null && p.getY() >= at.getY() - 1 && (state.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD) || state.is(net.minecraft.tags.BlockTags.DIRT))) {
                stone = p.immutable();
            }
        }
        int what = r.nextInt(4);
        if (what == 0) return; // only watching
        if (what == 1 || (tree == null && stone == null)) {
            them.setActivity(2, null);
        } else if (tree != null && (stone == null || r.nextBoolean())) {
            them.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_AXE));
            them.setActivity(1, tree);
        } else {
            boolean dirt = level.getBlockState(stone).is(net.minecraft.tags.BlockTags.DIRT);
            them.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,
                    new net.minecraft.world.item.ItemStack(dirt ? net.minecraft.world.item.Items.IRON_SHOVEL : net.minecraft.world.item.Items.IRON_PICKAXE));
            them.setActivity(1, stone);
        }
    }

    // ================================================================ what they say

    /** At first, what anyone says. */
    static final String[] NORMAL = {"hey", "anyone on?", "hi", "is this server new?", "nice place", "where's spawn", "anyone got food", "how long has this been up",
            "lag?", "which way is the village", "yo", "is it just you on", "what version is this", "cool base", "can i build near here", "brb"};
    /** Then, not quite. */
    static final String[] ODD = {"did you see that", "there's someone in the trees", "is that your friend over there", "who else is on", "i keep hearing someone walking",
            "why is it so quiet", "do you get the static too", "was that you knocking", "i found a page nailed to a tree", "something took my torches",
            "don't you hear that"};
    /** And then wrong. */
    static final String[] WRONG = {"who's that behind you", "don't turn around", "he's standing right there", "he says hello", "i don't think i can log off",
            "i've been here a long time", "don't go into the trees", "it's my turn. then it's yours", "he told me your name", "i can't see his face", "he wants you to look"};
    private static final String[][] ANSWERS = {
            // (asked who they are)
            {"just exploring", "got the ip from a friend", "nobody. just passing through", "i've always been on here"},
            // (greeted)
            {"hey", "hi", "yo", "oh hi. didn't see you"},
            // (asked where / what they're doing)
            {"over by the trees", "just getting wood", "looking for someone", "following the pages"},
            // (told to go away, or sworn at)
            {"ok", "sorry", "i can't", "he won't let me"},
            // (anything else)
            {"yeah", "idk", "maybe", "what", "lol", "can you hear that too"}};
    /** And what the same questions get once they've been here too long. */
    private static final String[][] ANSWERS_WRONG = {
            {"i don't remember", "i used to have a different name", "ask him"},
            {"hello. he says hello too", "hi. don't look behind you"},
            {"where he put me", "waiting", "watching you. he asked me to"},
            {"i can't leave", "he won't let me", "i tried"},
            {"he's listening", "don't say that so loud", "it's your turn soon", "look up"}};

    /** Who's talking to each player, and when they last said something. */
    private record Talk(int entity, String name, long lastSaidMs, int said) {}
    private static final java.util.Map<UUID, Talk> TALK = new java.util.concurrent.ConcurrentHashMap<>();

    /** How far gone they are, 0 (anyone) to 2 (wrong), from how long they've been here. */
    public static int wrongness(int lifeTicks) {
        return lifeTicks < 20 * 45 ? 0 : lifeTicks < 20 * 95 ? 1 : 2;
    }

    /** A line for a stranger {@code lifeTicks} old. */
    public static String line(int lifeTicks, RandomSource r) {
        String[] from = switch (wrongness(lifeTicks)) {
            case 0 -> NORMAL;
            case 1 -> ODD;
            default -> WRONG;
        };
        return from[r.nextInt(from.length)];
    }

    /** Their answer to {@code message}, with no AI to ask. */
    public static String answer(String message, int lifeTicks, RandomSource r) {
        String t = " " + message.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z' ]", " ") + " ";
        int kind = t.matches(".* (who|whos|name) .*") ? 0 : t.matches(".* (hi|hey|hello|yo|sup|hii) .*") ? 1
                : t.matches(".* (where|what|doing|why) .*") ? 2 : t.matches(".* (leave|go away|stop|shut|fuck|f off|get out) .*") ? 3 : 4;
        String[] from = (wrongness(lifeTicks) == 2 ? ANSWERS_WRONG : ANSWERS)[kind];
        return from[r.nextInt(from.length)];
    }

    private static void say(ServerPlayer player, String name, String text) {
        player.sendSystemMessage(Component.translatable("chat.type.text", name, Component.literal(text)));
    }

    /** Once a second while one's out there: now and then they say something in chat (to you; nobody else is sent it). */
    public static void everySecond(DoppelgangerEntity them, ServerPlayer victim) {
        String name = them.getCustomName() == null ? "" : them.getCustomName().getString();
        if (name.isEmpty()) return;
        long ms = System.currentTimeMillis();
        Talk talk = TALK.get(victim.getUUID());
        if (talk == null || talk.entity() != them.getId()) {
            talk = new Talk(them.getId(), name, ms - 12_000, 0);
            TALK.put(victim.getUUID(), talk);
        }
        // every twenty seconds or so; not while they're walking off
        if (ms - talk.lastSaidMs() < 16_000 + victim.getRandom().nextInt(10_000) || talk.said() >= 6) return;
        say(victim, name, line(them.life(), victim.getRandom()));
        TALK.put(victim.getUUID(), new Talk(them.getId(), name, ms, talk.said() + 1));
    }

    /**
     * {@code player} said something in chat while a stranger's about: if it's to them (their name, or within half a
     * minute of something they said), they answer, a few seconds later. True if they will (then he keeps out of it).
     */
    public static boolean onChat(ServerPlayer player, String message) {
        Talk talk = TALK.get(player.getUUID());
        if (talk == null) return false;
        if (!(player.serverLevel().getEntity(talk.entity()) instanceof DoppelgangerEntity them) || !them.isAlive()) {
            TALK.remove(player.getUUID());
            return false;
        }
        String low = message.toLowerCase(java.util.Locale.ROOT), nameLow = talk.name().toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z]", "");
        boolean named = nameLow.length() >= 3 && low.replaceAll("[^a-z]", "").contains(nameLow.substring(0, Math.min(5, nameLow.length())));
        if (!named && System.currentTimeMillis() - talk.lastSaidMs() > 30_000) return false;
        int life = them.life();
        String name = talk.name();
        TALK.put(player.getUUID(), new Talk(talk.entity(), name, System.currentTimeMillis(), talk.said()));
        int wait = 40 + player.getRandom().nextInt(50);
        if (!com.faceless.ai.FacelessAI.enabled()) {
            String reply = answer(message, life, player.getRandom());
            Correspondence.later(player, wait, p -> say(p, name, reply));
            return true;
        }
        com.faceless.ai.Online.ask(persona(name, wrongness(life)), message, 0.8, 60).whenComplete((text, error) -> player.getServer().execute(() -> {
            String reply = error != null || text == null || text.isBlank() || text.length() > 90 ? answer(message, life, player.getRandom())
                    : text.trim().toLowerCase(java.util.Locale.ROOT).replace("\"", "");
            Correspondence.later(player, wait, p -> say(p, name, reply));
        }));
        return true;
    }

    private static String persona(String name, int wrong) {
        return "You are " + name + ", a player on a Minecraft survival server, typing in the chat. Reply to what the other player just said with ONE short "
                + "chat message: all lowercase, no punctuation at the end, at most 10 words, casual, the way players type. Plain text only, no quotes. "
                + switch (wrong) {
                    case 0 -> "You are an ordinary, slightly bored player who joined a few minutes ago. Nothing about you is strange.";
                    case 1 -> "You are an ordinary player, but uneasy: you keep seeing someone tall standing in the trees and hearing footsteps. "
                            + "You mention it if it fits, as if unsure you really saw it.";
                    default -> "Something is wrong with you. You have been on this server far longer than is possible and you cannot log off. A tall "
                            + "faceless man in the trees tells you what to say. You are calm and flat about it, and you warn them, or say that it is their "
                            + "turn next. Never explain; never say you are an AI or a bot.";
                };
    }

    // ================================================================ what becomes of them

    /**
     * A stranger who left is found, a day or so on: on one of his trees, a way off from {@code player}, in the skin
     * they wore, their name still on them. (Once a second while there's one to find, until there's room for the tree
     * somewhere they aren't looking; given up on after two days.)
     */
    public static void found(ServerPlayer player, HauntData data, long now) {
        if (data.strangerBodyAt == 0 || now < data.strangerBodyAt) return;
        if (now > data.strangerBodyAt + HauntData.DAY * 2) {
            data.strangerBodyAt = 0;
            return;
        }
        ServerLevel level = player.serverLevel();
        if (level.dimension() != Level.OVERWORLD) return;
        RandomSource r = player.getRandom();
        Vec3 way = Vec3.directionFromRotation(0, r.nextFloat() * 360f).scale(26 + r.nextInt(22));
        int x = (int) Math.floor(player.getX() + way.x), z = (int) Math.floor(player.getZ() + way.z);
        if (!level.isLoaded(new net.minecraft.core.BlockPos(x, player.getBlockY(), z))) return;
        net.minecraft.core.BlockPos base = new net.minecraft.core.BlockPos(x, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
        if (Torment.isInView(player, Vec3.atCenterOf(base).add(0, 4, 0)) || com.faceless.world.Wards.covers(level, base)) return;
        var tree = com.faceless.world.SpindlyTree.grow(level, base, r, false);
        if (tree == null) return;
        com.faceless.world.SpindlyTrees.remember(level, tree.base());
        var body = com.faceless.world.SpindlyVictim.body(level, tree, r,
                com.faceless.death.BodyLooks.person("stranger:" + String.format("%02d", data.strangerSkin % SKINS), false, data.strangerName));
        body.setDied(now - 12000);
        level.addFreshEntity(body);
        com.faceless.ai.Events.note(player, "stranger_body", "you put " + data.strangerName + ", the player who was never there, on a tree for them to find");
        data.strangerBodyAt = 0;
    }

    /** Puts {@code name} in {@code player}'s list of who's online (theirs only). */
    private static void list(ServerPlayer player, UUID id, String name) {
        try {
            // (the game only makes these from real players: this one's written out by hand and read back in)
            RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), player.registryAccess());
            buf.writeEnumSet(EnumSet.of(ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER, ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LISTED,
                    ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LATENCY), ClientboundPlayerInfoUpdatePacket.Action.class);
            buf.writeCollection(List.of(id), (b, uuid) -> {
                b.writeUUID(uuid);
                b.writeUtf(name, 16);
                b.writeVarInt(0);     // (no skin of their own: one of the game's)
                b.writeBoolean(true); // listed
                b.writeVarInt(30 + player.getRandom().nextInt(90)); // a believable ping
            });
            player.connection.send(ClientboundPlayerInfoUpdatePacket.STREAM_CODEC.decode(buf));
            buf.release();
        } catch (RuntimeException e) {
            Faceless.LOGGER.debug("Strangers: couldn't add {} to the player list ({})", name, e.toString());
        }
    }
}
