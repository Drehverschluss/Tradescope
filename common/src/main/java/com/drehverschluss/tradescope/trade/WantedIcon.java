package com.drehverschluss.tradescope.trade;

import java.util.List;
import java.util.Locale;
import net.minecraft.Util;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

/**
 * The picture of an offer for everything with certain properties. It never says what is wanted, only the conditions do.
 *
 * @param pictures one after the other for {@link Style#CYCLING}, otherwise only the first one counts
 */
public record WantedIcon(Style style, List<ItemStack> pictures) {
    private static final int MILLIS = 1000;

    public enum Style {
        /** The items that fit, one after the other. */
        CYCLING,
        /** Always the same item. */
        FIXED,
        /** An item in violet with a golden question mark: nobody shall take it for the item itself. */
        VEILED;

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, WantedIcon> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.idMapper(i -> Style.values()[Math.floorMod(i, Style.values().length)], Style::ordinal), WantedIcon::style,
        ItemStack.STREAM_CODEC.apply(ByteBufCodecs.list()), WantedIcon::pictures, WantedIcon::new);

    /** What is seen at this moment, empty if there is nothing to show. */
    public ItemStack now() {
        return pictures.isEmpty() ? ItemStack.EMPTY : pictures.get(style != Style.CYCLING ? 0 : (int) (Util.getMillis() / MILLIS % pictures.size()));
    }

    public boolean isVeiled() {
        return style == Style.VEILED;
    }

    /** Two stacks are never equal, not even the same items. */
    @Override
    public boolean equals(Object other) {
        return other instanceof WantedIcon icon && style == icon.style && ItemStack.listMatches(pictures, icon.pictures);
    }

    @Override
    public int hashCode() {
        return style.hashCode() + pictures.size();
    }
}
