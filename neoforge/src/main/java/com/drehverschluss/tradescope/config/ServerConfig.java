package com.drehverschluss.tradescope.config;

import com.drehverschluss.tradescope.server.ClaimRule;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.ModConfigSpec;

/** tradescope-server.toml. NeoForge sends it to the clients. */
public final class ServerConfig {
    public enum Preset { VANILLA, RPG }

    /** A single extra can be turned on or off, whatever the preset says. */
    public enum Extra {
        AUTOMATIC, ON, OFF;

        public boolean isOn(Preset preset) {
            return this == AUTOMATIC ? preset == Preset.RPG : this == ON;
        }
    }

    /** What players pay with. */
    public enum Money {
        AUTOMATIC, EMERALDS, COINS;

        public boolean hasCoins(Preset preset) {
            return this == AUTOMATIC ? preset == Preset.RPG : this == COINS;
        }
    }

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.EnumValue<Preset> PRESET;
    public static final ModConfigSpec.EnumValue<Money> CURRENCY;
    public static final ModConfigSpec.IntValue PURSE_LIMIT;
    public static final ModConfigSpec.IntValue PURSE_LOSS;
    public static final ModConfigSpec.EnumValue<Extra> BUY_FOUND_ITEMS;
    public static final ModConfigSpec.EnumValue<Extra> DAILY_LIMIT;
    public static final ModConfigSpec.DoubleValue BUY_PER_DAY;
    public static final ModConfigSpec.DoubleValue SELL_PER_DAY;
    public static final ModConfigSpec.IntValue AWAKE_TICKS;
    public static final ModConfigSpec.IntValue VILLAGE_RADIUS;
    public static final ModConfigSpec.EnumValue<Extra> FUNDS;
    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> FUNDS_BY_LEVEL;
    public static final ModConfigSpec.IntValue FUNDS_WITHOUT_LEVEL;
    public static final ModConfigSpec.IntValue FUNDS_VILLAGES;
    public static final ModConfigSpec.EnumValue<Extra> STEADY_PRICES;
    public static final ModConfigSpec.EnumValue<Extra> DISCOUNT_LIMIT;
    public static final ModConfigSpec.IntValue MOST_DISCOUNT;
    public static final ModConfigSpec.IntValue MOST_BONUS;
    public static final ModConfigSpec.EnumValue<Extra> SALES;
    public static final ModConfigSpec.DoubleValue SALE_CHANCE;
    public static final ModConfigSpec.IntValue LEAST_SALE;
    public static final ModConfigSpec.IntValue MOST_SALE;
    public static final ModConfigSpec.IntValue SALE_GOODS;
    public static final ModConfigSpec.IntValue SALE_LEVEL;
    public static final ModConfigSpec.EnumValue<Extra> REGULAR_SALES;
    public static final ModConfigSpec.IntValue REGULAR_DAYS;
    public static final ModConfigSpec.EnumValue<Extra> DEMAND;
    public static final ModConfigSpec.DoubleValue DEMAND_CHANCE;
    public static final ModConfigSpec.IntValue DEMAND_BONUS;
    public static final ModConfigSpec.BooleanValue MYSTERY_NEWS;
    public static final ModConfigSpec.EnumValue<Extra> GAMBLER;
    public static final ModConfigSpec.IntValue GAMBLER_CHANCE;
    public static final ModConfigSpec.IntValue GAMBLER_CHANCE_STEP;
    public static final ModConfigSpec.IntValue GAMBLER_MOST_CHANCE;
    public static final ModConfigSpec.IntValue GAMBLER_PAUSE;
    public static final ModConfigSpec.IntValue GAMBLER_DISTANCE;
    public static final ModConfigSpec.IntValue GAMBLER_STAY;
    public static final ModConfigSpec.IntValue GAMBLER_BOAT;
    public static final ModConfigSpec.BooleanValue LEAVE_ITEMS_ON_GROUND;
    public static final ModConfigSpec.BooleanValue TRADE_FULL_BOXES;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> USUAL_CUSTOM_DATA;
    public static final ModConfigSpec.BooleanValue REROLL_ENABLED;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> REROLL_EXCLUDED;
    public static final ModConfigSpec.BooleanValue EDITOR_OPERATORS_ONLY;
    public static final ModConfigSpec.BooleanValue BUSY_MESSAGE;
    public static final ModConfigSpec.BooleanValue WAITING_MESSAGE;
    public static final ModConfigSpec.BooleanValue PLAYER_TRADING;
    public static final ModConfigSpec.IntValue TRADE_DISTANCE;
    public static final ModConfigSpec.IntValue DECLINE_PAUSE;
    public static final ModConfigSpec.IntValue QUIET_SECONDS;
    public static final ModConfigSpec.BooleanValue DAMAGE_ENDS_TRADE;
    public static final ModConfigSpec.BooleanValue TRADE_CHAT;
    public static final ModConfigSpec.BooleanValue LOG_TRADES;
    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> STALL_PLACES;
    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> STALL_EXPERIENCE;
    public static final ModConfigSpec.IntValue STALL_EXPERIENCE_PER_TRADE;
    public static final ModConfigSpec.IntValue STALL_TRADES_PER_CUSTOMER;
    public static final ModConfigSpec.BooleanValue STALL_PARTY_WITHOUT_EXPERIENCE;
    public static final ModConfigSpec.BooleanValue STALL_FILTER_LEVELS;
    public static final ModConfigSpec.IntValue STALL_GROUP_LEVEL;
    public static final ModConfigSpec.IntValue STALL_EVERYTHING_LEVEL;
    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> STALL_TEMPLATES;
    public static final ModConfigSpec.IntValue STALL_MOST;
    public static final ModConfigSpec.ConfigValue<String> STALL_LIMIT_HINT;
    public static final ModConfigSpec.BooleanValue STALL_LOG;
    public static final ModConfigSpec.BooleanValue SKIN_MESSAGE;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> DISABLED_SKINS;
    public static final ModConfigSpec.BooleanValue USE_FTB_CHUNKS;
    public static final ModConfigSpec.BooleanValue ONLY_ON_OWN_CLAIM;
    public static final ModConfigSpec.EnumValue<ClaimRule> PARTY_CLAIMS;
    public static final ModConfigSpec.IntValue STALLS_PER_MARKET;
    public static final ModConfigSpec.IntValue MARKET_FREE_BLOCKS;
    public static final ModConfigSpec.IntValue CLEAR_AFTER_DAYS;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.comment("How much Tradescope changes about traders").push("extras");
        PRESET = builder
            .comment("\"vanilla\": trading is exactly like in the game, only the window is new. \"rpg\": all extras below are on, for packs with a lot of loot.")
            .defineEnum("preset", Preset.VANILLA);
        BUY_FOUND_ITEMS = builder
            .comment("Weaponsmiths, armorers, toolsmiths, fletchers and clerics buy gear the players have found, also things nobody asks for in the game.",
                "What an item is worth depends on its material, its rarity and its wear, see config/tradescope/values. \"automatic\" follows the preset, \"on\" and \"off\" do not.")
            .defineEnum("buyFoundItems", Extra.AUTOMATIC);
        STEADY_PRICES = builder
            .comment("Prices do not rise when players buy a lot, so nobody pays more because of somebody else. \"automatic\" follows the preset.")
            .defineEnum("steadyPrices", Extra.AUTOMATIC);
        builder.pop();
        builder.comment("What players pay with").push("money");
        CURRENCY = builder
            .comment("\"emeralds\": like in the game. \"coins\": only bronze, silver and gold out of a purse, and goods can be traded one by one. All prices stay the same, 1 emerald is 1 silver. Emeralds are goods then. A data pack can use",
                "other coins, see docs/coins.md. \"automatic\": emeralds, with the preset \"rpg\" coins.")
            .defineEnum("currency", Money.AUTOMATIC);
        PURSE_LIMIT = builder
            .comment("How many of the largest coin fit into a purse, with all smaller ones on top. If it is less than somebody has, nothing is lost, there is only no room for more.")
            .defineInRange("purseLimit", 99_999, 1, 1_000_000_000);
        PURSE_LOSS = builder
            .comment("How much of the purse falls to the ground as coins when a player dies, in percent. 0: the purse is safe. With keepInventory nothing falls.")
            .defineInRange("purseLossOnDeath", 0, 0, 100);
        builder.pop();
        builder.comment("How much of each thing a player can trade in a day").push("dailyLimit");
        DAILY_LIMIT = builder
            .comment("Every player has an own amount of everything for each day, and nobody can buy it away. All villagers with the same profession in a village count together. Wandering traders and",
                "goblins have one amount for each player for as long as they stay. The stock of the traders does not matter then. \"automatic\" follows the preset, \"on\" and \"off\" do not.")
            .defineEnum("dailyLimit", Extra.AUTOMATIC);
        BUY_PER_DAY = builder
            .comment("How often a player can buy or swap something in a day, as a multiple of the usual stock of the offer. \"per_day\" in a trader file sets it for a single entry.")
            .defineInRange("buyPerDay", 4.0, 0.01, 1000.0);
        SELL_PER_DAY = builder
            .comment("The same for what the traders pay for. This is where money comes from, so it is less.")
            .defineInRange("sellPerDay", 1.0, 0.01, 1000.0);
        AWAKE_TICKS = builder
            .comment("Everything is new at sunrise if the sun has moved at least this far since the last time, in ticks out of 24000. Time that is skipped does not count: a night in bed does no harm,",
                "but sleeping again and again brings nothing. Fits every length of a day by itself. If the sun stands still, a day is 24000 ticks long.")
            .defineInRange("awakeTicks", 10_000, 0, 24_000);
        VILLAGE_RADIUS = builder
            .comment("How far a village reaches, in blocks. Its middle is where the first trader stood somebody has traded with, so trading posts of players are villages as well.")
            .defineInRange("villageRadius", 128, 16, 10_000);
        builder.pop();
        builder.comment("How much money the traders have. The days and villages are those of the section dailyLimit.").push("funds");
        FUNDS = builder
            .comment("Traders only pay a player so much money in a day. After that the things of the player still count against goods, there is just no money for them any more.",
                "All villagers with the same profession in a village share their funds, and every player has own ones there. Wandering traders and goblins have some for each player for as long as they stay.",
                "\"automatic\" follows the preset, \"on\" and \"off\" do not.")
            .defineEnum("funds", Extra.AUTOMATIC);
        FUNDS_BY_LEVEL = builder
            .comment("Emeralds a day at villagers of the levels 1 to 5. What the player got today at others of the same village and profession is taken off. \"funds\" in a trader file sets it for one kind.")
            .defineList("fundsByLevel", List.of(16, 24, 32, 48, 64), () -> 16, o -> o instanceof Integer emeralds && emeralds >= 0 && emeralds <= 1_000_000);
        FUNDS_WITHOUT_LEVEL = builder
            .comment("The same for traders without levels, like wandering traders and goblins.")
            .defineInRange("fundsWithoutLevel", 32, 0, 1_000_000);
        FUNDS_VILLAGES = builder
            .comment("In how many villages villagers of the same profession pay a player money on one day. In all others they still take things against goods. 0: no limit.")
            .defineInRange("villagesPerDay", 3, 0, 10_000);
        builder.pop();
        builder.comment("An end to discounts, whatever they come from: reputation, healed zombies, Hero of the Village and other mods").push("discounts");
        DISCOUNT_LIMIT = builder
            .comment("\"automatic\" follows the preset, \"on\" and \"off\" do not. Surcharges for a bad reputation stay as they are.")
            .defineEnum("discountLimit", Extra.AUTOMATIC);
        MOST_DISCOUNT = builder
            .comment("How much less players pay at most, in percent. The price is rounded up. 100: no limit.")
            .defineInRange("mostDiscount", 50, 0, 100);
        MOST_BONUS = builder
            .comment("How much more money players get at most for what they sell, in percent. At 50 a trader who wants 20 pieces never asks for less than 14.")
            .defineInRange("mostBonus", 50, 0, 10_000);
        builder.pop();
        builder.comment("Days on which some things are cheaper or worth more. The days and villages are those of the section dailyLimit.").push("sales");
        SALES = builder
            .comment("On some days traders sell one or two of their goods for less. That is drawn once for each village and profession, and everybody sees the same sale until the next restock. Wandering",
                "traders and goblins draw once for as long as they stay. Never below what another trader pays for the same thing. \"automatic\" follows the preset, \"on\" and \"off\" do not.",
                "\"sale\": false in a trader file leaves out a trader or a single entry. Operators can start one with /tradescope sale start.")
            .defineEnum("sales", Extra.AUTOMATIC);
        SALE_CHANCE = builder
            .comment("How likely a sale is for one profession in a village on one day, in percent.")
            .defineInRange("saleChance", 10.0, 0.0, 100.0);
        LEAST_SALE = builder
            .comment("How much less the goods cost at least, in percent. Prices are whole numbers: what costs 1 or 2 emeralds is never on sale with 20 to 40 percent.")
            .defineInRange("leastSale", 20, 1, 90);
        MOST_SALE = builder
            .comment("How much less they cost at most, in percent. All discounts together still end at mostDiscount.")
            .defineInRange("mostSale", 40, 1, 90);
        SALE_GOODS = builder
            .comment("At most so many different goods of a trader are on sale at the same time.")
            .defineInRange("saleGoods", 2, 1, 100);
        SALE_LEVEL = builder
            .comment("The level a villager needs to have a sale.")
            .defineInRange("saleLevel", 3, 1, 5);
        REGULAR_SALES = builder
            .comment("Whoever has traded with the same profession in a village on enough days gets a sale there that nobody else has. It waits until the player comes, and lasts for that day.")
            .defineEnum("regularSales", Extra.AUTOMATIC);
        REGULAR_DAYS = builder
            .comment("On how many days a player has to trade for it. They need not follow each other. One trade a day is enough.")
            .defineInRange("regularDays", 5, 1, 100);
        DEMAND = builder
            .comment("On some days traders who buy found items pay more for one kind, for example swords. Only for the rarity, never for the material. Only with buyFoundItems.",
                "The kinds are the item tags in a folder \"demand\", see docs/values.md.")
            .defineEnum("demand", Extra.AUTOMATIC);
        DEMAND_CHANCE = builder
            .comment("How likely that is for one profession in a village on one day, in percent.")
            .defineInRange("demandChance", 15.0, 0.0, 100.0);
        DEMAND_BONUS = builder
            .comment("How much more they pay for the rarity then, in percent.")
            .defineInRange("demandBonus", 50, 1, 1000);
        builder.pop();
        // How likely anything is does not stand here: these settings are sent to every player. See config/tradescope/mystery.json.
        builder.comment("Mystery goods: things nobody knows before they have bought them. Only traders with such goods in their file sell them.").push("mystery");
        MYSTERY_NEWS = builder
            .comment("Everybody online reads in the chat when somebody finds something very rare in them. Every player can turn it off for themselves.")
            .define("announceFinds", true);
        builder.pop();
        builder.comment("The gambler, a trader who walks through the overworld and sells mystery goods").push("gamblers");
        GAMBLER = builder
            .comment("He turns up near a player now and then. After the pause there is one attempt every 20 minutes in which somebody is in the overworld, however long a day is.",
                "Off: he never comes by himself, and nobody can craft his shop.",
                "Whoever is in the world already stays as usual. \"automatic\" follows the preset, \"on\" and \"off\" do not.")
            .defineEnum("gambler", Extra.AUTOMATIC);
        GAMBLER_PAUSE = builder
            .comment("For so many minutes nobody comes at the beginning of a world, and again after one has turned up. The first attempt is at the end of them. 0: no pause.")
            .defineInRange("gamblerPause", 120, 0, 100_000);
        GAMBLER_DISTANCE = builder
            .comment("So many blocks around a shop with a gambler, and around one who is on his way, no other one turns up. Attempts where that is the case for every player do not count.",
                "Spawn eggs and commands always work. 0: they turn up everywhere.")
            .defineInRange("gamblerDistance", 256, 0, 100_000);
        GAMBLER_CHANCE = builder
            .comment("How likely he comes with the first attempt after the last time, in percent.")
            .defineInRange("gamblerChance", 10, 0, 100);
        GAMBLER_CHANCE_STEP = builder
            .comment("How much more likely it gets with each attempt without him, in percent.")
            .defineInRange("gamblerChanceStep", 5, 0, 100);
        GAMBLER_MOST_CHANCE = builder
            .comment("The chance never gets higher than this, in percent.")
            .defineInRange("gamblerMostChance", 50, 0, 100);
        GAMBLER_STAY = builder
            .comment("After so many minutes he moves on. The time stands still while somebody trades with him, where nobody is near, and in a boat, see below. In a shop of his own he stays",
                "for good. When he leaves it, the time begins again.")
            .defineInRange("gamblerStay", 40, 1, 100_000);
        GAMBLER_BOAT = builder
            .comment("While he sits in a boat, a cart or on any other seat his time stands still, however long the journey takes. Only after so many minutes at the same place, within 64 blocks, it goes on:",
                "otherwise somebody could keep him for ever without a shop, and nobody else would come. As soon as the journey goes on he waits again. 0: he always waits.")
            .defineInRange("gamblerBoat", 180, 0, 50_000);
        builder.pop();
        builder.comment("All trade windows: traders, shops and trading between players").push("windows");
        LEAVE_ITEMS_ON_GROUND = builder
            .comment("While such a window is open, the player picks up no items, arrows or tridents. They stay on the ground and come once the window is closed,",
                "so nobody can fill the inventory of somebody who is trading. Experience comes as usual.")
            .define("leaveItemsOnGround", true);
        TRADE_FULL_BOXES = builder
            .comment("Shulker boxes and bundles can be traded between players and at shops while something is in them. Off: only empty ones, because nobody sees everything",
                "that is inside. Backpacks and other boxes that keep their content somewhere else always have to be empty. Traders take all of them either way.",
                "The item tag tradescope:never_between_players locks items for good.")
            .define("tradeFullBoxes", false);
        USUAL_CUSTOM_DATA = builder
            .comment("Items with something special on them are never taken by themselves, the player has to click them. Some mods write their own data into every item somebody carries,",
                "which would make all of them special. List such data here: \"some.key=1\" ignores the key in the custom_data of an item only if it has exactly this value,",
                "\"some.key\" ignores it with any value, so use that only for markers that say nothing about the item. Everything else on the item still counts.",
                "At shops the same data does not count when an item is compared with what the owner is looking for. For whole data components there is the tag tradescope:usual_data.")
            .defineListAllowEmpty("usualCustomData", List.of(), () -> "some.key=1", o -> o instanceof String text && !text.isBlank() && text.trim().indexOf('=') != 0);
        builder.pop();
        builder.comment("Rolling new offers for a villager nobody has traded with yet").push("reroll");
        REROLL_ENABLED = builder
            .comment("Players can roll new offers as long as the villager has no experience and none of its offers was used.")
            .define("rerollEnabled", true);
        REROLL_EXCLUDED = builder
            .comment("Traders that keep their offers: ids of professions or entity types, for example [\"minecraft:librarian\", \"minecraft:villager\"].")
            .defineListAllowEmpty("rerollExcluded", List.of(), () -> "minecraft:librarian", o -> o instanceof String id && id.contains(":") && ResourceLocation.tryParse(id) != null);
        builder.pop();
        builder.comment("The editor for traders in the trade window").push("editor");
        EDITOR_OPERATORS_ONLY = builder
            .comment("Only operators can use the editor. Off: everyone in creative mode.")
            .define("editorOperatorsOnly", false);
        builder.pop();
        builder.comment("Messages when somebody else is trading with a trader already").push("busy");
        BUSY_MESSAGE = builder
            .comment("Whoever clicks a busy trader reads in the chat who is trading there.")
            .define("busyMessage", true);
        WAITING_MESSAGE = builder
            .comment("Whoever is trading sees in the trade window that somebody is waiting, at most once a minute for each waiting player.")
            .define("waitingMessage", true);
        builder.pop();
        builder.comment("Trading between players").push("players");
        PLAYER_TRADING = builder
            .comment("Players can trade with each other: sneak and right-click another player.")
            .define("playerTrading", true);
        TRADE_DISTANCE = builder
            .comment("How far apart two players may be, in blocks. A request also needs a free line of sight, a trade that is open does not.")
            .defineInRange("tradeDistance", 8, 2, 64);
        DECLINE_PAUSE = builder
            .comment("Seconds until a player can ask somebody again who has declined. Joining again does not shorten it.")
            .defineInRange("declinePause", 30, 0, 3600);
        QUIET_SECONDS = builder
            .comment("Protection against fraud: after every change of an offer nobody can confirm for this many seconds. Every further change starts them again.")
            .defineInRange("quietSeconds", 5, 1, 60);
        DAMAGE_ENDS_TRADE = builder
            .comment("A trade ends if one of the players takes damage, so nobody is attacked while looking at a window. Nothing is lost by it.")
            .define("damageEndsTrade", true);
        TRADE_CHAT = builder
            .comment("Both players can write to each other in the window. Only the two of them see it, and it is never",
                "stored or logged. A server with a text filter does not have this chat.")
            .define("tradeChat", true);
        LOG_TRADES = builder
            .comment("Write finished trades between players into the log of the server: who has given which items. What they wrote to each other is never logged.")
            .define("logTrades", true);
        builder.pop();
        builder.comment("The shops of players").push("shopTrading");
        STALL_PLACES = builder
            .comment("Rows for selling and buying together, on the levels 1 to 5. A shop never loses what is in a row that is locked now.")
            .defineList("shopPlaces", List.of(2, 4, 6, 8, 10), () -> 2, o -> o instanceof Integer places && places >= 0 && places <= 50);
        STALL_EXPERIENCE = builder
            .comment("Experience a shop needs for the levels 2 to 5. A level that is reached stays.")
            .defineList("shopExperience", List.of(10, 70, 150, 250), () -> 10, o -> o instanceof Integer experience && experience >= 0);
        STALL_EXPERIENCE_PER_TRADE = builder
            .comment("Experience a shop gets for each trade, the same for a small and a large one. The owner never brings any.")
            .defineInRange("experiencePerTrade", 2, 0, 1000);
        STALL_TRADES_PER_CUSTOMER = builder
            .comment("How many trades of the same customer give experience within a day (24000 ticks). They can trade as often as they like. -1: all of them.")
            .defineInRange("tradesPerCustomer", 5, -1, 1000);
        STALL_PARTY_WITHOUT_EXPERIENCE = builder
            .comment("Members of the owner's party bring no experience, like the owner. They can trade as usual. Only has an effect with FTB Teams.")
            .define("partyWithoutExperience", true);
        STALL_FILTER_LEVELS = builder
            .comment("The level of a shop decides what its owner can ask for when buying with conditions. The level of each property stands in its file (\"shop_level\"),",
                "see docs/properties.md. Off: everything from the first level on. Operators in creative mode can always use everything.")
            .define("filterLevels", true);
        STALL_GROUP_LEVEL = builder
            .comment("From which level on a shop can buy whole groups like \"Bows\".")
            .defineInRange("groupLevel", 3, 1, 5);
        STALL_EVERYTHING_LEVEL = builder
            .comment("From which level on a shop can buy \"All items\" with certain properties.")
            .defineInRange("everythingLevel", 5, 1, 5);
        STALL_TEMPLATES = builder
            .comment("How many templates for conditions a player can have, by the level of the shop in front of the player. They count for all own shops together. Nobody loses one.")
            .defineList("shopTemplates", List.of(2, 4, 6, 8, 10), () -> 2, o -> o instanceof Integer templates && templates >= 0 && templates <= 100);
        STALL_MOST = builder
            .comment("At how many shops one player can sell. Empty shops do not count. If the number goes down, all shops go on selling. -1: no limit.",
                "The permission tradescope.shops.max (a number) replaces it for single players, /tradescope shops add gives more on top.")
            .defineInRange("shopLimit", 3, -1, 10_000);
        STALL_LIMIT_HINT = builder
            .comment("Shown behind the reason why a player cannot sell at one more shop, for example \"More shops through quests.\". A text or a translation key.")
            .define("shopLimitHint", "");
        STALL_LOG = builder
            .comment("Write every trade at a shop into the log of the server: who has traded with whose shop, and which items.")
            .define("logShopTrades", true);
        SKIN_MESSAGE = builder
            .comment("Players are told in the chat when they unlock a new skin for their shops, once for each skin.")
            .define("skinMessage", true);
        DISABLED_SKINS = builder
            .comment("Skins nobody can choose, also no operator, for example [\"tradescope:wither\"]. It counts as soon as the file is saved. Shops with such a skin show the Market skin and get it back later,",
                "and whoever has unlocked it keeps that. The Market skin itself always stays, and so do the shops of professions.")
            .defineListAllowEmpty("disabledSkins", List.of(), () -> "tradescope:wither", o -> o instanceof String);
        builder.pop();
        builder.comment("Where shops can be placed with FTB Chunks. Without that mod nothing in here has an effect. Shops that stand already always stay and work.").push("ftbChunks");
        USE_FTB_CHUNKS = builder
            .comment("Turns everything in this section on. Off: shops can be placed wherever the player may build.")
            .define("useFtbChunks", true);
        ONLY_ON_OWN_CLAIM = builder
            .comment("Only on the own claim and on marketplaces. Off: also where nobody has claimed anything, but still not on the claims of others.")
            .define("onlyOnOwnClaim", true);
        PARTY_CLAIMS = builder
            .comment("Who can place shops on the claims of a party. OWN_CHUNKS: everybody on the chunks they have brought into the party, its owner on all of them.",
                "PARTY_OWNER: only its owner. EVERYONE: all members.")
            .defineEnum("partyClaims", ClaimRule.OWN_CHUNKS);
        builder.pop();
        builder.comment("Marketplaces, where everybody can place a shop. Operators mark them with /tradescope market edit <name>.").push("marketplaces");
        STALLS_PER_MARKET = builder
            .comment("How many shops one player can have on the same marketplace. -1: no limit.")
            .defineInRange("shopsPerMarket", 1, -1, 10_000);
        MARKET_FREE_BLOCKS = builder
            .comment("Blocks that stay free in front of every shop and beside it, so there are always ways. Not on plots of 3 x 3 blocks.")
            .defineInRange("freeBlocks", 1, 0, 3);
        CLEAR_AFTER_DAYS = builder
            .comment("Clears a shop on a marketplace away when its owner was not online for this many days. The owner gets everything back. 0: never.",
                "Only days on which the server was running count. Shops of operators and hired traders stay.")
            .defineInRange("clearAfterDays", 0, 0, 3650);
        builder.pop();
        SPEC = builder.build();
    }

    private ServerConfig() {}
}
