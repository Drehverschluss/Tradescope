package com.drehverschluss.tradescope.look.model;

import com.drehverschluss.tradescope.look.model.BlockbenchModel.Cube;
import com.drehverschluss.tradescope.look.model.BlockbenchModel.Picture;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * The lanterns and candles in a model stand for the real blocks: only where they are and which block it is comes along. They are found by their largest part, the glass of a
 * lantern and the wax of each candle, so the rest of them may look as it likes.
 */
final class Lamps {
    /** From the corner of the block to the wax of every candle, for one to four of them, and how high each is. The first one says where the block is. */
    private static final double[][][] CANDLES = {{{7, 0, 7, 6}}, {{5, 0, 7, 5}, {9, 0, 6, 6}}, {{7, 0, 9, 3}, {5, 0, 7, 5}, {8, 0, 6, 6}}, {{6, 0, 8, 3}, {9, 0, 8, 5}, {5, 0, 5, 5}, {8, 0, 5, 6}}};
    /** The glass of a lantern, that is 6 x 7 x 6 pixels large, hanging and standing. */
    private static final double[] HANGING = {5, 1, 5}, STANDING = {5, 0, 5};

    private record Found(int number, JsonObject lamp) {}

    private Lamps() {}

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 1e-3;
    }

    private static boolean isSize(Cube cube, double width, double height, double depth) {
        return cube.type().equals("cube") && cube.turn() == null && near(cube.to()[0] - cube.from()[0], width) && near(cube.to()[1] - cube.from()[1], height) && near(cube.to()[2] - cube.from()[2], depth);
    }

    /** In the order of the file. */
    static List<JsonObject> find(BlockbenchModel model, Function<ResourceLocation, Boolean> pictures, ModelCheck.Findings findings) {
        List<Found> found = new ArrayList<>();
        for (BlockbenchModel.Group group : model.groups) {
            String meaning = Groups.meaning(group.name());
            if (!Groups.isLamp(group.name()) || group.cubes().isEmpty()) continue;
            int before = found.size();
            // By the picture as well: a red and a white candle side by side are no pair
            if (meaning.equals(Groups.LANTERNS)) for (Cube cube : group.cubes()) {
                if (!isSize(cube, 6, 7, 6)) continue;
                boolean hangs = group.cubes().stream().anyMatch(chain -> chain.to()[1] - cube.from()[1] > 12 && Math.abs(Shapes3d.middle(chain)[0] - Shapes3d.middle(cube)[0]) < 2 && Math.abs(Shapes3d.middle(chain)[2] - Shapes3d.middle(cube)[2]) < 2);
                add(found, model, cube, hangs ? HANGING : STANDING, hangs, 0, findings);
            }
            else candles(found, model, group.cubes(), findings);
            if (found.size() == before) findings.problem("no_lamp", group.name());
        }
        found.sort(Comparator.comparingInt(Found::number));
        return found.stream().map(Found::lamp).toList();
    }

    private static void candles(List<Found> found, BlockbenchModel model, List<Cube> cubes, ModelCheck.Findings findings) {
        Set<Cube> done = new HashSet<>();
        for (int count = 4; count >= 1; count--) for (Cube first : cubes) {
            double[][] shape = CANDLES[count - 1];
            if (done.contains(first) || !isSize(first, 2, shape[0][3], 2)) continue;
            List<Cube> all = new ArrayList<>(List.of(first));
            for (int i = 1; i < count; i++) {
                double[] wax = shape[i];
                cubes.stream().filter(cube -> !done.contains(cube) && !all.contains(cube) && isSize(cube, 2, wax[3], 2) && model.picturesOf(cube).equals(model.picturesOf(first)) && near(cube.from()[0] - first.from()[0], wax[0] - shape[0][0])
                    && near(cube.from()[1], first.from()[1]) && near(cube.from()[2] - first.from()[2], wax[2] - shape[0][2])).findFirst().ifPresent(all::add);
            }
            if (all.size() < count) continue;
            done.addAll(all);
            add(found, model, first, shape[0], false, count, findings);
        }
    }

    /** @param candles 0 for a lantern */
    private static void add(List<Found> found, BlockbenchModel model, Cube cube, double[] inside, boolean hangs, int candles, ModelCheck.Findings findings) {
        List<Integer> used = model.picturesOf(cube);
        Picture picture = used.isEmpty() ? null : ModelCheck.picture(model, used.getFirst());
        ResourceLocation block = picture == null ? null : picture.game() == null ? ResourceLocation.tryParse(picture.name()) : picture.game().withPath(path -> path.substring(path.lastIndexOf('/') + 1));
        if (block != null && candles > 0 && block.getPath().endsWith("_lit")) block = block.withPath(path -> path.substring(0, path.length() - 4));
        BlockState state = block == null || !BuiltInRegistries.BLOCK.containsKey(block) ? null : BuiltInRegistries.BLOCK.get(block).defaultBlockState();
        if (state == null || !(candles > 0 ? state.hasProperty(BlockStateProperties.CANDLES) : state.hasProperty(BlockStateProperties.HANGING))) {
            findings.problem("no_such_lamp", ModelCheck.part(cube), picture == null ? "?" : picture.name());
            return;
        }
        JsonObject properties = new JsonObject(), one = new JsonObject(), lamp = new JsonObject();
        if (candles > 0) {
            properties.addProperty("candles", "" + candles);
            properties.addProperty("lit", "true");
        } else properties.addProperty("hanging", "" + hangs);
        one.addProperty("Name", block.toString());
        one.add("Properties", properties);
        lamp.add("block", one);
        lamp.add("at", ModelConverter.numbers(cube.from()[0] - inside[0], cube.from()[1] - inside[1], cube.from()[2] - inside[2]));
        found.add(new Found(cube.number(), lamp));
    }
}
