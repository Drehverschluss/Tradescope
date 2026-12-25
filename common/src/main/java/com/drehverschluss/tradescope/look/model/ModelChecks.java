package com.drehverschluss.tradescope.look.model;

import com.drehverschluss.tradescope.look.model.BlockbenchModel.Animated;
import com.drehverschluss.tradescope.look.model.BlockbenchModel.Cube;
import com.drehverschluss.tradescope.look.model.BlockbenchModel.Face;
import com.drehverschluss.tradescope.look.model.BlockbenchModel.Group;
import com.drehverschluss.tradescope.look.model.BlockbenchModel.Key;
import com.drehverschluss.tradescope.look.model.BlockbenchModel.Moving;
import com.drehverschluss.tradescope.look.model.BlockbenchModel.Picture;
import com.drehverschluss.tradescope.look.model.BlockbenchModel.Track;
import com.drehverschluss.tradescope.look.motion.Motion;
import com.drehverschluss.tradescope.look.motion.Places;
import com.drehverschluss.tradescope.look.motion.Pose;
import com.google.gson.JsonParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.network.chat.Component;

/** Whether a model can become a stall. */
final class ModelChecks {
    static final List<ModelCheck> ALL = List.of(ModelChecks::content, ModelChecks::groups, ModelChecks::moving, ModelChecks::animations, ModelChecks::motion, ModelChecks::parts, ModelChecks::room, ModelChecks::pictures, ModelChecks::lamps, ModelChecks::figure);
    /** Belong to parts that can be clicked, which come with a later version. In both languages. */
    private static final Set<String> LATER_BEGIN = Set.of("klick_", "click_"), LATER_END = Set.of("_lauf", "_an", "_aus", "_zwischendurch", "_run", "_on", "_off", "_sometimes");
    /** While it moves, a part may stick out so far to every side: the tips of the wings of the dragon do. At rest the same goes as for all other parts. */
    private static final double MOVED_BEYOND = 3;
    /** Every so many seconds is looked at, but not more often than this in one animation. */
    private static final double STEP = 0.05;
    private static final int MOST_STEPS = 2000;
    /** The words for the sides, as somebody sees them who stands in front of the counter: too low and too high on every axis. */
    private static final String[][] BEYOND = {{"right", "left"}, {"below", "above"}, {"front", "back"}};

    private ModelChecks() {}

    private static void content(ModelCheck.Subject subject, ModelCheck.Findings findings) {
        if (subject.model().cubes().stream().noneMatch(cube -> Groups.isDrawn(cube.group()) && !cube.faces().isEmpty())) findings.problem("empty");
    }

    private static void groups(ModelCheck.Subject subject, ModelCheck.Findings findings) {
        for (Group group : subject.model().everyGroup) {
            if (Groups.isNotYet(group.name())) findings.problem("not_yet", group.name());
            if (group.rotation()[0] != 0 || group.rotation()[1] != 0 || group.rotation()[2] != 0) findings.problem("group_turned", group.name());
        }
    }

    // ---------------------------------------------------------------- what moves

    /** In some groups everything is drawn in another way, there nothing can move. */
    private static void moving(ModelCheck.Subject subject, ModelCheck.Findings findings) {
        for (Moving group : subject.model().moving) if (!Groups.isDrawn(group.top())) findings.problem("moving_inside", group.name(), group.top());
    }

    /** Whatever the game would play in another way than Blockbench is said here, so nobody gets something that silently looks wrong. */
    private static void animations(ModelCheck.Subject subject, ModelCheck.Findings findings) {
        BlockbenchModel model = subject.model();
        if (model.animations.isEmpty()) return;
        if (model.isOldFormat()) findings.problem("old_format");
        Set<String> seen = new TreeSet<>();
        for (Animated animation : model.animations) {
            String name = animation.name();
            if (LATER_BEGIN.stream().anyMatch(name::startsWith) || LATER_END.stream().anyMatch(name::endsWith)) {
                findings.problem("animation_later", name);
                continue;
            }
            if (!MotionFile.NAMES.containsKey(name)) {
                findings.problem("animation_name", name);
                continue;
            }
            if (!seen.add(MotionFile.NAMES.get(name))) findings.problem("animation_twice", name);
            if (animation.override()) findings.problem("animation_override", name);
            if (animation.formula() != null) findings.problem("animation_formula", name, animation.formula());
            if (!animation.tracks().isEmpty() && !(animation.length() > 0 && animation.length() <= 3600)) findings.problem("animation_length", name);
            for (Track track : animation.tracks()) track(model, name, track, findings);
        }
    }

    private static void track(BlockbenchModel model, String animation, Track track, ModelCheck.Findings findings) {
        var part = model.partsById.get(track.target());
        if (track.type().equals("effect")) findings.problem("animation_effects", animation);
        else if (track.type().equals("null_object") || part != null && (part.getValue().equals("null_object") || part.getValue().equals("locator"))) findings.problem("animation_ik", animation, track.name());
        else if (part != null) findings.problem("animation_part", animation, part.getKey());
        else if (model.otherGroups.containsKey(track.target())) findings.problem("animation_group", animation, model.otherGroups.get(track.target()));
        else if (model.movingById.containsKey(track.target())) {
            String group = model.movingById.get(track.target()).name();
            if (track.free()) findings.problem("animation_free", animation, group);
            for (Key key : track.keys()) {
                String second = ModelCheck.exact(key.time());
                if (!MotionFile.CHANNELS.contains(key.channel())) findings.problem("key_unknown", animation, group, second, key.channel());
                else if (!MotionFile.CURVES.contains(key.curve())) findings.problem("key_unknown", animation, group, second, key.curve());
                else if (key.points() != 1) findings.problem("key_points", animation, group, second);
                else if (key.text() != null) findings.problem("key_formula", animation, group, second, key.text());
            }
        } // a group that is gone: Blockbench shows nothing either
    }

    /** Does something stick out while it moves, and does it jump? Only if everything else about the animations is right. */
    private static void motion(ModelCheck.Subject subject, ModelCheck.Findings findings) {
        ModelCheck.Findings before = new ModelCheck.Findings();
        animations(subject, before);
        if (!before.problems.isEmpty() || subject.model().animations.isEmpty()) return;
        List<Moving> groups = subject.model().allMoving();
        Motion motion;
        try {
            motion = MotionFile.motion(subject.model());
        } catch (JsonParseException e) { // numbers nobody can mean
            findings.problem("motion", String.valueOf(e.getMessage()));
            return;
        }
        Pose rest = new Pose(motion).rest().finish(), pose = new Pose(motion);
        for (Motion.Animation animation : motion.animations().values()) {
            String name = subject.model().animations.stream().map(Animated::name).filter(one -> animation.name().equals(MotionFile.NAMES.get(one))).findFirst().orElse(animation.name());
            int steps = Math.clamp((long) Math.ceil(animation.length() / STEP), 1, MOST_STEPS);
            for (int number = 0; number < groups.size(); number++) reach(groups.get(number), number, name, animation, steps, rest, pose, findings);
            Pose first = new Pose(motion).rest().add(animation, 0).finish(), last = new Pose(motion).rest().add(animation, animation.length() - 1e-9).finish();
            for (int number = 0; number < groups.size(); number++) {
                if (!moves(groups, number, animation)) continue;
                boolean jumps = animation.loop() ? differ(first, last, number) : differ(rest, first, number) || differ(rest, last, number);
                if (jumps) findings.note(animation.loop() ? "jumps_loop" : "jumps_once", name, groups.get(number).name());
            }
        }
    }

    /** By itself, not only with the group around it. */
    private static boolean moves(List<Moving> groups, int number, Motion.Animation animation) {
        return !groups.get(number).cubes().isEmpty() && animation.moves(number);
    }

    /** How far away from its other place a point beside the pivot is. */
    private static boolean differ(Pose a, Pose b, int part) {
        double[] pivot = a.pivot(part);
        for (int axis = 0; axis < 3; axis++) {
            double[] one = a.of(part, pivot[0] + (axis == 0 ? 8 : 0), pivot[1] + (axis == 1 ? 8 : 0), pivot[2] + (axis == 2 ? 8 : 0)), other = b.of(part, pivot[0] + (axis == 0 ? 8 : 0), pivot[1] + (axis == 1 ? 8 : 0), pivot[2] + (axis == 2 ? 8 : 0));
            for (int i = 0; i < 3; i++) if (Math.abs(one[i] - other[i]) > 0.05) return true;
        }
        return false;
    }

    /** The second at which it is the worst, for every side. What sticks out at rest already is said by {@link #room}. */
    private static void reach(Moving group, int number, String name, Motion.Animation animation, int steps, Pose rest, Pose pose, ModelCheck.Findings findings) {
        double[] worst = new double[6], when = new double[6];
        List<double[]> corners = new ArrayList<>();
        for (Cube cube : group.cubes()) {
            if (!cube.type().equals("cube") || !Groups.isDrawn(cube.group())) continue;
            double[] turned = Places.turned(Places.NOWHERE_ELSE, cube.origin(), cube.rotation());
            for (double x : new double[] {cube.from()[0], cube.to()[0]}) for (double y : new double[] {cube.from()[1], cube.to()[1]}) for (double z : new double[] {cube.from()[2], cube.to()[2]}) corners.add(Places.of(turned, 0, x, y, z));
        }
        if (corners.isEmpty()) return;
        for (int step = 0; step <= steps; step++) {
            double second = Math.min(animation.length() * step / steps, animation.length() - 1e-9);
            pose.rest().add(animation, second).finish();
            for (double[] corner : corners) {
                double[] at = pose.of(number, corner[0], corner[1], corner[2]);
                for (int axis = 0; axis < 3; axis++) for (int end = 0; end < 2; end++) {
                    double beyond = end == 0 ? Shapes3d.ROOM[axis][0] - at[axis] : at[axis] - Shapes3d.ROOM[axis][1];
                    if (beyond <= worst[axis * 2 + end]) continue;
                    worst[axis * 2 + end] = beyond;
                    when[axis * 2 + end] = second;
                }
            }
        }
        for (int axis = 0; axis < 3; axis++) for (int end = 0; end < 2; end++) {
            double beyond = worst[axis * 2 + end], still = 0;
            for (double[] corner : corners) {
                double at = rest.of(number, corner[0], corner[1], corner[2])[axis];
                still = Math.max(still, end == 0 ? Shapes3d.ROOM[axis][0] - at : at - Shapes3d.ROOM[axis][1]);
            }
            if (beyond > MOVED_BEYOND + 1e-9 && still <= Shapes3d.OVERHANG[axis][end] + 1e-9) findings.problem("moves_beyond", group.name(), ModelCheck.number(beyond), Component.translatable("tradescope.look.import.side." + BEYOND[axis][end]), ModelCheck.exact(when[axis * 2 + end]), name);
        }
    }

    // ---------------------------------------------------------------- single parts

    private static void parts(ModelCheck.Subject subject, ModelCheck.Findings findings) {
        for (Cube cube : subject.model().cubes()) {
            if (!cube.type().equals("cube")) {
                if (cube.type().equals("mesh")) findings.problem("mesh", ModelCheck.part(cube));
                continue; // points and cameras are nothing to see
            }
            if (cube.scaled()) findings.problem("scaled", ModelCheck.part(cube));
            if (cube.moves()) continue; // not in the chunk, so it can be turned in every way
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
            if (!cube.type().equals("cube") || !Groups.isDrawn(cube.group()) || !cube.moves() && axes(cube) > 1) continue; // turned around two axes, nobody knows yet where it ends up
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
