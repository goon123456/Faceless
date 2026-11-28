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
import net.minecraft.util.RandomSource;

/**
 * A torn, stained page held up to your face. The world keeps going while you read.
 *
 * If textures/gui/pages/page_N.png exists (N = 1..8) that illustration is shown as the whole page.
 * Otherwise the lore text is written onto the aged paper background.
 */
public class PageScreen extends Screen {
    private static final ResourceLocation PAPER = Faceless.id("textures/gui/page_paper.png");
    private static final ResourceLocation SCRIBBLE = Faceless.id("textures/gui/page_scribble.png");
    private static final int PAPER_W = 144, PAPER_H = 192;
    private static final int INK = 0xFF1E1916;
    private static final int LOVE_INK = 0xFF6A0E0E;

    private record Art(ResourceLocation location, int width, int height) {}

    private static final Map<Integer, Optional<Art>> ART_CACHE = new HashMap<>();

    private final int index;
    private final String text;
    private final RandomSource rand = RandomSource.create();
    private boolean opened;

    private final boolean love;
    /** A reply note: his words, no drawing and no page number. */
    private final boolean note;

    public PageScreen(int index) {
        this(index, false);
    }

    /** @param love a love letter: written in dark red on plain paper, no drawing. */
    public PageScreen(int index, boolean love) {
        super(Component.literal("Page"));
        this.index = index;
        this.love = love;
        this.note = false;
        String name = Minecraft.getInstance().player != null
                ? Minecraft.getInstance().player.getGameProfile().getName() : "you";
        this.text = love ? PageLore.loveText(index, name) : PageLore.text(index, name);
    }

    /** A note he wrote back to you: dark red ink on plain paper, no page number. */
    public PageScreen(String noteText) {
        super(Component.literal("Page"));
        this.index = -1;
        this.love = true;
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
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0xD0000000);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        boolean last = !love && PageLore.isScribbles(index);
        int shake = last ? 1 : 0; // the last page won't hold still
        int jx = shake == 0 ? 0 : rand.nextInt(3) - 1, jy = shake == 0 ? 0 : rand.nextInt(3) - 1;

        Art art = love ? null : art(index);
        boolean hasText = !text.isBlank();
        if (art != null && hasText && width >= height * 1.2f) {
            // Drawing on the left, the written page on the right.
            int gap = 10;
            float s = Math.min((height - 16f) / art.height(), (width / 2f - gap) / art.width());
            int aw = (int) (art.width() * s), ah = (int) (art.height() * s);
            float ps = Math.min((height - 16f) / PAPER_H, (width / 2f - gap) / PAPER_W);
            int pw = (int) (PAPER_W * ps);
            int total = aw + gap + pw;
            int ax = (width - total) / 2;
            g.blit(art.location(), ax + jx, (height - ah) / 2 + jy, aw, ah, 0f, 0f,
                    art.width(), art.height(), art.width(), art.height());
            drawWrittenPage(g, ax + aw + gap, ps);
        } else if (art != null) {
            drawFitted(g, art.location(), art.width(), art.height(), jx, jy);
        } else if (last) {
            drawFitted(g, SCRIBBLE, 128, 160, jx, jy);
        } else {
            float s = Math.min((height - 16f) / PAPER_H, (width - 16f) / PAPER_W);
            drawWrittenPage(g, (width - (int) (PAPER_W * s)) / 2, s);
        }

        // Faint static crawling over the page.
        StaticEffect.drawNoise(g, 0.05f + rand.nextFloat() * 0.05f + (last ? 0.1f : 0f));
    }

    private void drawFitted(GuiGraphics g, ResourceLocation tex, int texW, int texH, int jx, int jy) {
        float s = Math.min((height - 16f) / texH, (width - 16f) / texW);
        int pw = (int) (texW * s), ph = (int) (texH * s);
        g.blit(tex, (width - pw) / 2 + jx, (height - ph) / 2 + jy, pw, ph, 0f, 0f, texW, texH, texW, texH);
    }

    private void drawWrittenPage(GuiGraphics g, int x, float s) {
        int pw = (int) (PAPER_W * s), ph = (int) (PAPER_H * s);
        int y = (height - ph) / 2;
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
            g.drawString(font, line, jitter, ty, love ? LOVE_INK : INK, false);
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
