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
        PRESET = builder.worldRestart()
            .comment("\"vanilla\": trading works exactly like in the game, only the window is new. \"rpg\": turns on all extras below, for packs with a lot of loot. Only changes when the server",
                "restarts, in singleplayer when you open the world again.")
            .defineEnum("preset", Preset.VANILLA);
        BUY_FOUND_ITEMS = builder
            .comment("Weaponsmiths, armorers, toolsmiths, fletchers and clerics buy the gear players find, even items no trader wants in the game. What an item is worth depends on its",
                "material, rarity and wear, see config/tradescope/values. \"automatic\" follows the preset, \"on\" and \"off\" don't.")
            .defineEnum("buyFoundItems", Extra.AUTOMATIC);
        STEADY_PRICES = builder
            .comment("Prices don't go up when players buy a lot, so nobody pays more because of someone else. \"automatic\" follows the preset, \"on\" and \"off\" don't.")
            .defineEnum("steadyPrices", Extra.AUTOMATIC);
        builder.pop();
        builder.comment("What players pay with").push("money");
        CURRENCY = builder.worldRestart()
            .comment("\"emeralds\": like in the game. \"coins\": players pay with bronze, silver and gold from a purse, and can trade single pieces. All prices stay the same, 1 emerald is 1",
                "silver. Emeralds become goods. A data pack can use other coins, see docs/coins.md. \"automatic\": emeralds, or coins with the preset \"rpg\". Only",
                "changes when the server restarts, in singleplayer when you open the world again. Money in purses and shops waits until there are coins again.")
            .defineEnum("currency", Money.AUTOMATIC);
        PURSE_LIMIT = builder
            .comment("How many of the largest coin fit into a purse, plus all smaller ones. If a player already has more, nothing is lost, there's just no room for more.")
            .defineInRange("purseLimit", 99_999, 1, 1_000_000_000);
        PURSE_LOSS = builder
            .comment("How much of the purse a player drops as coins on death, in percent. 0: the purse is safe. With keepInventory nothing is dropped.")
            .defineInRange("purseLossOnDeath", 0, 0, 100);
        builder.pop();
        builder.comment("How much of each thing a player can trade per day").push("dailyLimit");
        DAILY_LIMIT = builder
            .comment("Every player gets their own amount of everything each day, so nobody can buy it away from them. All villagers with the same profession in a village share it. Wandering",
                "traders and goblins have one amount per player for as long as they stay. The stock of the traders doesn't matter then. \"automatic\" follows the preset, \"on\" and \"off\"",
                "don't.")
            .defineEnum("dailyLimit", Extra.AUTOMATIC);
        BUY_PER_DAY = builder
            .comment("How often a player can buy or swap something per day, as a multiple of the usual stock of the offer. \"per_day\" in a trader file sets it for a single entry.")
            .defineInRange("buyPerDay", 4.0, 0.01, 1000.0);
        SELL_PER_DAY = builder
            .comment("The same for what traders buy. That's where money comes from, so it's lower.")
            .defineInRange("sellPerDay", 1.0, 0.01, 1000.0);
        AWAKE_TICKS = builder
            .comment("Everything resets at sunrise if the sun has moved at least this far since the last reset, in ticks out of 24000. Skipped time doesn't count: sleeping through the night is",
                "fine, but sleeping over and over gains nothing. Works with any day length. If the sun stands still, a day is 24000 ticks long.")
            .defineInRange("awakeTicks", 10_000, 0, 24_000);
        VILLAGE_RADIUS = builder
            .comment("How far a village reaches, in blocks. Its center is where the first trader stood that someone traded with, so trading posts built by players count as villages too.")
            .defineInRange("villageRadius", 128, 16, 10_000);
        builder.pop();
        builder.comment("How much money traders have. Days and villages work as in the section dailyLimit.").push("funds");
        FUNDS = builder
            .comment("Traders only pay each player so much money per day. After that, players can still trade their items for goods, they just don't get any more money. All villagers with the",
                "same profession in a village share their funds, separately for each player. Wandering traders and goblins have funds for each player for as long as they stay. \"automatic\"",
                "follows the preset, \"on\" and \"off\" don't.")
            .defineEnum("funds", Extra.AUTOMATIC);
        FUNDS_BY_LEVEL = builder
            .comment("Emeralds per day for villagers of levels 1 to 5, minus what the player already got today from others with the same profession in the village. \"funds\" in a trader file sets it for one kind of trader.")
            .defineList("fundsByLevel", List.of(16, 24, 32, 48, 64), () -> 16, o -> o instanceof Integer emeralds && emeralds >= 0 && emeralds <= 1_000_000);
        FUNDS_WITHOUT_LEVEL = builder
            .comment("The same for traders without levels, like wandering traders and goblins.")
            .defineInRange("fundsWithoutLevel", 32, 0, 1_000_000);
        FUNDS_VILLAGES = builder
            .comment("In how many villages per day villagers of the same profession pay a player money. In all others players can still trade their items for goods. 0: no limit.")
            .defineInRange("villagesPerDay", 3, 0, 10_000);
        builder.pop();
        builder.comment("A limit for discounts, wherever they come from: reputation, cured zombies, Hero of the Village and other mods").push("discounts");
        DISCOUNT_LIMIT = builder
            .comment("\"automatic\" follows the preset, \"on\" and \"off\" don't. Surcharges for a bad reputation stay as they are.")
            .defineEnum("discountLimit", Extra.AUTOMATIC);
        MOST_DISCOUNT = builder
            .comment("The largest discount players can get, in percent. Prices are rounded up. 100: no limit.")
            .defineInRange("mostDiscount", 50, 0, 100);
        MOST_BONUS = builder
            .comment("How much more money players can get for what they sell, in percent. At 50, a trader who wants 20 pieces never asks for fewer than 14.")
            .defineInRange("mostBonus", 50, 0, 10_000);
        builder.pop();
        builder.comment("Days on which some things are cheaper or worth more. Days and villages work as in the section dailyLimit.").push("sales");
        SALES = builder
            .comment("On some days traders sell one or two of their goods for less. This is rolled once for each village and profession, and everyone sees the same sale until the next restock.",
                "Wandering traders and goblins roll once for as long as they stay. The price never drops below what another trader pays for the same thing. \"automatic\" follows the preset,",
                "\"on\" and \"off\" don't. \"sale\": false in a trader file leaves out a trader or a single entry. Operators can start a sale with /tradescope sale start.")
            .defineEnum("sales", Extra.AUTOMATIC);
        SALE_CHANCE = builder
            .comment("How likely a profession in a village is to have a sale on any given day, in percent.")
            .defineInRange("saleChance", 10.0, 0.0, 100.0);
        LEAST_SALE = builder
            .comment("The smallest discount, in percent. Emerald prices are whole numbers, so goods that cost 1 or 2 emeralds never go on sale at 20 to 40 percent.")
            .defineInRange("leastSale", 20, 1, 90);
        MOST_SALE = builder
            .comment("The largest discount, in percent. With discountLimit on, all discounts together still end at mostDiscount.")
            .defineInRange("mostSale", 40, 1, 90);
        SALE_GOODS = builder
            .comment("How many different goods a trader can have on sale at the same time.")
            .defineInRange("saleGoods", 2, 1, 100);
        SALE_LEVEL = builder
            .comment("The level a villager needs to have a sale.")
            .defineInRange("saleLevel", 3, 1, 5);
        REGULAR_SALES = builder
            .comment("Players who trade with the same profession in a village on enough days get a sale there that nobody else has. It waits until the player comes, and lasts for that day.",
                "\"automatic\" follows the preset, \"on\" and \"off\" don't.")
            .defineEnum("regularSales", Extra.AUTOMATIC);
        REGULAR_DAYS = builder
            .comment("On how many days a player has to trade for it. They don't have to be in a row. One trade per day is enough.")
            .defineInRange("regularDays", 5, 1, 100);
        DEMAND = builder
            .comment("On some days traders who buy found items pay more for one kind, for example swords. They only pay more for the rarity, never for the material. Needs buyFoundItems. The",
                "kinds are the item tags in a folder \"demand\", see docs/values.md. \"automatic\" follows the preset, \"on\" and \"off\" don't.")
            .defineEnum("demand", Extra.AUTOMATIC);
        DEMAND_CHANCE = builder
            .comment("How likely that is for a profession in a village on any given day, in percent.")
            .defineInRange("demandChance", 15.0, 0.0, 100.0);
        DEMAND_BONUS = builder
            .comment("How much more they pay for the rarity, in percent.")
            .defineInRange("demandBonus", 50, 1, 1000);
        builder.pop();
        // How likely anything is does not stand here: these settings are sent to every player. See config/tradescope/mystery.json.
        builder.comment("Mystery goods: items nobody knows until they are bought. Only traders with mystery goods in their file sell them.").push("mystery");
        MYSTERY_NEWS = builder
            .comment("Everyone online sees a message in the chat when someone gets something very rare from mystery goods. Players can turn it off for themselves.")
            .define("announceFinds", true);
        builder.pop();
        builder.comment("The gambler, a trader who wanders through the overworld and sells mystery goods").push("gamblers");
        GAMBLER = builder
            .comment("He shows up near a player now and then. After the pause there is one attempt for every 20 minutes someone spends in the overworld, no matter how long a day is. Off: he",
                "never comes on his own, and nobody can craft his shop. Gamblers who are already in the world stay as usual. \"automatic\" follows the preset, \"on\" and \"off\" don't.")
            .defineEnum("gambler", Extra.AUTOMATIC);
        GAMBLER_PAUSE = builder
            .comment("How many minutes no gambler comes at the start of a world, and again after one has shown up. The first attempt follows right after that. 0: no pause.")
            .defineInRange("gamblerPause", 120, 0, 100_000);
        GAMBLER_DISTANCE = builder
            .comment("No other gambler shows up within this many blocks of a gambler, whether he is in his shop or on his way. If that rules out every player, the attempt doesn't count. Spawn",
                "eggs and commands always work. 0: they show up anywhere.")
            .defineInRange("gamblerDistance", 256, 0, 100_000);
        GAMBLER_CHANCE = builder
            .comment("How likely he is to come on the first attempt since his last visit, in percent.")
            .defineInRange("gamblerChance", 10, 0, 100);
        GAMBLER_CHANCE_STEP = builder
            .comment("How much the chance grows with each attempt without him, in percent.")
            .defineInRange("gamblerChanceStep", 5, 0, 100);
        GAMBLER_MOST_CHANCE = builder
            .comment("The highest the chance can get, in percent.")
            .defineInRange("gamblerMostChance", 50, 0, 100);
        GAMBLER_STAY = builder
            .comment("He moves on after this many minutes. The clock stops while someone trades with him, while nobody is near, and in a boat, see below. In a shop of his own he stays for",
                "good. When he leaves it, the clock starts over.")
            .defineInRange("gamblerStay", 40, 1, 100_000);
        GAMBLER_BOAT = builder
            .comment("In a boat, a minecart or any other seat his clock stops, no matter how long the trip takes. It only runs again after this many minutes in the same place (within 64",
                "blocks). Otherwise someone could keep him forever without a shop, and no other gambler would come. Once the trip goes on, he waits again. 0: he always waits.")
            .defineInRange("gamblerBoat", 180, 0, 50_000);
        builder.pop();
        builder.comment("All trade windows: traders, shops and trading between players").push("windows");
        LEAVE_ITEMS_ON_GROUND = builder
            .comment("While such a window is open, the player doesn't pick up items, arrows or tridents. They stay on the ground until the window is closed, so nobody can fill up the inventory",
                "of someone who is trading. Experience is picked up as usual.")
            .define("leaveItemsOnGround", true);
        TRADE_FULL_BOXES = builder
            .comment("Shulker boxes and bundles can be traded between players and at shops even if something is inside. Off: only empty ones, because nobody can see everything that is inside.",
                "Backpacks and other boxes that keep their contents somewhere else always have to be empty. Traders take all of them either way. The item tag",
                "tradescope:never_between_players locks items for good.")
            .define("tradeFullBoxes", false);
        USUAL_CUSTOM_DATA = builder
            .comment("Items with special data on them are never used automatically, the player has to click them. Some mods write their own data on every item a player carries, which would",
                "make all of them special. List such data here: \"some.key=1\" ignores the key in the custom_data of an item only if it has exactly this value, \"some.key\" ignores it with",
                "any value, so only use that for markers that say nothing about the item. Everything else on the item still counts. At shops the same data is ignored when an item is",
                "compared with what the owner is looking for. For whole data components there is the tag tradescope:usual_data.")
            .defineListAllowEmpty("usualCustomData", List.of(), () -> "some.key=1", o -> o instanceof String text && !text.isBlank() && text.trim().indexOf('=') != 0);
        builder.pop();
        builder.comment("Rolling new offers for a villager nobody has traded with yet").push("reroll");
        REROLL_ENABLED = builder
            .comment("Players can roll new offers as long as the villager has no experience and none of its offers has been used.")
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
        builder.comment("Messages when someone else is already trading with a trader").push("busy");
        BUSY_MESSAGE = builder
            .comment("Players who click a busy trader see in the chat who is trading there.")
            .define("busyMessage", true);
        WAITING_MESSAGE = builder
            .comment("The player who is trading sees in the window that someone is waiting, at most once a minute for each waiting player.")
            .define("waitingMessage", true);
        builder.pop();
        builder.comment("Trading between players").push("players");
        PLAYER_TRADING = builder
            .comment("Players can trade with each other: sneak and right-click another player.")
            .define("playerTrading", true);
        TRADE_DISTANCE = builder
            .comment("How far apart two players can be, in blocks. A request also needs a clear line of sight, an open trade doesn't.")
            .defineInRange("tradeDistance", 8, 2, 64);
        DECLINE_PAUSE = builder
            .comment("How many seconds players have to wait before they can ask someone again who has declined. Rejoining doesn't shorten it.")
            .defineInRange("declinePause", 30, 0, 3600);
        QUIET_SECONDS = builder
            .comment("Protection against scams: after every change to an offer, nobody can confirm for this many seconds. Each further change starts the countdown again.")
            .defineInRange("quietSeconds", 5, 1, 60);
        DAMAGE_ENDS_TRADE = builder
            .comment("A trade ends when one of the players takes damage, so nobody gets attacked while looking at a window. Nothing is lost.")
            .define("damageEndsTrade", true);
        TRADE_CHAT = builder
            .comment("Both players can write to each other in the window. Only the two of them see it, and it's never stored or logged. Servers with a text filter don't have this chat.")
            .define("tradeChat", true);
        LOG_TRADES = builder
            .comment("Write finished trades between players to the server log: who gave which items. What they write to each other is never logged.")
            .define("logTrades", true);
        builder.pop();
        builder.comment("The shops of players").push("shopTrading");
        STALL_PLACES = builder
            .comment("Rows for selling and buying together, on levels 1 to 5. If a row gets locked later, everything in it is kept.")
            .defineList("shopPlaces", List.of(2, 4, 6, 8, 10), () -> 2, o -> o instanceof Integer places && places >= 0 && places <= 50);
        STALL_EXPERIENCE = builder
            .comment("The experience a shop needs for levels 2 to 5. A shop never loses a level.")
            .defineList("shopExperience", List.of(10, 70, 150, 250), () -> 10, o -> o instanceof Integer experience && experience >= 0);
        STALL_EXPERIENCE_PER_TRADE = builder
            .comment("The experience a shop gets for each trade, no matter how large it is. The owner's own trades never count.")
            .defineInRange("experiencePerTrade", 2, 0, 1000);
        STALL_TRADES_PER_CUSTOMER = builder
            .comment("How many trades of the same customer give experience within a day (24000 ticks). Customers can still trade as often as they like. -1: all of them.")
            .defineInRange("tradesPerCustomer", 5, -1, 1000);
        STALL_PARTY_WITHOUT_EXPERIENCE = builder
            .comment("Members of the owner's party don't bring any experience, just like the owner. They can trade as usual. Only has an effect with FTB Teams.")
            .define("partyWithoutExperience", true);
        STALL_FILTER_LEVELS = builder
            .comment("The level of a shop decides which conditions its owner can use when buying. The level of each property is set in its file (\"shop_level\"), see docs/properties.md. Off:",
                "everything from level 1. Operators in creative mode can always use everything.")
            .define("filterLevels", true);
        STALL_GROUP_LEVEL = builder
            .comment("The level a shop needs to buy whole groups like \"Bows\".")
            .defineInRange("groupLevel", 3, 1, 5);
        STALL_EVERYTHING_LEVEL = builder
            .comment("The level a shop needs to buy \"All items\" with certain properties.")
            .defineInRange("everythingLevel", 5, 1, 5);
        STALL_TEMPLATES = builder
            .comment("How many templates for conditions a player can have, depending on the level of the shop they are using. They count for all of their shops together. Existing ones are never lost.")
            .defineList("shopTemplates", List.of(2, 4, 6, 8, 10), () -> 2, o -> o instanceof Integer templates && templates >= 0 && templates <= 100);
        STALL_MOST = builder
            .comment("How many shops one player can sell at. Empty shops don't count. If you lower the number, existing shops keep selling. -1: no limit. The permission tradescope.shops.max (a",
                "number) replaces it for single players, /tradescope shops add gives extra ones on top.")
            .defineInRange("shopLimit", 3, -1, 10_000);
        STALL_LIMIT_HINT = builder
            .comment("Shown after the reason why a player can't sell at another shop, for example \"More shops through quests.\" Text or a translation key.")
            .define("shopLimitHint", "");
        STALL_LOG = builder
            .comment("Write every trade at a shop to the server log: who traded at whose shop, and which items.")
            .define("logShopTrades", true);
        SKIN_MESSAGE = builder
            .comment("Players see a message in the chat when they unlock a new skin for their shops, once for each skin.")
            .define("skinMessage", true);
        DISABLED_SKINS = builder
            .comment("Skins nobody can choose, not even operators, for example [\"tradescope:wither\"]. Applies as soon as the file is saved. Shops with such a skin show the Market skin until it",
                "is allowed again, and players keep what they have unlocked. The Market skin and the shops of professions can't be turned off.")
            .defineListAllowEmpty("disabledSkins", List.of(), () -> "tradescope:wither", o -> o instanceof String);
        builder.pop();
        builder.comment("Where shops can be placed with FTB Chunks. Without that mod this section has no effect. Existing shops always stay and keep working.").push("ftbChunks");
        USE_FTB_CHUNKS = builder
            .comment("Turns everything in this section on. Off: shops can be placed wherever the player may build.")
            .define("useFtbChunks", true);
        ONLY_ON_OWN_CLAIM = builder
            .comment("Only on your own claim and on marketplaces. Off: also where nobody has claimed anything, but still not on the claims of others.")
            .define("onlyOnOwnClaim", true);
        PARTY_CLAIMS = builder
            .comment("Who can place shops on the claims of a party. OWN_CHUNKS: everyone on the chunks they brought into the party, and its owner on all of them. PARTY_OWNER: only its owner. EVERYONE: all members.")
            .defineEnum("partyClaims", ClaimRule.OWN_CHUNKS);
        builder.pop();
        builder.comment("Marketplaces, where everyone can place a shop. Operators mark them with /tradescope market edit <name>.").push("marketplaces");
        STALLS_PER_MARKET = builder
            .comment("How many shops one player can have on the same marketplace. -1: no limit.")
            .defineInRange("shopsPerMarket", 1, -1, 10_000);
        MARKET_FREE_BLOCKS = builder
            .comment("How many blocks stay free in front of and beside every shop, so there is always a way through. Doesn't apply to plots of 3 x 3 blocks.")
            .defineInRange("freeBlocks", 1, 0, 3);
        CLEAR_AFTER_DAYS = builder
            .comment("Clears a shop on a marketplace away when its owner hasn't been online for this many days. The owner gets everything back. 0: never. Only days on which the server was",
                "running count. Shops of operators and shops with a hired trader stay.")
            .defineInRange("clearAfterDays", 0, 0, 3650);
        builder.pop();
        SPEC = builder.build();
    }

    private ServerConfig() {}
}
