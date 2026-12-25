package com.drehverschluss.tradescope.look.model;

import com.drehverschluss.tradescope.look.model.BlockbenchModel.Cube;
import com.drehverschluss.tradescope.look.model.BlockbenchModel.Face;
import com.drehverschluss.tradescope.look.model.BlockbenchModel.Group;
import com.drehverschluss.tradescope.look.model.BlockbenchModel.Picture;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.network.chat.Component;

/**
 * Whether a model can become a stall. Moving parts come later: then {@link #notYet} goes, and checks of their own for groups and animations take its place in the list.
 */
final class ModelChecks {
    static final List<ModelCheck> ALL = List.of(ModelChecks::content, ModelChecks::notYet, ModelChecks::groups, ModelChecks::parts, ModelChecks::room, ModelChecks::pictures, ModelChecks::lamps, ModelChecks::figure);
    /** The words for the sides, as somebody sees them who stands in front of the counter: too low and too high on every axis. */
    private static final String[][] BEYOND = {{"right", "left"}, {"below", "above"}, {"front", "back"}};

    private ModelChecks() {}

    private static void content(ModelCheck.Subject subject, ModelCheck.Findings findings) {
        if (subject.model().cubes().stream().noneMatch(cube -> Groups.isDrawn(cube.group()) && !cube.faces().isEmpty())) findings.problem("empty");
    }

    private static void notYet(ModelCheck.Subject subject, ModelCheck.Findings findings) {
        for (Group group : subject.model().everyGroup) if (Groups.isNotYet(group.name())) findings.problem("not_yet", group.name());
        for (String animation : subject.model().animations) findings.problem("animation", animation);
    }

    private static void groups(ModelCheck.Subject subject, ModelCheck.Findings findings) {
        for (Group group : subject.model().everyGroup) if (group.rotation()[0] != 0 || group.rotation()[1] != 0 || group.rotation()[2] != 0) findings.problem("group_turned", group.name());
    }

    private static void parts(ModelCheck.Subject subject, ModelCheck.Findings findings) {
        for (Cube cube : subject.model().cubes()) {
            if (!cube.type().equals("cube")) {
                if (cube.type().equals("mesh")) findings.problem("mesh", ModelCheck.part(cube));
                continue; // points and cameras are nothing to see
            }
            if (cube.scaled()) findings.problem("scaled", ModelCheck.part(cube));
            boolean steps = true;
            for (double angle : cube.rotation()) steps &= angle == 0 || Math.abs(angle) == 22.5 || Math.abs(angle) == 45;
            if (axes(cube) > 1) findings.problem("two_axes", ModelCheck.part(cube));
            else if (!steps) findings.problem("angle", ModelCheck.part(cube), ModelCheck.number(cube.rotation()[0] + cube.rotation()[1] + cube.rotation()[2]));
        }
    }

    private static int axes(Cube cube) {
        int axes = 0;
        for (double angle : cube.rotation()) if (angle != 0) axes++;
        return axes;
    }

    private static void room(ModelCheck.Subject subject, ModelCheck.Findings findings) {
        for (Cube cube : subject.model().cubes()) {
            if (!cube.type().equals("cube") || !Groups.isDrawn(cube.group()) || axes(cube) > 1) continue; // turned around two axes, nobody knows yet where it ends up
            double[][] bounds = Shapes3d.bounds(cube, 0);
            for (int axis = 0; axis < 3; axis++) {
                double low = Shapes3d.ROOM[axis][0] - bounds[0][axis], high = bounds[1][axis] - Shapes3d.ROOM[axis][1];
                for (int end = 0; end < 2; end++) {
                    double beyond = end == 0 ? low : high;
                    if (beyond > Shapes3d.OVERHANG[axis][end] + 1e-9) findings.problem("beyond." + BEYOND[axis][end], ModelCheck.part(cube), ModelCheck.number(beyond));
                }
            }
        }
    }

    private static void pictures(ModelCheck.Subject subject, ModelCheck.Findings findings) {
        BlockbenchModel model = subject.model();
        Set<Integer> used = new TreeSet<>();
        for (Cube cube : model.cubes()) {
            if (!Groups.isDrawn(cube.group())) continue;
            List<Integer> own = model.picturesOf(cube);
            used.addAll(own);
            if (own.size() > 1 && own.stream().map(number -> ModelCheck.picture(model, number)).anyMatch(picture -> picture != null && picture.game() != null && picture.game().getNamespace().equals("minecraft") && ModelConverter.GLOW.containsKey(picture.game().getPath())))
                findings.problem("glow_mixed", ModelCheck.part(cube));
            for (Face face : cube.faces().values()) if (face.rotation() % 90 != 0) findings.problem("picture_turned", ModelCheck.part(cube));
        }
        boolean unknown = false;
        for (int number : used) {
            Picture picture = ModelCheck.picture(model, number);
            if (picture == null) {
                findings.problem("no_picture", number);
                continue;
            }
            if (picture.image() == null) findings.problem("not_embedded", picture.name());
            if (picture.game() != null) {
                Boolean there = subject.pictures().apply(picture.game());
                unknown |= there == null;
                if (there != null && !there) findings.problem("unknown_picture", picture.game().toString());
            } else if (picture.image() != null && picture.image().getHeight() > picture.image().getWidth() && picture.uvHeight() <= picture.uvWidth()) findings.problem("moving_picture", picture.name());
        }
        if (unknown) findings.note("not_checked");
    }

    private static void lamps(ModelCheck.Subject subject, ModelCheck.Findings findings) {
        Lamps.find(subject.model(), subject.pictures(), findings);
    }

    private static void figure(ModelCheck.Subject subject, ModelCheck.Findings findings) {
        double[] place = ModelConverter.keeper(subject.model());
        if (place == null) findings.problem("no_figure");
        else if (subject.model().groups.stream().noneMatch(group -> Groups.meaning(group.name()).equals(Groups.OWN_FIGURE))) {
            double[] free = Shapes3d.place(place, ModelConverter.hard(subject.model()), subject.who());
            if (free == null) findings.problem("no_room_for_figure");
            else if (free[0] != place[0] || free[2] != place[2]) findings.note("figure_moved", Component.literal(ModelCheck.number(free[0] - place[0])), Component.literal(ModelCheck.number(free[2] - place[2])));
        }
    }
}
