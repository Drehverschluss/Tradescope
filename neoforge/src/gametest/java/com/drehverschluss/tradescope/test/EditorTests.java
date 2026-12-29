package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.client.editor.Draft;
import com.drehverschluss.tradescope.client.editor.DraftEntry;
import com.drehverschluss.tradescope.client.editor.DraftPool;
import com.drehverschluss.tradescope.client.editor.DraftPool.Side;
import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.network.EditorDraft;
import com.drehverschluss.tradescope.network.EditorRequest.Action;
import com.drehverschluss.tradescope.network.TradeRequest;
import com.drehverschluss.tradescope.trade.TradeReason;
import com.drehverschluss.tradescope.trader.EditorFile;
import com.drehverschluss.tradescope.trader.EditorFiles;
import com.drehverschluss.tradescope.trader.EditorFiles.Kind;
import com.drehverschluss.tradescope.trader.EditorFiles.Result;
import com.drehverschluss.tradescope.trader.OfferMark;
import com.drehverschluss.tradescope.trader.TraderFileWriter;
import com.drehverschluss.tradescope.trader.TraderFiles;
import com.drehverschluss.tradescope.trader.Traders;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;

/** N: the editor, without its window: who may use it, what is written, and that nothing in a file gets lost. */
final class EditorTests {
    private static final String BREAD = "{ 'item': 'minecraft:bread', 'count': 6, 'price': %d }", FILE = "{ 'trader': 'minecraft:farmer', 'levels': { '1': { 'sells': [ %s ] } } }";
    private static final String NAME = "traders/minecraft_farmer.json";

    private EditorTests() {}

    static void register() {
        TestList.add("n1_only_in_creative_mode", EditorTests::creativeOnly);
        TestList.add("n1_only_for_operators", EditorTests::operatorsOnly);
        TestList.add("n1_only_known_merchants", EditorTests::merchants);
        TestList.add("n1_forged_drafts", EditorTests::forged);
        TestList.add("n2_save_and_open_again", EditorTests::saveAndOpen);
        TestList.add("n2_every_trader", scene -> FileTests.usualFeatures(scene, () -> everyTrader(scene)));
        TestList.add("n2_items_with_data", EditorTests::itemsWithData);
        TestList.add("n2_swap", EditorTests::swap);
        TestList.add("n2_how_many_are_drawn", EditorTests::picks);
        TestList.add("n2_back_to_what_it_was", EditorTests::undone);
        TestList.add("n3_nothing_gets_lost", EditorTests::kept);
        TestList.add("n3_locks_and_prices_find_their_offers", EditorTests::names);
        TestList.add("n3_tags_and_random_goods", EditorTests::tagsAndOriginals);
        TestList.add("n3_the_range_of_random_goods_stays", scene -> FileTests.usualFeatures(scene, () -> ranges(scene)));
        TestList.add("n4_changed_in_the_meantime", EditorTests::changed);
        TestList.add("n4_two_editors", EditorTests::twoEditors);
        TestList.add("n5_data_pack", EditorTests::dataPack);
        TestList.add("n6_unreadable_files", EditorTests::unreadable);
        TestList.add("n6_backups", EditorTests::backups);
        TestList.add("n7_restore", EditorTests::restore);
        TestList.add("n8_roll_with_experience", EditorTests::roll);
        TestList.add("n8_roll_wandering_trader", EditorTests::rollWandering);
        TestList.add("n9_someone_else_is_trading", EditorTests::otherIsTrading);
        TestList.add("n10_inventory_stays_the_same", EditorTests::inventory);
    }

    // ---------------------------------------------------------------- helpers

    /** A player in creative mode in front of a farmer. */
    static Bot editor(Scene scene, String... files) {
        if (files.length > 0) FileTests.good(scene, files);
        else Files.use(scene);
        Bot bot = scene.bot();
        bot.player().setGameMode(GameType.CREATIVE);
        scene.villager("minecraft:farmer", 1, null);
        scene.open(bot);
        return bot;
    }

    private static EditorFile open(Bot bot) {
        Result result = bot.editor(Action.OPEN, "");
        same(result.kind(), Kind.OPENED, "opened: " + result.message().map(Component::getString).orElse(""));
        return result.file().orElseThrow();
    }

    static Draft draft(Scene scene, Bot bot) {
        return new Draft(open(bot), scene.level.registryAccess());
    }

    static Result save(Bot bot, Draft draft) {
        check(draft.unfinished() == null, "unfinished");
        return bot.save(draft.base(), false, draft.write().toString());
    }

    /** One more loaf for the farmer, without a scene. */
    static void saveAnything(net.minecraft.server.level.ServerLevel level, Bot bot) {
        Draft draft = new Draft(open(bot), level.registryAccess());
        draft.pools().getFirst().add(false, new ItemStack(Items.BREAD)).setPrice(1);
        save(bot, draft);
    }

    static EditorFile saved(Bot bot, Draft draft) {
        Result result = save(bot, draft);
        same(result.kind(), Kind.SAVED, "saved: " + result.message().map(Component::getString).orElse(""));
        return result.file().orElseThrow();
    }

    private static JsonObject json(String text) {
        return JsonParser.parseString(text.replace('\'', '"')).getAsJsonObject();
    }

    private static DraftEntry entry(Draft draft, int level, int index) {
        return draft.pools().get(level - 1).entries(false).get(index);
    }

    private static String key(Result result) {
        return result.message().map(message -> message.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text ? text.getKey() : message.getString()).orElse("");
    }

    private static void refused(Result result, String reason) {
        same(result.kind() + " " + key(result), "REFUSED tradescope." + reason, "answer");
    }

    // ---------------------------------------------------------------- who may do it

    private static void creativeOnly(Scene scene) {
        Bot bot = editor(scene, "farmer", String.format(FILE, String.format(BREAD, 1)));
        String draft = json(String.format(FILE, String.format(BREAD, 50))).toString();
        String base = open(bot).base();
        Map<String, String> before = Files.all();
        for (GameType mode : new GameType[] {GameType.SURVIVAL, GameType.ADVENTURE}) {
            bot.player().setGameMode(mode);
            for (Action action : Action.values()) refused(bot.editor(action, base), "editor.answer.not_creative");
            refused(bot.save(base, false, draft), "editor.answer.not_creative");
            refused(bot.save(base, true, draft), "editor.answer.not_creative");
        }
        bot.player().setGameMode(GameType.SPECTATOR);
        for (Action action : Action.values()) refused(bot.editor(action, base), "reason.player_unable");
        refused(bot.save(base, true, draft), "reason.player_unable");
        bot.player().setGameMode(GameType.CREATIVE);
        // the mode changes between two parts
        List<EditorDraft> parts = EditorDraft.of(bot.containerId(), base, false, draft + " ".repeat(EditorDraft.PART_SIZE));
        same(parts.size(), 2, "parts");
        bot.client.editor.clear();
        bot.send(parts.get(0));
        bot.player().setGameMode(GameType.SURVIVAL);
        bot.send(parts.get(1));
        bot.read();
        refused(bot.client.editor.getFirst(), "editor.answer.not_creative");
        bot.player().setGameMode(GameType.CREATIVE);
        bot.client.editor.clear();
        bot.send(parts.get(1)); // the first part is forgotten
        bot.read();
        refused(bot.client.editor.getFirst(), "editor.answer.no_draft");
        // too far away, and no menu at all
        bot.player().teleportTo(bot.player().getX() + 30, bot.player().getY(), bot.player().getZ());
        same(bot.editor(Action.OPEN, "").kind(), Kind.REFUSED, "too far away");
        same(bot.save(base, false, draft).kind(), Kind.REFUSED, "too far away");
        bot.goHome();
        scene.step("close", bot::close);
        refused(bot.editor(Action.OPEN, ""), "reason.menu_closed");
        refused(bot.save(base, false, draft), "reason.menu_closed");
        same(Files.all(), before, "files");
    }

    private static void operatorsOnly(Scene scene) {
        Bot bot = editor(scene);
        var operators = scene.level.getServer().getPlayerList().getOps();
        check(bot.client.answers.getLast().editor(), "everyone in creative mode");
        ServerConfig.EDITOR_OPERATORS_ONLY.set(true);
        try {
            refused(bot.editor(Action.OPEN, ""), "editor.answer.operators_only");
            refused(bot.save("", true, "{}"), "editor.answer.operators_only");
            scene.step("close", bot::close);
            scene.open(bot);
            check(!bot.client.answers.getLast().editor(), "no button for others");
            operators.add(new net.minecraft.server.players.ServerOpListEntry(bot.player().getGameProfile(), 2, false));
            scene.step("close", bot::close);
            scene.open(bot);
            check(bot.client.answers.getLast().editor(), "a button for operators");
            open(bot);
        } finally {
            operators.remove(bot.player().getGameProfile());
            ServerConfig.EDITOR_OPERATORS_ONLY.set(false);
        }
    }

    private static void merchants(Scene scene) {
        Bot bot = editor(scene);
        scene.step("close", bot::close);
        List<String> others = new ArrayList<>(List.of("minecraft:wandering_trader"));
        if (Mods.loaded("goblintraders")) others.add("goblintraders:goblin_trader");
        for (String type : others) {
            scene.removeMerchants();
            scene.mob(type);
            scene.open(bot);
            check(bot.client.answers.getLast().editor(), "button for " + type);
            same(bot.editor(Action.OPEN, "").kind(), Kind.OPENED, "editor for " + type);
            scene.step("close", bot::close);
        }
        // The villager changes its profession while the editor is open.
        scene.removeMerchants();
        Villager villager = scene.villager("minecraft:farmer", 1, null);
        scene.open(bot);
        Draft draft = draft(scene, bot);
        entry(draft, 1, 0).setPrice(9);
        villager.setVillagerData(villager.getVillagerData().setProfession(net.minecraft.world.entity.npc.VillagerProfession.MASON));
        refused(save(bot, draft), "editor.answer.other_trader");
        check(Files.all().isEmpty(), "files: " + Files.all().keySet());
    }

    private static void forged(Scene scene) {
        Bot bot = editor(scene, "farmer", String.format(FILE, String.format(BREAD, 1)));
        String base = open(bot).base();
        Map<String, String> before = Files.all();
        String good = json(String.format(FILE, String.format(BREAD, 5))).toString();
        for (String trader : new String[] {"minecraft:cleric", "../../evil", "minecraft:../farmer", "minecraft:farmer/../../x", "C:/evil", "goblintraders:goblin_trader", ""}) {
            refused(bot.save(base, true, good.replace("minecraft:farmer", trader)), "editor.answer.other_trader");
        }
        String[] nonsense = {"", " ", "{", "[]", "5", "null", "\"text\"", "[".repeat(200), "{\"a\":".repeat(60_000), "[".repeat(400_000) + "]", "\0\0\0"};
        for (String text : nonsense) refused(bot.save(base, true, text), "editor.answer.no_draft");
        for (String wrong : new String[] {String.format(FILE, BREAD.replace("%d", "NaN")), String.format(FILE, BREAD.replace("%d", "Infinity")), "{ 'trader': 'minecraft:farmer' }", "{ 'trader': 'minecraft:farmer', 'levels': 5 }", "{ 'trader': 'minecraft:farmer', 'levels': { '7': {} } }", "{ 'trader': 'minecraft:farmer', 'levels': { '1': 3 } }",
            String.format(FILE, "5"), String.format(FILE, "{ 'item': 'minecraft:bread', 'price': 1, 'count': 65 }"), String.format(FILE, "{ 'item': 'minecraft:bread', 'price': 0 }"), String.format(FILE, "{ 'item': 'minecraft:bread', 'price': 1000 }"),
            String.format(FILE, "{ 'item': 'minecraft:braed', 'price': 1 }"), String.format(FILE, "{ 'item': 'minecraft:bread' }"), String.format(FILE, "{ 'item': 'notthere:thing', 'price': 1 }"),
            String.format(FILE, "{ 'item': 'minecraft:bread', 'price': 99999999999999999999 }"), String.format(FILE, "{ 'item': 'minecraft:bread', 'price': 1, 'limit': -5 }"),
            String.format(FILE, "{ 'id': 'x', 'item': 'minecraft:bread', 'price': 1 }, { 'id': 'x', 'item': 'minecraft:cake', 'price': 1 }"), String.format(FILE, String.format(BREAD, 1)).replace("'sells'", "'pick': 'many', 'sells'")}) {
            refused(bot.save(base, true, json(wrong).toString()), "editor.answer.invalid");
        }
        refused(bot.save(base, true, json("{ 'trader': 'minecraft:farmer', 'levels': { '1': {} } }").toString()), "editor.answer.nothing_left");
        same(bot.save("", true, good).kind(), Kind.CHANGED, "without the state it was made from");
        same(bot.save("0".repeat(64), true, good).kind(), Kind.CHANGED, "with a wrong one");

        // parts in the wrong order, too many, none, too large, not from this menu
        byte[] piece = good.getBytes(StandardCharsets.UTF_8), large = new byte[EditorDraft.PART_SIZE];
        Arrays.fill(large, (byte) ' ');
        int id = bot.containerId();
        EditorDraft[][] sequences = {
            {new EditorDraft(id, 1, 2, base, true, piece)}, {new EditorDraft(id, 0, 3, base, true, piece), new EditorDraft(id, 2, 3, base, true, piece)}, {new EditorDraft(id, 0, 0, base, true, piece)},
            {new EditorDraft(id, -1, -1, base, true, piece)}, {new EditorDraft(id, -1, 0, base, true, piece)}, {new EditorDraft(id, 5, 1, base, true, piece)}, {new EditorDraft(id, Integer.MAX_VALUE, Integer.MIN_VALUE, base, true, piece)},
            {new EditorDraft(id, 0, Integer.MAX_VALUE, base, true, piece), new EditorDraft(id, Integer.MAX_VALUE - 1, Integer.MAX_VALUE, base, true, piece)}, {new EditorDraft(id + 1, 0, 1, base, true, piece)}, {new EditorDraft(id, 0, 1, base, true, new byte[] {(byte) 0xFF, (byte) 0xC0, 1})}};
        for (EditorDraft[] sequence : sequences) {
            bot.client.editor.clear();
            for (EditorDraft part : sequence) bot.send(part);
            bot.read();
            check(bot.client.editor.size() == 1 && bot.client.editor.getFirst().kind() == Kind.REFUSED, Arrays.toString(sequence) + ": " + bot.client.editor);
        }
        bot.client.editor.clear();
        for (int i = 0; i < 1000; i++) bot.send(new EditorDraft(id, i, 1000, base, true, large));
        bot.read();
        check(bot.client.editor.stream().allMatch(result -> result.kind() == Kind.REFUSED), "an endless draft");
        try {
            bot.send(new EditorDraft(id, 0, 1, base, true, new byte[EditorDraft.PART_SIZE + 1]));
            Scene.fail("a part that is too large arrived");
        } catch (RuntimeException e) { // its packet cannot even be written
        }
        same(Files.all(), before, "files");
        same("" + bot.offers().getFirst().getCostA(), "1 minecraft:emerald", "price");

        // Random damage to a good draft: either it is refused and nothing changes, or what is saved can be read.
        java.util.Random random = new java.util.Random(11);
        int saves = 0;
        for (int i = 0; i < 400; i++) {
            StringBuilder text = new StringBuilder(good);
            for (int n = 1 + random.nextInt(3); n > 0; n--) text.setCharAt(random.nextInt(text.length()), "{}[]\",:0159ab-.e".charAt(random.nextInt(16)));
            Map<String, String> then = Files.all();
            Result result = bot.save(open(bot).base(), false, text.toString());
            if (result.kind() == Kind.SAVED) saves++;
            else same(Files.all(), then, "files after " + text);
            check(TraderFiles.file(ResourceLocation.parse("minecraft:farmer")).source().equals("config/tradescope/traders/farmer.json") && !TraderFiles.file(ResourceLocation.parse("minecraft:farmer")).damaged(), "the file is fine after " + text);
        }
        TestMod.LOG.info("[INFO] {} of 400 damaged drafts were still fine", saves);
        try (var all = java.nio.file.Files.walk(Files.folder())) {
            check(all.allMatch(path -> !path.toString().endsWith(".tmp")), "no half files are left");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // ---------------------------------------------------------------- saving

    private static void saveAndOpen(Scene scene) {
        Bot bot = editor(scene);
        EditorFile file = open(bot);
        same(file.source() + file.json(), "", "no file yet");
        check(Files.all().isEmpty(), "opening writes nothing: " + Files.all().keySet());
        Draft draft = new Draft(file, scene.level.registryAccess());
        check(!draft.isChanged(), "nothing is changed");
        DraftPool second = draft.pools().get(1);
        int before = second.entries(false).size();
        DraftEntry diamonds = second.add(false, new ItemStack(Items.DIAMOND, 5));
        same(diamonds.count() + " " + diamonds.priceText() + " " + diamonds.limit() + " " + diamonds.chance(), "5 ? 12 normal", "new goods");
        same(draft.unfinished().entry(), diamonds, "the price is missing");
        same(diamonds.missing().getString().isEmpty(), false, "and it says so");
        diamonds.stepPrice(10);
        diamonds.setLimit(3);
        diamonds.setChance("often");
        DraftEntry wish = second.add(true, new ItemStack(Items.ROTTEN_FLESH, 40));
        wish.setPrice(2);
        check(draft.isChanged() && second.isChanged() && !draft.pools().getFirst().isChanged(), "only this level is changed");
        Result result = save(bot, draft);
        same(result.kind() + " " + result.rollNeeded(), "SAVED false", "a villager of level 1 has nothing of level 2");
        same(Files.all().keySet(), java.util.Set.of(NAME), "files");
        JsonObject written = json(Files.all().get(NAME));
        same(written.getAsJsonObject("levels").keySet(), java.util.Set.of("2"), "only the changed level is in the file");
        same(written.toString(), json(TraderFileWriter.write(written)).toString(), "readable");
        Draft again = new Draft(result.file().orElseThrow(), scene.level.registryAccess());
        check(!again.isChanged() && again.pools().get(1).entries(false).size() == before + 1, "opened again: " + again.pools().get(1).entries(false).size());
        DraftEntry same = entry(again, 2, before);
        same(same.stack() + " " + same.price() + " " + same.limit() + " " + same.chance(), "5 minecraft:diamond 10 3 often", "saved values");
        same(again.write(), written, "writing it again changes nothing");
        // It really counts: every farmer of level 2 can have it.
        java.util.Set<String> seen = new java.util.TreeSet<>();
        for (long seed = 0; seed < 200; seed++) {
            for (MerchantOffer offer : FileTests.seeded(scene, net.minecraft.world.entity.npc.VillagerProfession.FARMER, 2, seed * 7919).getOffers()) seen.add(Deals.text(offer) + " " + offer.getMaxUses());
        }
        check(seen.contains("10 minecraft:emerald -> 5 minecraft:diamond 3") && seen.contains("40 minecraft:rotten_flesh -> 2 minecraft:emerald 16"), "rolled: " + seen);
    }

    /** Opening any trader shows its normal offers, and writing them down unchanged gives a file without a mistake. */
    private static void everyTrader(Scene scene) {
        Files.use(scene);
        Bot bot = scene.bot();
        bot.player().setGameMode(GameType.CREATIVE);
        int traders = 0;
        for (ResourceLocation trader : FileTests.notOwn()) {
            if (!trader.getNamespace().equals("minecraft")) continue; // the others: EditorModTests
            Result result = EditorFiles.open(bot.player(), trader);
            same(result.kind(), Kind.OPENED, "" + trader);
            EditorFile file = result.file().orElseThrow();
            Draft draft = new Draft(file, scene.level.registryAccess());
            check(!draft.isChanged() && draft.unfinished() == null && !draft.isEmpty(), trader + " is unchanged and complete");
            int entries = 0;
            for (DraftPool pool : draft.pools()) for (boolean buys : new boolean[] {false, true}) for (DraftEntry entry : pool.entries(buys)) {
                entries++;
                check(entry.kind() != DraftEntry.Kind.BROKEN, trader + ": " + entry.problem());
                check(!entry.stack().isEmpty(), trader + ": an item to show for " + entry.name().getString());
                check(!entry.priceText().equals("?"), trader + ": a price for " + entry.name().getString());
                check(!pool.isChanged(entry), trader + ": no mark at " + entry.name().getString());
            }
            check(entries >= 4, trader + " has " + entries + " entries");
            // One small change in the first pool: the file has no mistake.
            DraftPool pool = draft.pools().getFirst();
            pool.add(false, new ItemStack(Items.STICK, 3)).setPrice(1);
            com.drehverschluss.tradescope.trader.Report report = FileTests.good(scene, "one", draft.write().toString());
            check(report.files() > 0 && TraderFiles.file(trader).source().equals("config/tradescope/traders/one.json"), trader + " can be saved");
            Files.use(scene);
            traders++;
        }
        same(traders, 14, "traders");
    }

    private static List<ItemStack> specialItems(Scene scene) {
        var registries = scene.level.registryAccess();
        ItemStack named = new ItemStack(Items.DIAMOND_SWORD);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Old \"friend\""));
        named.setDamageValue(7);
        named.enchant(registries.registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.SHARPNESS), 3);
        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("Title"), "Me", 0, List.of(Filterable.passThrough(Component.literal("Page, with [brackets] and 'quotes'"))), true));
        ItemStack custom = new ItemStack(Items.PAPER, 9);
        CompoundTag data = new CompoundTag();
        data.putByte("small", (byte) 3);
        data.putLong("large", 1L << 40);
        data.putIntArray("list", new int[] {1, 2, 3});
        data.putFloat("part", 0.5F);
        custom.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
        return List.of(PotionContents.createItemStack(Items.POTION, Potions.STRONG_HEALING), named, book, custom, Deals.box(new ItemStack(Items.DIAMOND, 3)),
            EnchantedBookItem.createForEnchantment(new EnchantmentInstance(registries.registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.MENDING), 1)), new ItemStack(Items.EMERALD, 7), new ItemStack(Items.EGG, 16));
    }

    /** What the player holds is what is sold, wanted and asked for in addition, with all its data. */
    private static void itemsWithData(Scene scene) {
        Bot bot = editor(scene);
        for (ItemStack stack : specialItems(scene)) {
            Files.use(scene);
            Draft draft = draft(scene, bot);
            DraftPool pool = draft.pools().getFirst();
            for (boolean buys : new boolean[] {false, true}) while (!pool.entries(buys).isEmpty()) pool.remove(pool.entries(buys).getFirst());
            pool.drawTogether(false);
            pool.setPick(Side.SELLS, null);
            pool.setPick(Side.BUYS, null);
            pool.add(false, stack).setPrice(3);
            DraftEntry extra = pool.add(false, new ItemStack(Items.STICK));
            extra.setPrice(1);
            check(extra.setExtras(List.of(stack)), "extra " + stack);
            pool.add(true, stack).setPrice(2);
            Draft again = new Draft(saved(bot, draft), scene.level.registryAccess());
            DraftPool read = again.pools().getFirst();
            check(ItemStack.matches(read.entries(false).get(0).stack(), stack) && ItemStack.matches(read.entries(true).getFirst().stack(), stack) && ItemStack.matches(read.entries(false).get(1).extras().getFirst(), stack), "in the editor: " + stack);
            List<MerchantOffer> offers = FileTests.seeded(scene, net.minecraft.world.entity.npc.VillagerProfession.FARMER, 1, 1).getOffers();
            same(offers.size(), 3, "offers with " + stack);
            check(ItemStack.matches(offers.get(0).getResult(), stack), "sold: " + offers.get(0).getResult().getComponentsPatch() + ", expected " + stack.getComponentsPatch());
            check(offers.get(1).getItemCostB().orElseThrow().test(stack) && offers.get(2).getItemCostA().test(stack), "wanted: " + stack);
            check(read.entries(false).get(0).setItem(stack) && !again.isChanged(), "the same item once more is no change: " + stack);
        }
    }

    private static void swap(Scene scene) {
        Bot bot = editor(scene);
        Draft draft = draft(scene, bot);
        DraftEntry gold = draft.pools().getFirst().add(false, new ItemStack(Items.GOLD_INGOT, 2));
        gold.stepPrice(-1);
        same(gold.price(), 0, "0 is a decision, not a missing price");
        check(gold.missing() != null && gold.extraPlaces() == 2, "something to give is missing");
        check(gold.setExtras(List.of(new ItemStack(Items.IRON_INGOT, 3))), "extra");
        check(gold.missing() == null, "complete");
        DraftEntry two = draft.pools().getFirst().add(false, new ItemStack(Items.DIAMOND));
        two.setPrice(0);
        two.setExtras(List.of(new ItemStack(Items.APPLE), new ItemStack(Items.STICK, 4)));
        DraftEntry high = draft.pools().getFirst().add(false, new ItemStack(Items.NETHERITE_INGOT));
        high.setPrice(500);
        same(high.price(), 128, "highest price");
        high.setPrice(100);
        DraftPool pool = draft.pools().getFirst();
        pool.drawTogether(false);
        pool.setPick(Side.SELLS, null);
        Draft again = new Draft(saved(bot, draft), scene.level.registryAccess());
        List<String> offers = FileTests.seeded(scene, net.minecraft.world.entity.npc.VillagerProfession.FARMER, 1, 1).getOffers().stream().map(Deals::text).toList();
        check(offers.containsAll(List.of("3 minecraft:iron_ingot -> 2 minecraft:gold_ingot", "1 minecraft:apple + 4 minecraft:stick -> 1 minecraft:diamond", "64 minecraft:emerald + 36 minecraft:emerald -> 1 minecraft:netherite_ingot")), "offers: " + offers);
        int size = again.pools().getFirst().entries(false).size();
        DraftEntry read = entry(again, 1, size - 3);
        same(read.price() + " " + read.extras().getFirst(), "0 3 minecraft:iron_ingot", "opened again");
        check(read.missing() == null && !again.isChanged(), "complete and unchanged");
        read.setPrice(4);
        read.setPrice(0);
        check(!again.isChanged(), "back to the swap");
        DraftEntry wish = again.pools().getFirst().add(true, new ItemStack(Items.COAL, 5));
        wish.setPrice(0);
        same(wish.price(), 1, "the trader always pays for a wish");
        wish.setPrice(100);
        same(wish.price(), 64, "highest payment");
    }

    private static void picks(Scene scene) {
        Bot bot = editor(scene);
        Draft draft = draft(scene, bot);
        DraftPool pool = draft.pools().getFirst();
        check(pool.drawsTogether() && pool.pick(Side.BOTH)[0] == 2, "two of both lists, like the game");
        pool.stepPick(Side.BOTH, 1);
        same(pool.pick(Side.BOTH)[0], 3, "one more");
        check(pool.isChanged(), "changed");
        same("" + draft.write().getAsJsonObject("levels").getAsJsonObject("1").get("pick"), "3", "only this number is another one");
        pool.stepPick(Side.BOTH, -1);
        check(!pool.isChanged(), "back again");
        pool.drawTogether(false);
        check(!pool.drawsTogether() && pool.pick(Side.SELLS)[0] + pool.pick(Side.BUYS)[0] == 2, "still two");
        pool.drawTogether(true);
        check(!pool.isChanged(), "and back");

        Files.use(scene, "farmer", String.format(FILE, String.format(BREAD, 1) + ", { 'item': 'minecraft:cake', 'price': 2 }, { 'item': 'minecraft:pie', 'price': 2 }".replace("pie", "pumpkin_pie")).replace("'sells'", "'pick_sells': [1, 2], 'later': 7, 'sells'"));
        draft = draft(scene, bot);
        pool = draft.pools().getFirst();
        check(Arrays.equals(pool.pick(Side.SELLS), new int[] {1, 2}) && pool.pick(Side.BUYS) == null && !pool.drawsTogether(), "a range");
        pool.stepPick(Side.SELLS, 1);
        check(Arrays.equals(pool.pick(Side.SELLS), new int[] {2, 3}), "both ends move");
        pool.stepPick(Side.SELLS, 1);
        check(pool.pick(Side.SELLS) == null && !pool.isDrawn(false), "then everything");
        pool.stepPick(Side.SELLS, -1);
        check(Arrays.equals(pool.pick(Side.SELLS), new int[] {3, 3}), "and back to the last number");
        pool.stepPick(Side.SELLS, -10);
        check(Arrays.equals(pool.pick(Side.SELLS), new int[] {0, 0}), "not below 0");
        pool.setPick(Side.SELLS, new int[] {1, 2});
        check(!draft.isChanged(), "the range is back");
        pool.setPick(Side.SELLS, new int[] {2, 2});
        JsonObject written = json(TraderFileWriter.write(json(saved(bot, draft).json())));
        same(written.getAsJsonObject("levels").getAsJsonObject("1").get("pick_sells") + " " + written.getAsJsonObject("levels").getAsJsonObject("1").get("later"), "2 7", "written");
    }

    private static void undone(Scene scene) {
        String file = String.format(FILE, String.format(BREAD, 1) + ", { 'item': 'minecraft:cake', 'price': 3, 'extra': 'minecraft:egg', 'limit': 12, 'chance': 'normal', 'components': { 'minecraft:custom_name': '\\\"Mine\\\"' } }").replace("'sells'", "'pick_sells': 1, 'sells'");
        Bot bot = editor(scene, "farmer", file);
        Draft draft = draft(scene, bot);
        List<Consumer<DraftEntry>> changes = List.of(entry -> entry.setPrice(entry.price() + 1), entry -> entry.setPrice(entry.price() - 1), entry -> entry.setLimit(5), entry -> entry.setLimit(12), entry -> entry.setChance("rare"), entry -> entry.setChance("normal"));
        for (int i = 0; i < 2; i++) for (int step = 0; step < changes.size(); step++) {
            changes.get(step).accept(entry(draft, 1, i));
            same(draft.isChanged() + " " + draft.pools().getFirst().isChanged(entry(draft, 1, i)), step % 2 == 0 ? "true true" : "false false", "entry " + i + " after step " + step);
        }
        DraftEntry bread = entry(draft, 1, 0), cake = entry(draft, 1, 1);
        bread.setCount(9);
        bread.setCount(6);
        ItemStack before = cake.stack();
        check(cake.setItem(new ItemStack(Items.DIAMOND, 4)), "another item");
        same(cake.stack() + " " + cake.price() + " " + cake.limit() + " " + cake.extras(), "4 minecraft:diamond 3 12 [1 minecraft:egg]", "price, stock and extra stay");
        check(draft.isChanged(), "changed");
        check(cake.setItem(before), "the first item again");
        cake.setExtras(List.of());
        check(draft.isChanged(), "changed");
        cake.setExtras(List.of(new ItemStack(Items.EGG)));
        check(!draft.isChanged(), "everything is as before: " + draft.write());
        draft.pools().getFirst().remove(bread);
        check(draft.isChanged(), "removed");
        DraftEntry again = draft.pools().getFirst().add(false, new ItemStack(Items.BREAD, 6));
        again.setPrice(1);
        check(!draft.isChanged(), "added again, the order does not matter");
    }

    // ---------------------------------------------------------------- nothing gets lost

    private static void kept(Scene scene) {
        String file = """
            { 'note': 'keep me', 'trader': 'minecraft:farmer', 'mode': 'replace', 'something': { 'a': [1, 2.5] }, 'levels': { '9': { 'x': 1 }, '3': 7, '1': { 'later': true, 'group_chance': 1, 'pick_sells': [1, 2], 'sells': [
              { 'item': 'minecraft:bread', 'price': 1, 'weekly': [ 'mon' ], 'id': 'mine', 'xp': 9, 'price_multiplier': 0.2, 'name': 'Still warm', 'tooltip': [ 'a', 'b' ], 'requires': 'minecraft:nether/root', 'requires_text': 'Go there' },
              { 'item': 'notthere:thing', 'price': 2 }, { 'item': 'minecraft:braed', 'price': 1 }, 17,
              { 'item': 'minecraft:cake', 'price': 3 } ], 'buys': 'nothing' } } }""";
        Files.use(scene, "sub/farmer", file);
        Bot bot = scene.bot();
        bot.player().setGameMode(GameType.CREATIVE);
        scene.villager("minecraft:farmer", 1, null);
        scene.open(bot);
        EditorFile opened = open(bot);
        check(opened.broken().isPresent() && opened.source().equals("config/tradescope/traders/sub/farmer.json"), "the mistakes are known: " + opened.source());
        Draft draft = new Draft(opened, scene.level.registryAccess());
        check(!draft.isChanged(), "opening changes nothing");
        same(draft.write(), json(file), "written again");
        same(draft.pools().getFirst().entries(false).stream().map(DraftEntry::kind).toList().toString(), "[ITEM, BROKEN, BROKEN, BROKEN, ITEM]", "entries");
        check(draft.pools().getFirst().entries(false).get(2).problem().getString().contains("minecraft:braed"), "reason");
        check(entry(draft, 1, 0).isLocked() && !entry(draft, 1, 4).isLocked(), "lock");
        entry(draft, 1, 4).setPrice(8);
        saved(bot, draft);
        same(json(Files.all().get("traders/sub/farmer.json")), json(file.replace("'price': 3", "'price': 8")), "only the price is another one");
        // Taking out something that cannot be read needs a yes.
        draft = draft(scene, bot);
        draft.pools().getFirst().remove(entry(draft, 1, 2));
        Map<String, String> before = Files.all();
        same(save(bot, draft).kind(), Kind.BROKEN, "asks first");
        same(Files.all(), before, "nothing was written");
        same(bot.save(draft.base(), true, draft.write().toString()).kind(), Kind.SAVED, "with a yes");
    }

    /** The same item a second time, other prices, other items: offers that exist keep finding their entry, and locks stay shut. */
    private static void names(Scene scene) {
        String locked = "{ 'item': 'minecraft:bread', 'count': 6, 'price': 2, 'requires': 'minecraft:nether/root' }";
        Bot bot = editor(scene, "farmer", String.format(FILE, locked + ", { 'item': 'minecraft:cake', 'price': 3 }"));
        Villager villager = (Villager) scene.merchants.getLast();
        java.util.function.Supplier<String> state = () -> villager.getOffers().stream().map(offer -> Deals.text(offer) + (com.drehverschluss.tradescope.trader.OfferLocks.isLocked(villager, offer) ? " locked" : "")).toList().toString();
        same(state.get(), "[2 minecraft:emerald -> 6 minecraft:bread locked, 3 minecraft:emerald -> 1 minecraft:cake]", "before");
        Draft draft = draft(scene, bot);
        draft.pools().getFirst().add(false, new ItemStack(Items.BREAD, 3)).setPrice(1);
        draft.pools().getFirst().add(false, new ItemStack(Items.CAKE)).setPrice(9);
        saved(bot, draft);
        same(state.get(), "[2 minecraft:emerald -> 6 minecraft:bread locked, 3 minecraft:emerald -> 1 minecraft:cake]", "a second bread and a second cake");
        draft = draft(scene, bot);
        entry(draft, 1, 0).setPrice(5);
        entry(draft, 1, 1).setPrice(6);
        saved(bot, draft);
        same(state.get(), "[5 minecraft:emerald -> 6 minecraft:bread locked, 6 minecraft:emerald -> 1 minecraft:cake]", "new prices reach the offers");
        draft = draft(scene, bot);
        entry(draft, 1, 0).setItem(new ItemStack(Items.APPLE));
        saved(bot, draft);
        check(state.get().startsWith("[5 minecraft:emerald -> 6 minecraft:bread locked"), "another item, the lock of the old one stays: " + state.get());
        same(TraderFiles.file(ResourceLocation.parse("minecraft:farmer")).entries().size(), 4, "every entry has its own name");
        // Twice the same item in one draft
        draft = draft(scene, bot);
        for (int i = 0; i < 4; i++) draft.pools().get(1).add(false, new ItemStack(Items.STICK, 2)).setPrice(1);
        draft = new Draft(saved(bot, draft), scene.level.registryAccess());
        entry(draft, 2, draft.pools().get(1).entries(false).size() - 1).setPrice(7);
        saved(bot, draft);
    }

    /** 7-64 once and 6-64 a moment later: the range of a random price is always the same, and all of it. */
    private static void ranges(Scene scene) {
        Bot bot = editor(scene, "librarian", "{ 'trader': 'minecraft:librarian', 'levels': { '1': { 'sells': [ { 'item': 'minecraft:bread', 'price': 1 } ] } } }");
        Files.use(scene);
        String first = null;
        for (int i = 0; i < 12; i++) {
            EditorFile file = EditorFiles.open(bot.player(), ResourceLocation.parse("minecraft:librarian")).file().orElseThrow();
            Draft draft = new Draft(file, scene.level.registryAccess());
            List<String> books = draft.pools().stream().flatMap(pool -> pool.entries(false).stream()).filter(entry -> entry.kind() == DraftEntry.Kind.ORIGINAL && entry.stack().is(Items.ENCHANTED_BOOK)).map(entry -> entry.priceText() + " " + entry.limit() + " " + entry.stack().getComponentsPatch()).toList();
            check(books.size() >= 4 && books.stream().allMatch(book -> book.startsWith("5-64 12 ")), "books: " + books);
            if (first == null) first = books.toString();
            same(books.toString(), first, "opened again");
        }
    }

    private static void tagsAndOriginals(Scene scene) {
        Bot bot = editor(scene, "librarian", "{ 'trader': 'minecraft:farmer', 'levels': { '1': { 'sells': [ { 'tag': 'minecraft:coals', 'count': 2, 'price': 1 } ], 'buys': [ { 'tag': 'minecraft:coals', 'count': 9, 'price': 1 } ] } } }");
        Draft draft = draft(scene, bot);
        DraftEntry sold = entry(draft, 1, 0);
        same(sold.kind() + " " + sold.tag() + " " + sold.count(), "TAG minecraft:coals 2", "tag");
        check(sold.stack().is(net.minecraft.tags.ItemTags.COALS), "one of its items is shown");
        sold.setPrice(4);
        sold.setLimit(2);
        saved(bot, draft);
        same(json(Files.all().get("traders/librarian.json")).getAsJsonObject("levels").getAsJsonObject("1").getAsJsonArray("sells").get(0), json("{ 'tag': 'minecraft:coals', 'count': 2, 'price': 4, 'limit': 2 }"), "written");

        FileTests.usualFeatures(scene, () -> {
            Files.use(scene);
            EditorFile file = EditorFiles.open(bot.player(), ResourceLocation.parse("minecraft:librarian")).file().orElseThrow();
            Draft librarian = new Draft(file, scene.level.registryAccess());
            DraftEntry book = librarian.pools().getFirst().entries(false).stream().filter(entry -> entry.kind() == DraftEntry.Kind.ORIGINAL).findFirst().orElseThrow();
            check(book.stack().is(Items.ENCHANTED_BOOK) && book.priceText().matches("\\d+-\\d+") && book.price() == null && book.limit() == 12, "a random book: " + book.priceText() + " " + book.limit());
            check(book.extras().getFirst().is(Items.BOOK) && book.missing() == null, "with a book to give");
            book.stepPrice(1);
            check(book.price() != null && librarian.isChanged(), "a price of its own: " + book.price());
            book.setPrice(null);
            check(!librarian.isChanged(), "random again");
            book.setPrice(33);
            book.setLimit(1);
            FileTests.good(scene, "librarian", librarian.write().toString());
            int found = 0;
            for (long seed = 0; seed < 60; seed++) for (MerchantOffer offer : FileTests.seeded(scene, net.minecraft.world.entity.npc.VillagerProfession.LIBRARIAN, 1, seed * 7919).getOffers()) {
                if (!offer.getResult().is(Items.ENCHANTED_BOOK)) continue;
                found++;
                same(offer.getCostA() + " " + offer.getMaxUses(), "33 minecraft:emerald 1", "price and stock of the book");
            }
            check(found > 10, "books: " + found);
        });
    }

    // ---------------------------------------------------------------- others change it too

    private static void changed(Scene scene) {
        Bot bot = editor(scene, "farmer", String.format(FILE, String.format(BREAD, 1)));
        Draft draft = draft(scene, bot);
        entry(draft, 1, 0).setPrice(5);
        String theirs = String.format(FILE, String.format(BREAD, 30)).replace('\'', '"');
        Files.write("farmer.json", theirs); // with a text editor, without /reload
        Result result = save(bot, draft);
        same(result.kind(), Kind.CHANGED, "noticed");
        same(Files.all(), Map.of("traders/farmer.json", theirs), "nothing was written");
        same(new Draft(result.file().orElseThrow(), scene.level.registryAccess()).pools().getFirst().entries(false).getFirst().price(), 30, "their file comes along");
        draft.replaces(result.file().orElseThrow().base());
        saved(bot, draft);
        same("" + TraderFiles.file(ResourceLocation.parse("minecraft:farmer")).entries().values().iterator().next().price(), "5", "overwritten on purpose");
        check(Files.all().entrySet().stream().anyMatch(file -> file.getKey().startsWith("backup/minecraft_farmer/") && file.getValue().equals(theirs)), "theirs was kept: " + Files.all().keySet());

        // The file disappears, or one appears that was not there.
        draft = draft(scene, bot);
        entry(draft, 1, 0).setPrice(6);
        Files.delete();
        same(save(bot, draft).kind(), Kind.CHANGED, "the file is gone");
        TraderFiles.apply(scene.level.getServer());
        draft = draft(scene, bot);
        entry(draft, 1, 0).setPrice(6);
        Files.write("other_name.json", theirs);
        same(save(bot, draft).kind(), Kind.CHANGED, "a new file");
        same(bot.editor(Action.RESTORE, draft.base()).kind(), Kind.CHANGED, "restoring asks too");
        same(Files.all(), Map.of("traders/other_name.json", theirs), "files");
    }

    private static void twoEditors(Scene scene) {
        Bot first = editor(scene, "farmer", String.format(FILE, String.format(BREAD, 1)));
        Bot second = scene.bot();
        second.player().setGameMode(GameType.CREATIVE);
        scene.villager("minecraft:farmer", 1, null);
        scene.open(second);
        Draft one = draft(scene, first), two = draft(scene, second);
        entry(one, 1, 0).setPrice(3);
        entry(two, 1, 0).setPrice(4);
        saved(first, one);
        Result late = save(second, two);
        same(late.kind(), Kind.CHANGED, "the second one is asked");
        same("" + second.offers().getFirst().getCostA(), "3 minecraft:emerald", "the first price counts");
        two.replaces(late.file().orElseThrow().base());
        saved(second, two);
        same("" + first.offers().getFirst().getCostA(), "4 minecraft:emerald", "then the second");
    }

    private static void dataPack(Scene scene) {
        var server = scene.level.getServer();
        Path pack = server.getWorldPath(LevelResource.DATAPACK_DIR).resolve("editor_test");
        List<String> usual = List.copyOf(server.getPackRepository().getSelectedIds());
        String file = String.format(FILE, String.format(BREAD, 11)).replace('\'', '"');
        try {
            Path target = pack.resolve("data/mypack/tradescope/traders/farmer.json");
            java.nio.file.Files.createDirectories(target.getParent());
            java.nio.file.Files.writeString(target, file);
            java.nio.file.Files.writeString(pack.resolve("pack.mcmeta"), "{ \"pack\": { \"pack_format\": 48, \"description\": \"test\" } }");
            server.getPackRepository().reload();
            List<String> all = new ArrayList<>(usual);
            all.add("file/editor_test");
            server.reloadResources(all).join();
            Bot bot = editor(scene);
            EditorFile opened = open(bot);
            check(opened.dataPack() && opened.source().equals("data/mypack/tradescope/traders/farmer.json"), "source: " + opened.source());
            Draft draft = new Draft(opened, scene.level.registryAccess());
            same(entry(draft, 1, 0).price(), 11, "price of the data pack");
            entry(draft, 1, 0).setPrice(12);
            Result result = save(bot, draft);
            same(result.kind() + " " + key(result), "SAVED tradescope.editor.answer.copied", "says that it was copied");
            same(Files.all().keySet(), java.util.Set.of(NAME), "files");
            same(java.nio.file.Files.readString(target), file, "the data pack stays as it is");
            same("" + bot.offers().getFirst().getCostA(), "12 minecraft:emerald", "the copy counts");
            check(!result.file().orElseThrow().dataPack(), "from now on it is a usual file");
            draft = new Draft(result.file().orElseThrow(), scene.level.registryAccess());
            entry(draft, 1, 0).setPrice(13);
            same(key(save(bot, draft)), "", "says it only once");
            same(bot.editor(Action.RESTORE, open(bot).base()).kind(), Kind.RESTORED, "restore");
            same(entry(draft(scene, bot), 1, 0).price(), 11, "the data pack counts again");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            try (var files = java.nio.file.Files.walk(pack)) {
                for (Path path : files.sorted(java.util.Comparator.reverseOrder()).toList()) java.nio.file.Files.delete(path);
            } catch (IOException e) {
                TestMod.LOG.error("Cannot clean up {}", pack, e);
            }
            server.getPackRepository().reload();
            server.reloadResources(usual).join();
        }
    }

    // ---------------------------------------------------------------- broken files and copies

    private static void unreadable(Scene scene) {
        for (String[] broken : new String[][] {{"minecraft_farmer", "{ 'trader': 'minecraft:farmer', 'levels': { '1': "}, {"my_farmer", "{ 'trader' : 'minecraft:farmer', 'levels': { '1': { 'sells': [ { 'item': 'minecraft:bread' 'price': 1 } ] } } }"},
            {"minecraft_farmer", "nonsense"}, {"minecraft_farmer", "[1, 2]"}, {"farmer", "{ 'trader': 'farmer', 'levels': 5 }"}, {"farmer", "{ 'trader': 'minecraft:farmer', 'levels': { '1': { 'sells': [ { 'item': 'minecraft:braed', 'price': 1 } ] } } }"}}) {
            Files.use(scene, broken);
            Bot bot = scene.bot();
            bot.player().setGameMode(GameType.CREATIVE);
            scene.villager("minecraft:farmer", 1, null);
            scene.open(bot);
            EditorFile file = open(bot);
            String name = "traders/" + broken[0] + ".json", content = Files.all().get(name);
            check(file.broken().isPresent() && file.source().equals("config/tradescope/" + name), broken[1] + ": the editor says what is wrong: " + file.source() + " " + file.broken());
            Draft draft = new Draft(file, scene.level.registryAccess());
            check(!draft.pools().get(1).entries(false).isEmpty(), "there is something to see");
            for (DraftEntry entry : List.copyOf(draft.pools().getFirst().entries(false))) if (entry.kind() == DraftEntry.Kind.BROKEN) draft.pools().getFirst().remove(entry);
            draft.pools().getFirst().add(false, new ItemStack(Items.CAKE)).setPrice(3);
            same(save(bot, draft).kind(), Kind.BROKEN, "asks before " + broken[1] + " is replaced");
            same(Files.all(), Map.of(name, content), "nothing was written");
            same(bot.save(draft.base(), true, draft.write().toString()).kind(), Kind.SAVED, "with a yes");
            Map<String, String> after = Files.all();
            check(after.size() == 2 && after.entrySet().stream().anyMatch(one -> one.getKey().startsWith("backup/") && one.getValue().equals(content)), "the broken file was kept: " + after.keySet());
            check(!open(bot).broken().isPresent() && !after.get(name).equals(content), "repaired: " + open(bot).broken());
            scene.step("close", bot::close);
            scene.removeMerchants();
        }
        // A broken file for somebody else has nothing to do with it, but its name is taken.
        Files.use(scene, "minecraft_farmer", "{ 'trader': 'minecraft:cleric', 'levels': { '1': { 'sells': [ { 'item': 'minecraft:stick', 'price': 1 } ] } } }");
        Bot bot = scene.bot();
        bot.player().setGameMode(GameType.CREATIVE);
        scene.villager("minecraft:farmer", 1, null);
        scene.open(bot);
        Draft draft = draft(scene, bot);
        draft.pools().getFirst().add(false, new ItemStack(Items.CAKE)).setPrice(3);
        saved(bot, draft);
        same(Files.all().keySet().toString(), "[traders/minecraft_farmer.json, traders/minecraft_farmer_2.json]", "the other file stays");
        check(Files.all().get(NAME).contains("cleric"), "and has the same content");
    }

    private static void backups(Scene scene) {
        Bot bot = editor(scene, "farmer", String.format(FILE, String.format(BREAD, 1)));
        for (int i = 2; i <= 14; i++) {
            Draft draft = draft(scene, bot);
            entry(draft, 1, 0).setPrice(i);
            saved(bot, draft);
        }
        List<String> copies = Files.all().entrySet().stream().filter(file -> file.getKey().startsWith("backup/minecraft_farmer/")).map(file -> file.getValue().replaceAll("(?s).*\"price\": (\\d+).*", "$1")).toList();
        same(copies.toString(), "[4, 5, 6, 7, 8, 9, 10, 11, 12, 13]", "the last ten copies");
        same(TraderFiles.apply(scene.level.getServer()).problems(), List.of(), "copies are not read");
        Draft draft = draft(scene, bot);
        same(save(bot, draft).kind(), Kind.SAVED, "without a change");
        same(Files.all().size(), 11, "no copy without a change");
    }

    private static void restore(Scene scene) {
        Bot bot = editor(scene, "a", String.format(FILE, String.format(BREAD, 5)), "cleric", "{ 'trader': 'minecraft:cleric', 'levels': { '1': { 'sells': [ { 'item': 'minecraft:stick', 'price': 1 } ] } } }");
        Files.write("b.json", String.format(FILE, String.format(BREAD, 6))); // a second one that would count next
        String base = open(bot).base();
        Result result = bot.editor(Action.RESTORE, base);
        same(result.kind() + " " + result.rollNeeded(), "RESTORED true", "restored");
        same(Files.all().keySet().stream().filter(name -> name.startsWith("traders/")).toList(), List.of("traders/cleric.json"), "only the files of this trader are gone");
        same(Files.all().keySet().stream().filter(name -> name.startsWith("backup/")).count(), 2L, "both were kept");
        check(TraderFiles.file(ResourceLocation.parse("minecraft:farmer")) == null, "no file any more");
        same(result.file().orElseThrow().source(), "", "the editor shows the normal offers");
        same(bot.editor(Action.ROLL, "").kind(), Kind.ROLLED, "rolled");
        check(bot.offers().size() == 2 && bot.offers().stream().allMatch(offer -> OfferMark.of(offer) == null), "normal offers");
    }

    // ---------------------------------------------------------------- rolling and trading

    private static void roll(Scene scene) {
        FileTests.usualFeatures(scene, () -> {
            Files.use(scene);
            Bot bot = scene.bot(), customer = scene.bot();
            Scene.stock(customer);
            bot.player().setGameMode(GameType.CREATIVE);
            Villager villager = scene.villager("minecraft:farmer", 1, null);
            villager.setVillagerXp(80);
            villager.setVillagerData(villager.getVillagerData().setLevel(3));
            villager.getOffers().getFirst().increaseUses();
            scene.open(bot);
            Draft draft = draft(scene, bot);
            draft.pools().get(2).add(false, new ItemStack(Items.DIAMOND)).setPrice(9);
            draft.pools().get(2).setPick(Side.BOTH, new int[] {99, 99});
            Result result = save(bot, draft);
            same(result.kind() + " " + result.rollNeeded(), "SAVED true", "the editor offers a roll");
            check(villager.getOffers().stream().noneMatch(offer -> offer.getResult().is(Items.DIAMOND)), "not there without it");
            int updates = bot.client.updates;
            scene.step("roll", () -> same(bot.editor(Action.ROLL, "").kind(), Kind.ROLLED, "rolled"));
            int third = draft.pools().get(2).entries(false).size() + draft.pools().get(2).entries(true).size();
            same(villager.getOffers().size(), 2 + 2 + third, "offers of all three levels");
            same(villager.getVillagerData().getLevel() + " " + villager.getVillagerXp(), "3 80", "level and experience");
            check(villager.getOffers().stream().allMatch(offer -> offer.getUses() == 0), "full stock");
            check(villager.getOffers().stream().anyMatch(offer -> offer.getResult().is(Items.DIAMOND)), "the new goods are there");
            check(bot.client.updates > updates && bot.client.state.offers().size() == villager.getOffers().size(), "the window has them");
            // The villager is a usual one afterwards: it can be traded with and learns the next level.
            scene.step("close", bot::close);
            customer.set(1, new ItemStack(Items.EMERALD, 64)).set(12, new ItemStack(Items.EMERALD_BLOCK, 64));
            customer.tick();
            scene.open(customer);
            int diamond = java.util.stream.IntStream.range(0, villager.getOffers().size()).filter(i -> villager.getOffers().get(i).getResult().is(Items.DIAMOND)).findFirst().orElseThrow();
            scene.trade("buy", customer, TradeReason.OK, Deals.line(customer, diamond, 1));
            same(customer.reroll(), TradeReason.REROLL_HAS_EXPERIENCE, "players still cannot roll");
            scene.step("close", customer::close);
            int before = villager.getOffers().size();
            Mods.call(villager, "increaseMerchantCareer");
            check(villager.getVillagerData().getLevel() == 4 && villager.getOffers().size() > before, "next level");
        });
    }

    private static void rollWandering(Scene scene) {
        FileTests.usualFeatures(scene, () -> {
            Files.use(scene);
            Bot bot = scene.bot();
            bot.player().setGameMode(GameType.CREATIVE);
            var trader = (net.minecraft.world.entity.npc.WanderingTrader) scene.mob("minecraft:wandering_trader");
            scene.open(bot);
            Draft draft = draft(scene, bot);
            same(draft.pools().stream().map(DraftPool::name).toList(), List.of("common", "rare"), "groups");
            check(!draft.hasLevels(), "no levels");
            draft.pools().get(1).add(false, new ItemStack(Items.ELYTRA)).setPrice(60);
            draft.pools().get(1).setPick(Side.BOTH, new int[] {99, 99});
            Result result = save(bot, draft);
            same(result.kind() + " " + result.rollNeeded(), "SAVED true", "saved");
            same(bot.editor(Action.ROLL, "").kind(), Kind.ROLLED, "rolled");
            int rare = draft.pools().get(1).entries(false).size();
            check(trader.getOffers().size() == 5 + rare && trader.getOffers().stream().anyMatch(offer -> offer.getResult().is(Items.ELYTRA)), "offers: " + trader.getOffers().size());
            Draft again = draft(scene, bot);
            check(!again.isChanged() && again.pools().size() == 2, "opened again");
            // sells and buys right in the file
            Files.use(scene, "w", "{ 'trader': 'minecraft:wandering_trader', 'later': 1, 'pick_sells': 1, 'sells': [ { 'item': 'minecraft:stick', 'price': 1 }, { 'item': 'minecraft:apple', 'price': 1 } ] }");
            again = draft(scene, bot);
            same(again.pools().size(), 1, "one group without a name");
            again.pools().getFirst().entries(false).getFirst().setPrice(4);
            saved(bot, again);
            same(json(Files.all().get("traders/w.json")), json("{ 'trader': 'minecraft:wandering_trader', 'later': 1, 'pick_sells': 1, 'sells': [ { 'item': 'minecraft:stick', 'price': 4 }, { 'item': 'minecraft:apple', 'price': 1 } ] }"), "written");
        });
    }

    /** No old price is ever booked, whatever the other player had on the table or in the vanilla slots. */
    private static void otherIsTrading(Scene scene) {
        Bot bot = editor(scene, "farmer", String.format(FILE, String.format(BREAD, 1) + ", { 'item': 'minecraft:cake', 'price': 2 }"));
        Bot customer = scene.bot();
        Scene.stock(customer);
        Villager other = scene.villager("minecraft:farmer", 1, null);
        scene.open(customer);
        TradeRequest table = customer.request(List.of(Deals.line(customer, 0, 2)));
        scene.step("result in the vanilla slot", () -> {
            customer.selectOffer(0);
        });
        Draft draft = draft(scene, bot);
        entry(draft, 1, 0).setPrice(4);
        scene.step("save", () -> {
            Result result = save(bot, draft);
            same(result.kind() + " " + result.rollNeeded(), "SAVED false", "a new price needs no roll");
        });
        same("" + customer.client.vanilla.getFirst().getCostA() + customer.client.state.offers().getFirst().getCostA(), "4 minecraft:emerald4 minecraft:emerald", "both windows show the new price");
        same(scene.trade("the old table", customer, table), TradeReason.OFFERS_CHANGED, "the old price is refused");
        scene.step("take the result", () -> customer.click(2, 0, net.minecraft.world.inventory.ClickType.QUICK_MOVE));
        scene.trade("the new price", customer, TradeReason.OK, Deals.line(customer, 0, 1));
        // The entry is taken out, and the file goes: what was rolled stays, at the last price.
        Draft without = draft(scene, bot);
        without.pools().getFirst().remove(entry(without, 1, 0));
        scene.step("save", () -> same(save(bot, without).rollNeeded(), true, "now a roll is needed"));
        same("" + other.getOffers().getFirst().getCostA(), "4 minecraft:emerald", "the offer that was rolled stays");
        scene.trade("still for sale", customer, TradeReason.OK, Deals.line(customer, 0, 1));
        scene.step("restore", () -> same(bot.editor(Action.RESTORE, open(bot).base()).kind(), Kind.RESTORED, "restored"));
        scene.trade("still for sale", customer, TradeReason.OK, Deals.line(customer, 0, 1));
    }

    /** Whatever the editor does, items stay where they are, also what lies in the vanilla slots and at the cursor. */
    private static void inventory(Scene scene) {
        Bot bot = editor(scene, "farmer", String.format(FILE, String.format(BREAD, 1)));
        Scene.stock(bot);
        bot.tick();
        scene.step("emeralds in the vanilla slot", () -> bot.click(5, 0, net.minecraft.world.inventory.ClickType.PICKUP));
        String before = items(bot);
        for (int i = 2; i < 6; i++) {
            int price = i;
            scene.step("open", () -> open(bot));
            Draft draft = draft(scene, bot);
            entry(draft, 1, 0).setPrice(price);
            draft.pools().getFirst().add(false, bot.item(15)).setPrice(1);
            draft.pools().getFirst().add(true, bot.item(12)).setPrice(1);
            scene.step("save", () -> saved(bot, draft));
            scene.step("roll", () -> bot.editor(Action.ROLL, ""));
            same(items(bot), before, "items");
        }
        scene.step("other game mode", () -> bot.player().setGameMode(GameType.SURVIVAL));
        scene.step("refused", () -> refused(bot.save("", true, "{}"), "editor.answer.not_creative"));
        scene.step("creative again", () -> bot.player().setGameMode(GameType.CREATIVE));
        scene.step("save and close in one tick", () -> {
            Draft draft = draft(scene, bot);
            entry(draft, 1, 0).setPrice(60);
            EditorDraft.of(bot.containerId(), draft.base(), false, draft.write().toString()).forEach(bot::send);
            bot.close();
        });
        same("" + TraderFiles.file(ResourceLocation.parse("minecraft:farmer")).pools().get("1").sells().getFirst().price(), "60", "saved before the window was closed");
        scene.step("restore and leave the game", () -> {
            scene.open(bot);
            bot.editor(Action.RESTORE, open(bot).base());
            bot.disconnect();
            bot.join();
        });
    }

    private static String items(Bot bot) {
        StringBuilder text = new StringBuilder("" + bot.player().containerMenu.getCarried());
        for (int i = 0; i < 41; i++) text.append(' ').append(bot.item(i));
        return text.toString();
    }
}
