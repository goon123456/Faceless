package com.faceless.client;

import com.faceless.network.ImpalePayload;
import com.faceless.network.ImpaleTryPayload;
import com.faceless.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * Your side of the impaling (haunt/Impaling): after his face, black, and nothing else, no hotbar, nothing; something
 * dragged over the ground; the wet sound of the branch going in and red at the edges of your sight; then slowly you
 * see again, from up on the branch. Then the timing bar: a line sweeping back and forth, and a pale mark; press space
 * (or click) while the line's in it to pull yourself free. The mark is narrower, and the line faster, each try.
 */
public class ImpaleScreen extends Screen {
    private static final RandomSource RAND = RandomSource.create();
    private static ImpaleScreen open;
    private static boolean hidGui;
    /** The view they had, put back after (it's first person while it lasts). */
    private static net.minecraft.client.CameraType camera;

    private int age;
    /** The try under way: tries left (0: none yet), the mark's middle and width, when it began, whether it's been answered. */
    private int tries;
    private float zone, mark;
    private int tryStart;
    private boolean waiting = true;
    private float flash;
    private String result = "";
    /** How they're on it; how many branches are still through them (up in the crown, three). */
    private com.faceless.death.ImpaleWay way = com.faceless.death.ImpaleWay.CHEST;
    private int left = 1;

    private ImpaleScreen() {
        super(Component.empty());
    }

    /** From the server. */
    public static void handle(int phase, int tries, float zone, int way, int left) {
        Minecraft mc = Minecraft.getInstance();
        if (phase == ImpalePayload.START) {
            open = new ImpaleScreen();
            open.way = com.faceless.death.ImpaleWay.of(way);
            if (camera == null) camera = mc.options.getCameraType();
            mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
            if (!mc.options.hideGui) {
                mc.options.hideGui = true;
                hidGui = true;
            }
            mc.setScreen(open);
        } else if (phase == ImpalePayload.TRY) {
            if (open == null || mc.screen != open) {
                open = new ImpaleScreen();
                open.age = 200;
                mc.setScreen(open);
            }
            open.tries = tries;
            open.zone = zone;
            open.way = com.faceless.death.ImpaleWay.of(way);
            open.left = left;
            open.mark = 0.2f + RAND.nextFloat() * 0.6f;
            open.tryStart = open.age;
            open.waiting = false;
        } else {
            end();
        }
    }

    public static void end() {
        Minecraft mc = Minecraft.getInstance();
        if (hidGui) {
            mc.options.hideGui = false;
            hidGui = false;
        }
        if (camera != null) {
            mc.options.setCameraType(camera);
            camera = null;
        }
        if (open != null && mc.screen == open) mc.setScreen(null);
        open = null;
    }

    @Override
    public void tick() {
        age++;
        Minecraft mc = Minecraft.getInstance();
        if (!mc.options.getCameraType().isFirstPerson()) mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
        if (age == 25) mc.getSoundManager().play(SimpleSoundInstance.forUI(ModSounds.IMPALE_DRAG.get(), 1f, 1f));
        if (age == 75) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(ModSounds.IMPALE_STAB.get(), 1f, 1f));
            flash = 1f;
        }
        flash = Math.max(0f, flash - 0.025f);
    }

    /** The line's place on the bar, 0..1: a sweep back and forth, faster each try. */
    private float needle(float partial) {
        float t = (age - tryStart + partial) / 20f;
        float speed = 0.9f + (4 - Math.max(1, tries)) * 0.35f;
        float s = (t * speed) % 2f;
        return s < 1f ? s : 2f - s;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {
        // (no blur, no dimming: you see what's there)
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        int w = width, h = height;
        float t = age + partial;
        // black, then slowly back
        float dark = t < 20 ? t / 20f : t < 95 ? 1f : Mth.clamp(1f - (t - 95) / 60f, 0f, 1f);
        // (on the stake there's no getting off: a little while seeing where you are, and then it goes dark for good)
        if (way == com.faceless.death.ImpaleWay.STAKE && t > 215) dark = Math.max(dark, Mth.clamp((t - 215) / 60f, 0f, 1f));
        if (dark > 0f) g.fill(0, 0, w, h, ((int) (dark * 255) << 24));
        // red at the edges when it goes in (and a little each time it tears)
        if (flash > 0f) {
            int a = (int) (flash * 200);
            int edge = Math.max(20, w / 6);
            for (int i = 0; i < edge; i += 2) {
                int alpha = (int) (a * (1f - i / (float) edge));
                int c = (alpha << 24) | 0x8a0000;
                g.fill(i, 0, i + 2, h, c);
                g.fill(w - i - 2, 0, w - i, h, c);
                g.fill(0, i * h / w, w, i * h / w + 2, c);
                g.fill(0, h - i * h / w - 2, w, h - i * h / w, c);
            }
        }
        if (tries <= 0) return;
        // the bar
        int bw = Math.min(260, w - 40), bx = (w - bw) / 2, by = h - 60;
        g.drawCenteredString(font, Component.translatable("faceless.impale.pull"), w / 2, by - 30, 0xFFD8D0C8);
        g.drawCenteredString(font, Component.translatable("faceless.impale.hint"), w / 2, by - 18, 0xFF8A8078);
        if (left > 1) g.drawCenteredString(font, Component.translatable("faceless.impale.left", left), w / 2, by - 42, 0xFFB04040);
        g.fill(bx - 1, by - 1, bx + bw + 1, by + 11, 0xFF000000);
        g.fill(bx, by, bx + bw, by + 10, 0xFF2A0F0F);
        int z0 = bx + (int) ((mark - zone / 2) * bw), z1 = bx + (int) ((mark + zone / 2) * bw);
        g.fill(z0, by, z1, by + 10, 0xFFC9BFB0);
        if (!waiting) {
            int nx = bx + (int) (needle(partial) * bw);
            g.fill(nx - 1, by - 3, nx + 1, by + 13, 0xFFE02020);
        }
        // tries left: drops of blood
        for (int i = 0; i < tries; i++) g.fill(w / 2 - tries * 6 + i * 12, by + 16, w / 2 - tries * 6 + i * 12 + 6, by + 22, 0xFF9A0A0A);
        if (!result.isEmpty()) g.drawCenteredString(font, result, w / 2, by + 28, 0xFFB0A090);
    }

    private void pull() {
        if (tries <= 0 || waiting) return;
        float n = needle(0f);
        boolean free = Math.abs(n - mark) <= zone / 2;
        waiting = true;
        result = free ? "" : "it tears";
        if (!free) flash = 0.6f;
        PacketDistributor.sendToServer(new ImpaleTryPayload(free));
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE) {
            pull();
            return true;
        }
        return true; // (nothing else: not even escape, not even the change-view key: you're in your own eyes for this)
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        pull();
        return true;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

}
