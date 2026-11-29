package com.faceless.client;

import com.faceless.haunt.Proxy;
import com.faceless.haunt.ScareKind;
import com.faceless.network.HimUsePayload;
import com.faceless.registry.ModItems;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Playing as him (an admin, /faceless become): your hotbar is his, like spectator mode's menu. Scroll
 * or press a number to pick, click to use it on whoever you're looking at. Some open a list (scares,
 * how he tears them apart, quests to give), with "back" in the last slot. Your real items are still
 * there, just out of sight until you're yourself again.
 */
public final class HimHud {
    private HimHud() {}

    private static final ResourceLocation HOTBAR = ResourceLocation.withDefaultNamespace("hud/hotbar");
    private static final ResourceLocation SELECTION = ResourceLocation.withDefaultNamespace("hud/hotbar_selection");
    /** The usual hotbar, and what he has no use for (health, food, armour, air, experience). */
    private static final Set<ResourceLocation> HIDDEN = Set.of(VanillaGuiLayers.HOTBAR, VanillaGuiLayers.SELECTED_ITEM_NAME,
            VanillaGuiLayers.PLAYER_HEALTH, VanillaGuiLayers.ARMOR_LEVEL, VanillaGuiLayers.FOOD_LEVEL, VanillaGuiLayers.AIR_LEVEL,
            VanillaGuiLayers.EXPERIENCE_BAR, VanillaGuiLayers.EXPERIENCE_LEVEL, VanillaGuiLayers.VEHICLE_HEALTH, VanillaGuiLayers.JUMP_METER,
            VanillaGuiLayers.EFFECTS);

    private static boolean active;
    private static List<String> quests = List.of();
    private static String menu = "main";
    private static int page, cooldown;

    /** One slot: a name, an icon, and either an ability (sent to the server) or a list it opens. */
    private record Slot(String name, ItemStack icon, String ability, String arg, String opens, boolean aimed) {
        static Slot use(String name, ItemStack icon, String ability, String arg, boolean aimed) {
            return new Slot(name, icon, ability, arg, null, aimed);
        }

        static Slot open(String name, ItemStack icon, String opens) {
            return new Slot(name, icon, null, "", opens, false);
        }
    }

    public static boolean active() {
        return active;
    }

    public static void update(CompoundTag t) {
        active = t.getBoolean("active");
        List<String> q = new ArrayList<>();
        for (Tag s : t.getList("quests", Tag.TAG_STRING)) q.add(s.getAsString());
        quests = q;
        if (!active) {
            menu = "main";
            page = 0;
        }
    }

    // ================================================================ what's on it

    private static ItemStack icon(Item item) {
        return new ItemStack(item);
    }

    private static List<Slot> slots() {
        List<Slot> s = new ArrayList<>();
        switch (menu) {
            case "scares" -> {
                // his face first, then every scare there is
                ScareKind[] kinds = ScareKind.values();
                pageOf(s, kinds.length + 1, i -> i == 0 ? Slot.use("Show them your face", icon(Items.SKELETON_SKULL), "stare", "", true)
                        : Slot.use(nice(kinds[i - 1].name()), scareIcon(kinds[i - 1]), "scare", kinds[i - 1].name(), true));
            }
            case "cheese" -> {
                s.add(Slot.use("Tear them in half", icon(Items.SHEARS), "cheese", "WAIST", true));
                s.add(Slot.use("Split them down the spine", icon(Items.BONE), "cheese", "SPLIT", true));
                s.add(Slot.use("Take their head off", icon(Items.SKELETON_SKULL), "cheese", "HEAD", true));
                while (s.size() < 8) s.add(null);
                s.add(Slot.open("Back", icon(Items.BARRIER), "back"));
            }
            case "quests" -> {
                List<Slot> all = new ArrayList<>();
                for (int i = 0; i < quests.size(); i++) all.add(Slot.use("\"" + quests.get(i) + "\"", icon(Items.PAPER), "quest", String.valueOf(i), true));
                for (Proxy.Mission m : Proxy.Mission.values()) {
                    if (m != Proxy.Mission.CUSTOM) all.add(Slot.use("Mission: " + nice(m.name()), icon(Items.MAP), "mission", m.name(), true));
                }
                pageOf(s, all.size(), all::get);
            }
            default -> {
                s.add(Slot.use("Vanish / appear", PotionContents.createItemStack(Items.POTION, Potions.INVISIBILITY), "vanish", "", false));
                s.add(Slot.use("Step forward (while nobody's looking)", icon(Items.ENDER_PEARL), "step", "", false));
                s.add(Slot.use("Offer them the job (his mask, left behind them)", icon(ModItems.MASK.get()), "offer", "", true));
                s.add(Slot.open("Scares (and your face)", icon(Items.ECHO_SHARD), "scares"));
                s.add(Slot.use("Whisper to them...", icon(Items.WRITABLE_BOOK), "whisper", "", true));
                s.add(Slot.open("Give them a quest", icon(ModItems.JOURNAL.get()), "quests"));
                s.add(Slot.open("Tear them apart", icon(Items.SHEARS), "cheese"));
                s.add(Slot.use("Take them to the woods", icon(Items.DEAD_BUSH), "woods", "", true));
                s.add(Slot.use("Be yourself again", icon(Items.BARRIER), "leave", "", false));
            }
        }
        return s;
    }

    private interface SlotAt {
        Slot at(int i);
    }

    /** Seven to a page, then "more" and "back". */
    private static void pageOf(List<Slot> s, int count, SlotAt at) {
        int pages = Math.max(1, (count + 6) / 7);
        page = Math.floorMod(page, pages);
        for (int i = page * 7; i < Math.min(count, page * 7 + 7); i++) s.add(at.at(i));
        while (s.size() < 7) s.add(null);
        s.add(pages > 1 ? Slot.open("More (" + (page + 1) + "/" + pages + ")", icon(Items.SPECTRAL_ARROW), "more") : null);
        s.add(Slot.open("Back", icon(Items.BARRIER), "back"));
    }

    private static ItemStack scareIcon(ScareKind k) {
        return icon(switch (k) {
            case FOOTSTEPS -> Items.LEATHER_BOOTS;
            case CAVE -> Items.COBBLESTONE;
            case MUSIC_CUT -> Items.JUKEBOX;
            case KNOCK, DOOR -> Items.OAK_DOOR;
            case DRONE -> Items.NOTE_BLOCK;
            case WHISPER -> Items.PAPER;
            case BREATH -> Items.GLASS_BOTTLE;
            case FAKE_CHAT -> Items.WRITABLE_BOOK;
            case STICKS -> Items.STICK;
            case TORCHES -> Items.TORCH;
            case CHEST -> Items.CHEST;
            case GIFT -> Items.POPPY;
            case MARK -> Items.CHARCOAL;
            case MIMIC -> Items.PARROT_SPAWN_EGG;
            case STARE -> Items.ENDER_EYE;
            case FRIEND -> Items.PLAYER_HEAD;
            case WAVE -> Items.WHITE_BANNER;
            case BECKON -> Items.LEAD;
            case CHILD -> Items.VILLAGER_SPAWN_EGG;
            case INVERT -> Items.COMPASS;
        });
    }

    private static String nice(String constant) {
        String s = constant.toLowerCase(Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    // ================================================================ on screen

    public static void onGuiLayer(RenderGuiLayerEvent.Pre event) {
        if (active && HIDDEN.contains(event.getName())) event.setCanceled(true);
    }

    public static void onRenderHand(RenderHandEvent event) {
        if (active) event.setCanceled(true); // nothing in his hands
    }

    public static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (!active || mc.player == null || mc.options.hideGui || mc.player.isSpectator()) return;
        int w = g.guiWidth(), h = g.guiHeight(), x = w / 2 - 91, y = h - 22;
        List<Slot> slots = slots();
        int sel = mc.player.getInventory().selected;
        g.blitSprite(HOTBAR, x, y, 182, 22);
        g.blitSprite(SELECTION, x - 1 + sel * 20, y - 1, 24, 23);
        for (int i = 0; i < 9 && i < slots.size(); i++) {
            if (slots.get(i) != null) g.renderItem(slots.get(i).icon(), x + 3 + i * 20, y + 3);
        }
        Slot s = sel < slots.size() ? slots.get(sel) : null;
        if (s != null) {
            String name = mc.font.plainSubstrByWidth(s.name(), w - 20);
            g.drawCenteredString(mc.font, name, w / 2, y - 13, 0xFFE6E6E6);
        }
        Player target = target(mc);
        String line = target != null ? "on " + target.getName().getString() : s != null && s.aimed() ? "(look at someone)" : "";
        if (!line.isEmpty()) g.drawCenteredString(mc.font, line, w / 2, y - 25, target != null ? 0xFFFF4040 : 0xFF8C8C96);
        String title = switch (menu) {
            case "scares" -> "HIM / SCARES";
            case "cheese" -> "HIM / TEAR APART";
            case "quests" -> "HIM / QUESTS";
            default -> "HIM";
        };
        g.drawString(mc.font, title, x - mc.font.width(title) - 6, y + 7, 0xFFC81E1E);
    }

    // ================================================================ using it

    public static void onClientTick(ClientTickEvent.Post event) {
        if (cooldown > 0) cooldown--;
    }

    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        active = false;
        menu = "main";
    }

    /** Clicking uses the selected slot (and never your real items, or blocks). */
    public static void onInteract(InputEvent.InteractionKeyMappingTriggered event) {
        if (!active) return;
        event.setCanceled(true);
        event.setSwingHand(false);
        if (event.isPickBlock() || cooldown > 0) return;
        cooldown = 6;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        List<Slot> slots = slots();
        int sel = mc.player.getInventory().selected;
        Slot s = sel < slots.size() ? slots.get(sel) : null;
        if (s == null) return;
        if (s.opens() != null) {
            switch (s.opens()) {
                case "back" -> menu = "main";
                case "more" -> page++;
                default -> menu = s.opens();
            }
            if (!s.opens().equals("more")) page = 0;
            return;
        }
        Player target = target(mc);
        if (s.aimed() && target == null) {
            mc.player.displayClientMessage(Component.literal("Look at someone first."), true);
            return;
        }
        if (s.ability().equals("whisper")) {
            mc.setScreen(new HimWhisperScreen(target));
            return;
        }
        PacketDistributor.sendToServer(new HimUsePayload(s.ability(), s.arg(), target == null ? -1 : target.getId()));
        if (menu.equals("cheese") || menu.equals("quests")) menu = "main"; // (those are one-offs)
    }

    /** The player you're looking at, up to 96 blocks away, if nothing's in between. */
    static Player target(Minecraft mc) {
        Entity cam = mc.getCameraEntity();
        if (cam == null || mc.level == null) return null;
        Vec3 eye = cam.getEyePosition(1f), look = cam.getViewVector(1f);
        double range = 96;
        var block = mc.level.clip(new ClipContext(eye, eye.add(look.scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, cam));
        double max = block.getType() == HitResult.Type.MISS ? range : block.getLocation().distanceTo(eye);
        Player best = null;
        for (Player p : mc.level.players()) {
            if (p == mc.player || p.isSpectator()) continue;
            Optional<Vec3> hit = p.getBoundingBox().inflate(0.4).clip(eye, eye.add(look.scale(max)));
            if (hit.isPresent()) {
                double d = hit.get().distanceTo(eye);
                if (d < max) {
                    max = d;
                    best = p;
                }
            }
        }
        return best;
    }
}
