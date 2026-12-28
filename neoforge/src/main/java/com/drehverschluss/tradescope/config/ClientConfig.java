package com.drehverschluss.tradescope.config;

import net.neoforged.neoforge.common.ModConfigSpec;

/** tradescope-client.toml. Changes to the file apply at once, no restart needed. */
public final class ClientConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue SCREEN_ENABLED;
    public static final ModConfigSpec.ConfigValue<String> STYLE;
    public static final ModConfigSpec.BooleanValue HOTBAR_SHOWN;
    public static final ModConfigSpec.BooleanValue PURSE_BUTTON;
    public static final ModConfigSpec.IntValue SALE_SIGN_DISTANCE;
    public static final ModConfigSpec.BooleanValue MYSTERY_SOUND;
    public static final ModConfigSpec.BooleanValue MYSTERY_NEWS;
    public static final ModConfigSpec.BooleanValue TRADE_REQUESTS;
    public static final ModConfigSpec.BooleanValue AGREE_AT_ONCE;
    public static final ModConfigSpec.BooleanValue STALL_PREVIEW;
    public static final ModConfigSpec.BooleanValue MARKET_AREAS;
    public static final ModConfigSpec.IntValue STALL_NAME_DISTANCE;
    public static final ModConfigSpec.IntValue STALL_FIGURE_DISTANCE;
    public static final ModConfigSpec.IntValue STALL_MOTION_DISTANCE;
    public static final ModConfigSpec.BooleanValue STALL_BUILD_ANIMATION;
    public static final ModConfigSpec.EnumValue<com.drehverschluss.tradescope.client.screen.StallToasts.Mode> STALL_MESSAGES;
    public static final ModConfigSpec.BooleanValue STALL_MESSAGE_SOUND;
    public static final ModConfigSpec.IntValue STALL_MESSAGE_HEIGHT, STALL_BOX_HEIGHT;
    public static final ModConfigSpec.BooleanValue STALL_VILLAGERS_LOOK;
    public static final ModConfigSpec.BooleanValue STALL_VILLAGERS_TALK;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.comment("The trade window").push("screen");
        SCREEN_ENABLED = builder
            .comment("Show the trade window of Tradescope. Turn it off to get the vanilla window back; it applies the next time you talk to a trader.")
            .define("tradescopeScreen", true);
        STYLE = builder
            .comment("Look of the window: \"tradescope:vanilla\", \"tradescope:hudscope\", \"tradescope:ashen\" or the id of another style.",
                "Every style looks the same, whatever resource packs are on.",
                "The settings of the mod (Mods -> Tradescope -> Config) show all of them with a preview.",
                "Resource packs can add their own in assets/<namespace>/tradescope/styles/<name>.json, the id is <namespace>:<name>.")
            .define("style", "tradescope:vanilla");
        HOTBAR_SHOWN = builder
            .comment("Show the hotbar below the inventory. Nothing is ever taken from it by itself, only what you click there (and money).",
                "Off: a smaller window, and nothing but money can be used from the hotbar.")
            .define("showHotbar", true);
        PURSE_BUTTON = builder
            .comment("On servers with coins: show your purse in the normal inventory as well. A click on it opens it.")
            .define("purseButton", true);
        builder.pop();
        builder.comment("Traders in the world").push("traders");
        SALE_SIGN_DISTANCE = builder
            .comment("How close you have to be to see the golden sign above a trader who has something on sale for you, in blocks. As soon as you see the name of the trader, it is gone. 0: never.")
            .defineInRange("saleSignDistance", 24, 0, 64);
        builder.pop();
        builder.comment("Mystery goods: things nobody knows before they have bought them").push("mystery");
        MYSTERY_SOUND = builder
            .comment("A sound when you buy mystery goods and when they show what they are.")
            .define("mysterySound", true);
        MYSTERY_NEWS = builder
            .comment("A line in the chat when somebody on the server finds something very rare in mystery goods. Off: you do not see such lines, others still do.")
            .define("mysteryNews", true);
        builder.pop();
        builder.comment("Trading with other players").push("players");
        TRADE_REQUESTS = builder
            .comment("Other players can ask you to trade.")
            .define("tradeRequests", true);
        AGREE_AT_ONCE = builder
            .comment("Both players see the inventory of the other one as soon as both have ticked \"Show inventories?\" in the window. On: your tick is there from the beginning of",
                "every trade. Until both ticks are there the server sends nothing of your inventory.")
            .define("showInventoriesAtOnce", false);
        builder.pop();
        builder.comment("How shops look for you").push("shops");
        STALL_PREVIEW = builder
            .comment("Show the shop where it would stand while you hold it, and what is in the way.")
            .define("shopPreview", true);
        MARKET_AREAS = builder
            .comment("Show in green where a marketplace has room while you hold a shop.")
            .define("marketAreas", true);
        STALL_NAME_DISTANCE = builder
            .comment("How close you have to be to read whose shop it is, in blocks. 0: never.")
            .defineInRange("shopNameDistance", 10, 0, 64);
        STALL_FIGURE_DISTANCE = builder
            .comment("How close you have to be to see the owner or the trader behind the counter, in blocks. Less is faster with many shops.")
            .defineInRange("shopFigureDistance", 32, 8, 128);
        STALL_MOTION_DISTANCE = builder
            .comment("How close you have to be for parts of a shop to move, like the wings of the dragon, in blocks. Further away they stand still. 0: nothing ever moves.",
                "Less is faster with many shops.")
            .defineInRange("shopMotionDistance", 32, 0, 64);
        STALL_BUILD_ANIMATION = builder
            .comment("A shop that gets another level or skin builds itself up from the bottom to the top, also when it is placed, turned or taken down. Off: it changes at once.")
            .define("shopBuildAnimation", true);
        STALL_VILLAGERS_LOOK = builder
            .comment("Villagers behind the counter turn their heads to whoever comes near.")
            .define("shopVillagersLook", true);
        STALL_VILLAGERS_TALK = builder
            .comment("Villagers behind the counter make their usual sounds now and then.")
            .define("shopVillagersTalk", true);
        builder.pop();
        builder.comment("Messages about your own shops").push("shop_messages");
        STALL_MESSAGES = builder
            .comment("ALL: every sale, and what you should do something about. SUMMARY: only what happened while you were away. OFF: nothing.")
            .defineEnum("shopMessages", com.drehverschluss.tradescope.client.screen.StallToasts.Mode.ALL);
        STALL_MESSAGE_SOUND = builder
            .comment("A quiet sound comes with them.")
            .define("shopMessageSound", true);
        STALL_MESSAGE_HEIGHT = builder
            .comment("Where they slide in at the right edge of the screen, from 0 at the top to 100 at the bottom. They stay below the toasts of the game and above the hotbar.",
                "Useful if there is a minimap.")
            .defineInRange("shopMessageHeight", 0, 0, 100);
        STALL_BOX_HEIGHT = builder
            .comment("Where the small box with the red ! is at the right edge, until you have clicked the message away in a window with an inventory.")
            .defineInRange("shopBoxHeight", 50, 0, 100);
        builder.pop();
        SPEC = builder.build();
    }

    private ClientConfig() {}
}
