package com.drehverschluss.tradescope.client.stall;

import com.drehverschluss.tradescope.client.ClientServices;
import com.drehverschluss.tradescope.skin.motion.Motion;
import com.drehverschluss.tradescope.skin.motion.MotionClock;
import com.drehverschluss.tradescope.network.stall.ControlMoved;
import com.drehverschluss.tradescope.stall.ControlLog;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallForm;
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
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * Dragons, crystals and heads of the stalls in the world: draws them and keeps a clock for every stall. All of them come into two layers of their own that are drawn once
 * together, so many stalls cost little.
 */
public final class StallMotions {
    /** What is known about one stall. With another skin or level, or after a reload, it begins anew. */
    static final class State {
        private final MovingParts parts;
        private final MotionClock clock;
        private final int[] lights;
        private long litAt = Long.MIN_VALUE;
        private final ControlLog controls;
        /** How much of what is in there has been shown. */
        private int seen;

        /** @param controls of the stall, never the stall itself: it would stay in memory */
        State(MovingParts parts, BlockPos pos, ControlLog controls) {
            this.parts = parts;
            this.controls = controls;
            // A random number of its own for every place, also for places beside each other
            clock = new MotionClock(parts.motion, parts.pause(), new SplittableRandom(pos.asLong()).nextDouble(), new SplittableRandom(), controls::isOn);
            lights = new int[parts.places.length];
        }

        /** After its clock: what was clicked since the last picture. A stall nobody has drawn yet joins in where it is by now. @param near otherwise it only stands as it is in the end */
        private void clicked(double now, boolean near) {
            if (seen == controls.count()) return;
            controls.moved().forEach((name, moved) -> {
                if (moved.number() <= seen) return;
                if (moved.atOnce() || !near) clock.jump(name, moved.on());
                else clock.click(name, moved.on(), Math.max(0, now - moved.at()));
            });
            seen = controls.count();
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
        StallSounds.tick(now(0));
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
        return anew || state == null || state.parts != parts ? new State(parts, stall.getBlockPos(), stall.controls()) : state;
    }

    /** From now on this stall goes on with it. */
    static void keep(StallEntity stall, State state) {
        STATES.put(stall, state);
    }

    /** Somebody has clicked a part of a stall. It is heard and remembered whether the stall is in the picture or not. */
    public static void receive(ControlMoved moved) {
        Level level = Minecraft.getInstance().level;
        if (level == null || !(level.getBlockEntity(moved.main()) instanceof StallEntity stall)) return;
        StallForm.Control control = stall.tier().controls().get(moved.control());
        if (control == null) return;
        stall.controls().happened(moved.control(), moved.on(), control.isSwitch(), now(0));
        MovingParts parts = of(stall);
        Motion.Control motion = parts == null ? null : parts.motion.controls().get(moved.control());
        if (motion != null && (moved.on() || motion.isSwitch())) StallSounds.play(stall, moved.control(), (moved.on() ? motion.on() : motion.off()).sounds(), now(0));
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
        if (state == null || state.parts != parts) STATES.put(stall, state = new State(parts, stall.getBlockPos(), stall.controls()));
        VertexConsumer solid = buffers.getBuffer(ClientServices.CLIENT.movingLayer(false)), cutout = buffers.getBuffer(ClientServices.CLIENT.movingLayer(true));
        draw(state, stall.getLevel(), stall.getBlockPos(), stall.facing(), stall.look(), distance, true, partialTick, pose.last().pose(), solid, cutout, null);
    }

    /** @param runs otherwise its clock stands, @param place from the corner of the main part to where it is drawn */
    static void draw(State state, Level level, BlockPos main, Direction facing, StallEntity.Look look, double distance, boolean runs, float partialTick, Matrix4f place, VertexConsumer solid, VertexConsumer cutout, @Nullable MovingParts.Growth growth) {
        MovingParts parts = state.parts;
        int most = ClientServices.CLIENT.stallMotionDistance();
        boolean near = most > 0 && distance <= most;
        state.clock.tick(now(partialTick), runs && near); // a click counts at once, also while the stall is still growing
        state.clicked(now(partialTick), near);
        if (most == 0) state.clock.still(parts.pose());
        else state.clock.pose(parts.pose());
        parts.keepMoving();
        // Usually everything is counted from the camera. Not in the windows of other mods, and a shadow shows what the player does not see
        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        boolean fromEye = Math.abs(place.m30() + eye.x - main.getX()) < 0.05 && Math.abs(place.m31() + eye.y - main.getY()) < 0.05 && Math.abs(place.m32() + eye.z - main.getZ()) < 0.05
            && place.m00() > 0.99F && place.m11() > 0.99F && place.m22() > 0.99F && !ShaderBlocks.mayBeShadow();
        parts.draw(solid, cutout, TO_WORLD[facing.get2DDataValue()], place, shades(level, facing), look.data().keeper() == StallData.Keeper.MERCHANT, look.shine(), lights(state, level, main, facing), growth, fromEye);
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
        for (int i = 0; i < state.lights.length; i++) state.lights[i] = StallLight.atMost(LevelRenderer.getLightColor(level, main.offset(StallSpace.offset(facing, state.parts.places[i]))));
        return state.lights;
    }
}
