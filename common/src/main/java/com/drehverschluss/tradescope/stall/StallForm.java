package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.look.Looks;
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
import net.minecraft.util.StringRepresentable;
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

    /** What a stall shows, with everything that is missing replaced. The look of an owner may have no form of its own: then it stands like a market stall and only has other colors. */
    public static StallData shown(RegistryAccess registries, StallData data) {
        StallData visible = data.visible();
        return data.showsLook() ? visible : visible.shownAs(known(registries, visible.form()));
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

    /** All forms merchants can have, also those of packs: the market stall first. Looks of owners are none, whether they are there right now or not. */
    public static List<ResourceLocation> all(RegistryAccess registries) {
        return registries.registryOrThrow(REGISTRY).keySet().stream().filter(form -> isForMerchants(registries, form)).sorted(Comparator.comparing((ResourceLocation form) -> !form.equals(StallData.MARKET)).thenComparing(Comparator.naturalOrder())).toList();
    }

    /** A pack may give a look the name of a profession: then it is both. */
    private static boolean isForMerchants(RegistryAccess registries, ResourceLocation form) {
        return form.equals(StallData.MARKET) || Looks.get(form) == null || get(registries, form).hasFigure() || !professions(registries, form).isEmpty();
    }

    /** The model has a figure of its own, so no villager stands there. */
    public boolean hasFigure() {
        return tiers.stream().anyMatch(Tier::hasFigure);
    }

    public static StallForm get(RegistryAccess registries, ResourceLocation form) {
        return registries.registryOrThrow(REGISTRY).getOrThrow(ResourceKey.create(REGISTRY, known(registries, form)));
    }

    public static Tier tier(RegistryAccess registries, StallData data) {
        return get(registries, data.visible().form()).tiers.get(data.tier() - 1);
    }

    /** One of the five sizes. All numbers are pixels as in the model files, see {@link StallSpace}. */
    public static final class Tier {
        /** Blocks a click may be beside somebody. */
        private static final double TOLERANCE = 0.05;
        private static final Codec<List<List<Double>>> BOXES = Codec.DOUBLE.listOf(6, 6).listOf();
        static final Codec<Tier> CODEC = RecordCodecBuilder.create(tier -> tier.group(
            Lamp.CODEC.listOf().fieldOf("lamps").forGetter(Tier::lamps),
            BOXES.fieldOf("boxes").forGetter(size -> size.boxes),
            BOXES.optionalFieldOf("loose_boxes", List.of()).forGetter(size -> size.looseBoxes),
            BOXES.optionalFieldOf("figure_boxes", List.of()).forGetter(size -> size.figureBoxes),
            BOXES.optionalFieldOf("outline", List.of()).forGetter(size -> size.outlineBoxes),
            Vec3.CODEC.optionalFieldOf("keeper").forGetter(Tier::keeper),
            Vec3.CODEC.optionalFieldOf("smoke").forGetter(Tier::smoke),
            Light.CODEC.listOf().optionalFieldOf("lights", List.of()).forGetter(Tier::lights),
            Spark.CODEC.listOf().optionalFieldOf("sparks", List.of()).forGetter(Tier::sparks)).apply(tier, Tier::new));

        private final List<Lamp> lamps;
        /** What stops somebody, what only can be aimed at (flags, garlands, small things on the counter), the figure of the model, and what the outline shows. */
        private final List<List<Double>> boxes, looseBoxes, figureBoxes, outlineBoxes;
        private final Optional<Vec3> keeper, smoke;
        private final List<Light> lights;
        private final List<Spark> sparks;
        /** By {@link #kind}, direction and part, made when they are needed. Two threads may both make one, they are equal. */
        private final VoxelShape[][][] shapes = new VoxelShape[6][4][StallSpace.PARTS];
        private final VoxelShape[][] whole = new VoxelShape[6][4];
        private final VoxelShape[] outlines = new VoxelShape[4];

        private Tier(List<Lamp> lamps, List<List<Double>> boxes, List<List<Double>> looseBoxes, List<List<Double>> figureBoxes, List<List<Double>> outlineBoxes, Optional<Vec3> keeper, Optional<Vec3> smoke, List<Light> lights, List<Spark> sparks) {
            this.lamps = lamps;
            this.boxes = boxes;
            this.looseBoxes = looseBoxes;
            this.figureBoxes = figureBoxes;
            this.outlineBoxes = outlineBoxes;
            this.keeper = keeper;
            this.smoke = smoke;
            this.lights = lights;
            this.sparks = sparks;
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

        /** What makes its surroundings bright besides the lamps: fire, lava, crystals. It always burns, unless the owner has turned the light off. */
        public List<Light> lights() {
            return lights;
        }

        /** Where flames and sparks rise. */
        public List<Spark> sparks() {
            return sparks;
        }

        /** With the figure of the model while it is there, and with everything that hangs around and stops nobody. The owner and a villager stop nobody either, but the crosshair finds them. */
        private static int kind(StallData data, boolean loose) {
            int who = switch (data.keeper()) {
                case NOBODY -> 0;
                case MERCHANT -> 1;
                case VILLAGER -> loose ? 2 : 0;
                case OWNER -> loose ? 3 : 0;
            };
            return who + (loose ? 2 : 0);
        }

        /** Whoever stands behind the counter with a hat, in pixels: the figure of the model, or somebody in its place. The arms of a player hang beside the body. */
        private List<List<Double>> somebody(StallData data) {
            if (data.keeper() == StallData.Keeper.MERCHANT) return figureBoxes;
            if (data.keeper() == StallData.Keeper.NOBODY || keeper.isEmpty()) return List.of();
            Vec3 at = keeper.get();
            List<Double> body = List.of(at.x - 5, at.y, at.z - 5, at.x + 5, at.y + 33, at.z + 5);
            return data.keeper() == StallData.Keeper.OWNER ? List.of(body, List.of(at.x - 8, at.y + 12, at.z - 2, at.x + 8, at.y + 24, at.z + 2)) : List.of(body);
        }

        public boolean hasFigure() {
            return !figureBoxes.isEmpty();
        }

        /** Is this point on whoever stands there, or as good as? Seen from the corner of the main part. The client says where it has clicked, and numbers get rounded on their way. */
        public boolean isAtKeeper(StallData data, Direction facing, Vec3 point) {
            return somebody(data).stream().anyMatch(box -> box(box, facing).inflate(TOLERANCE).contains(point));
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
            VoxelShape[] sides = whole[kind(data, aim)];
            int side = facing.get2DDataValue();
            if (sides[side] == null) {
                VoxelShape shape = join(Shapes.empty(), boxes, facing);
                if (aim) shape = join(shape, looseBoxes, facing);
                // Only the figure of the model stops somebody
                if (aim || data.keeper() == StallData.Keeper.MERCHANT) shape = join(shape, somebody(data), facing);
                sides[side] = shape.optimize();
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
            for (List<Double> box : boxes) shape = Shapes.joinUnoptimized(shape, Shapes.create(box(box, facing)), BooleanOp.OR);
            return shape;
        }

        private static AABB box(List<Double> box, Direction facing) {
            return new AABB(StallSpace.toWorld(facing, box.get(0), box.get(1), box.get(2)), StallSpace.toWorld(facing, box.get(3), box.get(4), box.get(5)));
        }
    }

    /** The brightest thing in one part, as bright as a block that shines like that. */
    public record Light(Vec3 at, int level) {
        static final Codec<Light> CODEC = RecordCodecBuilder.create(light -> light.group(Vec3.CODEC.fieldOf("at").forGetter(Light::at), Codec.intRange(1, 15).fieldOf("level").forGetter(Light::level)).apply(light, Light::new));

        public int part() {
            return StallSpace.partAt(at.x, at.y, at.z);
        }
    }

    public record Spark(Kind kind, Vec3 at) {
        /** A fire, a fire of souls, an end rod, and lava that falls. */
        public enum Kind implements StringRepresentable {
            FLAME, SOUL_FLAME, END_ROD, LAVA;

            static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);

            @Override
            public String getSerializedName() {
                return name().toLowerCase(java.util.Locale.ROOT);
            }
        }

        static final Codec<Spark> CODEC = RecordCodecBuilder.create(spark -> spark.group(Kind.CODEC.fieldOf("kind").forGetter(Spark::kind), Vec3.CODEC.fieldOf("at").forGetter(Spark::at)).apply(spark, Spark::new));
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
