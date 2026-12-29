package com.drehverschluss.tradescope.client.screen;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;

/** Capital letters and digits of 5 pixels height, for the stock and the discount signs. The font of the game is too large there. */
final class TinyFont {
    private static final int SPACE = 2;
    /** Five rows for each character, most are three pixels wide. */
    private static final Map<Character, String[]> GLYPHS = new HashMap<>();

    static {
        String[] glyphs = {
            "0 ### #.# #.# #.# ###", "1 .#. ##. .#. .#. ###", "2 ##. ..# .#. #.. ###", "3 ### ..# .## ..# ###", "4 #.# #.# ### ..# ..#", "5 ### #.. ##. ..# ##.",
            "6 .## #.. ### #.# ###", "7 ### ..# .#. .#. .#.", "8 ### #.# ### #.# ###", "9 ### #.# ### ..# ##.", "- ... ... ### ... ...", "\u2013 ... ... ### ... ...", "+ ... .#. ### .#. ...",
            "% #.# ..# .#. #.. #.#", ". . . . . #", ", .. .. .. .# #.", ": . # . # .", "_ ... ... ... ... ###", "/ ..# ..# .#. #.. #..", "Ä #.# .#. #.# ### #.#", "Ö #.# ### #.# #.# ###", "Ü #.# ... #.# #.# ###", "A ### #.# ### #.# #.#", "B ##. #.# ##. #.# ##.", "C ### #.. #.. #.. ###", "D ##. #.# #.# #.# ##.",
            "E ### #.. ##. #.. ###", "F ### #.. ##. #.. #..", "G ### #.. #.# #.# ###", "H #.# #.# ### #.# #.#", "I ### .#. .#. .#. ###", "J ..# ..# ..# #.# ###",
            "K #.# #.# ##. #.# #.#", "L #.. #.. #.. #.. ###", "M #...# ##.## #.#.# #...# #...#", "N #..# ##.# #.## #..# #..#", "O ### #.# #.# #.# ###",
            "P ### #.# ### #.. #..", "Q ### #.# #.# ### ..#", "R ##. #.# ##. #.# #.#", "S ### #.. ### ..# ###", "T ### .#. .#. .#. .#.", "U #.# #.# #.# #.# ###",
            "V #.# #.# #.# #.# .#.", "W #...# #...# #.#.# ##.## #...#", "X #.# #.# .#. #.# #.#", "Y #.# #.# ### .#. .#.", "Z ### ..# .#. #.. ###"};
        for (String glyph : glyphs) GLYPHS.put(glyph.charAt(0), glyph.substring(2).split(" "));
    }

    private TinyFont() {}

    /** Can the whole text be written? Other alphabets and accents cannot. */
    static boolean canWrite(String text) {
        return text.toUpperCase(Locale.ROOT).chars().allMatch(c -> c == ' ' || GLYPHS.containsKey((char) c));
    }

    static int width(String text) {
        return text.toUpperCase(Locale.ROOT).chars().map(c -> c == ' ' ? SPACE : GLYPHS.get((char) c)[0].length() + 1).sum() - 1;
    }

    static void draw(GuiGraphics graphics, String text, int x, int y, int color) {
        for (char c : text.toUpperCase(Locale.ROOT).toCharArray()) {
            if (c == ' ') {
                x += SPACE;
                continue;
            }
            String[] rows = GLYPHS.get(c);
            for (int row = 0; row < rows.length; row++) {
                for (int i = 0; i < rows[row].length(); i++) {
                    if (rows[row].charAt(i) == '#') graphics.fill(x + i, y + row, x + i + 1, y + row + 1, color);
                }
            }
            x += rows[0].length() + 1;
        }
    }
}
