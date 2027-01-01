package com.drehverschluss.tradescope.test;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.network.EditorAnswer;
import com.drehverschluss.tradescope.network.EditorDraft;
import com.drehverschluss.tradescope.network.EditorRequest;
import com.drehverschluss.tradescope.network.PurseRequest.Chosen;
import com.drehverschluss.tradescope.network.RerollRequest;
import com.drehverschluss.tradescope.network.TradeRequest;
import com.drehverschluss.tradescope.network.TraderState;
import com.drehverschluss.tradescope.network.market.MarketView;
import com.drehverschluss.tradescope.network.market.PlaceAnswer;
import com.drehverschluss.tradescope.network.stall.StallGoods;
import com.drehverschluss.tradescope.network.stall.StallItem;
import com.drehverschluss.tradescope.network.stall.StallRequest;
import com.drehverschluss.tradescope.network.stall.StallSave;
import com.drehverschluss.tradescope.network.stall.StallTrade;
import com.drehverschluss.tradescope.network.stall.StallView;
import com.drehverschluss.tradescope.network.stall.StallWriting;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.network.swap.SwapChoice;
import com.drehverschluss.tradescope.network.swap.SwapConfirm;
import com.drehverschluss.tradescope.network.swap.SwapLeave;
import com.drehverschluss.tradescope.network.swap.SwapOffer;
import com.drehverschluss.tradescope.network.swap.SwapPoint;
import com.drehverschluss.tradescope.network.swap.SwapSay;
import com.drehverschluss.tradescope.trade.SlotUse;
import com.drehverschluss.tradescope.trade.TradeLine;
import com.drehverschluss.tradescope.trade.TradeReason;
import com.drehverschluss.tradescope.trader.EditorFiles;
import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.ReportedException;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundSelectTradePacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import net.neoforged.neoforge.network.registration.NetworkChannel;
import net.neoforged.neoforge.network.registration.NetworkPayloadSetup;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** An artificial player: a real server player with a real connection, only that no client is at the other end. */
final class Bot {
    /** In the whole modpack a mod writes the files of players later: with the same number the next test would get what the last one had. */
    private static final boolean FRESH = Boolean.getBoolean("tradescope.fresh");
    private static final Map<String, java.util.UUID> NUMBERS = new HashMap<>();
    private final ServerLevel level;
    private final GameProfile profile;
    private final Vec3 place;
    private EmbeddedChannel channel;
    private ServerGamePacketListenerImpl listener;
    private boolean online;
    Mirror client;
    /** Hears every packet to this client before anybody reads it. */
    java.util.function.Consumer<Object> wire = packet -> {};

    Bot(ServerLevel level, String name, Vec3 place) {
        this(level, name, place, false);
    }

    /** @param again with everything this player had when it was saved the last time */
    Bot(ServerLevel level, String name, Vec3 place, boolean again) {
        this.level = level;
        this.place = place;
        if (FRESH && !again) NUMBERS.remove(name);
        profile = new GameProfile(FRESH ? NUMBERS.computeIfAbsent(name, one -> java.util.UUID.randomUUID()) : UUIDUtil.createOfflinePlayerUUID(name), name);
        if (!again) forget();
        join();
    }

    /** Nobody remembers this player: a test that failed must not leave it with a special item, or every later run fails too. */
    private void forget() {
        level.getServer().getPlayerList().getOps().remove(profile); // a run that was stopped in the middle can leave an operator behind
        try {
            Path players = level.getServer().getWorldPath(LevelResource.PLAYER_DATA_DIR);
            for (String end : new String[] {".dat", ".dat_old"}) Files.deleteIfExists(players.resolve(profile.getId() + end));
            Files.deleteIfExists(level.getServer().getWorldPath(LevelResource.PLAYER_STATS_DIR).resolve(profile.getId() + ".json"));
            Files.deleteIfExists(level.getServer().getWorldPath(LevelResource.PLAYER_ADVANCEMENTS_DIR).resolve(profile.getId() + ".json"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @SuppressWarnings("UnstableApiUsage")
    void join() {
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        Connection connection = new OneAtATime();
        channel = new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        client = new Mirror();
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        listener = player.connection;
        online = true;
        player().setGameMode(GameType.SURVIVAL);
        goHome();
        read();
    }

    /** In a large pack some mods send from other threads. A real connection hands that over to its own thread, this one runs on whichever is calling and would break. */
    private static final class OneAtATime extends Connection {
        private OneAtATime() {
            super(PacketFlow.SERVERBOUND);
        }

        @Override
        public synchronized void send(net.minecraft.network.protocol.Packet<?> packet, @javax.annotation.Nullable net.minecraft.network.PacketSendListener listener, boolean flush) {
            super.send(packet, listener, flush);
        }

        @Override
        public synchronized void flushChannel() {
            super.flushChannel();
        }
    }

    private Object nextPacket() {
        synchronized (listener.getConnection()) {
            return channel.outboundMessages().poll();
        }
    }

    /** From now on this is a client without Tradescope: its connection does not know the packets. */
    @SuppressWarnings("UnstableApiUsage")
    void withoutTradescope() {
        Connection connection = listener.getConnection();
        Map<ConnectionProtocol, Map<ResourceLocation, NetworkChannel>> channels = new EnumMap<>(ConnectionProtocol.class);
        ChannelAttributes.getPayloadSetup(connection).channels().forEach((protocol, known) -> {
            Map<ResourceLocation, NetworkChannel> others = new HashMap<>(known);
            others.keySet().removeIf(id -> id.getNamespace().equals(Constants.MOD_ID));
            channels.put(protocol, others);
        });
        ChannelAttributes.setPayloadSetup(connection, new NetworkPayloadSetup(channels));
    }

    /** Dead players come back as another object. */
    ServerPlayer player() {
        return listener.player;
    }

    boolean online() {
        return online;
    }

    void goHome() {
        player().teleportTo(level, place.x, place.y, place.z, 0, 0);
    }

    void disconnect() {
        listener.onDisconnect(new DisconnectionDetails(Component.literal("test")));
        online = false;
    }

    /** What the server does for a player every tick, then the client reads its packets. */
    void tick() {
        if (!online) return;
        player().tick();
        read();
    }

    void read() {
        client.learn(player().containerMenu, player());
        for (Object packet; (packet = nextPacket()) != null; wire.accept(packet)) client.receive(packet instanceof ClientboundCustomPayloadPacket payload ? new ClientboundCustomPayloadPacket(overTheWire(payload.payload())) : packet);
    }

    /** What the windows of the stalls get has really been written and read once. */
    private CustomPacketPayload overTheWire(CustomPacketPayload packet) {
        return switch (packet) {
            case StallItem item -> encoded(StallItem.STREAM_CODEC, item);
            case StallGoods goods -> encoded(StallGoods.STREAM_CODEC, goods);
            case StallView view -> encoded(StallView.STREAM_CODEC, view);
            case MarketView view -> encoded(MarketView.STREAM_CODEC, view);
            case com.drehverschluss.tradescope.network.stall.SkinList skins -> encoded(com.drehverschluss.tradescope.network.stall.SkinList.STREAM_CODEC, skins);
            case com.drehverschluss.tradescope.network.stall.SkinProgress progress -> encoded(com.drehverschluss.tradescope.network.stall.SkinProgress.STREAM_CODEC.cast(), progress);
            case com.drehverschluss.tradescope.network.stall.ControlMoved moved -> encoded(com.drehverschluss.tradescope.network.stall.ControlMoved.STREAM_CODEC.cast(), moved);
            case PlaceAnswer answer -> encoded(PlaceAnswer.STREAM_CODEC, answer);
            case com.drehverschluss.tradescope.network.WantedItems items -> encoded(com.drehverschluss.tradescope.network.WantedItems.STREAM_CODEC, items);
            case TraderState state -> encoded(TraderState.STREAM_CODEC, state);
            case com.drehverschluss.tradescope.network.PurseNews news -> encoded(com.drehverschluss.tradescope.network.PurseNews.STREAM_CODEC, news);
            case com.drehverschluss.tradescope.network.CurrencyNews news -> encoded(com.drehverschluss.tradescope.network.CurrencyNews.STREAM_CODEC, news);
            case com.drehverschluss.tradescope.network.MysteryAnswer answer -> encoded(com.drehverschluss.tradescope.network.MysteryAnswer.STREAM_CODEC, answer);
            case com.drehverschluss.tradescope.network.MysteryShelf shelf -> encoded(com.drehverschluss.tradescope.network.MysteryShelf.STREAM_CODEC, shelf);
            default -> packet;
        };
    }

    // ---------------------------------------------------------------- packets

    /** Once over the wire: exactly what a client could send arrives. */
    private <T extends CustomPacketPayload> T encoded(StreamCodec<RegistryFriendlyByteBuf, T> codec, T packet) {
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess(), ConnectionType.NEOFORGE);
        codec.encode(buffer, packet);
        return codec.decode(buffer);
    }

    void send(TradeRequest request) {
        listener.handleCustomPayload(new ServerboundCustomPayloadPacket(encoded(TradeRequest.STREAM_CODEC, request)));
    }

    void send(RerollRequest request) {
        listener.handleCustomPayload(new ServerboundCustomPayloadPacket(encoded(RerollRequest.STREAM_CODEC, request)));
    }

    void send(EditorDraft part) {
        listener.handleCustomPayload(new ServerboundCustomPayloadPacket(encoded(EditorDraft.STREAM_CODEC, part)));
    }

    /** Asks the editor and returns the answer. */
    EditorFiles.Result editor(EditorRequest.Action action, String base) {
        read();
        client.editor.clear();
        listener.handleCustomPayload(new ServerboundCustomPayloadPacket(encoded(EditorRequest.STREAM_CODEC, new EditorRequest(containerId(), action, base))));
        read();
        return editorAnswer();
    }

    /** Asks about mystery goods and returns the answer, both once over the wire. */
    com.drehverschluss.tradescope.network.MysteryAnswer mystery(com.drehverschluss.tradescope.network.MysteryRequest request) {
        read();
        client.mysteries.clear();
        listener.handleCustomPayload(new ServerboundCustomPayloadPacket(encoded(com.drehverschluss.tradescope.network.MysteryRequest.STREAM_CODEC, request)));
        read();
        if (client.mysteries.size() != 1) throw new IllegalStateException("expected one answer, got " + client.mysteries);
        return client.mysteries.getFirst();
    }

    /** Why it was refused, empty if it was done. */
    String template(com.drehverschluss.tradescope.network.TemplateRequest.Action action, String name, String with) {
        return shared(encoded(com.drehverschluss.tradescope.network.TemplateRequest.STREAM_CODEC, new com.drehverschluss.tradescope.network.TemplateRequest(containerId(), action, name, with.replace('\'', '"'))));
    }

    String property(String component, List<String> path, String name, String text, boolean several) {
        return shared(encoded(com.drehverschluss.tradescope.network.PropertyRequest.STREAM_CODEC, new com.drehverschluss.tradescope.network.PropertyRequest(containerId(), net.minecraft.resources.ResourceLocation.parse(component), path, name, java.util.Optional.ofNullable(text), several)));
    }

    private String shared(net.minecraft.network.protocol.common.custom.CustomPacketPayload request) {
        read();
        client.editor.clear();
        listener.handleCustomPayload(new ServerboundCustomPayloadPacket(request));
        read();
        return client.editor.isEmpty() ? "" : ((net.minecraft.network.chat.contents.TranslatableContents) client.editor.getFirst().message().orElseThrow().getContents()).getKey().replace("tradescope.editor.answer.", "").replace("tradescope.", "");
    }

    /** Once over the wire, like the requests. */
    private EditorFiles.Result editorAnswer() {
        if (client.editor.size() != 1) throw new IllegalStateException("expected one answer, got " + client.editor);
        return encoded(EditorAnswer.STREAM_CODEC, new EditorAnswer(containerId(), client.editor.getFirst())).result();
    }

    EditorFiles.Result save(String base, boolean confirmed, String json) {
        read();
        client.editor.clear();
        EditorDraft.of(containerId(), base, confirmed, json).forEach(this::send);
        read();
        return editorAnswer();
    }

    // ---------------------------------------------------------------- trading with another player

    /** Sneaks and right-clicks, like a client: first the exact place, then the player. */
    void ask(Bot other) {
        ask(other.player());
    }

    void ask(ServerPlayer other) {
        player().setShiftKeyDown(true);
        listener.handleInteract(net.minecraft.network.protocol.game.ServerboundInteractPacket.createInteractionPacket(other, true, InteractionHand.MAIN_HAND));
        player().setShiftKeyDown(false);
    }

    /** What a click on "[Accept]" or "[Decline]" in the chat runs, from the last request; null if there is none. */
    String command(boolean yes) {
        read();
        for (int i = client.messages.size() - 1; i >= 0; i--) {
            List<String> commands = new java.util.ArrayList<>();
            client.messages.get(i).visit((style, part) -> {
                if (style.getClickEvent() != null) commands.add(style.getClickEvent().getValue());
                return java.util.Optional.empty();
            }, net.minecraft.network.chat.Style.EMPTY);
            if (commands.size() == 2) return commands.get(yes ? 0 : 1).substring(1);
        }
        return null;
    }

    void run(String command) {
        level.getServer().getCommands().performPrefixedCommand(player().createCommandSourceStack(), command);
    }

    private int offers;

    int swapId() {
        read();
        return client.swap == null ? -1 : client.swap.swap();
    }

    /** The slots with everything the client sees in them, as one offer. */
    void offer(int... slotsAndCounts) {
        List<SlotUse> uses = new java.util.ArrayList<>();
        for (int i = 0; i < slotsAndCounts.length; i += 2) uses.add(new SlotUse(slotsAndCounts[i], slotsAndCounts[i + 1], item(slotsAndCounts[i]).copyWithCount(1)));
        offer(uses);
    }

    void offer(List<SlotUse> uses) {
        packet(SwapOffer.STREAM_CODEC, new SwapOffer(swapId(), ++offers, com.drehverschluss.tradescope.network.swap.OfferedItem.of(uses, level.registryAccess())));
    }

    /** The same with money, in the smallest coin. */
    void offerMoney(long money, int... slotsAndCounts) {
        List<SlotUse> uses = new java.util.ArrayList<>();
        for (int i = 0; i < slotsAndCounts.length; i += 2) uses.add(new SlotUse(slotsAndCounts[i], slotsAndCounts[i + 1], item(slotsAndCounts[i]).copyWithCount(1)));
        offerMoney(uses, amount(money));
    }

    void offerMoney(List<SlotUse> uses, List<Chosen> coins) {
        packet(SwapOffer.STREAM_CODEC, new SwapOffer(swapId(), ++offers, com.drehverschluss.tradescope.network.swap.OfferedItem.of(uses, level.registryAccess()), coins));
    }

    /** As the client names it: by its coins. */
    static List<Chosen> amount(long money) {
        return money == 0 ? List.of() : Chosen.of(com.drehverschluss.tradescope.trade.Currency.current(), money);
    }

    /** Agrees to what the client shows. */
    void confirm() {
        read();
        if (client.view != null) confirm(client.view.state(), true);
    }

    void confirm(int state, boolean ready) {
        packet(SwapConfirm.STREAM_CODEC, new SwapConfirm(swapId(), state, ready));
    }

    void say(String text) {
        packet(SwapSay.STREAM_CODEC, new SwapSay(swapId(), text));
    }

    void point(int slot) {
        packet(SwapPoint.STREAM_CODEC, new SwapPoint(swapId(), false, slot));
    }

    /** Shows an own item in the chat. */
    void show(int slot) {
        packet(SwapPoint.STREAM_CODEC, new SwapPoint(swapId(), true, slot));
    }

    /** The tick for showing the inventories. */
    void agree(boolean agreed) {
        packet(com.drehverschluss.tradescope.network.swap.SwapShow.STREAM_CODEC, new com.drehverschluss.tradescope.network.swap.SwapShow(swapId(), agreed));
    }

    void leave() {
        packet(SwapLeave.STREAM_CODEC, new SwapLeave(swapId()));
    }

    /** @param showInventory the own tick is there from the beginning of every trade */
    void settings(boolean requests, boolean showInventory) {
        packet(SwapChoice.STREAM_CODEC, new SwapChoice(requests, showInventory));
    }

    // ---------------------------------------------------------------- market stalls

    private int stallRequests;

    /** A right click on the stall from one block before its front. */
    void openStall(StallEntity stall) {
        net.minecraft.core.BlockPos before = stall.getBlockPos().relative(stall.facing(), 2);
        if (player().distanceToSqr(Vec3.atBottomCenterOf(before)) > 1) player().teleportTo(level, before.getX() + 0.5, before.getY(), before.getZ() + 0.5, 0, 0);
        use(stall.getBlockPos().above());
    }

    private Component stallAnswer(int number) {
        read();
        if (client.stall == null || client.stall.answered() != number) return null; // the window is closed
        return client.stall.problem().orElse(null);
    }

    /** What the owner does. Returns why it was refused, null if it was done. @param slot -1 for none, otherwise with what the client sees in it */
    Component stall(StallRequest.Action action, int row, int slot, int count) {
        return stall(containerId(), action, row, slot, count, slot < 0 || slot > 35 ? ItemStack.EMPTY : item(slot).copyWithCount(1));
    }

    Component stall(int containerId, StallRequest.Action action, int row, int slot, int count, ItemStack seen) {
        var from = slot == -1 ? java.util.Optional.<com.drehverschluss.tradescope.network.swap.OfferedItem>empty()
            : java.util.Optional.of(com.drehverschluss.tradescope.network.swap.OfferedItem.of(List.of(new SlotUse(slot, count, seen)), level.registryAccess()).getFirst());
        packet(StallRequest.STREAM_CODEC, new StallRequest(containerId, ++stallRequests, action, row, from));
        return stallAnswer(stallRequests);
    }

    /** Sent, but the window is closed before anything comes back. */
    void stallAndClose(StallRequest.Action action, int row, int slot, int count) {
        packet(StallRequest.STREAM_CODEC, new StallRequest(containerId(), ++stallRequests, action, row, slot < 0 ? java.util.Optional.empty()
            : java.util.Optional.of(com.drehverschluss.tradescope.network.swap.OfferedItem.of(List.of(new SlotUse(slot, count, item(slot).copyWithCount(1))), level.registryAccess()).getFirst())));
        close();
    }

    Component stallSave(int id, long mark, ItemStack item, int amount, ItemStack... price) {
        return stallWish(id, mark, item, amount, null, price);
    }

    /** The same with conditions, single quotes for double ones. Nobody has to wait here, see {@link com.drehverschluss.tradescope.server.Brake}. */
    Component stallWish(int id, long mark, ItemStack item, int amount, String wish, ItemStack... price) {
        com.drehverschluss.tradescope.server.Brake.clear();
        packet(StallSave.STREAM_CODEC, new StallSave(containerId(), ++stallRequests, id, mark, item, amount, List.of(price), java.util.Optional.ofNullable(wish).map(text -> text.replace('\'', '"'))));
        return stallAnswer(stallRequests);
    }

    /** With a price in money, in the smallest coin. */
    Component stallMoney(int id, long mark, ItemStack item, int amount, long money) {
        return stallMoney(id, mark, item, amount, List.of(), amount(money), false);
    }

    Component stallMoney(int id, long mark, ItemStack item, int amount, List<ItemStack> price, List<Chosen> money, boolean same) {
        packet(StallSave.STREAM_CODEC, new StallSave(containerId(), ++stallRequests, id, mark, item, amount, price, java.util.Optional.empty(), money, same));
        return stallAnswer(stallRequests);
    }

    /** Money into a row or out of it, 0: as much as possible. */
    Component stallPay(boolean in, int row, long money) {
        return stallPay(containerId(), in, row, amount(money));
    }

    Component stallPay(int containerId, boolean in, int row, List<Chosen> money) {
        packet(StallRequest.STREAM_CODEC, new StallRequest(containerId, ++stallRequests, in ? StallRequest.Action.PAY_IN : StallRequest.Action.PAY_OUT, row, java.util.Optional.empty(), money));
        return stallAnswer(stallRequests);
    }

    /** Without any help against the brake. */
    Component stallWishNow(String wish, ItemStack item, ItemStack price) {
        packet(StallSave.STREAM_CODEC, new StallSave(containerId(), ++stallRequests, 0, 0, item, 1, List.of(price), java.util.Optional.of(wish.replace('\'', '"'))));
        return stallAnswer(stallRequests);
    }

    Component stallTemplate(com.drehverschluss.tradescope.network.stall.StallTemplate.Action action, String name, String with) {
        com.drehverschluss.tradescope.server.Brake.clear();
        packet(com.drehverschluss.tradescope.network.stall.StallTemplate.STREAM_CODEC, new com.drehverschluss.tradescope.network.stall.StallTemplate(containerId(), ++stallRequests, action, name, with.replace('\'', '"')));
        return stallAnswer(stallRequests);
    }

    Component stallText(com.drehverschluss.tradescope.stall.StallText text) {
        packet(StallWriting.STREAM_CODEC, new StallWriting(containerId(), ++stallRequests, text));
        return stallAnswer(stallRequests);
    }

    /** Sends a trade at a stall, with the revision the client knows, and returns the answer. */
    TradeReason stallTrade(StallTrade.Line... lines) {
        read();
        return stallTrade(new StallTrade(containerId(), client.goods == null ? 0 : client.goods.revision(), List.of(lines)));
    }

    TradeReason stallTrade(StallTrade request) {
        read();
        int before = client.stallAnswers.size();
        packet(StallTrade.STREAM_CODEC, request);
        read();
        if (client.stallAnswers.size() != before + 1) throw new IllegalStateException("expected one answer, got " + (client.stallAnswers.size() - before));
        return client.stallAnswers.getLast();
    }

    <T extends CustomPacketPayload> void packet(StreamCodec<RegistryFriendlyByteBuf, T> codec, T packet) {
        listener.handleCustomPayload(new ServerboundCustomPayloadPacket(encoded(codec, packet)));
    }

    /** A packet of another mod. */
    void send(CustomPacketPayload packet) {
        listener.handleCustomPayload(new ServerboundCustomPayloadPacket(packet));
    }

    /** The number the client knows for the next request. */
    int revision() {
        read();
        if (client.state != null && client.state.containerId() == containerId() && client.state.reroll() != TradeReason.MENU_CLOSED) return client.state.revision(); // also from a message nobody asked for
        for (int i = client.answers.size() - 1; i >= 0; i--) { // like the client: answers for other menus do not count
            TraderState answer = client.answers.get(i);
            if (answer.containerId() == containerId() && !answer.offers().isEmpty()) return answer.revision();
        }
        return 0;
    }

    int containerId() {
        return player().containerMenu.containerId;
    }

    TradeRequest request(List<TradeLine> lines) {
        return new TradeRequest(containerId(), revision(), lines);
    }

    /** Sends a trade and returns the answer the client gets. */
    TradeReason trade(TradeLine... lines) {
        return answer(request(List.of(lines)));
    }

    TradeReason answer(TradeRequest request) {
        read();
        int before = client.answers.size();
        send(request);
        return lastAnswer(before);
    }

    TradeReason reroll() {
        RerollRequest request = new RerollRequest(containerId(), revision());
        int before = client.answers.size();
        send(request);
        return lastAnswer(before);
    }

    private TradeReason lastAnswer(int before) {
        read();
        if (client.answers.size() != before + 1) throw new IllegalStateException("expected one answer, got " + (client.answers.size() - before));
        return client.answers.getLast().reason();
    }

    void click(int slot, int button, ClickType type) {
        click(containerId(), slot, button, type);
    }

    void click(int containerId, int slot, int button, ClickType type) {
        read();
        try {
            listener.handleContainerClick(new ServerboundContainerClickPacket(containerId, player().containerMenu.getStateId(), slot, button, type, client.carried().copy(), Int2ObjectMaps.emptyMap()));
        } catch (ReportedException e) {
            // Vanilla fails at some clicks no honest client sends. A real connection logs it and goes on (PacketUtils).
            player().containerMenu.resumeRemoteUpdates();
        }
    }

    void selectOffer(int index) {
        try {
            listener.handleSelectTrade(new ServerboundSelectTradePacket(index));
        } catch (IndexOutOfBoundsException e) {
            // Quark 4.1-490 fails at offers that do not exist (MerchantMenuMixin). A real connection logs it and goes on.
        }
    }

    void close() {
        client.closed();
        listener.handleContainerClose(new ServerboundContainerClosePacket(containerId()));
    }

    /** The drop key. */
    void drop(boolean all) {
        player().drop(all);
        client.predict(player().getInventory().selected, player().getInventory().getSelected());
    }

    /** Dies for sure, whatever other mods do to save the player. */
    void die() {
        player().setHealth(0);
        player().die(player().damageSources().genericKill());
        Mods.removeGifts(player()); // Tombstone gives the player something for dying, with a full inventory it falls to the ground
    }

    void respawn() {
        listener.handleClientCommand(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
        client.closed();
        goHome();
    }

    boolean open(Entity merchant) {
        player().interactOn(merchant, InteractionHand.MAIN_HAND);
        read();
        return player().containerMenu instanceof MerchantMenu;
    }

    /** A right click on a block, at a stall on whoever stands there. */
    void use(net.minecraft.core.BlockPos block) {
        use(Aim.at(level, block));
    }

    void use(net.minecraft.world.phys.BlockHitResult hit) {
        player().gameMode.useItemOn(player(), level, player().getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        read();
    }

    /** What the window for the skins asks for. Returns why it was refused. */
    Component chooseSkin(int containerId, ResourceLocation skin) {
        packet(com.drehverschluss.tradescope.network.stall.SkinChoice.STREAM_CODEC, new com.drehverschluss.tradescope.network.stall.SkinChoice(containerId, ++stallRequests, skin));
        return stallAnswer(stallRequests);
    }

    MerchantOffers offers() {
        return ((MerchantMenu) player().containerMenu).trader.getOffers();
    }

    // ---------------------------------------------------------------- inventory

    ItemStack item(int slot) {
        return player().getInventory().getItem(slot);
    }

    Bot set(int slot, ItemStack stack) {
        player().getInventory().setItem(slot, stack);
        return this;
    }

    /** Fills every empty slot, so nothing fits any more. */
    void fill(ItemStack with) {
        for (int i = 0; i < 36; i++) if (item(i).isEmpty()) set(i, with.copyWithCount(with.getMaxStackSize()));
    }
}
