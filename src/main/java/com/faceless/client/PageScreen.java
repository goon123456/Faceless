package com.faceless.client;

import com.faceless.Faceless;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/**
 * A torn, stained page held up to your face in both hands: it's brought up from below, it's never quite still (less
 * so if you're hurt or afraid), and it's lowered again when you're done. The world keeps going while you read, and
 * everyone near sees you stood there reading it (see PlayerPose).
 *
 * If textures/gui/pages/page_N.png exists (N = 1..8) that illustration is shown as the whole page.
 * Otherwise the lore text is written onto the aged paper background.
 */
public class PageScreen extends Screen {
    private static final ResourceLocation PAPER = Faceless.id("textures/gui/page_paper.png");
    private static final ResourceLocation SCRIBBLE = Faceless.id("textures/gui/page_scribble.png");
    private static final int PAPER_W = 144, PAPER_H = 192;
    private static final int INK = 0xFF1E1916;
    private static final int RED_INK = 0xFF6A0E0E;

    private record Art(ResourceLocation location, int width, int height) {}

    private static final Map<Integer, Optional<Art>> ART_CACHE = new HashMap<>();

    private final int index;
    private final String text;
    private final RandomSource rand = RandomSource.create();
    private boolean opened;
    /** Ticks it's been up; and when you started to put it down (-1: you haven't). */
    private int age, closing = -1;
    // where the paper is (all of it: the drawing too, if there's one beside the writing), worked out before it's drawn
    private int heldLeft, heldRight, heldTop, heldBottom;

    /** In his own hand: dark red ink on plain paper, no drawing (his replies). */
    private final boolean his;
    /** A reply note: his words, no drawing and no page number. */
    private final boolean note;

    public PageScreen(int index) {
        super(Component.literal("Page"));
        this.index = index;
        this.his = false;
        this.note = false;
        String name = Minecraft.getInstance().player != null
                ? Minecraft.getInstance().player.getGameProfile().getName() : "you";
        this.text = PageLore.text(index, name);
    }

    /** A note he wrote back to you: dark red ink on plain paper, no page number. */
    public PageScreen(String noteText) {
        super(Component.literal("Page"));
        this.index = -1;
        this.his = true;
        this.note = true;
        this.text = noteText;
    }

    /** Clears the custom art cache, e.g. after resource packs reload. */
    public static void clearArtCache() {
        ART_CACHE.clear();
    }

    @Nullable
    private static Art art(int index) {
        return ART_CACHE.computeIfAbsent(index, i -> {
            ResourceLocation loc = Faceless.id("textures/gui/pages/page_" + (i + 1) + ".png");
            Optional<Resource> res = Minecraft.getInstance().getResourceManager().getResource(loc);
            if (res.isEmpty()) return Optional.empty();
            try (InputStream in = res.get().open(); NativeImage image = NativeImage.read(in)) {
                return Optional.of(new Art(loc, image.getWidth(), image.getHeight()));
            } catch (Exception e) {
                Faceless.LOGGER.warn("Could not read page art {}", loc, e);
                return Optional.empty();
            }
        }).orElse(null);
    }

    @Override
    protected void init() {
        if (!opened && minecraft != null) {
            opened = true;
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 0.7f, 1.0f));
            if (minecraft.getConnection() != null) {
                net.neoforged.neoforge.network.PacketDistributor.sendToServer(new com.faceless.network.ReadingPayload(true));
            }
        }
    }

    @Override
    public void removed() {
        if (opened && minecraft != null && minecraft.getConnection() != null) {
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(new com.faceless.network.ReadingPayload(false));
        }
    }

    @Override
    public void tick() {
        age++;
        if (closing >= 0 && age - closing >= LOWER && minecraft != null) minecraft.setScreen(null);
    }

    /** Putting it down takes a moment. */
    @Override
    public void onClose() {
        if (closing < 0) closing = age;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, (int) (0xD0 * Mth.clamp(up(partialTick) * 1.5f, 0f, 1f)) << 24);
    }

    /** Ticks to bring it up, and to put it down. */
    private static final float RAISE = 9f, LOWER = 4f;

    /** 0 (out of sight below) .. 1 (up in front of you); a little past, and back, on the way up. */
    private float up(float partial) {
        float t = age + partial;
        float up = Ease.outBack(Ease.span(t, 0f, RAISE), 0.05f);
        if (closing >= 0) up *= 1f - Ease.in(Ease.span(t, closing, closing + LOWER));
        return up;
    }

    /** How much of the height the paper gets (the rest is your hands, under it), and where its middle is. */
    private float fitHeight() {
        return height * 0.8f;
    }

    private int middle() {
        return Math.round(height * 0.445f);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        boolean last = !his && PageLore.isScribbles(index);
        int shake = last ? 1 : 0; // the last page won't hold still
        int jx = shake == 0 ? 0 : rand.nextInt(3) - 1, jy = shake == 0 ? 0 : rand.nextInt(3) - 1;

        // held: brought up from below, breathing, and never quite still (worse if you're hurt, or afraid)
        float t = age + partialTick, up = up(partialTick);
        PlayerPose.State me = PlayerPose.state(minecraft == null ? null : minecraft.player);
        float unsteady = (me == null ? 0f : 0.9f * me.hurt(partialTick) + 0.5f * me.winded(partialTick)) + 0.7f * Heartbeat.fear() + (last ? 0.6f : 0f);
        float dx = 1.8f * Ease.noise(t * 0.03f, 5) + 0.9f * unsteady * Ease.shake(t * 1.3f, 6);
        float dy = (1f - up) * height + 1.5f * Mth.sin(t * 0.1f) + 0.9f * unsteady * Ease.shake(t * 1.5f, 8);
        float turn = 0.7f * Ease.noise(t * 0.025f, 7) + 0.5f * unsteady * Ease.shake(t * 1.1f, 9) - 6f * (1f - up);
        g.pose().pushPose();
        g.pose().translate(width / 2f + dx, height + dy, 0f);
        g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees(turn));
        g.pose().translate(-width / 2f, -height, 0f);

        Art art = his ? null : art(index);
        boolean hasText = !text.isBlank();
        float fit = fitHeight();
        int mid = middle();
        boolean both = art != null && hasText && width >= height * 1.2f;
        int gap = 10, ax = 0, aw = 0, ah = 0, textX = 0;
        float ps = 0f;
        if (both) {
            // Drawing on the left, the written page on the right.
            float s = Math.min(fit / art.height(), (width / 2f - gap) / art.width());
            aw = (int) (art.width() * s);
            ah = (int) (art.height() * s);
            ps = Math.min(fit / PAPER_H, (width / 2f - gap) / PAPER_W);
            int pw = (int) (PAPER_W * ps);
            ax = (width - (aw + gap + pw)) / 2;
            textX = ax + aw + gap;
            held(ax, textX + pw, mid - Math.max(ah, (int) (PAPER_H * ps)) / 2, mid + Math.max(ah, (int) (PAPER_H * ps)) / 2);
        } else if (art != null) {
            fitted(art.width(), art.height());
        } else if (last) {
            fitted(128, 160);
        } else {
            ps = Math.min(fit / PAPER_H, (width - 16f) / PAPER_W);
            textX = (width - (int) (PAPER_W * ps)) / 2;
            held(textX, textX + (int) (PAPER_W * ps), mid - (int) (PAPER_H * ps) / 2, mid + (int) (PAPER_H * ps) / 2);
        }

        // your hands first (the paper lies over your fingers), then what's in them
        drawHands(g, partialTick);
        g.pose().translate(0f, 0f, 400f);
        if (both) {
            g.blit(art.location(), ax + jx, mid - ah / 2 + jy, aw, ah, 0f, 0f, art.width(), art.height(), art.width(), art.height());
            drawWrittenPage(g, textX, ps);
        } else if (art != null) {
            drawFitted(g, art.location(), art.width(), art.height(), jx, jy);
        } else if (last) {
            drawFitted(g, SCRIBBLE, 128, 160, jx, jy);
        } else {
            drawWrittenPage(g, textX, ps);
        }
        g.flush();
        g.pose().popPose();

        // Faint static crawling over the page.
        StaticEffect.drawNoise(g, 0.05f + rand.nextFloat() * 0.05f + (last ? 0.1f : 0f));
    }

    private void held(int left, int right, int top, int bottom) {
        heldLeft = left;
        heldRight = right;
        heldTop = top;
        heldBottom = bottom;
    }

    private void fitted(int texW, int texH) {
        float s = Math.min(fitHeight() / texH, (width - 16f) / texW);
        int pw = (int) (texW * s), ph = (int) (texH * s);
        held((width - pw) / 2, (width + pw) / 2, middle() - ph / 2, middle() + ph / 2);
    }

    /**
     * Your own two arms, coming up from under the screen to the paper's bottom corners (the way the game shows you
     * holding a map): your skin, your sleeves.
     */
    private void drawHands(GuiGraphics g, float partial) {
        if (minecraft == null || minecraft.player == null || minecraft.player.isInvisible()) return;
        if (!(minecraft.getEntityRenderDispatcher().getRenderer(minecraft.player) instanceof net.minecraft.client.renderer.entity.player.PlayerRenderer renderer)) return;
        int w = heldRight - heldLeft, h = heldBottom - heldTop;
        // (a hand's a sixth of the paper's height across: about right for a sheet this size)
        float size = Math.max(h, w * 0.8f) * 0.17f * 4f;
        float y = heldBottom - h * 0.13f;
        float grip = Mth.sin((age + partial) * 0.07f) * 0.6f;
        g.flush();
        com.mojang.blaze3d.platform.Lighting.setupForEntityInInventory();
        for (int side = -1; side <= 1; side += 2) {
            boolean right = side > 0;
            com.mojang.blaze3d.vertex.PoseStack ps = g.pose();
            ps.pushPose();
            ps.translate(right ? heldRight - size * 0.02f : heldLeft + size * 0.02f, y, 150f);
            // (seen from behind, as you see your own: mirrored across, not turned inside out)
            ps.scale(-size, size, size);
            ps.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(180f + side * (17f + grip)));
            ps.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-24f));
            ps.mulPose(com.mojang.math.Axis.YP.rotationDegrees(side * 22f));
            // (the middle of the end of the hand at the corner; the game draws the arm from its shoulder)
            ps.translate(right ? 6f / 16f : -6f / 16f, -12f / 16f, 0f);
            if (right) renderer.renderRightHand(ps, g.bufferSource(), 0xF000F0, minecraft.player);
            else renderer.renderLeftHand(ps, g.bufferSource(), 0xF000F0, minecraft.player);
            ps.popPose();
        }
        g.flush();
        com.mojang.blaze3d.platform.Lighting.setupFor3DItems();
    }

    private void drawFitted(GuiGraphics g, ResourceLocation tex, int texW, int texH, int jx, int jy) {
        float s = Math.min(fitHeight() / texH, (width - 16f) / texW);
        int pw = (int) (texW * s), ph = (int) (texH * s);
        g.blit(tex, (width - pw) / 2 + jx, middle() - ph / 2 + jy, pw, ph, 0f, 0f, texW, texH, texW, texH);
    }

    private void drawWrittenPage(GuiGraphics g, int x, float s) {
        int pw = (int) (PAPER_W * s), ph = (int) (PAPER_H * s);
        int y = middle() - ph / 2;
        g.blit(PAPER, x, y, pw, ph, 0f, 0f, PAPER_W, PAPER_H, PAPER_W, PAPER_H);

        int left = x + (int) (20 * s), top = y + (int) (24 * s);
        int areaW = pw - (int) (40 * s), areaH = ph - (int) (48 * s);

        // Shrink the writing if a long page would run off the paper.
        float textScale = 1f;
        List<FormattedCharSequence> lines;
        while (true) {
            lines = font.split(Component.literal(text), (int) (areaW / textScale));
            if (lines.size() * (font.lineHeight + 1) * textScale <= areaH || textScale <= 0.55f) break;
            textScale -= 0.05f;
        }

        g.pose().pushPose();
        g.pose().translate(left, top, 0);
        g.pose().scale(textScale, textScale, 1f);
        long seed = index * 31L + 7;
        int ty = 0;
        for (FormattedCharSequence line : lines) {
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            int jitter = (int) (seed >>> 62) - 1; // handwriting never lines up
            g.drawString(font, line, jitter, ty, his ? RED_INK : INK, false);
            ty += font.lineHeight + 1;
        }
        g.pose().popPose();

        if (note) return;
        String footer = "- " + (index + 1) + " / " + PageLore.count() + " -";
        g.drawString(font, footer, x + (pw - font.width(footer)) / 2, y + ph - (int) (16 * s), INK, false);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        onClose();
        return true;
    }
}
