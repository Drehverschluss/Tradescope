package com.drehverschluss.tradescope.sale;

import net.minecraft.world.item.trading.MerchantOffer;
import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.coin.Coins;
import com.drehverschluss.tradescope.limit.Limits;
import com.drehverschluss.tradescope.limit.TradeDay;
import com.drehverschluss.tradescope.limit.Village;
import com.drehverschluss.tradescope.limit.Villages;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.sale.SaleEvents.Event;
import com.drehverschluss.tradescope.stall.StallWorker;
import com.drehverschluss.tradescope.trader.TraderBlocks;
import com.drehverschluss.tradescope.trader.Traders;
import com.drehverschluss.tradescope.value.Demand;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** For operators, the console and command blocks: sales for an event, what is on sale right now, and how often somebody has been here. */
public final class SaleCommand {
    private static final int LINES = 30, MOST_PERCENT = 90, MOST_DAYS = 1000;
    private static final SimpleCommandExceptionType OFF = new SimpleCommandExceptionType(text("off", "Sales are turned off on this server. Set sales = \"on\" in tradescope-server.toml, or preset = \"rpg\" and restart the server.")),
        NO_REGULARS = new SimpleCommandExceptionType(text("no_regulars", "Sales for regular customers are turned off on this server. Set regularSales = \"on\" in tradescope-server.toml, or preset = \"rpg\" and restart the server.")),
        NO_VILLAGE = new SimpleCommandExceptionType(text("no_village", "No village here. It begins with the first trade with a villager."));
    private static final DynamicCommandExceptionType UNKNOWN = new DynamicCommandExceptionType(trader -> text("unknown", "There's no trader %s.", "" + trader));

    private SaleCommand() {}

    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("sale").requires(source -> source.hasPermission(2))
            .then(Commands.literal("start").then(start(Commands.literal("all"))).then(start(trader())))
            .then(Commands.literal("stop").executes(context -> stop(context, false)).then(here(Commands.literal("all"), SaleCommand::stop)).then(here(trader(), SaleCommand::stop)))
            .then(Commands.literal("show").executes(SaleCommand::show))
            .then(Commands.literal("regular").then(Commands.argument("player", EntityArgument.players()).then(Commands.argument("traded", IntegerArgumentType.integer(0, 100))
                .suggests((context, builder) -> SharedSuggestionProvider.suggest(java.util.stream.IntStream.rangeClosed(0, Services.CONFIG.regularDays()).mapToObj(Integer::toString), builder))
                .executes(SaleCommand::regular).then(trader().executes(SaleCommand::regular)))));
    }

    private interface Run {
        int run(CommandContext<CommandSourceStack> context, boolean here) throws CommandSyntaxException;
    }

    private static ArgumentBuilder<CommandSourceStack, ?> trader() {
        return Commands.argument("trader", ResourceLocationArgument.id()).suggests((context, builder) -> SharedSuggestionProvider.suggestResource(Traders.known(), builder));
    }

    private static ArgumentBuilder<CommandSourceStack, ?> here(ArgumentBuilder<CommandSourceStack, ?> node, Run run) {
        return node.executes(context -> run.run(context, false)).then(Commands.literal("here").executes(context -> run.run(context, true)));
    }

    /** start <who> [percent] [days], and "here" may follow after each of them. */
    private static ArgumentBuilder<CommandSourceStack, ?> start(ArgumentBuilder<CommandSourceStack, ?> who) {
        return here(who, SaleCommand::start).then(here(Commands.argument("percent", IntegerArgumentType.integer(1, MOST_PERCENT)), SaleCommand::start)
            .then(here(Commands.argument("days", IntegerArgumentType.integer(1, MOST_DAYS)), SaleCommand::start)));
    }

    /** Also readable for clients without Tradescope. */
    private static MutableComponent text(String key, String english, Object... args) {
        return Component.translatableWithFallback("tradescope.sales." + key, english, args);
    }

    private static boolean has(CommandContext<CommandSourceStack> context, String argument) {
        return context.getNodes().stream().anyMatch(node -> node.getNode().getName().equals(argument) && !(node.getNode() instanceof com.mojang.brigadier.tree.LiteralCommandNode));
    }

    /** Null for all of them. */
    @Nullable
    private static ResourceLocation who(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        if (!has(context, "trader")) return null;
        ResourceLocation trader = ResourceLocationArgument.getId(context, "trader");
        if (!BuiltInRegistries.VILLAGER_PROFESSION.containsKey(trader) && !BuiltInRegistries.ENTITY_TYPE.containsKey(trader)) throw UNKNOWN.create(trader);
        return trader;
    }

    private static Component name(@Nullable ResourceLocation trader) {
        if (trader == null) return text("everybody", "all traders");
        if (!BuiltInRegistries.VILLAGER_PROFESSION.containsKey(trader)) return BuiltInRegistries.ENTITY_TYPE.get(trader).getDescription();
        String mod = trader.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE) ? "" : trader.getNamespace() + ".";
        return Component.translatableWithFallback(EntityType.VILLAGER.getDescriptionId() + "." + mod + trader.getPath(), trader.toString());
    }

    private static Village village(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        Village village = Villages.of(context.getSource().getServer()).at(context.getSource().getLevel(), BlockPos.containing(context.getSource().getPosition()));
        if (village == null) throw NO_VILLAGE.create();
        return village;
    }

    /** All windows and all signs know it at once, and it is still there after a crash. */
    private static void changed(MinecraftServer server) {
        Sales.changed();
        Limits.refresh(server);
        server.overworld().getDataStorage().save();
    }

    private static int start(CommandContext<CommandSourceStack> context, boolean here) throws CommandSyntaxException {
        if (!Services.CONFIG.hasSales()) throw OFF.create();
        MinecraftServer server = context.getSource().getServer();
        ResourceLocation trader = who(context);
        Village village = here ? village(context) : null;
        int percent = has(context, "percent") ? IntegerArgumentType.getInteger(context, "percent") : 0, days = has(context, "days") ? IntegerArgumentType.getInteger(context, "days") : 1;
        int most = Services.CONFIG.limitsDiscounts() ? Services.CONFIG.mostDiscount() : 100;
        if (percent > most) {
            context.getSource().sendFailure(text("too_much", "All discounts together end at %s percent (mostDiscount). Nothing was started.", most));
            return 0;
        }
        SaleEvents.of(server).start(trader, village == null ? 0 : village.id(), percent, TradeDay.of(server).number() + days - 1);
        changed(server);
        MutableComponent amount = percent == 0 ? text("usual", "the usual discount") : text("percent", "about %s%% less", percent), where = village == null ? text("everywhere", "in all villages") : text("in_village", "in village %s", village.id());
        context.getSource().sendSuccess(() -> days == 1 ? text("started.one", "Sale started: %s, %s, %s, until the next restock.", name(trader), amount, where)
            : text("started", "Sale started: %s, %s, %s, for %s days.", name(trader), amount, where, days), true);
        return 1;
    }

    private static int stop(CommandContext<CommandSourceStack> context, boolean here) throws CommandSyntaxException {
        MinecraftServer server = context.getSource().getServer();
        if (!Services.CONFIG.hasSales()) throw OFF.create();
        ResourceLocation trader = who(context);
        int stopped = SaleEvents.of(server).stop(trader, here ? village(context).id() : 0);
        if (stopped == 0) {
            context.getSource().sendFailure(text("none", "No sale like that was started with a command. Those that come by themselves end with the next restock."));
            return 0;
        }
        changed(server);
        context.getSource().sendSuccess(() -> text("stopped", "Sales stopped: %s", stopped), true);
        return stopped;
    }

    // ---------------------------------------------------------------- show

    /** Everybody who is loaded and stands no further away than a village reaches. */
    private static List<Merchant> merchants(ServerLevel level, Vec3 middle, int radius) {
        List<Merchant> all = new ArrayList<>();
        for (Entity entity : level.getEntitiesOfClass(Entity.class, new AABB(BlockPos.containing(middle)).inflate(radius, level.getHeight(), radius), one -> one instanceof Merchant && one.isAlive())) all.add((Merchant) entity);
        StallWorker.forEachNear(level, middle, radius, (stall, villager) -> all.add(villager));
        if (TraderBlocks.exist()) TraderBlocks.forEachNear(level, BlockPos.containing(middle), radius, (place, villager) -> all.add(villager));
        return all;
    }

    /** Returns how many merchants have a sale. */
    private static int show(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        if (!Sales.countsDays()) throw OFF.create();
        CommandSourceStack source = context.getSource();
        MinecraftServer server = source.getServer();
        int today = TradeDay.of(server).number(), found = 0;
        List<Component> lines = new ArrayList<>();
        for (Event event : SaleEvents.of(server).all(today)) {
            lines.add(text("event", "Started: %s, %s, %s, days left: %s", name(event.trader()), event.percent() == 0 ? text("usual", "the usual discount") : text("percent", "about %s%% less", event.percent()),
                event.village() == 0 ? text("everywhere", "in all villages") : text("in_village", "in village %s", event.village()), event.last() - today + 1));
        }
        for (Merchant merchant : merchants(source.getLevel(), source.getPosition(), Services.CONFIG.villageRadius())) {
            List<Sales.Sale> sales = Sales.shown(merchant);
            Demand demand = Sales.demand(merchant);
            if (sales.isEmpty() && demand == null) continue;
            lines.add(Component.empty().append(name(Traders.idOf(merchant))).append(" (" + Sales.where(merchant).toShortString() + ")"));
            if (!sales.isEmpty()) found++;
            for (Sales.Sale sale : sales) lines.add(text("goods", " - %s: %s instead of %s", sale.offer().getResult().getHoverName(), price(sale.offer(), sale.price()), price(sale.offer(), Sales.usual(sale.offer()))).withStyle(ChatFormatting.GRAY));
            if (demand != null) lines.add(text("demand", " - pays %s%% more for the rarity of %s", demand.percent(), "#" + demand.kind()).withStyle(ChatFormatting.GRAY));
        }
        if (lines.isEmpty()) lines.add(text("nothing", "Nothing is on sale around here today."));
        for (Component line : lines.subList(0, Math.min(LINES, lines.size()))) source.sendSuccess(() -> line, false);
        if (lines.size() > LINES) source.sendSuccess(() -> Component.translatableWithFallback("tradescope.limits.more", "%s more lines", lines.size() - LINES).withStyle(ChatFormatting.GRAY), false);
        return found;
    }

    /** Emeralds as a number, coins with their names. */
    private static Object price(MerchantOffer offer, Fraction price) {
        return Currency.current().hasPurse() ? Coins.text(Currency.current(), Currency.current().units(Currency.current().roundedUp(Sales.money(offer, price)))) : price.floor();
    }

    // ---------------------------------------------------------------- regular customers

    /** All professions that stand in the village, or only one. Returns at how many of them something was set. */
    private static int regular(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        if (!Services.CONFIG.hasRegularSales()) throw NO_REGULARS.create();
        Collection<ServerPlayer> players = EntityArgument.getPlayers(context, "player");
        int days = Math.min(IntegerArgumentType.getInteger(context, "traded"), Services.CONFIG.regularDays());
        Village village = village(context);
        ResourceLocation only = who(context);
        if (only != null && !BuiltInRegistries.VILLAGER_PROFESSION.containsKey(only)) throw UNKNOWN.create(only);
        Set<ResourceLocation> traders = new TreeSet<>();
        if (only != null) traders.add(only);
        else for (Merchant merchant : merchants(context.getSource().getLevel(), Vec3.atCenterOf(village.middle()), Services.CONFIG.villageRadius())) {
            if (!(merchant instanceof Villager villager) || Villages.of(villager, false) != village.id()) continue;
            VillagerProfession profession = villager.getVillagerData().getProfession();
            if (profession != VillagerProfession.NONE && profession != VillagerProfession.NITWIT) traders.add(Traders.idOf(villager));
        }
        int done = 0;
        for (ServerPlayer player : players) {
            Set<ResourceLocation> all = new LinkedHashSet<>(traders);
            // Also where the villager is somewhere else right now, or 0 would leave something behind.
            if (only == null) for (String place : Limits.bought(player).regulars().keySet()) if (place.startsWith(village.id() + "/")) all.add(ResourceLocation.parse(place.substring(place.indexOf('/') + 1)));
            for (ResourceLocation trader : all) Sales.setRegular(player, village.id(), trader, days);
            done += all.size();
            context.getSource().sendSuccess(() -> days >= Services.CONFIG.regularDays() ? text("regular.full", "%s: %s of %s days in village %s, professions: %s. The own sale comes with the next restock.", player.getDisplayName(), days, Services.CONFIG.regularDays(), village.id(), all.size())
                : text("regular", "%s: %s of %s days in village %s, professions: %s.", player.getDisplayName(), days, Services.CONFIG.regularDays(), village.id(), all.size()), true);
        }
        changed(context.getSource().getServer());
        return done;
    }
}
