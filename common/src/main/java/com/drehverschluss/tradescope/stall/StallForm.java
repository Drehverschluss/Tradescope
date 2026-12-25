package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.trader.Traders;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.npc.VillagerProfession;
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

    /**
     * The stall of a profession. A pack can bring one for every profession, also of other mods: a form with exactly its id. Those of the game have theirs in Tradescope, all
     * others get the market stall.
     */
    public static ResourceLocation of(RegistryAccess registries, VillagerProfession profession) {
        ResourceLocation id = BuiltInRegistries.VILLAGER_PROFESSION.getKey(profession);
        if (registries.registryOrThrow(REGISTRY).containsKey(id) || !id.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE)) return known(registries, id);
        return known(registries, ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, profession == VillagerProfession.FISHERMAN ? "fisher" : id.getPath()));
    }

    /** The professions whose stall this is, only those that trade. The market stall is for all without one of their own, there it is any of the game. */
    public static List<VillagerProfession> professions(RegistryAccess registries, ResourceLocation form) {
        boolean market = form.equals(StallData.MARKET);
        return Traders.professions().stream().filter(one -> market ? BuiltInRegistries.VILLAGER_PROFESSION.getKey(one).getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE) : of(registries, one).equals(form)).toList();
    }

    /** All forms, also those of packs: the market stall first. */
    public static List<ResourceLocation> all(RegistryAccess registries) {
        return registries.registryOrThrow(REGISTRY).keySet().stream().sorted(Comparator.comparing((ResourceLocation form) -> !form.equals(StallData.MARKET)).thenComparing(Comparator.naturalOrder())).toList();
    }

    /** The model has a figure of its own, so no villager stands there. */
    public boolean hasFigure() {
        return tiers.stream().anyMatch(tier -> !tier.figureBoxes.isEmpty());
    }

    public static StallForm get(RegistryAccess registries, ResourceLocation form) {
        return registries.registryOrThrow(REGISTRY).getOrThrow(ResourceKey.create(REGISTRY, known(registries, form)));
    }

    public static Tier tier(RegistryAccess registries, StallData data) {
        return get(registries, data.form()).tiers.get(data.tier() - 1);
    }

    /** One of the five sizes. All numbers are pixels as in the model files, see {@link StallSpace}. */
    public static final class Tier {
        private static final Codec<List<List<Double>>> BOXES = Codec.DOUBLE.listOf(6, 6).listOf();
        static final Codec<Tier> CODEC = RecordCodecBuilder.create(tier -> tier.group(
            Lamp.CODEC.listOf().fieldOf("lamps").forGetter(Tier::lamps),
            BOXES.fieldOf("boxes").forGetter(size -> size.boxes),
            BOXES.optionalFieldOf("loose_boxes", List.of()).forGetter(size -> size.looseBoxes),
            BOXES.optionalFieldOf("figure_boxes", List.of()).forGetter(size -> size.figureBoxes),
            BOXES.optionalFieldOf("outline", List.of()).forGetter(size -> size.outlineBoxes),
            Vec3.CODEC.optionalFieldOf("keeper").forGetter(Tier::keeper),
            Vec3.CODEC.optionalFieldOf("smoke").forGetter(Tier::smoke)).apply(tier, Tier::new));

        private final List<Lamp> lamps;
        /** What stops somebody, what only can be aimed at (flags, garlands, small things on the counter), the figure of the model, and what the outline shows. */
        private final List<List<Double>> boxes, looseBoxes, figureBoxes, outlineBoxes;
        private final Optional<Vec3> keeper, smoke;
        /** By {@link #kind}, direction and part, made when they are needed. Two threads may both make one, they are equal. */
        private final VoxelShape[][][] shapes = new VoxelShape[5][4][StallSpace.PARTS];
        private final VoxelShape[][] whole = new VoxelShape[5][4];
        private final VoxelShape[] outlines = new VoxelShape[4];

        private Tier(List<Lamp> lamps, List<List<Double>> boxes, List<List<Double>> looseBoxes, List<List<Double>> figureBoxes, List<List<Double>> outlineBoxes, Optional<Vec3> keeper, Optional<Vec3> smoke) {
            this.lamps = lamps;
            this.boxes = boxes;
            this.looseBoxes = looseBoxes;
            this.figureBoxes = figureBoxes;
            this.outlineBoxes = outlineBoxes;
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

        /** With the figure of the model while it is there, and with everything that hangs around and stops nobody. The owner and a villager stop nobody either, but whoever clicks them means the stall. */
        private static int kind(StallData data, boolean loose) {
            return (data.keeper() == StallData.Keeper.MERCHANT ? 1 : data.keeper() != StallData.Keeper.NOBODY && loose ? 2 : 0) + (loose ? 2 : 0);
        }

        /** Somebody behind the counter with a hat, in sixteenths. */
        private static List<Double> somebody(Vec3 at) {
            return List.of(at.x - 5, at.y, at.z - 5, at.x + 5, at.y + 33, at.z + 5);
        }

        /** One part, seen from its corner. @param aim what the crosshair finds, otherwise what stops somebody */
        public VoxelShape shape(StallData data, Direction facing, int part, boolean aim) {
            VoxelShape[] parts = shapes[kind(data, aim)][facing.get2DDataValue()];
            if (parts[part] == null) {
                BlockPos offset = StallSpace.offset(facing, part);
                parts[part] = Shapes.join(whole(data, facing, aim).move(-offset.getX(), -offset.getY(), -offset.getZ()), Shapes.block(), BooleanOp.AND).optimize();
            }
            return parts[part];
        }

        /** Everything of the stall that stops somebody, seen from the corner of the main part. */
        public VoxelShape whole(StallData data, Direction facing) {
            return whole(data, facing, false);
        }

        private VoxelShape whole(StallData data, Direction facing, boolean aim) {
            boolean figure = data.keeper() == StallData.Keeper.MERCHANT;
            VoxelShape[] sides = whole[kind(data, aim)];
            int side = facing.get2DDataValue();
            if (sides[side] == null) {
                VoxelShape shape = join(Shapes.empty(), boxes, facing);
                if (aim) shape = join(shape, looseBoxes, facing);
                if (kind(data, aim) == 4 && keeper.isPresent()) shape = join(shape, List.of(somebody(keeper.get())), facing);
                sides[side] = (figure ? join(shape, figureBoxes, facing) : shape).optimize();
            }
            return sides[side];
        }

        /** The lines around a stall somebody looks at: its counter and its posts, exactly on their edges. A stall of a pack that does not say it shows everything there is. */
        public VoxelShape outline(StallData data, Direction facing) {
            if (outlineBoxes.isEmpty()) return whole(data, facing, true);
            int side = facing.get2DDataValue();
            if (outlines[side] == null) outlines[side] = join(Shapes.empty(), outlineBoxes, facing).optimize();
            return outlines[side];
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
