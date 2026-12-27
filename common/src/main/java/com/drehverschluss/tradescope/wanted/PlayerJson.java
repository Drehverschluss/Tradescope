package com.drehverschluss.tradescope.wanted;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import javax.annotation.Nullable;

/**
 * Conditions that any player can send. The text is only counted at first, letter by letter: what is too long, too deep or has too many parts is thrown away before anything
 * reads it. Brackets within brackets without an end would otherwise stop the whole server, and so would a number with a million zeros.
 */
public final class PlayerJson {
    private static final int DEEPEST = 12, DEEPEST_TEXT = 24, MOST_PARTS = 400, LONGEST_TEXT = 2_000, LONGEST_NUMBER = 24, LONGEST_EXPONENT = 3;

    private PlayerJson() {}

    /** Null if a normal client would never have written this. */
    @Nullable
    public static JsonObject read(String text, int mostLetters) {
        if (text.isEmpty() || text.length() > mostLetters || !isHarmless(text)) return null;
        try {
            return JsonParser.parseString(text) instanceof JsonObject json ? json : null;
        } catch (JsonParseException | IllegalStateException e) {
            return null;
        }
    }

    static boolean isHarmless(String text) {
        int depth = 0, inside = 0, parts = 0, length = 0, number = 0, exponent = -1;
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char letter = text.charAt(i);
            if (quoted) {
                if (letter == '"') quoted = false;
                else if (++length > LONGEST_TEXT) return false;
                else if (letter == '\\') i++;
                // The filters of FTB Filter System and items written like in /give have brackets of their own.
                else if (letter == '(' || letter == '[' || letter == '{') {
                    if (++inside > DEEPEST_TEXT) return false;
                } else if (letter == ')' || letter == ']' || letter == '}') inside--;
                continue;
            }
            boolean digit = letter >= '0' && letter <= '9';
            if (digit && exponent >= 0 && ++exponent > LONGEST_EXPONENT) return false;
            if ((letter == 'e' || letter == 'E') && number > 0) exponent = 0;
            else if (digit || letter == '.' || number > 0 && (letter == '-' || letter == '+')) {
                if (++number > LONGEST_NUMBER) return false;
            } else {
                number = 0;
                exponent = -1;
            }
            switch (letter) {
                case '"' -> {
                    quoted = true;
                    length = inside = 0;
                }
                case '\'', '#', '/', ';', '=' -> { // only a very patient reader takes these
                    return false;
                }
                case '{', '[' -> {
                    if (++depth > DEEPEST || ++parts > MOST_PARTS) return false;
                }
                case '}', ']' -> depth--;
                case ',' -> {
                    if (++parts > MOST_PARTS) return false;
                }
                default -> {}
            }
        }
        return !quoted && depth == 0;
    }
}
