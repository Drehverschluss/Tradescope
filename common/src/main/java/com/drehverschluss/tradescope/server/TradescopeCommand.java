package com.drehverschluss.tradescope.server;

import com.drehverschluss.tradescope.trader.TraderExport;
import com.drehverschluss.tradescope.trader.TraderExport.Outcome;
import com.drehverschluss.tradescope.trader.TraderExport.Result;
import com.drehverschluss.tradescope.trader.Traders;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** /tradescope export: writes start files for traders. */
public final class TradescopeCommand {
    private TradescopeCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("tradescope").requires(source -> source.hasPermission(2)).then(Commands.literal("export")
            .then(Commands.literal("all").executes(TradescopeCommand::exportAll))
            .then(Commands.argument("trader", ResourceLocationArgument.id()).suggests((context, builder) -> SharedSuggestionProvider.suggestResource(Traders.known(), builder))
                .executes(TradescopeCommand::exportOne))));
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
                return 1;
            }
            case HAS_FILE -> context.getSource().sendFailure(text("has_file", "%s has a file already: %s. Nothing was changed.", trader.toString(), result.file()));
            case UNKNOWN -> context.getSource().sendFailure(text("unknown", "Nothing is known about the offers of %s.", trader.toString()));
            case FAILED -> context.getSource().sendFailure(text("failed", "%s could not be written, see the log.", result.file()));
        }
        return 0;
    }

    private static int exportAll(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        List<Result> results = Traders.known().stream().map(trader -> TraderExport.write(player, trader)).toList();
        long written = results.stream().filter(result -> result.outcome() == Outcome.WRITTEN).count(), kept = results.stream().filter(result -> result.outcome() == Outcome.HAS_FILE).count();
        context.getSource().sendSuccess(() -> text("all", "%s files written to %s, %s traders had one already.", written, "config/tradescope/traders", kept), true);
        results.stream().filter(result -> result.outcome() == Outcome.FAILED || result.outcome() == Outcome.UNKNOWN)
            .forEach(result -> context.getSource().sendFailure(text("failed", "%s could not be written, see the log.", result.trader().toString())));
        return (int) written;
    }
}
