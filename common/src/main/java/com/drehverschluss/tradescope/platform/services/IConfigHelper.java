package com.drehverschluss.tradescope.platform.services;

import com.drehverschluss.tradescope.server.ClaimRule;
import java.util.List;

/** The server config. Only valid while a world is loaded. */
public interface IConfigHelper {
    /** From now on the preset and the currency stay as they are in the file right now, whatever anybody writes into it. All other settings always count at once. */
    void worldStarts();

    void worldStopped();

    /** Do players pay with coins out of a purse, and not with emeralds? Stays the same until the world stops. */
    boolean usesCoins();

    /** The same as the file says it by now, for the next start. */
    boolean usesCoinsNext();

    /** Does the file name another preset by now than the one in use? */
    boolean presetChangesNext();

    /** How many of the largest coin fit into a purse, with all smaller ones on top. */
    int purseLimit();

    /** How much of the purse falls to the ground when a player dies, in percent. */
    int purseLossOnDeath();

    /** Do merchants buy gear the player has found? */
    boolean buysFoundItems();

    /** Does every player have an own amount of all goods for each day, and not only the merchant a stock? */
    boolean limitsTrades();

    /** Trades a day when players buy or swap, as a multiple of the stock of an offer. */
    double buyPerDay();

    /** The same when the merchant pays. */
    double sellPerDay();

    /** How far the sun has to move until a new day can begin, in ticks out of 24000, without the time that was skipped. */
    int awakeTicks();

    /** How far a village reaches from its middle, in blocks. */
    int villageRadius();

    /** Do merchants only have so much money for each player and day? */
    boolean hasFunds();

    /** How many emeralds, by the level of a villager. */
    List<? extends Integer> fundsByLevel();

    /** The same for merchants without levels. */
    int fundsWithoutLevel();

    /** In how many villages merchants of the same kind pay a player on one day, 0 for all of them. */
    int fundsVillages();

    /** Does demand never make anything more expensive? */
    boolean steadyPrices();

    /** Is there an end to discounts, however many come together? */
    boolean limitsDiscounts();

    /** How much less players pay at most, in percent. */
    int mostDiscount();

    /** How much more players get at most for what they sell, in percent. */
    int mostBonus();

    /** Are there days on which some goods of a merchant cost less? */
    boolean hasSales();

    /** How likely that is for one profession in a village on one day, in percent. */
    double saleChance();

    /** How much less at least, in percent. */
    int leastSale();

    /** How much less at most. */
    int mostSale();

    /** So many different goods of a merchant at most. */
    int saleGoods();

    /** The level a villager needs for it. */
    int saleLevel();

    /** Does a player who comes back again and again get an own sale? */
    boolean hasRegularSales();

    /** After so many days with a trade. */
    int regularDays();

    /** Do merchants pay more for one kind of found items on some days? */
    boolean hasDemand();

    /** How likely that is, like {@link #saleChance}. */
    double demandChance();

    /** How much more for the rarity, in percent. */
    int demandBonus();

    /** Does everybody read in the chat when somebody finds something very rare in mystery goods? */
    boolean tellsAboutFinds();

    /** Does the gambler turn up in the world by himself? */
    boolean gamblerAppears();

    /** How likely that is with the first attempt, in percent. */
    int gamblerChance();

    /** How much more likely with each attempt that has failed. */
    int gamblerChanceStep();

    /** Never more than this. */
    int gamblerMostChance();

    /** After so many ticks at the same place his time goes on although he sits in a boat, a cart or anything else, 0 for never. */
    int gamblerSeatTicks();

    /** Minutes in which nobody comes at the beginning of a world and after one has come, 0 for none. */
    int gamblerPause();

    /** Blocks around a gambler in his shop or on his way where no other one turns up, 0 for everywhere. */
    int gamblerDistance();

    /** How long he stays while he is not in a shop, in ticks. */
    int gamblerStayTicks();

    boolean rerollEnabled();

    /** Ids of professions and entity types whose offers cannot be rolled again. */
    List<? extends String> rerollExcluded();

    /** Does a player pick up nothing from the ground while a trade window is open? */
    boolean leavesItemsOnGround();

    /** Can shulker boxes, bundles and everything else that carries its content in the item be traded between players while something is in them? */
    boolean tradesFullBoxes();

    /** What does not make an item special in its custom_data: "key", or "key=value" if only this value does not count. */
    List<? extends String> usualCustomData();

    /** Is the editor only for operators, and not for everyone in creative mode? */
    boolean editorOperatorsOnly();

    /** Tell somebody who clicks a busy merchant who is trading there? */
    boolean tellsWhoTrades();

    /** Tell somebody who trades that another player is waiting? */
    boolean tellsWhoWaits();

    /** Can players trade with each other? */
    boolean swapsEnabled();

    /** How far apart two players may be for asking and trading, in blocks. */
    double swapDistance();

    /** Ticks until somebody can ask a player again who has declined. */
    int declinePauseTicks();

    /** Ticks without any change before a trade between players can be confirmed. */
    int swapQuietTicks();

    /** Can the two players write to each other during a trade? */
    boolean swapChat();

    /** Which items players have exchanged goes into the log of the server? What they say never does. */
    boolean logsSwaps();

    /** Does damage end a trade between players? */
    boolean damageEndsSwaps();

    /** Rows for selling and buying together a market stall has on each of its five levels. */
    List<? extends Integer> stallPlaces();

    /** Experience the levels 2 to 5 of a market stall begin with. */
    List<? extends Integer> stallExperience();

    /** Does the level of a stall decide which conditions its owner can use for buying? */
    boolean stallFilterLevels();

    /** The level of a stall that is needed to buy whole groups of items. */
    int stallGroupLevel();

    /** The one for all items there are. */
    int stallEverythingLevel();

    /** How many templates for conditions a player can have, for each of the five levels of a stall. */
    List<? extends Integer> stallTemplates();

    /** At how many stalls one player can sell, below 0 without a limit. */
    int stallMost();

    /** What the owner adds to the reason why there are no more stalls: a text or a translation key, empty for nothing. */
    String stallLimitHint();

    /** Experience a stall gets for each trade, however large it is. */
    int stallExperiencePerTrade();

    /** How many trades of one customer give experience within a day, below 0 without a limit. */
    int stallTradesPerCustomer();

    /** Do members of the owner's party (FTB Teams) bring experience like everybody else? */
    boolean partiesBringExperience();

    /** Skins nobody can choose, by their names. Stalls that have one look like market stalls as long as it stands here. */
    List<? extends String> disabledSkins();

    /** Does a player read in the chat that there is a new skin for the own stalls? */
    boolean tellsAboutSkins();

    /** Does every trade at a market stall go into the log of the server? */
    boolean logsStalls();

    /** Do the claims of FTB Chunks decide where stalls can be placed? */
    boolean usesFtbChunks();

    /** With FTB Chunks: nowhere but on the own claim and on marketplaces? */
    boolean onlyOnOwnClaim();

    /** Who may place stalls on the claims of a party. */
    ClaimRule partyClaims();

    /** How many stalls one player can have on the same marketplace, below 0 without a limit. */
    int stallsPerMarket();

    /** Blocks that stay free in front of the stalls of an open market and beside them. */
    int marketFreeBlocks();

    /** After how many days without its owner a stall on a marketplace is cleared away, 0 never. */
    int clearAfterDays();
}
