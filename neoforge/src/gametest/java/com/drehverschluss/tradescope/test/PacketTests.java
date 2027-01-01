package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.network.EditorDraft;
import com.drehverschluss.tradescope.network.EditorRequest;
import com.drehverschluss.tradescope.network.MysteryRequest;
import com.drehverschluss.tradescope.network.PropertyRequest;
import com.drehverschluss.tradescope.network.PurseRequest;
import com.drehverschluss.tradescope.network.PurseRequest.Chosen;
import com.drehverschluss.tradescope.network.RerollRequest;
import com.drehverschluss.tradescope.network.StallTurn;
import com.drehverschluss.tradescope.network.TemplateRequest;
import com.drehverschluss.tradescope.network.TradeRequest;
import com.drehverschluss.tradescope.network.market.PlaceQuestion;
import com.drehverschluss.tradescope.network.stall.SkinChoice;
import com.drehverschluss.tradescope.network.stall.StallMessagesSeen;
import com.drehverschluss.tradescope.network.stall.StallRequest;
import com.drehverschluss.tradescope.network.stall.StallSave;
import com.drehverschluss.tradescope.network.stall.StallTemplate;
import com.drehverschluss.tradescope.network.stall.StallTrade;
import com.drehverschluss.tradescope.network.stall.StallWriting;
import com.drehverschluss.tradescope.network.swap.OfferedItem;
import com.drehverschluss.tradescope.network.swap.SwapChoice;
import com.drehverschluss.tradescope.network.swap.SwapConfirm;
import com.drehverschluss.tradescope.network.swap.SwapLeave;
import com.drehverschluss.tradescope.network.swap.SwapOffer;
import com.drehverschluss.tradescope.network.swap.SwapPoint;
import com.drehverschluss.tradescope.network.swap.SwapSay;
import com.drehverschluss.tradescope.network.swap.SwapShow;
import com.drehverschluss.tradescope.stall.StallText;
import com.drehverschluss.tradescope.swap.Swaps;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.SlotUse;
import com.drehverschluss.tradescope.trade.TradeLine;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.TreeSet;
import java.util.function.Function;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.network.registration.PayloadRegistration;

/**
 * C6: every packet a client can send, not only those about a trade. Changed bytes, cut off, outdated, in every window, for everybody, and thousands of them at once. Nothing is ever made or
 * lost, nobody without the right changes a file, and the server never fails. A packet nobody has written down here makes the first test fail.
 */
final class PacketTests {
    private static final long SEED = Long.getLong("tradescope.seed", 20261231);
    private static final int CHANGED = Math.clamp(Integer.getInteger("tradescope.sequences", 100_000) / 40, 100, 2500);

    /** What a client could send right now, from this player. */
    private record Kind<T extends CustomPacketPayload>(CustomPacketPayload.Type<T> type, StreamCodec<RegistryFriendlyByteBuf, T> codec, Function<Bot, List<T>> samples) {}

    private static final Map<ResourceLocation, Kind<?>> KINDS = new LinkedHashMap<>();

    private PacketTests() {}

    static void register() {
        TestList.add("c6_no_packet_forgotten", PacketTests::everyPacket);
        TestList.add("c6_every_packet_changed", scene -> changed(scene, false));
        TestList.add("c6_every_packet_changed_with_coins", scene -> changed(scene, true));
        TestList.add("c6_every_packet_many_times", PacketTests::flood);
    }

    private static <T extends CustomPacketPayload> void kind(CustomPacketPayload.Type<T> type, StreamCodec<RegistryFriendlyByteBuf, T> codec, Function<Bot, List<T>> samples) {
        KINDS.put(type.id(), new Kind<>(type, codec, samples));
    }

    private static List<SlotUse> uses(Bot bot) {
        return List.of(new SlotUse(9, 1, bot.item(9).isEmpty() ? new ItemStack(Items.DIAMOND) : bot.item(9).copyWithCount(1)));
    }

    private static List<Chosen> coins() {
        return Currency.current().hasPurse() ? Chosen.of(Currency.current(), 123) : List.of(new Chosen(Items.EMERALD, 5));
    }

    static {
        String wish = "{\"match\":\"#minecraft:swords\",\"with\":{\"durability\":\"50+\"}}", farmer = "{\"trader\":\"minecraft:farmer\",\"levels\":{\"1\":{\"sells\":[{\"item\":\"minecraft:diamond\",\"count\":64,\"price\":1}]}}}";
        kind(TradeRequest.TYPE, TradeRequest.STREAM_CODEC, bot -> List.of(
            new TradeRequest(bot.containerId(), bot.revision(), List.of(new TradeLine(0, 1, new ItemStack(Items.EMERALD), ItemStack.EMPTY, new ItemStack(Items.BREAD), uses(bot)))),
            new TradeRequest(bot.containerId(), bot.revision(), List.of(), uses(bot), 1000, 1000)));
        kind(RerollRequest.TYPE, RerollRequest.STREAM_CODEC, bot -> List.of(new RerollRequest(bot.containerId(), bot.revision())));
        kind(EditorRequest.TYPE, EditorRequest.STREAM_CODEC, bot -> java.util.Arrays.stream(EditorRequest.Action.values()).map(action -> new EditorRequest(bot.containerId(), action, "")).toList());
        kind(EditorDraft.TYPE, EditorDraft.STREAM_CODEC, bot -> List.of(EditorDraft.of(bot.containerId(), "", true, farmer).getFirst(), new EditorDraft(bot.containerId(), 0, 3, "", false, farmer.getBytes())));
        kind(TemplateRequest.TYPE, TemplateRequest.STREAM_CODEC, bot -> java.util.Arrays.stream(TemplateRequest.Action.values()).map(action -> new TemplateRequest(bot.containerId(), action, "forged", wish)).toList());
        kind(PropertyRequest.TYPE, PropertyRequest.STREAM_CODEC, bot -> List.of(new PropertyRequest(bot.containerId(), ResourceLocation.parse("minecraft:custom_data"), List.of("a", "b"), "Forged", Optional.of("x.%s"), true)));
        kind(PurseRequest.TYPE, PurseRequest.STREAM_CODEC, bot -> List.of(PurseRequest.take(coins()), PurseRequest.store(10), PurseRequest.storeAll()));
        kind(MysteryRequest.TYPE, MysteryRequest.STREAM_CODEC, bot -> java.util.Arrays.stream(MysteryRequest.Action.values()).map(action -> new MysteryRequest(action, "tradescope:sword", action.ordinal() % 2 == 0, "forged", "{\"tag\":\"minecraft:swords\"}", "", "")).toList());
        kind(StallTurn.TYPE, StallTurn.STREAM_CODEC.cast(), bot -> List.of(new StallTurn(1), new StallTurn(-1), new StallTurn(Integer.MIN_VALUE), new StallTurn(Integer.MAX_VALUE)));
        kind(StallTrade.TYPE, StallTrade.STREAM_CODEC, bot -> {
            int revision = bot.client.goods == null ? 0 : bot.client.goods.revision();
            List<StallTrade> all = new ArrayList<>(List.of(new StallTrade(bot.containerId(), revision, List.of(new StallTrade.Line(1, 1, List.of(new StallTrade.Use(9, 1)))))));
            if (bot.client.goods != null) for (var row : bot.client.goods.rows()) for (StallTrade.Use use : List.of(new StallTrade.Use(9, 4), new StallTrade.Use(10, 1), new StallTrade.Use(10, 3), new StallTrade.Use(-1, 0)))
                all.add(new StallTrade(bot.containerId(), revision, List.of(new StallTrade.Line(row.mark(), 1, use.slot() < 0 ? List.of() : List.of(use)))));
            return all;
        });
        kind(StallRequest.TYPE, StallRequest.STREAM_CODEC, bot -> java.util.Arrays.stream(StallRequest.Action.values()).flatMap(action -> java.util.stream.Stream.of(
            new StallRequest(bot.containerId(), 1, action, 0, item(bot, 9)), new StallRequest(bot.containerId(), 1, action, row(bot, 0), item(bot, StallRequest.MOUSE)), new StallRequest(bot.containerId(), 1, action, row(bot, 1), Optional.empty()),
            new StallRequest(bot.containerId(), 1, action, row(bot, 2), item(bot, 10)), new StallRequest(bot.containerId(), 1, action, row(bot, 3), Optional.empty(), coins()))).toList());
        kind(StallSave.TYPE, StallSave.STREAM_CODEC, bot -> List.of(new StallSave(bot.containerId(), 1, 0, 0, new ItemStack(Items.APPLE), 5, List.of(new ItemStack(Items.EMERALD, 2)), Optional.empty()),
            new StallSave(bot.containerId(), 1, row(bot, 0), mark(bot, 0), ItemStack.EMPTY, 3, List.of(new ItemStack(Items.DIRT)), Optional.empty()), new StallSave(bot.containerId(), 1, row(bot, 1), mark(bot, 1), ItemStack.EMPTY, 2, List.of(new ItemStack(Items.EMERALD)), Optional.empty()),
            new StallSave(bot.containerId(), 1, 0, 0, new ItemStack(Items.IRON_SWORD), 1, List.of(new ItemStack(Items.EMERALD)), Optional.of(wish)), new StallSave(bot.containerId(), 1, row(bot, 1), mark(bot, 1), ItemStack.EMPTY, 1, List.of(), Optional.empty(), coins(), false)));
        kind(StallTemplate.TYPE, StallTemplate.STREAM_CODEC, bot -> java.util.Arrays.stream(StallTemplate.Action.values()).map(action -> new StallTemplate(bot.containerId(), 1, action, "forged", wish)).toList());
        kind(StallWriting.TYPE, StallWriting.STREAM_CODEC, bot -> List.of(new StallWriting(bot.containerId(), 1, StallText.EMPTY), new StallWriting(bot.containerId(), 1, new StallText(List.of(new StallText.Line("Bread \u00a7k\n\u202e", net.minecraft.world.item.DyeColor.RED, true, false))))));
        kind(SkinChoice.TYPE, SkinChoice.STREAM_CODEC, bot -> List.of(new SkinChoice(bot.containerId(), 1, ResourceLocation.parse("tradescope:wither")), new SkinChoice(bot.containerId(), 1, ResourceLocation.parse("tradescope:not_there"))));
        kind(StallMessagesSeen.TYPE, StallMessagesSeen.STREAM_CODEC, bot -> List.of(new StallMessagesSeen(1), new StallMessagesSeen(Integer.MAX_VALUE), new StallMessagesSeen(-1)));
        kind(PlaceQuestion.TYPE, PlaceQuestion.STREAM_CODEC, bot -> List.of(new PlaceQuestion(bot.player().blockPosition(), Direction.NORTH), new PlaceQuestion(bot.player().blockPosition().offset(30_000_000, 5000, -30_000_000), Direction.EAST)));
        kind(SwapOffer.TYPE, SwapOffer.STREAM_CODEC, bot -> List.of(new SwapOffer(bot.swapId(), 1, OfferedItem.of(uses(bot), bot.player().registryAccess())), new SwapOffer(bot.swapId(), 2, List.of(), coins())));
        kind(SwapConfirm.TYPE, SwapConfirm.STREAM_CODEC, bot -> List.of(new SwapConfirm(bot.swapId(), bot.client.view == null ? 0 : bot.client.view.state(), true), new SwapConfirm(bot.swapId(), -1, true)));
        kind(SwapSay.TYPE, SwapSay.STREAM_CODEC, bot -> List.of(new SwapSay(bot.swapId(), "/op Bot1"), new SwapSay(bot.swapId(), "\u00a7khello\n")));
        kind(SwapShow.TYPE, SwapShow.STREAM_CODEC, bot -> List.of(new SwapShow(bot.swapId(), true), new SwapShow(bot.swapId(), false)));
        kind(SwapPoint.TYPE, SwapPoint.STREAM_CODEC, bot -> List.of(new SwapPoint(bot.swapId(), true, 9), new SwapPoint(bot.swapId(), false, 9), new SwapPoint(bot.swapId(), false, -5)));
        kind(SwapLeave.TYPE, SwapLeave.STREAM_CODEC, bot -> List.of(new SwapLeave(bot.swapId())));
        kind(SwapChoice.TYPE, SwapChoice.STREAM_CODEC, bot -> List.of(new SwapChoice(true, true), new SwapChoice(true, false)));
    }

    private static Optional<OfferedItem> item(Bot bot, int slot) {
        ItemStack stack = slot == StallRequest.MOUSE ? bot.player().containerMenu.getCarried() : bot.item(slot);
        return Optional.of(OfferedItem.of(List.of(new SlotUse(slot, Math.max(1, stack.getCount()), stack.isEmpty() ? new ItemStack(Items.DIAMOND) : stack.copyWithCount(1))), bot.player().registryAccess()).getFirst());
    }

    /** The id of a row the owner sees, something that does not exist for everybody else. */
    private static int row(Bot bot, int index) {
        bot.read();
        return bot.client.stall == null || bot.client.stall.rows().size() <= index ? index + 1 : bot.client.stall.rows().get(index).id();
    }

    private static long mark(Bot bot, int index) {
        bot.read();
        return bot.client.stall == null || bot.client.stall.rows().size() <= index ? index + 1 : bot.client.stall.rows().get(index).mark();
    }

    // ---------------------------------------------------------------- tests

    @SuppressWarnings({"unchecked", "UnstableApiUsage"})
    private static void everyPacket(Scene scene) {
        TreeSet<String> known = new TreeSet<>(), tested = new TreeSet<>();
        ((Map<Object, Map<ResourceLocation, PayloadRegistration<?>>>) Mods.get(NetworkRegistry.class, "PAYLOAD_REGISTRATIONS")).values().forEach(all -> all.forEach((id, packet) -> {
            if (id.getNamespace().equals("tradescope") && packet.flow().orElse(PacketFlow.SERVERBOUND) == PacketFlow.SERVERBOUND) known.add(id.toString());
        }));
        KINDS.keySet().forEach(id -> tested.add(id.toString()));
        same(tested, known, "packets a client can send");
        TestMod.LOG.info("[INFO] {} packets to the server: {}", known.size(), known);
    }

    /** A shop with an owner and a customer, two players who trade with each other, a villager nobody can edit. */
    private static final class Place {
        final Scene scene;
        final Market market;
        final Bot customer, one, two;
        final Map<String, String> files;
        final Random random = new Random(SEED);
        final List<byte[]> old = new ArrayList<>();
        final List<Kind<?>> oldKinds = new ArrayList<>();
        int sent, read, done;
        final Map<String, Integer> what = new java.util.TreeMap<>();

        Place(Scene scene, boolean coins) {
            this.scene = scene;
            if (coins) CoinTests.on(scene.level.getServer());
            market = new Market(scene, 5);
            goods();
            customer = scene.bot();
            one = scene.bot();
            two = scene.bot();
            stock();
            files = Files.all();
        }

        private void goods() {
            market.sell(new ItemStack(Items.BREAD, 64), 2, new ItemStack(Items.EMERALD));
            if (Currency.current().hasPurse()) market.sellFor(new ItemStack(Items.DIAMOND, 30), 1, 35);
            else market.sell(new ItemStack(Items.DIAMOND, 30), 1, new ItemStack(Items.EMERALD, 3));
            market.buy(new ItemStack(Items.WHEAT, 4), List.of(new ItemStack(Items.EMERALD)), new ItemStack(Items.EMERALD, 40));
        }

        /** The owner has taken everything out and the shop down, as it is allowed. */
        void again() {
            stock();
            com.drehverschluss.tradescope.stall.Stalls.place(scene.level, market.main, Direction.NORTH, com.drehverschluss.tradescope.stall.StallData.NEW.withTier(5).withOwner(market.owner.player().getGameProfile()));
            market.owner.openStall(market.stall());
            Market.done(market.owner.stall(StallRequest.Action.SELL_MYSELF, 0, -1, 0), "selling");
            goods();
            stock();
        }

        void stock() {
            for (Bot bot : scene.bots) {
                bot.player().containerMenu.setCarried(ItemStack.EMPTY);
                bot.player().getInventory().clearContent();
                bot.set(9, new ItemStack(Items.WHEAT, 64)).set(10, new ItemStack(Items.EMERALD, 64)).set(11, new ItemStack(Items.IRON_SWORD)).set(12, Deals.box(new ItemStack(Items.DIAMOND, 3)));
                if (Currency.current().hasPurse()) CoinTests.purse(bot.player(), 3000);
            }
        }

        /** Every window once more, so that the numbers in the packets are right. */
        void open(String window) {
            if (market.stall() == null) again();
            for (Bot bot : List.of(customer, one, two, market.owner)) if (bot.swapId() >= 0) bot.leave();
            for (Bot bot : scene.bots) if (bot.player().containerMenu != bot.player().inventoryMenu) bot.close();
            switch (window) {
                case "shop" -> customer.openStall(market.stall());
                case "own shop" -> {
                    market.owner.openStall(market.stall());
                    if (market.owner.client.stall == null) market.owner.stall(StallRequest.Action.KEEP, 0, -1, 0);
                }
                case "players" -> {
                    one.goHome();
                    two.player().teleportTo(scene.level, one.player().getX(), one.player().getY(), one.player().getZ() + 1.5, 0, 0);
                    for (Bot bot : List.of(one, two)) bot.settings(true, false);
                    trade(one, two);
                }
                default -> {}
            }
            check(isOpen(window), window + " is not open"); // otherwise all of this would prove nothing
        }

        boolean isOpen(String window) {
            return switch (window) {
                case "shop" -> customer.player().containerMenu instanceof com.drehverschluss.tradescope.stall.StallMenu;
                case "own shop" -> market.owner.player().containerMenu instanceof com.drehverschluss.tradescope.stall.OwnStallMenu;
                case "players" -> one.swapId() >= 0 && one.swapId() == two.swapId();
                default -> customer.player().containerMenu == customer.player().inventoryMenu;
            };
        }

        private void trade(Bot from, Bot to) {
            Swaps.clear();
            from.ask(to);
            String yes = to.command(true);
            if (yes != null) to.run(yes);
        }

        Bot who(String window) {
            return switch (window) { case "shop" -> customer; case "own shop" -> market.owner; case "players" -> random.nextBoolean() ? one : two; default -> random.nextBoolean() ? customer : one; };
        }

        <T extends CustomPacketPayload> byte[] bytes(Kind<T> kind, T packet) {
            RegistryFriendlyByteBuf buffer = buffer(scene);
            kind.codec.encode(buffer, packet);
            byte[] all = new byte[buffer.readableBytes()];
            buffer.readBytes(all);
            return all;
        }

        /** True if it could be read, then the server has got it. */
        <T extends CustomPacketPayload> boolean send(Kind<T> kind, Bot bot, byte[] bytes) {
            sent++;
            RegistryFriendlyByteBuf buffer = buffer(scene);
            buffer.writeBytes(bytes);
            T packet;
            try {
                packet = kind.codec.decode(buffer);
            } catch (RuntimeException expected) {
                return false; // the connection drops it
            }
            read++;
            bot.send(packet);
            return true;
        }

        void end() {
            for (Bot bot : scene.bots) if (bot.swapId() >= 0) bot.leave();
            for (Bot bot : scene.bots) if (bot.player().containerMenu != bot.player().inventoryMenu) bot.close();
            market.end();
            if (Currency.current().hasPurse()) CoinTests.off(scene.level.getServer());
        }
    }

    private static RegistryFriendlyByteBuf buffer(Scene scene) {
        return new RegistryFriendlyByteBuf(Unpooled.buffer(), scene.level.registryAccess(), ConnectionType.NEOFORGE);
    }

    private static final List<String> WINDOWS = List.of("none", "shop", "own shop", "players");

    private static void changed(Scene scene, boolean coins) {
        com.drehverschluss.tradescope.config.ServerConfig.LOG_TRADES.set(false);
        Place place = new Place(scene, coins);
        try {
            for (String window : WINDOWS) for (Kind<?> kind : KINDS.values()) one(place, window, kind);
            for (Map.Entry<String, String> file : Files.all().entrySet()) same(file.getValue(), place.files.get(file.getKey()), "nobody is an operator, " + file.getKey());
            same(Files.all().keySet(), place.files.keySet(), "files");
            for (Bot bot : scene.bots) check(!scene.level.getServer().getPlayerList().isOp(bot.player().getGameProfile()), "an operator");
            TestMod.LOG.info("[INFO] {} changed packets sent, {} of them could be read, {} did something {}, first seed {}", place.sent, place.read, place.done, place.what, SEED);
for (String kind : List.of("own shop stall_request", "own shop stall_save", "own shop stall_writing", "players swap_offer", "players swap_show", "shop stall_trade")) check(place.what.getOrDefault(kind, 0) > 0, "never did anything, so nothing is proven: " + kind);
        } finally {
            com.drehverschluss.tradescope.config.ServerConfig.LOG_TRADES.set(true);
            place.end();
        }
    }

    private static <T extends CustomPacketPayload> void one(Place place, String window, Kind<T> kind) {
        Random random = place.random;
        place.stock();
        place.open(window);
        List<byte[]> samples = new ArrayList<>();
        for (T packet : kind.samples.apply(place.who(window))) samples.add(place.bytes(kind, packet));
        boolean here = !kind.type.id().getPath().startsWith(window.equals("players") ? "stall" : "swap") && !(window.equals("none") && kind.type.id().getPath().startsWith("stall"));
        for (int i = 0; i < (here ? CHANGED : CHANGED / 5); i++) {
            if (place.market.stall() == null) place.again();
            if (i % 5 == 4 || !place.isOpen(window)) { // a packet with the numbers from before is refused, that alone would be too easy
                if (i % 200 == 199) place.stock();
                if (!place.isOpen(window)) place.open(window);
                samples.clear();
                for (T packet : kind.samples.apply(place.who(window))) samples.add(place.bytes(kind, packet));
            }
            byte[] bytes = samples.get(random.nextInt(samples.size())).clone();
            Kind<?> which = kind;
            Bot bot = place.who(window);
            String what = window + ", " + kind.type.id().getPath() + " " + i;
            if (i % 10 == 9 && !place.old.isEmpty()) { // something from a window that is long gone
                int n = random.nextInt(place.old.size());
                bytes = place.old.get(n);
                which = place.oldKinds.get(n);
                what += ", outdated " + which.type.id().getPath();
            } else if (i % 5 != 4) {
                if (random.nextInt(12) == 0) bytes = java.util.Arrays.copyOf(bytes, random.nextInt(bytes.length + 1));
                else for (int n = bytes.length == 0 ? 0 : 1 + random.nextInt(3); n > 0; n--) bytes[random.nextInt(bytes.length)] = (byte) (random.nextBoolean() ? random.nextInt(256) : random.nextInt(5));
            }
            Kind<?> last = which;
            byte[] sent = bytes;
            com.drehverschluss.tradescope.server.Brake.clear(); // the brake has a test of its own
            try {
                String before = state(place);
                place.market.step(what, () -> place.send(last, bot, sent));
                if (!before.equals(state(place))) { place.done++; place.what.merge(window + " " + last.type.id().getPath(), 1, Integer::sum); }
            } catch (net.minecraft.gametest.framework.GameTestAssertException e) {
                throw e;
            } catch (RuntimeException e) {
                throw new IllegalStateException(what + " with the bytes " + java.util.HexFormat.of().formatHex(bytes), e);
            }
        }
        if (!samples.isEmpty()) {
            place.old.add(samples.getFirst());
            place.oldKinds.add(kind);
        }
    }

    private static String state(Place place) {
        StringBuilder text = new StringBuilder();
        if (place.market.stall() != null) text.append(place.market.shop().rows()).append(place.market.shop().earnings()).append(place.market.stall().look());
        for (Bot bot : place.scene.bots) text.append(WireServer.inventory(bot.player())).append(CoinTests.purse(bot.player())).append(bot.player().containerMenu.getCarried()).append(bot.client.view);
        return text.toString();
    }

    /** As many as a client can send: the server goes on, and nothing changes that must not change. */
    private static void flood(Scene scene) {
        com.drehverschluss.tradescope.config.ServerConfig.LOG_TRADES.set(false);
        Place place = new Place(scene, true);
        List<String> times = new ArrayList<>();
        int number = 2000;
        try {
            for (String window : WINDOWS) for (Kind<?> kind : KINDS.values()) {
                long time = many(place, window, kind, number);
                if (time > number * 200_000L) times.add(window + " " + kind.type.id().getPath() + " " + time / number / 1000 + " us each");
                check(time < 20_000_000_000L, window + ": " + number + " times " + kind.type.id() + " take " + time / 1_000_000 + " ms");
            }
            TestMod.LOG.info("[INFO] {} times every packet at once, slower than 0.2 ms: {}", number, times);
        } finally {
            com.drehverschluss.tradescope.config.ServerConfig.LOG_TRADES.set(true);
            place.end();
        }
    }

    private static <T extends CustomPacketPayload> long many(Place place, String window, Kind<T> kind, int number) {
        place.stock();
        place.open(window);
        Bot bot = place.who(window);
        List<byte[]> samples = new ArrayList<>();
        for (T packet : kind.samples.apply(bot)) if (!(packet instanceof StallRequest request && List.of(StallRequest.Action.TAKE_DOWN, StallRequest.Action.KEEP, StallRequest.Action.TRADE).contains(request.action()))) samples.add(place.bytes(kind, packet));
        com.drehverschluss.tradescope.server.Brake.clear();
        long[] time = {0};
        place.market.step(window + ", " + number + " times " + kind.type.id(), () -> {
            long start = System.nanoTime();
            for (int i = 0; i < number; i++) {
                place.send(kind, bot, samples.get(i % samples.size()));
                if (i % 100 == 0) bot.read(); // otherwise only the list of what waits for the client grows
            }
            time[0] = System.nanoTime() - start;
        });
        return time[0];
    }
}
