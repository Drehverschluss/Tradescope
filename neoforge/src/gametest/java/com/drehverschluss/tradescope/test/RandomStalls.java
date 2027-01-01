package com.drehverschluss.tradescope.test;

import com.drehverschluss.tradescope.coin.Coins;
import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.network.stall.StallGoods;
import com.drehverschluss.tradescope.network.stall.StallRequest.Action;
import com.drehverschluss.tradescope.network.stall.StallTrade;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallShop;
import com.drehverschluss.tradescope.stall.Stalls;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;

/** I and R: random sequences at a stall, two customers while the owner does everything possible in between. Seeds as in {@link RandomTests}. */
final class RandomStalls {
    private static final int STEPS = 40;
    private static final long SEED = Long.getLong("tradescope.seed", 20261225);
    private static final int SEQUENCES = Math.max(1, Integer.getInteger("tradescope.sequences", 100_000) / 5);
    private static final Item[] KINDS = {Items.EMERALD, Items.EMERALD, Items.GOLD_INGOT, Items.WHEAT, Items.EMERALD_BLOCK, Items.ENDER_PEARL};

    private final Scene scene;
    private final Market market;
    private final Bot owner;
    private final Bot[] customers;
    private final List<String> log = new ArrayList<>();
    /** What a customer has seen some time ago. */
    private final StallTrade[] old = new StallTrade[2];
    private Random random;
    private int trades, refused, steps, putDown, takenUp;

    /** Conditions at the stall, with entries that are hidden and allowed again and levels that go up and down in between. */
    private final boolean wishes;
    private boolean hidden;
    private int halted, wished;

    /**
     * One kind of conditions, and in the simplest words what it means: that never asks the code that is tested.
     *
     * @param level  the stall needs
     * @param flame  it names the enchantment that is hidden now and then
     * @param fits   for a single piece
     */
    private record Asked(String wish, Item example, int most, int level, boolean flame, java.util.function.Predicate<ItemStack> fits) {}

    private static int enchantments(ItemStack stack) {
        return stack.getEnchantments().size();
    }

    private static boolean has(ItemStack stack, net.minecraft.resources.ResourceKey<net.minecraft.world.item.enchantment.Enchantment> key) {
        return stack.getEnchantments().keySet().stream().anyMatch(one -> one.is(key));
    }

    private static double left(ItemStack stack) {
        return stack.isDamageableItem() ? 1.0 * (stack.getMaxDamage() - stack.getDamageValue()) / stack.getMaxDamage() : 1;
    }

    private static final List<Asked> ASKED = List.of(
        new Asked("{'match':'minecraft:iron_sword'}", Items.IRON_SWORD, 3, 1, false, stack -> stack.is(Items.IRON_SWORD) && left(stack) > 0),
        new Asked("{'match':'minecraft:iron_sword','with':{'durability':100}}", Items.IRON_SWORD, 3, 1, false, stack -> stack.is(Items.IRON_SWORD) && !stack.isDamaged()),
        new Asked("{'match':'minecraft:iron_sword','with':{'durability':'0+'}}", Items.IRON_SWORD, 3, 1, false, stack -> stack.is(Items.IRON_SWORD)),
        new Asked("{'match':'minecraft:wheat'}", Items.WHEAT, 40, 1, false, stack -> stack.is(Items.WHEAT)),
        new Asked("{'match':'minecraft:bow','with':{'enchantments':'flame'}}", Items.BOW, 2, 2, true, stack -> stack.is(Items.BOW) && left(stack) > 0 && has(stack, Enchantments.FLAME)),
        new Asked("{'match':'#tradescope:groups/swords','with':{'enchantments':'none'}}", Items.DIAMOND_SWORD, 3, 3, false, stack -> (stack.is(Items.IRON_SWORD) || stack.is(Items.DIAMOND_SWORD)) && left(stack) > 0 && enchantments(stack) == 0),
        new Asked("{'match':'#tradescope:found/ranged','with':{'enchantments':{'min':2,'of':['flame','punch','power']}}}", Items.BOW, 2, 4, true, stack -> stack.is(Items.BOW) && left(stack) > 0 && enchantments(stack) >= 2),
        new Asked("{'match':'*','with':{'durability':'50+','enchantments':'none'}}", Items.BOW, 3, 5, false, stack -> !(stack.getComponentsPatch().isEmpty() && (stack.is(Items.EMERALD) || stack.is(Items.EMERALD_BLOCK))) && left(stack) >= 0.5 && enchantments(stack) == 0));

    @SuppressWarnings("unchecked")
    private ItemStack gear() {
        ItemStack stack = new ItemStack(List.of(Items.IRON_SWORD, Items.IRON_SWORD, Items.DIAMOND_SWORD, Items.BOW, Items.BOW, Items.BOW).get(random.nextInt(6)));
        if (random.nextInt(2) == 0) stack.setDamageValue(List.of(1, stack.getMaxDamage() / 3, stack.getMaxDamage() - 1, stack.getMaxDamage()).get(random.nextInt(4)));
        if (stack.is(Items.BOW)) for (var key : List.of(Enchantments.FLAME, Enchantments.PUNCH, Enchantments.POWER)) if (random.nextInt(2) == 0) stack.enchant(WantedTests.enchantment(scene, key), 1);
        if (random.nextInt(6) == 0) stack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("G" + random.nextInt(3)));
        return stack;
    }

    private static Asked asked(StallShop.Row row) {
        String wish = row.wish().toString();
        return ASKED.stream().filter(one -> com.drehverschluss.tradescope.stall.Wish.write(com.google.gson.JsonParser.parseString(one.wish.replace('\'', '"')).getAsJsonObject()).equals(wish)).findFirst().orElseThrow();
    }

    /** Can anybody sell something here right now? */
    private boolean isOpen(Asked asked) {
        return market.stall().progress().tier() >= asked.level && !(hidden && asked.flame);
    }

    private void hide(boolean now) {
        hidden = now;
        java.nio.file.Path file = Files.folder().resolve("lists").resolve("enchantments.json");
        try {
            java.nio.file.Files.createDirectories(file.getParent());
            if (now) java.nio.file.Files.writeString(file, "{\"minecraft:flame\": false}");
            else java.nio.file.Files.deleteIfExists(file);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        com.drehverschluss.tradescope.wanted.PropertyFiles.apply(scene.level.getServer());
    }

    /** Null if the owner does something else. */
    private String wish(StallEntity stall, List<StallShop.Row> rows) {
        int choice = random.nextInt(100);
        if (choice < 3) {
            hide(!hidden);
            return hidden ? "an entry is hidden" : "everything is allowed again";
        }
        if (choice < 9) {
            int tier = 1 + random.nextInt(5);
            Mods.call(stall, "setProgress", new com.drehverschluss.tradescope.stall.StallProgress(tier, com.drehverschluss.tradescope.stall.StallProgress.needed(tier)));
            return "the stall is on level " + tier + " now";
        }
        if (choice > 40) return null;
        Asked asked = ASKED.get(random.nextInt(ASKED.size()));
        List<StallShop.Row> buying = rows.stream().filter(StallShop.Row::buys).toList();
        StallShop.Row row = buying.isEmpty() || random.nextInt(3) == 0 ? null : buying.get(random.nextInt(buying.size()));
        int amount = 1 + random.nextInt(asked.most);
        ItemStack[] price = price();
        Object answer = owner.stallWish(row == null ? 0 : row.id(), row == null ? 0 : row.mark(), new ItemStack(asked.example), amount, asked.wish, price);
        if (answer == null) {
            Scene.check(isOpen(asked), "saved although it is not possible here: " + asked.wish);
            wished++;
            StallShop.Row now = row == null ? rows(stall).getLast() : stall.shop().row(row.id());
            if (random.nextInt(3) > 0) owner.stall(Action.FILL, now.id(), -1, 0);
        }
        return "asks for " + amount + " " + asked.wish + " in " + row + (answer == null ? "" : ": " + answer);
    }

    private static List<StallShop.Row> rows(StallEntity stall) {
        return stall.shop().rows();
    }

    /** Every single piece again, with the simple words from above. */
    private void checkPieces(Bot bot, StallTrade request, List<ItemStack> before, java.util.Map<Long, StallShop.Row> rows, TradeReason reason) {
        for (StallTrade.Line line : request.lines()) {
            StallShop.Row row = rows.get(line.mark());
            if (row == null || row.wish() == null) continue;
            Asked asked = asked(row);
            if (!isOpen(asked)) {
                halted++;
                Scene.check(!reason.ok(), "a trade with a row that stands still: " + asked.wish);
            }
            if (reason.ok()) for (StallTrade.Use use : line.slots()) Scene.check(asked.fits.test(before.get(use.slot())), "the stall has taken " + before.get(use.slot()) + " " + before.get(use.slot()).getComponentsPatch() + " for " + asked.wish);
        }
    }

    private TradeReason checked(Bot bot, java.util.function.Supplier<TradeReason> trade, StallTrade request) {
        List<ItemStack> before = bot.player().getInventory().items.stream().map(ItemStack::copy).toList();
        java.util.Map<Long, StallShop.Row> rows = new java.util.HashMap<>();
        if (market.stall() != null) market.shop().rows().forEach(row -> rows.put(row.mark(), row));
        TradeReason reason = trade.get();
        if (wishes) checkPieces(bot, request, before, rows, reason);
        return reason;
    }

    private static int missing;

    /** Prices in money as well, and the coins are turned off and on again in between. */
    private final boolean coins;
    private int paid, switched, wentAway;

    private RandomStalls(Scene scene, boolean wishes, boolean coins) {
        this.wishes = wishes;
        this.coins = coins;
        this.scene = scene;
        market = new Market(scene, 5);
        owner = market.owner;
        customers = new Bot[] {scene.bot(), scene.bot()};
    }

    static void register() {
        register("i_random_stalls", false, false);
        register("i_random_wishes", true, false);
        register("i_random_shops_for_money", false, true);
    }

    private static void register(String name, boolean wishes, boolean coins) {
        TestList.add(name, scene -> {
            ServerConfig.STALL_LOG.set(false);
            ServerConfig.USUAL_CUSTOM_DATA.set(UsualDataTests.LEVEL_ONE);
            if (coins) CoinTests.on(scene.level.getServer());
            if (coins && "rpg".equals(System.getenv("PRESET"))) CoinTests.preset(ServerConfig.Preset.RPG); // PRESET=rpg in the environment: with everything else a pack has
            RandomStalls test = new RandomStalls(scene, wishes, coins);
            try {
                test.run();
            } finally {
                test.market.end();
                if (test.hidden) test.hide(false);
                if (coins) CoinTests.off(scene.level.getServer());
                ServerConfig.STALL_LOG.set(true);
                ServerConfig.USUAL_CUSTOM_DATA.set(List.of());
                TestList.usualPickup();
            }
        });
    }

    private void run() {
        for (int i = 0; i < SEQUENCES; i++) {
            log.clear();
            random = new Random(SEED + i);
            TestList.pickup(i);
            ServerConfig.TRADE_FULL_BOXES.set(i % 4 == 3);
            try {
                prepare();
                for (int n = 0; n < STEPS; n++) {
                    steps++;
                    if (random.nextInt(3) > 0) supply();
                    if (random.nextInt(6) == 0) fillOrEmpty();
                    // Mostly a tick has passed since the last step, sometimes everything happens in the same one.
                    if (random.nextInt(4) > 0) for (Bot bot : scene.bots) if (!bot.player().containerMenu.stillValid(bot.player())) bot.player().closeContainer();
                    if (random.nextInt(12) == 0) {
                        withoutTheMod(n);
                        continue;
                    }
                    if (coins) {
                        purses();
                        if (random.nextInt(10) == 0) market.step("coins", this::turnCoins);
                        if (random.nextInt(8) == 0) market.step("collecting what waits", () -> { owner.close(); com.drehverschluss.tradescope.stall.Clearing.collect(owner.player()); });
                    }
                    int choice = random.nextInt(100);
                    market.step("step " + n, () -> { if (choice < 45) own(); else customer(random.nextInt(2)); });
                }
            } catch (GameTestAssertException e) {
                throw new GameTestAssertException("sequence with seed " + (SEED + i) + ": " + e.getMessage() + "\n  " + String.join("\n  ", log));
            } catch (RuntimeException e) {
                throw new IllegalStateException("sequence with seed " + (SEED + i) + "\n  " + String.join("\n  ", log), e);
            }
        }
        TestMod.LOG.info("[INFO] {} random sequences at a stall with {} steps, {} finished and {} refused trades, first seed {}", SEQUENCES, steps, trades, refused, SEED);
        TestMod.LOG.info("[INFO] {} times a mod was not there for a while", missing);
        TestMod.LOG.info("[INFO] {} times something was put down out of the hand, {} times taken into it", putDown, takenUp);
        Scene.check(putDown * 14 > SEQUENCES && takenUp * 8 > SEQUENCES, "the hand was not used enough: " + putDown + ", " + takenUp);
        if (coins) TestMod.LOG.info("[INFO] {} trades with money, coins turned off or on {} times, {} times a shop with money was gone", paid, switched, wentAway);
        if (coins) Scene.check(paid >= SEQUENCES / 2 && wentAway > SEQUENCES / 100, "too little money to prove anything: " + paid + ", " + wentAway);
        if (wishes) TestMod.LOG.info("[INFO] {} times conditions were saved, {} times somebody tried to sell where the row stood still", wished, halted);
        Scene.check(trades >= SEQUENCES, "too few finished trades to prove anything: " + trades);
    }

    /** The mod of one kind of item is not there for a while, and somebody goes on at the stall meanwhile. Afterwards everything is there once. */
    private void withoutTheMod(int n) {
        if (market.stall() == null) return;
        Item gone = KINDS[random.nextInt(KINDS.length)];
        if (gone == Items.EMERALD) return;
        String id = '"' + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(gone).toString() + '"';
        String real = id.substring(1, id.length() - 1);
        market.step("without " + real, () -> {
            log.add("the mod of " + real + " is gone");
            missing++;
            StallWishTests.replace(market, StallWishTests.renamed(CopyTests.saved(market.stall()), real, "gone:thing"));
            for (int i = random.nextInt(5); i > 0 && market.stall() != null; i--) {
                StallShop shop = market.shop();
                int row = shop.rows().isEmpty() ? 0 : shop.rows().get(random.nextInt(shop.rows().size())).id();
                boolean lost = shop.row(row) != null && shop.row(row).hasLost();
                switch (random.nextInt(7)) {
                    case 0 -> owner.stall(Action.COLLECT, 0, -1, 0);
                    case 1 -> owner.stall(Action.TAKE_OUT, row, -1, 0);
                    case 2 -> { if (!lost) owner.stall(Action.REMOVE, row, -1, 0); } // only on purpose, after a question
                    case 3 -> owner.stall(Action.FILL, row, -1, 0);
                    case 4 -> owner.stall(Action.TURN, 0, -1, 0);
                    case 5 -> owner.stall(Action.PUT, row, 9 + random.nextInt(27), 5);
                    default -> StallWishTests.replace(market, CopyTests.saved(market.stall())); // saved and loaded once more
                }
                for (Bot bot : customers) {
                    bot.close();
                    bot.openStall(market.stall());
                    for (StallShop.Row one : List.copyOf(market.shop().rows())) if (one.unread() != null && (one.unread().item() != null || one.unread().price() != null)) {
                        int slot = random.nextInt(36);
                        TradeReason reason = bot.stallTrade(Market.line(one, 1, one.buys() ? new int[] {slot, one.amount()} : new int[0]));
                        Scene.check(!reason.ok(), "a row trades without its mod: " + one);
                    }
                }
            }
            if (market.stall() == null) return;
            log.add("and it is back");
            StallWishTests.replace(market, StallWishTests.renamed(CopyTests.saved(market.stall()), "gone:thing", real));
            for (Bot bot : customers) bot.close();
        });
    }

    private static long most() {
        return ServerConfig.PURSE_LIMIT.get() * 100L + 99;
    }

    /** Somebody has more or less money than before, or a purse is nearly full. */
    private void purses() {
        for (Bot bot : scene.bots) if (random.nextInt(4) == 0) CoinTests.purse(bot.player(), switch (random.nextInt(4)) { case 0 -> 0; case 1 -> most() - random.nextInt(300); default -> random.nextInt(3000); });
    }

    private long amount() {
        return switch (random.nextInt(8)) { case 0 -> 1; case 1 -> Math.min(99_999, most()); case 2 -> 100L * (1 + random.nextInt(9)); default -> 1 + random.nextInt(400); };
    }

    /** The server starts again with the other money, nobody has a window open then. */
    private void turnCoins() {
        for (Bot bot : scene.bots) if (bot.player().containerMenu != bot.player().inventoryMenu) bot.close();
        boolean now = !com.drehverschluss.tradescope.trade.Currency.current().hasPurse();
        if (now) ServerConfig.CURRENCY.set(ServerConfig.Money.COINS);
        else ServerConfig.CURRENCY.set(ServerConfig.Money.EMERALDS);
        CoinTests.restart(scene.level.getServer());
        switched++;
        log.add(now ? "coins are turned on" : "coins are turned off");
    }

    /** Null if the owner does something else. */
    private String money(StallEntity stall, List<StallShop.Row> rows) {
        int choice = random.nextInt(100);
        StallShop.Row row = rows.isEmpty() ? null : rows.get(random.nextInt(rows.size()));
        if (choice >= 40 || row == null) return null;
        Object answer;
        String what;
        long amount = amount();
        if (choice < 12) {
            what = "wants " + amount + " bronze for " + row;
            answer = owner.stallMoney(row.id(), random.nextInt(15) == 0 ? row.mark() - 1 : row.mark(), row.buys() ? row.item() : ItemStack.EMPTY, 1 + random.nextInt(4), amount);
        } else if (choice < 18) {
            ItemStack wanted = item().copyWithCount(1);
            what = "buys " + wanted + " for " + amount + " bronze";
            answer = owner.stallMoney(0, 0, wanted, 1 + random.nextInt(Math.min(6, wanted.getMaxStackSize())), amount);
        } else {
            boolean in = choice < 32, all = random.nextBoolean();
            what = (in ? "pays in " : "takes out ") + (all ? "everything" : amount) + " at " + row;
            answer = owner.stallPay(in, row.id(), all ? 0 : amount);
        }
        return what + (answer == null ? "" : ": " + answer);
    }

    private ItemStack coin() {
        return CoinTests.coins(List.of(Coins.BRONZE, Coins.SILVER, Coins.GOLD).get(random.nextInt(3)), 1 + random.nextInt(64));
    }

    private ItemStack item() {
        if (coins && random.nextInt(6) == 0) return coin();
        if (wishes && random.nextInt(3) == 0) return gear();
        ItemStack stack = switch (random.nextInt(10)) {
            case 0 -> box();
            case 1 -> InventoryTests.named("N" + random.nextInt(2));
            case 2 -> new ItemStack(Items.IRON_PICKAXE);
            case 3 -> new ItemStack(Items.COBBLESTONE, 64);
            default -> new ItemStack(KINDS[random.nextInt(KINDS.length)], 1 + random.nextInt(64));
        };
        if (stack.isDamageableItem()) stack.setDamageValue(random.nextInt(2));
        return maybeUsual(stack.copyWithCount(Math.min(stack.getCount(), stack.getMaxStackSize())));
    }

    /** Data of another mod on it, mostly some that does not count. */
    private ItemStack maybeUsual(ItemStack stack) {
        return random.nextInt(5) > 0 ? stack : UsualDataTests.level(stack, random.nextInt(4) == 0 ? 2 : 1);
    }

    private ItemStack box() {
        return switch (random.nextInt(3)) {
            case 0 -> Deals.box(new ItemStack(Items.DIAMOND, 1 + random.nextInt(2)));
            case 1 -> BoxTests.emptyBox();
            default -> BoxTests.elsewhere("Pack " + random.nextInt(3));
        };
    }

    /** Somebody fills a backpack or empties it, wherever it is: the item stays the same. */
    private void fillOrEmpty() {
        String name = "Pack " + random.nextInt(3);
        boolean full = random.nextBoolean();
        log.add(name + (full ? " is full now" : " is empty now"));
        BoxTests.fill(name, full);
    }

    private void prepare() {
        scene.clearGround();
        if (coins) {
            ServerConfig.PURSE_LIMIT.set(random.nextInt(3) == 0 ? 20 : 99_999);
            CoinTests.on(scene.level.getServer());
            for (Bot bot : scene.bots) CoinTests.purse(bot.player(), random.nextInt(3000));
        }
        for (Bot bot : scene.bots) {
            bot.player().closeContainer();
            Market.mirror(bot, "closing"); // the game puts things out of the crafting slots back
            for (int slot = 0; slot < 5; slot++) bot.player().inventoryMenu.getSlot(slot).set(ItemStack.EMPTY);
            bot.player().getInventory().clearContent();
            int filled = random.nextInt(4) == 0 ? 97 : 45;
            for (int slot = 0; slot < 36; slot++) if (random.nextInt(100) < filled) bot.set(slot, item());
        }
        rebuild();
        old[0] = old[1] = null;
        for (int i = 0; i < 6; i++) market.step("goods", this::own);
        // Sometimes the earnings are almost full.
        if (random.nextInt(4) == 0 && market.stall() != null) Mods.call(market.shop(), "setEarnings", java.util.stream.IntStream.range(0, 24 + random.nextInt(4)).mapToObj(i -> new ItemStack(Items.COBBLESTONE, 64)).toList());
        if (market.stall() != null) for (Bot bot : customers) bot.openStall(market.stall());
    }

    /** Somebody has got what is needed here, otherwise most trades would be refused. */
    private void supply() {
        if (market.stall() == null || market.shop().rows().isEmpty()) return;
        List<StallShop.Row> rows = market.shop().rows();
        int slot = random.nextInt(24);
        Bot bot = customers[random.nextInt(2)];
        // One of all the things that are asked for
        for (StallShop.Row one : rows) for (ItemStack need : one.buys() ? List.of(one.item().copyWithCount(one.amount())) : one.price()) if (random.nextInt(3) == 0) bot.set(random.nextInt(36), maybeUsual(need.copyWithCount(Math.min(need.getMaxStackSize(), need.getCount() * 8))));
        if (wishes) for (int i = 0; i < 3; i++) bot.set(random.nextInt(36), gear());
        StallShop.Row row = rows.get(random.nextInt(rows.size()));
        for (ItemStack need : row.buys() ? List.of(row.item().copyWithCount(row.amount())) : row.price()) bot.set(slot++, maybeUsual(need.copyWithCount(Math.min(need.getMaxStackSize(), need.getCount() * (1 + random.nextInt(8))))));
        for (ItemStack need : row.buys() ? row.price() : List.of(row.item())) owner.set(slot++, maybeUsual(need.copyWithCount(1 + random.nextInt(need.getMaxStackSize()))));
    }

    /** A new stall if there is none. */
    private void rebuild() {
        if (market.stall() != null && random.nextInt(20) > 0) {
            owner.openStall(market.stall());
            return;
        }
        StallTests.floor(scene.level, scene.origin);
        scene.clearGround();
        Stalls.place(scene.level, market.main, Direction.from2DDataValue(random.nextInt(4)), StallData.NEW.withTier(1 + random.nextInt(5)).withOwner(owner.player().getGameProfile()));
        owner.openStall(market.stall());
        owner.stall(Action.SELL_MYSELF, 0, -1, 0);
    }

    private int slot(Bot bot) {
        int slot = random.nextInt(36);
        for (int i = 0; i < 36 && bot.item(slot).isEmpty(); i++) slot = (slot + 1) % 36;
        return slot;
    }

    private void own() {
        StallEntity stall = market.stall();
        if (stall == null) {
            log.add("the owner places a new stall");
            Stalls.place(scene.level, market.main, Direction.NORTH, StallData.NEW.withTier(1 + random.nextInt(5)).withOwner(owner.player().getGameProfile()));
            stall = market.stall();
        }
        if (!(owner.player().containerMenu instanceof com.drehverschluss.tradescope.stall.OwnStallMenu)) owner.openStall(stall);
        if (stall.seller() == null) owner.stall(Action.SELL_MYSELF, 0, -1, 0);
        List<StallShop.Row> rows = stall.shop().rows();
        StallShop.Row row = rows.isEmpty() ? null : rows.get(random.nextInt(rows.size()));
        String wish = wishes ? wish(stall, rows) : coins ? money(stall, rows) : null;
        if (wish != null) {
            log.add("the owner: " + wish);
            return;
        }
        if (random.nextInt(3) == 0) {
            log.add("the owner " + hand(stall, row));
            return;
        }
        int id = row == null ? 0 : row.id(), choice = random.nextInt(100), slot = slot(owner);
        Object answer;
        String what;
        if (choice < 18) {
            int count = 1 + random.nextInt(64);
            what = "puts " + count + " of " + owner.item(slot) + " into a new row";
            boolean full = BoxTests.isFull(owner.item(slot));
            answer = owner.stall(Action.PUT, 0, slot, count);
            Scene.check(!full || answer != null, "a full box lies in the stall");
        } else if (choice < 22) {
            what = "puts " + owner.item(slot) + " into " + row;
            answer = owner.stall(Action.PUT, id, slot, 64);
        } else if (choice < 36) {
            boolean one = random.nextBoolean();
            what = "fills " + (one ? "from " + slot + " " : "") + row;
            answer = owner.stall(Action.FILL, id, one ? slot : -1, one ? 1 + random.nextInt(64) : 0);
        } else if (choice < 44) {
            what = "takes out " + row;
            answer = owner.stall(Action.TAKE_OUT, id, -1, 0);
        } else if (choice < 48) {
            what = "removes " + row;
            answer = owner.stall(Action.REMOVE, id, -1, 0);
        } else if (choice < 74 && row != null) {
            ItemStack[] price = price();
            int amount = 1 + random.nextInt(random.nextInt(4) == 0 ? 64 : 4);
            what = "wants " + List.of(price) + " for " + amount + " of " + row;
            answer = owner.stallSave(id, random.nextInt(15) == 0 ? row.mark() - 1 : row.mark(), row.buys() ? row.item() : ItemStack.EMPTY, amount, price);
        } else if (choice < 86) {
            ItemStack wanted = item().copyWithCount(1);
            what = "buys " + wanted;
            answer = owner.stallSave(0, 0, wanted, 1 + random.nextInt(Math.min(6, wanted.getMaxStackSize())), price());
        } else if (choice < 92) {
            what = "collects";
            answer = owner.stall(Action.COLLECT, 0, -1, 0);
        } else if (choice < 95) {
            what = "turns";
            answer = owner.stall(Action.TURN, 0, -1, 0);
        } else if (choice < 96) {
            what = "takes down";
            answer = owner.stall(Action.TAKE_DOWN, 0, -1, 0);
        } else if (choice < 97 && random.nextBoolean()) {
            what = "/clone moves it away and back";
            answer = null;
            net.minecraft.core.BlockPos low = market.main.offset(-3, -1, -3), high = market.main.offset(3, 5, 3);
            for (String command : new String[] {"clone " + at(low) + " " + at(high) + " " + at(low.above(20)) + " replace move", "clone " + at(low.above(20)) + " " + at(high.above(20)) + " " + at(low) + " replace move"})
                scene.level.getServer().getCommands().performPrefixedCommand(scene.level.getServer().createCommandSourceStack().withLevel(scene.level).withSuppressedOutput(), command);
            Scene.check(market.stall() != null, "the stall is gone after /clone ... move");
        } else if (choice < 97) {
            what = "somebody uses /setblock";
            if (stall.shop().money() > 0) wentAway++;
            answer = null;
            scene.level.setBlock(stall.getBlockPos().above(random.nextInt(5)), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
            pickUp(random.nextBoolean() ? owner : customers[0]);
        } else {
            what = "drops something";
            answer = null;
            owner.player().getInventory().selected = random.nextInt(9);
            Market.mirror(owner, "before dropping"); // the client only drops what it sees
            owner.drop(true);
        }
        log.add("the owner " + what + (answer == null ? "" : ": " + answer));
    }

    /** With the item at the mouse, or with a click in the inventory. Now and then the client names something else than what is there. */
    private String hand(StallEntity stall, StallShop.Row row) {
        ItemStack held = owner.player().containerMenu.getCarried();
        int id = row == null ? 0 : row.id(), choice = held.isEmpty() || random.nextInt(3) == 0 ? random.nextInt(100) : 25, count = random.nextInt(3) == 0 ? 1 : 1 + random.nextInt(64);
        Object answer;
        String what;
        if (choice < 25) {
            int slot = random.nextInt(40) - 1;
            ClickType type = random.nextInt(3) > 0 ? ClickType.PICKUP : ClickType.values()[random.nextInt(ClickType.values().length)];
            market.clicked = true;
            owner.click(slot < 0 ? -999 : Math.min(slot, 35), random.nextInt(2), slot < 0 ? ClickType.PICKUP : type);
            return "clicks " + type + " on " + slot + " and has " + owner.player().containerMenu.getCarried();
        }
        if (choice < 50 && !held.isEmpty()) {
            StallShop.Row same = stall.shop().rows().stream().filter(one -> !one.buys() && com.drehverschluss.tradescope.trade.ExactOffer.fits(held, one.item())).findFirst().orElse(row);
            boolean lie = random.nextInt(10) == 0, fills = same != null && random.nextInt(4) > 0, full = BoxTests.isFull(held);
            what = (fills ? "fills with " : "puts down ") + count + " of " + held + (lie ? " and calls it something else" : "");
            answer = owner.stall(owner.containerId(), fills ? Action.FILL : Action.PUT, fills ? same.id() : random.nextInt(3) == 0 ? id : 0, com.drehverschluss.tradescope.network.stall.StallRequest.MOUSE, count, lie ? new ItemStack(Items.NETHER_STAR) : held.copyWithCount(1));
            Scene.check(!lie || answer != null, "a lie was believed");
            Scene.check(!full || answer != null, "a full box lies in the stall");
            if (answer == null) putDown++;
        } else if (choice < 75) {
            Action action = random.nextBoolean() ? Action.TAKE_UP : Action.TAKE_HALF;
            List<ItemStack> earnings = stall.shop().earnings();
            boolean earned = !earnings.isEmpty() && random.nextInt(3) == 0;
            ItemStack kind = earned ? earnings.get(random.nextInt(earnings.size())) : ItemStack.EMPTY;
            what = "takes " + action + " of " + (earned ? kind : row);
            answer = earned ? ShopHandTests.earned(owner, action, kind) : owner.stall(action, id, -1, 0);
            ItemStack now = owner.player().containerMenu.getCarried();
            Scene.check(now.isEmpty() || now.getCount() <= now.getMaxStackSize(), "too much at the mouse: " + now);
            if (now.getCount() > held.getCount()) takenUp++;
        } else if (choice < 80 && !stall.shop().earnings().isEmpty()) {
            ItemStack kind = stall.shop().earnings().get(random.nextInt(stall.shop().earnings().size()));
            what = "collects " + kind;
            answer = ShopHandTests.earned(owner, Action.COLLECT, kind);
        } else {
            int slot = slot(owner);
            boolean full = BoxTests.isFull(owner.item(slot));
            what = "sends " + owner.item(slot) + " with " + row + " in the middle";
            answer = owner.stall(Action.SEND, id, slot, owner.item(slot).getCount());
            Scene.check(!full || answer != null, "a full box lies in the stall");
        }
        return what + (answer == null ? "" : ": " + answer);
    }

    private static String at(net.minecraft.core.BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    private void pickUp(Bot bot) {
        for (ItemEntity entity : scene.ground()) {
            if (entity.getItem().is(Stalls.item)) entity.discard();
            else {
                entity.setNoPickUpDelay();
                entity.playerTouch(bot.player());
            }
        }
    }

    private ItemStack[] price() {
        // Two things while an emerald is money, one and the same as soon as there are coins (see r18_).
        if (random.nextInt(8) == 0) return new ItemStack[] {new ItemStack(Items.EMERALD, 1 + random.nextInt(4)), UsualDataTests.level(new ItemStack(Items.EMERALD, 1 + random.nextInt(4)), 1)};
        List<ItemStack> price = new ArrayList<>();
        for (int n = random.nextInt(10) == 0 ? 0 : 1 + random.nextInt(2); n > 0; n--) {
            ItemStack pay = random.nextInt(8) == 0 ? item().copyWithCount(1) : new ItemStack(KINDS[random.nextInt(KINDS.length)], 1 + random.nextInt(4));
            if (price.stream().noneMatch(one -> ItemStack.isSameItemSameComponents(one, pay))) price.add(pay);
        }
        return price.toArray(ItemStack[]::new);
    }

    private void customer(int number) {
        Bot bot = customers[number];
        if (market.stall() == null) return;
        if (!(bot.player().containerMenu instanceof com.drehverschluss.tradescope.stall.StallMenu)) bot.openStall(market.stall());
        bot.read();
        if (bot.client.goods == null || bot.client.goods.rows().isEmpty()) return;
        int choice = random.nextInt(100);
        if (choice < 78 && !bot.player().containerMenu.getCarried().isEmpty() && random.nextInt(4) > 0) {
            for (int slot = 3; slot < 39; slot++) if (!bot.player().containerMenu.getSlot(slot).hasItem()) {
                log.add("customer " + number + " puts down what is at the mouse at slot " + slot);
                market.clicked = true;
                bot.click(slot, 0, ClickType.PICKUP);
                break;
            }
        }
        if (choice < 78) {
            StallTrade.Line[] lines = lines(bot);
            StallTrade request = new StallTrade(bot.containerId(), bot.client.goods.revision(), List.of(lines));
            if (random.nextInt(4) == 0) old[number] = request;
            // The customer has decided, then the owner is faster.
            if (random.nextInt(5) == 0) {
                own();
                TradeReason reason = checked(bot, () -> bot.stallTrade(request), request);
                log.add("customer " + number + " a moment later: " + request.lines() + ": " + reason);
                return;
            }
            TradeReason reason = checked(bot, () -> market.trade(bot, lines), request);
            log.add("customer " + number + ": " + List.of(lines) + ": " + reason);
            if (reason.ok() && money(lines, bot)) paid++;
            if (reason.ok()) trades++;
            else refused++;
        } else if (choice < 84 && old[number] != null) {
            TradeReason reason = checked(bot, () -> bot.stallTrade(old[number]), old[number]);
            log.add("customer " + number + " with something old: " + old[number] + ": " + reason);
        } else if (choice < 90) {
            int slot = random.nextInt(39);
            ClickType type = ClickType.values()[random.nextInt(ClickType.values().length)];
            log.add("customer " + number + " clicks " + type + " on " + slot);
            market.clicked = true;
            bot.click(slot, random.nextInt(2), type);
        } else if (choice < 95) {
            log.add("customer " + number + " closes the window");
            bot.close();
        } else {
            log.add("customer " + number + " drops something");
            bot.player().getInventory().selected = random.nextInt(9);
            Market.mirror(bot, "before dropping");
            bot.drop(random.nextBoolean());
        }
    }

    private boolean money(StallTrade.Line[] lines, Bot bot) {
        return coins && market.stall() != null && java.util.Arrays.stream(lines).anyMatch(line -> market.shop().rows().stream().anyMatch(row -> row.mark() == line.mark() && row.money() > 0));
    }

    /** Mostly what an honest client would send, sometimes with a mistake. */
    private StallTrade.Line[] lines(Bot bot) {
        List<StallGoods.Shown> rows = bot.client.goods.rows();
        List<StallTrade.Line> lines = new ArrayList<>();
        int[] used = new int[36];
        for (int n = 1 + random.nextInt(3); n > 0 && !rows.isEmpty(); n--) {
            StallGoods.Shown row = rows.get(random.nextInt(rows.size()));
            for (int again = 0; again < 3 && row.uses() == 0; again++) row = rows.get(random.nextInt(rows.size()));
            long mark = row.mark();
            if (lines.stream().anyMatch(line -> line.mark() == mark) && random.nextInt(10) > 0) continue;
            int bundles = Math.max(1, random.nextInt(3) == 0 ? row.uses() : random.nextInt(3));
            List<StallTrade.Use> uses = new ArrayList<>();
            ItemStack item = bot.client.stallItems.get(row.mark());
            if (row.wanted().isPresent()) fitting(bot, row, row.amount() * bundles, used, uses);
            else if (row.buys()) collect(bot, item, row.amount() * bundles, used, uses);
            else for (ItemStack pay : row.price()) if (!pay.is(Items.EMERALD) || com.drehverschluss.tradescope.trade.Currency.current().hasPurse()) collect(bot, pay, pay.getCount() * bundles, used, uses);
            if (random.nextInt(25) == 0) uses.add(new StallTrade.Use(random.nextInt(40) - 2, random.nextInt(70) - 2));
            lines.add(new StallTrade.Line(row.mark(), random.nextInt(40) == 0 ? random.nextInt() : bundles, uses));
        }
        return lines.toArray(StallTrade.Line[]::new);
    }

    /** What the server has said about the items of this customer, now and then something else. */
    private void fitting(Bot bot, StallGoods.Shown row, int count, int[] used, List<StallTrade.Use> uses) {
        List<Integer> slots = new ArrayList<>();
        if (!bot.client.wanted.isEmpty()) bot.client.wanted.getLast().items().stream().filter(one -> one.slot() < 36 && !one.box() && one.offers().contains(row.mark())).forEach(one -> slots.add(one.slot()));
        if (random.nextInt(12) == 0) slots.addFirst(random.nextInt(36));
        for (int slot : slots) {
            int taken = Math.min(bot.item(slot).getCount() - used[slot], count);
            if (taken <= 0) continue;
            used[slot] += taken;
            count -= taken;
            uses.add(new StallTrade.Use(slot, taken));
        }
    }

    private static void collect(Bot bot, ItemStack like, int count, int[] used, List<StallTrade.Use> uses) {
        for (int slot = 0; slot < 36 && count > 0; slot++) {
            int free = bot.item(slot).getCount() - used[slot];
            if (free <= 0 || !com.drehverschluss.tradescope.trade.ExactOffer.fits(bot.item(slot), like)) continue;
            int taken = Math.min(free, count);
            used[slot] += taken;
            count -= taken;
            uses.add(new StallTrade.Use(slot, taken));
        }
    }
}
