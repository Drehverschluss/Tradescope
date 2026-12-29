package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallProgress;
import com.drehverschluss.tradescope.stall.StallStatistics;
import com.drehverschluss.tradescope.stall.Stalls;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.tree.CommandNode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.TagParser;
import net.minecraft.stats.Stats;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.ModConfigSpec;

/** What is a stall in the code is a shop for everybody else: in texts, files, settings and commands. Only worlds from before the first release still say stall. */
final class NameTests {
    /** "installed" is a word of its own. */
    private static final Pattern STALL = Pattern.compile("(?i)(?<!in)stall");
    private static final Pattern GERMAN = Pattern.compile("(?i)marktst[aä]nd|markt-stand|verkaufsst[aä]nd|\\bSt(and|ands|ände|änden)\\b");
    /** "Laden" alone on a button reads like loading a game. */
    private static final Set<String> ALONE = Set.of("block.tradescope.shop", "tradescope.shop.window.title");

    private NameTests() {}

    static void register() {
        TestList.add("names1_words_of_both_languages", scene -> words());
        TestList.add("names2_names_of_files", scene -> files());
        TestList.add("names3_settings_and_commands", NameTests::settings);
        TestList.add("names4_worlds_with_the_old_names", NameTests::oldWorld);
        TestList.add("names5_both_languages_say_the_same", scene -> bothLanguages());
        TestList.add("names6_every_text_in_the_code", scene -> everyText());
    }

    private static Path root(String folder) {
        return ModList.get().getModFileById(Constants.MOD_ID).getFile().findResource(folder);
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void words() {
        List<String> wrong = new ArrayList<>();
        for (String language : new String[] {"en_us", "de_de"}) {
            JsonObject texts = JsonParser.parseString(read(root("assets/tradescope/lang/" + language + ".json"))).getAsJsonObject();
            check(texts.size() > 1000, "the texts are not there, this proves nothing");
            for (String key : texts.keySet()) {
                String text = texts.get(key).getAsString();
                if (STALL.matcher(key).find() || STALL.matcher(text).find()) wrong.add(language + " " + key + ": " + text);
                if (!language.equals("de_de")) continue;
                // Only with a capital letter it is the noun: "stand" is also a verb
                if (GERMAN.matcher(text).results().anyMatch(match -> Character.isUpperCase(match.group().charAt(0)))) wrong.add(language + " " + key + ": " + text);
                if (text.strip().equals("Laden") && !ALONE.contains(key)) wrong.add(language + " " + key + ": alone on a button");
            }
        }
        same(wrong, List.of(), "still a stall");
    }

    private static JsonObject texts(String language) {
        return JsonParser.parseString(read(root("assets/tradescope/lang/" + language + ".json"))).getAsJsonObject();
    }

    /** "%2$s" stays as it is, "%%" is no place for a value. */
    private static List<String> places(String text) {
        return Pattern.compile("%(?:\\d+\\$)?[sd]").matcher(text.replace("%%", "")).results().map(java.util.regex.MatchResult::group).sorted().toList();
    }

    /** The same keys in both languages, and as many places for values: one too few hides something, one too many makes the game show the raw text. */
    private static void bothLanguages() {
        JsonObject english = texts("en_us"), german = texts("de_de");
        List<String> wrong = new ArrayList<>();
        for (String key : english.keySet()) {
            if (!german.has(key)) wrong.add("only in English: " + key);
            else if (!places(english.get(key).getAsString()).equals(places(german.get(key).getAsString()))) wrong.add(key + ": " + english.get(key) + " " + german.get(key));
        }
        for (String key : german.keySet()) if (!english.has(key)) wrong.add("only in German: " + key);
        same(wrong, List.of(), "the languages differ");
    }

    /** What a call is given first, up to the comma: only the texts in it count, and those with something added are only the beginning of a key. */
    private static List<String> keys(String code, int from) {
        List<String> found = new ArrayList<>();
        int depth = 0;
        for (int i = from; i < code.length(); i++) {
            char c = code.charAt(i);
            if (c == '(') depth++;
            else if (c == ')' && depth-- == 0 || c == ',' && depth == 0) return found;
            else if (c == '"') {
                int end = i + 1;
                while (code.charAt(end) != '"' || code.charAt(end - 1) == '\\') end++;
                String before = code.substring(from, i).stripTrailing(), after = code.substring(end + 1).stripLeading();
                boolean compared = depth > 0 || before.endsWith("==");
                if (!compared && !before.endsWith("+")) found.add(code.substring(i + 1, end) + (after.startsWith("+") ? "*" : ""));
                i = end;
            }
        }
        return found;
    }

    /** Every key that stands in the code has a text. Reads the source, so it only works in the project. */
    private static void everyText() {
        JsonObject texts = texts("en_us");
        Path project = net.neoforged.fml.loading.FMLPaths.GAMEDIR.get().resolve("../../..").normalize();
        List<String> wrong = new ArrayList<>();
        int[] seen = {0};
        Pattern calls = Pattern.compile("\\b(text|say|yellow|moneyText|translatable|translatableWithFallback|new Message|new Wrong|Refusal\\.of)\\("), starts = Pattern.compile("\"(tradescope\\.(?:[a-z_]+\\.)*)\" *\\+");
        for (String folder : new String[] {"common/src/main/java", "neoforge/src/main/java"}) try (Stream<Path> all = Files.walk(project.resolve(folder))) {
            for (Path file : all.filter(one -> one.toString().endsWith(".java")).toList()) {
                String code = read(file);
                Set<String> before = new TreeSet<>(Set.of("", "tradescope.", "tradescope.file.", "tradescope.editor.answer.", "tradescope.swap.refused.", "tradescope.shop.wish."));
                starts.matcher(code).results().forEach(match -> before.add(match.group(1)));
                calls.matcher(code).results().forEach(call -> {
                    for (String key : keys(code, call.end())) {
                        boolean start = key.endsWith("*");
                        String name = start ? key.substring(0, key.length() - 1) : key;
                        if (!name.matches("[a-z_0-9]+(\\.[a-z_0-9]+)*\\.?") || name.contains(".") && !name.startsWith("tradescope.") && call.group(1).startsWith("translatable")) continue; // a text of the game or no key at all
                        seen[0]++;
                        if (before.stream().noneMatch(one -> start ? texts.keySet().stream().anyMatch(text -> text.startsWith(one + name)) : texts.has(one + name) || texts.has(one + name + ".coins"))) wrong.add(file.getFileName() + ": " + key);
                    }
                });
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        for (com.drehverschluss.tradescope.trade.TradeReason reason : com.drehverschluss.tradescope.trade.TradeReason.values())
            if (reason != com.drehverschluss.tradescope.trade.TradeReason.OK && reason.message().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text && !texts.has(text.getKey())) wrong.add(text.getKey());
        check(seen[0] > 900, "only " + seen[0] + " keys, this proves nothing");
        same(wrong, List.of(), "keys without a text");
    }

    private static void files() {
        List<String> wrong = new ArrayList<>();
        int[] count = {0};
        for (String folder : new String[] {"assets", "data"}) {
            Path root = root(folder);
            try (Stream<Path> all = Files.walk(root)) {
                all.filter(Files::isRegularFile).forEach(file -> {
                    count[0]++;
                    String name = root.relativize(file).toString();
                    if (STALL.matcher(name).find()) wrong.add(name);
                    else if ((name.endsWith(".json") || name.endsWith(".mcmeta")) && read(file).lines().anyMatch(line -> STALL.matcher(line).find() && !line.contains("kristall"))) wrong.add("in " + name);
                });
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        check(count[0] > 500, "only " + count[0] + " files, this proves nothing");
        same(wrong, List.of(), "still a stall");
    }

    private static void settings(Scene scene) {
        Set<String> wrong = new TreeSet<>();
        int seen = settings(ServerConfig.SPEC.getSpec(), wrong);
        check(seen > 50, "only " + seen + " settings, this proves nothing");
        CommandNode<?> commands = scene.level.getServer().getCommands().getDispatcher().getRoot().getChild("tradescope");
        for (String name : new String[] {"shop", "shops"}) check(commands.getChild(name) != null, "there is no /tradescope " + name);
        commands(commands, wrong);
        same(wrong, Set.of(), "settings and commands");
    }

    private static int settings(UnmodifiableConfig section, Set<String> wrong) {
        int seen = 0;
        for (UnmodifiableConfig.Entry entry : section.entrySet()) {
            seen++;
            for (String language : new String[] {"en_us", "de_de"}) for (String end : new String[] {"", ".tooltip"})
                if (!read(root("assets/tradescope/lang/" + language + ".json")).contains("\"tradescope.configuration." + entry.getKey() + end + "\":")) wrong.add(language + ": no text for " + entry.getKey() + end);
            String comment = "";
            if (entry.getRawValue() instanceof UnmodifiableConfig inside) seen += settings(inside, wrong);
            else if (entry.getRawValue() instanceof ModConfigSpec.ValueSpec value && value.getComment() != null) comment = value.getComment();
            if (STALL.matcher(entry.getKey() + " " + comment).find()) wrong.add(entry.getKey() + ": " + comment);
        }
        return seen;
    }

    private static void commands(CommandNode<?> node, Set<String> wrong) {
        if (STALL.matcher(node.getName()).find()) wrong.add("/" + node.getName());
        for (CommandNode<?> child : node.getChildren()) commands(child, wrong);
    }

    /** Block, item, data and statistics as a world from before the renaming has them. Saved again they have the new names. */
    private static void oldWorld(Scene scene) {
        HolderLookup.Provider registries = scene.level.registryAccess();
        try {
            BlockState state = NbtUtils.readBlockState(registries.lookupOrThrow(net.minecraft.core.registries.Registries.BLOCK), TagParser.parseTag("{Name:'tradescope:market_stall',Properties:{facing:'east',part:'1',light:'0'}}"));
            check(state.is(Stalls.block) && state.getValue(com.drehverschluss.tradescope.stall.StallBlock.FACING) == net.minecraft.core.Direction.EAST, "the block is " + state);
            same(NbtUtils.writeBlockState(state).getString("Name"), "tradescope:shop", "saved again");
            BlockEntity entity = BlockEntity.loadStatic(scene.origin, state, TagParser.parseTag("{id:'tradescope:market_stall',stall:{form:'tradescope:fisher',tier:4},progress:{tier:4,experience:155}}"), registries);
            check(entity instanceof StallEntity stall && stall.look().data().form().getPath().equals("fisher") && stall.look().data().tier() == 4 && stall.progress().experience() == 155, "the shop is " + entity);
            CompoundTag old = TagParser.parseTag("{id:'tradescope:market_stall',count:1,components:{'tradescope:stall':{tier:3,look:'tradescope:nether'},'tradescope:stall_progress':{tier:3,experience:77}}}");
            ItemStack item = ItemStack.parse(registries, old).orElse(ItemStack.EMPTY);
            check(item.is(Stalls.item) && item.get(StallData.COMPONENT) != null && item.get(StallData.COMPONENT).tier() == 3 && item.get(StallData.COMPONENT).skin().isPresent()
                && item.get(StallProgress.COMPONENT) != null && item.get(StallProgress.COMPONENT).experience() == 77, "the item is " + item + " " + item.getComponentsPatch());
            String again = item.save(registries).toString();
            check(again.contains("tradescope:shop") && !again.contains("stall"), "saved again " + again);
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            throw new IllegalStateException(e);
        }
        Bot bot = scene.bot();
        bot.player().getStats().parseLocal(scene.level.getServer().getFixerUpper(), "{\"stats\": {\"minecraft:custom\": {\"tradescope:stall_sales\": 12, \"tradescope:stall_emeralds\": 34, \"tradescope:stall_purchases\": 56}}, \"DataVersion\": 3955}");
        same(bot.player().getStats().getValue(Stats.CUSTOM.get(StallStatistics.SALES)), 12, "sales");
        same(bot.player().getStats().getValue(Stats.CUSTOM.get(StallStatistics.EMERALDS)), 34, "emeralds");
        same(bot.player().getStats().getValue(Stats.CUSTOM.get(StallStatistics.PURCHASES)), 56, "purchases");
        same(BuiltInRegistries.CUSTOM_STAT.getKey(StallStatistics.SALES).toString(), "tradescope:shop_sales", "the new name");
        ((java.util.Map<?, ?>) Mods.get(bot.player().getStats(), "stats")).clear(); // players of all tests have the same names
    }
}
