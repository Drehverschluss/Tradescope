package com.drehverschluss.tradescope.config;

import net.neoforged.neoforge.common.ModConfigSpec;

/** tradescope-client.toml. Changes to the file apply at once, no restart needed. */
public final class ClientConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue SCREEN_ENABLED;
    public static final ModConfigSpec.ConfigValue<String> STYLE;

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
        builder.pop();
        SPEC = builder.build();
    }

    private ClientConfig() {}
}
