package com.faceless;

import com.faceless.registry.ModItems;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** Development only (the command isn't there in a real jar): things for trying the mod out alone. */
public final class DevTools {
    private DevTools() {}

    private static int dummies;
    private static final java.util.List<ServerPlayer> LIVE = new java.util.ArrayList<>();

    /** Stand-ins have no game behind them to tick them: the server does it (like it does for real players). */
    public static void onServerTick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
        LIVE.removeIf(p -> p.isRemoved() || p.hasDisconnected());
        for (ServerPlayer p : LIVE) p.doTick();
    }

    /** Full health, nothing odd left over (also mends a broken, not-a-number health). */
    public static int heal(ServerPlayer you) {
        you.setHealth(you.getMaxHealth());
        you.setAbsorptionAmount(0f);
        you.getFoodData().setFoodLevel(20);
        return 1;
    }

    /** They do this where everyone can see (see haunt/PlayerGestures): a real cough for the coughs, and the rest as told. */
    public static int gesture(ServerPlayer who, int kind, int ticks) {
        if (kind == com.faceless.haunt.PlayerGestures.COUGH || kind == com.faceless.haunt.PlayerGestures.COUGH_BLOOD) {
            com.faceless.haunt.Sickness.cough(who, kind == com.faceless.haunt.PlayerGestures.COUGH_BLOOD);
        } else if (kind == com.faceless.haunt.PlayerGestures.READ) {
            com.faceless.haunt.PlayerGestures.reading(who, ticks > 0);
        } else {
            com.faceless.haunt.PlayerGestures.show(who, kind, ticks > 0 ? ticks : com.faceless.haunt.PlayerGestures.length(kind));
        }
        return 1;
    }

    /** The villager this is run as: frightened that way (see village/Nerves) of {@code of}; or of him if he's about, or else whoever's nearest. */
    public static int mood(net.minecraft.commands.CommandSourceStack source, int mood, int seconds, @javax.annotation.Nullable net.minecraft.world.entity.Entity of) {
        if (!(source.getEntity() instanceof net.minecraft.world.entity.npc.Villager v) || !(v.level() instanceof ServerLevel level)) return 0;
        net.minecraft.world.entity.Entity what = of;
        if (what == null) for (var him : level.getEntitiesOfClass(com.faceless.entity.FacelessEntity.class, v.getBoundingBox().inflate(48))) what = him;
        if (what == null) what = level.getNearestPlayer(v, 48);
        return com.faceless.village.Nerves.force(v, mood, what, seconds * 20);
    }

    /** A stand-in second player (no one behind it), just in front of you, facing away, holding the knife. */
    public static int dummy(ServerPlayer you) {
        ServerLevel level = you.serverLevel();
        GameProfile profile = new GameProfile(UUID.randomUUID(), "Dummy" + (++dummies));
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        ServerPlayer dummy = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        try {
            level.getServer().getPlayerList().placeNewPlayer(connection, dummy, cookie);
        } catch (RuntimeException e) {
            // (another mod greeting someone who has no game to greet: they're in by then, which is all we wanted)
            Faceless.LOGGER.debug("Stand-in {}: {}", profile.getName(), e.toString());
            if (dummy.isRemoved() || level.getServer().getPlayerList().getPlayer(profile.getId()) != dummy) return 0;
        }
        dummy.setGameMode(GameType.SURVIVAL);
        Vec3 ahead = Vec3.directionFromRotation(0, you.getYRot()).scale(1.6);
        dummy.connection.teleport(you.getX() + ahead.x, you.getY(), you.getZ() + ahead.z, you.getYRot(), 0f);
        dummy.setYHeadRot(you.getYRot());
        dummy.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(ModItems.KNIFE.get()));
        LIVE.add(dummy);
        return 1;
    }
}
