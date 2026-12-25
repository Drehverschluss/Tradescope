package com.drehverschluss.tradescope.look.model;

import com.drehverschluss.tradescope.look.model.BlockbenchModel.Animated;
import com.drehverschluss.tradescope.look.model.BlockbenchModel.Key;
import com.drehverschluss.tradescope.look.model.BlockbenchModel.Track;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;

/**
 * The row "Effects" of an animation: sounds by their name, and one single command, {@code v.tempo = 0; v.dauer = 1.6;}. It is written like this so Blockbench takes it too, but only
 * the two numbers are read: the speed "_run" comes to, and the seconds that takes.
 */
final class Effects {
    static final String TEMPO = "timeline", SOUND = "sound", COMMAND = "v.tempo = 0; v.dauer = 1.6;";
    private static final Pattern NUMBER = Pattern.compile("v\\.(tempo|dauer)\\s*=\\s*(\\d+\\.?\\d*|\\.\\d+)");
    private static final double FASTEST = 100, LONGEST = 3600;

    private Effects() {}

    /** Speed and seconds, null if it is anything else. */
    @Nullable
    static double[] command(String text) {
        double[] numbers = {-1, -1};
        for (String part : text.split("[;\\n]")) {
            if (part.isBlank()) continue;
            Matcher matcher = NUMBER.matcher(part.trim());
            if (!matcher.matches()) return null;
            int which = matcher.group(1).equals("tempo") ? 0 : 1;
            if (numbers[which] >= 0) return null;
            numbers[which] = Double.parseDouble(matcher.group(2));
        }
        return numbers[0] >= 0 && numbers[1] >= 0 && numbers[0] <= FASTEST && numbers[1] <= LONGEST ? numbers : null;
    }

    @Nullable
    static ResourceLocation sound(String text) {
        return text.isEmpty() || text.endsWith(":") ? null : ResourceLocation.tryParse(text);
    }

    /** As it stands in the file. Everything that is wrong was found by the checks before. */
    static void write(Animated animation, JsonObject json) {
        JsonArray tempo = new JsonArray(), sounds = new JsonArray();
        for (Track track : animation.tracks()) if (track.type().equals("effect")) for (Key key : track.keys()) for (String said : key.said()) {
            JsonArray one = new JsonArray();
            one.add(ModelConverter.number(key.time()));
            if (key.channel().equals(TEMPO) && command(said) != null) {
                for (double number : command(said)) one.add(ModelConverter.number(number));
                tempo.add(one);
            } else if (key.channel().equals(SOUND) && sound(said) != null) {
                one.add(sound(said).toString());
                sounds.add(one);
            }
        }
        if (!tempo.isEmpty()) json.add("tempo", tempo);
        if (!sounds.isEmpty()) json.add("sounds", sounds);
    }
}
