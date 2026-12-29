package mccontrol;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;

/** Text on pictures, in the game's own letters. ffmpeg often comes without its filter for text. */
final class Labels {
    private static final int LETTER = 8, SCALE = 2;
    /** Of the strip that a line of text needs. */
    static final int HEIGHT = LETTER * SCALE + 4;
    private static final int BLACK = 0xFF000000, WHITE = 0xFFFFFFFF;

    /** 16 by 16 letters in the order of ASCII. */
    private static boolean[][] letters;

    private Labels() {}

    /** Reads the letters, of the game itself and not of the server's resource pack. */
    static void load(Minecraft mc) throws IOException {
        if (letters != null)
            return;
        var file = mc.getVanillaPackResources().fullResources().getResource(
            PackType.CLIENT_RESOURCES,
            Identifier.withDefaultNamespace("textures/font/ascii.png")
        );
        try (
            var stream = file.get();
            var image = NativeImage.read(stream)
        ) {
            var pixels = new boolean[16 * LETTER][16 * LETTER];
            for (int y = 0; y < pixels.length; y++)
                for (int x = 0; x < pixels.length; x++)
                    pixels[y][x] = image.getPixel(x, y) >>> 24 != 0;
            letters = pixels;
        }
    }

    /** Fills a strip of the picture with a line of ASCII text. */
    static void write(NativeImage image, int left, int top, int width, String text) {
        image.fillRect(left, top, width, HEIGHT, BLACK);
        int x = left + 4;
        for (char letter : text.toCharArray()) {
            int row = letter / 16 * LETTER, column = letter % 16 * LETTER;
            int wide = 0;
            for (int dy = 0; dy < LETTER; dy++)
                for (int dx = 0; dx < LETTER; dx++)
                    if (letters[row + dy][column + dx]) {
                        wide = Math.max(wide, dx + 1);
                        if (x + (dx + 1) * SCALE <= left + width)
                            image.fillRect(
                                x + dx * SCALE,
                                top + 2 + dy * SCALE,
                                SCALE,
                                SCALE,
                                WHITE
                            );
                    }
            x += (letter == ' ' ? 4 : wide + 1) * SCALE;
        }
    }
}
