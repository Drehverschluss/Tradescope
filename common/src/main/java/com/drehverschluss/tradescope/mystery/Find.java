package com.drehverschluss.tradescope.mystery;

import net.minecraft.world.item.ItemStack;

/**
 * What has come out of mystery goods.
 *
 * @param drawn the tier that was drawn, 0 if there are none. A loot table draws none: there it is the tier of the item if the table seldom gives one that good, otherwise 0
 * @param tier  the one of the item. Another one if there was nothing in the drawn one
 * @param book  how well the enchantments of a book go together
 * @param affixes it has some of Apotheosis
 * @param rarest from this tier on everybody hears about it
 */
public record Find(ItemStack stack, int drawn, int tier, BookLuck book, boolean affixes, int rarest) {

    private static final int GOOD = 4;

    public enum BookLuck { NONE, ONE, TWO, THREE, /** Three that go together on the same item, and no curse. */ MATCHING, /** And each of them on its highest level. */ PERFECT }

    /** So rare that everybody hears about it. Not if the best tier is only there because nothing else is in the goods. */
    public boolean isNews() {
        return drawn >= rarest && tier >= rarest || isGreatBook();
    }

    public boolean isGreatBook() {
        return book == BookLuck.MATCHING || book == BookLuck.PERFECT;
    }

    /** How nice it sounds and shines: 0 for an ordinary find, 1 for a good one, 2 for the best ones. */
    public int grade() {
        if (book != BookLuck.NONE) return isGreatBook() ? 2 : book == BookLuck.ONE ? 0 : 1;
        return tier >= rarest ? 2 : tier >= GOOD ? 1 : 0;
    }
}
