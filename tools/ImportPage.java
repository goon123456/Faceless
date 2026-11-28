import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayDeque;
import javax.imageio.ImageIO;

/**
 * Imports a page illustration (e.g. one made with an image generator) into the mod.
 * Cuts away the dark background around the torn paper so it is transparent, shrinks it,
 * and saves it as page_N.png where the page screen will pick it up automatically.
 *
 * Run from the project folder:
 *   java tools/ImportPage.java <image file> <page number 1-8>
 */
public class ImportPage {
    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            System.out.println("Usage: java tools/ImportPage.java <image file> <page number 1-8>");
            return;
        }
        BufferedImage src = ImageIO.read(new File(args[0]));
        int page = Integer.parseInt(args[1]);

        // Halve large images: keeps the pixel-art look and the jar small.
        int scale = src.getWidth() > 700 ? 2 : 1;
        int w = src.getWidth() / scale, h = src.getHeight() / scale;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                img.setRGB(x, y, 0xFF000000 | src.getRGB(x * scale + scale / 2, y * scale + scale / 2));

        // Flood-fill the dark background in from the borders and make it transparent.
        boolean[] seen = new boolean[w * h];
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        for (int x = 0; x < w; x++) { queue.add(new int[] {x, 0}); queue.add(new int[] {x, h - 1}); }
        for (int y = 0; y < h; y++) { queue.add(new int[] {0, y}); queue.add(new int[] {w - 1, y}); }
        int cleared = 0;
        while (!queue.isEmpty()) {
            int[] p = queue.poll();
            int x = p[0], y = p[1];
            if (x < 0 || y < 0 || x >= w || y >= h || seen[y * w + x]) continue;
            seen[y * w + x] = true;
            if (brightness(img.getRGB(x, y)) > 40) continue; // reached the paper
            img.setRGB(x, y, 0);
            cleared++;
            queue.add(new int[] {x + 1, y}); queue.add(new int[] {x - 1, y});
            queue.add(new int[] {x, y + 1}); queue.add(new int[] {x, y - 1});
        }

        File out = new File("src/main/resources/assets/faceless/textures/gui/pages/page_" + page + ".png");
        out.getParentFile().mkdirs();
        ImageIO.write(img, "png", out);
        System.out.printf("Saved %s (%dx%d, %d background pixels made transparent)%n", out.getPath(), w, h, cleared);
    }

    static int brightness(int rgb) {
        return Math.max((rgb >> 16) & 0xFF, Math.max((rgb >> 8) & 0xFF, rgb & 0xFF));
    }
}
