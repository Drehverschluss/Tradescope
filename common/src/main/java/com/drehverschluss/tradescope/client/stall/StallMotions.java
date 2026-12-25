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

/**
 * Dragons, crystals and heads of the stalls in the world: draws them and keeps a clock for every stall. All of them come into two layers of their own that are drawn once
 * together, so many stalls cost little.
 */
public final class StallMotions {
    /** What is known about one stall. With another look or level, or after a reload, it begins anew. */
    private static final class State {
        private final MovingParts parts;
        private final MotionClock clock;
        private final int[] lights;
        private long litAt = Long.MIN_VALUE;

        private State(MovingParts parts, BlockPos pos) {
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
    private static double now(float partialTick) {
        return (ticks + partialTick) / 20;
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
        int most = ClientServices.CLIENT.stallMotionDistance();
        state.clock.tick(now(partialTick), distance <= most);
        if (most == 0) parts.pose().rest().finish();
        else state.clock.pose(parts.pose());
        StallData data = stall.look().data();
        parts.keepMoving();
        VertexConsumer solid = buffers.getBuffer(ClientServices.CLIENT.movingLayer(false)), cutout = buffers.getBuffer(ClientServices.CLIENT.movingLayer(true));
        parts.draw(solid, cutout, TO_WORLD[stall.facing().get2DDataValue()], pose.last().pose(), shades(stall), data.keeper() == StallData.Keeper.MERCHANT, data.light() == StallData.Light.OFF, lights(stall, state));
    }

    private static MovingParts.Shades shades(StallEntity stall) {
        if (looks != shadedAt) for (Direction facing : FACINGS) SHADES[facing.get2DDataValue()] = MovingParts.Shades.of(stall.getLevel(), facing);
        shadedAt = looks;
        return SHADES[stall.facing().get2DDataValue()];
    }

    /** From the same blocks as the parts beside them that stand still. Once a tick is enough. */
    private static int[] lights(StallEntity stall, State state) {
        if (looks == state.litAt) return state.lights;
        state.litAt = looks;
        for (int i = 0; i < state.lights.length; i++) state.lights[i] = LevelRenderer.getLightColor(stall.getLevel(), stall.getBlockPos().offset(StallSpace.offset(stall.facing(), state.parts.places[i])));
        return state.lights;
    }
}
