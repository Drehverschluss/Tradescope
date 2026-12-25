package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.Constants;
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
 */
public record StallData(ResourceLocation form, int tier, Optional<ResolvableProfile> owner, Light light, Keeper keeper, StallText text) {
    public static final int TIERS = 5;
    public static final ResourceLocation MARKET = ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "market");
    public static final StallData NEW = new StallData(MARKET, 1, Optional.empty(), Light.AUTO, Keeper.NOBODY, StallText.EMPTY);

    public static final Codec<StallData> CODEC = RecordCodecBuilder.create(data -> data.group(
        ResourceLocation.CODEC.optionalFieldOf("form", MARKET).forGetter(StallData::form),
        Codec.intRange(1, TIERS).optionalFieldOf("tier", 1).forGetter(StallData::tier),
        ResolvableProfile.CODEC.optionalFieldOf("owner").forGetter(StallData::owner),
        Light.CODEC.optionalFieldOf("light", Light.AUTO).forGetter(StallData::light),
        Keeper.CODEC.optionalFieldOf("keeper", Keeper.OWNER).forGetter(StallData::keeper), // not written before there were empty ones
        StallText.CODEC.lenientOptionalFieldOf("text", StallText.EMPTY).forGetter(StallData::text)).apply(data, StallData::new));
    public static final StreamCodec<ByteBuf, StallData> STREAM_CODEC = StreamCodec.composite(
        ResourceLocation.STREAM_CODEC, StallData::form, ByteBufCodecs.VAR_INT, StallData::tier, ByteBufCodecs.optional(ResolvableProfile.STREAM_CODEC), StallData::owner,
        Light.STREAM_CODEC, StallData::light, Keeper.STREAM_CODEC, StallData::keeper, StallText.STREAM_CODEC, StallData::text, StallData::new);
    /** Registered by the loader as tradescope:stall. */
    public static final DataComponentType<StallData> COMPONENT = DataComponentType.<StallData>builder().persistent(CODEC).networkSynchronized(STREAM_CODEC).build();

    public boolean isOwner(UUID player) {
        return owner.flatMap(ResolvableProfile::id).filter(player::equals).isPresent();
    }

    public Component ownerName() {
        return owner.flatMap(ResolvableProfile::name).map(name -> (Component) Component.literal(name)).orElseGet(() -> Component.translatable("tradescope.stall.nobody"));
    }

    public StallData withOwner(GameProfile owner) {
        return new StallData(form, tier, Optional.of(new ResolvableProfile(owner)), light, keeper, text);
    }

    public StallData withTier(int tier) {
        return new StallData(form, tier, owner, light, keeper, text);
    }

    /** The same stall with the look of another form, for forms that are missing. */
    public StallData shownAs(ResourceLocation form) {
        return new StallData(form, tier, owner, light, keeper, text);
    }

    public StallData withKeeper(Keeper keeper) {
        return new StallData(form, tier, owner, light, keeper, text);
    }

    /** Another kind of stall, it is empty until somebody moves in. */
    public StallData withForm(ResourceLocation form) {
        return new StallData(form, tier, owner, light, Keeper.NOBODY, text);
    }

    public StallData withLight(Light light) {
        return new StallData(form, tier, owner, light, keeper, text);
    }

    public StallData withText(StallText text) {
        return new StallData(form, tier, owner, light, keeper, text);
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

    /** Who stands behind the counter. MERCHANT: the figure of the model itself, like the gambler. VILLAGER: see {@link StallWorker}, only {@link StallStaff} brings one here. */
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
