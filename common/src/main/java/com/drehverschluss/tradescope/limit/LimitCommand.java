package com.drehverschluss.tradescope.limit;

import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.coin.Coins;
import com.drehverschluss.tradescope.gambler.OwnTrader;
import com.drehverschluss.tradescope.gambler.OwnTraders;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.stall.StallWorker;
import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trader.Traders;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;

/** For operators: what a player has traded today and how much money there was for it, giving everything back, and the village somebody stands in. Players may be offline. */
public final class LimitCommand {
    private static final int LINES = 30;
    private static final SimpleCommandExceptionType OFF = new SimpleCommandExceptionType(text("off", "Nothing is limited here. Set dailyLimit or funds = \"on\" in tradescope-server.toml, or preset = \"rpg\" and restart the server."));

    private LimitCommand() {}

    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("limits").requires(source -> source.hasPermission(2))
            .then(Commands.literal("show").then(Commands.argument("player", GameProfileArgument.gameProfile()).executes(LimitCommand::show)))
            .then(Commands.literal("reset").then(Commands.literal("all").executes(LimitCommand::resetAll))
                .then(Commands.argument("player", GameProfileArgument.gameProfile()).executes(LimitCommand::reset)));
    }

    public static LiteralArgumentBuilder<CommandSourceStack> buildVillage() {
        return Commands.literal("village").requires(source -> source.hasPermission(2)).executes(LimitCommand::village);
    }

    /** Also readable for clients without Tradescope. */
    private static MutableComponent text(String key, String english, Object... args) {
        return Component.translatableWithFallback("tradescope.limits." + key, english, args);
    }

    private static MinecraftServer server(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        if (!Limits.countsDays()) throw OFF.create();
        return context.getSource().getServer();
    }

    private static void say(CommandContext<CommandSourceStack> context, Component text) {
        context.getSource().sendSuccess(() -> text, false);
    }

    // ---------------------------------------------------------------- players

    /** What a player has traded, also from the file if the player is not here. */
    private static Bought bought(MinecraftServer server, GameProfile player) {
        ServerPlayer online = server.getPlayerList().getPlayer(player.getId());
        if (online != null) return Limits.bought(online);
        Bought bought = new Bought();
        Path file = server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(player.getId() + ".dat");
        try {
            if (Files.exists(file)) bought.load(NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()).getCompound(Bought.KEY));
        } catch (IOException e) { // being written at this very moment: as if there was nothing
            return bought;
        }
        bought.update(server, player.getId());
        return bought;
    }

    /** Returns how many different goods they were. */
    private static int show(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        MinecraftServer server = server(context);
        int all = 0;
        for (GameProfile player : GameProfileArgument.getGameProfiles(context, "player")) {
            Bought bought = bought(server, player);
            List<Component> lines = new ArrayList<>();
            bought.all(false).forEach((place, goods) -> {
                int end = place.indexOf('/');
                if (place.startsWith(Limits.EVERYWHERE)) {
                    OwnTrader own = OwnTraders.get(ResourceLocation.parse(place.substring(end + 1)));
                    lines.add(text("everywhere", "%s, wherever he is", own == null ? place.substring(end + 1) : own.look().title()));
                    goods(goods, lines);
                    return;
                }
                Village village = Villages.of(server).get(Integer.parseInt(place.substring(0, end)));
                lines.add(text("place", "%s in village %s (%s)", profession(ResourceLocation.parse(place.substring(end + 1))), place.substring(0, end), village == null ? "?" : village.middle().toShortString()));
                goods(goods, lines);
            });
            bought.all(true).values().forEach(goods -> {
                lines.add(text("visitor", "A trader that leaves again"));
                goods(goods, lines);
            });
            int different = Stream.of(false, true).flatMap(visitors -> bought.all(visitors).values().stream()).mapToInt(goods -> goods.size() - (goods.containsKey(MerchantFunds.MONEY) ? 1 : 0)).sum();
            // Only found items were sold: that is a trade as well.
            boolean traded = different > 0 || !lines.isEmpty();
            all += different;
            say(context, !traded ? text("nothing", "%s hasn't traded anything today.", player.getName()) : text("player", "%s has traded today, in pieces:", player.getName()));
            villages(bought, server, lines);
            for (Component line : lines.subList(0, Math.min(LINES, lines.size()))) say(context, line);
            if (lines.size() > LINES) say(context, text("more", "%s more lines", lines.size() - LINES).withStyle(ChatFormatting.GRAY));
        }
        return all;
    }

    /** In how many villages merchants of the same kind have paid the player. */
    private static void villages(Bought bought, MinecraftServer server, List<Component> lines) {
        int most = Services.CONFIG.fundsVillages();
        if (!Services.CONFIG.hasFunds() || most == 0) return;
        Map<String, Integer> kinds = new TreeMap<>();
        MerchantFunds.towns(bought).keySet().forEach(place -> kinds.merge(place.substring(place.indexOf('/') + 1), 1, Integer::sum));
        kinds.forEach((kind, towns) -> lines.add(text("villages", "Villages that have paid money, %s: %s of %s", profession(ResourceLocation.parse(kind)), towns, most)));
    }

    private static void goods(Map<String, Long> goods, List<Component> lines) {
        goods.forEach((key, pieces) -> {
            if (key.equals(MerchantFunds.MONEY)) {
                Fraction emeralds = new Fraction(pieces, Funds.UNITS);
                if (Currency.current().hasPurse()) lines.add(Component.literal(" - ").append(text("money.coins", "money paid out: %s", Coins.text(Currency.current(), emeralds))).withStyle(ChatFormatting.GOLD));
                else lines.add(Component.literal(" - ").append(text("money", "money paid out: %s emeralds", emeralds.denominator() == 1 ? "" + emeralds.numerator() : String.format(Locale.ROOT, "%.2f", (double) pieces / Funds.UNITS))).withStyle(ChatFormatting.GOLD));
                return;
            }
            ResourceLocation item = ResourceLocation.tryParse(Goods.item(key));
            Component name = Goods.item(key).isEmpty() || item == null ? text("conditions", "items with certain properties") : BuiltInRegistries.ITEM.get(item).getDescription();
            boolean sold = key.charAt(0) == Goods.SOLD;
            lines.add(Component.literal(" - ").append(sold ? text("sold", "sold: %s × %s", pieces, name) : text("bought", "bought: %s × %s", pieces, name)).withStyle(ChatFormatting.GRAY));
        });
    }

    private static int reset(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        MinecraftServer server = server(context);
        int done = 0;
        for (GameProfile player : GameProfileArgument.getGameProfiles(context, "player")) {
            TradeDay.of(server).reset(player.getId());
            context.getSource().sendSuccess(() -> text("reset", "%s can trade everything again.", player.getName()), true);
            done++;
        }
        Limits.refresh(server);
        return done;
    }

    private static int resetAll(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        MinecraftServer server = server(context);
        TradeDay.of(server).resetAll();
        Limits.refresh(server);
        context.getSource().sendSuccess(() -> text("reset_all", "All players can trade everything again."), true);
        return 1;
    }

    // ---------------------------------------------------------------- villages

    private static Component profession(ResourceLocation id) {
        String mod = id.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE) ? "" : id.getNamespace() + ".";
        return Component.translatableWithFallback(EntityType.VILLAGER.getDescriptionId() + "." + mod + id.getPath(), id.toString());
    }

    /** Returns how many merchants belong to it right now. */
    private static int village(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        MinecraftServer server = server(context);
        ServerLevel level = context.getSource().getLevel();
        BlockPos here = BlockPos.containing(context.getSource().getPosition());
        Village village = Villages.of(server).at(level, here);
        if (village == null) {
            context.getSource().sendFailure(text("no_village", "No village here. It begins with the first trade with a villager."));
            return 0;
        }
        int radius = Services.CONFIG.villageRadius();
        List<Villager> merchants = new ArrayList<>(level.getEntitiesOfClass(Villager.class, new AABB(village.middle()).inflate(radius, level.getHeight(), radius)));
        StallWorker.forEach(villager -> { if (villager.level() == level) merchants.add(villager); });
        Map<String, Integer> professions = new TreeMap<>();
        for (Villager merchant : merchants) {
            VillagerProfession profession = merchant.getVillagerData().getProfession();
            if (profession != VillagerProfession.NONE && profession != VillagerProfession.NITWIT && Villages.of(merchant, false) == village.id()) professions.merge(Traders.idOf(merchant).toString(), 1, Integer::sum);
        }
        int all = professions.values().stream().mapToInt(Integer::intValue).sum();
        say(context, text("village", "Village %s, middle at %s, %s blocks from here", village.id(), village.middle().toShortString(), Math.round(village.distance(here))));
        say(context, text("merchants", "Traders that are loaded: %s, professions: %s", all, professions.size()));
        professions.forEach((profession, count) -> say(context, Component.literal(" - ").append(profession(ResourceLocation.parse(profession))).append(": " + count).withStyle(ChatFormatting.GRAY)));
        return all;
    }
}
