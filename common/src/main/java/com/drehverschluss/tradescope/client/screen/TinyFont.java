package com.drehverschluss.tradescope.client.screen;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;

/** Capital letters and digits of 5 pixels height, for the stock and the discount signs. The font of the game is too large there. */
final class TinyFont {
    private static final int SPACE = 2;
    /** Five rows for each character, most are three pixels wide. */
    private static final Map<Character, String[]> GLYPHS = new HashMap<>();
    /** Each character as few areas that do not overlap. */
    private static final Map<Character, List<Area>> AREAS = new HashMap<>();

    private record Area(int x, int y, int width, int height) {}

    static {
        String[] glyphs = {
            "0 ### #.# #.# #.# ###", "1 .#. ##. .#. .#. ###", "2 ##. ..# .#. #.. ###", "3 ### ..# .## ..# ###", "4 #.# #.# ### ..# ..#", "5 ### #.. ##. ..# ##.",
            "6 .## #.. ### #.# ###", "7 ### ..# .#. .#. .#.", "8 ### #.# ### #.# ###", "9 ### #.# ### ..# ##.", "- ... ... ### ... ...", "\u2013 ... ... ### ... ...", "+ ... .#. ### .#. ...",
            "% #.# ..# .#. #.. #.#", ". . . . . #", ", .. .. .. .# #.", ": . # . # .", "_ ... ... ... ... ###", "/ ..# ..# .#. #.. #..", "Ä #.# .#. #.# ### #.#", "Ö #.# ### #.# #.# ###", "Ü #.# ... #.# #.# ###", "A ### #.# ### #.# #.#", "B ##. #.# ##. #.# ##.", "C ### #.. #.. #.. ###", "D ##. #.# #.# #.# ##.",
            "E ### #.. ##. #.. ###", "F ### #.. ##. #.. #..", "G ### #.. #.# #.# ###", "H #.# #.# ### #.# #.#", "I ### .#. .#. .#. ###", "J ..# ..# ..# #.# ###",
            "K #.# #.# ##. #.# #.#", "L #.. #.. #.. #.. ###", "M #...# ##.## #.#.# #...# #...#", "N #..# ##.# #.## #..# #..#", "O ### #.# #.# #.# ###",
            "P ### #.# ### #.. #..", "Q ### #.# #.# ### ..#", "R ##. #.# ##. #.# #.#", "S ### #.. ### ..# ###", "T ### .#. .#. .#. .#.", "U #.# #.# #.# #.# ###",
            "V #.# #.# #.# #.# .#.", "W #...# #...# #.#.# ##.## #...#", "X #.# #.# .#. #.# #.#", "Y #.# #.# ### .#. .#.", "Z ### ..# .#. #.. ###"};
        for (String glyph : glyphs) {
            String[] rows = glyph.substring(2).split(" ");
            GLYPHS.put(glyph.charAt(0), rows);
            AREAS.put(glyph.charAt(0), areas(rows));
        }
    }

    /** Pixels beside each other are one area, and so are equal ones below each other. */
    private static List<Area> areas(String[] rows) {
        List<Area> areas = new ArrayList<>();
        for (int y = 0; y < rows.length; y++) for (int x = 0, end; x < rows[y].length(); x = end + 1) {
            for (end = x; end < rows[y].length() && rows[y].charAt(end) == '#'; end++) {}
            if (end == x) continue;
            int left = x, width = end - x, top = y;
            Area above = areas.stream().filter(area -> area.x == left && area.width == width && area.y + area.height == top).findFirst().orElse(null);
            if (above != null) areas.set(areas.indexOf(above), new Area(left, above.y, width, above.height + 1));
            else areas.add(new Area(left, top, width, 1));
        }
        return areas;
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
        Bundle.areas(graphics, () -> {
            int left = x;
            for (char c : text.toUpperCase(Locale.ROOT).toCharArray()) {
                if (c == ' ') {
                    left += SPACE;
                    continue;
                }
                for (Area area : AREAS.get(c)) graphics.fill(left + area.x, y + area.y, left + area.x + area.width, y + area.y + area.height, color);
                left += GLYPHS.get(c)[0].length() + 1;
            }
        });
    }
}
