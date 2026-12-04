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
        if (t.contains("adminKey")) {
            AdminKey.set(t.getString("adminKey"));
            return;
        }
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
            case "tp", "watch" -> {
                Minecraft mc = Minecraft.getInstance();
                List<Slot> all = new ArrayList<>();
                if (mc.getConnection() != null && mc.player != null) {
                    List<String> names = new ArrayList<>();
                    for (var info : mc.getConnection().getOnlinePlayers()) {
                        String n = info.getProfile().getName();
                        if (!n.equals(mc.player.getGameProfile().getName())) names.add(n);
                    }
                    names.sort(String.CASE_INSENSITIVE_ORDER);
                    for (String n : names) {
                        ItemStack head = new ItemStack(Items.PLAYER_HEAD);
                        all.add(Slot.use((menu.equals("tp") ? "Behind " : "Watch through ") + n + (menu.equals("tp") ? "" : "'s eyes"), head, menu, n, false));
                    }
                }
                list(s, all);
            }
            case "go" -> list(s, List.of(
                    Slot.use("Step forward (while nobody's looking)", icon(Items.ENDER_PEARL), "step", "", false),
                    Slot.open("Appear behind someone...", icon(Items.ENDER_EYE), "tp"),
                    Slot.open("Watch through someone's eyes...", icon(Items.SPYGLASS), "watch"),
                    Slot.use("Your gaze sickens them (on/off)", icon(Items.FERMENTED_SPIDER_EYE), "gaze", "", false)));
            case "hurt" -> list(s, List.of(
                    Slot.open("Tear them apart...", icon(Items.SHEARS), "cheese"),
                    Slot.open("Put them on one of your trees...", icon(Items.DEAD_BUSH), "impale"),
                    admin("Watch them from the trees", Items.ENDER_EYE, "stalk"),
                    admin("Your face on their screen", Items.SKELETON_SKULL, "jumpscare"),
                    admin("Put them in a nightmare", Items.BLACK_BED, "nightmare"),
                    admin("Call them to the trees", Items.LEAD, "call"),
                    Slot.use("Take them to the woods", icon(Items.DEAD_BUSH), "woods", "", true),
                    admin("Bring them home from the woods", Items.OAK_DOOR, "forest_out"),
                    admin("Show them the way out of the woods", Items.IRON_DOOR, "forest_door"),
                    admin("Fill their flashlight", Items.GLOWSTONE_DUST, "forest_light"),
                    admin("Leave them alone for a day", Items.MILK_BUCKET, "calm")));
            case "impale" -> list(s, List.of(
                    Slot.use("Through the chest", icon(Items.STICK), "impale", "CHEST", true),
                    Slot.use("High in the crown, three at once", icon(Items.OAK_LEAVES), "impale", "CROWN", true),
                    Slot.use("Up from below, out the head", icon(Items.POINTED_DRIPSTONE), "impale", "STAKE", true),
                    Slot.use("Face up over the branch's end", icon(Items.BONE), "impale", "BACK", true),
                    Slot.use("Through the throat, against the trunk", icon(Items.CHAIN), "impale", "THROAT", true),
                    Slot.use("Whichever way", icon(Items.DEAD_BUSH), "impale", "", true)));
            case "story" -> list(s, List.of(
                    Slot.use("Talk to them", icon(Items.WRITABLE_BOOK), "admin", "talk", true),
                    admin("Stage 0: hasn't noticed them", Items.LIME_DYE, "stage:0"),
                    admin("Stage 1: watching", Items.YELLOW_DYE, "stage:1"),
                    admin("Stage 2: hunting", Items.ORANGE_DYE, "stage:2"),
                    admin("Stage 3: taking them", Items.RED_DYE, "stage:3"),
                    admin("Stage follows the days again", Items.CLOCK, "stage:-1"),
                    admin("He hates them", Items.WITHER_ROSE, "affection:-100"),
                    admin("He doesn't care about them", Items.GRAY_DYE, "affection:0"),
                    admin("He's fond of them", Items.POPPY, "affection:1000"),
                    admin("Make them his favorite", Items.TOTEM_OF_UNDYING, "favorite"),
                    admin("No longer his favorite", Items.BARRIER, "unfavorite"),
                    admin("Leave them a gift", Items.CHEST, "gift"),
                    admin("A tape of them sleeping (nearer each time)", ModItems.TAPE.get(), "tape"),
                    admin("They fought him (toggle)", Items.IRON_SWORD, "fought"),
                    admin("Sanity: sane", Items.GLOWSTONE_DUST, "sanity:100"),
                    admin("Sanity: hearing things", Items.ECHO_SHARD, "sanity:60"),
                    admin("Sanity: seeing things", Items.SPIDER_EYE, "sanity:35"),
                    admin("Sanity: gone", Items.FERMENTED_SPIDER_EYE, "sanity:5"),
                    admin("Villagers: not suspicious", Items.EMERALD, "v_sus:0"),
                    admin("Villagers: suspicious", Items.REDSTONE, "v_sus:40"),
                    admin("Villagers: sure they're his", Items.REDSTONE_BLOCK, "v_sus:80"),
                    admin("His villagers take them now", Items.IRON_SWORD, "v_take")));
            case "proxy" -> {
                List<Slot> all = new ArrayList<>(List.of(
                        Slot.use("Offer them the job (his mask, left behind them)", icon(ModItems.MASK.get()), "offer", "", true),
                        admin("Make them his proxy", ModItems.MASK.get(), "proxy_on"),
                        admin("No longer his proxy", Items.BARRIER, "proxy_off"),
                        Slot.open("Give them a quest...", icon(ModItems.JOURNAL.get()), "quests"),
                        admin("Their task: done", Items.LIME_DYE, "quest_done"),
                        admin("Their task: failed", Items.RED_DYE, "quest_fail"),
                        admin("Their task: called off", Items.GRAY_DYE, "quest_cancel")));
                list(s, all);
            }
            case "world" -> list(s, List.of(
                    admin("A page near them", Items.PAPER, "page_near"),
                    admin("Take the pages away", Items.BARRIER, "page_remove"),
                    admin("Pause the pages", Items.CLOCK, "page_pause"),
                    admin("Start the pages again", Items.LIME_DYE, "page_resume"),
                    admin("Their next trip has no door", Items.IRON_BARS, "lasttrip"),
                    admin("Ending: put on his tree", Items.DEAD_BUSH, "ending:PUT_ON_TREE"),
                    admin("Ending: becoming his", ModItems.MASK.get(), "ending:BECOMING_HIS"),
                    admin("Ending: kept", Items.CHAIN, "ending:KEPT"),
                    admin("Ending: set free", Items.FEATHER, "ending:SET_FREE"),
                    admin("Undo their ending", Items.CLOCK, "undo_ending"),
                    admin("Obsess over them", Items.ROSE_BUSH, "obsess"),
                    admin("Obsession: next step", Items.SPECTRAL_ARROW, "obsess_step"),
                    admin("Obsession: they give in", Items.POPPY, "obsess_givein"),
                    admin("Obsession: turns to a hunt", Items.WITHER_ROSE, "obsess_break"),
                    admin("Obsession: over", Items.BARRIER, "obsess_end")));
            default -> {
                s.add(Slot.use("Vanish / appear", PotionContents.createItemStack(Items.POTION, Potions.INVISIBILITY), "vanish", "", false));
                s.add(Slot.open("Go to someone / watch through their eyes...", icon(Items.ENDER_PEARL), "go"));
                s.add(Slot.open("Scares (and your face)", icon(Items.ECHO_SHARD), "scares"));
                s.add(Slot.use("Whisper to them...", icon(Items.WRITABLE_BOOK), "whisper", "", true));
                s.add(Slot.open("Hurt them...", icon(Items.SHEARS), "hurt"));
                s.add(Slot.open("What you think of them...", icon(Items.POPPY), "story"));
                s.add(Slot.open("Proxies and quests...", icon(ModItems.JOURNAL.get()), "proxy"));
                s.add(Slot.open("Pages and endings...", icon(Items.PAPER), "world"));
                s.add(Slot.use("Be yourself again", icon(Items.BARRIER), "leave", "", false));
            }
        }
        return s;
    }

    /** Anything from the admin panel, on whoever you're looking at ("action" or "action:arg"). */
    private static Slot admin(String name, Item icon, String action) {
        return Slot.use(name, icon(icon), "admin", action, true);
    }

    private static void list(List<Slot> s, List<Slot> all) {
        pageOf(s, all.size(), all::get);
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
                case "back" -> menu = switch (menu) {
                    case "cheese", "impale" -> "hurt";
                    case "quests" -> "proxy";
                    case "tp", "watch" -> "go";
                    default -> "main";
                };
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
