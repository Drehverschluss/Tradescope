package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.network.stall.StallNetwork;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import java.util.function.Function;
import java.util.function.IntUnaryOperator;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * For operators only. /tradescope stall changes the stall you look at, or the one at a position at the end of the command:
 * tier &lt;1 to 5&gt;, form &lt;id&gt;, keeper &lt;nobody, owner, merchant&gt;, light &lt;auto, on, off&gt;, text reset, turn &lt;left, right&gt;, remove. And give &lt;form&gt; &lt;tier&gt;.
 * /tradescope stalls add, set, get, reset is about how many stalls a player can sell at. It also works for players who are offline. And release all, see {@link StallRelease}.
 */
public final class StallCommand {
    static final String REMOVE = "tradescope stall remove";
    private static final SimpleCommandExceptionType NOT_EMPTY = new SimpleCommandExceptionType(Component.translatable("tradescope.stall.trouble.not_empty"));
    private static final SimpleCommandExceptionType DISMISS_FIRST = new SimpleCommandExceptionType(Component.translatable("tradescope.stall.trouble.dismiss_first"));
    private static final SimpleCommandExceptionType NONE = new SimpleCommandExceptionType(Component.translatable("tradescope.stall.command.none"));

    private StallCommand() {}

    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        LiteralArgumentBuilder<CommandSourceStack> light = Commands.literal("light");
        for (StallData.Light choice : StallData.Light.values()) light.then(at(Commands.literal(choice.getSerializedName()), context -> data -> data.withLight(choice)));
        LiteralArgumentBuilder<CommandSourceStack> keeper = Commands.literal("keeper");
        for (StallData.Keeper choice : StallData.Keeper.values()) if (choice != StallData.Keeper.VILLAGER) keeper.then(at(Commands.literal(choice.getSerializedName()), context -> data -> data.withKeeper(choice)));
        return admin("stall").then(light).then(keeper)
            .then(Commands.literal("remove").executes(context -> remove(context, seen(context))).then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(context -> remove(context, named(context)))))
            .then(Commands.literal("tier").then(at(Commands.argument("tier", IntegerArgumentType.integer(1, StallData.TIERS)), context -> data -> data.withTier(IntegerArgumentType.getInteger(context, "tier")))))
            .then(Commands.literal("form").then(at(form(), context -> data -> data.withForm(ResourceLocationArgument.getId(context, "form")))))
            .then(Commands.literal("text").then(at(Commands.literal("reset"), context -> data -> data.withText(StallText.EMPTY))))
            .then(Commands.literal("turn").then(turn("left", Direction::getCounterClockWise)).then(turn("right", Direction::getClockWise)))
            .then(Commands.literal("give").then(form().then(Commands.argument("tier", IntegerArgumentType.integer(1, StallData.TIERS)).executes(StallCommand::give))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> admin(String name) {
        return Commands.literal(name).requires(source -> source.hasPermission(2));
    }

    /** /tradescope stalls: a permission or the setting says how many, this gives some on top for good, for example as the reward of a quest. */
    public static LiteralArgumentBuilder<CommandSourceStack> buildLimits() {
        return admin("stalls")
            .then(Commands.literal("release").then(Commands.literal("all").executes(context -> StallRelease.count(context.getSource())).then(Commands.literal("confirm").executes(context -> StallRelease.start(context.getSource())))))
            .then(Commands.literal("add").then(players().then(Commands.argument("number", IntegerArgumentType.integer(-StallList.MOST_EXTRA, StallList.MOST_EXTRA)).executes(context -> limit(context, extra -> extra + number(context))))))
            .then(Commands.literal("set").then(players().then(Commands.argument("number", IntegerArgumentType.integer(0, StallList.MOST_EXTRA)).executes(context -> limit(context, extra -> number(context))))))
            .then(Commands.literal("reset").then(players().executes(context -> limit(context, extra -> 0))))
            .then(Commands.literal("get").then(players().executes(context -> limit(context, extra -> extra))));
    }

    private static ArgumentBuilder<CommandSourceStack, ?> players() {
        return Commands.argument("player", GameProfileArgument.gameProfile());
    }

    private static int number(CommandContext<CommandSourceStack> context) {
        return IntegerArgumentType.getInteger(context, "number");
    }

    /** Returns how many stalls the last of the players can sell at, so other commands can use it. */
    private static int limit(CommandContext<CommandSourceStack> context, IntUnaryOperator change) throws CommandSyntaxException {
        MinecraftServer server = context.getSource().getServer();
        StallList list = StallList.of(server);
        int most = 0;
        for (GameProfile player : GameProfileArgument.getGameProfiles(context, "player")) {
            int before = list.extra(player.getId()), now = Math.max(0, change.applyAsInt(before));
            if (now != before) list.setExtra(player.getId(), now);
            most = StallList.most(server, player.getId());
            Component limit = most < 0 ? Component.translatable("tradescope.stall.command.unlimited") : Component.literal("" + most);
            context.getSource().sendSuccess(() -> Component.translatable("tradescope.stall.command.limit", player.getName(), list.count(server, player.getId()), limit, list.extra(player.getId())), now != before);
        }
        // An open window of an empty stall shows the number.
        for (ServerPlayer player : server.getPlayerList().getPlayers()) if (player.containerMenu instanceof OwnStallMenu menu) StallNetwork.update(player, menu);
        return Math.max(0, most);
    }

    private static int remove(CommandContext<CommandSourceStack> context, StallEntity stall) throws CommandSyntaxException {
        StallTrouble trouble = Stalls.takeDown(context.getSource().getPlayerOrException(), stall);
        if (trouble != null) {
            context.getSource().sendFailure(trouble.text());
            if (trouble.reason() == StallTrouble.Reason.NOT_EMPTY && !stall.shop().lost().isEmpty()) // what cannot simply be taken out
                for (String line : new String[] {"tradescope.stall.hint.lost", "tradescope.stall.hint.lost.throw"}) context.getSource().sendSystemMessage(Component.translatable(line).withStyle(ChatFormatting.GRAY));
            return 0;
        }
        context.getSource().sendSuccess(() -> Component.translatable("tradescope.stall.command.removed"), false);
        return 1;
    }

    private static ArgumentBuilder<CommandSourceStack, ?> form() {
        return Commands.argument("form", ResourceLocationArgument.id())
            .suggests((context, builder) -> SharedSuggestionProvider.suggestResource(StallForm.all(context.getSource().registryAccess()), builder));
    }

    /** With and without a position at the end. */
    private static ArgumentBuilder<CommandSourceStack, ?> at(ArgumentBuilder<CommandSourceStack, ?> last, Function<CommandContext<CommandSourceStack>, Function<StallData, StallData>> change) {
        return last.executes(context -> change(context, seen(context), change)).then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(context -> change(context, named(context), change)));
    }

    private static int change(CommandContext<CommandSourceStack> context, StallEntity stall, Function<CommandContext<CommandSourceStack>, Function<StallData, StallData>> change) throws CommandSyntaxException {
        StallData data = change.apply(context).apply(stall.look().data());
        checkForm(context, data.form());
        // Goods and earnings belong to the owner behind the counter, nobody could get at them any more.
        StallData before = stall.look().data();
        if (stall.worker() != null && (data.keeper() != before.keeper() || !data.form().equals(before.form()) || data.tier() != before.tier())) throw DISMISS_FIRST.create();
        if ((data.keeper() != before.keeper() || !data.form().equals(before.form())) && !stall.isEmpty()) throw NOT_EMPTY.create();
        stall.setData(data);
        if (data.text().isEmpty() && !before.text().isEmpty()) context.getSource().sendSuccess(() -> Component.translatable("tradescope.stall.command.text_reset"), true);
        else context.getSource().sendSuccess(() -> Component.translatable("tradescope.stall.command.done", data.tier(), StallItem.formName(data), Component.translatable("tradescope.stall.light." + data.light().getSerializedName())), true);
        return 1;
    }

    private static void checkForm(CommandContext<CommandSourceStack> context, ResourceLocation form) throws CommandSyntaxException {
        if (!StallForm.all(context.getSource().registryAccess()).contains(form)) throw new SimpleCommandExceptionType(Component.translatable("tradescope.stall.command.unknown", form.toString())).create();
    }

    private static ArgumentBuilder<CommandSourceStack, ?> turn(String name, Function<Direction, Direction> way) {
        return Commands.literal(name).executes(context -> turn(context, seen(context), way)).then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(context -> turn(context, named(context), way)));
    }

    private static int turn(CommandContext<CommandSourceStack> context, StallEntity stall, Function<Direction, Direction> way) {
        StallTrouble trouble = Stalls.turn(stall, way.apply(stall.facing()));
        if (trouble == null) {
            context.getSource().sendSuccess(() -> Component.translatable("tradescope.stall.command.turned"), true);
            return 1;
        }
        context.getSource().sendFailure(Component.translatable("tradescope.stall.command.no_room", trouble.text(), trouble.pos().toShortString()));
        return 0;
    }

    private static int give(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ResourceLocation form = ResourceLocationArgument.getId(context, "form");
        checkForm(context, form);
        ItemStack stack = Stalls.toItem(StallData.NEW.withForm(form).withTier(IntegerArgumentType.getInteger(context, "tier")));
        context.getSource().getPlayerOrException().getInventory().placeItemBackInInventory(stack);
        return 1;
    }

    public static StallEntity seen(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        HitResult hit = context.getSource().getPlayerOrException().pick(16, 1, false);
        return hit instanceof BlockHitResult block ? stall(context.getSource().getLevel(), block.getBlockPos()) : stall(context.getSource().getLevel(), BlockPos.containing(hit.getLocation()));
    }

    private static StallEntity named(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        return stall(context.getSource().getLevel(), BlockPosArgument.getLoadedBlockPos(context, "pos"));
    }

    private static StallEntity stall(ServerLevel level, BlockPos pos) throws CommandSyntaxException {
        BlockState state = level.getBlockState(pos);
        StallEntity stall = state.is(Stalls.block) ? Stalls.find(level, pos, state) : null;
        if (stall == null) throw NONE.create();
        return stall;
    }
}
