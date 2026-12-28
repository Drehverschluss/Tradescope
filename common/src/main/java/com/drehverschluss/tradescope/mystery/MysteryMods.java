package com.drehverschluss.tradescope.mystery;

import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.value.Rarity;

/**
 * Other mods that have a say in mystery goods. Without them everything is as if this did not exist.
 *
 * @param rarity  RarityCore alone says how good every item is, on seven levels with names of its own
 * @param affixes Apotheosis gives affixes, instead of enchantments
 * @param power   Dungeon Difficulty gives items a power level
 */
public record MysteryMods(boolean rarity, boolean affixes, boolean power) {
    public static final MysteryMods NONE = new MysteryMods(false, false, false);
    /** The two best levels of RarityCore: nothing ever makes them more likely than what somebody has set. */
    public static final int MYTHICAL = 6;
    private static final int BEST_OF_THE_GAME = 5;

    static MysteryMods here() {
        return new MysteryMods(Rarity.isThere(), Services.PLATFORM.givesAffixes(), Services.PLATFORM.givesPowerLevels());
    }

    /** From this tier on everybody hears about a find. */
    public int rarest() {
        return rarity ? MYTHICAL : BEST_OF_THE_GAME;
    }

    /** The odds as long as nobody has set other ones. */
    public Odds usual() {
        Odds usual = rarity ? Odds.USUAL_RARITY : Odds.USUAL;
        return power && affixes ? usual.withPower(Power.LIKE_THE_WORLD) : usual;
    }
}
