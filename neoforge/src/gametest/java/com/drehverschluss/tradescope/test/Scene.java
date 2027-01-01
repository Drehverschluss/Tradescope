package com.drehverschluss.tradescope.test;

import com.drehverschluss.tradescope.network.TradeRequest;
import com.drehverschluss.tradescope.trade.SlotUse;
import com.drehverschluss.tradescope.trade.TradeLine;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** One test: players, merchants, and the check after every single step that nothing was made or lost. */
final class Scene implements AutoCloseable {
    final ServerLevel level;
    final BlockPos origin;
    final List<Bot> bots = new ArrayList<>();
    final List<Merchant> merchants = new ArrayList<>();
    /** Items other mods or the test itself add (or take, negative) during the next step. */
    private final List<Ledger.Booked> foreign = new ArrayList<>();
    /** Everything a test does happens in here. */
    private final AABB area;
    private int players;
    private boolean vanilla;
    /** Emeralds paid for requests during the present step, -1 if there were none: then every bundle counts for itself, like in the window of the game. */
    private long settled = -1;
    private Merchant settledWith;
    private java.util.UUID settledBy;
    /** With limits: nobody gets more of anything than a day allows, whatever happens in between. */
    final DayLedger day = new DayLedger();

    /** Time passes for everything that counts ticks. The world stands still meanwhile. */
    void pass(int ticks) {
        for (int i = 0; i < ticks; i++) {
            com.drehverschluss.tradescope.server.BusyMerchants.tick();
            com.drehverschluss.tradescope.server.ChatNotes.tick();
            com.drehverschluss.tradescope.swap.Swaps.tick();
        }
        for (Bot bot : bots) if (bot.online()) bot.read();
    }

    /** Sales only for whoever trades right now, never below half of the usual price, and only on what is sold for money. */
    private void sales(String what) {
        for (Merchant merchant : merchants) for (MerchantOffer offer : merchant.getOffers()) {
            var sale = com.drehverschluss.tradescope.sale.OfferSale.of(offer);
            if (sale == null) continue;
            int usual = offer.getItemCostA().count(), price = offer.getCostA().getCount();
            check(DayLedger.hasSales() && merchant.getTradingPlayer() != null && sale.player().get() == merchant.getTradingPlayer(), what + ": a sale without a customer: " + Deals.text(offer));
            check(Ledger.worth(offer.getCostA()) > 0 && Ledger.worth(offer.getResult()) == 0 && Deals.matching(offer) < 0, what + ": on sale: " + Deals.text(offer));
            check((2 * price >= usual || !com.drehverschluss.tradescope.platform.Services.CONFIG.limitsDiscounts()) && sale.less().signum() > 0 && sale.less().times(2).compareTo(com.drehverschluss.tradescope.trade.Fraction.of(usual)) <= 0, what + ": " + usual + " became " + price + " with " + sale.less() + " less: " + Deals.text(offer));
        }
    }

    Scene(GameTestHelper helper) {
        com.drehverschluss.tradescope.server.BusyMerchants.clear();
        com.drehverschluss.tradescope.server.ChatNotes.clear();
        com.drehverschluss.tradescope.swap.Swaps.clear();
        level = helper.getLevel();
        origin = helper.absolutePos(new BlockPos(1, 1, 1));
        area = new AABB(origin).inflate(48);
        clearGround();
    }

    @Override
    public void close() {
        for (Bot bot : bots) if (bot.online()) bot.disconnect();
        merchants.forEach(this::remove);
        clearGround();
        Files.clear(this);
        // No test knows of the orders of another one.
        Object orders = Mods.call(com.drehverschluss.tradescope.trader.RollOrders.class, "of", level.getServer());
        ((java.util.Map<?, ?>) Mods.get(orders, "orders")).clear();
        ((java.util.Map<?, ?>) Mods.get(orders, "before")).clear();
        Mods.call(orders, "tell");
    }

    private void remove(Merchant merchant) {
        if (merchant instanceof Entity entity) entity.discard();
    }

    void clearGround() {
        level.getEntitiesOfClass(ItemEntity.class, area).forEach(Entity::discard);
        level.getEntitiesOfClass(ExperienceOrb.class, area).forEach(Entity::discard); // they pile up and make the test slow
    }

    List<ItemEntity> ground() {
        return level.getEntitiesOfClass(ItemEntity.class, area, ItemEntity::isAlive);
    }

    Ledger count(boolean unpacked) {
        return Ledger.of(bots, ground(), unpacked);
    }

    void removeMerchants() {
        merchants.forEach(this::remove);
        merchants.clear();
    }

    Bot bot() {
        Bot bot = new Bot(level, "Bot" + ++players, Vec3.atBottomCenterOf(origin).add(players % 2, 0, 0));
        bots.add(bot);
        return bot;
    }

    // ---------------------------------------------------------------- merchants

    Villager villager(String profession, int merchantLevel, MerchantOffers offers) {
        Villager villager = EntityType.VILLAGER.create(level);
        villager.setVillagerData(new VillagerData(VillagerType.PLAINS, BuiltInRegistries.VILLAGER_PROFESSION.get(ResourceLocation.parse(profession)), merchantLevel));
        if (offers != null) villager.setOffers(offers);
        return place(villager);
    }

    Villager villager() {
        return villager("minecraft:farmer", 1, Deals.all());
    }

    /** A merchant of another mod (or a wandering trader), null if the mod is missing. */
    Mob mob(String type) {
        ResourceLocation id = ResourceLocation.parse(type);
        return BuiltInRegistries.ENTITY_TYPE.containsKey(id) ? place((Mob) BuiltInRegistries.ENTITY_TYPE.get(id).create(level)) : null;
    }

    <T extends Mob> T place(T mob) {
        mob.setNoAi(true);
        mob.moveTo(origin.getX() + 0.5, origin.getY(), origin.getZ() + 2.5, 180, 0);
        level.addFreshEntity(mob);
        merchants.add((Merchant) mob);
        return mob;
    }

    // ---------------------------------------------------------------- checks

    static void fail(String what) {
        throw new GameTestAssertException(what);
    }

    static void check(boolean ok, String what) {
        if (!ok) fail(what);
    }

    static void same(Object actual, Object expected, String what) {
        if (!expected.equals(actual)) fail(what + ": " + actual + ", expected " + expected);
    }

    /** During the next step something else gives the players these items (or takes them, if the number is negative). */
    void foreign(ItemStack items, int times) {
        foreign.add(new Ledger.Booked(ItemStack.EMPTY, ItemStack.EMPTY, items.copy(), times));
    }

    /** Like {@link #step}, for clicks in the vanilla menu: its result slot never hands out more than one stack, the rest of an offer is lost there. */
    void vanillaStep(String what, Runnable action) {
        vanilla = true;
        try {
            step(what, action);
        } finally {
            vanilla = false;
        }
    }

    /** Does something and proves that it neither made nor lost anything, whatever it was. */
    void step(String what, Runnable action) {
        step(what, null, () -> { action.run(); return null; });
    }

    /** Stock and first price of an offer. The price is the one before: when a player leaves, the merchant takes back all discounts. */
    private record State(int uses, ItemStack price, boolean locked) {}

    private record Before(Ledger ledger, Ledger unpacked, Map<MerchantOffer, State> offers, Map<Merchant, Integer> experience, Map<Merchant, java.util.UUID> customers) {
        int bundles(MerchantOffer offer) {
            return booked(offer) - (offers.containsKey(offer) ? offers.get(offer).uses : 0);
        }

        /** Nobody ever pays with the sign that stands for everything with certain properties, see {@link #matched}. */
        ItemStack price(MerchantOffer offer) {
            if (Deals.matching(offer) >= 0) return ItemStack.EMPTY;
            return offers.containsKey(offer) ? offers.get(offer).price : offer.getCostA();
        }
    }

    /** With limits the stock is full again after every trade. */
    private static int booked(MerchantOffer offer) {
        return ((Booked) offer).tests$booked();
    }

    private Before before() {
        Map<Merchant, java.util.UUID> customers = new IdentityHashMap<>();
        for (Merchant merchant : merchants) if (merchant.getTradingPlayer() != null) customers.put(merchant, merchant.getTradingPlayer().getUUID());
        Map<MerchantOffer, State> uses = new IdentityHashMap<>();
        Map<Merchant, Integer> experience = new IdentityHashMap<>();
        for (Merchant merchant : merchants) {
            for (MerchantOffer offer : merchant.getOffers()) uses.put(offer, new State(booked(offer), offer.getCostA(), Files.isLocked(merchant, offer)));
            experience.put(merchant, merchant.getVillagerXp());
        }
        return new Before(count(false), count(true), uses, experience, customers);
    }

    /**
     * What a request brings, worked out once more without the calculation of Tradescope: everything costs whole emeralds, only found items do not.
     *
     * @param full what everything is worth, below 0 if the player pays
     * @param paid what the merchant can pay of it
     * @param open thousandths of an emerald the player gets nothing for
     */
    private record Payout(long full, long paid, long open, boolean goods) {
        ItemStack none() {
            return new ItemStack(net.minecraft.world.item.Items.EMERALD);
        }
    }

    private static boolean isSwap(MerchantOffer offer) {
        return Ledger.worth(offer.getCostA()) > 0 && (offer.getCostB().isEmpty() || Ledger.worth(offer.getCostB()) > 0);
    }

    private Payout payout(Bot bot, List<MerchantOffer> offers, TradeRequest request) {
        if (!DayLedger.hasFunds() || !(bot.player().containerMenu instanceof net.minecraft.world.inventory.MerchantMenu menu) || !(menu.trader instanceof Entity)) return null;
        long thousandths = 0;
        boolean goods = false;
        for (TradeLine line : request.lines()) {
            if (line.offer() < 0 || line.offer() >= offers.size()) return null;
            MerchantOffer offer = offers.get(line.offer());
            long trades = line.pieces() / Deals.bundle(offer);
            boolean sells = Ledger.worth(offer.getResult()) > 0 && !isSwap(offer);
            goods |= !sells;
            if (Ledger.worth(offer.getResult()) > 0 && !sells) continue; // money for money
            thousandths += 1000 * trades * (Ledger.worth(offer.getResult()) - (Deals.matching(offer) >= 0 ? 0 : Ledger.worth(offer.getCostA())) - Ledger.worth(offer.getCostB()));
        }
        for (SlotUse use : request.found()) thousandths += (long) FoundTests.thousandths(menu, use.item()) * use.count();
        long full = Math.floorDiv(thousandths, 1000L), paid = Math.min(full, day.left(bot.player().getUUID(), menu.trader));
        return new Payout(full, paid, paid < full ? thousandths - 1000 * paid : 0, goods);
    }

    /** All experience there is for a player, also what still flies around. */
    private int experience(Bot bot) {
        return bot.player().totalExperience + level.getEntitiesOfClass(ExperienceOrb.class, area).stream().mapToInt(ExperienceOrb::getValue).sum();
    }

    /** What an honest client agrees to: the amount if the funds are short, otherwise nothing. */
    long agreement(Bot bot, TradeRequest request) {
        if (!(bot.player().containerMenu instanceof net.minecraft.world.inventory.MerchantMenu menu)) return 0;
        Payout payout = payout(bot, List.copyOf(menu.trader.getOffers()), request);
        return payout == null || payout.paid == payout.full ? 0 : payout.paid * 1000;
    }

    /** The request was carried out. */
    private void settle(String what, List<MerchantOffer> offers, TradeRequest request, Merchant merchant, Bot bot, Payout payout) {
        if (payout == null) return;
        settledWith = merchant;
        settledBy = bot.player().getUUID();
        settled = Math.max(0, settled) + Math.max(0, payout.paid);
        if (payout.paid == payout.full) {
            same(request.agreed(), 0L, what + ": agreed to less, but there was enough");
            return;
        }
        check(payout.paid > 0, what + ": the player gets nothing for it");
        same(request.agreed(), payout.paid * 1000, what + ": the player has agreed to another amount");
        for (TradeLine line : request.lines()) {
            long one = 1000 * Ledger.worth(offers.get(line.offer()).getResult());
            if (one > 0 && !isSwap(offers.get(line.offer()))) check(one > payout.open, what + ": one trade of " + Deals.text(offers.get(line.offer())) + " was given away");
        }
        foreign(payout.none(), (int) (payout.paid - payout.full));
        TestMod.shortOnes++;
    }

    private <T> T step(String what, Ledger named, Supplier<T> action) {
        Before before = before();
        settled = -1;
        T result = action.get();
        for (Bot bot : bots) bot.tick();
        List<Ledger.Booked> booked = new ArrayList<>(foreign);
        foreign.clear();
        for (Merchant merchant : merchants) {
            int gained = 0;
            for (MerchantOffer offer : merchant.getOffers()) {
                int bundles = before.bundles(offer);
                if (bundles == 0) continue;
                check(!before.offers.containsKey(offer) || !before.offers.get(offer).locked, what + ": traded a locked offer: " + Deals.text(offer));
                int most = Deals.matching(offer) >= 0 ? Deals.matching(offer) : offer.getMaxUses();
                check(bundles > 0 && offer.getUses() <= most, what + ": stock " + offer.getUses() + " of " + most);
                if (DayLedger.isOn()) {
                    if (com.drehverschluss.tradescope.platform.Services.CONFIG.steadyPrices()) same(offer.getUses(), 0, what + ": the stock is full again"); // otherwise the demand still needs to know about it
                    check(before.customers.containsKey(merchant), what + ": traded without a customer");
                    day.book(what, before.customers.get(merchant), merchant, offer, bundles);
                }
                if (settled < 0 && Ledger.worth(offer.getResult()) > 0 && !isSwap(offer) && before.customers.containsKey(merchant)) day.pay(what, before.customers.get(merchant), merchant, Ledger.worth(offer.getResult()) * bundles);
                ItemStack goods = vanilla ? offer.getResult().copyWithCount(Math.min(offer.getResult().getCount(), offer.getResult().getMaxStackSize())) : offer.getResult();
                booked.add(new Ledger.Booked(before.price(offer), offer.getCostB(), goods, bundles));
                gained += offer.getXp() * bundles;
            }
            if (merchant instanceof Villager) same(merchant.getVillagerXp() - before.experience.get(merchant), gained, what + ": experience of the villager");
        }
        if (settled > 0) for (Merchant merchant : merchants) if (settledWith == merchant) day.pay(what, settledBy, merchant, settled);
        if (DayLedger.hasFunds()) for (Bot bot : bots) if (bot.online() && bot.player().containerMenu instanceof net.minecraft.world.inventory.MerchantMenu menu && menu.trader instanceof Entity && merchants.contains(menu.trader)) {
            same(com.drehverschluss.tradescope.limit.MerchantFunds.of(bot.player(), menu.trader).money(), com.drehverschluss.tradescope.trade.Fraction.of(day.left(bot.player().getUUID(), menu.trader)), what + ": the money that is left");
        }
        String wrong = Ledger.compare(before.ledger, count(false), booked, named);
        // Another mod may have put items into a box: then the sum with all content is the same.
        if (wrong != null && Ledger.compare(before.unpacked, count(true), booked, named) != null) fail(what + ": " + wrong);
        for (Bot bot : bots) if (bot.online()) {
            String ghost = bot.client.difference(bot.player());
            if (ghost != null) { // the offhand is not part of a merchant menu, vanilla sends it a tick after closing
                bot.tick();
                ghost = bot.client.difference(bot.player());
            }
            if (ghost != null) fail(what + ": the client shows something else: " + ghost);
        }
        stacks(what);
        sales(what);
        return result;
    }

    /** No stack object is in two places, none is larger than allowed. */
    private void stacks(String what) {
        Map<ItemStack, String> seen = new IdentityHashMap<>();
        for (Merchant merchant : merchants) for (MerchantOffer offer : merchant.getOffers()) seen.put(offer.getResult(), "an offer");
        for (Bot bot : bots) {
            if (!bot.online()) continue;
            String name = bot.player().getScoreboardName();
            for (int i = 0; i < bot.player().getInventory().getContainerSize(); i++) stack(seen, bot.item(i), name + " slot " + i, what);
            AbstractContainerMenu menu = bot.player().containerMenu;
            stack(seen, menu.getCarried(), name + " cursor", what);
            if (menu != bot.player().inventoryMenu && !(menu instanceof com.drehverschluss.tradescope.stall.OwnStallMenu)) for (int i = 0; i < 3 && i < menu.slots.size(); i++) stack(seen, menu.getSlot(i).getItem(), name + " menu slot " + i, what);
        }
        for (ItemEntity entity : ground()) stack(seen, entity.getItem(), "the ground", what);
    }

    private static void stack(Map<ItemStack, String> seen, ItemStack stack, String place, String what) {
        if (stack.isEmpty()) return;
        String other = seen.put(stack, place);
        if (other != null) fail(what + ": the same stack object is in " + other + " and " + place + ": " + stack);
        if (stack.getCount() > stack.getMaxStackSize()) fail(what + ": stack too large in " + place + ": " + stack);
    }

    // ---------------------------------------------------------------- trading

    /** Found items go and emeralds come, without any offer. Everything else on the table is whole emeralds, so only their sum is rounded, for the merchant. */
    private static List<Ledger.Booked> found(Bot bot, TradeRequest request) {
        long thousandths = 0;
        List<Ledger.Booked> found = new ArrayList<>();
        for (SlotUse use : request.found()) {
            thousandths += (long) FoundTests.thousandths(bot.player().containerMenu, use.item()) * use.count();
            found.add(new Ledger.Booked(ItemStack.EMPTY, ItemStack.EMPTY, use.item().copyWithCount(1), -use.count()));
        }
        int emeralds = Math.toIntExact(Math.clamp(Math.floorDiv(thousandths, 1000L), -1_000_000L, 1_000_000L));
        if (emeralds != 0) found.add(new Ledger.Booked(ItemStack.EMPTY, ItemStack.EMPTY, new ItemStack(net.minecraft.world.item.Items.EMERALD), emeralds));
        return found;
    }

    /** Items that go because of their properties: exactly the ones the request names. */
    private static List<Ledger.Booked> matched(List<MerchantOffer> offers, TradeRequest request) {
        List<Ledger.Booked> gone = new ArrayList<>();
        for (TradeLine line : request.lines()) {
            if (line.offer() < 0 || line.offer() >= offers.size() || Deals.matching(offers.get(line.offer())) < 0) continue;
            int open = line.pieces();
            for (SlotUse use : line.slots()) { // what comes after them is for the second price, that one is counted as always
                int count = Math.min(open, use.count());
                open -= count;
                if (count > 0) gone.add(new Ledger.Booked(ItemStack.EMPTY, ItemStack.EMPTY, use.item().copyWithCount(1), -count));
            }
        }
        return gone;
    }

    /** Sends a request and checks: carried out exactly as asked and with exactly the named items, or nothing happened at all. */
    TradeReason trade(String what, Bot bot, TradeRequest request) {
        MerchantOffers offers = bot.player().containerMenu instanceof net.minecraft.world.inventory.MerchantMenu menu ? menu.trader.getOffers() : new MerchantOffers();
        List<MerchantOffer> list = List.copyOf(offers); // a trade may sort them
        int revision = bot.revision();
        Ledger named = new Ledger(), nothing = new Ledger();
        for (TradeLine line : request.lines()) for (SlotUse use : line.slots()) named.add(use.item().copyWithCount(1), use.count());
        for (Ledger.Booked one : matched(list, request)) named.add(one.result(), one.bundles()); // they are booked one by one
        List<Ledger.Booked> found = found(bot, request), matched = matched(list, request);
        Payout payout = payout(bot, list, request);
        Merchant with = bot.player().containerMenu instanceof net.minecraft.world.inventory.MerchantMenu menu ? menu.trader : null;
        int learned = with == null ? 0 : with.getVillagerXp(), experience = payout == null ? 0 : experience(bot);
        TradeReason[] reason = new TradeReason[1];
        Before before = before();
        step(what, null, () -> {
            reason[0] = bot.answer(request);
            if (reason[0].ok()) foreign.addAll(found);
            if (reason[0].ok()) foreign.addAll(matched);
            if (reason[0].ok()) settle(what, list, request, with, bot, payout);
            return reason[0];
        });
        if (reason[0].ok()) for (TradeLine line : request.lines()) if (com.drehverschluss.tradescope.sale.OfferSale.of(list.get(line.offer())) != null) TestMod.onSale++;
        if (reason[0].ok()) for (TradeLine line : request.lines()) if (com.drehverschluss.tradescope.mystery.Mystery.isSoldBy(list.get(line.offer()))) TestMod.mysteries++;
        if (reason[0].ok() && !request.found().isEmpty() && request.found().stream().anyMatch(use -> with instanceof Villager smith && com.drehverschluss.tradescope.value.FoundItems.isInDemand(use.item(), com.drehverschluss.tradescope.sale.Sales.demand(smith)))) TestMod.inDemand++;
        if (payout != null && (with.getVillagerXp() > learned || experience(bot) > experience)) check(reason[0].ok() && (payout.paid > 0 || payout.goods), what + ": experience for nothing");
        if (reason[0].ok()) for (TradeLine line : request.lines()) {
            MerchantOffer offer = list.get(line.offer());
            if (Deals.matching(offer) < 0) continue;
            int open = line.pieces();
            for (SlotUse use : line.slots()) if (open > 0) {
                open -= use.count();
                check(Files.fitsRandom(offer, use.item()), what + ": sold for its properties, but it does not have them: " + use);
            }
            TestMod.matched++;
        }
        Map<MerchantOffer, Integer> expected = new IdentityHashMap<>();
        if (reason[0].ok()) for (TradeLine line : request.lines()) expected.merge(list.get(line.offer()), line.pieces() / Deals.bundle(list.get(line.offer())), Integer::sum);
        List<Ledger.Booked> booked = new ArrayList<>(reason[0].ok() ? found : List.of());
        if (reason[0].ok()) booked.addAll(matched);
        if (reason[0].ok() && payout != null && payout.paid < payout.full) booked.add(new Ledger.Booked(ItemStack.EMPTY, ItemStack.EMPTY, payout.none(), (int) (payout.paid - payout.full)));
        for (Merchant merchant : merchants) for (MerchantOffer offer : merchant.getOffers()) {
            int bundles = before.bundles(offer);
            if (bundles != 0) booked.add(new Ledger.Booked(before.price(offer), offer.getCostB(), offer.getResult(), bundles));
            same(bundles, expected.getOrDefault(offer, 0), what + " (" + reason[0] + "): booked bundles of " + Deals.text(offer));
        }
        String wrong = Ledger.compare(before.ledger, count(false), booked, reason[0].ok() ? named : nothing);
        if (wrong != null) fail(what + " (" + reason[0] + "), other items than named: " + wrong);
        if (bot.online() && bot.player().containerMenu instanceof net.minecraft.world.inventory.MerchantMenu) same(bot.revision() - revision, reason[0].ok() ? 1 : 0, what + ": counted trades");
        return reason[0];
    }

    /** Sends it as it is, inside of a step that expects nothing. Found items that are taken count as sold. */
    void send(Bot bot, TradeRequest request) {
        if (!(bot.player().containerMenu instanceof net.minecraft.world.inventory.MerchantMenu menu)) {
            bot.send(request);
            return;
        }
        var session = com.drehverschluss.tradescope.server.MerchantSession.of(bot.player(), menu);
        int before = session.revision();
        List<Ledger.Booked> found = found(bot, request);
        List<MerchantOffer> offers = List.copyOf(menu.trader.getOffers());
        found.addAll(matched(offers, request));
        Payout payout = payout(bot, offers, request);
        bot.send(request);
        if (session.revision() > before) {
            foreign.addAll(found);
            settle("sent again", offers, request, menu.trader, bot, payout);
        }
    }

    void trade(String what, Bot bot, TradeReason expected, TradeLine... lines) {
        same(trade(what, bot, bot.request(List.of(lines))), expected, what);
    }

    void expect(String what, Bot bot, TradeRequest request, TradeReason expected) {
        same(trade(what, bot, request), expected, what);
    }

    /** The usual start: one player with wheat, tools and emeralds in front of a villager with all kinds of offers. */
    Bot customer() {
        Bot bot = bot();
        stock(bot);
        villager();
        open(bot);
        return bot;
    }

    static void stock(Bot bot) {
        bot.player().getInventory().clearContent();
        bot.set(0, new ItemStack(Items.WHEAT, 40)).set(1, new ItemStack(Items.EMERALD, 3)).set(9, new ItemStack(Items.WHEAT, 64)).set(10, new ItemStack(Items.WHEAT, 10))
            .set(11, new ItemStack(Items.EMERALD, 20)).set(12, new ItemStack(Items.EMERALD_BLOCK, 5)).set(13, new ItemStack(Items.IRON_PICKAXE)).set(14, new ItemStack(Items.COBBLESTONE, 64))
            .set(15, new ItemStack(Items.BREAD, 30));
    }

    void open(Bot bot) {
        check(bot.open((Entity) merchants.getLast()), "the merchant menu did not open");
        check(bot.client.answers.getLast().reason().ok(), "no state of the merchant after opening");
        bot.tick();
    }
}
