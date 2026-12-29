package com.drehverschluss.tradescope.mystery;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.mystery.MysteryView.Origin;
import com.drehverschluss.tradescope.network.MysteryAnswer;
import com.drehverschluss.tradescope.network.MysteryAnswer.Kind;
import com.drehverschluss.tradescope.network.MysteryRequest;
import com.drehverschluss.tradescope.network.MysteryShelf;
import com.drehverschluss.tradescope.platform.SafeFiles;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.server.Brake;
import com.drehverschluss.tradescope.server.ChatNotes;
import com.drehverschluss.tradescope.trader.EditorFile;
import com.drehverschluss.tradescope.trader.EditorFiles;
import com.drehverschluss.tradescope.trader.TraderFileWriter;
import com.drehverschluss.tradescope.trader.TraderFiles;
import com.drehverschluss.tradescope.trader.Traders;
import com.google.common.hash.Hashing;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Mystery goods are changed right at the item: a right click with it in creative mode opens a window. The item itself knows nothing about its content, all of that stands in one file for each kind of goods
 * and only goes to somebody who may change it. Every request is checked from the beginning, and nobody who is refused learns whether such goods exist.
 */
public final class MysteryEditing {
    private static final int OPERATOR = 2, TRIES = 1000, SECOND = 20;
    private static final String BACKUPS = "mystery";

    /** What each player has got, by {@link MysteryFiles#version}. */
    private static final Map<ServerPlayer, Integer> TOLD = new WeakHashMap<>();
    /** Who has opened the window with the item in the hand. It has no menu of its own, so nothing else says that it is there. */
    private static final Set<ServerPlayer> BY_HAND = Collections.newSetFromMap(new WeakHashMap<>());
    private static final int NOTHING = -1;

    private MysteryEditing() {}

    private static Component say(String key, Object... args) {
        return Component.translatable("tradescope.mystery.window." + key, args);
    }

    /** Why this player cannot change mystery goods, null if they can. The same rule as for the editor for traders. */
    @Nullable
    public static Component refusal(ServerPlayer player) {
        if (!player.isCreative()) return Component.translatable("tradescope.editor.answer.not_creative");
        return Services.CONFIG.editorOperatorsOnly() && !player.hasPermissions(OPERATOR) ? Component.translatable("tradescope.editor.answer.operators_only") : null;
    }

    // ---------------------------------------------------------------- what there is

    /** For the creative inventory. */
    private static MysteryShelf shelf() {
        List<MysteryShelf.Entry> entries = new ArrayList<>();
        for (ResourceLocation id : MysteryFiles.inOrder()) {
            MysteryGoods goods = MysteryFiles.templates().get(id);
            entries.add(new MysteryShelf.Entry(goods.closed(id.toString(), List.of()).get(Mystery.DATA), goods.price() == null ? 0 : goods.price(), goods.limit(), goods.examples(), TraderFiles.sellers(id).stream().map(Traders::nameOf).toList()));
        }
        return new MysteryShelf(true, entries);
    }

    /** Tells a player what is new. Whoever has never been told anything and may not know anything hears nothing at all. */
    public static void tell(ServerPlayer player) {
        int now = refusal(player) == null ? MysteryFiles.version() : NOTHING, before = TOLD.getOrDefault(player, NOTHING);
        if (now == before) return;
        TOLD.put(player, now);
        Services.NETWORK.sendToPlayer(player, now == NOTHING ? MysteryShelf.NOTHING : shelf());
    }

    /** Game mode, permissions, settings and files can all change without anybody saying so. */
    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % SECOND == 0) server.getPlayerList().getPlayers().forEach(MysteryEditing::tell);
    }

    // ---------------------------------------------------------------- opening

    /** A right click with the item. True: it was for this window, whether it opens or not. */
    static boolean use(ServerPlayer player, ItemStack stack) {
        if (!player.isCreative()) return false;
        Component refusal = refusal(player);
        MysteryAnswer answer = refusal != null ? MysteryAnswer.refused(refusal) : open(player, Optional.ofNullable(stack.get(Mystery.DATA)).map(MysteryData::goods).orElse(""), true);
        if (answer.kind() != Kind.REFUSED) {
            BY_HAND.add(player);
            Services.NETWORK.sendToPlayer(player, answer);
        } else ChatNotes.tell(player, "mystery", answer.message().orElseThrow());
        return true;
    }

    /** Whatever window it was, nothing is open any more. */
    public static void closed(ServerPlayer player) {
        BY_HAND.remove(player);
    }

    /** Another window takes the place of this one. What hangs at the mouse goes back like when a chest is closed, the game only does that for menus of their own. */
    public static void menuOpened(ServerPlayer player) {
        if (!BY_HAND.remove(player)) return;
        ItemStack held = player.inventoryMenu.getCarried();
        player.inventoryMenu.setCarried(ItemStack.EMPTY);
        if (!held.isEmpty()) player.getInventory().placeItemBackInInventory(held);
    }

    /** Whether the client shows the window. */
    public static BooleanSupplier onClient = () -> false;

    /** Clicks in the inventory belong to the window for mystery goods. Whatever opened another window then would throw away what is not saved. The same on both sides: the client is first. */
    public static boolean isInWindow(Player player) {
        return player instanceof ServerPlayer one ? BY_HAND.contains(one) && one.containerMenu == one.inventoryMenu : onClient.getAsBoolean();
    }

    public static void onRequest(ServerPlayer player, MysteryRequest request) {
        Services.NETWORK.sendToPlayer(player, execute(player, request));
    }

    public static MysteryAnswer execute(ServerPlayer player, MysteryRequest request) {
        Component refusal = refusal(player);
        if (refusal != null) return MysteryAnswer.refused(refusal);
        if (!Brake.allows(player)) return MysteryAnswer.refused(say("too_fast"));
        try {
            return switch (request.action()) {
                case OPEN -> open(player, request.id(), false);
                case TRY -> tryOut(player, request);
                case SAVE, SAVE_NEW -> save(player, request);
                case DELETE -> delete(player, request);
            };
        } catch (IOException | RuntimeException e) {
            Constants.LOG.error("The mystery goods {} could not be changed", request.id(), e);
            return MysteryAnswer.refused(Component.translatable("tradescope.editor.answer.failed"));
        }
    }

    private static MysteryAnswer open(ServerPlayer player, String id, boolean hand) {
        if (MysteryFiles.isOutdated()) apply(player.server); // somebody has used a text editor
        tell(player); // the list in the window is there at once
        if (id.indexOf(' ') >= 0) return MysteryAnswer.refused(say("in_trader_file"));
        MysteryView view = view(player, id);
        return view.json().length() > MysteryView.MOST_LETTERS || view.odds().length() > MysteryView.MOST_ODDS ? MysteryAnswer.refused(say("too_large")) : MysteryAnswer.of(Kind.OPENED, hand, view);
    }

    /** Goods that are gone are like new ones: the item can still become something. */
    private static MysteryView view(ServerPlayer player, String id) {
        ResourceLocation name = id.isEmpty() ? null : ResourceLocation.tryParse(id);
        JsonObject json = name == null ? null : MysteryFiles.written(name);
        if (json == null) return new MysteryView("", "{}", Origin.NEW, MysteryFiles.writtenOdds().toString(), MysteryFiles.shippedOdds().toString(), base(null), List.of(), MysteryTables.of(player.registryAccess(), null));
        Origin origin = MysteryFiles.shipped(name) == null ? Origin.OWN : MysteryFiles.shipped(name).equals(json) ? Origin.SHIPPED : Origin.CHANGED;
        return new MysteryView(name.toString(), json.toString(), origin, MysteryFiles.writtenOdds().toString(), MysteryFiles.shippedOdds().toString(), base(json), TraderFiles.sellers(name).stream().map(ResourceLocation::toString).toList(), MysteryTables.of(player.registryAccess(), json));
    }

    private static String hash(@Nullable JsonObject json) {
        return json == null ? "" : Hashing.sha256().hashString(json.toString(), StandardCharsets.UTF_8).toString();
    }

    /** One for the goods and one for the odds. */
    private static String base(@Nullable JsonObject json) {
        return hash(json) + " " + hash(MysteryFiles.writtenOdds());
    }

    // ---------------------------------------------------------------- checking

    /** What somebody has sent, read like a file. Either the goods or why they are of no use. */
    private record Draft(@Nullable JsonObject json, @Nullable JsonObject odds, @Nullable MysteryGoods goods, @Nullable Component wrong) {
        static Draft refused(Component why) {
            return new Draft(null, null, null, why);
        }
    }

    private static Component invalid(String problem) {
        return Component.translatable("tradescope.editor.answer.invalid", problem);
    }

    private static Draft read(ServerPlayer player, MysteryRequest request) {
        JsonObject json = EditorFiles.parse(request.json().getBytes(StandardCharsets.UTF_8)), odds = request.odds().isEmpty() ? null : EditorFiles.parse(request.odds().getBytes(StandardCharsets.UTF_8));
        if (json == null || odds == null && !request.odds().isEmpty()) return Draft.refused(Component.translatable("tradescope.editor.answer.no_draft"));
        List<String> problems = new ArrayList<>();
        Odds forAll = odds == null ? MysteryFiles.odds() : Odds.read(odds, MysteryFiles.mods().usual(), (place, problem) -> problems.add(place + ": " + problem));
        if (!problems.isEmpty()) return Draft.refused(invalid(problems.getFirst()));
        MysterySource source = new MysterySource() {
            @Override
            public MysteryGoods template(ResourceLocation id) {
                return MysteryFiles.SERVER.template(id);
            }

            @Override
            public Odds odds() {
                return forAll;
            }

            @Override
            public String missing(ResourceLocation id) {
                return MysteryFiles.SERVER.missing(id);
            }
        };
        // What was wrong before may stay as it is, somebody has written it by hand.
        Set<String> known = new HashSet<>();
        ResourceLocation id = ResourceLocation.tryParse(request.id());
        JsonObject before = id == null ? null : MysteryFiles.written(id);
        try {
            if (before != null) MysteryGoods.read(before, player.registryAccess(), source, true, (place, problem) -> known.add(place + ": " + problem));
        } catch (MysteryGoods.Refused e) { // then all of it is new
        }
        try {
            MysteryGoods goods = MysteryGoods.read(json, player.registryAccess(), source, true, (place, problem) -> problems.add(place + ": " + problem));
            problems.removeAll(known);
            if (!problems.isEmpty()) return Draft.refused(invalid(problems.getFirst()));
            String why = goods.content() instanceof MysteryGoods.Content.Table table ? MysteryFiles.check(player.server, table.table()) : null;
            if (why != null) return Draft.refused(invalid(why));
            return !(goods.content() instanceof MysteryGoods.Content.Table) && goods.isEmpty() ? Draft.refused(say("nothing")) : new Draft(json, odds, goods, null);
        } catch (MysteryGoods.Refused e) {
            return Draft.refused(json.isEmpty() ? say("nothing") : invalid(e.getMessage()));
        }
    }

    private static MysteryAnswer tryOut(ServerPlayer player, MysteryRequest request) {
        Draft draft = read(player, request);
        return draft.wrong != null ? MysteryAnswer.refused(draft.wrong) : new MysteryAnswer(Kind.TRIED, request.hand(), Optional.empty(), Optional.empty(), Optional.of(MysteryTrial.run(draft.goods, TRIES, player.serverLevel(), player)));
    }

    // ---------------------------------------------------------------- saving

    private static MysteryAnswer save(ServerPlayer player, MysteryRequest request) throws IOException {
        if (MysteryFiles.isOutdated()) apply(player.server);
        boolean isNew = request.action() == MysteryRequest.Action.SAVE_NEW;
        ResourceLocation id = isNew ? null : ResourceLocation.tryParse(request.id());
        JsonObject before = id == null ? null : MysteryFiles.written(id);
        if (!isNew && before == null) return MysteryAnswer.refused(say("gone"));
        String[] base = (request.base() + " ").split(" ", -1);
        if (!isNew && !base[0].equals(hash(before)) || !request.odds().isEmpty() && !base[1].equals(hash(MysteryFiles.writtenOdds()))) return MysteryAnswer.of(Kind.CHANGED, request.hand(), view(player, request.id()));
        Draft draft = read(player, request);
        if (draft.wrong != null) return MysteryAnswer.refused(draft.wrong);
        if (isNew) {
            String name = SafeFiles.shownName(request.name());
            if (name == null) return MysteryAnswer.refused(say("name"));
            draft.json.addProperty("name", name);
            id = free(SafeFiles.fileName(name, "mystery"));
        }
        if (isMadeOfItself(id, draft.json)) return MysteryAnswer.refused(invalid("template: these goods would be made of themselves"));
        Path file = MysteryFiles.file(id);
        if (file == null) return MysteryAnswer.refused(Component.translatable("tradescope.editor.answer.failed"));
        if (draft.odds != null) replace(MysteryFiles.oddsFile(), BACKUPS, draft.odds);
        if (!draft.json.equals(before)) replace(file, BACKUPS + "/" + (id.getNamespace() + "_" + id.getPath()).replace('/', '_'), draft.json);
        Constants.LOG.info("{} has saved the mystery goods {}", player.getScoreboardName(), id);
        apply(player.server);
        if (isNew && request.hand()) replaceInHand(player, id);
        tell(player);
        return MysteryAnswer.of(Kind.SAVED, request.hand(), view(player, id.toString()));
    }

    /** Then nobody could read it any more, neither these goods nor all others in the circle. */
    private static boolean isMadeOfItself(ResourceLocation id, JsonObject json) {
        Set<ResourceLocation> seen = new HashSet<>(Set.of(id));
        for (JsonObject at = json; at != null && at.get("template") instanceof JsonPrimitive name && ResourceLocation.tryParse(name.getAsString()) instanceof ResourceLocation next; at = MysteryFiles.written(next)) if (!seen.add(next)) return true;
        return false;
    }

    private static ResourceLocation free(String name) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(MysteryFiles.OWN, name);
        for (int n = 2; MysteryFiles.written(id) != null || Files.exists(MysteryFiles.file(id)); n++) id = ResourceLocation.fromNamespaceAndPath(MysteryFiles.OWN, name + "_" + n);
        return id;
    }

    /** A copy of what was there stays outside of the folder, or it would be read as well. */
    private static Path backups(String name) {
        return Services.PLATFORM.configFolder().resolve(EditorFile.FOLDER).resolve(name);
    }

    private static void replace(Path file, String backups, JsonObject json) throws IOException {
        if (Files.exists(file)) SafeFiles.backup(backups(backups), Files.readAllBytes(file));
        SafeFiles.write(file, TraderFileWriter.write(json));
    }

    private static MysteryAnswer delete(ServerPlayer player, MysteryRequest request) throws IOException {
        if (MysteryFiles.isOutdated()) apply(player.server);
        ResourceLocation id = ResourceLocation.tryParse(request.id());
        JsonObject before = id == null ? null : MysteryFiles.written(id);
        Path file = before == null ? null : MysteryFiles.file(id);
        if (file == null) return MysteryAnswer.refused(say("gone"));
        if (!Files.exists(file)) return MysteryAnswer.refused(say("not_own"));
        if (!request.base().split(" ", -1)[0].equals(hash(before))) return MysteryAnswer.of(Kind.CHANGED, request.hand(), view(player, request.id()));
        SafeFiles.backup(backups(BACKUPS + "/" + (id.getNamespace() + "_" + id.getPath()).replace('/', '_')), Files.readAllBytes(file));
        Files.delete(file);
        Constants.LOG.info("{} has deleted the mystery goods {}", player.getScoreboardName(), id);
        apply(player.server);
        tell(player);
        return MysteryFiles.written(id) == null ? new MysteryAnswer(Kind.DELETED, request.hand(), Optional.empty(), Optional.empty(), Optional.empty()) : MysteryAnswer.of(Kind.RESTORED, request.hand(), view(player, id.toString()));
    }

    // ---------------------------------------------------------------- everywhere at once

    /** Reads all files again, like /reload does. Traders have the new look and content at once. */
    private static void apply(MinecraftServer server) {
        MysteryFiles.tell(server, MysteryFiles.apply(server));
        TraderFiles.apply(server);
        refreshLooks(server);
    }

    /** The same without a word: nobody has changed a file, only another mod says something else about items. */
    static void renew(MinecraftServer server) {
        MysteryFiles.apply(server);
        TraderFiles.apply(server);
        refreshLooks(server);
    }

    /** The content always comes from the files, only name, text and picture stand on the item. In the inventories of players they are new at once. */
    public static void refreshLooks(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Inventory inventory = player.getInventory();
            for (int i = 0; i < inventory.getContainerSize(); i++) refreshLook(inventory.getItem(i));
            refreshLook(player.containerMenu.getCarried());
        }
    }

    private static void refreshLook(ItemStack stack) {
        MysteryData data = stack.get(Mystery.DATA);
        MysteryGoods goods = data == null ? null : MysteryFiles.find(data.goods());
        if (goods != null && !goods.isEmpty()) stack.set(Mystery.DATA, goods.closed(data.goods(), data.price()).get(Mystery.DATA));
    }

    private static void replaceInHand(ServerPlayer player, ResourceLocation id) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack held = player.getItemInHand(hand);
            if (!Mystery.isMystery(held)) continue;
            player.setItemInHand(hand, MysteryFiles.templates().get(id).closed(id.toString(), List.of()).copyWithCount(held.getCount()));
            return;
        }
    }
}
