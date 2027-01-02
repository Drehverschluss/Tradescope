package com.drehverschluss.tradescope.client.stall;

import com.drehverschluss.tradescope.stall.StallSpace;
import java.util.Arrays;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The light of lamps and fire on everything at a stall that does not shine by itself, only while a shader pack is on. The game gives every block of a stall one light, 15 where a lantern
 * hangs. Shaders make twice as much of every level, and take 15 for something that shines. So here it is never more than beside a real lantern, and every corner gets a mix
 * of the blocks around it: then there is no edge where one block ends.
 */
public final class StallLight {
    /** The chunks of Sodium take their light from here if its block renderer is one of these. */
    public interface Chunks {}

    private static final int MOST = 14, LEVEL = 16;
    /** How many blocks away from its own a corner can lie. Sodium knows no more of the world around a section. */
    private static final int REACH = 2;
    private static final byte UNKNOWN = -1, SOLID = -2;
    /** Larger than every color index of a model. */
    private static final int LAMPS = 1 << 24;
    private final BlockAndTintGetter level;
    private final int x, y, z, wide, high;
    private final byte[] known;

    private StallLight(BlockAndTintGetter level, BlockPos from, int wide, int high) {
        this.level = level;
        x = from.getX();
        y = from.getY();
        z = from.getZ();
        this.wide = wide;
        this.high = high;
        known = new byte[wide * wide * high];
        Arrays.fill(known, UNKNOWN);
    }

    /** For one part of a stall, null without shaders. Called on other threads. */
    @Nullable
    public static StallLight ofPart(BlockAndTintGetter level, BlockPos pos) {
        return ShaderBlocks.isLightOurs() ? new StallLight(level, pos.offset(-REACH, -REACH, -REACH), 2 * REACH + 1, 2 * REACH + 1) : null;
    }

    /** For a whole stall, null without shaders. */
    @Nullable
    static StallLight ofStall(BlockAndTintGetter level, BlockPos main) {
        return ShaderBlocks.isLightOurs() ? new StallLight(level, main.offset(-1 - REACH, -REACH, -1 - REACH), 2 * REACH + 3, StallSpace.HEIGHT + 2 * REACH) : null;
    }

    /** The color index of its faces in the chunk, so that they are known again there. */
    public static int mark(BlockState lamp) {
        return LAMPS + Block.getId(lamp);
    }

    /** Null: it is no lamp. */
    @Nullable
    public static BlockState lamp(int mark) {
        return mark < LAMPS ? null : Block.stateById(mark - LAMPS);
    }

    /** What the shader pack calls it. */
    public static int id(@Nullable BlockState lamp) {
        return lamp == null ? ShaderBlocks.SHINING : ShaderBlocks.id(lamp);
    }

    /** Iris before 1.8.13 is told through the buffers of the chunk which block a face belongs to, later versions through the renderer. */
    public static boolean doBuffersListen() {
        return ShaderBlocks.doBuffersListen();
    }

    /** For everything that has only one light. */
    static int atMost(int light) {
        return ShaderBlocks.isLightOurs() ? light & 0xFFFF0000 | Math.min(light & 0xFFFF, MOST * LEVEL) : light;
    }

    /**
     * @param light what the game says, only its light of the sky counts, @param part the block the face belongs to, @param atX from the corner of that block
     * @param lamp  the face belongs to this one: a lamp is at least as bright as it shines
     */
    public int at(int light, BlockPos part, float atX, float atY, float atZ, @Nullable BlockState lamp) {
        int block = mixed(part.getX() - x, part.getY() - y, part.getZ() - z, atX - 0.5F, atY - 0.5F, atZ - 0.5F);
        return light & 0xFFFF0000 | (lamp == null ? block : Math.max(block, lamp.getLightEmission() * LEVEL));
    }

    private int mixed(int inX, int inY, int inZ, float fromX, float fromY, float fromZ) {
        int lowX = Mth.floor(fromX), lowY = Mth.floor(fromY), lowZ = Mth.floor(fromZ);
        float sum = 0, all = 0;
        for (int corner = 0; corner < 8; corner++) {
            int stepX = corner & 1, stepY = corner >> 1 & 1, stepZ = corner >> 2;
            float much = part(fromX - lowX, stepX) * part(fromY - lowY, stepY) * part(fromZ - lowZ, stepZ);
            if (much <= 0) continue;
            int light = of(inX + Mth.clamp(lowX + stepX, -REACH, REACH), inY + Mth.clamp(lowY + stepY, -REACH, REACH), inZ + Mth.clamp(lowZ + stepZ, -REACH, REACH));
            if (light == SOLID) continue; // it is dark in there, but nobody sees that
            sum += light * much;
            all += much;
        }
        return Math.round((all > 0.001F ? sum / all : Math.max(0, of(inX, inY, inZ))) * LEVEL);
    }

    private static float part(float between, int step) {
        return step == 0 ? 1 - between : between;
    }

    private int of(int atX, int atY, int atZ) {
        int index = (atY * wide + atZ) * wide + atX;
        if (known[index] == UNKNOWN) {
            BlockPos pos = new BlockPos(x + atX, y + atY, z + atZ);
            known[index] = level.getBlockState(pos).isSolidRender(level, pos) ? SOLID : (byte) Math.min(MOST, level.getBrightness(LightLayer.BLOCK, pos));
        }
        return known[index];
    }
}
