package com.drehverschluss.tradescope.value;

import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.coin.Coins;
import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.value.FoundItems.Price;
import com.drehverschluss.tradescope.value.PriceCheck.Finding;
import com.drehverschluss.tradescope.value.PriceCheck.Result;
import com.drehverschluss.tradescope.value.ValueFile.Entry;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** /tradescope values generate, /tradescope values show and /tradescope check. */
public final class ValueCommand {
    private static final int IN_CHAT = 3;

    private ValueCommand() {}

    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("values").requires(source -> source.hasPermission(2)).then(Commands.literal("generate").executes(ValueCommand::generate)).then(Commands.literal("show").executes(ValueCommand::show));
    }

    public static LiteralArgumentBuilder<CommandSourceStack> buildCheck() {
        return Commands.literal("check").requires(source -> source.hasPermission(2)).executes(ValueCommand::check);
    }

    /** Also readable for clients without Tradescope. */
    private static MutableComponent text(String key, String english, Object... args) {
        return Component.translatableWithFallback("tradescope.values." + key, english, args);
    }

    private static boolean isOff(CommandContext<CommandSourceStack> context) {
        if (Values.isReady()) return false;
        context.getSource().sendFailure(text("off", "Traders don't buy found items on this server. Set buyFoundItems = \"on\" in tradescope-server.toml, or preset = \"rpg\" and restart the server."));
        return true;
    }

    private static int generate(CommandContext<CommandSourceStack> context) {
        if (isOff(context)) return 0;
        List<String> problems = Values.apply(context.getSource().getServer(), true);
        int items = Values.size();
        context.getSource().sendSuccess(() -> text("generated", "%s values written to %s.", items, "config/tradescope/values/generated.json"), true);
        problems.stream().limit(IN_CHAT).forEach(problem -> context.getSource().sendFailure(Component.literal(problem)));
        return items;
    }

    private static int show(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ItemStack stack = context.getSource().getPlayerOrException().getMainHandItem();
        if (isOff(context)) return 0;
        if (stack.isEmpty()) {
            context.getSource().sendFailure(text("empty_hand", "Hold an item in your hand."));
            return 0;
        }
        List<MutableComponent> lines = explain(stack);
        lines.forEach(line -> context.getSource().sendSystemMessage(line));
        return 1;
    }

    private static List<MutableComponent> explain(ItemStack stack) {
        List<MutableComponent> lines = new ArrayList<>();
        List<ResourceLocation> buyers = FoundItems.buyers(stack);
        Entry entry = Values.entry(stack.getItem());
        Price price = buyers.isEmpty() ? null : FoundItems.price(stack);
        lines.add((price == null ? text("not_bought", "%s: no trader buys it as a found item.", stack.getDisplayName()) : Currency.current().hasPurse() ? text("bought.coins", "%s: %s.", stack.getDisplayName(), money(price.value())) : text("bought", "%s: %s emeralds.", stack.getDisplayName(), money(price.value()))).withStyle(price == null ? ChatFormatting.YELLOW : ChatFormatting.GREEN));
        if (!FoundItems.canBeSold(stack)) lines.add(text("never", "- Never bought: money, a box, or in the item tag %s.", "#tradescope:found/never"));
        else if (buyers.isEmpty()) lines.add(text("no_kind", "- It is in none of the item tags the traders buy (%s).", "#tradescope:found/..."));
        else if (price != null) lines.add(text("buyers", "- Bought by: %s", buyers.stream().map(ResourceLocation::toString).collect(Collectors.joining(", "))));
        if (entry == null) lines.add(text("no_value", "- Nothing is known about its value. Write it into %s.", "config/tradescope/values/custom.json"));
        else {
            lines.add(text("material", "- Material: %s (%s)", money(entry.value()), entry.source() + (entry.from().isEmpty() ? "" : ": " + entry.from())));
            if (entry.source().equals(Entry.SOLD)) lines.add(text("only_sold", "- Traders only sell it, so nobody buys it. To change that, write its value into %s.", "config/tradescope/values/custom.json"));
            else if (entry.check()) lines.add(text("guess", "- This is only a guess, please check it."));
        }
        if (price != null) {
            Fraction limit = price.limit();
            if (price.marked()) lines.add(text("marked", "- It came from a trader, so its rarity doesn't count."));
            if (limit != null) lines.add(text("limit", "- Counts with %s at most, because it can be bought or made for so little (%s).", money(limit), cheapest(stack)));
            if (price.surcharge().signum() > 0) lines.add(text("rarity", "- Rarity: +%s", money(price.surcharge())));
            if (stack.isDamaged()) lines.add(text("wear", "- Durability: %s of %s", stack.getMaxDamage() - stack.getDamageValue(), stack.getMaxDamage()));
        }
        lines.stream().skip(1).forEach(line -> line.withStyle(ChatFormatting.GRAY));
        return lines;
    }

    /** A number of emeralds, or coins with their names. */
    private static Object money(Fraction emeralds) {
        return Currency.current().hasPurse() ? Coins.text(Currency.current(), emeralds) : ValueFile.text(emeralds);
    }

    private static Component cheapest(ItemStack stack) {
        Fraction cheapest = Values.cheapest(stack.getItem(), Fraction.ZERO);
        String way = Values.cheapestWay(stack.getItem());
        MutableComponent text = Component.empty();
        if (cheapest != null) text.append(money(cheapest) instanceof Component coins ? coins : Component.literal(ValueFile.text(cheapest)));
        return way.isEmpty() ? text : text.append(", " + way);
    }

    private static int check(CommandContext<CommandSourceStack> context) {
        Result result = PriceCheck.run(context.getSource().getServer());
        context.getSource().sendSuccess(() -> text("check", "Cheaper at one trader than another one pays: %s, only with the largest discount: %s, found items: %s.", result.usual().size(), result.discounted().size(),
            Values.isReady() ? result.found().size() : "-").withStyle(result.usual().isEmpty() && result.found().isEmpty() ? ChatFormatting.GREEN : ChatFormatting.YELLOW), false);
        List<Finding> worst = new ArrayList<>(result.found());
        worst.addAll(result.usual());
        worst.stream().limit(IN_CHAT).forEach(finding -> context.getSource().sendSystemMessage(text("check.line", "- %s: costs %s, %s pays %s", finding.count() + " x " + finding.item(), ValueFile.text(finding.costs()), finding.buyer(), ValueFile.text(finding.pays())).withStyle(ChatFormatting.GRAY)));
        if (result.written()) context.getSource().sendSystemMessage(text("check.file", "Everything is in %s. Nothing was changed.", PriceCheck.FILE).withStyle(ChatFormatting.GRAY));
        return result.usual().size() + result.found().size();
    }
}
