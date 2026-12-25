package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.Constants;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * What both sides know about a kind of stall, one file each: data/&lt;namespace&gt;/tradescope/stall_form/&lt;name&gt;.json. How it looks is a matter
 * of the client: assets/&lt;namespace&gt;/tradescope/stalls/&lt;name&gt;_&lt;tier&gt;.json. A new stall needs only these files.
 */
public record StallForm(List<Tier> tiers) {
    public static final ResourceKey<Registry<StallForm>> REGISTRY = ResourceKey.createRegistryKey(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "stall_form"));
    public static final Codec<StallForm> CODEC = RecordCodecBuilder.create(form -> form.group(
        Tier.CODEC.listOf(StallData.TIERS, StallData.TIERS).fieldOf("tiers").forGetter(StallForm::tiers)).apply(form, StallForm::new));

    /** The form a stall really has: everything without a form of its own is a market stall. The only place that decides this. */
    public static ResourceLocation known(RegistryAccess registries, ResourceLocation form) {
        return registries.registryOrThrow(REGISTRY).containsKey(form) ? form : StallData.MARKET;
    }

    public static Tier tier(RegistryAccess registries, StallData data) {
        return registries.registryOrThrow(REGISTRY).getOrThrow(ResourceKey.create(REGISTRY, known(registries, data.form()))).tiers.get(data.tier() - 1);
    }

    /** One of the five sizes. All numbers are pixels as in the model files, see {@link StallSpace}. */
    public static final class Tier {
        private static final Codec<List<List<Double>>> BOXES = Codec.DOUBLE.listOf(6, 6).listOf();
        static final Codec<Tier> CODEC = RecordCodecBuilder.create(tier -> tier.group(
            Lamp.CODEC.listOf().fieldOf("lamps").forGetter(Tier::lamps),
            BOXES.fieldOf("boxes").forGetter(size -> size.boxes),
            BOXES.optionalFieldOf("figure_boxes", List.of()).forGetter(size -> size.figureBoxes),
            Vec3.CODEC.optionalFieldOf("keeper").forGetter(Tier::keeper),
            Vec3.CODEC.optionalFieldOf("smoke").forGetter(Tier::smoke)).apply(tier, Tier::new));

        private final List<Lamp> lamps;
        private final List<List<Double>> boxes, figureBoxes;
        private final Optional<Vec3> keeper, smoke;
        /** Without and with the figure of the model, by direction and part, made when they are needed. Two threads may both make one, they are equal. */
        private final VoxelShape[][][] shapes = new VoxelShape[2][4][StallSpace.PARTS];
        private final VoxelShape[][] whole = new VoxelShape[2][4];

        private Tier(List<Lamp> lamps, List<List<Double>> boxes, List<List<Double>> figureBoxes, Optional<Vec3> keeper, Optional<Vec3> smoke) {
            this.lamps = lamps;
            this.boxes = boxes;
            this.figureBoxes = figureBoxes;
            this.keeper = keeper;
            this.smoke = smoke;
        }

        public List<Lamp> lamps() {
            return lamps;
        }

        /** Where somebody behind the counter stands. */
        public Optional<Vec3> keeper() {
            return keeper;
        }

        /** Where smoke rises from a chimney. */
        public Optional<Vec3> smoke() {
            return smoke;
        }

        /** What one part stops, seen from its corner. */
        public VoxelShape shape(StallData data, Direction facing, int part) {
            VoxelShape[] parts = shapes[data.keeper() == StallData.Keeper.MERCHANT ? 1 : 0][facing.get2DDataValue()];
            if (parts[part] == null) {
                BlockPos offset = StallSpace.offset(facing, part);
                parts[part] = Shapes.join(whole(data, facing).move(-offset.getX(), -offset.getY(), -offset.getZ()), Shapes.block(), BooleanOp.AND).optimize();
            }
            return parts[part];
        }

        /** The whole stall, seen from the corner of the main part. */
        public VoxelShape whole(StallData data, Direction facing) {
            boolean figure = data.keeper() == StallData.Keeper.MERCHANT;
            VoxelShape[] sides = whole[figure ? 1 : 0];
            int side = facing.get2DDataValue();
            if (sides[side] == null) {
                VoxelShape shape = join(Shapes.empty(), boxes, facing);
                sides[side] = (figure ? join(shape, figureBoxes, facing) : shape).optimize();
            }
            return sides[side];
        }

        private static VoxelShape join(VoxelShape shape, List<List<Double>> boxes, Direction facing) {
            for (List<Double> box : boxes) shape = Shapes.joinUnoptimized(shape, Shapes.create(new AABB(
                StallSpace.toWorld(facing, box.get(0), box.get(1), box.get(2)), StallSpace.toWorld(facing, box.get(3), box.get(4), box.get(5)))), BooleanOp.OR);
            return shape;
        }
    }

    /** A real block of the game that hangs or stands in the stall. Only its picture and its light, never the block itself. {@code at}: its corner. */
    public record Lamp(BlockState block, Vec3 at) {
        static final Codec<Lamp> CODEC = RecordCodecBuilder.create(lamp -> lamp.group(
            BlockState.CODEC.fieldOf("block").forGetter(Lamp::block), Vec3.CODEC.fieldOf("at").forGetter(Lamp::at)).apply(lamp, Lamp::new));

        /** Candles go on and off, a lantern has no such state and always burns. */
        public boolean switches() {
            return block.hasProperty(BlockStateProperties.LIT);
        }

        public BlockState shown(boolean burning) {
            return switches() ? block.setValue(BlockStateProperties.LIT, burning) : block;
        }

        /** The part that shines, a quarter of a block above the bottom of the lamp. */
        public int part() {
            return StallSpace.partAt(at.x + 8, at.y + 4, at.z + 8);
        }
    }
}
