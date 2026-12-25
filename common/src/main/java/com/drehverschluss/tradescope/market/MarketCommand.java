package com.drehverschluss.tradescope.market;

import com.drehverschluss.tradescope.server.Land;
import com.drehverschluss.tradescope.stall.Clearing;
import com.drehverschluss.tradescope.stall.StallCommand;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * For operators only. /tradescope market edit &lt;name&gt;, done, list, remove &lt;name&gt; are about the marketplaces, marking needs creative mode. evict clears away the stall you
 * look at, its owner gets everything back. And /tradescope collect for that owner, only known to somebody who has something waiting.
 */
public final class MarketCommand {
    private MarketCommand() {}

    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("market").requires(source -> source.hasPermission(2))
            .then(Commands.literal("edit").then(name().executes(MarketCommand::edit)))
            .then(Commands.literal("done").executes(MarketCommand::done))
            .then(Commands.literal("list").executes(MarketCommand::list))
            .then(Commands.literal("remove").then(name().executes(MarketCommand::remove)))
            .then(Commands.literal("evict").executes(MarketCommand::evict))
            .then(Commands.literal("confirm").then(Commands.argument("number", LongArgumentType.longArg(0)).executes(MarketCommand::confirm)));
    }

    public static LiteralArgumentBuilder<CommandSourceStack> buildCollect() {
        return Commands.literal(Clearing.COLLECT).requires(source -> Clearing.hasSomething(source.getPlayer())).executes(context -> Clearing.collect(context.getSource().getPlayerOrException()) ? 1 : 0);
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> name() {
        return Commands.argument("name", StringArgumentType.greedyString()).suggests((context, builder) -> SharedSuggestionProvider.suggest(Markets.of(context.getSource().getServer()).all().keySet(), builder));
    }

    private static CommandSyntaxException problem(String key, Object... args) {
        return new SimpleCommandExceptionType(Component.translatable("tradescope.market." + key, args)).create();
    }

    private static void say(CommandContext<CommandSourceStack> context, String key, Object... args) {
        context.getSource().sendSuccess(() -> Component.translatable("tradescope.market." + key, args), false);
    }

    /** Whoever marks has to be an operator in creative mode. */
    private static ServerPlayer builder(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        if (!Land.isFree(player)) throw problem("creative_only");
        return player;
    }

    private static int edit(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = builder(context);
        String name = StringArgumentType.getString(context, "name").strip();
        if (name.isEmpty() || name.length() > Markets.LONGEST_NAME || name.chars().anyMatch(letter -> letter < ' ' || letter == '\u00a7')) throw problem("bad_name", Markets.LONGEST_NAME);
        String known = Markets.of(player.server).find(name);
        if (known != null && known.equals(Marking.market(player))) return done(context); // the same command again
        Marking.start(player, known == null ? name : known);
        say(context, known == null ? "new" : "open", known == null ? name : known);
        return 1;
    }

    private static int done(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        String market = Marking.market(player);
        if (market == null) throw problem("not_marking");
        Marking.stop(player);
        List<Area> areas = Markets.of(player.server).all().get(market);
        if (areas == null) say(context, "done_empty", market);
        else say(context, "done", market, areas.size());
        return 1;
    }

    private static int list(CommandContext<CommandSourceStack> context) {
        Map<String, List<Area>> markets = Markets.of(context.getSource().getServer()).all();
        if (markets.isEmpty()) say(context, "none");
        markets.forEach((name, areas) -> {
            Component place = areas.isEmpty() ? Component.literal("-") : Component.literal(new BlockPos((areas.getFirst().minX() + areas.getFirst().maxX()) / 2, areas.getFirst().high() + 1, (areas.getFirst().minZ() + areas.getFirst().maxZ()) / 2).toShortString()
                + " (" + areas.getFirst().dimension().location() + ")");
            say(context, "entry", Component.literal(name).withStyle(ChatFormatting.GOLD), areas.stream().filter(area -> !area.isPlot()).count(), areas.stream().filter(Area::isPlot).count(), place);
        });
        return markets.size();
    }

    private static int remove(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = builder(context);
        String name = Markets.of(player.server).find(StringArgumentType.getString(context, "name").strip());
        if (name == null) throw problem("unknown", StringArgumentType.getString(context, "name"));
        Questions.ask(player, Component.translatable("tradescope.market.remove", name), "tradescope.market.remove.yes", () -> {
            if (!Land.isFree(player)) return;
            Markets.of(player.server).remove(name);
            Marking.removed(name);
            player.sendSystemMessage(Component.translatable("tradescope.market.removed", name));
        });
        return 1;
    }

    private static int evict(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        StallEntity stall = StallCommand.seen(context);
        Component owner = stall.look().data().ownerName();
        if (stall.owner() == null) throw problem("evict.nobody");
        Questions.ask(player, Component.translatable("tradescope.market.evict", owner), "tradescope.market.evict.yes", () -> {
            Component problem = Clearing.clear(stall);
            player.sendSystemMessage(problem == null ? Component.translatable("tradescope.market.evicted", owner) : problem.copy().withStyle(ChatFormatting.RED));
        });
        return 1;
    }

    private static int confirm(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        if (!Questions.answer(context.getSource().getPlayerOrException(), LongArgumentType.getLong(context, "number"))) throw problem("too_late");
        return 1;
    }
}
