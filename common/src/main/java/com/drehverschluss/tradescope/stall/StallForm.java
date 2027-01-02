package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.skin.Skins;
import com.drehverschluss.tradescope.skin.Requires;
import com.drehverschluss.tradescope.trader.Traders;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * What both sides know about a kind of stall, one file each: data/&lt;namespace&gt;/tradescope/shop_form/&lt;name&gt;.json. How it looks is a matter
 * of the client: assets/&lt;namespace&gt;/tradescope/shops/&lt;name&gt;_&lt;tier&gt;.json. A new stall needs only these files.
 *
 * @param requires mods. As long as one of them is missing, this form counts as not there
 */
public record StallForm(List<String> requires, List<Tier> tiers) {
    public static final ResourceKey<Registry<StallForm>> REGISTRY = ResourceKey.createRegistryKey(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "shop_form"));
    public static final Codec<StallForm> CODEC = RecordCodecBuilder.create(form -> form.group(
        Codec.withAlternative(Codec.STRING.listOf(), Codec.STRING, List::of).optionalFieldOf(Requires.WORD, List.of()).forGetter(StallForm::requires),
        Tier.CODEC.listOf(StallData.TIERS, StallData.TIERS).fieldOf("tiers").forGetter(StallForm::tiers)).apply(form, StallForm::new));

    /** The form a stall really has: everything without a form of its own is a market stall. The only place that decides this. */
    public static ResourceLocation known(RegistryAccess registries, ResourceLocation form) {
        return isThere(registries, form) ? form : StallData.MARKET;
    }

    private static boolean isThere(RegistryAccess registries, ResourceLocation form) {
        StallForm found = registries.registryOrThrow(REGISTRY).get(form);
        return found != null && Requires.areThere(found.requires);
    }

    /** What a stall shows, with everything that is missing replaced. The look of an owner may have no form of its own: then it stands like a market stall and only has other colors. */
    public static StallData shown(RegistryAccess registries, StallData data) {
        StallData visible = data.visible();
        return data.showsSkin() ? visible : visible.shownAs(known(registries, visible.form()));
    }

    /**
     * The stall of a profession. A pack can bring one for every profession, also of other mods: a form with exactly its id. Those of the game have theirs in Tradescope, all
     * others get the market stall.
     */
    public static ResourceLocation of(RegistryAccess registries, VillagerProfession profession) {
        ResourceLocation id = BuiltInRegistries.VILLAGER_PROFESSION.getKey(profession);
        if (isThere(registries, id) || !id.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE)) return known(registries, id);
        return known(registries, ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, profession == VillagerProfession.FISHERMAN ? "fisher" : id.getPath()));
    }

    /** The professions whose stall this is, only those that trade. The market stall is for all without one of their own, there it is any of the game. */
    public static List<VillagerProfession> professions(RegistryAccess registries, ResourceLocation form) {
        boolean market = form.equals(StallData.MARKET);
        return Traders.professions().stream().filter(one -> market ? BuiltInRegistries.VILLAGER_PROFESSION.getKey(one).getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE) : of(registries, one).equals(form)).toList();
    }

    /** All forms merchants can have, also those of packs: the market stall first. Looks of owners are none, whether they are there right now or not. */
    public static List<ResourceLocation> all(RegistryAccess registries) {
        return registries.registryOrThrow(REGISTRY).keySet().stream().filter(form -> isThere(registries, form) && isForMerchants(registries, form)).sorted(Comparator.comparing((ResourceLocation form) -> !form.equals(StallData.MARKET)).thenComparing(Comparator.naturalOrder())).toList();
    }

    /** A pack may give a skin the name of a profession: then it is both. */
    private static boolean isForMerchants(RegistryAccess registries, ResourceLocation form) {
        return form.equals(StallData.MARKET) || Skins.get(form) == null || get(registries, form).hasFigure() || !professions(registries, form).isEmpty();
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
            Spark.CODEC.listOf().optionalFieldOf("sparks", List.of()).forGetter(Tier::sparks),
            Codec.unboundedMap(Codec.STRING, Control.CODEC).optionalFieldOf("controls", Map.of()).forGetter(Tier::controls)).apply(tier, Tier::new));

        private final List<Lamp> lamps;
        /** What stops somebody, what only can be aimed at (flags, garlands, small things on the counter), the figure of the model, and what the outline shows. */
        private final List<List<Double>> boxes, looseBoxes, figureBoxes, outlineBoxes;
        private final Optional<Vec3> keeper, smoke;
        private final List<Light> lights;
        private final List<Spark> sparks;
        private final Map<String, Control> controls;
        /** By {@link #kind}, direction and part, made when they are needed. Two threads may both make one, they are equal. */
        private final VoxelShape[][][] shapes = new VoxelShape[6][4][StallSpace.PARTS];
        private final VoxelShape[][] whole = new VoxelShape[6][4];
        private final VoxelShape[] outlines = new VoxelShape[4];

        private Tier(List<Lamp> lamps, List<List<Double>> boxes, List<List<Double>> looseBoxes, List<List<Double>> figureBoxes, List<List<Double>> outlineBoxes, Optional<Vec3> keeper, Optional<Vec3> smoke, List<Light> lights, List<Spark> sparks, Map<String, Control> controls) {
            this.lamps = lamps;
            this.boxes = boxes;
            this.looseBoxes = looseBoxes;
            this.figureBoxes = figureBoxes;
            this.outlineBoxes = outlineBoxes;
            this.keeper = keeper;
            this.smoke = smoke;
            this.lights = lights;
            this.sparks = sparks;
            this.controls = controls;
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

        /** What makes its surroundings bright besides the lamps: fire, lava, crystals. It burns unless the owner has turned the light off, some of it only in the evening. */
        public List<Light> lights() {
            return lights;
        }

        /** Where flames and sparks rise. */
        public List<Spark> sparks() {
            return sparks;
        }

        /** Parts somebody can click, by their names. Empty for most stalls. */
        public Map<String, Control> controls() {
            return controls;
        }

        /** The one at this point, null if there is none. Seen from the corner of the main part. */
        @Nullable
        public String controlAt(Direction facing, Vec3 point) {
            String nearest = null;
            double least = TOLERANCE * TOLERANCE;
            for (Map.Entry<String, Control> one : controls.entrySet()) for (List<Double> box : one.getValue().boxes) {
                double distance = box(box, facing).distanceToSqr(point);
                if (distance > least || nearest != null && distance == least) continue;
                least = distance;
                nearest = one.getKey();
            }
            return nearest;
        }

        /** Only of this part, for its outline. */
        public VoxelShape controlShape(String name, Direction facing) {
            Control control = controls.get(name);
            return control == null ? Shapes.empty() : join(Shapes.empty(), control.boxes, facing).optimize();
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
                VoxelShape all = whole(data, facing, aim);
                if (aim) for (Control control : controls.values()) all = join(all, control.boxes, facing); // the crosshair finds them, but they stop nobody and are no part of the outline
                parts[part] = Shapes.join(all.move(-offset.getX(), -offset.getY(), -offset.getZ()), Shapes.block(), BooleanOp.AND).optimize();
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

    /**
     * A part somebody can click. How it moves is only known to the client, this is enough to say when the next click counts.
     *
     * @param on    seconds it moves when it is switched on or pressed, @param off when it is switched off. Without this it is no switch but goes back by itself
     * @param moves false: pressing it only changes a speed, so it can be pressed again and again
     */
    public record Control(List<List<Double>> boxes, double on, Optional<Double> off, boolean moves) {
        private static final Codec<Double> SECONDS = Codec.doubleRange(0, 3600);
        static final Codec<Control> CODEC = RecordCodecBuilder.create(control -> control.group(Tier.BOXES.fieldOf("boxes").forGetter(Control::boxes), SECONDS.fieldOf("on").forGetter(Control::on),
            SECONDS.optionalFieldOf("off").forGetter(Control::off), Codec.BOOL.optionalFieldOf("moves", true).forGetter(Control::moves)).apply(control, Control::new));

        public boolean isSwitch() {
            return off.isPresent();
        }
    }

    /** The brightest thing in one part, as bright as a block that shines like that. @param night only while candles burn too */
    public record Light(Vec3 at, int level, boolean night) {
        static final Codec<Light> CODEC = RecordCodecBuilder.create(light -> light.group(Vec3.CODEC.fieldOf("at").forGetter(Light::at), Codec.intRange(1, 15).fieldOf("level").forGetter(Light::level),
            Codec.BOOL.optionalFieldOf("night", false).forGetter(Light::night)).apply(light, Light::new));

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

    /**
     * A real block of the game that hangs or stands in the stall. Only its picture and its light, never the block itself. {@code at}: its corner. {@code switches}: candles and soul
     * lanterns are only lit in the evening and when it rains. Shaders let soul lanterns color everything around them, by day a stall should have its own colors. Other lanterns always burn.
     */
    public record Lamp(BlockState block, Vec3 at, boolean switches) {
        static final Codec<Lamp> CODEC = RecordCodecBuilder.create(lamp -> lamp.group(
            BlockState.CODEC.fieldOf("block").forGetter(Lamp::block), Vec3.CODEC.fieldOf("at").forGetter(Lamp::at)).apply(lamp, Lamp::new));

        public Lamp(BlockState block, Vec3 at) {
            this(block, at, block.hasProperty(BlockStateProperties.LIT) || block.is(Blocks.SOUL_LANTERN));
        }

        /** The same lamp with another picture. Only clients know it, so it goes on and off with the light of the old one. */
        public Lamp as(BlockState other) {
            return new Lamp(other, at, switches);
        }

        /** No lantern looks different without light, only shaders make the difference. */
        public BlockState shown(boolean burning) {
            return block.hasProperty(BlockStateProperties.LIT) ? block.setValue(BlockStateProperties.LIT, burning) : block;
        }

        /** The part that shines, a quarter of a block above the bottom of the lamp. */
        public int part() {
            return StallSpace.partAt(at.x + 8, at.y + 4, at.z + 8);
        }
    }
}
