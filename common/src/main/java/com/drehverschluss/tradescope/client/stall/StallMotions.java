package com.drehverschluss.tradescope.client.stall;

import com.drehverschluss.tradescope.client.ClientServices;
import com.drehverschluss.tradescope.look.motion.MotionClock;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallSpace;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import org.joml.Matrix4f;

/**
 * Dragons, crystals and heads of the stalls in the world: draws them and keeps a clock for every stall. All of them come into two layers of their own that are drawn once
 * together, so many stalls cost little.
 */
public final class StallMotions {
    /** What is known about one stall. With another look or level, or after a reload, it begins anew. */
    static final class State {
        private final MovingParts parts;
        private final MotionClock clock;
        private final int[] lights;
        private long litAt = Long.MIN_VALUE;

        State(MovingParts parts, BlockPos pos) {
            this.parts = parts;
            // A random number of its own for every place, also for places beside each other
            clock = new MotionClock(parts.motion, parts.pause(), new SplittableRandom(pos.asLong()).nextDouble(), new SplittableRandom());
            lights = new int[parts.places.length];
        }
    }

    private static final Direction[] FACINGS = {Direction.SOUTH, Direction.WEST, Direction.NORTH, Direction.EAST};
    private static final double[][] TO_WORLD = new double[4][];
    private static final Map<StallEntity, State> STATES = new WeakHashMap<>();
    /** Ticks of this client while the game was running: it stands while the game is paused or frozen. The time of the world jumps whenever the server sends it. */
    private static long ticks;
    /** Every tick, whatever the game does: light and shades are looked up again with it. */
    private static long looks;
    // The brightness of all directions is the same for all stalls of a picture
    private static final MovingParts.Shades[] SHADES = new MovingParts.Shades[4];
    private static long shadedAt = -1;

    static {
        for (Direction facing : FACINGS) TO_WORLD[facing.get2DDataValue()] = MovingParts.toWorld(facing);
    }

    private StallMotions() {}

    /** Every tick of the client. */
    public static void tick() {
        looks++;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != null && !minecraft.isPaused() && minecraft.level.tickRateManager().runsNormally()) ticks++;
    }

    /** In seconds. */
    static double now(float partialTick) {
        return (ticks + partialTick) / 20;
    }

    /** Grows by one with every tick, whatever the game does. */
    static long looks() {
        return looks;
    }

    /** @param anew it begins somewhere else than the one that is known */
    static State state(StallEntity stall, MovingParts parts, boolean anew) {
        State state = STATES.get(stall);
        return anew || state == null || state.parts != parts ? new State(parts, stall.getBlockPos()) : state;
    }

    /** From now on this stall goes on with it. */
    static void keep(StallEntity stall, State state) {
        STATES.put(stall, state);
    }

    /** What moves at this stall, null if nothing does. */
    @Nullable
    static MovingParts of(StallEntity stall) {
        StallGeometry geometry = StallGeometry.of(stall.look().data());
        return geometry == null ? null : geometry.moving();
    }

    /** @param distance in blocks */
    static void draw(StallEntity stall, double distance, float partialTick, PoseStack pose, MultiBufferSource buffers) {
        MovingParts parts = of(stall);
        if (parts == null || stall.getLevel() == null) return;
        State state = STATES.get(stall);
        if (state == null || state.parts != parts) STATES.put(stall, state = new State(parts, stall.getBlockPos()));
        VertexConsumer solid = buffers.getBuffer(ClientServices.CLIENT.movingLayer(false)), cutout = buffers.getBuffer(ClientServices.CLIENT.movingLayer(true));
        draw(state, stall.getLevel(), stall.getBlockPos(), stall.facing(), stall.look().data(), distance, true, partialTick, pose.last().pose(), solid, cutout, null);
    }

    /** @param runs otherwise its clock stands, @param place from the corner of the main part to where it is drawn */
    static void draw(State state, Level level, BlockPos main, Direction facing, StallData data, double distance, boolean runs, float partialTick, Matrix4f place, VertexConsumer solid, VertexConsumer cutout, @Nullable MovingParts.Growth growth) {
        MovingParts parts = state.parts;
        int most = ClientServices.CLIENT.stallMotionDistance();
        if (runs) state.clock.tick(now(partialTick), distance <= most);
        if (most == 0) parts.pose().rest().finish();
        else state.clock.pose(parts.pose());
        parts.keepMoving();
        parts.draw(solid, cutout, TO_WORLD[facing.get2DDataValue()], place, shades(level, facing), data.keeper() == StallData.Keeper.MERCHANT, data.light() == StallData.Light.OFF, lights(state, level, main, facing), growth);
    }

    private static MovingParts.Shades shades(Level level, Direction wanted) {
        if (looks != shadedAt) for (Direction facing : FACINGS) SHADES[facing.get2DDataValue()] = MovingParts.Shades.of(level, facing);
        shadedAt = looks;
        return SHADES[wanted.get2DDataValue()];
    }

    /** From the same blocks as the parts beside them that stand still. Once a tick is enough. */
    private static int[] lights(State state, Level level, BlockPos main, Direction facing) {
        if (looks == state.litAt) return state.lights;
        state.litAt = looks;
        for (int i = 0; i < state.lights.length; i++) state.lights[i] = LevelRenderer.getLightColor(level, main.offset(StallSpace.offset(facing, state.parts.places[i])));
        return state.lights;
    }
}
