package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.fail;

import com.drehverschluss.tradescope.network.stall.StallGoods;
import com.drehverschluss.tradescope.network.stall.StallRequest.Action;
import com.drehverschluss.tradescope.network.stall.StallTrade;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallProgress;
import com.drehverschluss.tradescope.stall.StallShop;
import com.drehverschluss.tradescope.stall.Stalls;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;

/**
 * A stall, its owner and customers. Counts everything that is real, with the simplest arithmetic and without any code of the stall that moves something:
 * all inventories, pointers and payment slots, goods, what is paid in, earnings and the ground. Whatever happens, the sum stays the same.
 */
final class Market {
    final Scene scene;
    final Bot owner;
    final BlockPos main;
    /** Somebody clicked in the own inventory: only then another mod may have put an item into a box (Quark). */
    boolean clicked;

    Market(Scene scene, int tier) {
        this.scene = scene;
        owner = scene.bot();
        main = StallTests.floor(scene.level, scene.origin);
        Stalls.place(scene.level, main, Direction.NORTH, StallData.NEW.withTier(tier).withOwner(owner.player().getGameProfile()));
        owner.openStall(stall());
        done(owner.stall(Action.SELL_MYSELF, 0, -1, 0), "selling");
    }

    static void done(Object problem, String what) {
        if (problem != null) fail(what + " was refused: " + (problem instanceof net.minecraft.network.chat.Component text ? text.getString() + " " + text : problem));
    }

    static void refused(Object problem, String key, String what) {
        check(problem instanceof net.minecraft.network.chat.Component text && text.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents content
            && content.getKey().equals("tradescope.shop." + key), what + ": expected " + key + ", got " + problem);
    }

    /** Wherever it stands now, null if there is none. */
    StallEntity stall() {
        for (BlockPos pos : BlockPos.betweenClosed(main.offset(-3, -1, -3), main.offset(3, 1, 3))) if (scene.level.getBlockEntity(pos) instanceof StallEntity stall) return stall;
        return null;
    }

    StallShop shop() {
        return stall().shop();
    }

    StallShop.Row row(int index) {
        return shop().rows().get(index);
    }

    void end() {
        if (stall() != null) Mods.call(shop(), "takeAll"); // or the money waits for the owner of the next test
        StallTests.sweep(scene.level, main);
        scene.clearGround();
    }

    // ---------------------------------------------------------------- the owner

    /** Lays goods into a new row and sets amount and price. */
    StallShop.Row sell(ItemStack goods, int amount, ItemStack... price) {
        owner.set(9, goods);
        done(owner.stall(Action.PUT, 0, 9, goods.getCount()), "laying in " + goods);
        return price(shop().rows().getLast(), amount, price);
    }

    StallShop.Row price(StallShop.Row row, int amount, ItemStack... price) {
        done(owner.stallSave(row.id(), row.mark(), row.buys() ? row.item() : ItemStack.EMPTY, amount, price), "the price");
        return shop().row(row.id());
    }

    /** The same for an amount of money, in the smallest coin. */
    StallShop.Row sellFor(ItemStack goods, int amount, long money) {
        owner.set(9, goods);
        done(owner.stall(Action.PUT, 0, 9, goods.getCount()), "laying in " + goods);
        StallShop.Row row = shop().rows().getLast();
        done(owner.stallMoney(row.id(), row.mark(), ItemStack.EMPTY, amount, money), "the price");
        return shop().row(row.id());
    }

    /** Wants something for money, and pays in what the owner has got just for that. */
    StallShop.Row buyFor(ItemStack wanted, long money, long paidIn) {
        done(owner.stallMoney(0, 0, wanted.copyWithCount(1), wanted.getCount(), money), "wanting " + wanted);
        StallShop.Row row = shop().rows().getLast();
        if (paidIn > 0) {
            CoinTests.purse(owner.player(), CoinTests.purse(owner.player()) + paidIn);
            done(owner.stallPay(true, row.id(), paidIn), "paying in");
        }
        return shop().row(row.id());
    }

    /** Wants something and pays in what is needed. */
    StallShop.Row buy(ItemStack wanted, List<ItemStack> price, ItemStack... paidIn) {
        done(owner.stallSave(0, 0, wanted.copyWithCount(1), wanted.getCount(), price.toArray(ItemStack[]::new)), "wanting " + wanted);
        StallShop.Row row = shop().rows().getLast();
        for (int i = 0; i < paidIn.length; i++) owner.set(9 + i, paidIn[i]);
        if (paidIn.length > 0) done(owner.stall(Action.FILL, row.id(), -1, 0), "paying in");
        return shop().row(row.id());
    }

    /** Wants everything with certain properties, and pays in what is needed. */
    StallShop.Row wish(String wish, ItemStack example, int amount, List<ItemStack> price, ItemStack... paidIn) {
        done(owner.stallWish(0, 0, example.copyWithCount(1), amount, wish, price.toArray(ItemStack[]::new)), "wanting " + wish);
        StallShop.Row row = shop().rows().getLast();
        for (int i = 0; i < paidIn.length; i++) owner.set(9 + i, paidIn[i]);
        if (paidIn.length > 0) done(owner.stall(Action.FILL, row.id(), -1, 0), "paying in");
        return shop().row(row.id());
    }

    // ---------------------------------------------------------------- customers

    static StallTrade.Line line(StallShop.Row row, int bundles, int... slotsAndCounts) {
        return line(row.mark(), bundles, slotsAndCounts);
    }

    static StallTrade.Line line(long mark, int bundles, int... slotsAndCounts) {
        List<StallTrade.Use> uses = new ArrayList<>();
        for (int i = 0; i < slotsAndCounts.length; i += 2) uses.add(new StallTrade.Use(slotsAndCounts[i], slotsAndCounts[i + 1]));
        return new StallTrade.Line(mark, bundles, uses);
    }

    static StallGoods.Shown shown(Bot bot, long mark) {
        return bot.client.goods.rows().stream().filter(row -> row.mark() == mark).findFirst().orElse(null);
    }

    /** Trades, and checks that this player has exactly what the window has shown: before + what it said = after. */
    TradeReason trade(Bot bot, StallTrade.Line... lines) {
        bot.player().containerMenu.broadcastChanges(); // a tick has passed, the window is up to date
        bot.read();
        Map<Ledger.Kind, Long> expected = of(bot);
        Map<Ledger.Kind, Long> before = total();
        for (StallTrade.Line line : lines) {
            StallGoods.Shown row = bot.client.goods == null ? null : shown(bot, line.mark());
            if (row == null) continue;
            ItemStack item = bot.client.stallItems.get(line.mark());
            // With conditions the item is only an example, what goes away is what the player has chosen.
            if (row.wanted().isPresent()) for (StallTrade.Use use : line.slots()) add(expected, use.slot() < 0 || use.slot() > 35 ? ItemStack.EMPTY : bot.item(use.slot()), -use.count());
            else add(expected, item, (row.buys() ? -1L : 1L) * row.amount() * line.bundles());
            for (ItemStack pay : row.price()) add(expected, pay, (row.buys() ? 1L : -1L) * pay.getCount() * line.bundles());
            money(expected, (row.buys() ? 1L : -1L) * row.money() * line.bundles());
        }
        Map<Ledger.Kind, Long> unchanged = of(bot);
        boolean full = false;
        for (StallTrade.Line line : lines) {
            for (StallTrade.Use use : line.slots()) full |= use.slot() >= 0 && use.slot() < 36 && BoxTests.isFull(bot.item(use.slot()));
            for (StallShop.Row row : shop().rows()) if (row.mark() == line.mark()) full |= row.held().stream().anyMatch(BoxTests::isFull);
        }
        TradeReason reason = bot.stallTrade(lines);
        check(!full || !reason.ok(), "a full box went to somebody else");
        compare(withoutUsual(of(bot)), withoutUsual(reason.ok() ? expected : unchanged), "the customer after " + reason);
        compare(total(), before, "everything after a trade");
        mirror(bot, "a trade");
        return reason;
    }

    /** A pattern does not say whether the real item has data that does not count (only level 1 of {@link UsualDataTests#LEVEL_ONE} in these tests). */
    private static Map<Ledger.Kind, Long> withoutUsual(Map<Ledger.Kind, Long> count) {
        Map<Ledger.Kind, Long> all = new HashMap<>();
        boolean coins = com.drehverschluss.tradescope.trade.Currency.current().hasPurse();
        count.forEach((kind, number) -> {
            ItemStack plain = withoutUsual(new ItemStack(kind.item().builtInRegistryHolder(), 1, kind.data()));
            // As long as there are coins, one with data is something else than money. Without them both are only items.
            if (!coins && CoinTests.worth(plain) > 0) money(all, CoinTests.worth(plain) * number);
            else if (coins && CoinTests.worth(plain) > 0) all.merge(kind, number, Long::sum);
            else all.merge(new Ledger.Kind(kind.item(), plain.getComponentsPatch()), number, Long::sum);
        });
        return all;
    }

    private static ItemStack withoutUsual(ItemStack stack) {
        for (String name : new String[] {"quark:is_compass_calculated", "quark:compass_in_nether"}) {
            var type = net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_TYPE.get(net.minecraft.resources.ResourceLocation.parse(name));
            if (type != null) stack.remove(type);
        }
        ItemStack one = UsualDataTests.level(new ItemStack(stack.getItem()), 1);
        var data = net.minecraft.core.component.DataComponents.CUSTOM_DATA;
        if (!com.drehverschluss.tradescope.config.ServerConfig.USUAL_CUSTOM_DATA.get().isEmpty() && one.get(data).equals(stack.get(data))) stack.remove(data);
        return stack;
    }

    // ---------------------------------------------------------------- counting

    /** Stands for all money: purses, coins as items, prices in money and what lies in a stall. In the smallest coin of Tradescope. */
    private static final Ledger.Kind MONEY = Ledger.Kind.of(new ItemStack(net.minecraft.world.item.Items.STRUCTURE_VOID));

    static void money(Map<Ledger.Kind, Long> count, long units) {
        if (units != 0) count.merge(MONEY, units, Long::sum);
    }

    static void add(Map<Ledger.Kind, Long> count, ItemStack stack, long number) {
        if (stack.isEmpty() || number == 0) return;
        if (CoinTests.worth(stack.copyWithCount(1)) > 0) {
            money(count, CoinTests.worth(stack.copyWithCount(1)) * number);
            return;
        }
        var progress = stack.get(StallProgress.COMPONENT);
        if (progress != null) { // no client is told who has bought there, see r12_counter_is_kept_and_secret
            stack = stack.copy();
            stack.set(StallProgress.COMPONENT, new StallProgress(progress.tier(), progress.experience()));
        }
        count.merge(Ledger.Kind.of(stack), number, Long::sum);
    }

    static Map<Ledger.Kind, Long> of(Bot bot) {
        Map<Ledger.Kind, Long> count = new HashMap<>();
        if (!bot.online()) return count;
        var player = bot.player();
        money(count, CoinTests.purse(player));
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) add(count, player.getInventory().getItem(i), player.getInventory().getItem(i).getCount());
        AbstractContainerMenu menu = player.containerMenu;
        add(count, menu.getCarried(), menu.getCarried().getCount());
        if (menu != player.inventoryMenu) add(count, player.inventoryMenu.getCarried(), player.inventoryMenu.getCarried().getCount());
        for (int i = 1; i < 5; i++) add(count, player.inventoryMenu.getSlot(i).getItem(), player.inventoryMenu.getSlot(i).getItem().getCount());
        if (menu instanceof MerchantMenu) for (int i = 0; i < 3; i++) add(count, menu.getSlot(i).getItem(), menu.getSlot(i).getItem().getCount()); // here even the result would be real
        return count;
    }

    /** What really lies in the stall. */
    static Map<Ledger.Kind, Long> of(StallEntity stall) {
        Map<Ledger.Kind, Long> count = new HashMap<>();
        if (stall == null) return count;
        for (StallShop.Row row : stall.shop().rows()) for (ItemStack stack : row.held()) add(count, stack, stack.getCount());
        for (ItemStack stack : stall.shop().earnings()) add(count, stack, stack.getCount());
        money(count, stall.shop().income());
        for (StallShop.Row row : stall.shop().rows()) money(count, row.paid());
        return count;
    }

    /** What waits for the owner of a stall that is gone. */
    @SuppressWarnings("unchecked")
    static long kept(Bot bot) {
        Object kept = Mods.call(Mods.type("com.drehverschluss.tradescope.stall.KeptStalls"), "find", bot.player().server, bot.player().getUUID());
        long money = 0;
        if (kept != null) for (Object bundle : (List<Object>) Mods.call(kept, "bundles")) money += (long) Mods.call(bundle, "money");
        return money;
    }

    /** Without the stall itself. */
    Map<Ledger.Kind, Long> total() {
        Map<Ledger.Kind, Long> count = of(stall());
        for (Bot bot : scene.bots) of(bot).forEach((kind, number) -> count.merge(kind, number, Long::sum));
        money(count, kept(owner));
        for (ItemEntity entity : scene.ground()) add(count, entity.getItem(), entity.getItem().getCount());
        count.keySet().removeIf(kind -> kind.item() == Stalls.item);
        return count;
    }

    /** Every box without its data, and what is inside one by one. */
    private static Map<Ledger.Kind, Long> unpacked(Map<Ledger.Kind, Long> count) {
        Map<Ledger.Kind, Long> all = new HashMap<>();
        count.forEach((kind, number) -> unpack(all, new ItemStack(kind.item().builtInRegistryHolder(), 1, kind.data()), number));
        return all;
    }

    private static void unpack(Map<Ledger.Kind, Long> all, ItemStack stack, long number) {
        var content = stack.get(net.minecraft.core.component.DataComponents.CONTAINER);
        if (content == null) {
            add(all, stack, number);
            return;
        }
        all.merge(new Ledger.Kind(stack.getItem(), net.minecraft.core.component.DataComponentPatch.EMPTY), number, Long::sum);
        content.nonEmptyItems().forEach(inside -> unpack(all, inside, number * inside.getCount()));
    }

    static void compare(Map<Ledger.Kind, Long> now, Map<Ledger.Kind, Long> expected, String what) {
        Map<Ledger.Kind, Long> wrong = new HashMap<>(now);
        expected.forEach((kind, number) -> wrong.merge(kind, -number, Long::sum));
        wrong.values().removeIf(number -> number == 0);
        if (!wrong.isEmpty()) fail(what + ": too much (+) or too little (-): " + wrong);
    }

    /** Whatever it is: nothing is made or lost, no client shows something wrong, and the stall keeps its own rules. */
    void step(String what, Runnable action) {
        clicked = false;
        Map<Ledger.Kind, Long> before = total(), unpacked = unpacked(before);
        action.run();
        Map<Ledger.Kind, Long> after = total();
        // Then the sum with all content of the boxes is still exactly the same.
        if (clicked && Mods.loaded("quark") && !after.equals(before)) compare(unpacked(after), unpacked, what + " (content of boxes counted)");
        else compare(after, before, what);
        for (Bot bot : scene.bots) if (bot.online()) mirror(bot, what);
        rules(what);
    }

    static void mirror(Bot bot, String what) {
        bot.player().containerMenu.broadcastChanges();
        bot.read();
        String difference = bot.client.difference(bot.player());
        if (difference != null) fail(what + ": the client of " + bot.player().getScoreboardName() + " shows something else in " + bot.player().containerMenu.getClass().getSimpleName() + ", " + difference);
    }

    /** At most a stack of each thing, nothing empty, no stack shared with a player. */
    void rules(String what) {
        StallEntity stall = stall();
        if (stall == null) return;
        check(stall.shop().earnings().size() <= StallShop.EARNINGS, what + ": too many earnings");
        List<ItemStack> real = new ArrayList<>(stall.shop().earnings());
        for (StallShop.Row row : stall.shop().rows()) {
            Map<Ledger.Kind, Long> held = new HashMap<>();
            for (ItemStack stack : row.held()) add(held, stack, stack.getCount());
            held = withoutUsual(held);
            // While coins are turned off, coins with and without data lie together like everything else. Afterwards only the right ones are sold, and the owner gets all of them back.
            boolean coin = row.held().stream().anyMatch(stack -> CoinTests.worth(stack) > 0);
            check(coin || held.size() <= (row.buys() ? 2 : 1), what + ": too much in one row: " + row);
            check(row.buys() || row.count() <= row.item().getMaxStackSize(), what + ": more than a stack: " + row);
            check(coin || row.buys() || row.held().stream().allMatch(stack -> ItemStack.isSameItemSameComponents(withoutUsual(stack.copy()), withoutUsual(row.item().copy()))), what + ": other goods than the row says: " + row);
            real.addAll(row.held());
        }
        for (ItemStack stack : real) {
            check(!stack.isEmpty() && stack.getCount() <= stack.getMaxStackSize(), what + ": bad stack " + stack);
            for (Bot bot : scene.bots) for (ItemStack own : bot.player().getInventory().items) check(own != stack, what + ": the stall and a player share a stack");
        }
    }
}
