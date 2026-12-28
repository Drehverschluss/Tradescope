package com.drehverschluss.tradescope.coin;

import com.drehverschluss.tradescope.trade.Currency;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * /tradescope purse get|add|take|set &lt;player&gt; [amount], in the smallest coin. For operators, scripts and quests. Only whoever runs it reads the answer: other operators do not get to
 * know how much money somebody has.
 */
public final class PurseCommand {
    private PurseCommand() {}

    private interface Action {
        int run(CommandSourceStack source, ServerPlayer player, long amount);
    }

    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("purse").requires(source -> source.hasPermission(2))
            .then(Commands.literal("get").then(Commands.argument("player", EntityArgument.player()).executes(context -> run(context, 0, PurseCommand::get))))
            .then(change("add", PurseCommand::add)).then(change("take", PurseCommand::take)).then(change("set", PurseCommand::set));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> change(String name, Action action) {
        return Commands.literal(name).then(Commands.argument("player", EntityArgument.player()).then(Commands.argument("amount", LongArgumentType.longArg(0))
            .executes(context -> run(context, LongArgumentType.getLong(context, "amount"), action))));
    }

    private static int run(CommandContext<CommandSourceStack> context, long amount, Action action) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(context, "player");
        if (!Currency.current().hasPurse()) {
            context.getSource().sendFailure(Component.translatable("tradescope.purse.command.off"));
            return 0;
        }
        return action.run(context.getSource(), player, amount);
    }

    private static int answer(CommandSourceStack source, String key, ServerPlayer player, long amount) {
        source.sendSuccess(() -> Component.translatable("tradescope.purse.command." + key, player.getDisplayName(), Coins.text(Currency.current(), amount)), false);
        return (int) Math.min(Integer.MAX_VALUE, amount);
    }

    private static int get(CommandSourceStack source, ServerPlayer player, long ignored) {
        return answer(source, "get", player, Purses.money(player));
    }

    private static int add(CommandSourceStack source, ServerPlayer player, long amount) {
        long added = Purses.give(player, amount);
        if (added < amount) {
            source.sendFailure(Component.translatable("tradescope.purse.command.full", player.getDisplayName(), Coins.text(Currency.current(), added), Coins.text(Currency.current(), amount)));
            return (int) Math.min(Integer.MAX_VALUE, added);
        }
        return answer(source, "add", player, added);
    }

    private static int take(CommandSourceStack source, ServerPlayer player, long amount) {
        if (Purses.take(player, amount)) return answer(source, "take", player, amount);
        source.sendFailure(Component.translatable("tradescope.purse.command.too_little", player.getDisplayName(), Coins.text(Currency.current(), amount)));
        return 0;
    }

    private static int set(CommandSourceStack source, ServerPlayer player, long amount) {
        return answer(source, "set", player, Purses.set(player, amount));
    }
}
