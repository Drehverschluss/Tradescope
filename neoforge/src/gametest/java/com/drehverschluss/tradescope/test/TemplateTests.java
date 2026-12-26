package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.client.editor.LanguageNames;
import com.drehverschluss.tradescope.client.editor.MatchDraft;
import com.drehverschluss.tradescope.network.TemplateRequest.Action;
import com.drehverschluss.tradescope.platform.SafeFiles;
import com.drehverschluss.tradescope.wanted.PropertyFiles;
import com.drehverschluss.tradescope.wanted.Template;
import com.drehverschluss.tradescope.wanted.TemplateFiles;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

/** Templates for conditions, own names for values of other mods, and names out of the language file. */
final class TemplateTests {
    private TemplateTests() {}

    static void register() {
        add("keep1_save_overwrite_delete", TemplateTests::files);
        add("keep2_names", TemplateTests::names);
        add("keep3_who_may", TemplateTests::who);
        add("keep3_two_players", TemplateTests::two);
        add("keep4_mistakes_in_files", TemplateTests::mistakes);
        add("keep5_use", TemplateTests::use);
        add("own1_name_for_a_value", TemplateTests::property);
        TestList.add("own2_names_of_the_language", TemplateTests::language);
    }

    private static void add(String name, Consumer<Scene> test) {
        TestList.add(name, scene -> {
            clear();
            try {
                test.accept(scene);
            } finally {
                clear();
                PropertyFiles.apply(scene.level.getServer());
                TemplateFiles.apply();
            }
        });
    }

    private static void clear() {
        for (String name : List.of("templates", "properties", "backup")) {
            Path folder = Files.folder().resolve(name);
            if (!java.nio.file.Files.isDirectory(folder)) continue;
            try (Stream<Path> files = java.nio.file.Files.walk(folder)) {
                for (Path file : files.sorted(Comparator.reverseOrder()).toList()) java.nio.file.Files.delete(file);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        TemplateFiles.apply();
    }

    private static Bot editor(Scene scene) {
        Bot bot = scene.bot();
        bot.player().setGameMode(GameType.CREATIVE);
        scene.villager("minecraft:farmer", 1, null);
        scene.open(bot);
        return bot;
    }

    private static List<String> names(Bot bot) {
        return bot.client.templates.stream().map(Template::name).toList();
    }

    private static Map<String, String> there(String folder) {
        Map<String, String> there = new TreeMap<>();
        Files.all().forEach((name, text) -> { if (name.startsWith(folder)) there.put(name.substring(folder.length() + 1), text); });
        return there;
    }

    private static JsonObject json(String text) {
        return JsonParser.parseString(text.replace('\'', '"')).getAsJsonObject();
    }

    private static void files(Scene scene) {
        Bot bot = editor(scene);
        String with = "{'durability':'50+','enchantments':{'any':['mending','flame']}}";
        same(bot.template(Action.SAVE, "Gute Beute", with), "", "saved");
        same(there("templates").keySet().toString(), "[gute_beute.json]", "file");
        same(json(there("templates").get("gute_beute.json")), json("{'name':'Gute Beute','with':" + with + "}"), "content");
        same(bot.template(Action.SAVE, "Wie neu", "{'durability':100}"), "", "another one");
        same(names(bot), List.of("Gute Beute", "Wie neu"), "by name");
        same(bot.client.templates.getFirst().with(), json(with), "what the client gets");
        same(bot.template(Action.SAVE, "gute beute", "{'durability':'1+'}"), "name_taken", "the same name");
        same(there("backup").size(), 0, "nothing was replaced");
        same(bot.template(Action.OVERWRITE, "gute beute", "{'durability':'1+'}"), "", "overwritten");
        same(names(bot) + " " + there("templates").size(), "[gute beute, Wie neu] 2", "in the same file");
        same(json(there("backup").values().iterator().next()), json("{'name':'Gute Beute','with':" + with + "}"), "the old one is kept");
        same(bot.template(Action.DELETE, "gute_beute", ""), "", "deleted");
        same(names(bot) + " " + there("templates").keySet() + " " + there("backup").size(), "[Wie neu] [wie_neu.json] 2", "and kept as well");
        same(bot.template(Action.DELETE, "gute_beute", ""), "", "gone already");
        // Another server or somebody with a text editor.
        write("templates", "zum_zerlegen", "{'name':'Zum Zerlegen','with':{'enchantments':'none'}}");
        TemplateFiles.apply();
        same(TemplateFiles.all().stream().map(Template::name).toList(), List.of("Wie neu", "Zum Zerlegen"), "after /reload");
    }

    private static void write(String folder, String name, String text) {
        try {
            java.nio.file.Files.createDirectories(Files.folder().resolve(folder));
            java.nio.file.Files.writeString(Files.folder().resolve(folder).resolve(name + ".json"), text.replace('\'', '"'));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A name never leads out of the folder. */
    private static void names(Scene scene) {
        same(Stream.of("../x", "..", "C:\\Windows", "Größe & Maß", "Café", "con", "漢字", "a/b/c", "  viel   Platz ", "Çedille").map(name -> SafeFiles.fileName(name, "template")).toList(),
            List.of("x", "template", "c_windows", "groesse_mass", "cafe", "con_", "template", "a_b_c", "viel_platz", "cedille"), "file names");
        same(java.util.Arrays.asList(SafeFiles.shownName(" \u00a7cRot\n "), SafeFiles.shownName(" "), SafeFiles.shownName("x".repeat(33)), SafeFiles.shownName("x".repeat(32)).length() + ""), java.util.Arrays.asList("Rot", null, null, "32"), "shown names");
        Bot bot = editor(scene);
        Map<String, String> before = Files.all();
        for (String bad : List.of("", "   ", "\u00a7a", "x".repeat(33), "\n\t")) same(bot.template(Action.SAVE, bad, "{'durability':'1+'}"), "name", "refused: " + bad);
        same(Files.all(), before, "nothing was written");
        for (String odd : List.of("../x", "漢字", "字", "a/b", "a b", "A_B")) same(bot.template(Action.SAVE, odd, "{'durability':'1+'}"), "", odd);
        same(there("templates").keySet().toString(), "[a_b.json, a_b_2.json, a_b_3.json, template.json, template_2.json, x.json]", "all in the folder");
        same(names(bot).size(), 6, "every name");
        for (String path : List.of("../traders/farmer", "..", "x.json", "/x")) same(bot.template(Action.DELETE, path, ""), "", "deleting " + path);
        same(names(bot).size() + " " + there("templates").size(), "6 6", "nothing but a known template can be deleted");
        for (String wrong : List.of("", "{}", "[]", "{'nothing_there':1}", "{'durability':", "'durability'")) same(bot.template(Action.SAVE, "wrong", wrong), "no_template", "conditions " + wrong);
    }

    private static void who(Scene scene) {
        Bot bot = editor(scene);
        same(bot.template(Action.SAVE, "Mine", "{'durability':'1+'}"), "", "in creative mode");
        bot.player().setGameMode(GameType.SURVIVAL);
        for (Action action : Action.values()) same(bot.template(action, "mine", "{'durability':'2+'}"), "not_creative", "" + action);
        same(bot.property("minecraft:repair_cost", List.of(), "Repairs", null, false), "not_creative", "a name");
        bot.player().setGameMode(GameType.CREATIVE);
        com.drehverschluss.tradescope.config.ServerConfig.EDITOR_OPERATORS_ONLY.set(true);
        try {
            same(bot.template(Action.DELETE, "mine", ""), "operators_only", "only operators");
            same(bot.property("minecraft:repair_cost", List.of(), "Repairs", null, false), "operators_only", "a name");
        } finally {
            com.drehverschluss.tradescope.config.ServerConfig.EDITOR_OPERATORS_ONLY.set(false);
        }
        scene.step("close", bot::close);
        same(bot.template(Action.DELETE, "mine", ""), "reason.menu_closed", "without a merchant");
        same(there("templates").size() + " " + there("properties").size(), "1 0", "nothing has changed");
    }

    /** Two at once: whoever comes second hears about it, and both see the same. */
    private static void two(Scene scene) {
        Bot one = editor(scene), two = editor(scene);
        same(one.template(Action.SAVE, "Beute", "{'durability':'1+'}"), "", "first");
        two.read();
        same(names(two), List.of("Beute"), "the other one sees it at once");
        same(two.template(Action.SAVE, "Beute", "{'durability':'2+'}"), "name_taken", "second");
        same(two.template(Action.DELETE, "beute", ""), "", "deleted by the other one");
        one.read();
        same(names(one), List.of(), "gone for both");
        same(one.template(Action.OVERWRITE, "Beute", "{'durability':'3+'}"), "", "it is simply there again");
        Bot player = scene.bot();
        scene.villager("minecraft:farmer", 1, null);
        scene.open(player);
        same(two.template(Action.SAVE, "Neu", "{'durability':'3+'}"), "", "one more");
        player.read();
        same(names(player), List.of(), "nobody else gets the list");
    }

    private static void mistakes(Scene scene) {
        write("templates", "no_json", "{'name':");
        write("templates", "no_with", "{'name':'Leer'}");
        write("templates", "wrong", "{'name':'Falsch','with':{'durability':'viel'}}");
        write("templates", "missing_mod", "{'name':'Fremd','with':{'durability':'50+','not_there_mod:value':3}}");
        write("templates", "without_name", "\uFEFF{'with':{'durability':'50+'}}");
        TemplateFiles.apply();
        same(TemplateFiles.all().stream().map(Template::name).toList(), List.of("Fremd", "without_name"), "what can be read");
        Bot bot = editor(scene);
        Map<String, String> before = there("templates");
        same(bot.template(Action.SAVE, "wrong", "{'durability':'1+'}"), "", "the same file name");
        Map<String, String> after = there("templates");
        check(after.containsKey("wrong_2.json") && after.get("wrong.json").equals(before.get("wrong.json")), "a broken file is never overwritten: " + after.keySet());
    }

    // ---------------------------------------------------------------- on the page

    private static MatchDraft page(Scene scene, String entry, ItemStack sample) {
        return new MatchDraft(scene.level.registryAccess(), json(entry), sample, ItemStack.EMPTY, null);
    }

    private static String ticked(MatchDraft page) {
        return page.with().toString().replace('"', '\'');
    }

    private static void use(Scene scene) {
        MatchDraft page = page(scene, "{'match':'#minecraft:swords','with':{'enchantments':'mending'}}", new ItemStack(Items.DIAMOND_SWORD));
        check(page.canKeep(), "something is ticked");
        MatchDraft.Taken taken = page.use(json("{'durability':'50+','minecraft:custom_data':{'some.mod':{'level':'4-7','kind':'x'}}}"));
        same(taken.taken() + " of " + taken.all(), "3 of 3", "all of it");
        same(page.with(), json("{'durability':'50+','minecraft:custom_data':{'some.mod':{'level':'4-7','kind':'x'}}}"), "in the place of what was ticked");
        same(page.wanted().isEverything(), false, "still the swords");
        // What these items can never have, and mods that are not there.
        page = page(scene, "{'match':'minecraft:bread','with':{'enchantments':'none'}}", new ItemStack(Items.BREAD));
        taken = page.use(json("{'durability':'50+','not_there_mod:value':3,'minecraft:rarity':'common'}"));
        same(taken.taken() + " of " + taken.all() + " " + ticked(page), "1 of 3 {'minecraft:rarity':'common'}", "bread");
        same(taken.left().size(), 2, "the rest is named: " + taken.left());
        taken = page.use(json("{'durability':'50+'}"));
        same(taken.taken() + " " + ticked(page) + " " + page.canKeep(), "0 {} false", "nothing is left over");
        page = page(scene, "{'match':'*','with':{'enchantments':'none'}}", ItemStack.EMPTY);
        same(page.use(json("{'durability':'50+','enchantments':'mending'}")).taken(), 2, "all items");
        // Saved out of the page and used again it says the same.
        String first = ticked(page);
        MatchDraft other = page(scene, "{'match':'#minecraft:axes'}", ItemStack.EMPTY);
        other.use(page.with());
        same(ticked(other), first, "copied");
        other.toggle(other.rows().stream().filter(MatchDraft.Row::isOn).findFirst().orElseThrow());
        same(ticked(page), first, "a copy and no link");
    }

    // ---------------------------------------------------------------- own names

    private static void property(Scene scene) {
        Bot bot = editor(scene);
        ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
        sword.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(data("{some:{level:4,kind:'fire'}}")));
        MatchDraft page = page(scene, "{'match':'#minecraft:swords','with':{'minecraft:custom_data':{'some':{'level':'3+'}}}}", sword);
        same(page.rows().stream().filter(MatchDraft.Row::isRaw).map(MatchDraft.Row::where).toList(), List.of("minecraft:custom_data > some > kind", "minecraft:custom_data > some > level"), "without names");
        same(bot.property("minecraft:custom_data", List.of("some", "level"), "  Stärke der Waffe ", null, false), "", "named");
        same(json(there("properties").get("staerke_der_waffe.json")), json("{'component':'minecraft:custom_data','path':['some','level'],'name':'Stärke der Waffe'}"), "the file");
        check(bot.client.properties.properties().stream().anyMatch(one -> one.key().equals("staerke_der_waffe")), "the client knows it at once");
        page.propertiesChanged();
        MatchDraft.Row row = page.rows().stream().filter(one -> one.where().equals("staerke_der_waffe")).findFirst().orElseThrow();
        same(row.title().getString() + " " + row.isOn() + " " + ticked(page), "Stärke der Waffe true {'staerke_der_waffe':'3+'}", "what was ticked goes on under the new name");
        same(page.fits(sword), true, "and still means the same");
        same(bot.property("minecraft:custom_data", List.of("some", "kind"), "Stärke der Waffe", "kind.%s", true), "", "the same name again");
        same(json(there("properties").get("staerke_der_waffe_2.json")).get("text").getAsString() + there("properties").size(), "kind.%s2", "another file");
        same(bot.property("nothing:there", List.of(), "X", null, false), "no_component", "no such component");
        same(bot.property("minecraft:repair_cost", List.of(), "", null, false), "name", "no name");
        same(bot.property("minecraft:repair_cost", List.of(), "durability", null, false), "", "a name that comes with the mod");
        check(there("properties").containsKey("durability_2.json"), "it does not take the place of that one: " + there("properties").keySet());
        // Whoever runs the server has the last word.
        write("properties", "test_level", "{'component':'minecraft:custom_data','path':'other','name':'Mine'}");
        write("properties", "broken", "{'component':");
        same(PropertyFiles.apply(scene.level.getServer()).stream().filter(problem -> problem.startsWith("config/")).count(), 1L, "one mistake");
        same(PropertyFiles.current().find("test_level").title().getString(), "Mine", "config before data packs");
    }

    private static net.minecraft.nbt.CompoundTag data(String text) {
        try {
            return net.minecraft.nbt.TagParser.parseTag(text);
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String found(Map<String, String> texts, String component, List<String> path, String value) {
        LanguageNames.Found found = new LanguageNames(texts, null).find(ResourceLocation.parse(component), path, value);
        return found == null ? "nothing" : found.text() + " " + found.entries();
    }

    private static void language(Scene scene) {
        Map<String, String> texts = new TreeMap<>();
        for (String key : List.of("affix.some:armor/iron", "affix.some:armor/iron.desc", "affix.some:melee/fire", "affix.some:melee/fire.suffix", "spell.other.big.fire.name", "spell.other.ice.name", "spell.other.ice.description", "rarity.rare", "rarity.common", "color.rare", "other.rarity_color.rare",
            "item.some.purity.normal", "trim_material.some.gold", "options.chunk_time.value", "options.chunk_time.other", "gem.x.a", "gem.x.b", "a.gem.x.a")) texts.put(key, "Name");
        same(found(texts, "some:affixes", List.of(), "some:armor/iron"), "affix.%s [some:armor/iron, some:melee/fire]", "whole ids without descriptions");
        same(found(texts, "engine:container", List.of("spell_ids"), "other:big/fire"), "spell.%n.%p.name [other:big/fire, other:ice]", "with dots and an end");
        same(found(texts, "some:rarity", List.of(), "rare"), "rarity.%s [common, rare]", "a short name needs the name of the component");
        same(found(texts, "some:kind", List.of(), "rare"), "nothing", "or there is no name");
        same(found(texts, "minecraft:rarity", List.of(), "some:gold"), "nothing", "a rarity is no armor trim");
        same(found(texts, "relics:data", List.of("retention_time"), "value"), "nothing", "words that say nothing");
        same(found(texts, "some:gem", List.of(), "x:a"), "nothing", "two places");
        same(found(texts, "some:affixes", List.of(), "some:unknown"), "nothing", "no text at all");
    }
}
