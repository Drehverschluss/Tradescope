package com.drehverschluss.tradescope.test;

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
    private int trades, refused, steps;

    private RandomStalls(Scene scene) {
        this.scene = scene;
        market = new Market(scene, 5);
        owner = market.owner;
        customers = new Bot[] {scene.bot(), scene.bot()};
    }

    static void register() {
        TestList.add("i_random_stalls", scene -> {
            ServerConfig.STALL_LOG.set(false);
            ServerConfig.USUAL_CUSTOM_DATA.set(UsualDataTests.LEVEL_ONE);
            RandomStalls test = new RandomStalls(scene);
            try {
                test.run();
            } finally {
                test.market.end();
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
        Scene.check(trades >= SEQUENCES, "too few finished trades to prove anything: " + trades);
    }

    private ItemStack item() {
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
        if (choice < 78) {
            StallTrade.Line[] lines = lines(bot);
            StallTrade request = new StallTrade(bot.containerId(), bot.client.goods.revision(), List.of(lines));
            if (random.nextInt(4) == 0) old[number] = request;
            // The customer has decided, then the owner is faster.
            if (random.nextInt(5) == 0) {
                own();
                TradeReason reason = bot.stallTrade(request);
                log.add("customer " + number + " a moment later: " + request.lines() + ": " + reason);
                return;
            }
            TradeReason reason = market.trade(bot, lines);
            log.add("customer " + number + ": " + List.of(lines) + ": " + reason);
            if (reason.ok()) trades++;
            else refused++;
        } else if (choice < 84 && old[number] != null) {
            TradeReason reason = bot.stallTrade(old[number]);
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
            if (row.buys()) collect(bot, item, row.amount() * bundles, used, uses);
            else for (ItemStack pay : row.price()) if (!pay.is(Items.EMERALD)) collect(bot, pay, pay.getCount() * bundles, used, uses);
            if (random.nextInt(25) == 0) uses.add(new StallTrade.Use(random.nextInt(40) - 2, random.nextInt(70) - 2));
            lines.add(new StallTrade.Line(row.mark(), random.nextInt(40) == 0 ? random.nextInt() : bundles, uses));
        }
        return lines.toArray(StallTrade.Line[]::new);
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
