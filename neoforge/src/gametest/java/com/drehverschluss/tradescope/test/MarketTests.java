package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.market.Area;
import com.drehverschluss.tradescope.market.MarketWatch;
import com.drehverschluss.tradescope.market.Markets;
import com.drehverschluss.tradescope.network.market.MarketView;
import com.drehverschluss.tradescope.network.market.PlaceQuestion;
import com.drehverschluss.tradescope.network.stall.StallRequest.Action;
import com.drehverschluss.tradescope.server.Land;
import com.drehverschluss.tradescope.stall.OwnStallMenu;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallSpace;
import com.drehverschluss.tradescope.stall.StallTrouble;
import com.drehverschluss.tradescope.stall.StallTrouble.Reason;
import com.drehverschluss.tradescope.stall.Stalls;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

/** W: marketplaces. Everybody can place a stall there and nothing else, there always is a way between the stalls, and only operators in creative mode mark them. */
final class MarketTests {
    static final String NAME = "Spawn Market";

    private MarketTests() {}

    static void register() {
        add("w1_ways_in_every_direction", MarketTests::ways);
        add("w1_known_neighbors", MarketTests::neighbors);
        add("w1_way_for_walking", MarketTests::walls);
        add("w2_plot", MarketTests::plot);
        add("w3_edge_of_an_area", MarketTests::edge);
        add("w3_uneven_ground", MarketTests::uneven);
        add("w4_one_stall_per_player", MarketTests::limit);
        add("w5_on_protected_land", MarketTests::foreignLand);
        add("w5_nothing_is_replaced", MarketTests::nothingReplaced);
        add("w5_operators_are_free", MarketTests::operators);
        add("w6_marking", MarketTests::marking);
        add("w6_only_operators_in_creative_mode", MarketTests::forgedMarking);
        add("w6_deleting_asks_first", MarketTests::deleting);
        add("w7_questions_of_the_preview", MarketTests::questions);
        add("w8_saved_with_the_world", MarketTests::saved);
        add("w2_plot_moves_the_stall", MarketTests::snapping);
        add("w10_players_sell_themselves", MarketTests::noMerchants);
        TestList.addWith("easy_villagers", "w10_no_merchant_out_of_an_item", scene -> {
            Place place = new Place(scene);
            try {
                noItems(place);
            } finally {
                place.end();
            }
        });
        add("w9_without_a_marketplace_nothing_changes", MarketTests::without);
    }

    // ---------------------------------------------------------------- helpers

    /** A floor and nothing else. */
    static final class Place {
        final Scene scene;
        final ServerLevel level;
        final BlockPos main;
        final Markets markets;

        Place(Scene scene) {
            this.scene = scene;
            level = scene.level;
            main = StallTests.floor(level, scene.origin);
            markets = Markets.of(level.getServer());
            clear();
        }

        void clear() {
            List.copyOf(markets.all().keySet()).forEach(markets::remove);
        }

        /** An area around the middle, both ends included. */
        Area area(int minX, int minZ, int maxX, int maxZ) {
            Area area = Area.of(level.dimension(), main.offset(minX, -1, minZ), main.offset(maxX, -1, maxZ));
            markets.add(NAME, area);
            return area;
        }

        StallEntity stall(Bot owner, int x, int z, Direction facing) {
            StallEntity stall = Stalls.place(level, main.offset(x, 0, z), facing, StallData.NEW.withOwner(owner.player().getGameProfile()));
            return stall;
        }

        StallTrouble check(int x, int z, Direction facing) {
            return Stalls.check(level, new Stalls.Spot(main.offset(x, 0, z), facing), StallData.NEW, null, null);
        }

        void remove(StallEntity stall) {
            Mods.call(Stalls.class, "vanish", stall);
        }

        void end() {
            MarketWatch.clear();
            clear();
            ServerConfig.MARKET_FREE_BLOCKS.set(1);
            ServerConfig.STALLS_PER_MARKET.set(1);
            for (int i = 0; i < 2; i++) StallTests.sweep(level, main);
            scene.clearGround();
        }
    }

    static void add(String name, Consumer<Place> test) {
        TestList.add(name, scene -> {
            Place place = new Place(scene);
            try {
                test.accept(place);
            } finally {
                place.end();
            }
        });
    }

    static void is(StallTrouble trouble, Reason reason, String what) {
        check((trouble == null ? null : trouble.reason()) == reason, what + ": " + trouble + ", expected " + reason);
    }

    /** The command behind the last word in the chat that can be clicked. */
    static String button(Bot bot) {
        bot.read();
        for (int i = bot.client.messages.size() - 1; i >= 0; i--) {
            String[] command = new String[1];
            bot.client.messages.get(i).visit((style, part) -> {
                if (style.getClickEvent() != null) command[0] = style.getClickEvent().getValue().substring(1);
                return java.util.Optional.empty();
            }, Style.EMPTY);
            if (command[0] != null) return command[0];
        }
        throw new IllegalStateException("nothing to click in " + bot.client.messages);
    }

    static boolean read(Bot bot, String key) {
        bot.read();
        return bot.client.messages.stream().anyMatch(message -> has(message, key));
    }

    private static boolean has(Component message, String key) {
        return message.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text && text.getKey().equals(key) || message.getSiblings().stream().anyMatch(part -> has(part, key));
    }

    // ---------------------------------------------------------------- W1

    /** Calculated in another way than the mod does: sets of blocks, straight from the rule. */
    private static Set<BlockPos> blocks(BlockPos main, Direction facing, int free) {
        Set<BlockPos> blocks = new HashSet<>();
        Direction side = facing.getClockWise();
        for (int across = -1 - free; across <= 1 + free; across++) for (int ahead = -1; ahead <= free; ahead++) blocks.add(main.relative(side, across).relative(facing, ahead));
        return blocks;
    }

    private static boolean meet(Set<BlockPos> one, Set<BlockPos> other) {
        return one.stream().anyMatch(other::contains);
    }

    /** Every place of one stall beside another, in all 16 combinations of directions, with every setting. */
    private static void ways(Place place) {
        place.area(-8, -8, 8, 8);
        Bot owner = place.scene.bot();
        int free = 0, fits = 0, all = 0;
        for (free = 0; free <= 3; free++) {
            ServerConfig.MARKET_FREE_BLOCKS.set(free);
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                StallEntity standing = place.stall(owner, 0, 0, facing);
                Set<BlockPos> foot = blocks(place.main, facing, 0), way = blocks(place.main, facing, free);
                for (int x = -7; x <= 7; x++) for (int z = -7; z <= 7; z++) for (Direction other : Direction.Plane.HORIZONTAL) {
                    BlockPos main = place.main.offset(x, 0, z);
                    Set<BlockPos> otherFoot = blocks(main, other, 0);
                    boolean expected = !meet(otherFoot, way) && !meet(foot, blocks(main, other, free));
                    StallTrouble trouble = place.check(x, z, other);
                    check((trouble == null) == expected, "free " + free + ", one looks " + facing + ", the other " + other + " at " + x + " " + z + ": expected " + (expected ? "room" : "no room") + ", got " + trouble);
                    all++;
                    if (expected) fits++;
                }
                place.remove(standing);
            }
        }
        check(fits > 1000 && all - fits > 1000, "too few cases to prove anything: " + fits + " of " + all);
        TestMod.LOG.info("[INFO] w1: {} places beside another stall, {} of them have room", all, fits);
    }

    private static void neighbors(Place place) {
        place.area(-8, -8, 8, 8);
        place.stall(place.scene.bot(), 0, 0, Direction.NORTH); // its back lies at z 1
        is(place.check(0, 3, Direction.SOUTH), null, "back to back");
        is(place.check(3, 0, Direction.NORTH), Reason.WAY_BESIDE, "side by side without a way");
        is(place.check(4, 0, Direction.NORTH), null, "side by side");
        is(place.check(0, -2, Direction.SOUTH), null, "two counters share the way between them");
        is(place.check(0, -1, Direction.SOUTH), Reason.WAY_OF_OTHER, "in the way before the counter");
        is(place.check(3, -1, Direction.EAST), Reason.WAY_OF_OTHER, "in the corner of the way");
        is(place.check(0, 2, Direction.NORTH), Reason.WAY_OF_THIS, "its own way ends at a back");
        is(place.check(0, 3, Direction.NORTH), null, "a way behind the back of the other");
        is(place.check(-1, 3, Direction.WEST), Reason.WAY_BESIDE, "a side at a back needs a way");
        is(place.check(-1, 4, Direction.WEST), null, "a side at a back with a way");
        is(place.check(-1, 2, Direction.WEST), Reason.BLOCK, "inside of the other");
        is(place.check(4, -3, Direction.NORTH), null, "corner at corner");
        StallTrouble trouble = place.check(0, -1, Direction.SOUTH);
        same(trouble.way(), new Stalls.Spot(place.main, Direction.NORTH), "the way that is shown belongs to the other");
        same(place.check(0, 2, Direction.NORTH).way(), new Stalls.Spot(place.main.offset(0, 0, 2), Direction.NORTH), "the way that is shown is the own one");
    }

    private static void walls(Place place) {
        place.area(-8, -8, 8, 8);
        Object[][] walls = {{Blocks.STONE, 0, true}, {Blocks.STONE, 1, true}, {Blocks.STONE, 2, false}, {Blocks.OAK_FENCE, 0, true}, {Blocks.WHITE_CARPET, 0, false}, {Blocks.STONE_SLAB, 0, false}, {Blocks.SHORT_GRASS, 0, false}, {Blocks.TORCH, 0, false}, {Blocks.CHEST, 0, true}};
        for (Object[] wall : walls) for (int across = -2; across <= 2; across++) {
            BlockPos at = place.main.offset(across, (int) wall[1], -1);
            place.level.setBlock(at, ((Block) wall[0]).defaultBlockState(), Block.UPDATE_CLIENTS);
            boolean blocked = (boolean) wall[2] && Math.abs(across) < 2;
            is(place.check(0, 0, Direction.NORTH), blocked ? Reason.WAY_BLOCKED : null, wall[0] + " " + wall[1] + " above the ground, " + across + " across");
            place.level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        // At the side only other stalls count: a stall may lean on a wall.
        for (int z = -2; z <= 1; z++) place.level.setBlock(place.main.offset(2, 0, z), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        is(place.check(0, 0, Direction.NORTH), null, "beside a wall");
        // Also outside of the area
        place.clear();
        place.area(-8, 0, 8, 8);
        place.level.setBlock(place.main.offset(0, 0, -1), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        is(place.check(0, 0, Direction.NORTH), Reason.WAY_BLOCKED, "a wall just outside of the area");
        ServerConfig.MARKET_FREE_BLOCKS.set(0);
        is(place.check(0, 0, Direction.NORTH), null, "without ways");
    }

    // ---------------------------------------------------------------- W2, W3

    private static void plot(Place place) {
        same(Area.of(place.level.dimension(), place.main.below(), place.main.below()), place.area(-1, -1, 1, 1), "the same block twice");
        check(place.markets.areas(place.level.dimension()).getFirst().isPlot(), "3 x 3 is no plot");
        Bot owner = place.scene.bot(), other = place.scene.bot();
        // Whatever stands around: the operator looks after the ways here.
        place.stall(other, 3, 0, Direction.NORTH);
        place.level.setBlock(place.main.offset(0, 0, -2), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        int fits = 0;
        for (Direction facing : Direction.Plane.HORIZONTAL) for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            Set<BlockPos> foot = blocks(place.main.offset(x, 0, z), facing, 0);
            boolean inside = foot.stream().allMatch(pos -> Math.abs(pos.getX() - place.main.getX()) <= 1 && Math.abs(pos.getZ() - place.main.getZ()) <= 1);
            if (foot.stream().noneMatch(pos -> Math.abs(pos.getX() - place.main.getX()) <= 1 && Math.abs(pos.getZ() - place.main.getZ()) <= 1)) continue; // beside the plot
            if (x == 2 || z == -2) continue; // the other stall and the stone
            StallTrouble trouble = place.check(x, z, facing);
            check(inside == (trouble == null), facing + " at " + x + " " + z + ": " + trouble);
            if (!inside) continue;
            fits++;
            // From every place it can stand on it turns all the way round.
            StallEntity stall = place.stall(owner, x, z, facing);
            for (int turn = 0; turn < 4; turn++) {
                StallEntity[] turned = {stall};
                StallTrouble problem = Stalls.turn(stall, stall.facing().getClockWise(), owner.player(), now -> turned[0] = now);
                check(problem == null, "turning from " + facing + " at " + x + " " + z + ", step " + turn + ": " + problem);
                stall = turned[0];
                same(place.markets.areas(place.level.dimension()).getFirst().fit(stall.spot()), Area.Fit.WHOLE, "it has left its plot");
            }
            place.remove(stall);
        }
        same(fits, 8, "places on a plot");
    }

    /** Wherever somebody points on a plot: all nine blocks, looking and turned in every direction, also with a step in the ground. */
    private static void snapping(Place place) {
        place.area(-1, -1, 1, 1);
        Area plot = place.markets.areas(place.level.dimension()).getFirst();
        ServerPlayer player = place.scene.bot().player();
        ItemStack item = Stalls.toItem(StallData.NEW);
        for (int step = 0; step < 2; step++) {
            // The second time the southern row lies one block higher.
            if (step == 1) for (int x = -1; x <= 1; x++) place.level.setBlock(place.main.offset(x, 0, 1), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            for (Direction look : Direction.Plane.HORIZONTAL) for (int turns = 0; turns < 4; turns++) for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
                int up = step == 1 && z == 1 ? 1 : 0;
                BlockPos clicked = place.main.offset(x, up, z);
                player.setYRot(look.toYRot());
                player.setXRot(40);
                Stalls.Spot spot = Stalls.spot(new net.minecraft.world.item.context.BlockPlaceContext(player, InteractionHand.MAIN_HAND, item, new BlockHitResult(Vec3.atBottomCenterOf(clicked), Direction.UP, clicked.below(), false)), turns);
                String what = "step " + step + ", looking " + look + ", turned " + turns + ", at " + x + " " + z + ": " + spot;
                Direction facing = look.getOpposite();
                for (int i = 0; i < turns; i++) facing = facing.getClockWise();
                same(spot.facing(), facing, what + ", direction");
                same(plot.fit(spot), Area.Fit.WHOLE, what);
                Set<BlockPos> foot = blocks(spot.main(), spot.facing(), 0);
                check(foot.contains(clicked), what + " does not stand where somebody points");
                boolean flat = foot.stream().allMatch(pos -> !place.level.getBlockState(pos.below()).isAir() && place.level.getBlockState(pos).isAir());
                same(Stalls.check(place.level, spot, StallData.NEW, null, null) == null, flat, what + ", room");
                if (step == 0) check(flat, what + " has no room on flat ground");
            }
        }
        // Beside the plot, and on an open market, it stands exactly where somebody points.
        for (int x = -1; x <= 1; x++) place.level.setBlock(place.main.offset(x, 0, 1), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        player.setYRot(0);
        for (int[] at : new int[][] {{2, 0}, {0, 2}, {5, 3}}) same(pointed(place, player, item, at), new Stalls.Spot(place.main.offset(at[0], 0, at[1]), Direction.NORTH), "beside the plot");
        place.clear();
        place.area(-1, -1, 2, 1);
        for (int[] at : new int[][] {{-1, 1}, {0, 0}, {2, -1}}) same(pointed(place, player, item, at), new Stalls.Spot(place.main.offset(at[0], 0, at[1]), Direction.NORTH), "on an open market");
        // With a real click into the last corner. Somebody else then finds no room anywhere on it.
        place.clear();
        place.area(-1, -1, 1, 1);
        Bot bot = place.scene.bot();
        StallTests.place(bot, place.main.offset(1, 0, 1), item.copy());
        same(StallTests.parts(place.level, place.main), StallSpace.PARTS, "parts after a click into the corner");
        check(place.level.getBlockEntity(place.main) instanceof StallEntity stall && plot.fit(stall.spot()) == Area.Fit.WHOLE, "it does not stand in the middle of the plot");
        Bot other = place.scene.bot();
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) StallTests.place(other, place.main.offset(x, 0, z), item.copy());
        same(StallTests.parts(place.level, place.main), StallSpace.PARTS, "parts on a plot that is taken");
    }

    private static Stalls.Spot pointed(Place place, ServerPlayer player, ItemStack item, int[] at) {
        BlockPos clicked = place.main.offset(at[0], 0, at[1]);
        return Stalls.spot(new net.minecraft.world.item.context.BlockPlaceContext(player, InteractionHand.MAIN_HAND, item, new BlockHitResult(Vec3.atBottomCenterOf(clicked), Direction.UP, clicked.below(), false)), 0);
    }

    // ---------------------------------------------------------------- W10

    private static Villager villager(Place place) {
        Villager villager = EntityType.VILLAGER.create(place.level);
        villager.setNoAi(true);
        villager.setVillagerData(villager.getVillagerData().setProfession(VillagerProfession.MASON).setLevel(2));
        villager.moveTo(place.main.getX() + 3.5, place.main.getY(), place.main.getZ() + 0.5, 0, 0);
        place.level.addFreshEntity(villager);
        return villager;
    }

    /** The window of an empty stall. */
    private static void open(Bot bot, StallEntity stall) {
        Mods.set(stall, StallEntity.class, "movedAt", Long.MIN_VALUE / 2); // a second has passed
        bot.close();
        bot.openStall(stall);
        if (!(bot.player().containerMenu instanceof OwnStallMenu)) bot.stall(Action.KEEP, 0, -1, 0);
        check(bot.player().containerMenu instanceof OwnStallMenu, "the window of the stall does not open");
    }

    private static boolean isOnMarket(Component problem) {
        return problem != null && has(problem, "tradescope.stall.answer.on_market");
    }

    private static void noMerchants(Place place) {
        Bot player = place.scene.bot(), operator = place.scene.bot();
        StallEntity stall = place.stall(player, 0, 0, Direction.NORTH);
        Villager villager = villager(place);
        java.util.UUID number = villager.getUUID();
        try {
            // Everywhere else as always
            open(player, stall);
            check(player.client.stall.nearby().size() == 1 && !player.client.stall.forOwners(), "without a marketplace: " + player.client.stall.nearby());
            check(player.stall(Action.TAKE_IN, villager.getId(), -1, 0) == null && stall.worker() != null, "it cannot be taken in without a marketplace");
            // Now somebody marks the place around it: the merchant stays and works, and can be let go.
            place.area(-4, -4, 4, 4);
            Bot customer = place.scene.bot();
            customer.openStall(stall);
            check(customer.player().containerMenu instanceof net.minecraft.world.inventory.MerchantMenu, "nobody can trade with a merchant who was there before");
            customer.close();
            open(player, stall);
            check(player.stall(Action.TURN, 0, -1, 0) == null, "a stall with a merchant cannot be turned any more");
            stall = (StallEntity) Mods.get(player.player().containerMenu, "stall");
            open(player, stall);
            check(player.stall(Action.DISMISS, 0, -1, 0) == null && stall.worker() == null, "the merchant cannot be let go");
            Villager out = (Villager) place.level.getEntity(number);
            check(out != null, "the merchant is not outside");
            // But nobody comes in again, whatever a client asks for.
            open(player, stall);
            check(player.client.stall.nearby().isEmpty() && player.client.stall.forOwners(), "the list on a marketplace: " + player.client.stall.nearby());
            check(isOnMarket(player.stall(Action.TAKE_IN, out.getId(), -1, 0)) && stall.worker() == null && out.isAlive(), "a player has taken it in on a marketplace");
            check(player.stall(Action.HIRE, 0, -1, 0) != null && stall.worker() == null, "a player hires a merchant");
            StallTests.op(player);
            check(isOnMarket(player.stall(Action.TAKE_IN, out.getId(), -1, 0)) && stall.worker() == null, "an operator in survival mode takes it in");
            StallTests.deop(player);
            // An operator in creative mode builds a town.
            StallTests.op(operator);
            operator.player().setGameMode(GameType.CREATIVE);
            open(operator, stall);
            check(operator.client.stall.nearby().size() == 1 && !operator.client.stall.forOwners(), "the list of an operator: " + operator.client.stall.nearby());
            check(operator.stall(Action.TAKE_IN, out.getId(), -1, 0) == null && stall.worker() != null, "an operator cannot take it in");
            open(operator, stall);
            check(operator.stall(Action.DISMISS, 0, -1, 0) == null, "an operator cannot let it go");
            open(operator, stall);
            check(operator.stall(Action.HIRE, 0, -1, 0) == null && stall.worker() != null, "an operator cannot hire");
            // Its owner can always get rid of it, and then sell there.
            open(player, stall);
            check(player.stall(Action.DISMISS, 0, -1, 0) == null, "the owner cannot let it go");
            open(player, stall);
            check(player.stall(Action.SELL_MYSELF, 0, -1, 0) == null && stall.seller() != null, "the owner cannot sell on a marketplace");
        } finally {
            StallTests.deop(player);
            StallTests.deop(operator);
            for (Bot bot : place.scene.bots) bot.close();
            place.level.getEntitiesOfClass(Villager.class, new net.minecraft.world.phys.AABB(place.main).inflate(12)).forEach(net.minecraft.world.entity.Entity::discard);
        }
    }

    /** The same with a villager in the item of Easy Villagers: it stays in the hand, and the reason is in the chat. */
    private static void noItems(Place place) {
        Bot player = place.scene.bot(), operator = place.scene.bot();
        StallEntity stall = place.stall(player, 0, 0, Direction.NORTH);
        Villager villager = villager(place);
        ItemStack item = new ItemStack(Mods.item("easy_villagers:villager"));
        Mods.call(Mods.type("de.maxhenkel.easyvillagers.datacomponents.VillagerData"), "applyToItem", item, villager);
        villager.discard();
        try {
            place.area(-4, -4, 4, 4);
            player.player().getInventory().selected = 0;
            player.set(0, item.copy());
            player.client.aboveHotbar.clear();
            player.openStall(stall);
            check(stall.worker() == null && ItemStack.matches(player.item(0), item), "a player has brought a merchant out of an item to a marketplace");
            check(read(player, "tradescope.stall.answer.on_market") && player.client.aboveHotbar.isEmpty(), "no reason in the chat: " + player.client.chat + player.client.aboveHotbar);
            StallTests.op(operator);
            operator.player().setGameMode(GameType.CREATIVE);
            operator.player().getInventory().selected = 0;
            operator.set(0, item.copy());
            operator.openStall(stall);
            check(stall.worker() != null && operator.item(0).isEmpty(), "an operator cannot bring a merchant out of an item");
            open(player, stall);
            check(player.stall(Action.DISMISS, 0, -1, 0) == null, "it cannot be let go");
            // Without the marketplace the item works again.
            place.clear();
            Mods.set(stall, StallEntity.class, "movedAt", Long.MIN_VALUE / 2);
            player.close();
            player.openStall(stall);
            check(stall.worker() != null && player.item(0).isEmpty(), "it does not work without a marketplace");
        } finally {
            StallTests.deop(operator);
            for (Bot bot : place.scene.bots) bot.close();
            place.level.getEntitiesOfClass(Villager.class, new net.minecraft.world.phys.AABB(place.main).inflate(12)).forEach(net.minecraft.world.entity.Entity::discard);
        }
    }

    private static void edge(Place place) {
        place.area(-3, -2, 2, 3);
        is(place.check(0, 0, Direction.NORTH), null, "in the middle");
        is(place.check(2, 0, Direction.NORTH), Reason.NOT_WHOLE, "one column outside");
        is(place.check(0, 3, Direction.NORTH), Reason.NOT_WHOLE, "the back outside");
        is(place.check(0, -2, Direction.NORTH), null, "the counter at the edge, people stand outside");
        is(place.check(5, 5, Direction.NORTH), null, "far outside the marketplace asks for nothing");
        // Two areas beside each other are still two.
        place.area(3, -2, 5, 3);
        is(place.check(3, 0, Direction.NORTH), Reason.NOT_WHOLE, "on two areas at once");
        // Turning: here the only free place would reach out of the area.
        place.clear();
        place.area(-3, 0, 3, 1);
        check(!place.markets.areas(place.level.dimension()).getFirst().isLargeEnough(), "2 blocks are enough");
        Bot owner = place.scene.bot();
        StallEntity stall = place.stall(owner, 0, 0, Direction.NORTH);
        is(Stalls.turn(stall, Direction.EAST, owner.player(), turned -> {}), Reason.NOT_WHOLE, "turning out of the area");
        check(!stall.isRemoved(), "it has turned");
        // A way is needed after turning as well.
        place.clear();
        place.area(-8, -8, 8, 8);
        StallEntity behind = place.stall(place.scene.bot(), 0, 2, Direction.NORTH);
        place.level.setBlock(place.main.offset(0, 0, -1), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        is(Stalls.turn(stall, Direction.SOUTH, owner.player(), turned -> {}), Reason.WAY_OF_OTHER, "turning into the way of another");
        check(!stall.isRemoved(), "it has turned");
        place.remove(behind);
        is(Stalls.turn(stall, Direction.SOUTH, owner.player(), turned -> {}), null, "turning with room");
    }

    private static void uneven(Place place) {
        Area area = place.area(-8, -8, 8, 8);
        for (int up = -5; up <= 5; up++) same(area.contains(place.main.offset(0, up - 1, 0)), Math.abs(up) <= 3, "ground " + up + " above the corners");
        Area over = Area.of(place.level.dimension(), place.main.offset(0, 5, 0), place.main.offset(4, 5, 4)), far = Area.of(place.level.dimension(), place.main.offset(0, 6, 0), place.main.offset(4, 6, 4));
        check(area.overlaps(over) && over.overlaps(area) && !area.overlaps(far) && !far.overlaps(area), "areas above each other");
    }

    // ---------------------------------------------------------------- W4

    private static void limit(Place place) {
        place.area(-8, -8, -1, 8);
        Area plot = place.area(3, 0, 5, 2);
        Bot owner = place.scene.bot();
        ServerPlayer player = owner.player();
        Stalls.Spot second = new Stalls.Spot(place.main.offset(4, 0, 0), Direction.NORTH);
        is(Land.refusal(player, second, null), null, "the first one");
        StallEntity first = place.stall(owner, -5, 0, Direction.NORTH);
        is(Land.refusal(player, second, null), Reason.MARKET_ONE, "a second one on another area of the same marketplace");
        is(Land.refusal(place.scene.bot().player(), second, null), null, "somebody else");
        // The one that stands can be turned.
        is(Land.refusal(player, new Stalls.Spot(first.getBlockPos(), Direction.SOUTH), first), null, "turning the only one");
        // With a real click, also if the client says nothing
        StallTests.place(owner, place.main.offset(4, 0, 0), Stalls.toItem(StallData.NEW));
        same(StallTests.parts(place.level, place.main), StallSpace.PARTS, "parts after a click for a second one");
        check(owner.player().getMainHandItem().is(Stalls.item) && read(owner, "tradescope.stall.trouble.market_one"), "no reason in the chat: " + owner.client.messages);
        // Another marketplace counts for itself.
        place.markets.remove(NAME, plot);
        place.markets.add("Harbor", plot);
        is(Land.refusal(player, second, null), null, "on another marketplace");
        place.markets.remove("Harbor", plot);
        place.markets.add(NAME, plot);
        ServerConfig.STALLS_PER_MARKET.set(2);
        is(Land.refusal(player, second, null), null, "two are allowed");
        StallEntity next = place.stall(owner, 4, 0, Direction.NORTH);
        is(Land.refusal(player, new Stalls.Spot(place.main.offset(-5, 0, 5), Direction.NORTH), null), Reason.MARKET_MOST, "a third one");
        ServerConfig.STALLS_PER_MARKET.set(1);
        is(Land.refusal(player, new Stalls.Spot(place.main.offset(4, 0, 1), Direction.SOUTH), next), null, "turning still works when the number has gone down");
        ServerConfig.STALLS_PER_MARKET.set(-1);
        is(Land.refusal(player, second, null), null, "no limit");
        ServerConfig.STALLS_PER_MARKET.set(0);
        is(Land.refusal(place.scene.bots.get(1).player(), second, null), Reason.MARKET_CLOSED, "none at all");
        ServerConfig.STALLS_PER_MARKET.set(1);
        // Gone by any way: there is room again.
        place.remove(next);
        place.level.setBlock(first.getBlockPos().above(3), Blocks.AIR.defaultBlockState(), 3);
        is(Land.refusal(player, second, null), null, "after the first one is gone");
    }

    // ---------------------------------------------------------------- W5

    /** Every mod that protects land says no to everything. Counts how often it was asked. */
    private static int protectedLand(Runnable action) {
        int[] asked = new int[1];
        Consumer<PlayerInteractEvent.RightClickBlock> click = event -> { asked[0]++; event.setCanceled(true); };
        Consumer<BlockEvent.EntityPlaceEvent> place = event -> { asked[0]++; event.setCanceled(true); if (event.getEntity() instanceof ServerPlayer player) player.sendSystemMessage(Component.literal("this land is protected")); };
        NeoForge.EVENT_BUS.addListener(PlayerInteractEvent.RightClickBlock.class, click);
        NeoForge.EVENT_BUS.addListener(BlockEvent.EntityPlaceEvent.class, place);
        try {
            action.run();
        } finally {
            NeoForge.EVENT_BUS.unregister(click);
            NeoForge.EVENT_BUS.unregister(place);
        }
        return asked[0];
    }

    private static void foreignLand(Place place) {
        place.area(-3, -3, 3, 3);
        Bot bot = place.scene.bot();
        for (GameType mode : new GameType[] {GameType.SURVIVAL, GameType.ADVENTURE}) {
            bot.player().setGameMode(mode);
            same(protectedLand(() -> StallTests.place(bot, place.main, Stalls.toItem(StallData.NEW))), 0, "how often the other mod was asked");
            same(StallTests.parts(place.level, place.main), StallSpace.PARTS, mode + ": parts on a marketplace");
            check(bot.player().getMainHandItem().isEmpty(), "the stall is still in the hand");
            StallEntity stall = (StallEntity) place.level.getBlockEntity(place.main);
            check(stall.look().data().isOwner(bot.player().getUUID()), "it belongs to somebody else");
            protectedLand(() -> is(Stalls.turn(stall, Direction.EAST, bot.player(), turned -> {}), null, "turning on a marketplace"));
            place.remove(place.level.getBlockEntity(place.main) instanceof StallEntity turned ? turned : (StallEntity) place.level.getBlockEntity(place.main.south()));
        }
        bot.player().setGameMode(GameType.SURVIVAL);
        // Everything else stays protected: other blocks on the marketplace, and stalls beside it.
        check(protectedLand(() -> { bot.set(0, new ItemStack(Items.COBBLESTONE, 5)); bot.player().getInventory().selected = 0; bot.use(place.main.below()); }) > 0, "nobody was asked about a block");
        check(place.level.getBlockState(place.main).isAir() && bot.item(0).getCount() == 5, "a block was placed");
        check(protectedLand(() -> StallTests.place(bot, place.main.offset(6, 0, 0), Stalls.toItem(StallData.NEW))) > 0, "nobody was asked beside the marketplace");
        same(StallTests.parts(place.level, place.main), 0, "parts beside the marketplace");
        // A chest still opens like always, and the one who protects it is asked.
        place.level.setBlock(place.main, Blocks.CHEST.defaultBlockState(), 3);
        check(protectedLand(() -> { bot.set(0, Stalls.toItem(StallData.NEW)); bot.use(place.main); }) > 0, "nobody was asked about a chest");
        same(StallTests.parts(place.level, place.main), 0, "parts after a click on a chest");
        // A stall across the edge is nobody's exception.
        place.level.setBlock(place.main, Blocks.AIR.defaultBlockState(), 3);
        protectedLand(() -> StallTests.place(bot, place.main.offset(3, 0, 0), Stalls.toItem(StallData.NEW)));
        same(StallTests.parts(place.level, place.main), 0, "parts across the edge");
        // Machines never
        var machine = net.neoforged.neoforge.common.util.FakePlayerFactory.get(place.level, bot.player().getGameProfile());
        machine.setItemInHand(InteractionHand.MAIN_HAND, Stalls.toItem(StallData.NEW));
        check(!Stalls.takesPlacing(machine, place.level, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atBottomCenterOf(place.main), Direction.UP, place.main.below(), false)), "a machine places a stall");
        machine.getInventory().clearContent();
    }

    private static void nothingReplaced(Place place) {
        Bot bot = place.scene.bot();
        for (BlockState plant : new BlockState[] {Blocks.SHORT_GRASS.defaultBlockState(), Blocks.SNOW.defaultBlockState(), Blocks.POPPY.defaultBlockState(), Blocks.LIGHT.defaultBlockState()}) {
            place.level.setBlock(place.main.offset(1, plant.is(Blocks.LIGHT) ? 3 : 0, 1), plant, Block.UPDATE_CLIENTS);
            is(place.check(0, 0, Direction.NORTH), null, "without a marketplace " + plant + " makes room");
            place.area(-3, -3, 3, 3);
            is(place.check(0, 0, Direction.NORTH), Reason.BLOCK, plant + " on a marketplace");
            StallTests.place(bot, place.main, Stalls.toItem(StallData.NEW));
            same(StallTests.parts(place.level, place.main), 0, "parts instead of " + plant);
            place.clear();
        }
    }

    private static void operators(Place place) {
        place.area(-8, -8, 8, 8);
        Bot bot = place.scene.bot();
        StallTests.op(bot);
        try {
            bot.player().setGameMode(GameType.CREATIVE);
            check(Land.isFree(bot.player()), "an operator in creative mode is not free");
            protectedLand(() -> { StallTests.place(bot, place.main, Stalls.toItem(StallData.NEW)); StallTests.place(bot, place.main.offset(4, 0, 0), Stalls.toItem(StallData.NEW)); });
            same(StallTests.parts(place.level, place.main), 2 * StallSpace.PARTS, "parts of two stalls of an operator");
            StallTests.place(bot, place.main.offset(0, 0, -2), Stalls.toItem(StallData.NEW));
            same(StallTests.parts(place.level, place.main), 2 * StallSpace.PARTS, "the way counts for operators as well");
            place.clear();
            protectedLand(() -> StallTests.place(bot, place.main.offset(-4, 0, 0), Stalls.toItem(StallData.NEW)));
            same(StallTests.parts(place.level, place.main), 3 * StallSpace.PARTS, "on protected land without a marketplace");
            bot.player().setGameMode(GameType.SURVIVAL);
            check(!Land.isFree(bot.player()), "an operator in survival mode is free");
        } finally {
            StallTests.deop(bot);
        }
    }

    // ---------------------------------------------------------------- W6

    private static void sneak(Bot bot, BlockPos ground) {
        bot.player().setShiftKeyDown(true);
        bot.use(ground);
        bot.player().setShiftKeyDown(false);
    }

    private static void marking(Place place) {
        Bot bot = place.scene.bot();
        BlockPos ground = place.main.below();
        StallTests.op(bot);
        try {
            bot.player().setGameMode(GameType.CREATIVE);
            bot.set(0, new ItemStack(Items.COBBLESTONE));
            bot.run("tradescope market edit " + NAME);
            check(place.markets.all().containsKey(NAME), "there is no marketplace");
            bot.use(ground.offset(-8, 0, -8));
            check(place.level.getBlockState(place.main.offset(-8, 0, -8)).isAir(), "marking places blocks");
            bot.use(ground.offset(-1, 0, 8));
            bot.use(ground.offset(4, 0, 0));
            bot.use(ground.offset(4, 0, 0));
            List<Area> areas = place.markets.all().get(NAME);
            same(areas, List.of(Area.of(place.level.dimension(), ground.offset(-8, 0, -8), ground.offset(-1, 0, 8)), Area.of(place.level.dimension(), ground.offset(3, 0, -1), ground.offset(5, 0, 1))), "areas");
            // Too small: the first corner stays.
            bot.use(ground.offset(2, 0, 5));
            bot.use(ground.offset(3, 0, 8));
            check(read(bot, "tradescope.market.too_small"), "nothing about the size");
            bot.use(ground.offset(4, 0, 8));
            same(place.markets.all().get(NAME).size(), 3, "areas after the second try");
            bot.use(ground.offset(0, 0, 4));
            bot.use(ground.offset(2, 0, 8));
            check(read(bot, "tradescope.market.overlaps"), "two areas on each other");
            same(place.markets.all().get(NAME).size(), 3, "areas after an overlapping one");
            // Areas of others stay.
            bot.run("tradescope market edit Harbor");
            sneak(bot, ground.offset(4, 0, 0));
            check(read(bot, "tradescope.market.belongs_to"), "nothing about the other marketplace");
            same(place.markets.all().get(NAME).size(), 3, "areas of the other marketplace");
            bot.run("tradescope market edit " + NAME.toUpperCase(java.util.Locale.ROOT));
            check(!place.markets.all().containsKey("Harbor"), "a marketplace without areas stays");
            sneak(bot, ground.offset(4, 0, 0));
            same(place.markets.all().get(NAME).size(), 2, "areas after removing one");
            // The same command again ends it, then a click is a click again.
            bot.run("tradescope market edit " + NAME);
            bot.player().setGameMode(GameType.SURVIVAL);
            bot.set(0, new ItemStack(Items.COBBLESTONE));
            bot.use(ground.offset(0, 0, 3));
            check(!place.level.getBlockState(place.main.offset(0, 0, 3)).isAir(), "marking has not ended");
            bot.run("tradescope market list");
            check(read(bot, "tradescope.market.entry"), "no list");
        } finally {
            StallTests.deop(bot);
        }
    }

    private static void forgedMarking(Place place) {
        Bot bot = place.scene.bot();
        BlockPos ground = place.main.below();
        bot.run("tradescope market edit " + NAME);
        bot.player().setGameMode(GameType.CREATIVE);
        bot.run("tradescope market edit " + NAME);
        check(place.markets.all().isEmpty(), "somebody who is no operator marks");
        StallTests.op(bot);
        try {
            bot.player().setGameMode(GameType.SURVIVAL);
            bot.run("tradescope market edit " + NAME);
            check(place.markets.all().isEmpty() && read(bot, "tradescope.market.creative_only"), "an operator marks in survival mode");
            bot.player().setGameMode(GameType.CREATIVE);
            bot.run("tradescope market edit " + NAME);
            bot.use(ground);
            StallTests.deop(bot);
            bot.use(ground);
            check(place.markets.all().get(NAME).isEmpty(), "the second corner counts for somebody who is no operator any more");
            Mods.call(Mods.type("com.drehverschluss.tradescope.market.Marking"), "look", place.level.getServer());
            check(place.markets.all().isEmpty() && read(bot, "tradescope.market.stopped"), "marking goes on");
        } finally {
            StallTests.deop(bot);
        }
    }

    private static void deleting(Place place) {
        place.area(-3, -3, 3, 3);
        Bot bot = place.scene.bot(), other = place.scene.bot();
        place.stall(other, 0, 0, Direction.NORTH);
        StallTests.op(bot);
        StallTests.op(other);
        try {
            bot.player().setGameMode(GameType.CREATIVE);
            other.player().setGameMode(GameType.CREATIVE);
            bot.run("tradescope market remove " + NAME);
            check(place.markets.all().containsKey(NAME), "deleted without asking");
            String yes = button(bot);
            other.run(yes);
            bot.run("tradescope market confirm 1");
            check(place.markets.all().containsKey(NAME), "somebody else or a wrong number has deleted it");
            bot.player().setGameMode(GameType.SURVIVAL);
            bot.run(yes);
            check(place.markets.all().containsKey(NAME), "deleted in survival mode");
            bot.player().setGameMode(GameType.CREATIVE);
            bot.run("tradescope market remove " + NAME);
            bot.run(button(bot));
            check(!place.markets.all().containsKey(NAME), "it is still there");
            same(StallTests.parts(place.level, place.main), StallSpace.PARTS, "the stall stays");
        } finally {
            StallTests.deop(bot);
            StallTests.deop(other);
        }
    }

    // ---------------------------------------------------------------- W7, W8, W9

    private static int answers(Bot bot, BlockPos main, Direction facing) {
        int before = bot.client.placeAnswers.size();
        bot.packet(PlaceQuestion.STREAM_CODEC, new PlaceQuestion(main, facing));
        bot.read();
        return bot.client.placeAnswers.size() - before;
    }

    private static void questions(Place place) {
        Bot bot = place.scene.bot();
        bot.player().teleportTo(place.level, place.main.getX() + 0.5, place.main.getY(), place.main.getZ() - 2.5, 0, 0);
        same(answers(bot, place.main, Direction.NORTH), 0, "answers without a stall in the hand");
        bot.player().setItemInHand(InteractionHand.MAIN_HAND, Stalls.toItem(StallData.NEW));
        bot.read();
        bot.client.messages.clear();
        int asked = protectedLand(() -> {
            same(answers(bot, place.main, Direction.NORTH), 1, "answers");
            for (int i = 0; i < 50; i++) same(answers(bot, place.main.offset(i % 3, 0, 0), Direction.NORTH), 0, "answers in the same tick");
        });
        same(asked, 1, "how often the other mod was asked");
        check(bot.client.placeAnswers.getLast().problem().isPresent(), "it says yes on protected land");
        check(bot.client.messages.isEmpty(), "other mods talk while somebody only looks: " + bot.client.messages);
        MarketWatch.clear();
        same(answers(bot, place.main.offset(300, 0, 0), Direction.NORTH), 0, "answers about a place far away");
        same(answers(bot, place.main, Direction.NORTH), 1, "answers");
        same(StallTests.parts(place.level, place.main), 0, "a question places nothing");
        // The real click still tells it.
        protectedLand(() -> bot.player().gameMode.useItemOn(bot.player(), place.level, bot.player().getMainHandItem(), InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atBottomCenterOf(place.main), Direction.UP, place.main.below(), false)));
        same(StallTests.parts(place.level, place.main), 0, "parts on protected land");
    }

    private static void saved(Place place) {
        Area area = place.area(-3, -3, 3, 3);
        place.stall(place.scene.bot(), 0, 0, Direction.NORTH);
        CompoundTag tag = place.markets.save(new CompoundTag(), place.level.registryAccess());
        Markets again = (Markets) Mods.call(Markets.class, "load", tag, place.level.registryAccess());
        same(again.all().get(NAME), List.of(area), "areas after a restart");
        same(again.count(place.level.getServer(), NAME, place.scene.bots.getFirst().player().getUUID(), null), 1, "stalls after a restart");
        same(again.save(new CompoundTag(), place.level.registryAccess()), tag, "saved again");
    }

    private static void without(Place place) {
        Bot bot = place.scene.bot();
        place.stall(bot, 0, 0, Direction.NORTH);
        is(place.check(3, 0, Direction.NORTH), null, "side by side");
        is(place.check(0, -2, Direction.SOUTH), null, "counter at counter");
        bot.player().setItemInHand(InteractionHand.MAIN_HAND, Stalls.toItem(StallData.NEW));
        same(Mods.call(MarketWatch.class, "view", bot.player()), MarketView.NOTHING, "what a player with a stall in the hand gets to know");
    }
}
