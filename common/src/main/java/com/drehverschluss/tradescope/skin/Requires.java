package com.drehverschluss.tradescope.skin;

import com.drehverschluss.tradescope.platform.Services;
import com.google.gson.JsonObject;
import java.util.List;

/** "requires": "create" in a file, or a list of mods: without all of them the file counts as not there, and nobody hears about it. The same word in all files of a skin. */
public final class Requires {
    public static final String WORD = "requires";

    private Requires() {}

    public static boolean areThere(List<String> mods) {
        return mods.stream().allMatch(Services.PLATFORM::isModLoaded);
    }

    public static boolean areThere(JsonObject file) {
        return !file.has(WORD) || areThere(SkinFile.texts(file.get(WORD), WORD));
    }
}
