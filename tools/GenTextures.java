import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;
import javax.imageio.ImageIO;

/**
 * Generates Faceless placeholder textures.
 * Run from the project folder:  java tools/GenTextures.java
 */
public class GenTextures {
    static final Random R = new Random(1666);
    static final String OUT = "src/main/resources/assets/faceless/textures/";

    public static void main(String[] args) throws Exception {
        entity();
        if (args.length > 0 && args[0].equals("entity")) {
            System.out.println("Entity texture written.");
            return; // java tools/GenTextures.java entity  ->  only his skin
        }
        face();
        pageEntity();
        paper("gui/page_scribble.png", true); // fallback last page if pages/page_8.png is missing
        agedPaper();
        flashlight();
        // The flashlight item is a 3D model now; its textures come from tools/gen_assets.py.
        System.out.println("Textures written.");
    }

    // ---------------------------------------------------------------- entity skin (128x128)

    /** Colors one face of a model box; x, y are within that face (0..w-1, 0..h-1). */
    interface Face {
        int color(int x, int y, int w, int h);
    }

    static final int SUIT = 0x15151a, SKIN = 0xe2ddd6;

    /**
     * Paints a model box exactly where Minecraft looks for it: a w x h x d box at texture offset (u, v).
     * Faces: top, bottom, right, front, left, back.
     */
    static void box(BufferedImage img, int u, int v, int w, int h, int d,
                    Face top, Face bottom, Face right, Face front, Face left, Face back) {
        face(img, u + d, v, w, d, top);
        face(img, u + d + w, v, w, d, bottom);
        face(img, u, v + d, d, h, right);
        face(img, u + d, v + d, w, h, front);
        face(img, u + d + w, v + d, d, h, left);
        face(img, u + 2 * d + w, v + d, w, h, back);
    }

    static void face(BufferedImage img, int x0, int y0, int w, int h, Face f) {
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                img.setRGB(x0 + x, y0 + y, 0xFF000000 | (f.color(x, y, w, h) & 0xFFFFFF));
    }

    static int noisy(int rgb, int n) {
        return shift(rgb, ER.nextInt(n * 2 + 1) - n);
    }

    static final Random ER = new Random(777);

    /** Black wool suit: a faint weave, soft vertical folds, darker toward the bottom. */
    static Face suit() {
        return (x, y, w, h) -> {
            int fold = ((x * 7 + y / 5) % 5 == 0) ? 5 : 0;
            int dark = y > h - 2 ? -3 : 0;
            return noisy(shift(SUIT, fold + dark), 3);
        };
    }

    static Face skin(int base) {
        return (x, y, w, h) -> noisy(base, 4);
    }

    static Face solid(int rgb, int n) {
        return (x, y, w, h) -> noisy(rgb, n);
    }

    static void entity() throws Exception {
        BufferedImage img = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB);

        // Head 6x7x6 @ 0,0 (+ neck 2x1x2 @ 24,0). Pale and waxy. Where a face should be there is
        // only a faint shadow, as if something was there once.
        Face faceFront = (x, y, w, h) -> {
            double dx = x - 2.5, dy = y - 3.3;
            double hollow = 16 * Math.exp(-(dx * dx * 0.35 + dy * dy * 0.45));
            int c = shift(0xebe7e1, (int) -hollow);
            if ((x == 1 || x == 4) && y == 3) c = shift(c, -10);   // ghosts of eye sockets
            if ((x == 2 || x == 3) && y == 5) c = shift(c, -7);    // ghost of a mouth
            if (y == h - 1) c = shift(c, -12);                      // jaw shadow
            return noisy(c, 3);
        };
        box(img, 0, 0, 6, 7, 6, skin(0xd9d3cb), skin(0xc4bdb4), skin(0xdcd6ce), faceFront, skin(0xdcd6ce), skin(0xd2ccc4));
        box(img, 24, 0, 2, 1, 2, skin(0xbdb6ad), skin(0xbdb6ad), skin(0xc6bfb6), skin(0xc6bfb6), skin(0xc6bfb6), skin(0xc6bfb6));

        // Torso 7x18x3 @ 0,14. A white shirt down the middle (the tie hangs over it), suit at the sides.
        Face shirtFront = (x, y, w, h) -> {
            if (y >= h - 3) return noisy(shift(SUIT, -2), 2);          // trousers / belt
            boolean shirt = x >= 2 && x <= 4 || y == 0 && x >= 1 && x <= 5;
            if (!shirt) return suit().color(x, y, w, h);
            int c = 0xd8d8d5;
            if (x == 3 && y % 4 == 2) c = 0xb0b0ac;                    // buttons
            if ((x == 2 || x == 4) && y > 0) c = shift(c, -14);        // shadow under the jacket
            return noisy(c, 3);
        };
        Face torsoBack = (x, y, w, h) -> {
            int c = suit().color(x, y, w, h);
            if (y >= 2 && y <= 6 && x >= 1 && x <= 5) c = shift(c, -6); // where the tendrils come out
            if (x == 3) c = shift(c, 4);                                 // back seam
            return c;
        };
        box(img, 0, 14, 7, 18, 3, solid(0x1c1c22, 2), solid(0x101014, 2), suit(), shirtFront, suit(), torsoBack);

        // Jacket flaps 2x17x1 @ 24,6 and 36,6: lapels, stitching, a pocket and a button.
        Face jacket = (x, y, w, h) -> {
            int c = suit().color(x, y, w, h);
            if (y < 6 && x == w - 1) c = shift(0x24242c, 0);           // lapel edge
            if ((x == 0 || x == w - 1) && y % 2 == 0) c = 0x2a2a32;     // stitching
            if (y == 11 && x >= 1 && x <= 2) c = 0x26262d;              // pocket
            if (y == 9 && x == w - 1) c = 0x050506;                     // button
            return noisy(c, 2);
        };
        for (int u : new int[] {24, 36}) box(img, u, 6, 2, 17, 1, suit(), suit(), suit(), jacket, suit(), suit());

        // Tie 1x8x1 @ 48,6: deep red, the knot darker.
        Face tie = (x, y, w, h) -> noisy(y == 0 ? 0x4a0709 : y == h - 1 ? 0x5a0a0c : 0x6d0d10, 3);
        box(img, 48, 6, 1, 8, 1, tie, tie, tie, tie, tie, tie);

        // Upper arms 2x15x2 @ 0,36 / 8,36; forearms 2x14x2 @ 16,36 / 24,36 (drawn shorter now: 12 and 10 long).
        Face sleeve = (x, y, w, h) -> {
            int c = suit().color(x, y, w, h);
            if (y >= h - 2) c = shift(c, 4); // crease at the elbow
            return c;
        };
        Face cuff = (x, y, w, h) -> y >= h - 2 ? noisy(0xcfcfcb, 3) : suit().color(x, y, w, h);
        for (int u : new int[] {0, 8}) box(img, u, 36, 2, 15, 2, suit(), suit(), sleeve, sleeve, sleeve, sleeve);
        for (int u : new int[] {16, 24}) box(img, u, 36, 2, 14, 2, suit(), skin(0xc9c2b9), cuff, cuff, cuff, cuff);

        // Hands 3x4x1 @ 32,36 / 40,36 (the knuckles a shade darker), and finger joints 1x3x1 @ 48,36 (base) and 52,36 (tip).
        Face hand = (x, y, w, h) -> noisy(y == h - 1 ? 0xc3bcb3 : y == 0 ? 0xd2ccc3 : 0xcbc4bb, 3);
        for (int u : new int[] {32, 40}) box(img, u, 36, 3, 4, 1, hand, hand, hand, hand, hand, hand);
        Face fingerBase = (x, y, w, h) -> noisy(y == h - 1 ? 0xbfb8af : 0xcbc4bb, 3);
        Face fingerTip = (x, y, w, h) -> noisy(y == h - 1 ? 0xa8a199 : 0xc6bfb6, 3); // nails, a little grey
        box(img, 48, 36, 1, 3, 1, fingerBase, fingerBase, fingerBase, fingerBase, fingerBase, fingerBase);
        box(img, 52, 36, 1, 3, 1, fingerTip, fingerTip, fingerTip, fingerTip, fingerTip, fingerTip);

        // Thighs and shins 3x14x3 @ 0/12,56 and 24/36,56: pressed trousers with a crease down the front.
        Face trouser = (x, y, w, h) -> {
            int c = suit().color(x, y, w, h);
            if (x == 1) c = shift(c, 5);
            return c;
        };
        Face trouserLow = (x, y, w, h) -> {
            int c = trouser.color(x, y, w, h);
            if (y >= h - 2) c = shift(c, -4);
            return c;
        };
        for (int u : new int[] {0, 12}) box(img, u, 56, 3, 14, 3, suit(), suit(), suit(), trouser, suit(), suit());
        for (int u : new int[] {24, 36}) box(img, u, 56, 3, 14, 3, suit(), suit(), trouserLow, trouserLow, trouserLow, trouserLow);

        // Shoes 3x2x5 @ 48,56: black, polished, a dull shine on the toe.
        Face shoeTop = (x, y, w, h) -> noisy(y <= 1 ? 0x24242a : 0x0b0b0d, 2);
        Face shoe = solid(0x08080a, 2);
        box(img, 48, 56, 3, 2, 5, shoeTop, solid(0x030304, 1), shoe, solid(0x18181c, 2), shoe, shoe);

        // Tendril segment 2x2x4 @ 64,0: pure black, wet-looking.
        Face tendril = (x, y, w, h) -> (x + y * 3) % 7 == 0 ? noisy(0x23232b, 3) : noisy(0x060607, 2);
        box(img, 64, 0, 2, 2, 4, tendril, tendril, tendril, tendril, tendril, tendril);

        // The long forearms below his second elbow, 2x9x2 @ 56,36 / 64,36: the sleeve, then the white cuff at the wrist.
        // (Painted last, so everything above keeps exactly the same grain.)
        for (int u : new int[] {56, 64}) box(img, u, 36, 2, 9, 2, suit(), skin(0xc9c2b9), cuff, cuff, cuff, cuff);

        // The jacket's tails 3.5x9x0.6 (drawn 4x9x1) @ 80,0 / 92,0: suit, the hem stitched, a vent seam at the inner edge.
        Face tail = (x, y, w, h) -> {
            int c = suit().color(x, y, w, h);
            if (y == h - 1) c = 0x2a2a32;          // hem
            if (y == 0) c = shift(c, -5);          // shadow under the belt line
            return noisy(c, 2);
        };
        box(img, 80, 0, 4, 9, 1, suit(), suit(), suit(), tail, suit(), tail);
        box(img, 92, 0, 4, 9, 1, suit(), suit(), suit(), tail, suit(), tail);
        // Shirt collar 1x2x1 @ 100,0: white, a fold shadow at the bottom.
        Face collar = (x, y, w, h) -> noisy(y == h - 1 ? 0xb9b9b5 : 0xdcdcd8, 3);
        box(img, 100, 0, 1, 2, 1, collar, collar, collar, collar, collar, collar);
        // Padded shoulders 3x2x3 @ 100,6 / 100,12: suit, a seam round the shoulder.
        Face pad = (x, y, w, h) -> {
            int c = suit().color(x, y, w, h);
            if (y == h - 1) c = 0x26262e;
            return noisy(c, 2);
        };
        for (int v : new int[] {6, 12}) box(img, 100, v, 3, 2, 3, solid(0x1d1d24, 2), suit(), pad, pad, pad, pad);
        // A white pocket square in the breast pocket of his left lapel (the flap at 36,6: its front face starts at 37,7).
        for (int x = 0; x < 2; x++) img.setRGB(37 + x, 7 + 4, 0xFF000000 | noisy(0xd6d6d2, 3));
        img.setRGB(37, 7 + 3, 0xFF000000 | noisy(0xcfcfcb, 3));

        write(img, "entity/faceless.png");
    }

    // ---------------------------------------------------------------- jumpscare face (128x128)

    static void face() throws Exception {
        int s = 128;
        BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, s, s);

        // Long, pale, blank head lit from above.
        Ellipse2D head = new Ellipse2D.Double(26, 4, 76, 122);
        g.setPaint(new RadialGradientPaint(64f, 46f, 70f, new float[] {0f, 0.55f, 1f},
                new Color[] {new Color(0xF2EEE8), new Color(0xCFC8BF), new Color(0x3A3632)}));
        g.fill(head);

        // Hollows where a face should be. Almost not there.
        g.setPaint(new RadialGradientPaint(50f, 56f, 11f, new float[] {0f, 1f},
                new Color[] {new Color(120, 110, 100, 90), new Color(0, 0, 0, 0)}));
        g.fillOval(38, 44, 24, 24);
        g.setPaint(new RadialGradientPaint(78f, 56f, 11f, new float[] {0f, 1f},
                new Color[] {new Color(120, 110, 100, 90), new Color(0, 0, 0, 0)}));
        g.fillOval(66, 44, 24, 24);
        g.setPaint(new RadialGradientPaint(64f, 92f, 14f, new float[] {0f, 1f},
                new Color[] {new Color(90, 80, 72, 70), new Color(0, 0, 0, 0)}));
        g.fillOval(48, 84, 32, 16);

        // Collar and suit at the bottom.
        g.setPaint(new GradientPaint(0, 110, new Color(0, 0, 0, 0), 0, 128, Color.BLACK));
        g.fillRect(0, 100, s, 28);
        g.dispose();

        // Film grain + vertical smear.
        for (int y = 0; y < s; y++) {
            for (int x = 0; x < s; x++) {
                int c = img.getRGB(x, y);
                int n = (int) (R.nextGaussian() * 14);
                int smear = (x % 17 == 0 && R.nextInt(3) == 0) ? -25 : 0;
                img.setRGB(x, y, shift(c, n + smear));
            }
        }
        write(img, "misc/jumpscare_face.png");
    }

    // ---------------------------------------------------------------- pages

    /** The little sheet nailed to the bark (32x32, transparent outside the paper). */
    static void pageEntity() throws Exception {
        BufferedImage img = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        for (int y = 2; y < 31; y++) {
            for (int x = 4; x < 28; x++) {
                boolean torn = (y == 2 || y == 30 || x == 4 || x == 27) && R.nextInt(3) == 0;
                if (torn) continue;
                int base = 0xd8d1bf - (y > 24 ? 0x0a0a0a : 0);
                img.setRGB(x, y, shift(0xFF000000 | base, R.nextInt(13) - 6));
            }
        }
        for (int y = 6; y < 27; y += 3) {          // scrawled lines
            int len = 8 + R.nextInt(14);
            for (int x = 7; x < Math.min(25, 7 + len); x++)
                if (R.nextInt(5) != 0) img.setRGB(x, y, 0xFF3a3330);
        }
        img.setRGB(15, 3, 0xFF5a5a60);              // the nail
        img.setRGB(16, 3, 0xFF3a3a40);
        write(img, "entity/page.png");
    }

    /** Aged paper for the reading screen; the last one is covered in frantic scribbles. */
    static void paper(String path, boolean scribbles) throws Exception {
        int w = 128, h = 160;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                // Ragged, torn edges.
                int edge = Math.min(Math.min(x, w - 1 - x), Math.min(y, h - 1 - y));
                if (edge < 2 && R.nextInt(edge + 2) == 0) continue;
                double vign = Math.hypot((x - w / 2.0) / w, (y - h / 2.0) / h);
                int shade = (int) (vign * 70) + R.nextInt(9);
                img.setRGB(x, y, shift(0xFFdcd3bc, -shade));
            }
        }
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        // Stains and a dirty thumbprint.
        for (int i = 0; i < 5; i++) {
            int sx = R.nextInt(w), sy = R.nextInt(h), sr = 6 + R.nextInt(16);
            g.setPaint(new RadialGradientPaint(sx, sy, sr, new float[] {0f, 0.8f, 1f},
                    new Color[] {new Color(110, 85, 50, 40), new Color(110, 85, 50, 18), new Color(0, 0, 0, 0)}));
            g.fillOval(sx - sr, sy - sr, sr * 2, sr * 2);
        }
        // Nail hole at the top.
        g.setColor(new Color(40, 35, 30, 220));
        g.fillOval(w / 2 - 2, 4, 4, 4);

        if (scribbles) {
            g.setStroke(new java.awt.BasicStroke(1.1f));
            // Trees.
            for (int i = 0; i < 7; i++) {
                int tx = 8 + R.nextInt(w - 16);
                g.setColor(new Color(40, 34, 30, 120 + R.nextInt(100)));
                for (int k = 0; k < 3; k++) g.drawLine(tx + R.nextInt(3), 150, tx + R.nextInt(5) - 2, 20 + R.nextInt(30));
            }
            // Him: tall, thin, no face. Drawn over and over.
            g.setColor(new Color(20, 16, 14, 230));
            g.setStroke(new java.awt.BasicStroke(1.6f));
            for (int k = 0; k < 6; k++) {
                int j = R.nextInt(3) - 1;
                g.drawOval(56 + j, 30 + j, 16, 20);                     // blank head
                g.drawLine(64 + j, 50, 63 + j, 105);                    // body
                g.drawLine(63, 56, 40 + j, 110);                        // arms too long
                g.drawLine(65, 56, 88 + j, 110);
                g.drawLine(63, 105, 54 + j, 150);                       // legs
                g.drawLine(64, 105, 74 + j, 150);
                g.drawLine(64, 58, 30 + R.nextInt(10), 30 + R.nextInt(20)); // tendrils
                g.drawLine(64, 58, 90 + R.nextInt(10), 28 + R.nextInt(20));
            }
            // Frantic writing.
            g.setFont(new java.awt.Font(java.awt.Font.SERIF, java.awt.Font.BOLD, 11));
            String[] words = {"NO", "NO NO", "DONT LOOK", "NO FACE", "HE SEES", "NO", "LEAVE"};
            for (int i = 0; i < 14; i++) {
                Graphics2D gg = (Graphics2D) g.create();
                gg.translate(6 + R.nextInt(w - 40), 14 + R.nextInt(h - 24));
                gg.rotate((R.nextDouble() - 0.5) * 0.9);
                gg.setColor(new Color(25, 18, 16, 140 + R.nextInt(110)));
                gg.drawString(words[R.nextInt(words.length)], 0, 0);
                gg.dispose();
            }
        } else {
            // Faint ruled lines.
            g.setColor(new Color(120, 130, 150, 45));
            for (int y = 22; y < h - 14; y += 10) g.drawLine(10, y, w - 10, y);
        }
        g.dispose();
        write(img, path);
    }

    /**
     * Background for the written pages (144x192), styled after the hand-drawn last page:
     * torn edges, tape, nail holes, fold creases, stains and bloody scratches.
     */
    static void agedPaper() throws Exception {
        int w = 144, h = 192;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);

        // Torn outline: a random walk inset for every row and column.
        int[] left = walk(h, 2, 9), right = walk(h, 2, 9), top = walk(w, 3, 9), bottom = walk(w, 2, 10);
        boolean[][] inside = new boolean[w][h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                inside[x][y] = x >= left[y] && x < w - right[y] && y >= top[x] && y < h - bottom[x];

        double p1 = R.nextDouble() * 10, p2 = R.nextDouble() * 10;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (!inside[x][y]) continue;
                // Distance to the torn edge, for the dirty, burnt rim.
                int edge = Math.min(Math.min(x - left[y], w - right[y] - 1 - x), Math.min(y - top[x], h - bottom[x] - 1 - y));
                double mottle = Math.sin(x * 0.09 + p1) * Math.cos(y * 0.07 + p2) * 9
                        + Math.sin((x + y) * 0.21 + p2) * 4;
                int dark = (int) mottle + R.nextInt(11)
                        + (edge < 1 ? 70 : edge < 3 ? 38 : edge < 6 ? 16 : 0);
                img.setRGB(x, y, shift(0xFFd8ceb8, -dark));
            }
        }

        Graphics2D g = img.createGraphics(); // no antialiasing: hard pixel edges like the drawn page
        // Water / grime stains.
        for (int i = 0; i < 7; i++) {
            int sx = R.nextInt(w), sy = R.nextInt(h), sr = 8 + R.nextInt(22);
            g.setPaint(new RadialGradientPaint(sx, sy, sr, new float[] {0f, 0.75f, 0.9f, 1f},
                    new Color[] {new Color(120, 95, 60, 26), new Color(120, 95, 60, 14),
                            new Color(90, 65, 40, 40), new Color(0, 0, 0, 0)}));
            g.fillOval(sx - sr, sy - sr, sr * 2, sr * 2);
        }
        // Fold creases: one down the middle, two across.
        crease(g, true, w / 2 + R.nextInt(5) - 2, h);
        crease(g, false, h / 3 + R.nextInt(5), w);
        crease(g, false, 2 * h / 3 + R.nextInt(5), w);
        // Nail holes with rust running down.
        nailHole(g, 12 + R.nextInt(4), 13 + R.nextInt(4));
        nailHole(g, w - 16 - R.nextInt(4), h - 18 - R.nextInt(4));
        // Bloody scratches in the corners.
        scratch(g, w - 30, 14, 3);
        scratch(g, w - 26, h - 46, 3);
        scratch(g, 14, h - 30, 2);
        g.dispose();

        // Clear anything drawn outside the torn outline.
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                if (!inside[x][y]) img.setRGB(x, y, 0);

        // Tape across the top edge, drawn last so it overhangs the tear.
        Graphics2D t = img.createGraphics();
        int tw = 34, tx = w / 2 - tw / 2 + R.nextInt(7) - 3;
        for (int y = 0; y < 13; y++) {
            for (int x = tx; x < tx + tw; x++) {
                boolean border = y == 0 || y == 12 || x == tx || x == tx + tw - 1;
                if (border && R.nextInt(3) == 0) continue;
                int c = shift(0xFFc2a878, -(R.nextInt(12) + (border ? 25 : 0)));
                int under = img.getRGB(x, y);
                img.setRGB(x, y, (under >>> 24) == 0 ? (0xE0000000 | (c & 0xFFFFFF)) : blend(under, c, 0.75));
            }
        }
        t.dispose();
        write(img, "gui/page_paper.png");
    }

    /** Full-screen darkness with a soft round hole in the middle: the edge of the flashlight beam. */
    static void flashlight() throws Exception {
        int s = 256;
        BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < s; y++) {
            for (int x = 0; x < s; x++) {
                // Slightly wider than tall, since screens are.
                double dx = (x - s / 2.0) / (s / 2.0), dy = (y - s / 2.0) / (s / 2.0) * 1.25;
                double r = Math.sqrt(dx * dx + dy * dy);
                double t = Math.max(0, Math.min(1, (r - 0.28) / 0.55));
                t = t * t * (3 - 2 * t); // smoothstep
                int a = (int) (t * 255);
                img.setRGB(x, y, a << 24);
            }
        }
        write(img, "misc/flashlight.png");
    }

    /**
     * 16x16 held-item sprite: an old metal flashlight held diagonally like a tool,
     * handle bottom-left, head top-right. The lit version has a glowing lens.
     */
    static void flashlightItem(boolean on) throws Exception {
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        Random r = new Random(77); // same scratches on both versions
        // Handle: a 3-pixel-wide diagonal from (2,13) up to (9,6).
        for (int i = 0; i <= 7; i++) {
            int x = 2 + i, y = 13 - i;
            px(img, x, y, shade(0x3a3d42, r));          // body
            px(img, x + 1, y, shade(0x55595f, r));      // highlight edge
            px(img, x, y - 1, shade(0x2a2c30, r));      // shadow edge
            if (i % 3 == 1) px(img, x + 1, y, 0x6c7178); // grip ridges
        }
        px(img, 2, 14, 0x1e2024);
        px(img, 1, 14, 0x1e2024);                       // tail cap
        // Switch.
        px(img, 6, 9, 0x8a2a22);
        // Head: a wider block from (9,3) to (13,7), facing up-right.
        int[][] head = {{10, 5}, {11, 5}, {11, 4}, {12, 4}, {10, 6}, {9, 6}, {12, 3}, {11, 6}, {12, 5}, {13, 4}, {10, 4}, {11, 3}};
        for (int[] p : head) px(img, p[0], p[1], shade(0x4a4e55, r));
        px(img, 9, 5, 0x2a2c30);
        px(img, 10, 7, 0x2a2c30);
        // Lens rim and lens at the top-right corner.
        int lens = on ? 0xFFF6C8 : 0x8c8a70;
        int rim = on ? 0xE8D070 : 0x6a6c72;
        px(img, 12, 2, rim); px(img, 13, 3, rim); px(img, 14, 4, rim); px(img, 11, 2, rim); px(img, 14, 5, rim);
        px(img, 13, 2, lens); px(img, 14, 3, lens); px(img, 13, 1, on ? 0xFFFFFF : rim); px(img, 15, 3, on ? 0xFFFFFF : rim);
        if (on) {
            // A little glow spilling past the lens.
            img.setRGB(14, 1, 0x90FFF6C8);
            img.setRGB(15, 2, 0x90FFF6C8);
            img.setRGB(15, 1, 0x60FFFFFF);
            img.setRGB(14, 0, 0x50FFF6C8);
            img.setRGB(15, 0, 0x40FFFFFF);
        }
        write(img, on ? "item/flashlight_on.png" : "item/flashlight.png");
    }

    static int shade(int rgb, Random r) {
        return shift(0xFF000000 | rgb, r.nextInt(9) - 4) & 0xFFFFFF;
    }

    static int[] walk(int n, int min, int max) {
        int[] out = new int[n];
        int v = (min + max) / 2;
        for (int i = 0; i < n; i++) {
            v = Math.max(min, Math.min(max, v + R.nextInt(3) - 1 + (R.nextInt(14) == 0 ? (R.nextBoolean() ? 3 : -3) : 0)));
            out[i] = v;
        }
        return out;
    }

    static void crease(Graphics2D g, boolean vertical, int at, int length) {
        int wobble = 0;
        for (int i = 0; i < length; i++) {
            if (R.nextInt(9) == 0) wobble = Math.max(-1, Math.min(1, wobble + R.nextInt(3) - 1));
            int a = at + wobble;
            g.setColor(new Color(70, 55, 40, 45 + R.nextInt(25)));
            if (vertical) g.fillRect(a, i, 1, 1); else g.fillRect(i, a, 1, 1);
            g.setColor(new Color(255, 250, 235, 40));
            if (vertical) g.fillRect(a + 1, i, 1, 1); else g.fillRect(i, a + 1, 1, 1);
        }
    }

    static void nailHole(Graphics2D g, int x, int y) {
        g.setColor(new Color(120, 60, 30, 90));
        g.fillRect(x, y + 2, 2, 6 + R.nextInt(6)); // rust streak
        g.setColor(new Color(60, 40, 30, 200));
        g.fillOval(x - 2, y - 2, 6, 6);
        g.setColor(new Color(15, 10, 8, 255));
        g.fillOval(x - 1, y - 1, 4, 4);
    }

    static void scratch(Graphics2D g, int x, int y, int strokes) {
        for (int s = 0; s < strokes; s++) {
            int ox = x + s * 4, len = 10 + R.nextInt(8);
            g.setColor(new Color(105 + R.nextInt(30), 28, 18, 150 + R.nextInt(60)));
            for (int i = 0; i < len; i++) g.fillRect(ox + i / 2, y + i, 2, 1);
            if (R.nextBoolean()) g.fillRect(ox + len / 2, y + len, 1, 3 + R.nextInt(4)); // drip
        }
    }

    static int blend(int a, int b, double t) {
        int r = (int) (((a >> 16) & 0xFF) * (1 - t) + ((b >> 16) & 0xFF) * t);
        int gg = (int) (((a >> 8) & 0xFF) * (1 - t) + ((b >> 8) & 0xFF) * t);
        int bl = (int) ((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
        return 0xFF000000 | (r << 16) | (gg << 8) | bl;
    }

    // ---------------------------------------------------------------- helpers

    static void rect(BufferedImage img, int x, int y, int w, int h, int rgb, int noise) {
        for (int j = y; j < y + h; j++)
            for (int i = x; i < x + w; i++)
                img.setRGB(i, j, shift(0xFF000000 | rgb, noise == 0 ? 0 : R.nextInt(noise * 2 + 1) - noise));
    }

    static void px(BufferedImage img, int x, int y, int rgb) {
        img.setRGB(x, y, 0xFF000000 | rgb);
    }

    static int shift(int argb, int d) {
        int a = (argb >>> 24) & 0xFF;
        int r = clamp(((argb >> 16) & 0xFF) + d), gg = clamp(((argb >> 8) & 0xFF) + d), b = clamp((argb & 0xFF) + d);
        return (a << 24) | (r << 16) | (gg << 8) | b;
    }

    static int clamp(int v) {
        return Math.max(0, Math.min(255, v));
    }

    static void write(BufferedImage img, String path) throws Exception {
        File f = new File(OUT + path);
        f.getParentFile().mkdirs();
        ImageIO.write(img, "png", f);
    }
}
