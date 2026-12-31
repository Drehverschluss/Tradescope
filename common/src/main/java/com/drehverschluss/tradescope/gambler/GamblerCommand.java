package com.drehverschluss.tradescope.gambler;

import com.drehverschluss.tradescope.gambler.OwnTrader.Appears;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import java.util.Map;
import java.util.TreeMap;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** /tradescope gambler says how long he has not been here, and lets him come at once. /tradescope traders is the same for everybody a pack has made up, and gives their eggs. */
public final class GamblerCommand {
    private static final DynamicCommandExceptionType UNKNOWN = new DynamicCommandExceptionType(name -> text("unknown", "There's no custom trader %s. Their files are in data/<namespace>/tradescope/custom_traders.", name.toString()));
    /** Set by the loader while it registers it. */
    public static Item egg;

    private GamblerCommand() {}

    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("gambler").requires(source -> source.hasPermission(2)).executes(context -> tell(context, OwnTraders.get(Gambler.ID))).then(Commands.literal("spawn").executes(context -> spawn(context, OwnTraders.get(Gambler.ID))));
    }

    public static LiteralArgumentBuilder<CommandSourceStack> buildTraders() {
        return Commands.literal("traders").requires(source -> source.hasPermission(2)).executes(GamblerCommand::all)
            .then(Commands.literal("spawn").then(kind().executes(context -> spawn(context, trader(context)))))
            .then(Commands.literal("egg").then(kind().executes(context -> give(context, context.getSource().getPlayerOrException()))
                .then(Commands.argument("player", EntityArgument.player()).executes(context -> give(context, EntityArgument.getPlayer(context, "player"))))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, ResourceLocation> kind() {
        return Commands.argument("trader", ResourceLocationArgument.id()).suggests((context, builder) -> SharedSuggestionProvider.suggestResource(OwnTraders.all().keySet(), builder));
    }

    private static OwnTrader trader(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ResourceLocation name = ResourceLocationArgument.getId(context, "trader");
        OwnTrader trader = OwnTraders.get(name);
        if (trader == null) throw UNKNOWN.create(name);
        return trader;
    }

    /** Also readable for clients without Tradescope. */
    private static MutableComponent text(String key, String english, Object... args) {
        return Component.translatableWithFallback("tradescope.gambler." + key, english, args);
    }

    // ---------------------------------------------------------------- how long he has not been here

    private static Component state(GamblerSpawner spawner, OwnTrader trader) {
        ResourceLocation kind = trader.look().kind();
        Appears appears = trader.appearsNow();
        int failures = spawner.failures(kind);
        Component attempts = failures == 1 ? text("attempts.one", "%s: one attempt since he came the last time.", trader.look().title()) : text("attempts", "%2$s: %1$s attempts since he came the last time.", failures, trader.look().title());
        return attempts.copy().append(" ").append(appears != null ? text("next", "Next attempt in %s min, with a chance of %s%%.", Mth.positiveCeilDiv(spawner.ticksToNext(kind, appears), 1200), appears.after(failures))
            : trader.look().isGambler() ? text("off", "The gambler doesn't show up on this server. Set gambler = \"on\" in tradescope-server.toml, or preset = \"rpg\" and restart the server.") : text("never", "Never shows up on its own. Its file doesn't allow it."));
    }

    /** Returns how many attempts have failed since he came the last time. */
    private static int tell(CommandContext<CommandSourceStack> context, OwnTrader trader) {
        GamblerSpawner spawner = GamblerSpawner.of(context.getSource().getServer());
        context.getSource().sendSuccess(() -> state(spawner, trader), false);
        return spawner.failures(trader.look().kind());
    }

    /** Returns how many there are. */
    private static int all(CommandContext<CommandSourceStack> context) {
        GamblerSpawner spawner = GamblerSpawner.of(context.getSource().getServer());
        Map<ResourceLocation, OwnTrader> all = new TreeMap<>(OwnTraders.all());
        all.forEach((kind, trader) -> context.getSource().sendSuccess(() -> Component.literal(kind + ": ").withStyle(ChatFormatting.GRAY).append(state(spawner, trader)), false));
        return all.size();
    }

    // ---------------------------------------------------------------- here he is

    private static int spawn(CommandContext<CommandSourceStack> context, @Nullable OwnTrader trader) {
        Gambler gambler = GamblerSpawner.comeNear(context.getSource().getLevel(), BlockPos.containing(context.getSource().getPosition()), trader);
        if (gambler == null) {
            context.getSource().sendFailure(text("no_place", "There's no room for %s here.", trader.look().title()));
            return 0;
        }
        context.getSource().sendSuccess(() -> text("came", "%s is here. He moves on after %s min.", trader.look().title(), gambler.minutesLeft()), true);
        return 1;
    }

    /** The one egg there is, but it knows who comes out of it. */
    public static ItemStack egg(OwnTrader trader) {
        ItemStack stack = new ItemStack(egg);
        if (trader.look().isGambler()) return stack;
        CompoundTag who = new CompoundTag();
        who.putString("id", Gambler.ID.toString());
        who.putString("Kind", trader.look().kind().toString());
        stack.set(DataComponents.ENTITY_DATA, CustomData.of(who));
        stack.set(DataComponents.ITEM_NAME, Component.translatable("tradescope.gambler.egg", trader.look().title()));
        return stack;
    }

    private static int give(CommandContext<CommandSourceStack> context, ServerPlayer player) throws CommandSyntaxException {
        ItemStack stack = egg(trader(context));
        Component name = stack.getHoverName();
        player.getInventory().placeItemBackInInventory(stack);
        context.getSource().sendSuccess(() -> text("egg_given", "%s now has: %s", player.getName(), name), true);
        return 1;
    }
}
