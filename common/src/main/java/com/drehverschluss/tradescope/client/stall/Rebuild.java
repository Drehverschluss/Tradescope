package com.drehverschluss.tradescope.client.stall;

import com.drehverschluss.tradescope.client.ClientServices;
import com.drehverschluss.tradescope.look.rebuild.Construction;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallForm;
import com.drehverschluss.tradescope.stall.StallSpace;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * One stall on its way from what it was, or nothing, to what it is now, or nothing. All that time the chunk leaves it out and it is drawn here. The chunk is always some pictures
 * late, so at the beginning the old model stands here unchanged until the chunk has really let go of it, and at the end the new one until the chunk really shows it.
 */
final class Rebuild {
    enum Step {
        /** Just heard of, nothing is decided. */
        FRESH,
        /** For the chunk, or for a window to be closed. */
        WAITING,
        BUILDING,
        /** Everything stands, the chunk takes over. */
        LEAVING
    }

    /** A stall as it looks at one time in one place. */
    static final class Side {
        final StallLooks.Shown shown;
        final BlockPos main;
        final Direction facing;
        final StallData data;
        final StallGeometry geometry;
        /** Made on another thread, so a picture never has to wait for eight of them. */
        private final CompletableFuture<StallShape> shape;
        private final Supplier<StallShape> maker;
        /** Of what moves by itself. */
        @Nullable
        private StallMotions.State motion;
        private final boolean stoodThere;
        private final byte[] modes = new byte[StallSpace.PARTS];
        private long litAt = Long.MIN_VALUE;

        /** Null: there is nothing to draw it from. @param stoodThere it is the old one, what moves goes on as it was */
        @Nullable
        static Side of(StallLooks.Shown shown, boolean stoodThere) {
            StallGeometry geometry = StallGeometry.of(shown.look().data());
            return geometry == null ? null : new Side(shown, geometry, stoodThere);
        }

        private Side(StallLooks.Shown shown, StallGeometry geometry, boolean stoodThere) {
            this.shown = shown;
            this.geometry = geometry;
            this.stoodThere = stoodThere;
            main = shown.source().getBlockPos().immutable();
            facing = shown.facing();
            data = shown.look().data();
            List<StallForm.Lamp> lamps = StallGeometry.exactly(data) == geometry ? shown.lamps() : shown.market();
            maker = () -> new StallShape(geometry, shown.look(), lamps, facing);
            shape = CompletableFuture.supplyAsync(maker, Util.backgroundExecutor());
        }

        boolean isReady() {
            return shape.isDone();
        }

        /** If the other threads have too much to do, it is made here. */
        StallShape shape() {
            if (!shape.isDone()) shape.complete(maker.get());
            return shape.join();
        }

        /** Everything is worked out some times without being shown, so it is quick when it counts. */
        void prepare() {
            shape.thenAccept(made -> {
                ShaderBlocks.areUsed();
                for (int i = 0; i < 20; i++) {
                    Construction plan = new Construction(made.things, maker.get().things, false, i);
                    for (int thing = 0; thing < made.things.size(); thing++) plan.size(true, thing, i * 0.05);
                }
            });
        }

        boolean isLike(Side other) {
            return geometry == other.geometry && isAt(other);
        }

        boolean isAt(Side other) {
            return main.equals(other.main) && facing == other.facing;
        }

        AABB room() {
            AABB room = StallSpace.room(main, facing);
            return geometry.moving() == null ? room : room.minmax(geometry.moving().room(facing).move(main));
        }

        Vec3 point(double x, double y, double z) {
            return StallSpace.toWorld(facing, x, y, z).add(Vec3.atLowerCornerOf(main));
        }

        /** Where somebody behind the counter stands, in the world. */
        @Nullable
        private Vec3 keeper(Level level) {
            return StallForm.tier(level.registryAccess(), data).keeper().map(at -> point(at.x, at.y, at.z)).orElse(null);
        }

        @Nullable
        private StallMotions.State motion() {
            if (geometry.moving() != null && motion == null) motion = StallMotions.state(shown.source(), geometry.moving(), !stoodThere);
            return motion;
        }
    }

    /** One section of the world that has something of it. */
    private static final class Section {
        private final SectionWatch watch;
        /** Does the chunk still show the old stall, does it show the new one? */
        private boolean away, there;
        private int pictures;

        private Section(SectionPos pos) {
            watch = SectionWatch.of(pos);
        }

        /** @return has what we wait for happened? */
        private boolean look() {
            if (watch.isDone()) return true;
            if (++pictures % watch.patience() == 0) watch.ask();
            return false;
        }

        private void again() {
            watch.begin();
            pictures = 0;
        }
    }

    /** Whoever stands behind the counter: the feet seen from the corner of the new main part. */
    record Stand(Vec3 place, Direction facing) {}

    /** A little nearer to the eye than the chunk, but at the same point of the screen: while both show the same, nothing flickers. */
    static final float NEARER = 1 - 1 / 2048F;
    /** If a chunk never gets ready, nothing hangs for longer than this, in milliseconds. */
    private static final long PATIENCE = 5000;
    /** Pictures both show it at the end. */
    private static final int OVERLAP = 3;
    @Nullable
    private Side from, to;
    /** The same as the new one, only with other light: takes its place as soon as it can be drawn. */
    @Nullable
    private Side fresher;
    private boolean givenUp;
    /** How many sounds it has made. */
    int sounds;
    private Step step = Step.FRESH;
    private Construction plan;
    private double start, time;
    private long since;
    private final Map<SectionPos, Section> sections = new LinkedHashMap<>();
    private final long seed;
    /** In this picture already, by the main part itself. */
    boolean drawn;

    Rebuild(@Nullable Side from, @Nullable Side to) {
        this.from = from;
        this.to = to;
        seed = (to != null ? to : from).main.asLong();
        wait(from);
    }

    /** The chunk still shows this side. */
    private void wait(@Nullable Side old) {
        if (old != null) for (int part = 0; part < StallSpace.PARTS; part++) {
            Section section = section(old, part);
            section.away = section.there = false;
            section.again();
        }
        since = Util.getMillis();
    }

    /** One that was not there before never had the old stall in it. */
    private Section section(Side side, int part) {
        return sections.computeIfAbsent(SectionPos.of(side.main.offset(StallSpace.offset(side.facing, part))), pos -> {
            Section section = new Section(pos);
            section.away = true;
            return section;
        });
    }

    // ---------------------------------------------------------------- what happens to it

    @Nullable
    Side from() {
        return from;
    }

    @Nullable
    Side to() {
        return to;
    }

    Step step() {
        return step;
    }

    /** Seconds since the first thing has moved. */
    double time() {
        return step == Step.BUILDING ? time : step == Step.LEAVING ? Construction.LENGTH : 0;
    }

    double top() {
        return plan.top();
    }

    /** Does it draw everything of the stall, also what moves? */
    boolean isWhole() {
        return step == Step.WAITING || step == Step.BUILDING;
    }

    /** Only the light, a candle or the name is different: it goes on. */
    void refresh(Side now) {
        fresher = now;
    }

    /** Something else shall stand there now. What has begun already counts as done. */
    void change(@Nullable Side next) {
        fresher = null;
        sounds = 0;
        if (step == Step.BUILDING || step == Step.LEAVING) {
            Side done = to;
            boolean inChunk = step == Step.LEAVING;
            to = next;
            if (done == null) { // it was just taken down
                if (next != null) step = Step.WAITING;
                return;
            }
            from = done;
            step = Step.WAITING;
            if (inChunk) wait(done);
            since = Util.getMillis();
        } else to = next;
        plan = null;
    }

    /** Another one is nearer: this one changes at once. */
    void giveUp() {
        givenUp = true;
    }

    /** Now it is sure that it is built. */
    void begin() {
        step = Step.WAITING;
        since = Util.getMillis();
    }

    /**
     * Before every picture.
     *
     * @param now in seconds, stands while the game does
     * @return false: it is done
     */
    boolean update(double now, boolean isWindowOpen) {
        if (fresher != null && fresher.isReady()) {
            fresher.motion = to.motion;
            to = fresher;
            fresher = null;
            if (step != Step.WAITING) plan = plan(true);
        }
        for (Section section : sections.values()) if (!section.away && section.look()) section.away = true;
        switch (step) {
            case WAITING -> {
                if (from == null && to == null) return false;
                if (givenUp) return leave();
                if (isWindowOpen || Minecraft.getInstance().isPaused()) since = Util.getMillis();
                else if ((to == null || to.isReady()) && sections.values().stream().allMatch(section -> section.away || !section.watch.isSeen())) {
                    plan = plan(true);
                    if (from != null && to != null && from.isLike(to) || plan.changesNothing()) return leave(); // back to what it was
                    step = Step.BUILDING;
                    start = now;
                    time = 0;
                    if (to != null && to.motion() != null) StallMotions.keep(to.shown.source(), to.motion());
                } else if (Util.getMillis() - since > PATIENCE) return leave();
            }
            case BUILDING -> {
                time = Math.max(time, now - start);
                if (time >= Construction.LENGTH) return leave();
            }
            case LEAVING -> {
                boolean all = true;
                for (Section section : sections.values()) {
                    if (section.there || !section.look()) section.pictures = section.there ? section.pictures + 1 : section.pictures;
                    else {
                        section.there = section.away = true;
                        section.pictures = 0;
                    }
                    all &= section.there && section.pictures >= OVERLAP || !section.there && section.watch.isSeen() && Util.getMillis() - since > PATIENCE;
                }
                return !all;
            }
            default -> {}
        }
        return true;
    }

    /** The chunk may show the new stall. */
    private boolean leave() {
        if (to == null) return false;
        step = Step.LEAVING;
        plan = plan(true);
        since = Util.getMillis();
        Map<SectionPos, Section> before = Map.copyOf(sections);
        sections.clear();
        for (int part = 0; part < StallSpace.PARTS; part++) {
            SectionPos pos = SectionPos.of(to.main.offset(StallSpace.offset(to.facing, part)));
            if (sections.containsKey(pos)) continue;
            Section section = before.getOrDefault(pos, null);
            if (section == null) section = new Section(pos);
            section.there = false;
            section.again();
            sections.put(pos, section);
        }
        StallLooks.show(to.shown.source());
        return true;
    }

    // ---------------------------------------------------------------- drawing

    AABB room() {
        AABB room = from == null ? to.room() : to == null ? from.room() : from.room().minmax(to.room());
        return room.inflate(0.5);
    }

    /** Everything that is part of the chunk otherwise, counted from the main part. @param eye in the world, null if the picture is not taken from there. @return was something drawn? */
    boolean drawStill(@Nullable Vec3 eye, MultiBufferSource buffers) {
        if (step == Step.FRESH) return false;
        // The chunk has not let go of it yet, and it is just being made ready
        if (step == Step.WAITING && from != null && !from.isReady() && from.geometry.moving() == null && sections.values().stream().noneMatch(section -> section.away)) return false;
        BlockPos corner = corner();
        if (eye != null) eye = eye.subtract(Vec3.atLowerCornerOf(corner));
        Level level = Minecraft.getInstance().level;
        VertexConsumer solid = buffers.getBuffer(ClientServices.CLIENT.movingLayer(false)), clear = buffers.getBuffer(ClientServices.CLIENT.movingLayer(true));
        if (plan == null) plan = plan(step != Step.WAITING);
        double now = time();
        if (from != null) {
            boolean any = step != Step.LEAVING;
            for (int part = 0; part < StallSpace.PARTS; part++) {
                Section section = sections.get(SectionPos.of(from.main.offset(StallSpace.offset(from.facing, part))));
                from.modes[part] = section == null || section.away ? StallShape.PLAN : StallShape.WHOLE;
                any |= from.modes[part] == StallShape.WHOLE;
            }
            if (any) draw(from, false, level, now, corner, eye, solid, clear, 0);
        }
        if (to == null || step == Step.WAITING) return true;
        for (int part = 0; part < StallSpace.PARTS; part++) {
            Section section = section(to, part);
            to.modes[part] = !section.away || section.there && section.pictures >= OVERLAP ? StallShape.NOT : StallShape.PLAN;
        }
        double lower = from != null && from.isAt(to) ? from.geometry.floor() - to.geometry.floor() : 0;
        draw(to, true, level, now, corner, eye, solid, clear, Double.isNaN(lower) ? 0 : lower * (1 - Construction.glide(now)));
        return true;
    }

    /** Everything is drawn around it. */
    BlockPos corner() {
        return (to != null ? to : from).main;
    }

    /** What moves by itself: never part of the chunk. @param pose at the corner of the main part, @param corner that main part */
    void drawMoving(float partialTick, PoseStack pose, BlockPos corner, MultiBufferSource buffers) {
        if (step == Step.FRESH) return;
        if (plan == null) plan = plan(step != Step.WAITING);
        Level level = Minecraft.getInstance().level;
        Matrix4f place = new Matrix4f().scaling(NEARER).mul(pose.last().pose());
        if (from != null) moving(from, false, level, time(), partialTick, place, corner, buffers);
        if (to != null && step == Step.BUILDING) moving(to, true, level, time(), partialTick, place, corner, buffers);
    }

    /** @param hasNew may wait until it can be drawn. Otherwise only the old stall is drawn, as it is */
    private Construction plan(boolean hasNew) {
        return new Construction(from == null ? List.of() : from.shape().things, hasNew && to != null ? to.shape().things : List.of(), from != null && to != null && from.isAt(to), seed);
    }

    private void draw(Side side, boolean isNew, Level level, double now, BlockPos corner, @Nullable Vec3 eye, VertexConsumer solid, VertexConsumer clear, double figure) {
        StallShape shape = side.shape();
        if (side.litAt != StallMotions.looks()) shape.lookUpLight(level, side.main);
        side.litAt = StallMotions.looks();
        shape.draw(solid, clear, side.main, side.main.subtract(corner), eye, NEARER, level, plan, isNew, now, side.modes, figure);
    }

    /** The old groups go on moving while they shrink, the new ones begin when everything stands. */
    private void moving(Side side, boolean isNew, Level level, double now, float partialTick, Matrix4f place, BlockPos corner, MultiBufferSource buffers) {
        StallMotions.State motion = side.motion();
        if (motion == null) return;
        int first = side.shape().firstGroup, count = side.shape().things.size() - first;
        double[] size = new double[count], lift = new double[count];
        for (int group = 0; group < count; group++) {
            size[group] = plan.size(isNew, first + group, now);
            lift[group] = plan.lift(isNew, first + group, now);
        }
        VertexConsumer solid = buffers.getBuffer(ClientServices.CLIENT.movingLayer(false)), clear = buffers.getBuffer(ClientServices.CLIENT.movingLayer(true));
        Matrix4f at = new Matrix4f(place).translate(side.main.getX() - corner.getX(), side.main.getY() - corner.getY(), side.main.getZ() - corner.getZ());
        double distance = Math.sqrt(side.room().distanceToSqr(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()));
        StallMotions.draw(motion, level, side.main, side.facing, side.shown.look(), distance, !isNew, partialTick, at, solid, clear, new MovingParts.Growth(size, lift));
    }

    /** Where the owner or the villager stands right now. @param last where it will stand, null if this stall has no place for one */
    @Nullable
    Stand stand(Level level, @Nullable Stand last) {
        if (!isWhole() || from == null || to == null) return last;
        Vec3 before = from.keeper(level);
        if (before == null) return last;
        before = before.subtract(Vec3.atLowerCornerOf(to.main));
        if (step == Step.WAITING) return new Stand(before, from.facing);
        return last == null || !from.isAt(to) ? last : new Stand(before.lerp(last.place, Construction.glide(time)), last.facing);
    }

    /** The middle above the highest thing, seen from the corner of the new main part: where the sign hangs until everything stands. Null: there was no stall before, so no sign yet. */
    @Nullable
    Vec3 top(double above) {
        return from == null ? null : from.point(0, Math.max(from.geometry.top(from.data), 34) + above, 0).subtract(Vec3.atLowerCornerOf(to.main));
    }
}
