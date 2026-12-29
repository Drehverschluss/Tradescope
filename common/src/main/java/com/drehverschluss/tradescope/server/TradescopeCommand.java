package com.drehverschluss.tradescope.server;

import com.drehverschluss.tradescope.coin.PurseCommand;
import com.drehverschluss.tradescope.gambler.GamblerCommand;
import com.drehverschluss.tradescope.limit.LimitCommand;
import com.drehverschluss.tradescope.mystery.MysteryCommand;
import com.drehverschluss.tradescope.skin.SkinCommand;
import com.drehverschluss.tradescope.market.MarketCommand;
import com.drehverschluss.tradescope.sale.SaleCommand;
import com.drehverschluss.tradescope.stall.StallCommand;
import com.drehverschluss.tradescope.swap.Swaps;
import com.drehverschluss.tradescope.trader.TraderExport;
import com.drehverschluss.tradescope.trader.TraderExport.Outcome;
import com.drehverschluss.tradescope.trader.TraderExport.Result;
import com.drehverschluss.tradescope.trader.Traders;
import com.drehverschluss.tradescope.value.ValueCommand;
import com.drehverschluss.tradescope.wanted.ListFiles;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** /tradescope export writes start files for traders, stall and stalls are about market stalls, skin about how they can look, market about the places for them, values and check about what items are worth, lists about what can be chosen from, limits and village about how much players can trade in a day, sale about what costs less today, purse about the money of the players, mystery about goods nobody knows before they are bought, and the answers to a trade request of another player run through here. */
public final class TradescopeCommand {
    private TradescopeCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("tradescope")
            .then(GamblerCommand.build()).then(GamblerCommand.buildTraders()).then(StallCommand.build()).then(StallCommand.buildLimits()).then(SkinCommand.build()).then(MarketCommand.build()).then(MarketCommand.buildCollect()).then(ValueCommand.build()).then(ValueCommand.buildCheck()).then(ListFiles.build()).then(LimitCommand.build()).then(LimitCommand.buildVillage()).then(SaleCommand.build()).then(PurseCommand.build()).then(MysteryCommand.build()).then(answer(Swaps.ACCEPT, true)).then(answer(Swaps.DECLINE, false))
            .then(Commands.literal("export").requires(source -> source.hasPermission(2))
            .then(Commands.literal("all").executes(TradescopeCommand::exportAll))
            .then(Commands.argument("trader", ResourceLocationArgument.id()).suggests((context, builder) -> SharedSuggestionProvider.suggestResource(Traders.known(), builder))
                .executes(TradescopeCommand::exportOne))));
    }

    /**
     * What a click on one of the words in a trade request runs. It only answers the one request with this number and can never start
     * anything. Clients are not told about these words before somebody has asked them, so it is not suggested while typing.
     */
    private static LiteralArgumentBuilder<CommandSourceStack> answer(String name, boolean yes) {
        return Commands.literal(name).requires(source -> Swaps.wasAsked(source.getPlayer())).then(Commands.argument("number", LongArgumentType.longArg(0))
            .executes(context -> Swaps.answer(context.getSource().getPlayerOrException(), LongArgumentType.getLong(context, "number"), yes) ? 1 : 0));
    }

    /** Also readable for clients without Tradescope. */
    private static MutableComponent text(String key, String english, Object... args) {
        return Component.translatableWithFallback("tradescope.export." + key, english, args);
    }

    private static int exportOne(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        ResourceLocation trader = ResourceLocationArgument.getId(context, "trader");
        Result result = TraderExport.write(player, trader);
        switch (result.outcome()) {
            case WRITTEN -> {
                context.getSource().sendSuccess(() -> text("written", "Written: %s (%s entries, %s of them stay random). Change it, then /reload.", result.file(), result.entries(), result.originals()), true);
                warn(context, result);
                return 1;
            }
            case HAS_FILE -> context.getSource().sendFailure(text("has_file", "%s has a file already: %s. Nothing was changed.", trader.toString(), result.file()));
            case UNKNOWN -> context.getSource().sendFailure(text("unknown", "Nothing is known about the offers of %s.", trader.toString()));
            case FAILED -> context.getSource().sendFailure(text("failed", "%s couldn't be written. Check the log.", result.file()));
        }
        return 0;
    }

    private static int exportAll(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        List<Result> results = Traders.known().stream().map(trader -> TraderExport.write(player, trader, false)).toList();
        long written = results.stream().filter(result -> result.outcome() == Outcome.WRITTEN).count(), kept = results.stream().filter(result -> result.outcome() == Outcome.HAS_FILE).count();
        context.getSource().sendSuccess(() -> text("all", "%s files written to %s, %s traders had one already.", written, "config/tradescope/traders", kept), true);
        results.stream().filter(result -> result.outcome() == Outcome.FAILED || result.outcome() == Outcome.UNKNOWN)
            .forEach(result -> context.getSource().sendFailure(text("failed", "%s couldn't be written. Check the log.", result.trader().toString())));
        results.forEach(result -> warn(context, result));
        return (int) written;
    }

    private static void warn(CommandContext<CommandSourceStack> context, Result result) {
        Component warning = result.warning();
        if (warning != null) context.getSource().sendSystemMessage(Component.literal(result.trader() + ": ").append(warning).withStyle(ChatFormatting.YELLOW));
    }
}
