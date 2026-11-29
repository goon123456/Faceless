package com.faceless.haunt;

import com.faceless.network.HimStatePayload;
import com.faceless.network.JumpscarePayload;
import com.faceless.network.Net;
import com.faceless.registry.ModAttachments;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/**
 * An admin, playing as him: everyone sees Slender Man where they stand (client/FacelessPlayers), nothing
 * can hurt them, they can fly, and their hotbar is his (client/HimHud): vanish, step while nobody's
 * looking, show his face, scares, whispers, quests, tearing people apart, the woods. Every ability is
 * checked here: only operators who are him.
 */
public final class HimMode {
    private HimMode() {}

    private static final Set<UUID> ACTIVE = new HashSet<>();

    public static boolean active(net.minecraft.world.entity.player.Player p) {
        return ACTIVE.contains(p.getUUID());
    }

    public static Collection<UUID> players() {
        return Collections.unmodifiableSet(ACTIVE);
    }

    public static String toggle(ServerPlayer p) {
        return active(p) ? leave(p) : enter(p);
    }

    public static String enter(ServerPlayer p) {
        HauntData d = p.getData(ModAttachments.HAUNT);
        if (p.isSpectator()) return "Not in spectator mode.";
        ACTIVE.add(p.getUUID());
        d.beingHim = true;
        p.getAbilities().mayfly = true;
        p.getAbilities().invulnerable = true;
        p.onUpdateAbilities();
        p.addEffect(new MobEffectInstance(MobEffects.SATURATION, -1, 0, false, false));
        p.serverLevel().sendParticles(ParticleTypes.LARGE_SMOKE, p.getX(), p.getY() + 1, p.getZ(), 25, 0.3, 0.8, 0.3, 0.01);
        Endings.syncFaceless(p.getServer());
        sendState(p);
        return "You are him. Your hotbar is his now: scroll or press a number to pick, click to use it on whoever you look at.";
    }

    public static String leave(ServerPlayer p) {
        ACTIVE.remove(p.getUUID());
        p.getData(ModAttachments.HAUNT).beingHim = false;
        p.gameMode.getGameModeForPlayer().updatePlayerAbilities(p.getAbilities());
        p.onUpdateAbilities();
        p.removeEffect(MobEffects.SATURATION);
        p.removeEffect(MobEffects.INVISIBILITY);
        Endings.syncFaceless(p.getServer());
        sendState(p);
        return "You're yourself again.";
    }

    /** What their hotbar needs to know: are they him, and the saved quests. */
    public static void sendState(ServerPlayer p) {
        CompoundTag t = new CompoundTag();
        t.putBoolean("active", active(p));
        ListTag quests = new ListTag();
        for (QuestBook.Entry e : QuestBook.get(p.getServer()).entries()) quests.add(StringTag.valueOf(e.text()));
        t.put("quests", quests);
        Net.send(p, new HimStatePayload(t));
    }

    /** The saved quests changed: every admin who is him gets the new list. */
    public static void questsChanged(net.minecraft.server.MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (active(p)) sendState(p);
    }

    // ================================================================ his abilities

    /** A button on their hotbar, aimed at {@code targetId} (whoever they were looking at, or -1). */
    public static void use(ServerPlayer admin, String ability, String arg, int targetId) {
        if (!active(admin) || !admin.hasPermissions(2)) return;
        String msg = run(admin, ability, arg == null ? "" : arg, target(admin, targetId));
        if (msg != null) admin.displayClientMessage(Component.literal(msg).withStyle(ChatFormatting.DARK_RED), true);
    }

    @Nullable
    private static ServerPlayer target(ServerPlayer admin, int id) {
        if (id < 0) return null;
        return admin.level().getEntity(id) instanceof ServerPlayer t && t != admin && t.distanceTo(admin) < 160 ? t : null;
    }

    @Nullable
    private static String run(ServerPlayer admin, String ability, String arg, @Nullable ServerPlayer t) {
        long now = admin.getServer().overworld().getGameTime();
        switch (ability) {
            case "vanish":
                if (admin.hasEffect(MobEffects.INVISIBILITY)) {
                    admin.removeEffect(MobEffects.INVISIBILITY);
                    return "They can see you.";
                }
                admin.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, -1, 0, false, false));
                admin.serverLevel().sendParticles(ParticleTypes.LARGE_SMOKE, admin.getX(), admin.getY() + 1, admin.getZ(), 20, 0.3, 0.8, 0.3, 0.01);
                return "Nobody can see you.";
            case "step":
                Endings.step(admin);
                return null;
            case "leave":
                return leave(admin);
            default:
                break;
        }
        if (t == null) return "Look at someone first.";
        String who = t.getGameProfile().getName();
        HauntData d = t.getData(ModAttachments.HAUNT);
        int stage = Math.max(2, d.stage(now));
        switch (ability) {
            case "stare":
                Net.send(t, new JumpscarePayload(4));
                return "Your face, on " + who + "'s screen.";
            case "offer":
                // the proxy job: your mask, left on the ground behind them ("i left you a face. turn around. put it on.")
                if (d.proxy) return who + " already works for you.";
                if (t.isSpectator() || d.forest.active || d.ending.stopsHaunting()) return who + " can't take the job right now.";
                Proxy.offerMask(t, d);
                return "Your mask is on the ground behind " + who + ". If they put it on, they're yours.";
            case "scare":
                return Torment.trigger(t, ScareKind.valueOf(arg), stage, true) ? "Scared " + who + "." : "That couldn't happen where " + who + " is.";
            case "whisper":
                if (arg.isBlank()) return null;
                Him.whisper(t, arg);
                return "Whispered to " + who + ".";
            case "quest": {
                var list = QuestBook.get(admin.getServer()).entries();
                int i = Integer.parseInt(arg);
                if (i < 0 || i >= list.size()) return "That quest is gone.";
                QuestBook.Entry e = list.get(i);
                Proxy.adminAssign(t, d, now, Proxy.Mission.CUSTOM, e.deadline(), e.text(), e.rewardMode(), e.reward());
                return "Quest given to " + who + ".";
            }
            case "mission":
                Proxy.adminAssign(t, d, now, Proxy.Mission.valueOf(arg), 0, "", 0, ItemStack.EMPTY);
                return who + ": \"" + Proxy.orderFor(d) + "\"";
            case "cheese":
                return Butcher.tear(t, Butcher.Kind.valueOf(arg)) ? "He comes for " + who + "." : "He's already busy with " + who + ".";
            case "woods":
                if (d.forest.active) return who + " is already in the woods.";
                return DeadForest.enter(t, d) ? who + " is in the woods now." : "The woods didn't load.";
            default:
                return "Unknown ability.";
        }
    }

    // ================================================================ keeping it safe

    /** Logging out as him: back to themselves first (so they don't keep his flight and his immortality). */
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && active(p)) leave(p);
    }

    /** Back after a crash (or a restart) while they were him: they come back as themselves. */
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && p.getData(ModAttachments.HAUNT).beingHim) leave(p);
    }
}
