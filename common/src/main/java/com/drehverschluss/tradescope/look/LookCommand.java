package com.drehverschluss.tradescope.look;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.look.model.LookImport;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

/**
 * For operators, command blocks and the console: /tradescope look unlock &lt;player&gt; &lt;look&gt;, lock &lt;player&gt; &lt;look&gt; and list [player]. import &lt;models&gt; [id] makes a pack out of models from Blockbench. So quests, scripts, ranks and events can give a look. The
 * players may be offline.
 */
public final class LookCommand {
    private static final DynamicCommandExceptionType UNKNOWN = new DynamicCommandExceptionType(look -> Component.translatable("tradescope.look.command.unknown", look.toString()));

    private interface Change {
        boolean apply(MinecraftServer server, GameProfile player, ResourceLocation look);
    }

    private LookCommand() {}

    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("look").requires(source -> source.hasPermission(2))
            .then(Commands.literal("unlock").then(change("unlocked", (server, player, look) -> LookUnlocks.unlock(server, player.getId(), look, Unlock.Way.COMMAND))))
            .then(Commands.literal("lock").then(change("locked", (server, player, look) -> LookUnlocks.lock(server, player.getId(), look))))
            .then(Commands.literal("import").executes(LookCommand::sources).then(Commands.argument("models", StringArgumentType.string()).suggests((context, builder) -> SharedSuggestionProvider.suggest(LookImport.sources().stream().map(StringArgumentType::escapeIfRequired), builder))
                .executes(context -> read(context, null, false)).then(Commands.argument("id", ResourceLocationArgument.id()).executes(context -> read(context, ResourceLocationArgument.getId(context, "id"), false))
                    .then(Commands.literal("replace").executes(context -> read(context, ResourceLocationArgument.getId(context, "id"), true))))))
            .then(Commands.literal("list").executes(LookCommand::list).then(players().executes(LookCommand::listOf)));
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, GameProfileArgument.Result> players() {
        return Commands.argument("player", GameProfileArgument.gameProfile());
    }

    private static ArgumentBuilder<CommandSourceStack, ?> change(String key, Change change) {
        return players().then(Commands.argument("look", ResourceLocationArgument.id())
            .suggests((context, builder) -> SharedSuggestionProvider.suggestResource(Looks.all().stream().map(Look::id), builder)).executes(context -> change(context, key, change)));
    }

    /** "end" is enough for one of Tradescope. */
    private static Look look(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ResourceLocation id = ResourceLocationArgument.getId(context, "look");
        Look look = Looks.get(id);
        if (look == null && id.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE)) look = Looks.get(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, id.getPath()));
        if (look == null || Looks.missesMod(look.id())) throw UNKNOWN.create(id);
        return look;
    }

    /** Returns for how many players something has changed. */
    private static int change(CommandContext<CommandSourceStack> context, String key, Change change) throws CommandSyntaxException {
        Look look = look(context);
        int changed = 0;
        for (GameProfile player : GameProfileArgument.getGameProfiles(context, "player")) {
            if (change.apply(context.getSource().getServer(), player, look.id())) {
                changed++;
                context.getSource().sendSuccess(() -> Component.translatable("tradescope.look.command." + key, player.getName(), look.name()), true);
            } else {
                boolean everybody = LookUnlocks.has(context.getSource().getServer(), new java.util.UUID(0, 0), look.id());
                context.getSource().sendFailure(Component.translatable("tradescope.look.command." + (everybody ? "everybody" : key + ".already"), player.getName(), look.name()));
            }
        }
        return changed;
    }

    // ---------------------------------------------------------------- models from Blockbench

    private static final int LINES = 20;
    /** One after the other: they may write to the same place. */
    private static final AtomicBoolean READING = new AtomicBoolean();

    private static MutableComponent text(String key, Object... args) {
        return Component.translatable("tradescope.look.import." + key, args);
    }

    private static int sources(CommandContext<CommandSourceStack> context) {
        List<String> names = LookImport.sources();
        String folder = LookImport.shown(LookImport.folder());
        if (names.isEmpty()) context.getSource().sendFailure(text("nothing_there", folder));
        else context.getSource().sendSuccess(() -> text("sources", folder, String.join(", ", names)), false);
        return names.size();
    }

    /** Reading takes a moment, so the server goes on meanwhile. */
    private static int read(CommandContext<CommandSourceStack> context, @Nullable ResourceLocation wanted, boolean replace) {
        CommandSourceStack source = context.getSource();
        String models = StringArgumentType.getString(context, "models");
        ResourceLocation id = LookImport.id(models, wanted);
        if (!READING.compareAndSet(false, true)) {
            source.sendFailure(text("busy"));
            return 0;
        }
        source.sendSuccess(() -> text("reading", models), false);
        Util.ioPool().execute(() -> {
            LookImport.Result result;
            try {
                result = LookImport.run(models, id, replace);
            } catch (RuntimeException e) {
                Constants.LOG.error("The models {} cannot be read", models, e);
                result = new LookImport.Result(id, List.of(text("failed")), List.of(), LookImport.packs(), false, List.of(), false);
            } finally {
                READING.set(false);
            }
            LookImport.Result done = result;
            source.getServer().execute(() -> tell(source, models, done));
        });
        return 1;
    }

    private static void tell(CommandSourceStack source, String models, LookImport.Result result) {
        if (!result.problems().isEmpty()) {
            source.sendFailure(text("problems", models, result.problems().size()));
            for (Component problem : result.problems().subList(0, Math.min(LINES, result.problems().size()))) source.sendFailure(Component.literal("- ").append(problem));
            if (result.problems().size() > LINES) source.sendFailure(text("more", result.problems().size() - LINES));
            for (Component problem : result.problems()) Constants.LOG.warn("Look {}: {}", result.id(), problem.getString());
            return;
        }
        for (Component note : result.notes()) source.sendSuccess(() -> note.copy().withStyle(ChatFormatting.GRAY), false);
        if (result.exists()) {
            String command = "/tradescope look import " + StringArgumentType.escapeIfRequired(models) + " " + result.id() + " replace";
            source.sendSuccess(() -> text("exists", LookImport.shown(result.pack())).append(" ").append(text("replace").withStyle(style -> style.withColor(ChatFormatting.GREEN).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(command))))), false);
            return;
        }
        String levels = result.levels().stream().map(String::valueOf).collect(Collectors.joining(", "));
        source.sendSuccess(() -> text("done", result.id().toString(), levels).withStyle(ChatFormatting.GREEN), true);
        source.sendSuccess(() -> text("pack", Component.literal(LookImport.shown(result.pack())).withStyle(style -> style.withUnderlined(true).withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, result.pack().toString()))
            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, text("copy"))))), false);
        source.sendSuccess(() -> text(result.forProfession() ? "next.profession" : "next"), false);
    }

    private static int list(CommandContext<CommandSourceStack> context) {
        for (Look look : Looks.listed()) {
            MutableComponent ways = Component.empty();
            Unlock unlock = Looks.unlock(look.id());
            if (unlock != null) for (Unlock.Way way : unlock.ways()) ways.append(ways.getSiblings().isEmpty() ? "" : ", ").append(way.key());
            Component line = Component.translatable("tradescope.look.command.entry", look.name(), look.id().toString(), ways);
            context.getSource().sendSuccess(() -> look.there() ? line : line.copy().append(" ").append(Component.translatable("tradescope.look.command.off")).withStyle(ChatFormatting.GRAY), false);
        }
        return Looks.listed().size();
    }

    private static int listOf(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        MinecraftServer server = context.getSource().getServer();
        int open = 0;
        Collection<GameProfile> players = GameProfileArgument.getGameProfiles(context, "player");
        for (GameProfile player : players) {
            context.getSource().sendSuccess(() -> Component.translatable("tradescope.look.command.player", player.getName()), false);
            for (Look look : Looks.all()) {
                boolean has = LookUnlocks.has(server, player.getId(), look.id());
                Unlock.Way way = LookUnlocks.way(server, player.getId(), look.id());
                if (has) open++;
                context.getSource().sendSuccess(() -> Component.literal(" ").append(look.name()).append(way == null ? "" : " (" + way.key() + ")").withStyle(has ? ChatFormatting.GREEN : ChatFormatting.GRAY), false);
            }
        }
        return open;
    }
}
