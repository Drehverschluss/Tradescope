package com.drehverschluss.tradescope.config;

import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.ModConfigSpec;

/** tradescope-server.toml. NeoForge sends it to the clients. */
public final class ServerConfig {
    public static final ModConfigSpec SPEC;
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

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.comment("Rolling new offers for a villager nobody has traded with yet").push("reroll");
        REROLL_ENABLED = builder
            .comment("Players can roll new offers as long as the villager has no experience and none of its offers was used.")
            .define("rerollEnabled", true);
        REROLL_EXCLUDED = builder
            .comment("Merchants that keep their offers: ids of professions or entity types, for example [\"minecraft:librarian\", \"minecraft:villager\"].")
            .defineListAllowEmpty("rerollExcluded", List.of(), () -> "minecraft:librarian", o -> o instanceof String id && id.contains(":") && ResourceLocation.tryParse(id) != null);
        builder.pop();
        builder.comment("The editor for merchants in the trade window").push("editor");
        EDITOR_OPERATORS_ONLY = builder
            .comment("Only operators can use the editor. Off: everyone in creative mode.")
            .define("editorOperatorsOnly", false);
        builder.pop();
        builder.comment("Messages when somebody else is trading with a merchant already").push("busy");
        BUSY_MESSAGE = builder
            .comment("Whoever clicks a busy merchant reads in the chat who is trading there.")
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
        SPEC = builder.build();
    }

    private ServerConfig() {}
}
