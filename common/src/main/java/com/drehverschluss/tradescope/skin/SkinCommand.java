package com.drehverschluss.tradescope.skin;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.skin.model.SkinImport;
import com.drehverschluss.tradescope.stall.StallData;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSyntaxException;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.Dynamic2CommandExceptionType;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.ResourceOrTagKeyArgument;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.stats.StatType;
import net.minecraft.stats.Stats;
import net.minecraft.tags.TagKey;

/**
 * For operators, command blocks and the console: /tradescope skin unlock &lt;player&gt; &lt;skin&gt;, lock &lt;player&gt; &lt;skin&gt; and list [player]. import &lt;models&gt; [id] makes a pack out of models from Blockbench, pack puts all
 * of them into one file for a server, and condition &lt;skin&gt; says how players get one. So quests, scripts, ranks and events can give a skin. The
 * players may be offline.
 */
public final class SkinCommand {
    private static final DynamicCommandExceptionType UNKNOWN = new DynamicCommandExceptionType(skin -> Component.translatable("tradescope.skin.command.unknown", skin.toString()));

    private interface Change {
        boolean apply(MinecraftServer server, GameProfile player, ResourceLocation skin);
    }

    private SkinCommand() {}

    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("skin").requires(source -> source.hasPermission(2))
            .then(Commands.literal("unlock").then(change("unlocked", (server, player, skin) -> SkinUnlocks.unlock(server, player.getId(), skin, Unlock.Way.COMMAND))))
            .then(Commands.literal("lock").then(change("locked", (server, player, skin) -> SkinUnlocks.lock(server, player.getId(), skin))))
            .then(Commands.literal("import").executes(SkinCommand::sources).then(Commands.argument("models", StringArgumentType.string()).suggests((context, builder) -> SharedSuggestionProvider.suggest(SkinImport.sources().stream().map(StringArgumentType::escapeIfRequired), builder))
                .executes(context -> read(context, null, false)).then(Commands.argument("id", ResourceLocationArgument.id()).executes(context -> read(context, ResourceLocationArgument.getId(context, "id"), false))
                    .then(Commands.literal("replace").executes(context -> read(context, ResourceLocationArgument.getId(context, "id"), true))))))
            .then(condition())
            .then(Commands.literal("pack").executes(SkinCommand::pack))
            .then(Commands.literal("list").executes(SkinCommand::list).then(players().executes(SkinCommand::listOf)));
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, GameProfileArgument.Result> players() {
        return Commands.argument("player", GameProfileArgument.gameProfile());
    }

    private static ArgumentBuilder<CommandSourceStack, ?> change(String key, Change change) {
        return players().then(Commands.argument("skin", ResourceLocationArgument.id())
            .suggests((context, builder) -> SharedSuggestionProvider.suggestResource(Skins.all().stream().map(Skin::id), builder)).executes(context -> change(context, key, change)));
    }

    private static Skin skin(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ResourceLocation id = ResourceLocationArgument.getId(context, "skin");
        Skin skin = Skins.find(id);
        if (skin == null || Skins.missesMod(skin.id())) throw UNKNOWN.create(id);
        return skin;
    }

    /** Returns for how many players something has changed. */
    private static int change(CommandContext<CommandSourceStack> context, String key, Change change) throws CommandSyntaxException {
        Skin skin = skin(context);
        int changed = 0;
        for (GameProfile player : GameProfileArgument.getGameProfiles(context, "player")) {
            if (change.apply(context.getSource().getServer(), player, skin.id())) {
                changed++;
                context.getSource().sendSuccess(() -> Component.translatable("tradescope.skin.command." + key, player.getName(), skin.name()), true);
            } else {
                boolean everybody = SkinUnlocks.has(context.getSource().getServer(), new java.util.UUID(0, 0), skin.id());
                context.getSource().sendFailure(Component.translatable("tradescope.skin.command." + (everybody ? "everybody" : key + ".already"), player.getName(), skin.name()));
            }
        }
        return changed;
    }

    // ---------------------------------------------------------------- how to get a skin

    private static final SimpleCommandExceptionType MARKET = new SimpleCommandExceptionType(Component.translatable("tradescope.skin.command.condition.market"));
    private static final Dynamic2CommandExceptionType COUNT = new Dynamic2CommandExceptionType((count, examples) -> Component.translatable("tradescope.skin.command.condition.count", count.toString(), examples.toString()));
    private static final DynamicCommandExceptionType NOTHING = new DynamicCommandExceptionType(what -> Component.translatable("tradescope.skin.command.condition.nothing", what.toString()));
    private static final DynamicCommandExceptionType NO_ADVANCEMENT = new DynamicCommandExceptionType(what -> Component.translatable("tradescope.skin.command.condition.no_advancement", what.toString()));

    private interface Rule {
        /** Null: what the file of the skin says. */
        @Nullable
        JsonElement read(CommandContext<CommandSourceStack> context) throws CommandSyntaxException;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> condition() {
        var skin = Commands.argument("skin", ResourceLocationArgument.id()).suggests((context, builder) -> SharedSuggestionProvider.suggestResource(Skins.listed().stream().map(Skin::id).filter(id -> !id.equals(StallData.MARKET)), builder));
        for (Unlock.Way way : new Unlock.Way[] {Unlock.Way.ALWAYS, Unlock.Way.COMMAND}) skin.then(Commands.literal(way.key()).executes(context -> set(context, one -> new JsonPrimitive(way.key()))));
        skin.then(Commands.literal("reset").executes(context -> set(context, one -> null)));
        skin.then(Commands.literal("advancement").then(Commands.argument("advancement", ResourceLocationArgument.id())
            .suggests((context, builder) -> SharedSuggestionProvider.suggestResource(context.getSource().getServer().getAdvancements().getAllAdvancements().stream().map(AdvancementHolder::id), builder)).executes(context -> set(context, SkinCommand::advancement))));
        for (String kind : Goal.kinds()) {
            StatType<?> type = Goal.type(kind);
            skin.then(Commands.literal(kind).then(Commands.argument("what", ResourceOrTagKeyArgument.resourceOrTagKey(type.getRegistry().key())).suggests((context, builder) -> what(type, builder))
                .executes(context -> set(context, one -> goal(one, kind, type, null)))
                .then(Commands.argument("count", StringArgumentType.word()).suggests((context, builder) -> SharedSuggestionProvider.suggest(List.of("1", "10", "100", "1000"), builder)).executes(context -> set(context, one -> goal(one, kind, type, StringArgumentType.getString(one, "count")))))));
        }
        return Commands.literal("condition").then(skin);
    }

    /** Everything of this kind, every tag, and all monsters. */
    private static <T> CompletableFuture<Suggestions> what(StatType<T> type, SuggestionsBuilder builder) {
        Registry<T> registry = type.getRegistry();
        if (type == Stats.ENTITY_KILLED && Goal.MONSTERS.startsWith(builder.getRemainingLowerCase())) builder.suggest(Goal.MONSTERS);
        SharedSuggestionProvider.suggestResource(registry.getTagNames().map(TagKey::location), builder, "#");
        return SharedSuggestionProvider.suggestResource(registry.keySet(), builder);
    }

    private static JsonElement advancement(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ResourceLocation id = ResourceLocationArgument.getId(context, "advancement");
        if (context.getSource().getServer().getAdvancements().get(id) == null) throw NO_ADVANCEMENT.create(id);
        JsonObject json = new JsonObject();
        json.addProperty("advancement", id.toString());
        return json;
    }

    private static JsonElement goal(CommandContext<CommandSourceStack> context, String kind, StatType<?> type, @Nullable String count) throws CommandSyntaxException {
        String what = written(context.getArgument("what", ResourceOrTagKeyArgument.Result.class));
        if (type == Stats.ENTITY_KILLED && what.equals(ResourceLocation.DEFAULT_NAMESPACE + ":" + Goal.MONSTERS)) what = Goal.MONSTERS;
        Goal goal = Goal.of(kind, what, 1);
        if (goal.stats().isEmpty()) throw NOTHING.create(what);
        JsonObject json = new JsonObject();
        json.addProperty(goal.kind(), what);
        if (count == null) return json;
        try {
            goal.amount().read(count);
        } catch (JsonSyntaxException e) {
            throw COUNT.create(count, goal.amount().examples());
        }
        if (count.chars().allMatch(Character::isDigit)) json.addProperty("count", Integer.parseInt(count));
        else json.addProperty("count", count);
        return json;
    }

    private static String written(ResourceOrTagKeyArgument.Result<?> what) {
        return what.unwrap().map(key -> key.location().toString(), tag -> "#" + tag.location());
    }

    private static int set(CommandContext<CommandSourceStack> context, Rule rule) throws CommandSyntaxException {
        Skin skin = skin(context);
        if (skin.id().equals(StallData.MARKET)) throw MARKET.create();
        JsonElement unlock = rule.read(context);
        MinecraftServer server = context.getSource().getServer();
        try {
            SkinRules.set(skin.id(), unlock);
        } catch (IOException | JsonParseException e) {
            Constants.LOG.error("{} cannot be changed", SkinRules.file(), e);
            context.getSource().sendFailure(Component.translatable("tradescope.skin.command.condition.not_written", SkinImport.shown(SkinRules.file())));
            return 0;
        }
        Skins.apply(server);
        SkinUnlocks.applied(server);
        Skin now = Skins.get(skin.id());
        context.getSource().sendSuccess(() -> Component.translatable(unlock == null ? "tradescope.skin.command.condition.reset" : "tradescope.skin.command.condition.set", now.name(), now.hint()), true);
        return 1;
    }

    // ---------------------------------------------------------------- one pack for a server

    private static int pack(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        SkinPack.Result result;
        try {
            result = SkinPack.write();
        } catch (IOException | RuntimeException e) {
            Constants.LOG.error("{} cannot be written", SkinPack.file(), e);
            source.sendFailure(Component.translatable("tradescope.skin.pack.failed", SkinImport.shown(SkinPack.file()), String.valueOf(e.getMessage())));
            return 0;
        }
        if (!result.clashes().isEmpty()) {
            source.sendFailure(Component.translatable("tradescope.skin.pack.clash"));
            for (String clash : result.clashes().subList(0, Math.min(LINES, result.clashes().size()))) source.sendFailure(Component.literal("- " + clash));
            return 0;
        }
        if (result.files() == 0) {
            source.sendFailure(Component.translatable("tradescope.skin.pack.nothing", SkinImport.shown(SkinImport.packs())));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("tradescope.skin.pack.done", String.join(", ", result.packs())).withStyle(ChatFormatting.GREEN), true);
        if (!result.left().isEmpty()) source.sendSuccess(() -> Component.translatable("tradescope.skin.pack.left", result.left().size(), result.left().getFirst()).withStyle(ChatFormatting.GRAY), false);
        source.sendSuccess(() -> Component.translatable("tradescope.skin.pack.file", copy(SkinImport.shown(result.file()), result.file().toAbsolutePath().normalize().toString())), false);
        source.sendSuccess(() -> Component.translatable("tradescope.skin.pack.sha1", copy(result.sha1(), result.sha1())), false);
        return result.packs().size();
    }

    private static MutableComponent copy(String shown, String copied) {
        return Component.literal(shown).withStyle(style -> style.withUnderlined(true).withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, copied)).withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, text("copy"))));
    }

    // ---------------------------------------------------------------- models from Blockbench

    private static final int LINES = 20;
    /** One after the other: they may write to the same place. */
    private static final AtomicBoolean READING = new AtomicBoolean();

    private static MutableComponent text(String key, Object... args) {
        return Component.translatable("tradescope.skin.import." + key, args);
    }

    private static int sources(CommandContext<CommandSourceStack> context) {
        List<String> names = SkinImport.sources();
        String folder = SkinImport.shown(SkinImport.folder());
        if (names.isEmpty()) context.getSource().sendFailure(text("nothing_there", folder));
        else context.getSource().sendSuccess(() -> text("sources", folder, String.join(", ", names)), false);
        return names.size();
    }

    /** Reading takes a moment, so the server goes on meanwhile. */
    private static int read(CommandContext<CommandSourceStack> context, @Nullable ResourceLocation wanted, boolean replace) {
        CommandSourceStack source = context.getSource();
        String models = StringArgumentType.getString(context, "models");
        ResourceLocation id = SkinImport.id(models, wanted);
        if (!READING.compareAndSet(false, true)) {
            source.sendFailure(text("busy"));
            return 0;
        }
        source.sendSuccess(() -> text("reading", models), false);
        Util.ioPool().execute(() -> {
            SkinImport.Result result;
            try {
                result = SkinImport.run(models, id, replace);
            } catch (RuntimeException e) {
                Constants.LOG.error("The models {} cannot be read", models, e);
                result = new SkinImport.Result(id, List.of(text("failed")), List.of(), SkinImport.packs(), false, List.of(), false);
            } finally {
                READING.set(false);
            }
            SkinImport.Result done = result;
            source.getServer().execute(() -> tell(source, models, done));
        });
        return 1;
    }

    private static void tell(CommandSourceStack source, String models, SkinImport.Result result) {
        if (!result.problems().isEmpty()) {
            source.sendFailure(text("problems", models, result.problems().size()));
            for (Component problem : result.problems().subList(0, Math.min(LINES, result.problems().size()))) source.sendFailure(Component.literal("- ").append(problem));
            if (result.problems().size() > LINES) source.sendFailure(text("more", result.problems().size() - LINES));
            for (Component problem : result.problems()) Constants.LOG.warn("Skin {}: {}", result.id(), problem.getString());
            return;
        }
        for (Component note : result.notes()) source.sendSuccess(() -> note.copy().withStyle(ChatFormatting.GRAY), false);
        if (result.exists()) {
            String command = "/tradescope skin import " + StringArgumentType.escapeIfRequired(models) + " " + result.id() + " replace";
            source.sendSuccess(() -> text("exists", SkinImport.shown(result.pack())).append(" ").append(text("replace").withStyle(style -> style.withColor(ChatFormatting.GREEN).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(command))))), false);
            return;
        }
        String levels = result.levels().stream().map(String::valueOf).collect(Collectors.joining(", "));
        source.sendSuccess(() -> text("done", result.id().toString(), levels).withStyle(ChatFormatting.GREEN), true);
        source.sendSuccess(() -> text("pack", copy(SkinImport.shown(result.pack()), result.pack().toString())), false);
        source.sendSuccess(() -> text(result.forProfession() ? "next.profession" : "next"), false);
    }

    private static int list(CommandContext<CommandSourceStack> context) {
        for (Skin skin : Skins.listed()) {
            MutableComponent ways = Component.empty();
            Unlock unlock = Skins.unlock(skin.id());
            if (unlock != null) for (Unlock.Way way : unlock.ways()) ways.append(ways.getSiblings().isEmpty() ? "" : ", ").append(way.key());
            Component line = Component.translatable("tradescope.skin.command.entry", skin.name(), skin.id().toString(), ways);
            context.getSource().sendSuccess(() -> skin.there() ? line : line.copy().append(" ").append(Component.translatable("tradescope.skin.command.off")).withStyle(ChatFormatting.GRAY), false);
        }
        return Skins.listed().size();
    }

    private static int listOf(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        MinecraftServer server = context.getSource().getServer();
        int open = 0;
        Collection<GameProfile> players = GameProfileArgument.getGameProfiles(context, "player");
        for (GameProfile player : players) {
            context.getSource().sendSuccess(() -> Component.translatable("tradescope.skin.command.player", player.getName()), false);
            for (Skin skin : Skins.all()) {
                boolean has = SkinUnlocks.has(server, player.getId(), skin.id());
                Unlock.Way way = SkinUnlocks.way(server, player.getId(), skin.id());
                if (has) open++;
                context.getSource().sendSuccess(() -> Component.literal(" ").append(skin.name()).append(way == null ? "" : " (" + way.key() + ")").withStyle(has ? ChatFormatting.GREEN : ChatFormatting.GRAY), false);
            }
        }
        return open;
    }
}
