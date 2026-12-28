package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.skin.Skins;
import com.mojang.authlib.GameProfile;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ByIdMap;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.component.ResolvableProfile;

/**
 * What everybody sees of a stall, in the world and as an item. What lies in it is not in here, see {@link StallShop}: these data go to everybody nearby.
 *
 * @param tier the level it shows
 * @param use  who may click levers and cranks
 * @param skin what the owner has chosen instead of the market stall. It stays in here while something else is shown, see {@link #visible}
 */
public record StallData(ResourceLocation form, int tier, Optional<ResolvableProfile> owner, Light light, Keeper keeper, StallText text, Optional<ResourceLocation> skin, Use use) {
    public static final int TIERS = 5;
    public static final ResourceLocation MARKET = ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "market");
    public static final StallData NEW = new StallData(MARKET, 1, Optional.empty(), Light.AUTO, Keeper.NOBODY, StallText.EMPTY, Optional.empty(), Use.EVERYBODY);

    public static final Codec<StallData> CODEC = RecordCodecBuilder.create(data -> data.group(
        ResourceLocation.CODEC.optionalFieldOf("form", MARKET).forGetter(StallData::form),
        Codec.intRange(1, TIERS).optionalFieldOf("tier", 1).forGetter(StallData::tier),
        ResolvableProfile.CODEC.optionalFieldOf("owner").forGetter(StallData::owner),
        Light.CODEC.optionalFieldOf("light", Light.AUTO).forGetter(StallData::light),
        Keeper.CODEC.optionalFieldOf("keeper", Keeper.OWNER).forGetter(StallData::keeper), // not written before there were empty ones
        StallText.CODEC.lenientOptionalFieldOf("text", StallText.EMPTY).forGetter(StallData::text),
        ResourceLocation.CODEC.lenientOptionalFieldOf("look").forGetter(StallData::skin),
        Use.CODEC.lenientOptionalFieldOf("use", Use.EVERYBODY).forGetter(StallData::use)).apply(data, StallData::new));
    private static final StreamCodec<ByteBuf, Optional<ResolvableProfile>> OWNER = ByteBufCodecs.optional(ResolvableProfile.STREAM_CODEC);
    private static final StreamCodec<ByteBuf, Optional<ResourceLocation>> LOOK = ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC);
    public static final StreamCodec<ByteBuf, StallData> STREAM_CODEC = StreamCodec.of((buffer, data) -> {
        ResourceLocation.STREAM_CODEC.encode(buffer, data.form);
        ByteBufCodecs.VAR_INT.encode(buffer, data.tier);
        OWNER.encode(buffer, data.owner);
        Light.STREAM_CODEC.encode(buffer, data.light);
        Keeper.STREAM_CODEC.encode(buffer, data.keeper);
        StallText.STREAM_CODEC.encode(buffer, data.text);
        LOOK.encode(buffer, data.skin);
        Use.STREAM_CODEC.encode(buffer, data.use);
    }, buffer -> new StallData(ResourceLocation.STREAM_CODEC.decode(buffer), ByteBufCodecs.VAR_INT.decode(buffer), OWNER.decode(buffer), Light.STREAM_CODEC.decode(buffer),
        Keeper.STREAM_CODEC.decode(buffer), StallText.STREAM_CODEC.decode(buffer), LOOK.decode(buffer), Use.STREAM_CODEC.decode(buffer)));
    /** Registered by the loader as tradescope:shop. */
    public static final DataComponentType<StallData> COMPONENT = DataComponentType.<StallData>builder().persistent(CODEC).networkSynchronized(STREAM_CODEC).build();

    public boolean isOwner(UUID player) {
        return owner.flatMap(ResolvableProfile::id).filter(player::equals).isPresent();
    }

    public Component ownerName() {
        return owner.flatMap(ResolvableProfile::name).map(name -> (Component) Component.literal(name)).orElseGet(() -> Component.translatable("tradescope.shop.nobody"));
    }

    public StallData withOwner(GameProfile owner) {
        return new StallData(form, tier, Optional.of(new ResolvableProfile(owner)), light, keeper, text, skin, use);
    }

    public StallData withTier(int tier) {
        return new StallData(form, tier, owner, light, keeper, text, skin, use);
    }

    /** The same stall with the look of another form, for forms that are missing. */
    public StallData shownAs(ResourceLocation form) {
        return new StallData(form, tier, owner, light, keeper, text, Optional.empty(), use);
    }

    /**
     * What there is to see: the chosen skin counts as a form of its own. Only while the owner sells there, or nobody. With a merchant the stall is the one of its profession, and
     * without the files of the skin it is a market stall. In both cases the choice is kept and comes back by itself. The only place that decides this, the same on both sides.
     */
    public StallData visible() {
        return skin.isEmpty() ? this : shownAs(showsSkin() ? skin.get() : form);
    }

    /** Does it look like what its owner has chosen right now? */
    public boolean showsSkin() {
        return skin.isPresent() && form.equals(MARKET) && (keeper == Keeper.OWNER || keeper == Keeper.NOBODY) && Skins.isThere(skin.get());
    }

    /** {@link #MARKET} is no skin but what is there without one. */
    public StallData withSkin(Optional<ResourceLocation> skin) {
        return new StallData(form, tier, owner, light, keeper, text, skin.filter(one -> !one.equals(MARKET)), use);
    }

    public StallData withKeeper(Keeper keeper) {
        return new StallData(form, tier, owner, light, keeper, text, skin, use);
    }

    /** Another kind of stall, it is empty until somebody moves in. */
    public StallData withForm(ResourceLocation form) {
        return new StallData(form, tier, owner, light, Keeper.NOBODY, text, skin, use);
    }

    public StallData withLight(Light light) {
        return new StallData(form, tier, owner, light, keeper, text, skin, use);
    }

    public StallData withText(StallText text) {
        return new StallData(form, tier, owner, light, keeper, text, skin, use);
    }

    public StallData withUse(Use use) {
        return new StallData(form, tier, owner, light, keeper, text, skin, use);
    }

    /** Who may click the parts of a stall that move by hand. It counts only for them, never for the trade. */
    public enum Use implements StringRepresentable {
        EVERYBODY, OWNER;

        public static final Codec<Use> CODEC = StringRepresentable.fromEnum(Use::values);
        static final StreamCodec<ByteBuf, Use> STREAM_CODEC = ByteBufCodecs.idMapper(ByIdMap.continuous(Use::ordinal, values(), ByIdMap.OutOfBoundsStrategy.ZERO), Use::ordinal);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** What the owner chose. AUTO: lanterns always, candles when it is dark or raining. OFF: completely dark. */
    public enum Light implements StringRepresentable {
        AUTO, ON, OFF;

        public static final Codec<Light> CODEC = StringRepresentable.fromEnum(Light::values);
        static final StreamCodec<ByteBuf, Light> STREAM_CODEC = ByteBufCodecs.idMapper(ByIdMap.continuous(Light::ordinal, values(), ByIdMap.OutOfBoundsStrategy.ZERO), Light::ordinal);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** Who stands behind the counter. MERCHANT: a figure that belongs to the model itself, none of the shops that come along has one. VILLAGER: see {@link StallWorker}, only {@link StallStaff} brings one here. */
    public enum Keeper implements StringRepresentable {
        NOBODY, OWNER, MERCHANT, VILLAGER;

        public static final Codec<Keeper> CODEC = StringRepresentable.fromEnum(Keeper::values);
        static final StreamCodec<ByteBuf, Keeper> STREAM_CODEC = ByteBufCodecs.idMapper(ByIdMap.continuous(Keeper::ordinal, values(), ByIdMap.OutOfBoundsStrategy.ZERO), Keeper::ordinal);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }
}
