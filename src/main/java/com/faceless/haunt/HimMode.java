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
        p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, -1, 0, false, false, false)); // (he sees in the dark: no swirls, no icon)
        stash(p);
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
        p.removeEffect(MobEffects.NIGHT_VISION);
        unstash(p);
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
        if (ability.equals("admin")) {
            // anything the admin panel does to a player, from his hotbar ("action" or "action:arg")
            int colon = arg.indexOf(':');
            String action = colon < 0 ? arg : arg.substring(0, colon), a = colon < 0 ? "" : arg.substring(colon + 1);
            return AdminPanel.run(admin, action, who, a);
        }
        if (ability.equals("impale")) {
            if (Impaling.pinned(t)) return who + " is already on one of your trees.";
            return Impaling.start(t, a(arg)) ? who + " is on one of your trees." : "None of your trees near " + who + ", and no room to grow one.";
        }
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

    @Nullable
    private static com.faceless.death.ImpaleWay a(String way) {
        try {
            return way.isEmpty() ? null : com.faceless.death.ImpaleWay.valueOf(way);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    // ================================================================ your own things, put away

    private static final String STASH = "faceless_him_stash";

    /**
     * While they're him, their hotbar, off hand and curios are put away (kept in their own saved data, so a crash
     * doesn't lose them): nothing in their hands for others to see, and scrolling his abilities moves nothing of theirs.
     */
    private static void stash(ServerPlayer p) {
        if (p.getPersistentData().contains(STASH)) return; // (already put away)
        var reg = p.registryAccess();
        CompoundTag t = new CompoundTag();
        ListTag bar = new ListTag();
        for (int i = 0; i < 9; i++) {
            ItemStack st = p.getInventory().getItem(i);
            if (st.isEmpty()) continue;
            CompoundTag e = new CompoundTag();
            e.putInt("slot", i);
            e.put("item", st.save(reg));
            bar.add(e);
            p.getInventory().setItem(i, ItemStack.EMPTY);
        }
        t.put("hotbar", bar);
        if (!p.getOffhandItem().isEmpty()) {
            t.put("offhand", p.getOffhandItem().save(reg));
            p.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, ItemStack.EMPTY);
        }
        ListTag cur = new ListTag();
        var curios = curios(p);
        if (curios != null) {
            for (int i = 0; i < curios.getSlots(); i++) {
                ItemStack st = curios.getStackInSlot(i);
                if (st.isEmpty()) continue;
                CompoundTag e = new CompoundTag();
                e.putInt("slot", i);
                e.put("item", st.save(reg));
                cur.add(e);
                curios.setStackInSlot(i, ItemStack.EMPTY);
            }
        }
        t.put("curios", cur);
        p.getPersistentData().put(STASH, t);
        p.inventoryMenu.broadcastChanges();
    }

    /** Back as they were (anything that came into those slots meanwhile goes into their pack, or at their feet). */
    private static void unstash(ServerPlayer p) {
        if (!p.getPersistentData().contains(STASH)) return;
        var reg = p.registryAccess();
        CompoundTag t = p.getPersistentData().getCompound(STASH);
        p.getPersistentData().remove(STASH);
        for (var e : t.getList("hotbar", 10)) {
            CompoundTag c = (CompoundTag) e;
            ItemStack st = ItemStack.parseOptional(reg, c.getCompound("item"));
            int slot = c.getInt("slot");
            ItemStack there = p.getInventory().getItem(slot);
            p.getInventory().setItem(slot, st);
            giveBack(p, there);
        }
        if (t.contains("offhand")) {
            ItemStack there = p.getOffhandItem();
            p.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, ItemStack.parseOptional(reg, t.getCompound("offhand")));
            giveBack(p, there);
        }
        var curios = curios(p);
        for (var e : t.getList("curios", 10)) {
            CompoundTag c = (CompoundTag) e;
            ItemStack st = ItemStack.parseOptional(reg, c.getCompound("item"));
            int slot = c.getInt("slot");
            if (curios != null && slot < curios.getSlots() && curios.getStackInSlot(slot).isEmpty()) curios.setStackInSlot(slot, st);
            else giveBack(p, st);
        }
        p.inventoryMenu.broadcastChanges();
    }

    private static void giveBack(ServerPlayer p, ItemStack st) {
        if (st.isEmpty()) return;
        if (!p.getInventory().add(st)) p.drop(st, false);
    }

    /** Their curios slots (the Curios mod), if it's installed. */
    @Nullable
    private static net.neoforged.neoforge.items.IItemHandlerModifiable curios(ServerPlayer p) {
        try {
            Class<?> api = Class.forName("top.theillusivec4.curios.api.CuriosApi");
            Object opt = api.getMethod("getCuriosInventory", net.minecraft.world.entity.LivingEntity.class).invoke(null, p);
            if (!(opt instanceof java.util.Optional<?> o) || o.isEmpty()) return null;
            Object handler = o.get();
            Object equipped = handler.getClass().getMethod("getEquippedCurios").invoke(handler);
            return equipped instanceof net.neoforged.neoforge.items.IItemHandlerModifiable m ? m : null;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            return null;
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
