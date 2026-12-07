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
    /** The red at the edges of your sight: how strong it began, and when (it dies away from there). */
    private float flashFrom;
    private int flashAt = -1000;
    /** The last pull: when, and whether it got you off. */
    private int pullAt = -1000;
    private boolean pullFree;
    private String result = "";
    /** Off it and on the ground (the player's own age when they landed; -1000: not lately). */
    private static int landedAt = -1000;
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
        if (open != null && open.age > 100 && mc.player != null && mc.player.isAlive()) landedAt = mc.player.tickCount;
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
            flash(1f);
        }
    }

    private void flash(float much) {
        flashFrom = much;
        flashAt = age;
    }

    /** Pulling yourself along it, 0..1: a shove, held a moment, let go (0 when you aren't). */
    static float heave(float partial) {
        ImpaleScreen s = open;
        if (s == null) return 0f;
        return Ease.hump(s.age + partial - s.pullAt, 0f, 3f, 12f);
    }

    /** How open your eyes are, coming round on the branch: not all at once. A crack, shut; half, shut; then they stay open. */
    private static float lids(float t) {
        float open = 0.3f * Ease.hump(t, 96f, 104f, 113f) + 0.6f * Ease.hump(t, 116f, 126f, 136f) + Ease.smooth(Ease.span(t, 138f, 160f));
        return Mth.clamp(open, 0f, 1f);
    }

    /**
     * What it does to your head (your eyes are all you have up there): thrown forward when it goes in; hanging, swaying
     * a little, breathing badly; heaving on it when you pull, and slipping back when it doesn't give; and, if you get
     * off, hitting the ground.
     */
    public static void onCameraAngles(net.neoforged.neoforge.client.event.ViewportEvent.ComputeCameraAngles event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        float partial = (float) event.getPartialTick();
        float pitch = 0f, roll = 0f;
        float down = mc.player.tickCount + partial - landedAt;
        if (down >= 0f && down < 50f) {
            pitch += 26f * (float) Math.exp(-0.09f * down) + 5f * Ease.ring(down, 0.07f, 0.1f);
            roll += 11f * Ease.ring(down, 0.06f, 0.11f);
        }
        ImpaleScreen s = open;
        if (s != null && mc.screen == s) {
            float t = s.age + partial;
            float stab = t - 75f;
            if (stab > 0f) {
                pitch += 10f * Ease.ring(stab, 0.085f, 0.16f) + 4f * (float) Math.exp(-0.05f * stab);
                roll += 3.5f * Ease.ring(stab, 0.11f, 0.2f);
            }
            if (t > 95f) {
                float awake = lids(t);
                // hanging: never quite still, and every breath shows
                roll += awake * 1.7f * Ease.noise(t * 0.03f, 71);
                pitch += awake * (1.1f * Ease.noise(t * 0.025f, 72) + 0.7f * Mth.sin(t * 0.21f) * (0.6f + 0.4f * Mth.sin(t * 0.047f)));
            }
            float pull = t - s.pullAt;
            if (pull >= 0f && pull < 40f) {
                pitch -= 5f * Ease.hump(pull, 0f, 3f, 9f); // heaving up on it
                if (s.pullFree) {
                    pitch += 8f * Ease.ring(pull - 4f, 0.06f, 0.12f); // it gives: you drop, and swing
                    roll += 4f * Ease.ring(pull - 4f, 0.05f, 0.1f);
                } else {
                    pitch += 7f * Ease.ring(pull - 5f, 0.1f, 0.17f); // it doesn't: you slip back onto it
                    roll += 5f * Ease.ring(pull - 5f, 0.13f, 0.19f);
                }
            }
        }
        if (pitch == 0f && roll == 0f) return;
        event.setPitch(event.getPitch() + pitch);
        event.setRoll(event.getRoll() + roll);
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
        // black; then your eyes open again, a little at a time (the lids, top and bottom, and everything dim behind them)
        float lids = t < 95 ? 0f : lids(t);
        float dark = t < 20 ? Ease.smooth(t / 20f) : t < 95 ? 1f : 0.75f * (1f - lids) * (1f - lids);
        // (on the stake there's no getting off: a little while seeing where you are, and then it goes dark for good)
        if (way == com.faceless.death.ImpaleWay.STAKE && t > 215) dark = Math.max(dark, Mth.clamp((t - 215) / 60f, 0f, 1f));
        if (dark > 0f) g.fill(0, 0, w, h, ((int) (dark * 255) << 24));
        if (t >= 95 && lids < 1f) {
            int lid = (int) Math.ceil(h / 2f * (1f - lids));
            g.fill(0, 0, w, lid, 0xFF000000);
            g.fill(0, h - lid, w, h, 0xFF000000);
            // (soft-edged: a few thinner bands past the lid)
            for (int i = 0; i < 6; i++) {
                int a = (int) (200 * (1f - i / 6f)) << 24, band = Math.max(2, h / 60);
                g.fill(0, lid + i * band, w, lid + (i + 1) * band, a);
                g.fill(0, h - lid - (i + 1) * band, w, h - lid - i * band, a);
            }
        }
        // red at the edges when it goes in (and a little each time it tears)
        float flash = flashFrom * (float) Math.exp(-0.045f * (t - flashAt));
        if (flash > 0.02f) {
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
        // (where the line is drawn this frame, not where it was at the last tick: what you see is what counts)
        float n = needle(Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false));
        boolean free = Math.abs(n - mark) <= zone / 2;
        waiting = true;
        result = free ? "" : "it tears";
        pullAt = age;
        pullFree = free;
        if (!free) flash(0.6f);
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
