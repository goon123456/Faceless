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
        level.addFreshEntity(them);
        com.faceless.ai.Events.note(player, "stranger", "they saw a player called " + name + " who was never on the server");
        return true;
    }

    /** They're gone: and so is every sign they were here. */
    public static void gone(ServerPlayer player, UUID id, String name) {
        player.connection.send(new ClientboundPlayerInfoRemovePacket(List.of(id)));
        if (!name.isEmpty()) player.sendSystemMessage(Component.translatable("multiplayer.player.left", name).withStyle(ChatFormatting.YELLOW));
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
