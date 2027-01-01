package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.fail;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.mystery.Find;
import com.drehverschluss.tradescope.mystery.Find.BookLuck;
import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.mystery.MysteryDice;
import com.drehverschluss.tradescope.mystery.MysteryFiles;
import com.drehverschluss.tradescope.mystery.MysteryGoods;
import com.drehverschluss.tradescope.mystery.MysteryGoods.Content;
import com.drehverschluss.tradescope.mystery.Odds;
import com.drehverschluss.tradescope.mystery.Pot;
import com.drehverschluss.tradescope.mystery.Reveals;
import com.drehverschluss.tradescope.mystery.Thing;
import com.drehverschluss.tradescope.network.MysteryNews;
import com.drehverschluss.tradescope.network.MysteryRevealed;
import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trade.SlotUse;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagNetworkSerialization;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.inventory.SmithingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.GameType;

/** Mystery goods: what comes out, that it comes exactly once, that nobody finds out before, and that no money can be made with them. */
final class MysteryTests {
    static final List<String> KINDS = List.of("weapon", "ranged", "armor", "tool", "book");
    /** Mods that have a say, see MysteryModsTests for what is different with them. */
    static final boolean RARITY = net.neoforged.fml.ModList.get().isLoaded("raritycore"), AFFIXES = net.neoforged.fml.ModList.get().isLoaded("apotheosis");

    /** Is there anything of the RPG Series in the goods? */
    static boolean isRpg() {
        return MysteryFiles.templates().keySet().stream().anyMatch(id -> id.toString().equals("tradescope:one_handed"));
    }

    /** All five kinds at a cleric. */
    static final String ALL = "{'trader':'minecraft:cleric','levels':{'1':{'sells':[" + KINDS.stream().map(kind -> "{'mystery':'tradescope:" + kind + "'}").collect(Collectors.joining(",")) + "],'buys':[]}}}";
    private static final int ROLLS = Integer.getInteger("tradescope.rolls", 100_000), BOOKS = Integer.getInteger("tradescope.books", 1_000_000);

    private MysteryTests() {}

    static void register() {
        add("mystery1_what_is_in_them", MysteryTests::contents);
        for (String kind : KINDS) add("mystery2_chances_" + kind, scene -> chances(scene, kind));
        add("mystery3_books_that_go_together", MysteryTests::greatBooks);
        add("mystery4_opened_in_its_slot", MysteryTests::opened);
        add("mystery4_stays_closed", MysteryTests::staysClosed);
        TestList.addWith("sophisticatedbackpacks", "mystery4_backpack", with(MysteryTests::backpack));
        add("mystery5_bought", MysteryTests::bought);
        add("mystery5_no_room", MysteryTests::noRoom);
        add("mystery6_window_of_the_game", MysteryTests::vanillaWindow);
        add("mystery7_same_price_for_everybody", MysteryTests::price);
        add("mystery7_limit_for_a_day", MysteryTests::limit);
        TestList.addWith("reliquified_artifacts", "mystery7_hat", with(MysteryTests::hat));
        add("mystery7_nobody_doubles_them", MysteryTests::doubled);
        add("mystery8_no_trader_buys_it", MysteryTests::refused);
        TestList.addWith("goblintraders", "mystery8_goblins", with(MysteryTests::goblins));
        add("mystery8_players_buy_it", MysteryTests::players);
        add("mystery9_crash", MysteryTests::crash);
        add("mystery9_every_dice_is_another_one", scene -> dice());
        add("mystery10_mark_stays", MysteryTests::mark);
        add("mystery11_nothing_left", MysteryTests::nothingLeft);
        add("mystery12_loot_tables", MysteryTests::lootTables);
        add("mystery13_secret", MysteryTests::secret);
        add("mystery14_news", MysteryTests::news);
        add("mystery15_commands", MysteryTests::commands);
        add("mystery16_files", MysteryTests::files);
        TestList.addWith("easy_villagers", "mystery17_auto_trader", with(MysteryTests::autoTrader));
        TestList.addWith("easy_villagers", "mystery17_auto_trader_for_a_long_time", with(MysteryTests::machine));
        add("mystery18_random", scene -> random(scene, false));
        add("mystery18_random_with_the_preset", scene -> random(scene, true));
        add("mystery19_examples_of_the_docs", MysteryTests::docs);
        add("mystery42_nothing_the_game_does_not_know", MysteryTests::withoutTheMod);
        add("mystery42_data_of_other_mods_stays", MysteryTests::otherData);
        add("mystery42_mark_from_before", MysteryTests::oldMark);
        add("mystery42_never_an_ordinary_item", MysteryTests::neverOrdinary);
    }

    private static Consumer<Scene> with(Consumer<Scene> test) {
        return scene -> {
            try {
                Reveals.clear();
                test.accept(scene);
            } finally {
                ServerConfig.MYSTERY_NEWS.set(true);
                Files.clear(scene);
                own(scene, Map.of());
            }
        };
    }

    private static void add(String name, Consumer<Scene> test) {
        TestList.add(name, with(test));
    }

    // ---------------------------------------------------------------- helpers

    static MysteryGoods goods(String kind) {
        return MysteryFiles.find("tradescope:" + kind);
    }

    static ItemStack closed(String kind) {
        return goods(kind).closed("tradescope:" + kind, List.of());
    }

    private static ItemStack paid(String kind, int emeralds) {
        return goods(kind).closed("tradescope:" + kind, List.of(Thing.of(new ItemStack(Items.EMERALD, emeralds))));
    }

    /** Changes a file without telling the game. */
    static void write(String name, String text) {
        try {
            java.nio.file.Files.createDirectories(Files.folder().resolve(name).getParent());
            java.nio.file.Files.writeString(Files.folder().resolve(name), text);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** Templates and chances in the config folder, by their path below config/tradescope. Everything is read again. */
    static List<String> own(Scene scene, Map<String, String> files) {
        MinecraftServer server = scene.level.getServer();
        for (String old : Files.all().keySet()) if (old.startsWith("mystery")) try {
            java.nio.file.Files.delete(Files.folder().resolve(old));
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        files.forEach((name, text) -> {
            try {
                java.nio.file.Files.createDirectories(Files.folder().resolve(name).getParent());
                java.nio.file.Files.writeString(Files.folder().resolve(name), text.replace('\'', '"'));
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        });
        List<String> problems = MysteryFiles.apply(server);
        com.drehverschluss.tradescope.trader.TraderFiles.apply(server);
        return problems;
    }

    static boolean isLucky(ItemStack stack) {
        return Mystery.isLucky(stack);
    }

    /** What the end of a tick does. Exactly the closed items in the inventory change, each into one item in the same slot. */
    static List<ItemStack> open(String what, Bot bot) {
        Inventory inventory = bot.player().getInventory();
        bot.player().containerMenu.broadcastChanges();
        bot.read();
        List<ItemStack> before = new ArrayList<>(), found = new ArrayList<>();
        for (int i = 0; i < inventory.getContainerSize(); i++) before.add(inventory.getItem(i).copy());
        Reveals.tick(bot.player());
        for (int i = 0; i < before.size(); i++) {
            ItemStack now = inventory.getItem(i);
            if (ItemStack.matches(before.get(i), now)) continue;
            check(Mystery.isMystery(before.get(i)), what + ": slot " + i + " was " + before.get(i) + " and is " + now);
            check(!now.isEmpty() && isLucky(now) && !Mystery.isMystery(now) && !now.is(Items.MACE) && !now.is(Items.ELYTRA), what + ": found " + now);
            found.add(now);
        }
        bot.read();
        String ghost = bot.client.difference(bot.player());
        if (ghost != null) fail(what + ": the client shows something else: " + ghost);
        return found;
    }

    private static long closedOnes(Bot bot) {
        Inventory inventory = bot.player().getInventory();
        return java.util.stream.IntStream.range(0, inventory.getContainerSize()).filter(i -> Mystery.isMystery(inventory.getItem(i))).count();
    }

    static Bot rich(Scene scene) {
        Bot bot = scene.bot();
        bot.player().getInventory().clearContent();
        for (int i = 9; i < 12; i++) bot.set(i, new ItemStack(Items.EMERALD, 64));
        return bot;
    }

    private static Villager cleric(Scene scene, String... files) {
        if (files.length == 0) Files.use(scene, "cleric", ALL);
        else Files.use(scene, files);
        Villager villager = scene.villager("minecraft:cleric", 1, null);
        villager.getOffers();
        return villager;
    }

    private static MerchantOffer offer(Villager villager, String kind) {
        return villager.getOffers().stream().filter(one -> one.getResult().get(Mystery.DATA) != null && one.getResult().get(Mystery.DATA).goods().equals("tradescope:" + kind)).findFirst().orElseThrow();
    }

    // ---------------------------------------------------------------- what is in them

    private static void contents(Scene scene) {
        Map<String, Integer> prices = Map.of("weapon", 12, "ranged", 8, "armor", 14, "tool", 10, "book", 15);
        for (String kind : KINDS) {
            MysteryGoods goods = goods(kind);
            same(goods.price(), prices.get(kind), kind + ": price");
            same(goods.limit(), 3, kind + ": stock");
            check(!goods.isEmpty(), kind + " is empty");
            if (!(goods.content() instanceof Content.Items items) || RARITY || isRpg()) continue;
            Map<Integer, String> tiers = new TreeMap<>();
            items.pot().tiers().forEach((tier, choices) -> tiers.put(tier, choices.stream().map(one -> BuiltInRegistries.ITEM.getKey(one.thing().item().value()).getPath()).sorted().collect(Collectors.joining(" "))));
            TestMod.LOG.info("[INFO] {}: {}", kind, tiers);
            String all = String.join(" ", tiers.values());
            check(!all.matches(".*(wooden|golden|leather|mace|elytra|turtle).*"), kind + ": " + all);
            same(tiers.keySet().toString(), kind.equals("ranged") ? "[2, 5]" : "[2, 3, 4, 5]", kind + ": tiers");
            for (int tier = 3; tier < 6; tier++) if (tiers.containsKey(tier) && !kind.equals("ranged")) check(tiers.get(tier).matches("((" + List.of("iron", "diamond", "netherite").get(tier - 3) + ")_\\w+ ?)+"), kind + ", tier " + tier + ": " + tiers.get(tier));
        }
        if (!RARITY && !isRpg()) same(((Content.Items) goods("ranged").content()).pot().tiers().get(5).size(), 1, "only the trident");
        same(((Content.Book) goods("book").content()).enchantments().size(), 39 + (int) ((Content.Book) goods("book").content()).enchantments().stream().filter(one -> !one.getRegisteredName().startsWith("minecraft:")).count(), "enchantments of the game");
    }

    /** What really comes out, beside what is set. Five standard deviations are far more than chance ever does. */
    static void near(String what, long times, Fraction share, long all) {
        double wanted = (double) share.numerator() / share.denominator(), sigma = Math.sqrt(all * wanted * (1 - wanted));
        TestMod.LOG.info("[INFO] {}: {} of {} = {} %, set to {}", what, times, all, String.format(java.util.Locale.ROOT, "%.3f", 100.0 * times / all), Odds.text(share).getString());
        check(Math.abs(times - all * wanted) <= 5 * sigma + 1e-9, what + ": " + times + " of " + all + ", expected " + all * wanted);
    }

    private static void chances(Scene scene, String kind) {
        MysteryGoods goods = goods(kind);
        RandomSource random = MysteryDice.of(4711, new java.util.UUID(0, 1), kind, 0);
        Map<Integer, Integer> tiers = new TreeMap<>();
        int[] books = new int[4];
        int enchanted = 0;
        for (int i = 0; i < ROLLS; i++) {
            Find find = MysteryDice.open(goods, random, scene.level, null);
            ItemStack stack = find.stack();
            check(isLucky(stack) && stack.getCount() == 1 && !stack.isDamaged(), "found " + stack);
            if (kind.equals("book")) {
                check(stack.is(Items.ENCHANTED_BOOK), "found " + stack);
                ItemEnchantments all = stack.get(DataComponents.STORED_ENCHANTMENTS);
                books[all.size()]++;
                for (var one : all.entrySet()) check(one.getIntValue() >= 1 && one.getIntValue() <= one.getKey().value().getMaxLevel(), "level of " + stack);
                if (i < 20 || all.size() > 1 && i < 80) TestMod.LOG.info("[INFO] book {}: {}", i + 1, all.entrySet().stream().map(one -> Enchantment.getFullname(one.getKey(), one.getIntValue()).getString()).collect(Collectors.joining(", ")));
                continue;
            }
            tiers.merge(find.tier(), 1, Integer::sum);
            check(((Content.Items) goods.content()).pot().tiers().get(find.tier()).stream().anyMatch(one -> stack.is(one.thing().item())), "not of this kind: " + stack);
            if (AFFIXES ? find.affixes() : stack.isEnchanted()) enchanted++;
            check(!AFFIXES || !find.affixes() || !(stack.getItem() instanceof net.minecraft.world.item.HoeItem), "Apotheosis has nothing for a hoe: " + stack);
            for (Holder<Enchantment> one : stack.getEnchantments().keySet()) check(!one.is(net.minecraft.tags.EnchantmentTags.CURSE), "a curse on " + stack);
        }
        if (kind.equals("book")) {
            near("book with 3", books[3], new Fraction(3, 100), ROLLS);
            near("book with 2", books[2], new Fraction(12, 100), ROLLS);
            near("book with 1", books[1], new Fraction(85, 100), ROLLS);
            return;
        }
        Map<Integer, Fraction> shares = ((Content.Items) goods.content()).pot().shares(goods.odds());
        if (!RARITY && !isRpg()) same(shares.get(5), new Fraction(1, 1000), "the best tier is exactly 1 of 1000");
        same(shares.values().stream().reduce(Fraction.ZERO, Fraction::plus), Fraction.of(1), "all together");
        if (!kind.equals("ranged") && !RARITY && !isRpg()) same(shares.toString(), "{2=469/1000, 3=9/20, 4=2/25, 5=1/1000}", "chances");
        shares.forEach((tier, share) -> near(kind + ", tier " + tier, tiers.getOrDefault(tier, 0), share, ROLLS));
        // One of the four tools on every level is a hoe. It comes without affixes, and nothing is drawn again because of that.
        if (!isRpg()) near(kind + (AFFIXES ? ", affixes" : ", enchanted"), enchanted, !AFFIXES ? new Fraction(1, 2) : kind.equals("tool") ? new Fraction(225, 1000) : new Fraction(30, 100), ROLLS);
    }

    /** Without making any item. What goes together is worked out once more here, for every three of them. */
    private static void greatBooks(Scene scene) {
        MysteryGoods goods = goods("book");
        List<Holder<Enchantment>> all = ((Content.Book) goods.content()).enchantments();
        int n = all.size();
        boolean[][][] together = new boolean[n][n][n];
        for (int a = 0; a < n; a++) for (int b = 0; b < a; b++) for (int c = 0; c < b; c++) {
            List<Holder<Enchantment>> three = List.of(all.get(a), all.get(b), all.get(c));
            boolean fits = three.stream().noneMatch(one -> one.is(net.minecraft.tags.EnchantmentTags.CURSE)) && EnchantmentHelper.isEnchantmentCompatible(List.of(three.get(0)), three.get(1)) && EnchantmentHelper.isEnchantmentCompatible(three.subList(0, 2), three.get(2))
                && BuiltInRegistries.ITEM.stream().map(ItemStack::new).anyMatch(stack -> !stack.isEmpty() && three.stream().allMatch(one -> one.value().isSupportedItem(stack)));
            same(MysteryDice.goTogether(three), fits, "do they go together: " + three);
            together[a][b][c] = fits;
        }
        RandomSource random = MysteryDice.of(815, new java.util.UUID(0, 2), "books", 0);
        long matching = 0, perfect = 0, three = 0;
        for (int i = 0; i < BOOKS; i++) {
            int[] book = MysteryDice.drawBook(all, goods.odds(), random);
            if (book.length < 6) continue;
            three++;
            int a = Math.max(book[0], Math.max(book[2], book[4])), c = Math.min(book[0], Math.min(book[2], book[4])), b = book[0] + book[2] + book[4] - a - c;
            check(a != b && b != c, "the same one twice");
            if (!together[a][b][c]) continue;
            matching++;
            if (book[1] == all.get(book[0]).value().getMaxLevel() && book[3] == all.get(book[2]).value().getMaxLevel() && book[5] == all.get(book[4]).value().getMaxLevel()) perfect++;
        }
        TestMod.LOG.info("[INFO] {} books: {} with three, {} go together = 1 of {}, {} perfect = 1 of {}", BOOKS, three, matching, matching == 0 ? 0 : BOOKS / matching, perfect, perfect == 0 ? 0 : BOOKS / perfect);
        check(matching > 0 && perfect > 0 && perfect < matching, "great books");
        // And what a finished book says about itself.
        ItemEnchantments.Mutable own = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        var registry = scene.level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
        for (var one : Map.of(Enchantments.SHARPNESS, 5, Enchantments.UNBREAKING, 3, Enchantments.LOOTING, 2).entrySet()) own.set(registry.getHolderOrThrow(one.getKey()), one.getValue());
        same(luck(own), BookLuck.MATCHING, "one of them could be higher");
        own.set(registry.getHolderOrThrow(Enchantments.LOOTING), 3);
        same(luck(own), BookLuck.PERFECT, "all of them on the highest level");
        own.set(registry.getHolderOrThrow(Enchantments.LOOTING), 0);
        own.set(registry.getHolderOrThrow(Enchantments.SMITE), 5);
        same(luck(own), BookLuck.THREE, "two that exclude each other");
    }

    private static Object luck(ItemEnchantments.Mutable own) {
        return Mods.call(MysteryDice.class, "luck", own.toImmutable());
    }

    // ---------------------------------------------------------------- opening

    private static void opened(Scene scene) {
        Bot bot = scene.bot();
        bot.player().getInventory().clearContent();
        List<MysteryRevealed> lights = new ArrayList<>();
        bot.wire = packet -> { if (packet instanceof ClientboundCustomPayloadPacket payload && payload.payload() instanceof MysteryRevealed now) lights.add(now); };
        if (RARITY) { // right after the start it may say something new about the items, then everybody waits for one tick
            bot.set(0, closed("weapon"));
            for (int i = 0; i < 3; i++) Reveals.tick(bot.player());
            bot.set(0, ItemStack.EMPTY);
            bot.read();
            lights.clear();
        }
        for (int slot : new int[] {0, 8, 9, 35, Inventory.SLOT_OFFHAND}) {
            bot.player().getInventory().setItem(slot, closed("weapon"));
            same(open("slot " + slot, bot).size(), 1, "opened in slot " + slot);
            check(isLucky(bot.item(slot)), "it lies in slot " + slot);
            same(lights.getLast().items().getFirst().slot(), slot, "the light is in the same slot");
            same(open("again", bot).size(), 0, "nothing happens a second time");
        }
        same(lights.size(), 5, "messages");
        // Full to the brim: every one stays in its place.
        for (int i = 0; i < 36; i++) bot.set(i, closed(KINDS.get(i % KINDS.size())));
        same(open("everything at once", bot).size(), 36, "opened at once");
        same(closedOnes(bot), 0L, "still closed");
        // A command can make several in one slot. Each needs a free one.
        bot.player().getInventory().clearContent();
        ItemStack three = closed("tool");
        three.set(DataComponents.MAX_STACK_SIZE, 16);
        three.setCount(3);
        bot.set(4, three);
        for (int i = 0; i < 6; i++) Reveals.tick(bot.player());
        int found = 0;
        for (int i = 0; i < 36; i++) if (isLucky(bot.item(i))) found++;
        same(found, 3, "out of a stack");
        same(closedOnes(bot), 0L, "nothing is left of the stack");
        bot.read();
        // From the ground, right into the inventory.
        bot.player().getInventory().clearContent();
        ItemEntity lying = new ItemEntity(scene.level, bot.player().getX(), bot.player().getY(), bot.player().getZ(), closed("armor"));
        lying.setNoPickUpDelay();
        scene.level.addFreshEntity(lying);
        lying.playerTouch(bot.player());
        same(closedOnes(bot), 1L, "picked up");
        same(open("from the ground", bot).size(), 1, "opened");
    }

    private static void staysClosed(Scene scene) {
        Bot bot = scene.bot();
        bot.player().getInventory().clearContent();
        bot.set(3, closed("weapon"));
        for (GameType mode : List.of(GameType.CREATIVE, GameType.SPECTATOR)) {
            bot.player().setGameMode(mode);
            same(open("in " + mode, bot).size(), 0, "opened in " + mode);
        }
        bot.player().setGameMode(GameType.SURVIVAL);
        bot.player().setHealth(0);
        same(open("dead", bot).size(), 0, "opened by somebody who is dead");
        bot.player().setHealth(20);
        same(open("alive again", bot).size(), 1, "opened");
        bot.player().setGameMode(GameType.ADVENTURE);
        bot.set(3, closed("weapon"));
        same(open("adventure", bot).size(), 1, "opened in adventure mode");
        bot.player().setGameMode(GameType.SURVIVAL);
        // Armor, mouse, crafting grid, bundle, shulker box, ender chest
        bot.player().getInventory().clearContent();
        bot.player().getInventory().setItem(38, closed("armor"));
        bot.player().containerMenu.setCarried(closed("weapon"));
        bot.player().inventoryMenu.getSlot(1).set(closed("tool"));
        bot.set(5, new ItemStack(Items.BUNDLE));
        bot.item(5).set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(closed("book"))));
        bot.set(6, Deals.box(closed("book")));
        bot.player().getEnderChestInventory().setItem(0, closed("ranged"));
        bot.player().containerMenu.broadcastChanges();
        same(open("everywhere else", bot).size(), 0, "opened outside of the inventory");
        check(Mystery.isMystery(bot.item(38)) && Mystery.isMystery(bot.player().containerMenu.getCarried()) && Mystery.isMystery(bot.player().inventoryMenu.getSlot(1).getItem()) && Mystery.isMystery(bot.player().getEnderChestInventory().getItem(0)), "still there");
        // Whatever comes back from the mouse and the grid is opened then.
        bot.close();
        bot.player().doCloseContainer();
        same(closedOnes(bot), 3L, "back in the inventory, and the one in the slot for armor");
        same(open("back in the inventory", bot).size(), 2, "opened after closing");
        // A machine is no player.
        ServerPlayer machine = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(scene.level);
        machine.getInventory().clearContent();
        machine.getInventory().setItem(0, closed("weapon"));
        Reveals.tick(machine);
        check(Mystery.isMystery(machine.getInventory().getItem(0)), "opened by a machine");
        machine.getInventory().clearContent();
    }

    /** Carried around in a backpack of another mod for many ticks, then taken out again. */
    private static void backpack(Scene scene) {
        Bot bot = scene.bot();
        bot.player().getInventory().clearContent();
        ItemStack backpack = new ItemStack(Mods.item("sophisticatedbackpacks:diamond_backpack"));
        bot.set(12, backpack);
        Object inside = Mods.call(Mods.call(Mods.type("net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackWrapper"), "fromStack", bot.item(12)), "getInventoryHandler");
        for (int i = 0; i < 5; i++) Mods.call(inside, "setStackInSlot", i, closed(KINDS.get(i)));
        for (int i = 0; i < 60; i++) {
            bot.player().doTick();
            Reveals.tick(bot.player());
        }
        for (int i = 0; i < 5; i++) check(Mystery.isMystery((ItemStack) Mods.call(inside, "getStackInSlot", i)), "opened in a backpack");
        for (int i = 0; i < 5; i++) {
            bot.set(20 + i, ((ItemStack) Mods.call(inside, "getStackInSlot", i)).copy());
            Mods.call(inside, "setStackInSlot", i, ItemStack.EMPTY);
        }
        same(open("taken out", bot).size(), 5, "opened");
        bot.player().getInventory().clearContent();
    }

    // ---------------------------------------------------------------- buying

    private static void bought(Scene scene) {
        Bot bot = rich(scene);
        Villager villager = cleric(scene);
        same(villager.getOffers().size(), 5, "five kinds");
        for (MerchantOffer offer : villager.getOffers()) {
            same(offer.getMaxUses(), 3, "stock");
            same(offer.getResult().get(Mystery.DATA).price().getFirst().count(), offer.getItemCostA().count(), "the item knows its price");
        }
        scene.open(bot);
        long money = 0;
        for (int i = 0; i < 5; i++) {
            int price = villager.getOffers().get(i).getItemCostA().count();
            scene.trade("one of kind " + i, bot, TradeReason.OK, Deals.line(bot, i, 1));
            same(closedOnes(bot), 1L, "closed until the end of the tick");
            same(open("kind " + i, bot).size(), 1, "opened");
            scene.trade("the other two of kind " + i, bot, TradeReason.OK, Deals.line(bot, i, 2));
            same(open("kind " + i, bot).size(), 2, "opened");
            scene.trade("more than there is", bot, TradeReason.SOLD_OUT, Deals.line(bot, i, 1));
            money += 3L * price;
        }
        same(3 * 64 - Ledger.of(bot.player()).money(), money, "paid");
        same(bot.player().getInventory().items.stream().filter(MysteryTests::isLucky).count(), 15L, "found");
        // Two at once and in the same tick: every request counts once.
        villager.restock();
        var request = bot.request(List.of(Deals.line(bot, 1, 1)));
        scene.step("a hundred times", () -> { for (int i = 0; i < 100; i++) scene.send(bot, request); });
        same(closedOnes(bot), 1L, "bought once");
        // Back to the trader: nobody takes it, closed or open.
        same(open("the last one", bot).size(), 1, "opened");
    }

    private static void noRoom(Scene scene) {
        Bot bot = rich(scene);
        cleric(scene);
        scene.open(bot);
        for (int i = 0; i < 36; i++) if (bot.item(i).isEmpty()) bot.set(i, new ItemStack(Items.COBBLESTONE, 64));
        bot.set(20, ItemStack.EMPTY).set(21, ItemStack.EMPTY);
        bot.tick();
        scene.trade("three in two slots", bot, TradeReason.INVENTORY_FULL, Deals.line(bot, 1, 3));
        scene.trade("two in two slots", bot, TradeReason.OK, Deals.line(bot, 1, 2));
        check(Mystery.isMystery(bot.item(20)) && Mystery.isMystery(bot.item(21)), "each has its own slot");
        same(open("two", bot).size(), 2, "opened");
        scene.trade("nothing is free", bot, TradeReason.INVENTORY_FULL, Deals.line(bot, 1, 1));
        // The money that goes away makes room, and that is enough.
        bot.set(9, new ItemStack(Items.EMERALD, 8)).set(10, new ItemStack(Items.COBBLESTONE, 64)).set(11, new ItemStack(Items.COBBLESTONE, 64));
        bot.tick();
        scene.trade("into the slot of the money", bot, TradeReason.OK, Deals.line(bot, 1, 1));
        same(open("one", bot).size(), 1, "opened");
    }

    private static void vanillaWindow(Scene scene) {
        Bot bot = rich(scene);
        Villager villager = cleric(scene);
        scene.open(bot);
        scene.vanillaStep("choose", () -> bot.selectOffer(1));
        scene.vanillaStep("take it", () -> bot.click(2, 0, ClickType.PICKUP));
        check(Mystery.isMystery(bot.player().containerMenu.getCarried()), "at the mouse");
        same(open("at the mouse", bot).size(), 0, "opened at the mouse");
        scene.vanillaStep("put it down", () -> bot.click(20, 0, ClickType.PICKUP));
        same(open("put down", bot).size(), 1, "opened");
        scene.vanillaStep("take the other two with shift", () -> bot.click(2, 0, ClickType.QUICK_MOVE));
        same(offer(villager, "ranged").getUses(), 3, "used");
        same(open("with shift", bot).size(), 2, "opened");
        // Bought and thrown away, swapped with a number and with F, all before the tick is over
        villager.restock();
        bot.set(7, ItemStack.EMPTY).set(8, ItemStack.EMPTY);
        bot.tick();
        scene.vanillaStep("choose", () -> bot.selectOffer(1));
        scene.vanillaStep("with a number", () -> bot.click(2, 7, ClickType.SWAP));
        check(Mystery.isMystery(bot.item(7)), "in the hotbar");
        scene.vanillaStep("thrown away", () -> { bot.player().getInventory().selected = 7; bot.drop(true); });
        same(open("thrown away", bot).size(), 0, "nothing to open");
        same(scene.ground().stream().filter(one -> Mystery.isMystery(one.getItem())).count(), 1L, "on the ground");
        scene.vanillaStep("into the other hand", () -> bot.click(2, 40, ClickType.SWAP));
        same(open("other hand", bot).size(), 1, "opened in the other hand");
        // What came out goes back into the slots for the payment: nothing is offered for it.
        villager.getOffers().add(new MerchantOffer(new net.minecraft.world.item.trading.ItemCost(Items.IRON_SWORD), new ItemStack(Items.EMERALD, 5), 10, 1, 0));
        ItemStack sword = new ItemStack(Items.IRON_SWORD);
        Mystery.mark(sword);
        bot.set(30, sword);
        bot.tick();
        scene.vanillaStep("choose", () -> bot.selectOffer(5));
        check(bot.player().containerMenu.getSlot(2).getItem().isEmpty(), "money for a lucky sword");
        bot.close();
        bot.player().doCloseContainer();
        scene.level.getEntitiesOfClass(ItemEntity.class, bot.player().getBoundingBox().inflate(8)).forEach(ItemEntity::discard);
    }

    private static void price(Scene scene) {
        Bot bot = rich(scene);
        Villager villager = cleric(scene);
        // Hero of the village, a good and a bad reputation, demand, and another mod that sets the price itself
        bot.player().addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.HERO_OF_THE_VILLAGE, 2000, 4));
        villager.getGossips().add(bot.player().getUUID(), net.minecraft.world.entity.ai.gossip.GossipType.MAJOR_POSITIVE, 100);
        for (MerchantOffer offer : villager.getOffers()) {
            offer.increaseUses();
            offer.updateDemand();
            offer.updateDemand();
            offer.setSpecialPriceDiff(-7);
            offer.addToSpecialPriceDiff(-7);
        }
        scene.open(bot);
        for (MerchantOffer offer : villager.getOffers()) {
            same(offer.getCostA().getCount(), offer.getBaseCostA().getCount(), "price");
            same(offer.getSpecialPriceDiff() + " " + offer.getDemand(), "0 0", "discount and demand");
        }
        for (MerchantOffer offer : bot.client.answers.getLast().offers()) same(offer.getCostA().getCount(), offer.getBaseCostA().getCount(), "price at the client");
        same(bot.client.answers.getLast().infos().values().stream().filter(info -> info.stopped() > 0).count(), 0L, "hints about an end of discounts");
        scene.trade("full price", bot, TradeReason.OK, Deals.line(bot, 1, 1));
        same(open("one", bot).size(), 1, "opened");
        bot.close();
        // Never on sale, whatever day it is.
        SaleTests.on(scene);
        ServerConfig.REGULAR_SALES.set(ServerConfig.Extra.ON);
        Villager master = scene.villager("minecraft:cleric", 5, new MerchantOffers());
        villager.getOffers().forEach(offer -> master.getOffers().add(offer.copy()));
        scene.open(bot);
        for (int day = 0; day < 20; day++) {
            LimitTests.sunrise(scene);
            com.drehverschluss.tradescope.sale.Sales.apply(bot.player(), master);
            for (MerchantOffer offer : master.getOffers()) check(com.drehverschluss.tradescope.sale.OfferSale.of(offer) == null, "mystery goods on sale");
        }
        bot.close();
        LimitTests.off(scene);
    }

    /** They count like any other goods, and a new price in the file does not start again. */
    private static void limit(Scene scene) {
        LimitTests.on(scene);
        try {
            Bot bot = rich(scene);
            Villager villager = cleric(scene);
            scene.open(bot);
            scene.trade("all of a day", bot, TradeReason.OK, Deals.line(bot, 1, 12));
            same(open("twelve", bot).size(), 12, "opened");
            check(!scene.trade("one more", bot, bot.request(List.of(Deals.line(bot, 1, 1)))).ok(), "more than the limit");
            Files.use(scene, "cleric", ALL.replace("{'mystery':'tradescope:ranged'}", "{'mystery':'tradescope:ranged','price':3}"));
            bot.tick();
            same(offer(villager, "ranged").getItemCostA().count(), 3, "the new price");
            check(!scene.trade("for less", bot, bot.request(List.of(Deals.line(bot, 1, 1)))).ok(), "the limit began again");
            bot.close();
        } finally {
            LimitTests.off(scene);
        }
    }

    /** Another mod hands out the same goods once more for every trade. */
    private static void doubled(Scene scene) {
        Bot bot = rich(scene);
        cleric(scene);
        scene.open(bot);
        TestMod.onTrade = event -> {
            ItemStack more = event.getMerchantOffer().getResult().copy();
            if (!event.getEntity().addItem(more)) event.getEntity().drop(more, false);
        };
        try {
            scene.trade("with a mod that doubles", bot, TradeReason.OK, Deals.line(bot, 1, 2));
            same(closedOnes(bot), 2L, "bought");
            scene.vanillaStep("choose", () -> bot.selectOffer(1));
            scene.vanillaStep("in the window of the game", () -> bot.click(2, 0, ClickType.QUICK_MOVE));
            same(closedOnes(bot), 3L, "bought");
            for (int i = 0; i < 36; i++) if (bot.item(i).isEmpty()) bot.set(i, new ItemStack(Items.COBBLESTONE, 64));
            bot.set(30, ItemStack.EMPTY);
            bot.tick();
            scene.trade("without room for more", bot, TradeReason.OK, Deals.line(bot, 0, 1));
            same(scene.ground().size(), 0, "on the ground");
            same(closedOnes(bot), 4L, "bought");
        } finally {
            TestMod.onTrade = event -> {};
        }
        // Outside of a trade everybody can give them away.
        bot.set(31, ItemStack.EMPTY);
        check(bot.player().addItem(closed("ranged")), "given");
        same(closedOnes(bot), 5L, "given");
    }

    private static void hat(Scene scene) {
        Bot bot = rich(scene);
        Villager villager = cleric(scene);
        ItemStack hat = ModTests.hat(bot, 0.9);
        Object curios = ((java.util.Optional<?>) Mods.call(Mods.type("top.theillusivec4.curios.api.CuriosApi"), "getCuriosInventory", bot.player())).orElseThrow();
        Mods.call(curios, "setEquippedCurio", "head", 0, hat);
        try {
            for (int round = 1; round <= 10; round++) {
                villager.restock();
                scene.open(bot);
                same(offer(villager, "ranged").getCostA().getCount(), 8, "price with the hat");
                same(bot.trade(Deals.line(bot, 1, 3)), TradeReason.OK, "with the hat");
                same(closedOnes(bot), 3L, "with the hat");
                same(Ledger.of(bot.player()).money(), 192L - 24, "paid");
                same(scene.ground().size(), 0, "on the ground");
                bot.close();
                bot.player().doCloseContainer();
                bot.player().getInventory().clearContent();
                for (int i = 9; i < 12; i++) bot.set(i, new ItemStack(Items.EMERALD, 64));
            }
        } finally {
            Mods.call(curios, "setEquippedCurio", "head", 0, ItemStack.EMPTY);
        }
    }

    // ---------------------------------------------------------------- selling

    private static ItemStack lucky(net.minecraft.world.level.ItemLike item) {
        ItemStack stack = new ItemStack(item);
        Mystery.mark(stack);
        return stack;
    }

    private static void refused(Scene scene) {
        Bot bot = rich(scene);
        Villager villager = scene.villager("minecraft:weaponsmith", 1, Deals.of(Deals.offer(Items.TRIDENT, 1, new ItemStack(Items.EMERALD, 30)),
            Deals.offer(new net.minecraft.world.item.trading.ItemCost(Items.IRON_SWORD), null, new ItemStack(Items.DIAMOND), 10, 1), Deals.offer(new net.minecraft.world.item.trading.ItemCost(Items.EMERALD, 1), new net.minecraft.world.item.trading.ItemCost(Items.IRON_SWORD), new ItemStack(Items.DIAMOND), 10, 1),
            Deals.offer(Mystery.item, 1, new ItemStack(Items.EMERALD, 30))));
        bot.set(20, lucky(Items.TRIDENT)).set(21, lucky(Items.IRON_SWORD)).set(22, new ItemStack(Items.TRIDENT));
        bot.player().setGameMode(GameType.CREATIVE); // so the last one stays closed
        bot.set(23, closed("weapon"));
        scene.open(bot);
        scene.trade("sold", bot, TradeReason.LUCKY_ITEM, Deals.line(bot, 0, 1, Deals.use(bot, 20, 1)));
        scene.trade("swapped", bot, TradeReason.LUCKY_ITEM, Deals.line(bot, 1, 1, Deals.use(bot, 21, 1)));
        scene.trade("as the second price", bot, TradeReason.LUCKY_ITEM, Deals.line(bot, 2, 1, Deals.use(bot, 21, 1)));
        scene.trade("still closed", bot, TradeReason.LUCKY_ITEM, Deals.line(bot, 3, 1, Deals.use(bot, 23, 1)));
        scene.trade("a usual one", bot, TradeReason.OK, Deals.line(bot, 0, 1, Deals.use(bot, 22, 1)));
        for (int i = 0; i < 4; i++) for (int slot : new int[] {20, 21, 23}) check(!villager.getOffers().get(i).satisfiedBy(bot.item(slot), ItemStack.EMPTY), "the offer itself takes it");
        // The window says why, before anything is sent.
        var pick = com.drehverschluss.tradescope.trade.ItemPicker.pick(com.drehverschluss.tradescope.trade.Currency.current(), com.drehverschluss.tradescope.trade.OfferTerms.of(com.drehverschluss.tradescope.trade.Currency.current(), villager.getOffers().get(0)), 1,
            new com.drehverschluss.tradescope.inventory.InventoryDraft(bot.player().getInventory().items), null);
        same(pick.reason(), TradeReason.LUCKY_ITEM, "the reason");
        bot.close();
        // As a found item, and for its properties
        FoundTests.on(scene, "{}");
        try {
            ItemStack plain = new ItemStack(Items.IRON_SWORD);
            check(com.drehverschluss.tradescope.value.FoundItems.value(ResourceLocation.parse("minecraft:weaponsmith"), plain) != null, "a usual sword is bought");
            check(com.drehverschluss.tradescope.value.FoundItems.value(ResourceLocation.parse("minecraft:weaponsmith"), lucky(Items.IRON_SWORD)) == null, "a lucky sword is bought");
            Files.use(scene, "smith", "{'trader':'minecraft:weaponsmith','levels':{'1':{'buys':[{'match':'#minecraft:swords','with':{'durability':'50-100'},'price':3}]}}}");
            scene.villager("minecraft:weaponsmith", 1, null).getOffers();
            bot.set(24, plain);
            scene.open(bot);
            check(bot.client.wanted.getLast().items().stream().noneMatch(one -> one.slot() == 21) && bot.client.wanted.getLast().items().stream().anyMatch(one -> one.slot() == 24), "what fits");
            scene.expect("found", bot, new com.drehverschluss.tradescope.network.TradeRequest(bot.containerId(), bot.revision(), List.of(), List.of(new SlotUse(21, 1, bot.item(21).copy())), 0, 0), TradeReason.LUCKY_ITEM);
            scene.trade("for its properties", bot, TradeReason.LUCKY_ITEM, Deals.line(bot, 0, 1, Deals.use(bot, 21, 1)));
            bot.close();
        } finally {
            FoundTests.off();
        }
    }

    private static void goblins(Scene scene) {
        Bot bot = rich(scene);
        var goblin = scene.mob("goblintraders:goblin_trader");
        MerchantOffer own = (MerchantOffer) Mods.create("com.mrcrayfish.goblintraders.trades.GoblinMerchantOffer", Deals.offer(Items.IRON_SWORD, 1, new ItemStack(Items.EMERALD, 9)));
        check(own.satisfiedBy(new ItemStack(Items.IRON_SWORD), ItemStack.EMPTY), "a usual sword");
        check(!own.satisfiedBy(lucky(Items.IRON_SWORD), ItemStack.EMPTY), "a lucky sword");
        goblin.discard();
        bot.read();
    }

    /** At the shop of a player and in a trade between players it is an item like any other, only it is no usual one. */
    private static void players(Scene scene) {
        ItemStack sword = lucky(Items.IRON_SWORD);
        var wants = com.drehverschluss.tradescope.trade.ExactOffer.wants(1, sword, List.of(new ItemStack(Items.EMERALD, 3)), 1);
        check(wants.satisfiedBy(sword.copy(), ItemStack.EMPTY), "a shop asks for a lucky sword");
        check(com.drehverschluss.tradescope.trade.OfferTerms.of(com.drehverschluss.tradescope.trade.Currency.STALL, wants).accepts(true, sword), "and takes it");
        Bot a = rich(scene), b = rich(scene);
        a.set(20, sword.copy());
        a.ask(b);
        b.run(b.command(true));
        a.read();
        b.read();
        a.offer(20, 1);
        scene.pass(200);
        a.confirm();
        b.confirm();
        scene.pass(5);
        same(java.util.stream.IntStream.range(0, 36).filter(i -> isLucky(b.item(i))).count(), 1L, "the other player has it");
        same(java.util.stream.IntStream.range(0, 36).filter(i -> isLucky(a.item(i))).count(), 0L, "and this one does not");
    }

    // ---------------------------------------------------------------- crashes

    /** The server stops at any point and the player comes back with what was saved: the same comes out, however often somebody tries. */
    private static void crash(Scene scene) {
        int many = 16; // with RarityCore most finds are one of two weapons, six of them can be the same by chance
        Bot bot = rich(scene);
        cleric(scene);
        scene.open(bot);
        ServerPlayer player = bot.player();
        CompoundTag before = Files.throughBytes(player.saveWithoutId(new CompoundTag()));
        List<List<ItemStack>> results = new ArrayList<>();
        for (int again = 0; again < 4; again++) {
            player.load(before.copy());
            bot.player().containerMenu.sendAllDataToRemote();
            bot.read();
            List<ItemStack> found = new ArrayList<>();
            // Other goods in between change nothing for these.
            for (int i = 0; i < again; i++) {
                bot.set(30, closed("armor"));
                open("something else", bot);
                bot.set(30, ItemStack.EMPTY);
            }
            for (int i = 0; i < many; i++) {
                bot.set(20, i % 2 == 0 ? closed("weapon") : paid("weapon", 12));
                if (again == 2 && i == 3) { // saved between buying and opening
                    CompoundTag closed = Files.throughBytes(player.saveWithoutId(new CompoundTag()));
                    open("before the crash", bot);
                    player.load(closed);
                    bot.player().containerMenu.sendAllDataToRemote();
                    bot.read();
                }
                found.addAll(open("try " + again, bot));
            }
            same(found.size(), many, "opened");
            results.add(found);
        }
        for (List<ItemStack> other : results) check(ItemStack.listMatches(results.getFirst(), other), "the dice fell in another way: " + results.getFirst() + " and " + other);
        // Every player and every kind has an own row, and the next one is not always the same.
        check(results.getFirst().stream().map(stack -> stack.getItem() + "" + stack.getEnchantments()).distinct().count() > 1, "always the same");
        Bot other = rich(scene);
        List<ItemStack> theirs = new ArrayList<>();
        for (int i = 0; i < many; i++) {
            other.set(20, closed("weapon"));
            theirs.addAll(open("another player", other));
        }
        check(!ItemStack.listMatches(results.getFirst(), theirs), "two players find the same");
        // Dying keeps the number.
        int opened = com.drehverschluss.tradescope.mystery.Opened.of(bot.player()).count("tradescope:weapon");
        same(opened, many, "counted");
        bot.close();
        bot.player().getInventory().clearContent();
        bot.die();
        bot.respawn();
        same(com.drehverschluss.tradescope.mystery.Opened.of(bot.player()).count("tradescope:weapon"), many, "counted after dying");
        // Without any the file of a player says nothing about it.
        check(!scene.bot().player().saveWithoutId(new CompoundTag()).contains("tradescope_mystery"), "something is saved for nothing");
    }

    // ---------------------------------------------------------------- the mark

    private static void mark(Scene scene) {
        Bot bot = scene.bot();
        ServerPlayer player = bot.player();
        var access = net.minecraft.world.inventory.ContainerLevelAccess.create(scene.level, player.blockPosition());
        player.giveExperienceLevels(100);
        AnvilMenu anvil = new AnvilMenu(90, player.getInventory(), access);
        ItemStack worn = lucky(Items.IRON_SWORD), plain = new ItemStack(Items.IRON_SWORD), book = new ItemStack(Items.ENCHANTED_BOOK);
        worn.setDamageValue(200);
        plain.setDamageValue(200);
        ItemEnchantments.Mutable sharp = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        sharp.set(scene.level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.SHARPNESS), 3);
        book.set(DataComponents.STORED_ENCHANTMENTS, sharp.toImmutable());
        ItemStack luckyBook = book.copy();
        Mystery.mark(luckyBook);
        same(anvil(anvil, worn, book), true, "anvil: lucky sword and usual book");
        same(anvil(anvil, worn, new ItemStack(Items.IRON_INGOT, 2)), true, "anvil: repaired with iron");
        same(anvil(anvil, plain, luckyBook), false, "anvil: usual sword and lucky book");
        same(anvil(anvil, plain, worn), true, "anvil: usual sword repaired with a lucky one");
        same(anvil(anvil, plain, plain), false, "anvil: two usual ones");
        GrindstoneMenu grindstone = new GrindstoneMenu(91, player.getInventory(), access);
        ItemStack enchanted = lucky(Items.IRON_SWORD);
        EnchantmentHelper.setEnchantments(enchanted, sharp.toImmutable());
        same(grind(grindstone, enchanted, ItemStack.EMPTY), true, "grindstone: enchantments off");
        same(grind(grindstone, plain, worn), true, "grindstone: usual and lucky");
        same(grind(grindstone, worn, plain), true, "grindstone: lucky and usual");
        same(grind(grindstone, plain, plain), false, "grindstone: two usual ones");
        same(grind(grindstone, luckyBook, ItemStack.EMPTY), true, "grindstone: the book");
        SmithingMenu smithing = new SmithingMenu(92, player.getInventory(), access);
        smithing.getSlot(0).set(new ItemStack(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE));
        smithing.getSlot(1).set(lucky(Items.DIAMOND_SWORD));
        smithing.getSlot(2).set(new ItemStack(Items.NETHERITE_INGOT));
        check(smithing.getSlot(3).getItem().is(Items.NETHERITE_SWORD) && isLucky(smithing.getSlot(3).getItem()), "netherite: " + smithing.getSlot(3).getItem());
        for (List<ItemStack> two : List.of(List.of(plain.copy(), worn.copy()), List.of(worn.copy(), plain.copy()), List.of(plain.copy(), plain.copy()))) {
            CraftingInput input = CraftingInput.of(2, 1, two);
            ItemStack result = scene.level.getServer().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, scene.level).orElseThrow().value().assemble(input, scene.level.registryAccess());
            same(isLucky(result), two.stream().anyMatch(MysteryTests::isLucky), "crafting: " + two);
        }
        player.getInventory().clearContent();
        // Saved and read again, and over the wire
        ItemStack read = ItemStack.parse(scene.level.registryAccess(), worn.save(scene.level.registryAccess())).orElseThrow();
        check(ItemStack.matches(read, worn), "saved");
        for (ItemStack stack : List.of(worn, paid("weapon", 12), closed("book"))) {
            RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), scene.level.registryAccess());
            ItemStack.STREAM_CODEC.encode(buffer, stack);
            check(ItemStack.matches(ItemStack.STREAM_CODEC.decode(buffer), stack), "over the wire");
            check(ItemStack.matches(ItemStack.parse(scene.level.registryAccess(), stack.save(scene.level.registryAccess())).orElseThrow(), stack), "saved");
        }
    }

    /** The game takes every component off an item that it does not know, and complains in the log. So nothing on an item that is not of Tradescope may be known only to Tradescope. */
    private static void withoutTheMod(Scene scene) {
        for (String kind : KINDS) for (int i = 0; i < 200; i++) {
            Find find = MysteryDice.open(goods(kind), MysteryDice.of(12, new java.util.UUID(3, 3), kind, i), scene.level, null);
            CompoundTag saved = (CompoundTag) find.stack().save(scene.level.registryAccess());
            CompoundTag components = saved.getCompound("components");
            check(!saved.getString("id").startsWith("tradescope:") && components.getAllKeys().stream().noneMatch(key -> key.contains("tradescope")), kind + ": " + saved);
            check(components.getCompound("minecraft:custom_data").getBoolean("tradescope:lucky"), kind + " without the mark: " + saved);
        }
        // Whoever adds one has to make sure that it only ever lies on items of Tradescope. Otherwise it belongs into minecraft:custom_data.
        same(BuiltInRegistries.DATA_COMPONENT_TYPE.keySet().stream().filter(id -> id.getNamespace().equals("tradescope")).map(ResourceLocation::getPath).sorted().toList().toString(), "[lucky, mystery, shop, shop_progress]", "components");
    }

    private static CompoundTag custom(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.EMPTY).copyTag();
    }

    private static void otherData(Scene scene) {
        ItemStack before = UsualDataTests.level(new ItemStack(Items.DIAMOND_SWORD), 3), sword = before.copy();
        Mystery.mark(sword);
        check(isLucky(sword) && custom(sword).getInt("dd.rsf") == 3 && custom(sword).size() == 3, "marked: " + custom(sword));
        ItemStack again = sword.copy();
        Mystery.mark(again);
        check(ItemStack.matches(again, sword), "marked twice");
        check(ItemStack.matches(Mystery.unmarked(sword), before) && isLucky(sword), "the mark off again");
        check(Mystery.unmarked(lucky(Items.IRON_SWORD)).getComponentsPatch().isEmpty(), "something is left: " + Mystery.unmarked(lucky(Items.IRON_SWORD)).getComponentsPatch());
        ItemStack plain = before.copy();
        Mystery.unmark(plain);
        check(ItemStack.matches(plain, before), "there was no mark");
        Mystery.mark(ItemStack.EMPTY);
        check(!isLucky(ItemStack.EMPTY) && !isLucky(new ItemStack(Items.STONE)), "nothing and a stone");
        check(!ItemStack.isSameItemSameComponents(lucky(Items.BREAD), new ItemStack(Items.BREAD)) && ItemStack.isSameItemSameComponents(lucky(Items.BREAD), lucky(Items.BREAD)), "stacks");
        // Level 5 over level 3, like a mod does it, and an upgrade with data of its own that replaces everything there was
        check(isLucky(UsualDataTests.level(sword.copy(), 5)), "another level");
        ItemStack made = UsualDataTests.level(new ItemStack(Items.NETHERITE_SWORD), 9);
        var recipe = new net.minecraft.world.item.crafting.SmithingTransformRecipe(net.minecraft.world.item.crafting.Ingredient.of(Items.STICK), net.minecraft.world.item.crafting.Ingredient.of(Items.DIAMOND_SWORD), net.minecraft.world.item.crafting.Ingredient.of(Items.DIAMOND), made);
        for (ItemStack base : List.of(sword, before)) {
            ItemStack result = recipe.assemble(new net.minecraft.world.item.crafting.SmithingRecipeInput(new ItemStack(Items.STICK), base, new ItemStack(Items.DIAMOND)), scene.level.registryAccess());
            check(result.is(Items.NETHERITE_SWORD) && custom(result).getInt("dd.rsf") == 9 && isLucky(result) == isLucky(base), "upgraded: " + custom(result));
        }
        // No property anybody can ask for: neither in the editor nor in a file
        sword.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Biter"));
        var registries = scene.level.registryAccess();
        for (ItemStack one : List.of(sword, lucky(Items.DIAMOND_SWORD), old(Items.DIAMOND_SWORD))) {
            var rows = new com.drehverschluss.tradescope.client.editor.MatchDraft(registries, new com.google.gson.JsonObject(), one, ItemStack.EMPTY, null).rows().stream().filter(com.drehverschluss.tradescope.client.editor.MatchDraft.Row::isRaw).map(com.drehverschluss.tradescope.client.editor.MatchDraft.Row::where).toList();
            check(rows.stream().noneMatch(row -> row.contains("lucky")) && (one != sword || rows.stream().anyMatch(row -> row.contains("custom_data"))), "rows: " + rows);
        }
        var set = com.drehverschluss.tradescope.wanted.PropertyFiles.current();
        var property = set.find("minecraft:custom_data");
        check(property.read(lucky(Items.DIAMOND_SWORD), set) == null && property.read(new ItemStack(Items.DIAMOND_SWORD), set) == null, "only the mark is no data");
        same("" + property.read(sword, set), "" + property.read(before, set), "the same as without the mark");
    }

    /** As it was before the first release: a component of its own. */
    private static ItemStack old(net.minecraft.world.level.ItemLike item) {
        ItemStack stack = new ItemStack(item);
        stack.set(Mystery.LUCKY, net.minecraft.util.Unit.INSTANCE);
        return stack;
    }

    private static void oldMark(Scene scene) {
        check(isLucky(old(Items.BOW)) && Mystery.isRefused(old(Items.BOW)) && Mystery.unmarked(old(Items.BOW)).getComponentsPatch().isEmpty(), "still known");
        Bot bot = scene.bot();
        Inventory inventory = bot.player().getInventory();
        for (GameType mode : List.of(GameType.SURVIVAL, GameType.CREATIVE)) {
            bot.player().setGameMode(mode);
            for (int i = 0; i < inventory.getContainerSize(); i++) inventory.setItem(i, i >= 36 && i < 40 ? old(List.of(Items.IRON_BOOTS, Items.IRON_LEGGINGS, Items.IRON_CHESTPLATE, Items.IRON_HELMET).get(i - 36)) : i % 3 == 0 ? UsualDataTests.level(old(Items.BOW), 2) : i % 3 == 1 ? old(Items.ARROW).copyWithCount(7) : new ItemStack(Items.STONE, 9));
            bot.player().inventoryMenu.sendAllDataToRemote();
            bot.read();
            ItemStack stone = inventory.getItem(2);
            Reveals.tick(bot.player());
            bot.player().containerMenu.broadcastChanges();
            bot.read();
            for (int i = 0; i < inventory.getContainerSize(); i++) {
                ItemStack now = inventory.getItem(i);
                check(!now.has(Mystery.LUCKY), mode + ", slot " + i + " still has the old one: " + now.getComponentsPatch());
                same(isLucky(now), i % 3 != 2 || i >= 36 && i < 40, mode + ", slot " + i);
                if (i < 36) same(now.getCount() + " " + custom(now).getInt("dd.rsf"), i % 3 == 0 ? "1 2" : i % 3 == 1 ? "7 0" : "9 0", mode + ", slot " + i);
            }
            check(inventory.getItem(2) == stone && stone.getComponentsPatch().isEmpty(), "a stone is left alone");
            check(ItemStack.isSameItemSameComponents(inventory.getItem(1), lucky(Items.ARROW)), "it stacks with new ones");
            String ghost = bot.client.difference(bot.player());
            if (ghost != null) fail("the client shows something else: " + ghost);
        }
        inventory.clearContent();
    }

    /** Whatever a pack writes into its settings or tags: a trader never takes it, and the window never takes it by itself. */
    private static void neverOrdinary(Scene scene) {
        ItemStack sword = UsualDataTests.level(lucky(Items.IRON_SWORD), 1), plain = new ItemStack(Items.IRON_SWORD);
        for (List<String> list : List.of(List.<String>of(), List.of("dd.rsf=1", "dungeon_difficulty_addition.formula_revision"), List.of("dd.rsf=1", "dungeon_difficulty_addition.formula_revision", "tradescope:lucky", " tradescope:lucky ", "tradescope:lucky=1")))
            UsualDataTests.with(list, () -> {
                check(!com.drehverschluss.tradescope.trade.UsualData.isSame(sword, plain), "like a new one with " + list);
                same(com.drehverschluss.tradescope.trade.UsualData.isSame(sword, lucky(Items.IRON_SWORD)), !list.isEmpty(), "only the level does not count with " + list);
            });
        var registry = BuiltInRegistries.DATA_COMPONENT_TYPE;
        Map<net.minecraft.tags.TagKey<net.minecraft.core.component.DataComponentType<?>>, List<Holder<net.minecraft.core.component.DataComponentType<?>>>> before = new HashMap<>(), with;
        registry.getTags().forEach(one -> before.put(one.getFirst(), one.getSecond().stream().toList()));
        with = new HashMap<>(before);
        with.put(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.DATA_COMPONENT_TYPE, ResourceLocation.parse("tradescope:usual_data")), List.of(registry.wrapAsHolder(DataComponents.CUSTOM_DATA)));
        registry.bindTags(with);
        try {
            check(com.drehverschluss.tradescope.trade.UsualData.isSame(UsualDataTests.level(plain.copy(), 7), plain), "the tag counts");
            check(!com.drehverschluss.tradescope.trade.UsualData.isSame(sword, plain), "like a new one with the tag");
            check(com.drehverschluss.tradescope.trade.UsualData.isSame(sword, lucky(Items.IRON_SWORD)), "only the mark counts");
        } finally {
            registry.bindTags(before);
        }
    }

    private static boolean anvil(AnvilMenu menu, ItemStack left, ItemStack right) {
        menu.getSlot(0).set(left.copy());
        menu.getSlot(1).set(right.copy());
        ItemStack result = menu.getSlot(2).getItem();
        check(!result.isEmpty(), "the anvil gives nothing for " + left + " and " + right);
        return isLucky(result);
    }

    private static boolean grind(GrindstoneMenu menu, ItemStack top, ItemStack bottom) {
        menu.getSlot(0).set(top.copy());
        menu.getSlot(1).set(bottom.copy());
        ItemStack result = menu.getSlot(2).getItem();
        check(!result.isEmpty(), "the grindstone gives nothing for " + top + " and " + bottom);
        return isLucky(result);
    }

    // ---------------------------------------------------------------- nothing left

    private static final String OWN = "{'kind':'#tradescope:random/ranged','name':'My find','icon':'minecraft:trident','tooltip':['One','Two'],'price':20,'limit':2}";

    private static void nothingLeft(Scene scene) {
        same(own(scene, Map.of("mystery/mine.json", OWN)), List.of(), "problems");
        Bot bot = rich(scene);
        Villager villager = cleric(scene, "cleric", "{'trader':'minecraft:cleric','levels':{'1':{'sells':[{'mystery':'config:mine'},{'mystery':{'kind':'#tradescope:random/tool','chances':{'4':'rest'}},'name':'Shiny','price':70},{'item':'minecraft:bread','price':1}]}}}");
        same(villager.getOffers().size(), 3, "offers");
        scene.open(bot);
        scene.trade("both", bot, TradeReason.OK, Deals.line(bot, 0, 1), Deals.line(bot, 1, 1));
        List<ItemStack> closed = java.util.stream.IntStream.range(0, 36).mapToObj(bot::item).filter(Mystery::isMystery).map(ItemStack::copy).toList();
        same(closed.getFirst().getHoverName().getString() + ", " + closed.get(1).getHoverName().getString(), "My find, Shiny", "names");
        same(closed.get(1).get(Mystery.DATA).price().stream().mapToInt(Thing::count).sum(), 70, "two stacks of emeralds");
        List<ItemStack> found = open("both", bot);
        check(found.stream().anyMatch(one -> one.getItem().toString().startsWith("minecraft:diamond_")), "only diamond: " + found);
        // The template has nothing in it any more, and the entry is gone from the file.
        own(scene, Map.of("mystery/mine.json", OWN.replace("random/ranged", "random/nothing")));
        Files.use(scene, "cleric", "{'trader':'minecraft:cleric','levels':{'1':{'sells':[{'mystery':'config:mine'},{'item':'minecraft:bread','price':1}]}}}");
        bot.tick();
        var infos = bot.client.answers.getLast().infos();
        bot.read();
        same(villager.getOffers().size(), 3, "the trader keeps them");
        var state = bot.client.state == null ? infos : bot.client.state.infos();
        check(state.get(0).gone() && state.get(1).gone() && !state.containsKey(2), "the window does not show them: " + state);
        for (int i = 0; i < 2; i++) scene.trade("nothing in it", bot, TradeReason.LOCKED, Deals.line(bot, i, 1));
        scene.vanillaStep("in the window of the game", () -> bot.selectOffer(0));
        check(bot.player().containerMenu.getSlot(2).getItem().isEmpty(), "sold in the window of the game");
        check(com.drehverschluss.tradescope.trader.OfferLocks.needsPlayer(villager.getOffers().getFirst()), "sold to a machine");
        check(scene.villager("minecraft:cleric", 1, null).getOffers().size() == 1, "a new trader sells it");
        bot.close();
        bot.player().doCloseContainer();
        // Bought before: the money comes back once, also twice as much as fits in one stack.
        bot.player().getInventory().clearContent();
        int lines = bot.client.chat.size();
        for (ItemStack one : closed) {
            int price = one.get(Mystery.DATA).price().stream().mapToInt(Thing::count).sum();
            bot.set(15, one.copy());
            Reveals.tick(bot.player());
            Reveals.tick(bot.player());
            bot.read();
            same(Ledger.of(bot.player()).money(), (long) price, "money back");
            same(closedOnes(bot), 0L, "and the item is gone");
            bot.player().getInventory().clearContent();
        }
        same(bot.client.chat.size() - lines, 2, "one line for each");
        // No room: it waits.
        for (int i = 0; i < 36; i++) bot.set(i, new ItemStack(Items.COBBLESTONE, 64));
        bot.set(15, closed.get(1).copy());
        for (int i = 0; i < 100; i++) { bot.player().tickCount++; Reveals.tick(bot.player()); }
        same(closedOnes(bot), 1L, "still closed");
        same(Ledger.of(bot.player()).money(), 0L, "no money yet");
        bot.read();
        same(bot.client.chat.size() - lines, 3, "said once");
        bot.set(3, ItemStack.EMPTY);
        for (int i = 0; i < 50; i++) { bot.player().tickCount++; Reveals.tick(bot.player()); }
        same(Ledger.of(bot.player()).money(), 70L, "with room");
        // Nobody has paid for it: it stays closed, with one line.
        bot.player().getInventory().clearContent();
        bot.read();
        lines = bot.client.chat.size();
        ItemStack free = closed.getFirst().copy();
        var data = free.get(Mystery.DATA);
        free.set(Mystery.DATA, new com.drehverschluss.tradescope.mystery.MysteryData(data.goods(), data.name(), data.pictures(), data.text(), List.of()));
        bot.set(15, free);
        for (int i = 0; i < 200; i++) { bot.player().tickCount++; Reveals.tick(bot.player()); }
        bot.read();
        same(closedOnes(bot), 1L, "still closed");
        same(bot.client.chat.size() - lines, 1, "said once");
        // The files are right again: now it opens.
        own(scene, Map.of("mystery/mine.json", OWN));
        same(open("with the right file", bot).size(), 1, "opened");
        // An item without any data does nothing at all.
        bot.set(15, new ItemStack(Mystery.item));
        for (int i = 0; i < 100; i++) Reveals.tick(bot.player());
        same(closedOnes(bot), 1L, "without data");
    }

    private static void lootTables(Scene scene) {
        MinecraftServer server = scene.level.getServer();
        List<String> problems = own(scene, Map.of("mystery/good.json", "{'loot_table':'minecraft:gameplay/fishing/treasure','price':5}", "mystery/many.json", "{'loot_table':'minecraft:chests/simple_dungeon','price':5}",
            "mystery/none.json", "{'loot_table':'minecraft:nothing/like/that','price':5}", "mystery/cobblestone.json", "{'loot_table':'minecraft:blocks/cobblestone','price':5}"));
        same(problems, List.of(), "problems");
        MysteryFiles.tick(server);
        check(!MysteryFiles.find("config:good").isEmpty(), "one item every time");
        check(MysteryFiles.find("config:many").isEmpty(), "several items");
        check(MysteryFiles.find("config:none").isEmpty(), "no such table");
        String why = MysteryFiles.whyNot(((Content.Table) MysteryFiles.find("config:many").content()).table());
        check(why != null && why.contains("exactly one item"), "the reason: " + why);
        Bot bot = scene.bot();
        for (int i = 0; i < 40; i++) {
            bot.player().getInventory().clearContent();
            bot.set(10, MysteryFiles.find("config:good").closed("config:good", List.of()));
            List<ItemStack> found = open("out of a loot table", bot);
            same(found.size(), 1, "opened");
        }
    }

    // ---------------------------------------------------------------- secrets

    /** Everything a client gets, as the bytes that really go over the wire. */
    static void listen(Scene scene, Bot bot, List<String> heard) {
        bot.wire = packet -> {
            // Advancements and recipes of the game and other mods name every item there is.
            if (packet instanceof net.minecraft.network.protocol.game.ClientboundUpdateAdvancementsPacket || packet instanceof net.minecraft.network.protocol.game.ClientboundRecipePacket || packet instanceof net.minecraft.network.protocol.game.ClientboundUpdateRecipesPacket) return;
            RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), scene.level.registryAccess());
            try {
                if (packet instanceof ClientboundCustomPayloadPacket payload) encode(buffer, payload.payload());
                else encode(buffer, (net.minecraft.network.protocol.Packet<?>) packet);
            } catch (RuntimeException e) {
                heard.add("? " + packet + " " + e);
            }
            heard.add(packet.getClass().getSimpleName() + " " + buffer.toString(java.nio.charset.StandardCharsets.UTF_8));
        };
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void encode(RegistryFriendlyByteBuf buffer, net.minecraft.network.protocol.Packet<?> packet) {
        net.minecraft.network.protocol.game.GameProtocols.CLIENTBOUND_TEMPLATE.bind(RegistryFriendlyByteBuf.decorator(buffer.registryAccess())).codec().encode(buffer, (net.minecraft.network.protocol.Packet) packet);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void encode(RegistryFriendlyByteBuf buffer, net.minecraft.network.protocol.common.custom.CustomPacketPayload payload) {
        try {
            for (var field : payload.getClass().getFields()) if (field.getType() == net.minecraft.network.codec.StreamCodec.class) {
                ((net.minecraft.network.codec.StreamCodec) field.get(null)).encode(buffer, payload);
                return;
            }
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
        buffer.writeUtf(payload.toString());
    }

    private static void secret(Scene scene) {
        own(scene, Map.of("mystery.json", "{'chances':{'2':'rest','3':44.321,'4':7.654,'5':'1:4321'},'enchanted':43.21,'two_enchantments':11.223}"));
        String file = "{'trader':'minecraft:cleric','levels':{'1':{'sells':[{'mystery':'tradescope:weapon'},{'mystery':'tradescope:book'},{'mystery':{'template':'tradescope:tool','chances':{'2':'rest','5':'1:9876'},'remove':['minecraft:stone_hoe']}}]}}}";
        Villager villager = cleric(scene, "cleric", file);
        List<String> needles = List.of("chances", "power_level", "world_tier", "4321", "44.3", "7.654", "43.21", "11.22", "9876", "random/", "random_tier", "never_random", "stone_hoe", "netherite", "\"rest\"", "enchanted\"");
        Bot bot = rich(scene);
        List<String> heard = new ArrayList<>();
        listen(scene, bot, heard);
        // Join, look, buy, open, be told about it, in both windows
        scene.open(bot);
        scene.trade("one of each", bot, TradeReason.OK, Deals.line(bot, 0, 1), Deals.line(bot, 1, 1), Deals.line(bot, 2, 1));
        int before = heard.size();
        for (String needle : needles) for (String one : heard) check(!one.contains(needle), "a usual player hears \"" + needle + "\" in " + one);
        check(heard.stream().anyMatch(one -> one.contains("tradescope.mystery.weapon")), "nothing was heard at all: " + heard.size());
        open("one of each", bot);
        check(heard.size() > before, "nothing was heard about opening");
        for (String one : heard) check(!one.startsWith("?"), "could not be written: " + one);
        // Somebody who only pretends to edit
        bot.send(new com.drehverschluss.tradescope.network.EditorRequest(bot.containerId(), com.drehverschluss.tradescope.network.EditorRequest.Action.OPEN, ""));
        bot.read();
        for (String needle : List.of("chances", "4321", "9876", "stone_hoe", "random/")) for (String one : heard) check(!one.contains(needle), "somebody who pretends to edit hears \"" + needle + "\" in " + one);
        // In creative mode, and only after opening the editor
        bot.player().setGameMode(GameType.CREATIVE);
        bot.tick();
        for (String one : heard) check(!one.contains("9876"), "in creative mode without the editor: " + one);
        bot.send(new com.drehverschluss.tradescope.network.EditorRequest(bot.containerId(), com.drehverschluss.tradescope.network.EditorRequest.Action.OPEN, ""));
        bot.read();
        check(heard.stream().anyMatch(one -> one.contains("9876")), "the editor does not get the file");
        bot.close();
        // The tags of the game go to everybody at every join.
        FriendlyByteBuf buffer = new FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        TagNetworkSerialization.serializeTagsToNetwork(scene.level.getServer().registries()).values().forEach(payload -> payload.write(buffer));
        String tags = buffer.toString(java.nio.charset.StandardCharsets.UTF_8);
        check(tags.contains("minecraft:swords") || tags.contains("swords"), "tags are sent");
        check(tags.contains("on_random_loot"), "tags of enchantments are sent");
        for (String needle : List.of("tradescope:random", "never_random", "random_tier")) check(!tags.contains(needle), "a tag says what is in mystery goods: " + needle);
        check(BuiltInRegistries.ITEM.getTags().anyMatch(tag -> tag.getFirst().location().toString().equals("tradescope:random/weapon")), "the server has them");
        // What everybody can read in the item itself
        String data = closed("weapon").save(scene.level.registryAccess()).toString();
        for (String needle : needles) check(!data.contains(needle), "the item says " + needle + ": " + data);
        List<String> tooltip = closed("weapon").getTooltipLines(net.minecraft.world.item.Item.TooltipContext.of(scene.level), bot.player(), net.minecraft.world.item.TooltipFlag.ADVANCED).stream().map(line -> line.getString()).toList();
        check(tooltip.stream().noneMatch(line -> line.contains("%") || line.contains("1:")), "tooltip: " + tooltip);
        // The settings of the server are sent as well.
        check(ServerConfig.SPEC.toString().length() > 0 && !new TreeSet<>(((com.electronwill.nightconfig.core.UnmodifiableConfig) ServerConfig.SPEC.getSpec().get("mystery")).valueMap().keySet()).toString().contains("hance"), "settings");
        villager.discard();
    }

    // ---------------------------------------------------------------- news

    private static void news(Scene scene) {
        if (RARITY) return; // mystery34_news_of_the_best_two
        own(scene, Map.of("mystery/best.json", "{'template':'tradescope:weapon','chances':{'5':'rest'}}", "mystery/good.json", "{'template':'tradescope:weapon','chances':{'4':'rest'}}",
            "mystery/fallback.json", "{'template':'tradescope:ranged','remove':['minecraft:bow','minecraft:crossbow'],'chances':{'2':'rest'}}"));
        Bot alone = rich(scene);
        List<MysteryNews> heard = new ArrayList<>(), others = new ArrayList<>();
        alone.wire = packet -> { if (packet instanceof ClientboundCustomPayloadPacket payload && payload.payload() instanceof MysteryNews now) heard.add(now); };
        int online = scene.level.getServer().getPlayerList().getPlayerCount();
        if (online == 1) {
            find(alone, "config:best");
            same(heard.size(), 0, "nobody else is there");
        }
        Bot other = rich(scene);
        other.wire = packet -> { if (packet instanceof ClientboundCustomPayloadPacket payload && payload.payload() instanceof MysteryNews now) others.add(now); };
        ItemStack best = find(alone, "config:best");
        other.read();
        check(isRpg() || best.getItem().toString().contains("netherite"), "found " + best);
        same(heard.size() + " " + others.size(), "1 1", "everybody hears about it");
        check(ItemStack.matches(others.getFirst().item(), best) && !others.getFirst().perfect(), "with the whole item");
        check(others.getFirst().line().getString().contains("Bot1") && !others.getFirst().line().getString().matches(".*(1:|%).*"), "the line: " + others.getFirst().line().getString());
        find(alone, "config:good");
        if (!isRpg()) check(find(alone, "config:fallback").is(Items.TRIDENT), "only the trident is left");
        other.read();
        same(others.size(), 1, "not for less, and not if there is nothing else in it");
        ServerConfig.MYSTERY_NEWS.set(false);
        find(alone, "config:best");
        other.read();
        same(others.size(), 1, "turned off");
        ServerConfig.MYSTERY_NEWS.set(true);
        // Nothing of it stands above the hotbar or in the usual chat.
        same(other.client.aboveHotbar.size(), 0, "above the hotbar");
        // Books: go on until one goes together and one is perfect, with chances that make three of them certain.
        own(scene, Map.of("mystery/three.json", "{'template':'tradescope:book','two_enchantments':0,'three_enchantments':100}"));
        boolean matching = false, perfect = false;
        for (int i = 0; i < 6000 && !(matching && perfect); i++) {
            int before = others.size();
            ItemStack book = find(alone, "config:three");
            other.read();
            Object luck = Mods.call(MysteryDice.class, "luck", book.get(DataComponents.STORED_ENCHANTMENTS));
            same(others.size() - before, luck == BookLuck.MATCHING || luck == BookLuck.PERFECT ? 1 : 0, "news about " + luck);
            if (others.size() > before) same(others.getLast().perfect(), luck == BookLuck.PERFECT, "the special line");
            matching |= luck == BookLuck.MATCHING;
            perfect |= luck == BookLuck.PERFECT;
        }
        check(matching && perfect, "found both kinds of great books");
    }

    static ItemStack find(Bot bot, String id) {
        bot.player().getInventory().clearContent();
        bot.set(10, MysteryFiles.find(id).closed(id, List.of()));
        Reveals.tick(bot.player());
        bot.read();
        check(isLucky(bot.item(10)), "nothing came out of " + id);
        return bot.item(10);
    }

    // ---------------------------------------------------------------- commands and files

    private static void commands(Scene scene) {
        Bot bot = scene.bot();
        bot.player().getInventory().clearContent();
        MinecraftServer server = scene.level.getServer();
        String name = bot.player().getScoreboardName();
        server.getCommands().performPrefixedCommand(bot.player().createCommandSourceStack(), "tradescope mystery give " + name + " tradescope:weapon 3");
        same(closedOnes(bot), 0L, "somebody without rights");
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "tradescope mystery give " + name + " tradescope:weapon 3");
        same(closedOnes(bot), 3L, "given");
        check(java.util.stream.IntStream.range(0, 36).mapToObj(bot::item).filter(Mystery::isMystery).allMatch(one -> one.get(Mystery.DATA).price().isEmpty()), "nobody has paid");
        same(open("given", bot).size(), 3, "opened");
        for (int i = 0; i < 36; i++) if (bot.item(i).isEmpty()) bot.set(i, new ItemStack(Items.COBBLESTONE, 64));
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "tradescope mystery give " + name + " tradescope:book 2");
        same(scene.ground().stream().filter(one -> Mystery.isMystery(one.getItem())).count(), 2L, "without room on the ground");
        scene.clearGround();
        int opened = com.drehverschluss.tradescope.mystery.Opened.of(bot.player()).count("tradescope:weapon");
        bot.read();
        for (String goods : List.of("tradescope:weapon", "tradescope:book", "tradescope:nothing")) {
            int before = bot.client.chat.size();
            server.getCommands().performPrefixedCommand(bot.player().createCommandSourceStack().withPermission(2), "tradescope mystery test " + goods + " 500");
            bot.read();
            List<String> said = bot.client.chat.subList(before, bot.client.chat.size()).stream().map(Object::toString).toList();
            check(goods.endsWith("nothing") ? said.size() == 1 : said.size() > 3, "the answer: " + said);
        }
        same(com.drehverschluss.tradescope.mystery.Opened.of(bot.player()).count("tradescope:weapon"), opened, "trying out does not touch the dice of the player");
    }

    private static void files(Scene scene) {
        // The chances for everybody, exact to the last digit
        same(own(scene, Map.of("mystery.json", "{'chances':{'1':'rest','2':28,'3':12,'4':4,'5':0.7,'6':'1:800','7':'1:4000'},'enchanted':30}")), List.of(), "problems");
        Odds odds = goods("weapon").odds();
        same(odds.share(7) + " " + odds.share(6) + " " + odds.share(5) + " " + odds.share(1), "1/4000 1/800 7/1000 1103/2000", "exact chances");
        // Without anything on tier 1 it goes to the next higher one, 6 and 7 go down to 5.
        Pot weapons = ((Content.Items) goods("weapon").content()).pot();
        Fraction five = new Fraction(7, 1000);
        for (int tier : List.of(6, 7)) if (!weapons.tiers().containsKey(tier)) five = five.plus(odds.share(tier));
        same(weapons.shares(odds).get(5), five, "tiers that are not there");
        Map<String, String> wrong = new HashMap<>();
        wrong.put("{'chances':{'3':60,'4':60,'2':'rest'}}", "more than 100 percent");
        wrong.put("{'chances':{'3':60}}", "expected one tier with \"rest\"");
        wrong.put("{'chances':{'9':60,'2':'rest'}}", "expected a tier from");
        wrong.put("{'chances':{'3':-1,'2':'rest'}}", "expected percent like");
        wrong.put("{'chances':{'3':'1:0','2':'rest'}}", "expected percent like");
        wrong.put("{'chance':{'3':10}}", "unknown setting");
        wrong.put("{'enchanted':130}", "expected percent from 0 to 100");
        wrong.put("{'enchanting_levels':[0,3]}", "expected two whole numbers");
        wrong.put("{'two_enchantments':60,'three_enchantments':60}", "more than 100 percent");
        wrong.put("{", "no valid JSON");
        wrong.forEach((text, message) -> {
            List<String> problems = own(scene, Map.of("mystery.json", text));
            check(problems.size() == 1 && problems.getFirst().contains(message) && problems.getFirst().startsWith("config/tradescope/mystery.json"), text + ": " + problems);
            same(goods("weapon").odds().share(5), MysteryFiles.mods().usual().share(5), "the usual chances");
        });
        // Templates
        for (var one : Map.of("{'kind':'#a:b','loot_table':'c:d'}", "exactly one of", "{'template':'tradescope:nothing'}", "there's no template", "{'template':'config:mine'}", "there's no template", "{'kind':'#tradescope:random/tool','price':0}", "expected a whole number from 1",
            "{'kind':'#tradescope:random/tool','add':'minecraft:nothing'}", "there's no item").entrySet()) {
            List<String> problems = own(scene, Map.of("mystery/mine.json", one.getKey()));
            check(problems.size() == 1 && problems.getFirst().contains(one.getValue()), one.getKey() + ": " + problems);
        }
        same(own(scene, Map.of("mystery/mine.json", "{'kind':'#tradescope:random/tool','add':['somemod:thing',{'item':'minecraft:mace','tier':3},{'item':'minecraft:iron_sword','components':{'minecraft:damage':7},'tier':1}],'remove':['#minecraft:hoes','othermod:thing']}",
            "mystery/tradescope/book.json", "{'template':'config:mine','price':3}")), List.of(), "problems");
        var pot = ((Content.Items) goods("book").content()).pot();
        check(pot.tiers().values().stream().flatMap(List::stream).noneMatch(one -> one.thing().item().value() == Items.MACE || one.thing().item().value().toString().endsWith("_hoe")), "never a mace, and no hoes: " + pot);
        check(pot.tiers().values().stream().flatMap(List::stream).anyMatch(one -> one.exact() && one.thing().stack().getDamageValue() == 7), "with its own data");
        // Entries of a trader file
        own(scene, Map.of());
        for (var one : Map.of("'buys':[{'mystery':'tradescope:weapon','price':3}]", "only possible in \"sells\"", "'sells':[{'mystery':'tradescope:nothing'}]", "there's no template tradescope:nothing", "'sells':[{'mystery':'tradescope:weapon','item':'minecraft:bread'}]", "exactly one of",
            "'sells':[{'mystery':'#tradescope:random/tool'}]", "\"price\"", "'sells':[{'mystery':'#tradescope:random/nothing','price':3}]", "these mystery goods are empty", "'sells':[{'mystery':'tradescope:weapon','count':2}]", "not used").entrySet()) {
            var report = Files.use(scene, "cleric", "{'trader':'minecraft:cleric','levels':{'1':{" + one.getKey() + "}}}");
            check(report.problems().stream().anyMatch(problem -> problem.contains(one.getValue())), one.getKey() + ": " + report.problems());
        }
        // Ids do not depend on chances or prices, two of the same kind differ.
        Files.use(scene, "cleric", "{'trader':'minecraft:cleric','levels':{'1':{'sells':[{'mystery':'tradescope:weapon'},{'mystery':{'template':'tradescope:tool','enchanted':0}},{'mystery':'tradescope:weapon','price':20,'extra':'minecraft:diamond','name':'Better','tooltip':'Really'}]}}}");
        Villager villager = scene.villager("minecraft:cleric", 1, null);
        List<String> ids = villager.getOffers().stream().map(one -> one.getResult().get(Mystery.DATA).goods()).toList();
        same(ids.get(0) + ", " + ids.get(1) + ", " + ids.get(2), "tradescope:weapon, minecraft:cleric 1/sells/mystery:tradescope:tool, tradescope:weapon", "ids");
        var paid = villager.getOffers().get(2).getResult().get(Mystery.DATA);
        same(paid.price().stream().map(one -> one.count() + " " + one.item().getRegisteredName()).toList().toString(), "[20 minecraft:emerald, 1 minecraft:diamond]", "price");
        same(paid.name().getString() + ", " + paid.text().getFirst().getString(), "Better, Really", "name and text");
        for (int i = 0; i < 300; i++) check(!MysteryDice.open(MysteryFiles.find(ids.get(1)), RandomSource.create(i), scene.level, null).stack().isEnchanted(), "enchanted in spite of 0");
        // The editor reads it as well and writes it back as it was.
        var entry = com.drehverschluss.tradescope.trader.DraftReader.readEntry(scene.level.registryAccess(), ResourceLocation.parse("minecraft:cleric"), com.google.gson.JsonParser.parseString("{\"mystery\":\"tradescope:weapon\"}"), false);
        same(entry.entries().size() + " " + entry.rejected().size(), "1 0", "in the editor");
    }

    /** Everything a pack developer copies out of docs/trader-files.md works as it stands there. */
    private static void docs(Scene scene) {
        String text;
        try {
            text = java.nio.file.Files.readString(net.neoforged.fml.loading.FMLPaths.GAMEDIR.get().resolve("../../../docs/trader-files.md").normalize());
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        text = text.substring(text.indexOf("### Mystery goods"), text.indexOf("### Original offers"));
        var blocks = java.util.regex.Pattern.compile("```json\\R(.*?)```", java.util.regex.Pattern.DOTALL).matcher(text);
        int files = 0, entries = 0, templates = 0, chances = 0, tags = 0;
        while (blocks.find()) {
            String json = blocks.group(1);
            var object = com.google.gson.JsonParser.parseString(json).getAsJsonObject();
            if (object.has("trader")) {
                files++;
                same(Files.use(scene, "cleric", json).problems(), List.of(), "a file of the docs");
                same(scene.villager("minecraft:cleric", 3, null).getOffers().size(), 5, "its offers");
            } else if (object.has("mystery")) {
                entries++;
                same(Files.use(scene, "cleric", "{'trader':'minecraft:cleric','levels':{'1':{'sells':[".replace('\'', '"') + json + "]}}}".replace('\'', '"')).problems(), List.of(), "an entry of the docs");
                MerchantOffer offer = scene.villager("minecraft:cleric", 1, null).getOffers().getFirst();
                check(Mystery.isSoldBy(offer), "it is sold");
                if (!object.has("name")) continue;
                MysteryGoods goods = MysteryFiles.find(offer.getResult().get(Mystery.DATA).goods());
                same(goods.odds().share(5) + " " + goods.odds().share(4) + " " + goods.odds().enchanted(), "1/200 3/20 4/5", "its chances");
                same(offer.getResult().getHoverName().getString(), object.get("name").getAsString(), "its name");
            } else if (object.has("pools")) {
                tags++;
                same(net.minecraft.world.level.storage.loot.LootTable.DIRECT_CODEC.parse(scene.level.registryAccess().createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE), object).error().map(Object::toString).orElse(""), "", "a loot table of the docs");
            } else if (object.has("values")) {
                tags++; // for a data pack
            } else if (object.has("chances") && !object.has("kind")) {
                chances++;
                Odds usual = Odds.class.cast(Mods.get(Odds.class, "USUAL"));
                same(own(scene, Map.of("mystery.json", json)), List.of(), "the chances of the docs");
                if (object.has("affixes")) usual = Odds.class.cast(Mods.get(Odds.class, "USUAL_RARITY"));
                same(MysteryFiles.odds(), usual.withPower(MysteryFiles.mods().usual().power()), "they are the usual ones");
            } else {
                templates++;
                same(own(scene, Map.of("mystery/spear.json", json)), List.of(), "a template of the docs");
                same(MysteryFiles.find("config:spear") != null, !object.has("only_with") || isRpg(), "it is there");
            }
        }
        same(files + " " + entries + " " + templates + " " + chances + " " + tags, "1 2 4 2 2", "examples");
    }

    private static void autoTrader(Scene scene) {
        Bot bot = scene.bot();
        Villager villager = cleric(scene);
        BlockPos place = scene.origin.above(3);
        var trader = Mods.traderBlock(scene, place, villager);
        Villager inside = Mods.inside(trader);
        same(offer(inside, "ranged").getResult().get(Mystery.DATA).price().getFirst().count(), 8, "with its price");
        check(!com.drehverschluss.tradescope.trader.OfferLocks.needsPlayer(offer(inside, "ranged")), "a machine can buy it, closed");
        scene.level.removeBlock(place, false);
        bot.read();
    }

    // ---------------------------------------------------------------- chance

    /** An auto trader works on its own for a long time: every closed item is paid, none is ever open, and they open one by one as soon as a player takes them. */
    private static void machine(Scene scene) {
        same(own(scene, Map.of("mystery/mine.json", OWN)), List.of(), "problems");
        Bot bot = scene.bot();
        Villager villager = cleric(scene, "cleric", "{'trader':'minecraft:cleric','levels':{'1':{'sells':[{'mystery':'tradescope:weapon','price':12,'limit':3}],'buys':[]}}}");
        BlockPos pos = scene.origin.above(3);
        ItemStack item = new ItemStack(Mods.item("easy_villagers:villager"));
        Mods.call(Mods.type("de.maxhenkel.easyvillagers.datacomponents.VillagerData"), "applyToItem", item, villager);
        scene.merchants.remove(villager);
        villager.discard();
        scene.level.setBlock(pos, BuiltInRegistries.BLOCK.get(ResourceLocation.parse("easy_villagers:auto_trader")).defaultBlockState(), 3);
        var block = scene.level.getBlockEntity(pos);
        Mods.call(block, "setVillager", item);
        Mods.call(block, "setWorkstation", net.minecraft.world.level.block.Blocks.BREWING_STAND);
        var in = (net.minecraft.world.Container) Mods.call(block, "getInputInventory");
        var out = (net.minecraft.world.Container) Mods.call(block, "getOutputInventory");
        long paid = 0, taken = 0;
        for (int round = 0; round < 40; round++) {
            for (int i = 0; i < in.getContainerSize(); i++) if (in.getItem(i).isEmpty()) in.setItem(i, new ItemStack(Items.EMERALD, 64));
            long before = count(in, Items.EMERALD);
            int closed = java.util.stream.IntStream.range(0, out.getContainerSize()).map(i -> out.getItem(i).getCount()).sum();
            var clock = (net.minecraft.world.level.storage.ServerLevelData) scene.level.getLevelData(); // it only trades every few ticks of the world
            long time = scene.level.getGameTime();
            for (int tick = 0; tick < 500; tick++) {
                clock.setGameTime(time + tick);
                Mods.call(block, "tick");
            }
            clock.setGameTime(time);
            paid += before - count(in, Items.EMERALD);
            int now = 0;
            for (int i = 0; i < out.getContainerSize(); i++) {
                ItemStack one = out.getItem(i);
                if (one.isEmpty()) continue;
                check(Mystery.isMystery(one) && one.getCount() == 1 && !isLucky(one), "in the machine: " + one);
                now++;
            }
            check(now >= closed, "something has gone");
            if (round % 2 == 0) continue;
            bot.player().getInventory().clearContent();
            for (int i = 0; i < out.getContainerSize(); i++) {
                if (out.getItem(i).isEmpty()) continue;
                bot.set(20 + i, out.getItem(i).copy());
                out.setItem(i, ItemStack.EMPTY);
            }
            taken += open("out of the machine", bot).size();
            Mods.inside(block).restock();
        }
        for (int i = 0; i < out.getContainerSize(); i++) taken += out.getItem(i).getCount();
        check(taken >= 20, "the machine has hardly traded: " + taken);
        same(paid, 12 * taken, "every one is paid");
        TestMod.LOG.info("[INFO] an auto trader has bought {} mystery goods for {} emeralds in 20000 ticks", taken, paid);
        scene.level.removeBlock(pos, false);
    }

    private static long count(net.minecraft.world.Container container, net.minecraft.world.item.Item item) {
        return java.util.stream.IntStream.range(0, container.getContainerSize()).filter(i -> container.getItem(i).is(item)).mapToLong(i -> container.getItem(i).getCount()).sum();
    }

    /** Another world, player, kind or number: other dice. The same of all four: the same dice. */
    private static void dice() {
        java.util.UUID one = new java.util.UUID(1, 2), two = new java.util.UUID(1, 3);
        java.util.function.Function<RandomSource, String> first = random -> random.nextLong() + " " + random.nextLong();
        String usual = first.apply(MysteryDice.of(5, one, "a", 7));
        same(first.apply(MysteryDice.of(5, one, "a", 7)), usual, "the same dice");
        for (RandomSource other : List.of(MysteryDice.of(6, one, "a", 7), MysteryDice.of(5, two, "a", 7), MysteryDice.of(5, one, "b", 7), MysteryDice.of(5, one, "a", 8))) check(!first.apply(other).equals(usual), "other dice fall the same way");
    }

    /** Everything in any order: bought, sent again, moved, thrown away, picked up, put away, opened. Nothing appears and nothing is lost: every closed item becomes one item. */
    /** @param rpg with coins, a limit for each day, funds and sales */
    private static void random(Scene scene, boolean rpg) {
        int steps = 40, runs = Integer.getInteger("tradescope.sequences", 1000) / 5;
        long sold = 0;
        long seed = Long.getLong("tradescope.seed", System.nanoTime());
        TestMod.LOG.info("[INFO] mystery18_random begins with {}", seed);
        Bot[] bots = {rich(scene), rich(scene)};
        Villager villager = cleric(scene);
        for (int run = 0; run < runs; run++) {
            Random random = new Random(new java.util.SplittableRandom(seed + run).nextLong());
            long bought = 0;
            if (rpg) { // a new day for everybody
                for (Bot bot : bots) bot.close();
                LimitTests.on(scene);
                com.drehverschluss.tradescope.config.ServerConfig.CURRENCY.set(com.drehverschluss.tradescope.config.ServerConfig.Money.AUTOMATIC);
                CoinTests.preset(com.drehverschluss.tradescope.config.ServerConfig.Preset.RPG);
                CoinTests.restart(scene.level.getServer());
                check(com.drehverschluss.tradescope.platform.Services.CONFIG.limitsTrades() && com.drehverschluss.tradescope.platform.Services.CONFIG.hasFunds() && com.drehverschluss.tradescope.trade.Currency.current().hasPurse(), "not with the preset");
            }
            for (Bot bot : bots) {
                bot.player().getInventory().clearContent();
                for (int i = 9; i < 12; i++) bot.set(i, rpg ? CoinTests.coins(com.drehverschluss.tradescope.coin.Coins.SILVER, 64) : new ItemStack(Items.EMERALD, 64));
                if (rpg) CoinTests.purse(bot.player(), random.nextInt(2000));
                if (random.nextBoolean()) for (int i = 14; i < 36; i++) if (random.nextInt(3) > 0) bot.set(i, new ItemStack(Items.COBBLESTONE, 64));
            }
            villager.restock();
            scene.clearGround();
            long finds = 0, money = rpg ? 2 * 3 * 640 + CoinTests.purse(bots[0].player()) + CoinTests.purse(bots[1].player()) : 2 * 3 * 64, spent = 0, worth = rpg ? 10 : 1;
            for (int step = 0; step < steps; step++) {
                Bot bot = bots[random.nextInt(2)];
                String what = "seed " + (seed + run) + ", step " + step;
                if (!(bot.player().containerMenu instanceof net.minecraft.world.inventory.MerchantMenu) && villager.getTradingPlayer() == null && random.nextBoolean()) {
                    bot.open(villager);
                    bot.read();
                    continue;
                }
                boolean trading = bot.player().containerMenu instanceof net.minecraft.world.inventory.MerchantMenu;
                int slot = random.nextInt(36), index = random.nextInt(5), count = 1 + random.nextInt(3);
                switch (random.nextInt(trading ? 8 : 5)) {
                    case 0 -> finds += open(what, bot).size();
                    case 1 -> { int other = random.nextInt(36); ItemStack a = bot.item(slot).copy(), b = bot.item(other).copy(); bot.set(slot, b).set(other, a); }
                    case 2 -> { if (Mystery.isMystery(bot.item(slot))) { bot.player().getInventory().selected = slot % 9; ItemStack thrown = bot.item(slot).copy(); bot.set(slot, ItemStack.EMPTY); bot.player().drop(thrown, false).setNoPickUpDelay(); } }
                    case 3 -> { for (ItemEntity lying : scene.ground()) lying.playerTouch(bot.player()); }
                    case 4 -> { bot.close(); bot.player().doCloseContainer(); }
                    case 5, 6 -> {
                        int price = villager.getOffers().get(index).getItemCostA().count();
                        var request = bot.request(List.of(Deals.line(bot, index, count)));
                        int used = booked(villager, index);
                        for (int again = random.nextInt(3); again >= 0; again--) bot.send(request);
                        int more = booked(villager, index) - used;
                        check(more == 0 || more == count, what + ": bought " + more + " of " + count);
                        bought += more;
                        spent += more * price * worth;
                    }
                    default -> {
                        // Shift and a click on the first offer goes on with any other goods of the same item the rest of the money is enough for, so does the game with books.
                        int[] used = new int[5];
                        for (int i = 0; i < 5; i++) used[i] = booked(villager, i);
                        bot.selectOffer(index);
                        bot.click(2, random.nextInt(9), random.nextBoolean() ? ClickType.QUICK_MOVE : ClickType.SWAP);
                        for (int i = 0; i < 5; i++) {
                            bought += booked(villager, i) - used[i];
                            spent += (booked(villager, i) - used[i]) * worth * villager.getOffers().get(i).getItemCostA().count();
                        }
                    }
                }
                bot.player().containerMenu.broadcastChanges(); // what comes back at closing is sent past the menu: nobody may touch the slots before this
                bot.read();
                long there = 0, coins = 0;
                for (Bot one : bots) {
                    List<ItemStack> all = new ArrayList<>(one.player().getInventory().items);
                    all.add(one.player().containerMenu.getCarried());
                    if (one.player().containerMenu instanceof net.minecraft.world.inventory.MerchantMenu menu) for (int i = 0; i < 2; i++) all.add(menu.getSlot(i).getItem());
                    for (ItemStack stack : all) {
                        if (Mystery.isMystery(stack) || isLucky(stack)) there += stack.getCount();
                        coins += rpg ? CoinTests.worth(stack) : Ledger.worth(stack);
                    }
                    if (rpg) coins += CoinTests.purse(one.player());
                }
                for (ItemEntity lying : scene.ground()) {
                    if (Mystery.isMystery(lying.getItem()) || isLucky(lying.getItem())) there += lying.getItem().getCount();
                    coins += rpg ? CoinTests.worth(lying.getItem()) : Ledger.worth(lying.getItem());
                }
                same(there, bought, what + ": mystery goods and finds");
                same(coins, money - spent, what + ": money");
            }
            for (Bot bot : bots) {
                bot.close();
                bot.player().doCloseContainer();
                finds += open("seed " + (seed + run) + ", the end", bot).size();
                same(closedOnes(bot), 0L, "seed " + (seed + run) + ": still closed");
            }
            long left = scene.ground().stream().filter(one -> Mystery.isMystery(one.getItem())).count();
            same(finds + left, bought, "seed " + (seed + run) + ": every closed one became exactly one item");
            sold += bought;
        }
        TestMod.LOG.info("[INFO] {} random sequences of mystery goods with {} steps, {} bought, preset {}, first seed {}", runs, (long) runs * steps, sold, rpg ? "rpg" : "vanilla", seed);
        check(sold > runs, "too few were bought to prove anything: " + sold);
    }

    private static int booked(Villager villager, int index) {
        return ((Booked) (Object) villager.getOffers().get(index)).tests$booked();
    }
}
