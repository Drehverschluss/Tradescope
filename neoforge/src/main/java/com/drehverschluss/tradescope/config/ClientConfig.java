package com.drehverschluss.tradescope.config;

import net.neoforged.neoforge.common.ModConfigSpec;

/** tradescope-client.toml. Changes to the file apply at once, no restart needed. */
public final class ClientConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue SCREEN_ENABLED;
    public static final ModConfigSpec.ConfigValue<String> STYLE;
    public static final ModConfigSpec.BooleanValue HOTBAR_SHOWN;
    public static final ModConfigSpec.BooleanValue TRADE_REQUESTS;
    public static final ModConfigSpec.BooleanValue SHOW_INVENTORY;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.comment("The trade window").push("screen");
        SCREEN_ENABLED = builder
            .comment("Show the trade window of Tradescope. Turn it off to get the vanilla window back; it applies the next time you talk to a merchant.")
            .define("tradescopeScreen", true);
        STYLE = builder
            .comment("Look of the window: \"tradescope:vanilla\", \"tradescope:hudscope\", \"tradescope:ashen\" or the id of another style.",
                "The settings of the mod (Mods -> Tradescope -> Config) show all of them with a preview.",
                "Resource packs can add their own in assets/<namespace>/tradescope/styles/<name>.json, the id is <namespace>:<name>.")
            .define("style", "tradescope:vanilla");
        HOTBAR_SHOWN = builder
            .comment("Show the hotbar below the inventory. Nothing is ever taken from it by itself, only what you click there (and money).",
                "Off: a smaller window, and nothing but money can be used from the hotbar.")
            .define("showHotbar", true);
        builder.pop();
        builder.comment("Trading with other players").push("players");
        TRADE_REQUESTS = builder
            .comment("Other players can ask you to trade.")
            .define("tradeRequests", true);
        SHOW_INVENTORY = builder
            .comment("The other player sees your inventory during a trade, and you can talk about the items in it. Off: only what you offer is shown, the server",
                "does not even send the rest.")
            .define("showInventory", true);
        builder.pop();
        SPEC = builder.build();
    }

    private ClientConfig() {}
}
