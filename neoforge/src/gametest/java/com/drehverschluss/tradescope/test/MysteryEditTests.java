package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.client.editor.MysteryDraft;
import com.drehverschluss.tradescope.client.editor.MysteryDraft.Item;
import com.drehverschluss.tradescope.client.editor.MysteryDraft.Kind;
import com.drehverschluss.tradescope.client.editor.MysteryDraft.Way;
import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.mystery.MysteryEditing;
import com.drehverschluss.tradescope.mystery.MysteryFiles;
import com.drehverschluss.tradescope.mystery.MysteryGoods;
import com.drehverschluss.tradescope.mystery.MysteryTrial;
import com.drehverschluss.tradescope.mystery.MysteryView;
import com.drehverschluss.tradescope.mystery.MysteryView.Origin;
import com.drehverschluss.tradescope.mystery.Odds;
import com.drehverschluss.tradescope.mystery.Reveals;
import com.drehverschluss.tradescope.network.MysteryAnswer;
import com.drehverschluss.tradescope.network.MysteryRequest;
import com.drehverschluss.tradescope.network.MysteryRequest.Action;
import com.drehverschluss.tradescope.network.MysteryShelf;
import com.drehverschluss.tradescope.server.Brake;
import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trade.TradeReason;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Consumer;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

/** Changing mystery goods at the item: who may, that everything arrives in the files and nowhere else, and that nobody loses anything while somebody changes them. */
final class MysteryEditTests {
    private MysteryEditTests() {}

    static void register() {
        add("mystery20_who_may", MysteryEditTests::whoMay);
        add("mystery20_operators_only", MysteryEditTests::operatorsOnly);
        add("mystery21_right_click", MysteryEditTests::rightClick);
        add("mystery22_like_a_pack_developer", MysteryEditTests::wholeWay);
        add("mystery23_two_at_once", MysteryEditTests::twoAtOnce);
        add("mystery24_changed_while_buying", MysteryEditTests::whileBuying);
        add("mystery25_forged_content", MysteryEditTests::forged);
        add("mystery26_window_and_server_agree", MysteryEditTests::sameAnswers);
        add("mystery26_every_change", MysteryEditTests::changes);
        add("mystery26_odds", MysteryEditTests::odds);
        add("mystery27_trying_changes_nothing", MysteryEditTests::trying);
        add("mystery28_creative_inventory", MysteryEditTests::shelf);
        add("mystery28_examples_and_sellers", MysteryEditTests::examples);
        add("mystery29_files_of_others", MysteryEditTests::textEditor);
        add("mystery30_random_changes", MysteryEditTests::random);
        add("mystery31_never_stack", MysteryEditTests::neverStack);
    }

    private static void add(String name, Consumer<Scene> test) {
        TestList.add(name, scene -> {
            try {
                Reveals.clear();
                Brake.clear();
                test.accept(scene);
            } finally {
                ServerConfig.EDITOR_OPERATORS_ONLY.set(false);
                Files.clear(scene);
                MysteryTests.own(scene, Map.of());
            }
        });
    }

    // ---------------------------------------------------------------- helpers

    private static Bot creative(Scene scene) {
        Bot bot = scene.bot();
        bot.player().getInventory().clearContent();
        bot.player().setGameMode(GameType.CREATIVE);
        bot.read();
        return bot;
    }

    private static MysteryAnswer ask(Bot bot, MysteryRequest request) {
        return bot.mystery(request);
    }

    private static MysteryAnswer ask(Bot bot, Action action, MysteryDraft draft, boolean hand, String name) {
        return ask(bot, new MysteryRequest(action, draft.view.id(), hand, name, draft.json().toString(), draft.oddsText(), draft.base()));
    }

    private static MysteryDraft open(Scene scene, Bot bot, String id) {
        MysteryAnswer answer = ask(bot, MysteryRequest.open(id));
        same(answer.kind(), MysteryAnswer.Kind.OPENED, "opened " + id);
        return new MysteryDraft(answer.view().orElseThrow(), scene.level.registryAccess());
    }

    private static String why(MysteryAnswer answer) {
        same(answer.kind(), MysteryAnswer.Kind.REFUSED, "refused");
        check(answer.view().isEmpty() && answer.trial().isEmpty(), "a refusal says more than why");
        return ((TranslatableContents) answer.message().orElseThrow().getContents()).getKey().replace("tradescope.", "");
    }

    private static Kind kind(MysteryDraft draft, String name) {
        return draft.kinds().stream().filter(kind -> kind.id() == null ? name.equals(kind.filter() ? "filter" : "") : kind.id().toString().equals("tradescope:random/" + name)).findFirst().orElseThrow();
    }

    private static Item item(MysteryDraft draft, net.minecraft.world.level.ItemLike item) {
        return draft.items().stream().filter(one -> one.choice().thing().item().value() == item.asItem()).findFirst().orElseThrow();
    }

    /** What really comes out, by the names of the items. */
    private static java.util.Set<String> content(MysteryGoods goods) {
        java.util.Set<String> names = new java.util.TreeSet<>();
        if (goods.content() instanceof MysteryGoods.Content.Items items) items.pot().tiers().forEach((tier, all) -> all.forEach(choice -> names.add(choice.thing().item().getRegisteredName() + " " + tier)));
        else if (goods.content() instanceof MysteryGoods.Content.Book book) book.enchantments().forEach(one -> names.add(one.getRegisteredName()));
        return names;
    }

    private static Map<String, String> files() {
        Map<String, String> all = new java.util.TreeMap<>(Files.all());
        all.keySet().removeIf(name -> !name.startsWith("mystery"));
        return all;
    }

    // ---------------------------------------------------------------- who may

    private static void whoMay(Scene scene) {
        MysteryTests.own(scene, Map.of("mystery/secret_sword.json", "{'template':'tradescope:weapon','name':'Hidden name','chances':{'2':'rest','5':'1:7654'}}"));
        Map<String, String> before = files();
        Bot bot = scene.bot();
        List<String> heard = new ArrayList<>();
        MysteryTests.listen(scene, bot, heard);
        JsonObject json = MysteryFiles.written(ResourceLocation.parse("config:secret_sword"));
        for (GameType mode : new GameType[] {GameType.SURVIVAL, GameType.ADVENTURE, GameType.SPECTATOR}) {
            bot.player().setGameMode(mode);
            bot.read();
            for (Action action : Action.values()) for (String id : List.of("config:secret_sword", "tradescope:weapon", "config:nothing_like_that", "", "no name at all")) {
                same(why(ask(bot, new MysteryRequest(action, id, true, "Mine", json.toString(), "{}", ""))), "editor.answer.not_creative", mode + " " + action + " " + id);
            }
            bot.player().setItemInHand(InteractionHand.MAIN_HAND, MysteryFiles.find("config:secret_sword").closed("config:secret_sword", List.of()));
            int answers = bot.client.mysteries.size();
            bot.player().getMainHandItem().use(scene.level, bot.player(), InteractionHand.MAIN_HAND);
            MysteryEditing.tell(bot.player());
            bot.read();
            same(bot.client.mysteries.size(), answers, "a right click in " + mode);
            bot.player().getInventory().clearContent();
            bot.tick();
        }
        same(files(), before, "files");
        for (String needle : List.of("7654", "chances", "random/", "minecraft:swords")) for (String one : heard) check(!one.contains(needle), "somebody who may not hears \"" + needle + "\" in " + one);
        check(bot.client.shelf == null || bot.client.shelf.entries().isEmpty(), "the list of all goods: " + bot.client.shelf);
    }

    private static void operatorsOnly(Scene scene) {
        ServerConfig.EDITOR_OPERATORS_ONLY.set(true);
        Bot bot = creative(scene);
        for (Action action : Action.values()) for (String id : List.of("tradescope:weapon", "config:nothing_like_that")) same(why(ask(bot, new MysteryRequest(action, id, true, "Mine", "{'template':'tradescope:weapon'}".replace('\'', '"'), "", ""))), "editor.answer.operators_only", action + " " + id);
        MysteryEditing.tell(bot.player());
        bot.read();
        check(bot.client.shelf == null || !bot.client.shelf.open(), "the list of all goods");
        bot.player().setItemInHand(InteractionHand.MAIN_HAND, MysteryTests.closed("weapon"));
        int answers = bot.client.mysteries.size(), lines = bot.client.chat.size();
        bot.player().getMainHandItem().use(scene.level, bot.player(), InteractionHand.MAIN_HAND);
        bot.read();
        same(bot.client.mysteries.size(), answers, "a window opens");
        same(bot.client.chat.size() - lines, 1, "the reason in the chat");
        same(files(), Map.of(), "files");
        var operators = scene.level.getServer().getPlayerList().getOps();
        operators.add(new net.minecraft.server.players.ServerOpListEntry(bot.player().getGameProfile(), 2, false));
        try {
            open(scene, bot, "tradescope:weapon");
            MysteryEditing.tell(bot.player());
            bot.read();
            check(bot.client.shelf != null && bot.client.shelf.entries().size() == MysteryFiles.templates().size(), "an operator gets the list");
        } finally {
            operators.remove(bot.player().getGameProfile());
        }
        // No rights any more: the list goes away again.
        MysteryEditing.tell(bot.player());
        bot.read();
        check(!bot.client.shelf.open() && bot.client.shelf.entries().isEmpty(), "the list stays");
    }

    // ---------------------------------------------------------------- the usual way

    private static void rightClick(Scene scene) {
        Bot bot = creative(scene);
        bot.player().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Mystery.item));
        bot.client.mysteries.clear();
        bot.player().getMainHandItem().use(scene.level, bot.player(), InteractionHand.MAIN_HAND);
        bot.read();
        same(bot.client.mysteries.size(), 1, "one window");
        MysteryAnswer empty = bot.client.mysteries.getFirst();
        check(empty.hand() && empty.kind() == MysteryAnswer.Kind.OPENED && empty.view().orElseThrow().origin() == Origin.NEW, "a new one: " + empty.kind());
        for (int i = 0; i < 100; i++) bot.tick();
        check(Mystery.isMystery(bot.player().getMainHandItem()), "it opens itself in creative mode");
        bot.player().setItemInHand(InteractionHand.MAIN_HAND, MysteryTests.closed("armor"));
        bot.client.mysteries.clear();
        bot.player().getMainHandItem().use(scene.level, bot.player(), InteractionHand.MAIN_HAND);
        bot.read();
        MysteryView view = bot.client.mysteries.getFirst().view().orElseThrow();
        same(view.id() + " " + view.origin(), "tradescope:armor SHIPPED", "armor");
        // From an entry of a trader file: that one stands only there.
        same(why(ask(bot, MysteryRequest.open("minecraft:cleric something"))), "mystery.window.in_trader_file", "in a trader file");
    }

    /** Item out of the creative inventory, right click, a sword as the picture, a name, save, give it to a trader, and buy it in survival mode. */
    private static void wholeWay(Scene scene) {
        Bot bot = creative(scene);
        bot.player().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Mystery.item));
        MysteryDraft draft = open(scene, bot, "");
        same(draft.way(), Way.NOTHING, "nothing in it");
        check(draft.problem() != null && !draft.isChanged(), "nothing to save");
        same(why(ask(bot, Action.SAVE_NEW, draft, true, "Mine")), "mystery.window.nothing", "nothing in it");
        draft.setPicture(new ItemStack(Items.DIAMOND_SWORD));
        check(draft.isChosen(kind(draft, MysteryTests.isRpg() ? "one_handed" : "weapon")), "a sword means weapons: " + draft.kindName().getString());
        check(!item(draft, Items.WOODEN_SWORD).on() && item(draft, Items.NETHERITE_SWORD).on(), "without wooden swords");
        same(why(ask(bot, Action.SAVE_NEW, draft, true, "  ")), "mystery.window.name", "without a name");
        MysteryAnswer saved = ask(bot, Action.SAVE_NEW, draft, true, "Größe: Klinge!");
        same(saved.kind(), MysteryAnswer.Kind.SAVED, "saved");
        same(saved.view().orElseThrow().id() + " " + saved.view().orElseThrow().origin(), "config:groesse_klinge OWN", "id");
        same(files().keySet().toString(), "[mystery/groesse_klinge.json]", "one file");
        ItemStack held = bot.player().getMainHandItem();
        same(held.get(Mystery.DATA).goods() + " " + held.getHoverName().getString(), "config:groesse_klinge Größe: Klinge!", "the item in the hand");
        same(content(MysteryFiles.find("config:groesse_klinge")), content(MysteryFiles.find(MysteryTests.isRpg() ? "tradescope:one_handed" : "tradescope:weapon")), "content");
        // Into the editor of a trader, like any other goods
        Villager villager = scene.villager("minecraft:cleric", 1, null);
        villager.getOffers();
        Files.use(scene, "cleric", "{'trader':'minecraft:cleric','levels':{'1':{'pick_sells':1,'sells':[{'mystery':'config:groesse_klinge','price':9,'limit':2}],'buys':[]}}}");
        Villager trader = scene.villager("minecraft:cleric", 1, null);
        same(trader.getOffers().size(), 1, "offers");
        check(MysteryFiles.shipped(ResourceLocation.parse("config:groesse_klinge")) == null, "own");
        same(open(scene, bot, "config:groesse_klinge").view.sold(), List.of("minecraft:cleric"), "who sells it");
        bot.player().getInventory().clearContent();
        bot.player().setGameMode(GameType.SURVIVAL);
        bot.set(9, new ItemStack(Items.EMERALD, 20));
        scene.open(bot);
        scene.trade("buy it", bot, TradeReason.OK, Deals.line(bot, 0, 2));
        Reveals.tick(bot.player());
        same(bot.player().getInventory().items.stream().filter(stack -> stack.has(Mystery.LUCKY)).count(), 2L, "two finds");
        same(Ledger.of(bot.player()).money(), 2L, "paid 18");
        // Deleted: only own ones can be, and the trader has nothing any more.
        bot.close();
        bot.player().setGameMode(GameType.CREATIVE);
        same(why(ask(bot, new MysteryRequest(Action.DELETE, "tradescope:weapon", false, "", "", "", open(scene, bot, "tradescope:weapon").view.base()))), "mystery.window.not_own", "a ready-made one");
        MysteryDraft own = open(scene, bot, "config:groesse_klinge");
        same(ask(bot, Action.DELETE, own, false, "").kind(), MysteryAnswer.Kind.DELETED, "deleted");
        check(files().isEmpty() && MysteryFiles.find("config:groesse_klinge") == null, "gone");
        check(Files.all().keySet().stream().anyMatch(name -> name.startsWith("backup/mystery/config_groesse_klinge/")), "a copy stays: " + Files.all().keySet());
        // The same name again, and one more
        for (String id : List.of("config:groesse_klinge", "config:groesse_klinge_2")) {
            MysteryDraft again = open(scene, bot, "tradescope:weapon");
            same(ask(bot, Action.SAVE_NEW, again, false, "Größe: Klinge!").view().orElseThrow().id(), id, "a free name");
        }
        // Changed and back to what it was
        MysteryDraft weapon = open(scene, bot, "tradescope:weapon");
        weapon.toggle(item(weapon, Items.NETHERITE_SWORD));
        MysteryAnswer changed = ask(bot, Action.SAVE, weapon, false, "");
        same(changed.view().orElseThrow().origin(), Origin.CHANGED, "changed");
        check(files().containsKey("mystery/tradescope/weapon.json"), "its file: " + files().keySet());
        check(!content(MysteryFiles.find("tradescope:weapon")).contains("minecraft:netherite_sword 5"), "still in it");
        same(ask(bot, Action.DELETE, new MysteryDraft(changed.view().orElseThrow(), scene.level.registryAccess()), false, "").kind(), MysteryAnswer.Kind.RESTORED, "back to normal");
        check(content(MysteryFiles.find("tradescope:weapon")).contains("minecraft:netherite_sword 5") && !files().containsKey("mystery/tradescope/weapon.json"), "as it came");
        villager.discard();
    }

    private static void twoAtOnce(Scene scene) {
        MysteryTests.own(scene, Map.of("mystery/mine.json", "{'kind':'#tradescope:random/tool','name':'Mine'}"));
        Bot one = creative(scene), two = scene.bot();
        two.player().setGameMode(GameType.CREATIVE);
        two.read();
        MysteryDraft first = open(scene, one, "config:mine"), second = open(scene, two, "config:mine");
        first.setName("First");
        second.setName("Second");
        same(ask(one, Action.SAVE, first, false, "").kind(), MysteryAnswer.Kind.SAVED, "the first one");
        MysteryAnswer late = ask(two, Action.SAVE, second, false, "");
        same(late.kind(), MysteryAnswer.Kind.CHANGED, "the second one");
        same(new MysteryDraft(late.view().orElseThrow(), scene.level.registryAccess()).name().getString(), "First", "sees the new state");
        same(MysteryFiles.find("config:mine").shownName().getString(), "First", "nothing is lost");
        same(ask(two, Action.DELETE, second, false, "").kind(), MysteryAnswer.Kind.CHANGED, "nor deleted");
        second.replaces(late.view().orElseThrow().base()); // the player has seen it and wants to go on anyway
        same(ask(two, Action.SAVE, second, false, "").kind(), MysteryAnswer.Kind.SAVED, "over it on purpose");
        same(MysteryFiles.find("config:mine").shownName().getString(), "Second", "replaced");
        // The odds for all: only whoever changes them can be too late.
        MysteryDraft odds = open(scene, one, "config:mine"), others = open(scene, two, "config:mine"), name = open(scene, two, "config:mine");
        odds.change(all -> all.with(4, new Fraction(20, 100)));
        others.change(all -> all.with(4, new Fraction(30, 100)));
        same(ask(one, Action.SAVE, odds, false, "").kind(), MysteryAnswer.Kind.SAVED, "odds");
        same(files().keySet().toString(), "[mystery.json, mystery/mine.json]", "files");
        same(MysteryFiles.odds().share(4), new Fraction(1, 5), "odds for all");
        same(ask(two, Action.SAVE, others, false, "").kind(), MysteryAnswer.Kind.CHANGED, "somebody else has changed the odds");
        same(MysteryFiles.odds().share(4), new Fraction(1, 5), "still");
        name.setName("Third");
        same(ask(two, Action.SAVE, name, false, "").kind(), MysteryAnswer.Kind.SAVED, "only the name");
        // Deleted while somebody else works on it: it can still be saved as a new one.
        MysteryDraft gone = open(scene, two, "config:mine");
        ask(one, Action.DELETE, open(scene, one, "config:mine"), false, "");
        gone.setName("Fourth");
        same(why(ask(two, Action.SAVE, gone, false, "")), "mystery.window.gone", "gone");
        same(ask(two, Action.SAVE_NEW, gone, false, "Fourth").view().orElseThrow().id(), "config:fourth", "as a new one");
    }

    private static void whileBuying(Scene scene) {
        MysteryTests.own(scene, Map.of("mystery/mine.json", "{'kind':'#tradescope:random/tool','name':'Mine'}"));
        Bot editor = scene.bot(), bot = scene.bot();
        editor.player().setGameMode(GameType.CREATIVE);
        editor.read();
        bot.player().getInventory().clearContent();
        bot.set(9, new ItemStack(Items.EMERALD, 64));
        Files.use(scene, "cleric", "{'trader':'minecraft:cleric','levels':{'1':{'sells':[{'mystery':'config:mine','price':7,'limit':9}],'buys':[]}}}");
        Villager villager = scene.villager("minecraft:cleric", 1, null);
        villager.getOffers();
        scene.open(bot);
        var before = bot.request(List.of(Deals.line(bot, 0, 1)));
        MysteryDraft draft = open(scene, editor, "config:mine");
        draft.setName("Other name");
        draft.choose(kind(draft, "armor"));
        same(ask(editor, Action.SAVE, draft, false, "").kind(), MysteryAnswer.Kind.SAVED, "saved");
        // The window shows the new look at once. What was sent before is either traded for the same price or not at all.
        long money = Ledger.of(bot.player()).money();
        scene.step("sent before the change", () -> scene.send(bot, before));
        long closed = bot.player().getInventory().items.stream().filter(Mystery::isMystery).count();
        same(money - Ledger.of(bot.player()).money(), 7 * closed, "money for goods");
        bot.tick();
        bot.read();
        same(villager.getOffers().getFirst().getResult().getHoverName().getString(), "Other name", "the offer");
        scene.trade("with the new look", bot, TradeReason.OK, Deals.line(bot, 0, 1));
        // Bought and closed in a chest while everything about it changes: it opens as what it is now.
        ItemStack chest = bot.player().getInventory().items.stream().filter(Mystery::isMystery).findFirst().orElseThrow().copy();
        Reveals.tick(bot.player());
        check(bot.player().getInventory().items.stream().filter(stack -> stack.has(Mystery.LUCKY)).allMatch(stack -> stack.is(net.minecraft.tags.ItemTags.HEAD_ARMOR) || stack.is(net.minecraft.tags.ItemTags.CHEST_ARMOR) || stack.is(net.minecraft.tags.ItemTags.LEG_ARMOR) || stack.is(net.minecraft.tags.ItemTags.FOOT_ARMOR)), "armor");
        MysteryDraft again = open(scene, editor, "config:mine");
        again.choose(kind(again, "ranged"));
        for (Item one : again.items()) if (one.on() && one.choice().thing().item().value() != Items.BOW) again.toggle(one);
        ask(editor, Action.SAVE, again, false, "");
        bot.player().getInventory().clearContent();
        bot.set(12, chest.copy());
        Reveals.tick(bot.player());
        check(bot.item(12).is(Items.BOW), "out of the chest: " + bot.item(12));
        // Deleted: the price comes back.
        ask(editor, Action.DELETE, open(scene, editor, "config:mine"), false, "");
        bot.player().getInventory().clearContent();
        bot.set(12, chest.copy());
        Reveals.tick(bot.player());
        same(Ledger.of(bot.player()).money(), 7L, "money back");
        // In the hand of somebody in creative mode the look follows, the paid price stays.
        MysteryTests.own(scene, Map.of("mystery/mine.json", "{'kind':'#tradescope:random/tool','name':'Mine'}"));
        editor.player().setItemInHand(InteractionHand.MAIN_HAND, chest.copy());
        MysteryDraft look = open(scene, editor, "config:mine");
        look.setPicture(new ItemStack(Items.DIAMOND_HOE));
        ask(editor, Action.SAVE, look, true, "");
        var data = editor.player().getMainHandItem().get(Mystery.DATA);
        check(data.name().getString().equals("Mine") && data.pictures().size() == 1 && data.pictures().getFirst().item().value() == Items.DIAMOND_HOE && data.price().getFirst().count() == 7, "the item in the hand: " + data);
    }

    // ---------------------------------------------------------------- nonsense

    private static void forged(Scene scene) {
        Bot bot = creative(scene);
        MysteryView view = open(scene, bot, "tradescope:weapon").view;
        Map<String, String> before = files();
        String deep = "[".repeat(300) + "]".repeat(300);
        for (String json : List.of("", "[]", "null", "{", "7", "{'kind':" + deep + "}", "{}", "{'kind':'#tradescope:random/nothing'}", "{'kind':'#tradescope:random/tool','template':'tradescope:weapon'}", "{'template':'tradescope:nothing'}", "{'add':['minecraft:air']}", "{'add':['minecraft:mace']}",
            "{'add':['tradescope:mystery_item']}", "{'template':'tradescope:weapon'}", "{'kind':'#tradescope:random/tool','chances':{'2':'rest','3':200}}", "{'kind':'#tradescope:random/tool','chances':{'3':50}}", "{'kind':'#tradescope:random/tool','rubbish':1}",
            "{'loot_table':'minecraft:nothing/like/that'}", "{'loot_table':'minecraft:chests/simple_dungeon'}", "{'kind':'#tradescope:random/tool','enchanted':-4}", "{'kind':'#tradescope:random/tool','name':[1]}")) {
            boolean itself = json.equals("{'template':'tradescope:weapon'}"); // as a try that means something, but in its own file it would be made of itself
            for (Action action : itself ? new Action[] {Action.SAVE} : new Action[] {Action.TRY, Action.SAVE}) why(ask(bot, new MysteryRequest(action, view.id(), false, "Mine", json.replace('\'', '"'), "", view.base())));
            if (!itself) why(ask(bot, new MysteryRequest(Action.SAVE_NEW, view.id(), false, "Mine", json.replace('\'', '"'), "", view.base())));
            Brake.clear();
            same(files(), before, "written after " + json);
        }
        for (String odds : List.of("[]", "{'chances':7}", "{'chances':{'1':'rest','2':'rest'}}", "{'two_enchantments':90,'three_enchantments':90}")) why(ask(bot, new MysteryRequest(Action.SAVE, view.id(), false, "", view.json(), odds.replace('\'', '"'), view.base())));
        for (String id : List.of("../../evil", "config:../evil", "config:..", "tradescope:../../evil", "tradescope:a/../b", "C:/evil", "", "config:")) {
            Brake.clear();
            check(ask(bot, new MysteryRequest(Action.SAVE, id, false, "", view.json(), "", view.base())).kind() == MysteryAnswer.Kind.REFUSED, "saved " + id);
            check(ask(bot, new MysteryRequest(Action.DELETE, id, false, "", "", "", view.base())).kind() == MysteryAnswer.Kind.REFUSED, "deleted " + id);
        }
        same(files(), before, "files");
        // Names never leave the folder.
        for (String name : List.of("../../evil", "con", "C:\\Windows\\x", "/etc/x")) {
            String id = ask(bot, new MysteryRequest(Action.SAVE_NEW, "", false, name, view.json(), "", view.base())).view().orElseThrow().id();
            check(id.matches("config:[a-z0-9_]+"), name + " became " + id);
        }
        check(files().keySet().stream().allMatch(name -> name.matches("mystery/[a-z0-9_]+\\.json")), "files: " + files().keySet());
        // Whoever never stops has to wait.
        Brake.clear();
        int refused = 0;
        for (int i = 0; i < 100; i++) if (ask(bot, MysteryRequest.open("tradescope:weapon")).kind() == MysteryAnswer.Kind.REFUSED) refused++;
        check(refused > 40, "nobody stops somebody who never stops: " + refused);
    }

    // ---------------------------------------------------------------- the draft

    /** The window works everything out itself. What it shows has to be what the server makes of it. */
    private static void sameAnswers(Scene scene) {
        MysteryTests.own(scene, Map.of("mystery/child.json", "{'template':'tradescope:weapon','remove':['minecraft:iron_sword'],'add':[{'item':'minecraft:trident','tier':5},'#minecraft:hoes']}", "mystery/grandchild.json", "{'template':'config:child','add':'minecraft:iron_sword'}",
            "mystery/list.json", "{'add':['minecraft:bread',{'item':'minecraft:diamond_sword','components':{'minecraft:custom_name':'\\\"Named\\\"'},'tier':4}]}", "mystery/books.json", "{'template':'tradescope:book','remove':['minecraft:mending'],'add':['minecraft:swift_sneak']}", "mystery.json", "{'chances':{'2':'rest','4':3}}"));
        Bot bot = creative(scene);
        for (ResourceLocation id : MysteryFiles.templates().keySet()) {
            Brake.clear();
            MysteryDraft draft = open(scene, bot, id.toString());
            MysteryGoods goods = MysteryFiles.find(id.toString());
            check(!draft.isChanged() && draft.problem() == null, id + ": " + draft.problem());
            same(content(draft.goods()), content(goods), "content of " + id);
            same(draft.odds(), goods.odds(), "odds of " + id);
            same(draft.name().getString(), goods.shownName().getString(), "name of " + id);
            check(ItemStack.matches(draft.closed(), goods.closed(id.toString(), List.of())), "look of " + id);
            same(draft.hasOwnOdds(), id.getPath().equals("treasure"), "own odds of " + id);
        }
    }

    private static void changes(Scene scene) {
        MysteryTests.own(scene, Map.of("mystery/child.json", "{'template':'tradescope:weapon','remove':['minecraft:iron_sword'],'tooltip':['One','Two']}"));
        Bot bot = creative(scene);
        MysteryDraft draft = open(scene, bot, "tradescope:weapon");
        JsonObject before = draft.json().deepCopy();
        // Off and on again is as before, for what is there and for what was off.
        for (var item : List.of(Items.DIAMOND_SWORD, Items.WOODEN_SWORD)) {
            boolean on = item(draft, item).on();
            draft.toggle(item(draft, item));
            check(item(draft, item).on() != on && draft.isChanged(), "switched " + item);
            draft.toggle(item(draft, item));
            check(item(draft, item).on() == on && !draft.isChanged(), "and back " + item + ": " + draft.json());
        }
        // Another tier, only here, and back
        if (!MysteryTests.RARITY) draft.setTier(item(draft, Items.DIAMOND_SWORD), 5);
        if (!MysteryTests.RARITY) same(item(draft, Items.DIAMOND_SWORD).choice().tier(), 5, "tier");
        draft.setTier(item(draft, Items.DIAMOND_SWORD), 4);
        check(!draft.isChanged(), "tier back: " + draft.json());
        // Something else in it
        check(draft.add(new ItemStack(Items.IRON_CHESTPLATE)) != null, "armor is no weapon");
        check(draft.add(new ItemStack(Items.TRIDENT)) == null && item(draft, Items.TRIDENT).choice().tier() == 5, "a trident may be one");
        draft.toggle(item(draft, Items.TRIDENT));
        check(draft.add(new ItemStack(Items.BREAD)) != null && draft.add(new ItemStack(Items.MACE)) != null && draft.add(new ItemStack(Mystery.item)) != null && draft.add(new ItemStack(Items.IRON_SWORD)) != null, "bread, a mace, mystery goods, twice");
        check(!draft.isChanged(), "refused: " + draft.json());
        check(draft.add(new ItemStack(Items.SHEARS)) == null && item(draft, Items.SHEARS).on(), "shears");
        draft.toggle(item(draft, Items.SHEARS));
        check(!draft.isChanged(), "shears out: " + draft.json());
        ItemStack named = InventoryTests.named("A");
        ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
        sword.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, named.getHoverName());
        check(draft.add(sword) == null, "with a name");
        same(draft.items().stream().filter(one -> one.choice().exact() && one.on()).count(), 1L, "exactly this one");
        draft.toggle(draft.items().stream().filter(one -> one.choice().exact()).findFirst().orElseThrow());
        check(!draft.isChanged(), "out again: " + draft.json());
        // Kinds
        draft.choose(kind(draft, "book"));
        check(draft.isBook() && !draft.hasPicture() && draft.items().isEmpty() && !draft.spells().isEmpty(), "books");
        var mending = draft.spells().stream().filter(one -> one.enchantment().getRegisteredName().equals("minecraft:mending")).findFirst().orElseThrow();
        draft.toggle(mending);
        check(draft.json().toString().contains("minecraft:mending"), "without mending");
        draft.toggle(draft.spells().stream().filter(one -> one.enchantment().getRegisteredName().equals("minecraft:mending")).findFirst().orElseThrow());
        check(!draft.json().has("remove") && !draft.json().has("add"), "with mending: " + draft.json());
        var other = draft.otherSpells().stream().filter(one -> one.getRegisteredName().equals("minecraft:soul_speed")).findFirst().orElseThrow();
        draft.add(other);
        check(draft.spells().stream().anyMatch(one -> one.on() && one.enchantment().equals(other)), "soul speed");
        draft.choose(kind(draft, "weapon"));
        same(content(draft.goods()), content(MysteryFiles.find("tradescope:weapon")), "back to weapons");
        draft.setPicture(new ItemStack(Items.IRON_SWORD));
        same(draft.json().toString().length() > 0 && !draft.isChanged(), true, "all of it back: " + draft.json() + " and before " + before);
        // An own list
        draft.choose(kind(draft, ""));
        check(draft.way() == Way.LIST && draft.problem() != null, "an empty list cannot be saved");
        check(draft.add(new ItemStack(Items.BREAD, 5)) == null && draft.add(new ItemStack(Items.TRIDENT)) == null && draft.problem() == null, "a mixture");
        if (!MysteryTests.RARITY) same(content(draft.goods()).toString(), "[minecraft:bread 1, minecraft:trident 5]", "tiers");
        // A loot table
        draft.setTable("minecraft:gameplay/fishing/treasure");
        check(draft.way() == Way.TABLE && draft.problem() == null, "a loot table");
        draft.setTable("");
        check(draft.way() == Way.NOTHING, "nothing");
        // Lines of the tooltip
        MysteryDraft child = open(scene, bot, "config:child");
        same(child.tooltip(), "One | Two", "two lines");
        child.setTooltip("One | Two");
        check(!child.isChanged(), "the same lines");
        child.setTooltip("Only one");
        same(child.json().get("tooltip").toString(), "\"Only one\"", "one line");
        child.setTooltip("");
        check(!child.json().has("tooltip"), "none");
        // Made of another one: its things can be switched too, and with another kind the name stays.
        child.toggle(item(child, Items.IRON_SWORD));
        check(item(child, Items.IRON_SWORD).on(), "iron sword");
        child.toggle(item(child, Items.WOODEN_SWORD));
        check(item(child, Items.WOODEN_SWORD).on(), "what the other one has left out");
        child.choose(kind(child, "tool"));
        same(child.name().getString(), MysteryFiles.find("tradescope:weapon").shownName().getString(), "name of the one it was made of");
        same(ask(bot, Action.SAVE, child, false, "").kind(), MysteryAnswer.Kind.SAVED, "saved");
        same(content(MysteryFiles.find("config:child")), content(child.goods()), "saved as shown");
    }

    private static void odds(Scene scene) {
        for (String[] typed : new String[][] {{"8", "2/25"}, {"0,05 %", "1/2000"}, {"0.05", "1/2000"}, {"1:2000", "1/2000"}, {" 1 : 1000 ", "1/1000"}, {"100%", "1"}, {"0", "0"}, {"", "null"}, {"abc", "null"}, {"-3", "null"}, {"101", "null"}, {"1:0", "null"}}) same("" + Odds.typed(typed[0]), typed[1], "typed " + typed[0]);
        for (String share : List.of("8", "0.5", "44.321", "1:1000", "1:4321", "0", "100", "33.3333333")) same(Odds.typed(share), Odds.share(Odds.json(Odds.typed(share))), "written and read " + share);
        // Steps go down to nothing and come back up again.
        Fraction now = new Fraction(3, 100);
        List<String> down = new ArrayList<>();
        for (int i = 0; i < 14; i++) down.add("" + (now = Odds.step(now, -1)));
        same(down.toString(), "[1/50, 1/100, 1/200, 1/500, 1/1000, 1/2000, 1/5000, 1/10000, 1/20000, 1/50000, 1/100000, 0, 0, 0]", "steps down");
        same(Odds.step(new Fraction(1, 1000), 1) + " " + Odds.step(new Fraction(1, 200), 1) + " " + Odds.step(new Fraction(99, 100), 10) + " " + Odds.step(Fraction.ZERO, 1), "1/500 1/100 1 1/100", "steps up");
        Bot bot = creative(scene);
        MysteryDraft draft = open(scene, bot, "tradescope:weapon");
        if (MysteryTests.RARITY) return; // mystery34_levels_in_the_window
        same(draft.tiers().toString(), "[5, 4, 3, 2]", "tiers with the rest at the end");
        draft.change(odds -> odds.with(4, new Fraction(99, 100)));
        check(draft.odds().share(4).equals(Fraction.of(1).minus(new Fraction(45, 100)).minus(new Fraction(1, 1000))) && draft.odds().share(2).signum() == 0, "never more than there is: " + draft.odds());
        draft.change(odds -> odds.with(4, new Fraction(8, 100)));
        check(!draft.isChanged(), "back: " + draft.oddsText());
        // Only for these, and back to those for all without losing them
        draft.setOwnOdds(true);
        check(draft.hasOwnOdds() && draft.isChanged(), "own odds");
        draft.change(odds -> odds.with(5, new Fraction(1, 50)));
        check(draft.oddsText().isEmpty() && draft.json().getAsJsonObject("chances").get("5").getAsDouble() == 2, "only here: " + draft.json());
        draft.setOwnOdds(false);
        check(!draft.isChanged(), "for all again: " + draft.json());
        draft.setOwnOdds(true);
        same(draft.odds().share(5), new Fraction(1, 50), "still known");
        same(ask(bot, Action.SAVE, draft, false, "").kind(), MysteryAnswer.Kind.SAVED, "saved");
        same(MysteryFiles.find("tradescope:weapon").odds().share(5), new Fraction(1, 50), "here");
        same(MysteryFiles.find("tradescope:tool").odds().share(5), new Fraction(1, 1000), "not there");
        // For all: every kind without its own has them, and they can go back.
        MysteryDraft book = open(scene, bot, "tradescope:book");
        book.change(odds -> odds.withBooks(new Fraction(20, 100), new Fraction(1, 100)));
        book.change(odds -> odds.withBooks(new Fraction(100, 100), new Fraction(1, 100)));
        same(ask(bot, Action.SAVE, book, false, "").kind(), MysteryAnswer.Kind.SAVED, "saved for all");
        check(!files().containsKey("mystery/tradescope/book.json"), "the goods themselves have not changed");
        same(MysteryFiles.odds().two() + " " + MysteryFiles.odds().three(), "1/5 1/100", "for all");
        same(JsonParser.parseString(files().get("mystery.json")).toString(), "{\"two_enchantments\":20,\"three_enchantments\":1}", "file");
        MysteryDraft again = open(scene, bot, "tradescope:book");
        check(!again.isUsualOdds(), "not usual");
        again.resetOdds();
        check(again.isUsualOdds() && again.isChanged(), "usual");
        same(ask(bot, Action.SAVE, again, false, "").kind(), MysteryAnswer.Kind.SAVED, "saved");
        same(MysteryFiles.odds(), Odds.USUAL, "as they came");
        check(Files.all().keySet().stream().anyMatch(name -> name.matches("backup/mystery/[^/]+\\.json")), "a copy of the file before: " + Files.all().keySet());
    }

    private static void trying(Scene scene) {
        Bot bot = creative(scene);
        MysteryTests.own(scene, Map.of("mystery/fish.json", "{'loot_table':'minecraft:gameplay/fishing/treasure'}"));
        Map<String, String> before = files();
        int finds = bot.client.chat.size();
        for (String id : List.of("tradescope:weapon", "tradescope:book", "config:fish")) {
            MysteryDraft draft = open(scene, bot, id);
            MysteryAnswer answer = ask(bot, Action.TRY, draft, false, "");
            MysteryTrial trial = answer.trial().orElseThrow();
            same(answer.kind() + " " + trial.tries() + " " + trial.nothing(), "TRIED 1000 0", id);
            if (id.endsWith("book")) same(trial.books().stream().mapToInt(Integer::intValue).sum(), 1000, "books");
            else {
                same(trial.tiers().values().stream().mapToInt(Integer::intValue).sum(), 1000, "tiers of " + id);
                same(trial.items().stream().mapToInt(MysteryTrial.Hit::times).sum(), 1000, "items of " + id);
            }
        }
        // What is not saved yet is tried as it is in the window.
        MysteryDraft draft = open(scene, bot, "tradescope:weapon");
        draft.change(odds -> odds.with(4, Fraction.of(1)));
        MysteryTrial trial = ask(bot, Action.TRY, draft, false, "").trial().orElseThrow();
        check(trial.tiers().getOrDefault(4, 0) > 500, "with other odds: " + trial.tiers());
        same(files(), before, "files");
        check(bot.player().getInventory().isEmpty(), "items: " + bot.player().getInventory().items);
        same(com.drehverschluss.tradescope.mystery.Opened.of(bot.player()).count("tradescope:weapon"), 0, "dice of the player");
        same(bot.client.chat.size(), finds, "news");
        same(MysteryFiles.odds(), MysteryFiles.mods().usual(), "odds");
    }

    private static void shelf(Scene scene) {
        Bot bot = scene.bot();
        MysteryEditing.tell(bot.player());
        bot.read();
        bot.client.shelf = null;
        for (int i = 0; i < 40; i++) bot.tick();
        MysteryEditing.tell(bot.player());
        bot.read();
        check(bot.client.shelf == null, "in survival mode nobody hears that there is a list");
        bot.player().setGameMode(GameType.CREATIVE);
        MysteryEditing.tell(bot.player());
        bot.read();
        same(bot.client.shelf.entries().stream().filter(entry -> MysteryTests.KINDS.contains(entry.item().goods().replace("tradescope:", ""))).map(entry -> entry.item().goods() + " " + entry.price()).sorted().toList().toString(), "[tradescope:armor 14, tradescope:book 15, tradescope:ranged 12, tradescope:tool 12, tradescope:weapon 12]".replace("armor 14", "armor " + MysteryFiles.find("tradescope:armor").price()).replace("ranged 12", "ranged " + MysteryFiles.find("tradescope:ranged").price()).replace("tool 12", "tool " + MysteryFiles.find("tradescope:tool").price()), "ready-made ones");
        MysteryShelf before = bot.client.shelf;
        MysteryEditing.tell(bot.player());
        bot.read();
        check(bot.client.shelf == before, "told twice");
        MysteryDraft draft = open(scene, bot, "");
        draft.setPicture(new ItemStack(Items.IRON_HELMET));
        ask(bot, Action.SAVE_NEW, draft, false, "Hats");
        check(bot.client.shelf.entries().stream().anyMatch(entry -> entry.item().goods().equals("config:hats") && entry.item().name().getString().equals("Hats")), "a new one is in it at once");
        bot.player().setGameMode(GameType.SURVIVAL);
        MysteryEditing.tell(bot.player());
        bot.read();
        check(!bot.client.shelf.open() && bot.client.shelf.entries().isEmpty(), "gone in survival mode");
    }

    private static String names(List<net.minecraft.network.chat.Component> names) {
        return String.join(", ", names.stream().map(net.minecraft.network.chat.Component::getString).toList());
    }

    /** What the list in the editor says about mystery goods: a few different things that can be inside, no great finds, and who sells them. */
    private static void examples(Scene scene) {
        MysteryTests.own(scene, Map.of("mystery/swords.json", "{'add':['minecraft:iron_sword','minecraft:diamond_sword','minecraft:iron_axe','minecraft:iron_sword','minecraft:bow','minecraft:netherite_sword']}",
            "mystery/best.json", "{'add':['minecraft:netherite_axe']}", "mystery/table.json", "{'loot_table':'minecraft:gameplay/fishing/treasure'}", "mystery/fish.json", "{'loot_table':'minecraft:gameplay/fishing/fish'}"));
        Files.use(scene, "cleric", "{'trader':'minecraft:cleric','levels':{'1':{'sells':[{'mystery':'config:swords','price':3},{'mystery':'config:fish','price':3}]}}}".replace('\'', '"'), "own", "{'trader':'tradescope:gambler','levels':{'1':{'sells':[{'mystery':'config:swords','price':3}]}}}".replace('\'', '"'));
        MysteryFiles.tick(scene.level.getServer()); // the loot tables are tried out
        Bot bot = creative(scene);
        MysteryEditing.tell(bot.player());
        bot.read();
        Map<String, MysteryShelf.Entry> all = new java.util.TreeMap<>();
        bot.client.shelf.entries().forEach(entry -> all.put(entry.item().goods(), entry));
        String swords = names(all.get("config:swords").examples());
        check(swords.contains("Sword") && swords.contains("Iron Axe") && swords.contains("Bow") && !swords.contains("Netherite"), "three different things: " + swords);
        same(names(all.get("config:swords").sellers()), "Cleric, Gambler", "who sells them");
        same(names(all.get("config:best").examples()) + " | " + names(all.get("config:best").sellers()), "Netherite Axe | ", "if there is nothing else, and nobody sells it");
        same(names(all.get("config:fish").examples()), "Raw Cod, Raw Salmon, Pufferfish", "out of a loot table, the most frequent ones first");
        same(all.get("config:table").examples().size(), 3, "treasures");
        MysteryShelf.Entry book = all.get("tradescope:book");
        same(book.examples().size() + " " + new java.util.HashSet<>(book.examples()).size(), "3 3", "enchantments");
        check(!names(book.examples()).contains("Curse"), "a curse: " + names(book.examples()));
        for (MysteryShelf.Entry entry : all.values()) check(!entry.examples().isEmpty() && entry.examples().size() <= 3, "examples of " + entry.item().goods());
        // Another file: the list knows it at once.
        Files.use(scene);
        MysteryEditing.tell(bot.player());
        bot.read();
        check(bot.client.shelf.entries().stream().filter(entry -> entry.item().goods().startsWith("config:")).allMatch(entry -> entry.sellers().isEmpty()), "still sold");
    }

    /** Whatever they look like: a chest and a book of the game stack, mystery goods never do. */
    private static void neverStack(Scene scene) {
        MysteryTests.own(scene, Map.of("mystery/chest.json", "{'loot_table':'minecraft:gameplay/fishing/treasure','icon':'minecraft:chest'}", "mystery/book.json", "{'add':'minecraft:book','icon':'minecraft:book'}", "mystery/bread.json", "{'add':'minecraft:bread','icon':{'item':'minecraft:bread','components':{'minecraft:max_stack_size':99}}}"));
        Bot bot = creative(scene);
        for (String id : List.of("config:chest", "config:book", "config:bread", "tradescope:book", "")) {
            ItemStack one = id.isEmpty() ? new ItemStack(Mystery.item) : MysteryFiles.find(id).closed(id, List.of());
            check(one.getMaxStackSize() == 1 && !one.isStackable(), "stacks: " + id);
            bot.player().getInventory().clearContent();
            for (int i = 0; i < 5; i++) bot.player().getInventory().add(one.copy());
            same(bot.player().getInventory().items.stream().filter(stack -> !stack.isEmpty()).map(ItemStack::getCount).toList(), List.of(1, 1, 1, 1, 1), "in the inventory: " + id);
            var chest = new net.minecraft.world.SimpleContainer(27);
            for (int i = 0; i < 5; i++) check(net.minecraft.world.level.block.entity.HopperBlockEntity.addItem(null, chest, one.copy(), null).isEmpty(), "a hopper");
            same(chest.getItems().stream().filter(stack -> !stack.isEmpty()).map(ItemStack::getCount).toList(), List.of(1, 1, 1, 1, 1), "in a chest: " + id);
            // On the ground, and with a click on one with another one at the mouse pointer
            var ground = new net.minecraft.world.entity.item.ItemEntity(scene.level, 0, 0, 0, one.copy());
            check(!net.minecraft.world.entity.item.ItemEntity.areMergable(ground.getItem(), one.copy()), "on the ground: " + id);
            var menu = bot.player().inventoryMenu;
            menu.setCarried(one.copy());
            menu.clicked(9 + 27, 0, net.minecraft.world.inventory.ClickType.PICKUP, bot.player());
            check(menu.getSlot(36).getItem().getCount() == 1 && menu.getCarried().getCount() == 1, "with a click: " + id);
            menu.setCarried(ItemStack.EMPTY);
        }
    }

    /** Somebody has changed the files with a text editor and has not used /reload. */
    private static void textEditor(Scene scene) {
        MysteryTests.own(scene, Map.of("mystery/mine.json", "{'kind':'#tradescope:random/tool','name':'Mine','price':4,'requires':[],'enchanting_levels':[5,6]}"));
        Bot bot = creative(scene);
        MysteryDraft draft = open(scene, bot, "config:mine");
        try {
            java.nio.file.Files.writeString(Files.folder().resolve("mystery/mine.json"), "{\"kind\":\"#tradescope:random/tool\",\"name\":\"By hand\",\"price\":4}");
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        draft.setName("In the window");
        MysteryAnswer answer = ask(bot, Action.SAVE, draft, false, "");
        same(answer.kind(), MysteryAnswer.Kind.CHANGED, "somebody has written it by hand");
        MysteryDraft now = new MysteryDraft(answer.view().orElseThrow(), scene.level.registryAccess());
        same(now.name().getString(), "By hand", "new state");
        now.setName("In the window");
        same(ask(bot, Action.SAVE, now, false, "").kind(), MysteryAnswer.Kind.SAVED, "saved");
        same(JsonParser.parseString(files().get("mystery/mine.json")).toString(), "{\"kind\":\"#tradescope:random/tool\",\"name\":\"In the window\",\"price\":4}", "everything else stays");
    }

    /** Any changes in any order: the window always shows what the server makes of it, and what is saved is what was shown. */
    private static void random(Scene scene) {
        Bot bot = creative(scene);
        Random random = new Random(scene.level.random.nextLong());
        List<ItemStack> things = List.of(new ItemStack(Items.BREAD), new ItemStack(Items.SHEARS), new ItemStack(Items.TRIDENT), new ItemStack(Items.MACE), new ItemStack(Items.WOODEN_SWORD), InventoryTests.named("A"), new ItemStack(Items.ENCHANTED_BOOK), new ItemStack(Items.NETHERITE_AXE));
        for (int round = 0; round < 60; round++) {
            Brake.clear();
            List<ResourceLocation> all = List.copyOf(MysteryFiles.templates().keySet());
            MysteryDraft draft = open(scene, bot, random.nextInt(4) == 0 ? "" : all.get(random.nextInt(all.size())).toString());
            StringBuilder what = new StringBuilder(draft.view.id());
            for (int i = random.nextInt(12); i > 0; i--) {
                int change = random.nextInt(9);
                what.append(' ').append(change);
                switch (change) {
                    case 0 -> draft.choose(draft.kinds().get(random.nextInt(draft.kinds().size())));
                    case 1 -> draft.setPicture(things.get(random.nextInt(things.size())));
                    case 2 -> { if (!draft.items().isEmpty()) draft.toggle(draft.items().get(random.nextInt(draft.items().size()))); }
                    case 3 -> { if (!draft.items().isEmpty()) draft.setTier(draft.items().get(random.nextInt(draft.items().size())), 1 + random.nextInt(7)); }
                    case 4 -> { if (draft.way() != Way.NOTHING) draft.add(things.get(random.nextInt(things.size()))); }
                    case 5 -> { if (!draft.spells().isEmpty()) draft.toggle(draft.spells().get(random.nextInt(draft.spells().size()))); }
                    case 6 -> draft.setOwnOdds(random.nextBoolean());
                    case 7 -> { int tier = 1 + random.nextInt(7); draft.change(odds -> tier == odds.rest() ? odds : odds.with(tier, new Fraction(random.nextInt(1000), 1000))); }
                    default -> draft.setName(random.nextBoolean() ? "" : "Name " + random.nextInt(5));
                }
            }
            if (draft.problem() != null) continue;
            boolean isNew = draft.isNew() || random.nextInt(3) == 0;
            if (!isNew && !draft.isChanged()) continue;
            MysteryAnswer answer = ask(bot, isNew ? Action.SAVE_NEW : Action.SAVE, draft, false, "Name " + random.nextInt(5));
            same(answer.kind(), MysteryAnswer.Kind.SAVED, what + " " + draft.json() + " " + draft.oddsText() + ": " + answer.message().map(Object::toString).orElse(""));
            MysteryGoods goods = MysteryFiles.find(answer.view().orElseThrow().id());
            same(content(goods), content(draft.goods()), what + " " + draft.json());
            same(goods.odds(), draft.odds(), "odds after " + what + " " + draft.json());
        }
    }
}
