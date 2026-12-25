package com.drehverschluss.tradescope.look.model;

import com.drehverschluss.tradescope.look.model.BlockbenchModel.Cube;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** One thing that has to be right in a model. New ones only have to be added to {@link ModelChecks#ALL}. */
interface ModelCheck {
    void look(Subject subject, Findings findings);

    /**
     * @param pictures whether the game or a mod has this picture, null if nobody can tell: a dedicated server has none of the game
     */
    record Subject(BlockbenchModel model, List<Shapes3d.Somebody> who, Function<ResourceLocation, Boolean> pictures) {}

    /** Everything that is wrong is said at once, not only the first thing. */
    final class Findings {
        final List<Component> problems = new java.util.ArrayList<>(), notes = new java.util.ArrayList<>();

        /** With this the model cannot be used. */
        void problem(String key, Object... args) {
            add(problems, key, args);
        }

        /** Good to know, but it works. */
        void note(String key, Object... args) {
            add(notes, key, args);
        }

        private static void add(List<Component> list, String key, Object... args) {
            Component text = Component.translatable("tradescope.look.import." + key, args);
            if (!list.contains(text)) list.add(text);
        }
    }

    /** "beam" in "roof" at 3, 40, -2: so somebody finds it in Blockbench. */
    static Component part(Cube cube) {
        double[] middle = cube.type().equals("cube") ? Shapes3d.middle(cube) : cube.origin();
        return Component.translatable(cube.group().isEmpty() ? "tradescope.look.import.part.free" : "tradescope.look.import.part", cube.name(), number(middle[0]), number(middle[1]), number(middle[2]), cube.group());
    }

    /** At most one decimal place. */
    static String number(double value) {
        return number(value, 1);
    }

    /** A second in an animation, at most two decimal places. */
    static String exact(double value) {
        return number(value, 2);
    }

    private static String number(double value, int places) {
        BigDecimal rounded = BigDecimal.valueOf(value).setScale(places, RoundingMode.HALF_UP).stripTrailingZeros();
        return rounded.signum() == 0 ? "0" : rounded.toPlainString();
    }

    @Nullable
    static BlockbenchModel.Picture picture(BlockbenchModel model, int number) {
        return number < 0 || number >= model.pictures.size() ? null : model.pictures.get(number);
    }
}
