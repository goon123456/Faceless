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
    private static final net.minecraft.resources.ResourceLocation TALL = com.faceless.Faceless.id("him_height");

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
        // his full height (as tall as the real one: eyes up where his face is, seen whole by everyone)
        var scale = p.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.SCALE);
        if (scale != null && !scale.hasModifier(TALL)) {
            scale.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(TALL, 3.4 / 1.8 - 1,
                    net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        }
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
        if (p.getCamera() != p) p.setCamera(p);
        unstash(p);
        var scale = p.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.SCALE);
        if (scale != null) scale.removeModifier(TALL);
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
            case "gaze":
                if (!NO_GAZE.remove(admin.getUUID())) {
                    NO_GAZE.add(admin.getUUID());
                    return "Your gaze does nothing to them now.";
                }
                return "Whoever you stare at sickens: static, shaking, then the cough.";
            case "tp": {
                ServerPlayer to = admin.getServer().getPlayerList().getPlayerByName(arg);
                if (to == null || to == admin) return "They aren't here.";
                return behind(admin, to) ? "Behind " + arg + "." : "No room behind " + arg + ".";
            }
            case "watch": {
                ServerPlayer to = admin.getServer().getPlayerList().getPlayerByName(arg);
                if (to == null || to == admin) return "They aren't here.";
                admin.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, -1, 0, false, false));
                if (admin.level() != to.level()) behind(admin, to);
                admin.setCamera(to);
                return "Through " + arg + "'s eyes. Sneak to stop (you'll be standing where they are, unseen).";
            }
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

    // ================================================================ behind them, and his gaze

    /** Just behind them, out of their sight, on solid ground, facing them. */
    private static boolean behind(ServerPlayer admin, ServerPlayer t) {
        net.minecraft.server.level.ServerLevel level = t.serverLevel();
        var r = admin.getRandom();
        double yaw = Math.toRadians(t.getYRot());
        double fx = -Math.sin(yaw), fz = Math.cos(yaw); // (which way they face)
        for (int tries = 0; tries < 40; tries++) {
            double ang = (r.nextDouble() - 0.5) * Math.toRadians(100);
            double dist = 5 + r.nextDouble() * 6;
            double bx = -(fx * Math.cos(ang) - fz * Math.sin(ang)), bz = -(fx * Math.sin(ang) + fz * Math.cos(ang));
            int x = net.minecraft.util.Mth.floor(t.getX() + bx * dist), z = net.minecraft.util.Mth.floor(t.getZ() + bz * dist);
            for (int dy = 4; dy >= -8; dy--) {
                net.minecraft.core.BlockPos feet = new net.minecraft.core.BlockPos(x, net.minecraft.util.Mth.floor(t.getY()) + dy, z);
                if (!level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), net.minecraft.core.Direction.UP)) continue;
                boolean room = true;
                for (int h = 0; h < 4 && room; h++) room = level.getBlockState(feet.above(h)).getCollisionShape(level, feet.above(h)).isEmpty();
                if (!room) continue;
                double cx = x + 0.5, cz = z + 0.5;
                float face = (float) Math.toDegrees(Math.atan2(-(t.getX() - cx), t.getZ() - cz));
                admin.teleportTo(level, cx, feet.getY(), cz, face, 0f);
                return true;
            }
        }
        return false;
    }

    private static final Set<UUID> NO_GAZE = new HashSet<>();
    private static final java.util.Map<UUID, Integer> GAZED = new java.util.HashMap<>();

    /** Every second, for an admin who's him: whoever they stare at (seen, not vanished) sickens, the longer the worse. */
    public static void everySecond(ServerPlayer admin) {
        if (!active(admin) || NO_GAZE.contains(admin.getUUID()) || admin.hasEffect(MobEffects.INVISIBILITY) || admin.getCamera() != admin) return;
        net.minecraft.world.phys.Vec3 eye = admin.getEyePosition(), look = admin.getViewVector(1f);
        ServerPlayer best = null;
        double bestDot = 0.985;
        for (ServerPlayer t : admin.serverLevel().players()) {
            if (t == admin || t.isSpectator() || t.isCreative() || active(t) || t.distanceTo(admin) > 64) continue;
            net.minecraft.world.phys.Vec3 to = t.getEyePosition().subtract(eye);
            double dot = to.normalize().dot(look);
            if (dot > bestDot && t.hasLineOfSight(admin)) {
                best = t;
                bestDot = dot;
            }
        }
        java.util.Set<UUID> keep = new HashSet<>();
        if (best != null) {
            int s = GAZED.merge(best.getUUID(), 1, Integer::sum);
            keep.add(best.getUUID());
            Net.send(best, new com.faceless.network.SickPayload(com.faceless.network.SickPayload.STATIC, 30 + Math.min(60, s * 8)));
            if (s >= 3) Net.send(best, new com.faceless.network.SickPayload(com.faceless.network.SickPayload.TREMOR, 40));
            boolean beloved = best.getData(ModAttachments.HAUNT).beloved;
            if (!beloved && s >= 6 && s % 3 == 0) {
                Net.send(best, new com.faceless.network.SickPayload(com.faceless.network.SickPayload.COUGH, 0));
                best.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 120, 0, false, false, true));
            }
            if (!beloved && s >= 10) best.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 100, 0, false, false, true));
        }
        GAZED.keySet().retainAll(keep); // (look away and it starts over)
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
