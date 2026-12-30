package mccontrol;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;

/** Text on pictures, in the game's own letters. ffmpeg often comes without its filter for text. */
final class Labels {
    private static final int LETTER = 8, SCALE = 2;
    /** Of the strip that a line of text needs on a part of a picture. */
    static final int HEIGHT = height(SCALE);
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

    /** A line of text. If it is too long for its strip, `text` is cut and `end` stays. */
    record Line(String text, String end) {
        Line(String text) {
            this(text, "");
        }
    }

    /** Whether it has only letters that there are here. */
    static boolean canWrite(String text) {
        return text.codePoints().allMatch(Labels::isAscii);
    }

    private static boolean isAscii(int letter) {
        return letter >= ' ' && letter <= '~';
    }

    private static String ascii(String text) {
        return text.codePoints()
            .map(letter -> isAscii(letter) ? letter : '?')
            .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
            .toString();
    }

    /** Fills a strip of the picture with a line of text. */
    static void write(NativeImage image, int left, int top, int width, Line line) {
        write(image, left, top, width, SCALE, line);
    }

    private static void write(
        NativeImage image,
        int left,
        int top,
        int width,
        int scale,
        Line line
    ) {
        image.fillRect(left, top, width, height(scale), BLACK);
        int x = left + 2 * scale;
        for (char letter : fit(line, width / scale - 2).toCharArray()) {
            int row = letter / 16 * LETTER, column = letter % 16 * LETTER;
            for (int dy = 0; dy < LETTER; dy++)
                for (int dx = 0; dx < LETTER; dx++)
                    if (letters[row + dy][column + dx])
                        image.fillRect(x + dx * scale, top + (1 + dy) * scale, scale, scale, WHITE);
            x += width(letter) * scale;
        }
    }

    private static int height(int scale) {
        return (LETTER + 2) * scale;
    }

    /** What fits into so many pixels of the letters. */
    private static String fit(Line line, int room) {
        String text = ascii(start(line.text, room)), end = ascii(start(line.end, room));
        if (width(text + end) <= room)
            return text + end;
        if (width("..." + end) > room) {
            text += end;
            end = "";
        }
        int left = room - width("..." + end), length = 0;
        while (length < text.length() && (left -= width(text.charAt(length))) >= 0)
            length++;
        return text.substring(0, length) + "..." + end;
    }

    /** Enough of a text to see that it doesn't fit, as each letter takes a pixel or more. Servers send long names. */
    private static String start(String text, int room) {
        // Some letters are two characters long.
        return text.substring(0, Math.min(text.length(), 2 * (room + 1)));
    }

    private static int width(String text) {
        return text.chars().map(Labels::width).sum();
    }

    /** With the gap to the next one. */
    private static int width(int letter) {
        if (letter == ' ')
            return 4;
        int row = letter / 16 * LETTER, column = letter % 16 * LETTER;
        int wide = 0;
        for (int dy = 0; dy < LETTER; dy++)
            for (int dx = wide; dx < LETTER; dx++)
                if (letters[row + dy][column + dx])
                    wide = dx + 1;
        return wide + 1;
    }

    // Lines over a whole picture. Their letters grow with it, so that they stay readable when it is shown smaller.

    private static int scaleFor(int width) {
        return Math.max(1, width / 640);
    }

    /** What so many lines add to a picture of this width. It is always even, which films need. */
    static int heightOver(int width, int lines) {
        return lines * height(scaleFor(width));
    }

    /** The picture with lines of text over it, never on it. Closes the one that it gets. */
    static NativeImage over(NativeImage picture, Line... lines) {
        try (picture) {
            int width = picture.getWidth(), scale = scaleFor(width);
            int strip = heightOver(width, lines.length);
            var result = new NativeImage(width, strip + picture.getHeight(), false);
            for (int i = 0; i < lines.length; i++)
                write(result, 0, i * height(scale), width, scale, lines[i]);
            result.getPixelBytes().position(4 * width * strip).put(picture.getPixelBytes());
            return result;
        }
    }
}
