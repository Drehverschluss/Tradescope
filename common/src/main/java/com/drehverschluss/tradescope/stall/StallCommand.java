package com.drehverschluss.tradescope.stall;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import java.util.function.Function;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * /tradescope stall remove takes down the own stall you look at. Everything else is for operators only: it changes the stall you look at, or the one at a position at the end of the command.
 * tier &lt;1 to 5&gt;, form &lt;id&gt;, keeper &lt;nobody, owner, merchant&gt;, light &lt;auto, on, off&gt;, turn &lt;left, right&gt;, give &lt;form&gt; &lt;tier&gt;
 */
public final class StallCommand {
    static final String REMOVE = "tradescope stall remove";
    private static final SimpleCommandExceptionType NONE = new SimpleCommandExceptionType(Component.translatable("tradescope.stall.command.none"));

    private StallCommand() {}

    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        LiteralArgumentBuilder<CommandSourceStack> light = admin("light");
        for (StallData.Light choice : StallData.Light.values()) light.then(at(Commands.literal(choice.getSerializedName()), context -> data -> data.withLight(choice)));
        LiteralArgumentBuilder<CommandSourceStack> keeper = admin("keeper");
        for (StallData.Keeper choice : StallData.Keeper.values()) keeper.then(at(Commands.literal(choice.getSerializedName()), context -> data -> data.withKeeper(choice)));
        return Commands.literal("stall").then(light).then(keeper)
            // Everybody can use it, Stalls.takeDown asks for the owner. Only operators name a position.
            .then(Commands.literal("remove").executes(context -> remove(context, seen(context))).then(Commands.argument("pos", BlockPosArgument.blockPos()).requires(source -> source.hasPermission(2)).executes(context -> remove(context, named(context)))))
            .then(admin("tier").then(at(Commands.argument("tier", IntegerArgumentType.integer(1, StallData.TIERS)), context -> data -> data.withTier(IntegerArgumentType.getInteger(context, "tier")))))
            .then(admin("form").then(at(form(), context -> data -> data.withForm(ResourceLocationArgument.getId(context, "form")))))
            .then(admin("turn").then(turn("left", Direction::getCounterClockWise)).then(turn("right", Direction::getClockWise)))
            .then(admin("give").then(form().then(Commands.argument("tier", IntegerArgumentType.integer(1, StallData.TIERS)).executes(StallCommand::give))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> admin(String name) {
        return Commands.literal(name).requires(source -> source.hasPermission(2));
    }

    private static int remove(CommandContext<CommandSourceStack> context, StallEntity stall) throws CommandSyntaxException {
        StallTrouble trouble = Stalls.takeDown(context.getSource().getPlayerOrException(), stall);
        if (trouble != null) {
            context.getSource().sendFailure(trouble.text());
            return 0;
        }
        context.getSource().sendSuccess(() -> Component.translatable("tradescope.stall.command.removed"), false);
        return 1;
    }

    private static ArgumentBuilder<CommandSourceStack, ?> form() {
        return Commands.argument("form", ResourceLocationArgument.id())
            .suggests((context, builder) -> SharedSuggestionProvider.suggestResource(context.getSource().registryAccess().registryOrThrow(StallForm.REGISTRY).keySet(), builder));
    }

    /** With and without a position at the end. */
    private static ArgumentBuilder<CommandSourceStack, ?> at(ArgumentBuilder<CommandSourceStack, ?> last, Function<CommandContext<CommandSourceStack>, Function<StallData, StallData>> change) {
        return last.executes(context -> change(context, seen(context), change)).then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(context -> change(context, named(context), change)));
    }

    private static int change(CommandContext<CommandSourceStack> context, StallEntity stall, Function<CommandContext<CommandSourceStack>, Function<StallData, StallData>> change) throws CommandSyntaxException {
        StallData data = change.apply(context).apply(stall.look().data());
        checkForm(context, data.form());
        stall.setData(data);
        context.getSource().sendSuccess(() -> Component.translatable("tradescope.stall.command.done", data.tier(), StallItem.formName(data), Component.translatable("tradescope.stall.light." + data.light().getSerializedName())), true);
        return 1;
    }

    private static void checkForm(CommandContext<CommandSourceStack> context, ResourceLocation form) throws CommandSyntaxException {
        if (!context.getSource().registryAccess().registryOrThrow(StallForm.REGISTRY).containsKey(form)) throw new SimpleCommandExceptionType(Component.translatable("tradescope.stall.command.unknown", form.toString())).create();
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

    private static StallEntity seen(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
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
