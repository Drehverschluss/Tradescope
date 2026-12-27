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

    private <T> T step(String what, Ledger named, Supplier<T> action) {
        Before before = before();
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
                    same(offer.getUses(), 0, what + ": the stock is full again");
                    check(before.customers.containsKey(merchant), what + ": traded without a customer");
                    day.book(what, before.customers.get(merchant), merchant, offer, bundles);
                }
                ItemStack goods = vanilla ? offer.getResult().copyWithCount(Math.min(offer.getResult().getCount(), offer.getResult().getMaxStackSize())) : offer.getResult();
                booked.add(new Ledger.Booked(before.price(offer), offer.getCostB(), goods, bundles));
                gained += offer.getXp() * bundles;
            }
            if (merchant instanceof Villager) same(merchant.getVillagerXp() - before.experience.get(merchant), gained, what + ": experience of the villager");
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
        TradeReason[] reason = new TradeReason[1];
        Before before = before();
        step(what, null, () -> {
            reason[0] = bot.answer(request);
            if (reason[0].ok()) foreign.addAll(found);
            if (reason[0].ok()) foreign.addAll(matched);
            return reason[0];
        });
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
        found.addAll(matched(List.copyOf(menu.trader.getOffers()), request));
        bot.send(request);
        if (session.revision() > before) foreign.addAll(found);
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
