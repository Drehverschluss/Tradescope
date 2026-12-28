package com.drehverschluss.tradescope.mystery;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.ItemCost;

/** An item with its data and a number that never changes. Two of them are the same if everything is, which stacks never are. */
public record Thing(Holder<Item> item, int count, DataComponentPatch data) {
    public static final Codec<Thing> CODEC = RecordCodecBuilder.create(thing -> thing.group(ItemStack.ITEM_NON_AIR_CODEC.fieldOf("id").forGetter(Thing::item), ExtraCodecs.POSITIVE_INT.optionalFieldOf("count", 1).forGetter(Thing::count),
        DataComponentPatch.CODEC.optionalFieldOf("components", DataComponentPatch.EMPTY).forGetter(Thing::data)).apply(thing, Thing::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, Thing> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.holderRegistry(Registries.ITEM), Thing::item, ByteBufCodecs.VAR_INT, Thing::count, DataComponentPatch.STREAM_CODEC, Thing::data, Thing::new);

    public static Thing of(ItemStack stack) {
        return new Thing(stack.getItemHolder(), stack.getCount(), stack.getComponentsPatch());
    }

    public static Thing of(ItemCost cost) {
        return new Thing(cost.item(), cost.count(), cost.components().asPatch());
    }

    /** A new one every time. */
    public ItemStack stack() {
        return new ItemStack(item, count, data);
    }
}
