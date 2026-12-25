package com.drehverschluss.tradescope.market;

import com.drehverschluss.tradescope.stall.StallSpace;
import com.drehverschluss.tradescope.stall.Stalls;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * One marked rectangle of a marketplace. All numbers are blocks of the ground, a stall stands one above.
 *
 * @param low  the lower one of the two corners, the ground may be {@link #UNEVEN} blocks deeper
 * @param high the higher one, the ground may be as many blocks higher
 */
public record Area(ResourceKey<Level> dimension, int minX, int minZ, int maxX, int maxZ, int low, int high) {
    /** The smallest side, and the size of a plot for a single stall. */
    public static final int SMALLEST = 3;
    public static final int UNEVEN = 3;

    public static final Codec<Area> CODEC = RecordCodecBuilder.create(area -> area.group(
        ResourceKey.codec(Registries.DIMENSION).fieldOf("dimension").forGetter(Area::dimension),
        Codec.INT.fieldOf("min_x").forGetter(Area::minX), Codec.INT.fieldOf("min_z").forGetter(Area::minZ),
        Codec.INT.fieldOf("max_x").forGetter(Area::maxX), Codec.INT.fieldOf("max_z").forGetter(Area::maxZ),
        Codec.INT.fieldOf("low").forGetter(Area::low), Codec.INT.fieldOf("high").forGetter(Area::high)).apply(area, Area::new));
    public static final StreamCodec<FriendlyByteBuf, Area> STREAM_CODEC = StreamCodec.of((buffer, area) -> {
        buffer.writeResourceKey(area.dimension);
        for (int number : new int[] {area.minX, area.minZ, area.maxX, area.maxZ, area.low, area.high}) buffer.writeVarInt(number);
    }, buffer -> new Area(buffer.readResourceKey(Registries.DIMENSION), buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt()));

    /** How much of a stall is in here. */
    public enum Fit { NOTHING, PART, WHOLE }

    /** Between two blocks of the ground. The same one twice is the middle of a plot. */
    public static Area of(ResourceKey<Level> dimension, BlockPos one, BlockPos other) {
        int more = one.equals(other) ? 1 : 0;
        return new Area(dimension, Math.min(one.getX(), other.getX()) - more, Math.min(one.getZ(), other.getZ()) - more, Math.max(one.getX(), other.getX()) + more, Math.max(one.getZ(), other.getZ()) + more,
            Math.min(one.getY(), other.getY()), Math.max(one.getY(), other.getY()));
    }

    public int width() {
        return maxX - minX + 1;
    }

    public int depth() {
        return maxZ - minZ + 1;
    }

    public boolean isLargeEnough() {
        return width() >= SMALLEST && depth() >= SMALLEST;
    }

    /** For exactly one stall, which turns freely in it. Everything else is an open market with ways between the stalls. */
    public boolean isPlot() {
        return width() == SMALLEST && depth() == SMALLEST;
    }

    public boolean contains(BlockPos ground) {
        return ground.getX() >= minX && ground.getX() <= maxX && ground.getZ() >= minZ && ground.getZ() <= maxZ && ground.getY() >= low - UNEVEN && ground.getY() <= high + UNEVEN;
    }

    public boolean overlaps(Area other) {
        return dimension.equals(other.dimension) && minX <= other.maxX && maxX >= other.minX && minZ <= other.maxZ && maxZ >= other.minZ
            && low - UNEVEN <= other.high + UNEVEN && high + UNEVEN >= other.low - UNEVEN;
    }

    public Fit fit(Stalls.Spot spot) {
        int inside = 0, all = StallSpace.WIDTH * StallSpace.DEPTH;
        for (int part = 0; part < all; part++) if (contains(spot.main().offset(StallSpace.offset(spot.facing(), part)).below())) inside++;
        return inside == 0 ? Fit.NOTHING : inside == all ? Fit.WHOLE : Fit.PART;
    }

    /** Blocks between this place and the nearest edge, 0 inside. Heights do not count. */
    public double distance(double x, double z) {
        return Math.hypot(Math.max(0, Math.max(minX - x, x - maxX - 1)), Math.max(0, Math.max(minZ - z, z - maxZ - 1)));
    }
}
