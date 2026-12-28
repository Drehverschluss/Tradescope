package com.drehverschluss.tradescope.mystery;

import net.minecraft.world.item.ItemStack;

/**
 * What has come out of mystery goods.
 *
 * @param drawn the tier that was drawn, 0 if there are none
 * @param tier  the one of the item. Another one if there was nothing in the drawn one
 * @param book  how well the enchantments of a book go together
 */
public record Find(ItemStack stack, int drawn, int tier, BookLuck book) {
    /** From this tier on everybody hears about it. */
    static final int RAREST = 5;

    public enum BookLuck { NONE, ONE, TWO, THREE, /** Three that go together on the same item, and no curse. */ MATCHING, /** And each of them on its highest level. */ PERFECT }

    /** So rare that everybody hears about it. Not if the best tier is only there because nothing else is in the goods. */
    public boolean isNews() {
        return drawn >= RAREST && tier >= RAREST || isGreatBook();
    }

    public boolean isGreatBook() {
        return book == BookLuck.MATCHING || book == BookLuck.PERFECT;
    }

    /** How nice it sounds and shines: 0 for an ordinary find, 1 for a good one, 2 for the best ones. */
    public int grade() {
        if (book != BookLuck.NONE) return isGreatBook() ? 2 : book == BookLuck.ONE ? 0 : 1;
        return tier >= RAREST ? 2 : tier == RAREST - 1 ? 1 : 0;
    }
}
