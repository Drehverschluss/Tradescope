package com.drehverschluss.tradescope.mystery;

import com.drehverschluss.tradescope.Percent;
import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.wanted.Rarities;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

/** /tradescope mystery give and /tradescope mystery test, for operators, the console, quests and command blocks. */
public final class MysteryCommand {
    private static final int MOST_GIVEN = 64, USUAL_TRIES = 1000, MOST_TRIES = 100_000, EXAMPLES = 8;

    private MysteryCommand() {}

    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("mystery").requires(source -> source.hasPermission(2))
            .then(Commands.literal("give").then(Commands.argument("players", EntityArgument.players()).then(goods().executes(context -> give(context, 1))
                .then(Commands.argument("count", IntegerArgumentType.integer(1, MOST_GIVEN)).executes(context -> give(context, IntegerArgumentType.getInteger(context, "count")))))))
            .then(Commands.literal("test").then(goods().executes(context -> test(context, USUAL_TRIES))
                .then(Commands.argument("count", IntegerArgumentType.integer(1, MOST_TRIES)).executes(context -> test(context, IntegerArgumentType.getInteger(context, "count"))))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, ResourceLocation> goods() {
        return Commands.argument("goods", ResourceLocationArgument.id()).suggests((context, builder) -> SharedSuggestionProvider.suggestResource(MysteryFiles.templates().entrySet().stream().filter(one -> !one.getValue().isEmpty()).map(Map.Entry::getKey), builder));
    }

    /** Also readable for clients without Tradescope. */
    private static MutableComponent text(String key, String english, Object... args) {
        return Component.translatableWithFallback("tradescope.mystery.command." + key, english, args);
    }

    /** Null if there is nothing that could come out of it, the reason is told then. */
    @Nullable
    private static MysteryGoods find(CommandContext<CommandSourceStack> context) {
        ResourceLocation id = ResourceLocationArgument.getId(context, "goods");
        MysteryGoods goods = MysteryFiles.find(id.toString());
        if (goods == null) context.getSource().sendFailure(text("unknown", "There are no mystery goods called %s.", id.toString()));
        else if (goods.isEmpty()) {
            String why = goods.content() instanceof MysteryGoods.Content.Table table ? MysteryFiles.whyNot(table.table()) : null;
            context.getSource().sendFailure(why == null ? text("empty", "The mystery goods %s are empty.", id.toString()) : text("table", "The mystery goods %s can't be used: %s", id.toString(), why));
        } else return goods;
        return null;
    }

    /** Like /give: what has no room falls to the ground, and only the player can pick it up. */
    private static int give(CommandContext<CommandSourceStack> context, int count) throws CommandSyntaxException {
        MysteryGoods goods = find(context);
        if (goods == null) return 0;
        Collection<ServerPlayer> players = EntityArgument.getPlayers(context, "players");
        String id = ResourceLocationArgument.getId(context, "goods").toString();
        ItemStack closed = goods.closed(id, List.of());
        for (ServerPlayer player : players) for (int i = 0; i < count; i++) {
            ItemStack stack = closed.copy();
            if (player.getInventory().add(stack) && stack.isEmpty()) continue;
            ItemEntity dropped = player.drop(stack, false);
            if (dropped == null) continue;
            dropped.setNoPickUpDelay();
            dropped.setTarget(player.getUUID());
        }
        context.getSource().sendSuccess(() -> players.size() == 1 ? text("given", "Gave %s [%s] to %s.", count, closed.getHoverName(), players.iterator().next().getDisplayName())
            : text("given.many", "Gave %s [%s] to %s players.", count, closed.getHoverName(), players.size()), true);
        return players.size() * count;
    }

    /** Nothing of this is real, and it does not touch the dice of any player. */
    private static int test(CommandContext<CommandSourceStack> context, int count) {
        MysteryGoods goods = find(context);
        if (goods == null) return 0;
        CommandSourceStack source = context.getSource();
        MysteryTrial trial = MysteryTrial.run(goods, count, source.getLevel(), source.getPlayer());
        List<Component> lines = new ArrayList<>(List.of(text("test", "%s: %s tries, none of them is real.", ResourceLocationArgument.getId(context, "goods").toString(), count).withStyle(ChatFormatting.GREEN)));
        int all = trial.found();
        MysteryMods mods = MysteryFiles.mods();
        if (trial.nothing() > 0) lines.add(text("test.nothing", "- Nothing came out: %s", trial.nothing()).withStyle(ChatFormatting.YELLOW));
        if (goods.content() instanceof MysteryGoods.Content.Book) {
            for (int i = 1; i <= trial.books().size(); i++) {
                Fraction share = i == 3 ? goods.odds().three() : i == 2 ? goods.odds().two() : Fraction.of(1).minus(goods.odds().two()).minus(goods.odds().three());
                lines.add(text(i == 1 ? "test.book.one" : "test.book", i == 1 ? "- %s enchantment: %s (%s, set to %s)" : "- %s enchantments: %s (%s, set to %s)", i, trial.books().get(i - 1), percent(trial.books().get(i - 1), all), Odds.text(share)));
            }
            lines.add(text("test.matching", "- Three that go together: %s", trial.matching()));
            lines.add(text("test.perfect", "- Perfect ones: %s", trial.perfect()));
        } else {
            Map<Integer, Fraction> shares = goods.content() instanceof MysteryGoods.Content.Items own ? own.pot().shares(goods.odds()) : Map.of();
            for (int tier = 1; tier <= Odds.MOST_TIERS; tier++) {
                int times = trial.tiers().getOrDefault(tier, 0);
                if (shares.containsKey(tier)) lines.add(text(mods.rarity() ? "test.level" : "test.tier", mods.rarity() ? "- %s: %s (%s, set to %s)" : "- Tier %s: %s (%s, set to %s)", mods.rarity() ? Rarities.level(tier) : tier, times, percent(times, all), Odds.text(shares.get(tier))));
                else if (times > 0) lines.add(text(mods.rarity() ? "test.level.table" : "test.tier.table", mods.rarity() ? "- %s: %s (%s)" : "- Tier %s: %s (%s)", mods.rarity() ? Rarities.level(tier) : tier, times, percent(times, all)));
            }
            if (trial.enchanted() > 0) lines.add(text(mods.affixes() ? "test.affixes" : "test.enchanted", mods.affixes() ? "- With affixes: %s (%s)" : "- Enchanted: %s (%s)", trial.enchanted(), percent(trial.enchanted(), all)));
            trial.levels().forEach((level, times) -> { if (level > 0) lines.add(text("test.power_level", "- Power level %s: %s (%s)", level, times, percent(times, all))); });
            trial.items().stream().limit(EXAMPLES).forEach(hit -> lines.add(text("test.item", "- %s: %s", hit.item().getDescription(), hit.times()).withStyle(ChatFormatting.GRAY)));
            if (trial.items().size() > EXAMPLES) lines.add(text("test.more", "- and %s other items", trial.items().size() - EXAMPLES).withStyle(ChatFormatting.GRAY));
        }
        lines.forEach(source::sendSystemMessage);
        return all;
    }

    private static Component percent(int part, int all) {
        return Percent.of(all == 0 ? "0" : String.format(Locale.ROOT, "%.2f", 100.0 * part / all));
    }
}
