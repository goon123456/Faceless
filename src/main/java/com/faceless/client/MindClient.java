package com.faceless.client;

import com.faceless.entity.FacelessEntity;
import com.faceless.network.MindPayload;
import com.faceless.registry.ModEntities;
import com.faceless.registry.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/**
 * What being haunted does to you, that nobody else can see: the light stuttering when he's close; him, at the very edge
 * of what you can see, gone when you turn to look; the wrong names over your friends' heads; your own footsteps a
 * moment late behind you; the things you carry called something else. Each lasts a few seconds and then it's as if it
 * never happened.
 */
public final class MindClient {
    private MindClient() {}

    private static final RandomSource RAND = RandomSource.create();
    private static final int PUPPET_ID = -77013;
    private static final String[] WRONG_NAMES = {"behind you", "not them", "look at me", "who is this", "he sees you", "run"};
    private static final String[] WRONG_ITEMS = {"it isn't yours", "he's behind you", "don't turn around", "put it down", "he gave you this",
            "you won't need it", "look up"};
    private static int flicker, names, steps, items, fake;
    /** Ticks left of your controls being the wrong way round. */
    private static int inverted;

    public static void invert(int ticks) {
        inverted = ticks;
    }

    /** Forward is back, left is right. (Jumping and sneaking are left alone: it's disorienting, not a death sentence.) */
    public static void onMovementInput(net.neoforged.neoforge.client.event.MovementInputUpdateEvent event) {
        if (inverted <= 0) return;
        var in = event.getInput();
        in.forwardImpulse = -in.forwardImpulse;
        in.leftImpulse = -in.leftImpulse;
        boolean up = in.up, left = in.left;
        in.up = in.down;
        in.down = up;
        in.left = in.right;
        in.right = left;
    }
    private static String wrongName = "", wrongItem = "";
    private static FacelessEntity puppet;
    private static Vec3 lastPos;
    private static double walked;
    private static int stepIn = -1;

    public static void play(int kind, int ticks) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return;
        switch (kind) {
            case MindPayload.FLICKER -> {
                flicker = ticks;
                mc.level.playLocalSound(player.getX(), player.getY(), player.getZ(), SoundEvents.REDSTONE_TORCH_BURNOUT, SoundSource.AMBIENT, 0.25f, 0.6f, false);
            }
            case MindPayload.NAMES -> {
                names = ticks;
                wrongName = RAND.nextInt(3) == 0 ? player.getGameProfile().getName() : WRONG_NAMES[RAND.nextInt(WRONG_NAMES.length)];
            }
            case MindPayload.STEPS -> {
                steps = ticks;
                lastPos = player.position();
                walked = 0;
            }
            case MindPayload.ITEMS -> {
                items = ticks;
                wrongItem = WRONG_ITEMS[RAND.nextInt(WRONG_ITEMS.length)];
            }
            case MindPayload.FAKE_HIM -> showFake(mc, player, ticks);
            case MindPayload.REFLECTION -> WaterScares.reflection(ticks);
            case MindPayload.WATER_STEPS -> WaterScares.footsteps(ticks);
            case MindPayload.WELL -> Landmarks.well(ticks == 1);
            case MindPayload.TOWER -> Landmarks.below(ticks);
            case MindPayload.LEVEL -> Ambience.level(ticks);
            case MindPayload.MADNESS -> Hallucinations.madness(ticks);
            case MindPayload.HALLUCINATE -> Hallucinations.show(ticks);
            default -> { }
        }
    }

    /** He stands off to one side, as far round as you can see without turning your head. */
    private static void showFake(Minecraft mc, LocalPlayer player, int ticks) {
        if (FootageReplay.playing() || puppet != null) return;
        float yaw = player.getYRot() + (RAND.nextBoolean() ? 1 : -1) * (36f + RAND.nextFloat() * 10f); // (just inside the edge of the picture)
        double far = 16 + RAND.nextInt(12);
        Vec3 at = player.position().add(Vec3.directionFromRotation(0, yaw).scale(far));
        // the ground there: the first thing solid under open air, looking down from a little above your own height
        // (your side of the game doesn't keep a "ground under the leaves" map, so it's looked for by hand)
        net.minecraft.core.BlockPos.MutableBlockPos p = new net.minecraft.core.BlockPos.MutableBlockPos((int) Math.floor(at.x), player.getBlockY() + 7, (int) Math.floor(at.z));
        int y = Integer.MIN_VALUE;
        for (int i = 0; i < 16; i++, p.move(net.minecraft.core.Direction.DOWN)) {
            var below = mc.level.getBlockState(p.below());
            if (mc.level.getBlockState(p).getCollisionShape(mc.level, p).isEmpty() && !below.getCollisionShape(mc.level, p.below()).isEmpty()
                    && !below.is(net.minecraft.tags.BlockTags.LEAVES) && mc.level.getBlockState(p.above()).getCollisionShape(mc.level, p.above()).isEmpty()) {
                y = p.getY();
                break;
            }
        }
        if (y == Integer.MIN_VALUE) return;
        puppet = ModEntities.FACELESS.get().create(mc.level);
        if (puppet == null) return;
        puppet.setId(PUPPET_ID);
        puppet.setSilent(true);
        puppet.setNoGravity(true);
        float face = (float) Math.toDegrees(Math.atan2(-(player.getX() - at.x), player.getZ() - at.z));
        puppet.moveTo(at.x, y, at.z, face, 0f);
        puppet.setYHeadRot(face);
        puppet.setYBodyRot(face);
        puppet.setOldPosAndRot();
        mc.level.addEntity(puppet);
        fake = ticks;
    }

    private static void hideFake(Minecraft mc) {
        if (puppet != null && mc.level != null && puppet.level() == mc.level) mc.level.removeEntity(PUPPET_ID, Entity.RemovalReason.DISCARDED);
        puppet = null;
        fake = 0;
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.isPaused()) return;
        if (inverted > 0) inverted--;
        if (flicker > 0) flicker--;
        if (names > 0) names--;
        if (items > 0) items--;
        if (puppet != null) {
            // gone the moment you turn toward him (or after a while, or if the world's changed under him)
            Vec3 to = puppet.position().add(0, 2, 0).subtract(player.getEyePosition()).normalize();
            if (--fake <= 0 || puppet.level() != mc.level || player.getViewVector(1f).dot(to) > 0.9) hideFake(mc);
        }
        if (stepIn >= 0 && stepIn-- == 0) {
            Vec3 back = player.position().subtract(player.getViewVector(1f).multiply(1, 0, 1).normalize().scale(2.2));
            mc.level.playLocalSound(back.x, back.y, back.z, ModSounds.FOOTSTEP.get(), SoundSource.HOSTILE, 0.7f, 0.9f + RAND.nextFloat() * 0.2f, false);
        }
        if (steps > 0) {
            steps--;
            if (lastPos != null && player.onGround()) walked += player.position().subtract(lastPos).horizontalDistance();
            lastPos = player.position();
            if (walked > 1.7 && stepIn < 0) {
                walked = 0;
                stepIn = 6; // a moment late
            }
        }
    }

    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        puppet = null;
        Landmarks.onLoggingOut();
        Hallucinations.clear();
        ImpalePose.clear();
        Darkness.fromServer(false);
        Darkness.seesInDark(false);
        inverted = 0;
        flicker = names = steps = items = fake = 0;
        stepIn = -1;
    }

    /** Other people's names, wrong. */
    public static void onNameTag(RenderNameTagEvent event) {
        if (names > 0 && event.getEntity() instanceof Player other && other != Minecraft.getInstance().player) {
            event.setContent(Component.literal(wrongName));
        }
    }

    /** What you're holding, called something else. */
    public static void onTooltip(ItemTooltipEvent event) {
        if (items > 0 && !event.getToolTip().isEmpty() && event.getEntity() == Minecraft.getInstance().player) {
            event.getToolTip().set(0, Component.literal(wrongItem).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        }
    }

    /** The light, going. (A darkness over everything that comes and goes unevenly, like a bulb about to fail.) */
    public static void render(GuiGraphics g, DeltaTracker delta) {
        if (flicker <= 0) return;
        int phase = flicker % 11;
        float dark = phase < 2 ? 0.55f : phase == 4 ? 0.35f : phase == 7 || phase == 8 ? 0.6f : 0.08f;
        g.fill(0, 0, g.guiWidth(), g.guiHeight(), ((int) (dark * 255) << 24));
    }
}
