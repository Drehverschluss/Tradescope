package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.coin.Purses;
import com.drehverschluss.tradescope.gambler.Gambler;
import com.drehverschluss.tradescope.inventory.InventoryDraft;
import com.drehverschluss.tradescope.network.PurseRequest.Chosen;
import com.drehverschluss.tradescope.skin.SkinUnlocks;
import com.drehverschluss.tradescope.skin.Skins;
import com.drehverschluss.tradescope.network.stall.SkinChoice;
import com.drehverschluss.tradescope.network.stall.StallRequest;
import com.drehverschluss.tradescope.network.stall.StallSave;
import com.drehverschluss.tradescope.network.stall.StallTemplate;
import com.drehverschluss.tradescope.network.stall.StallView;
import com.drehverschluss.tradescope.network.stall.StallWriting;
import com.drehverschluss.tradescope.network.swap.OfferedItem;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.server.Boxes;
import com.drehverschluss.tradescope.server.Brake;
import com.drehverschluss.tradescope.stall.StallShop.Row;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.ExactOffer;
import com.drehverschluss.tradescope.trade.SlotUse;
import com.drehverschluss.tradescope.trade.TradeReason;
import com.drehverschluss.tradescope.trade.Wallet;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.FilteredText;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * What the owner does with a stall. Real items move at once and completely, patterns only change with {@link #save}. Every single request is checked: the open window,
 * the distance, the rights. All methods return why something was refused, null if it is done.
 */
public final class StallKeeping {
    /** Bytes of one item. Everybody who opens the stall has to load it. */
    private static final int MOST_DATA = 1_000_000;

    private StallKeeping() {}

    private static MutableComponent text(String key, Object... args) {
        return Component.translatable("tradescope.shop.answer." + key, args);
    }

    /** May this player look after the stall of this window right now? */
    @Nullable
    private static Component refusal(ServerPlayer player, int containerId) {
        if (!(player.containerMenu instanceof OwnStallMenu menu) || menu.containerId != containerId) return text("closed");
        TradeReason reason = Stalls.reason(player, menu.stall());
        if (reason != TradeReason.OK) return reason.stallMessage();
        return Stalls.mayKeep(player, menu.stall()) ? null : text("not_yours");
    }

    @Nullable
    public static Component execute(ServerPlayer player, StallRequest request) {
        if (request.action() == StallRequest.Action.KEEP) return keep(player, request.containerId());
        Component refusal = refusal(player, request.containerId());
        if (refusal != null) return refusal;
        OwnStallMenu menu = (OwnStallMenu) player.containerMenu;
        StallEntity stall = menu.stall();
        StallShop shop = stall.shop();
        Row row = shop.row(request.row());
        Component problem = switch (request.action()) {
            case KEEP -> null;
            case SELL_MYSELF -> sellMyself(stall);
            case LIGHT_AUTO -> light(stall, StallData.Light.AUTO);
            case LIGHT_ON -> light(stall, StallData.Light.ON);
            case LIGHT_OFF -> light(stall, StallData.Light.OFF);
            case USE_EVERYBODY -> use(stall, StallData.Use.EVERYBODY);
            case USE_OWNER -> use(stall, StallData.Use.OWNER);
            case TURN -> trouble(Stalls.turn(stall, stall.facing().getClockWise(), player, menu::follow));
            case TAKE_DOWN -> {
                StallTrouble trouble = Stalls.takeDown(player, stall);
                if (trouble == null) player.closeContainer();
                yield trouble(trouble);
            }
            case COLLECT -> request.from().isEmpty() ? collect(player, shop) : collect(player, shop, request.from().get());
            case THROW_AWAY -> {
                shop.throwLostEarningsAway();
                yield null;
            }
            case TAKE_IN -> StallStaff.takeIn(player, stall, request.row());
            case DISMISS -> StallStaff.dismiss(player, stall);
            case HIRE -> StallStaff.hire(player, stall);
            case ANOTHER -> StallStaff.replace(player, stall);
            case FORM_BEFORE -> StallStaff.rebuild(player, stall, -1, 0);
            case FORM_AFTER -> StallStaff.rebuild(player, stall, 1, 0);
            case TIER -> request.row() == 0 ? text("bad_pattern") : StallStaff.rebuild(player, stall, 0, request.row());
            case TRADE -> {
                if (stall.worker() != null) StallStaff.trade(player, stall);
                yield null;
            }
            default -> {
                if (stall.seller() == null) yield text("nobody_sells");
                yield switch (request.action()) {
                    case PUT -> put(player, stall, row, request);
                    case FILL -> row == null ? text("row_gone") : fill(player, shop, row, request);
                    case TAKE_OUT -> row == null ? text("row_gone") : takeOut(player, shop, row);
                    case PAY_IN -> row == null ? text("row_gone") : payIn(player, shop, row, request.coins());
                    case PAY_OUT -> row == null ? text("row_gone") : payOut(player, shop, row, request.coins());
                    case SEND -> send(player, stall, row, request);
                    case TAKE_UP, TAKE_HALF -> row == null && request.row() != 0 ? text("row_gone") : takeUp(player, shop, row, request);
                    case REMOVE -> row == null || shop.remove(row) ? null : text("take_out_first");
                    default -> null;
                };
            }
        };
        player.containerMenu.broadcastChanges();
        return problem;
    }

    @Nullable
    private static Component trouble(@Nullable StallTrouble trouble) {
        return trouble == null ? null : trouble.text();
    }

    // ---------------------------------------------------------------- the stall itself

    /** Out of the trade window. */
    @Nullable
    private static Component keep(ServerPlayer player, int containerId) {
        StallEntity stall = player.containerMenu instanceof StallMenu menu ? menu.stall() : player.containerMenu instanceof StallWorkerMenu menu ? menu.stall() : null;
        if (stall == null || player.containerMenu.containerId != containerId || !player.containerMenu.stillValid(player)) return text("closed");
        if (!Stalls.mayKeep(player, stall)) return text("not_yours");
        Stalls.openOwn(player, stall);
        return null;
    }

    @Nullable
    private static Component light(StallEntity stall, StallData.Light light) {
        if (stall.look().data().light() != light) stall.setData(stall.look().data().withLight(light));
        return null;
    }

    @Nullable
    private static Component use(StallEntity stall, StallData.Use use) {
        if (stall.look().data().use() != use) stall.setData(stall.look().data().withUse(use));
        return null;
    }

    /** The own stall looks like this from now on, at once. Nothing but the skin changes. */
    @Nullable
    public static Component chooseSkin(ServerPlayer player, SkinChoice request) {
        Component refusal = refusal(player, request.containerId());
        if (refusal != null) return refusal;
        StallEntity stall = ((OwnStallMenu) player.containerMenu).stall();
        StallData data = stall.look().data();
        if (!data.form().equals(StallData.MARKET) || data.keeper() != StallData.Keeper.OWNER && data.keeper() != StallData.Keeper.NOBODY) return text("skin_only_own");
        if (!Skins.isThere(request.skin())) return text("skin_gone");
        // Operators in creative mode can take every skin, to build markets. It stays, also if the owner has not unlocked it.
        boolean granted = StallStaff.mayHire(player), has = stall.owner() != null && SkinUnlocks.has(player.server, stall.owner(), request.skin());
        if (!has && !granted) return text("skin_locked");
        stall.chooseSkin(Optional.of(request.skin()), !has);
        return null;
    }

    @Nullable
    private static Component sellMyself(StallEntity stall) {
        Component refusal = sellingRefused(stall);
        if (refusal == null) stall.setData(stall.look().data().withKeeper(StallData.Keeper.OWNER));
        return refusal;
    }

    /** Why the owner cannot sell here, null if it is possible. */
    @Nullable
    private static Component sellingRefused(StallEntity stall) {
        StallData data = stall.look().data();
        UUID owner = data.owner().flatMap(profile -> profile.id()).orElse(null);
        if (data.keeper() != StallData.Keeper.NOBODY) return text("not_empty");
        if (owner == null) return text("no_owner");
        if (!StallForm.known(stall.getLevel().registryAccess(), data.form()).equals(StallData.MARKET)) return text("for_merchants");
        MinecraftServer server = stall.getLevel().getServer();
        int most = StallList.most(server, owner);
        if (most < 0 || StallList.of(server).count(server, owner) < most) return null;
        String hint = Services.CONFIG.stallLimitHint().strip();
        MutableComponent text = most == 0 ? text("none_allowed") : most == 1 ? text("one_already") : text("too_many", most);
        return hint.isEmpty() ? text : text.append(" ").append(Component.translatable(hint)); // a text that is no key stays as it is
    }

    // ---------------------------------------------------------------- real items

    /** What the client has seen in a slot or at the mouse, as far as it is still there: never something else that has come there meanwhile. */
    @Nullable
    private static SlotUse from(ServerPlayer player, Optional<OfferedItem> item) {
        if (item.isEmpty()) return null;
        SlotUse use = item.get().use();
        List<ItemStack> inventory = player.getInventory().items;
        if (use.slot() < 0 || use.slot() >= inventory.size() && use.slot() != StallRequest.MOUSE || use.count() < 1 || use.item().isEmpty()) return null;
        ItemStack now = use.slot() == StallRequest.MOUSE ? player.containerMenu.getCarried() : inventory.get(use.slot());
        return isMeant(player, item.get(), now) ? new SlotUse(use.slot(), Math.min(use.count(), now.getCount()), now.copyWithCount(1)) : null;
    }

    private static boolean isMeant(ServerPlayer player, OfferedItem seen, ItemStack now) {
        return !now.isEmpty() && (seen.exact() ? seen.use().matches(now, player.registryAccess()) : now.is(seen.use().item().getItem()));
    }

    /** Takes items away from where {@link #from} has found them. False: nothing has changed. */
    private static boolean take(ServerPlayer player, SlotUse use, int count) {
        if (use.slot() == StallRequest.MOUSE) {
            ItemStack held = player.containerMenu.getCarried();
            if (count > held.getCount()) return false;
            player.containerMenu.setCarried(held.copyWithCount(held.getCount() - count));
            return true;
        }
        InventoryDraft draft = Moves.draft(player);
        return draft.take(use.slot(), count) && Moves.write(player, draft);
    }

    @Nullable
    private static Component put(ServerPlayer player, StallEntity stall, @Nullable Row row, StallRequest request) {
        SlotUse use = from(player, request.from());
        if (use == null) return text("item_gone");
        return row == null && request.row() != 0 ? text("row_gone") : put(player, stall, row, use);
    }

    @Nullable
    private static Component put(ServerPlayer player, StallEntity stall, @Nullable Row row, SlotUse use) {
        StallShop shop = stall.shop();
        if (row != null && row.hasLost()) return text("lost_inside");
        if (row != null && (row.buys() || !row.held().isEmpty())) return text("take_out_first");
        if (row == null && shop.rows().size() >= stall.places()) return text("no_place");
        ItemStack item = use.item();
        if (Boxes.isLocked(item)) return Boxes.why(item);
        if (size(player, item) > MOST_DATA) return text("too_much_data");
        ItemStack goods = item.copyWithCount(Math.min(use.count(), item.getMaxStackSize()));
        if (!canBeSaved(player, goods)) return text("not_savable");
        if (!take(player, use, goods.getCount())) return text("failed");
        if (row == null) shop.add(false, item, 1, List.of(), List.of(goods));
        else {
            // Something else never goes for the old price.
            if (!ExactOffer.fits(item, row.item())) shop.change(row, item, 1, List.of());
            shop.hold(shop.row(row.id()), List.of(goods));
        }
        return null;
    }

    /** Goods for selling, or what the stall pays with. At most one stack of each. */
    @Nullable
    private static Component fill(ServerPlayer player, StallShop shop, Row row, StallRequest request) {
        SlotUse only = from(player, request.from());
        return only == null && request.from().isPresent() ? text("item_gone") : fill(player, shop, row, only);
    }

    /** @param only out of this slot or from the mouse, null for the whole inventory without the hotbar */
    @Nullable
    private static Component fill(ServerPlayer player, StallShop shop, Row row, @Nullable SlotUse only) {
        if (only != null && Boxes.isLocked(only.item())) return Boxes.why(only.item());
        if (row.hasLost()) return text("lost_inside");
        List<ItemStack> wanted = row.buys() ? row.price() : List.of(row.item());
        if (wanted.isEmpty()) return text(row.money() > 0 ? "pay_money" : "price_first");
        List<ItemStack> held = new ArrayList<>(row.held().stream().map(ItemStack::copy).toList());
        // Something of an old price is still in there: without this an owner could pile up one thing after the other.
        if (held.stream().anyMatch(stack -> wanted.stream().noneMatch(like -> ExactOffer.fits(stack, like)))) return text("take_out_first");
        InventoryDraft draft = Moves.draft(player);
        ItemStack mouse = player.containerMenu.getCarried().copy();
        boolean full = true, found = false, fromMouse = only != null && only.slot() == StallRequest.MOUSE;
        for (ItemStack like : wanted) {
            // Counted anew for each part: two parts of a price can have become the same thing since, and together they are still one stack.
            int room = like.getMaxStackSize() - row.holding(held).count(like), moved = 0;
            if (room <= 0) continue;
            full = false;
            List<Integer> slots = only != null ? List.of(only.slot()) : IntStream.range(Inventory.getSelectionSize(), draft.size()).boxed().toList();
            for (int slot : slots) {
                ItemStack stack = fromMouse ? mouse : draft.get(slot);
                if (stack.isEmpty() || !ExactOffer.fits(stack, like) || Boxes.isLocked(stack)) continue;
                int count = Math.min(room - moved, only != null ? Math.min(only.count(), stack.getCount()) : stack.getCount());
                ItemStack real = stack.copyWithCount(count);
                if (count <= 0 || !fromMouse && !draft.take(slot, count)) continue;
                if (fromMouse) mouse.shrink(count);
                moved += count;
                held.stream().filter(there -> ItemStack.isSameItemSameComponents(there, real)).findFirst().ifPresentOrElse(there -> there.grow(real.getCount()), () -> held.add(real));
            }
            found |= moved > 0;
        }
        if (full) return text("row_full");
        if (!found) return text("nothing_to_fill");
        if (fromMouse) player.containerMenu.setCarried(mouse);
        else if (!Moves.write(player, draft)) return text("failed");
        shop.hold(row, held);
        return null;
    }

    /** Could {@link #fill} put more of this in? */
    private static boolean takes(Row row, ItemStack item) {
        List<ItemStack> wanted = row.buys() ? row.price() : List.of(row.item());
        return row.unread() == null && row.held().stream().allMatch(stack -> wanted.stream().anyMatch(like -> ExactOffer.fits(stack, like))) && wanted.stream().anyMatch(like -> ExactOffer.fits(item, like) && row.count(like) < like.getMaxStackSize());
    }

    /** Shift and a click. What a row pays with only goes into the one the player looks at: the same thing can be the payment of many. */
    @Nullable
    private static Component send(ServerPlayer player, StallEntity stall, @Nullable Row middle, StallRequest request) {
        SlotUse use = from(player, request.from());
        if (use == null) return text("item_gone");
        if (Boxes.isLocked(use.item())) return Boxes.why(use.item());
        List<Row> rows = stall.shop().rows();
        Row row = middle != null && takes(middle, use.item()) ? middle : rows.stream().filter(one -> !one.buys() && takes(one, use.item())).findFirst().orElse(null);
        if (row != null) return fill(player, stall.shop(), row, use);
        if (rows.size() >= stall.places() && rows.stream().anyMatch(one -> !one.buys() && ExactOffer.fits(use.item(), one.item()))) return text("full_everywhere");
        return put(player, stall, null, use);
    }

    /** One stack at most, and the player has to have a free hand for it, or the same item in it. Otherwise nothing happens, like with something a chest does not let go. */
    @Nullable
    private static Component takeUp(ServerPlayer player, StallShop shop, @Nullable Row row, StallRequest request) {
        List<ItemStack> there = row != null ? row.held() : shop.earnings();
        ItemStack kind = there.stream().filter(stack -> row != null || request.from().isPresent() && isMeant(player, request.from().get(), stack)).findFirst().orElse(ItemStack.EMPTY), held = player.containerMenu.getCarried();
        if (kind.isEmpty() || !held.isEmpty() && !ItemStack.isSameItemSameComponents(held, kind)) return null;
        int stack = Math.min(kind.getMaxStackSize(), count(of(there, kind))), count = Math.min(kind.getMaxStackSize() - held.getCount(), request.action() == StallRequest.Action.TAKE_HALF ? Math.ceilDiv(stack, 2) : stack);
        if (count <= 0) return null;
        ItemStack taken = kind.copyWithCount(held.getCount() + count);
        List<ItemStack> rest = without(there, kind, count);
        player.containerMenu.setCarried(taken);
        if (row != null) shop.hold(row, rest);
        else shop.setEarnings(rest, shop.income());
        return null;
    }

    private static List<ItemStack> of(List<ItemStack> stacks, ItemStack kind) {
        return stacks.stream().filter(stack -> ItemStack.isSameItemSameComponents(stack, kind)).toList();
    }

    /** The last ones first, so what was there first keeps its place. */
    private static List<ItemStack> without(List<ItemStack> stacks, ItemStack kind, int count) {
        List<ItemStack> rest = new ArrayList<>();
        for (ItemStack stack : stacks.reversed()) {
            int taken = ItemStack.isSameItemSameComponents(stack, kind) ? Math.min(count, stack.getCount()) : 0;
            count -= taken;
            if (taken < stack.getCount()) rest.addFirst(stack.copyWithCount(stack.getCount() - taken));
        }
        return rest;
    }

    /** What has room, the rest stays where it is. */
    @Nullable
    private static Component takeOut(ServerPlayer player, StallShop shop, Row row) {
        if (row.held().isEmpty()) return null;
        InventoryDraft draft = Moves.draft(player);
        List<ItemStack> rest = give(draft, row.held());
        if (count(rest) == count(row.held())) return text("inventory_full");
        if (!Moves.write(player, draft)) return text("failed");
        shop.hold(row, rest);
        return null;
    }

    @Nullable
    private static Component collect(ServerPlayer player, StallShop shop) {
        if (shop.earnings().isEmpty() && shop.income() == 0) return null;
        InventoryDraft draft = Moves.draft(player);
        List<ItemStack> rest = give(draft, shop.earnings());
        long money = Math.min(shop.income(), Purses.wallet(player).room()), left = shop.income() - money;
        Component why = left == 0 ? null : noRoomForMoney();
        if (count(rest) == count(shop.earnings()) && money == 0) return rest.isEmpty() ? why : text("inventory_full");
        if (!Moves.write(player, draft)) return text("failed");
        Purses.give(player, money);
        shop.setEarnings(rest, left);
        return why;
    }

    /** Only this item, as much of it as there is room for. */
    @Nullable
    private static Component collect(ServerPlayer player, StallShop shop, OfferedItem seen) {
        ItemStack kind = shop.earnings().stream().filter(stack -> isMeant(player, seen, stack)).findFirst().orElse(ItemStack.EMPTY);
        if (kind.isEmpty()) return null;
        InventoryDraft draft = Moves.draft(player);
        int all = count(of(shop.earnings(), kind)), moved = all - (int) draft.insertSome(kind, all);
        if (moved == 0) return text("inventory_full");
        if (!Moves.write(player, draft)) return text("failed");
        shop.setEarnings(without(shop.earnings(), kind, moved), shop.income());
        return null;
    }

    // ---------------------------------------------------------------- money

    private static Component noRoomForMoney() {
        return Currency.current().hasPurse() ? text("purse_full") : text("no_coins");
    }

    /** What the stall pays with: out of the purse first, then coins out of the inventory. @param coins empty: for as many trades as possible, without a rest nobody could use */
    @Nullable
    private static Component payIn(ServerPlayer player, StallShop shop, Row row, List<Chosen> coins) {
        if (row.hasLost()) return text("lost_inside");
        if (!Currency.current().hasPurse()) return text("no_coins");
        if (!row.buys() || row.cost() == 0) return text("price_first");
        if (!row.held().isEmpty()) return text("take_out_first");
        Currency currency = Currency.current();
        InventoryDraft draft = Moves.draft(player);
        Wallet wallet = Purses.wallet(player);
        long there = currency.units(draft, wallet), units = Purses.written(coins);
        if (coins.isEmpty()) units = Math.max(0, (row.paid() + Math.min(there, shop.room())) / row.cost() * row.cost() - row.paid());
        if (units < 0) return text("bad_pattern");
        if (units > shop.room() || units == 0 && shop.room() < row.cost()) return text("money_full");
        if (units > there || units == 0) return text("no_money");
        Wallet after = currency.pay(draft, wallet, units);
        if (after == null || !Moves.write(player, draft)) return text("failed");
        Purses.traded(player, after);
        shop.pay(row, units);
        return null;
    }

    /** Back into the purse. @param coins empty: all of it */
    @Nullable
    private static Component payOut(ServerPlayer player, StallShop shop, Row row, List<Chosen> coins) {
        if (row.paid() == 0) return null;
        if (!Currency.current().hasPurse()) return text("no_coins");
        long wanted = coins.isEmpty() ? row.paid() : Purses.written(coins);
        if (wanted < 0) return text("bad_pattern");
        if (wanted > row.paid()) return text("changed");
        long moved = Purses.give(player, wanted);
        if (moved > 0) shop.pay(row, -moved);
        return moved == wanted ? null : noRoomForMoney();
    }

    /** Returns what had no room. */
    private static List<ItemStack> give(InventoryDraft draft, List<ItemStack> stacks) {
        List<ItemStack> rest = new ArrayList<>();
        for (ItemStack stack : stacks) {
            int left = (int) draft.insertSome(stack, stack.getCount());
            if (left > 0) rest.add(stack.copyWithCount(left));
        }
        return rest;
    }

    private static int count(List<ItemStack> stacks) {
        return stacks.stream().mapToInt(ItemStack::getCount).sum();
    }

    @SuppressWarnings("deprecation") // NeoForge deprecates the vanilla constructor, common has no other
    private static int size(ServerPlayer player, ItemStack stack) {
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), player.registryAccess());
        try {
            ItemStack.STREAM_CODEC.encode(buffer, stack);
            return buffer.readableBytes();
        } catch (RuntimeException e) { // it cannot be sent to anybody
            return Integer.MAX_VALUE;
        } finally {
            buffer.release();
        }
    }

    /** An item that cannot be written or not be read again would be gone after the next start of the world. So it does not get into the stall at all. */
    private static boolean canBeSaved(ServerPlayer player, ItemStack stack) {
        RegistryOps<Tag> ops = player.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        try {
            return ItemStack.CODEC.encodeStart(ops, stack).flatMap(tag -> ItemStack.CODEC.parse(ops, tag)).result().filter(read -> read.getCount() == stack.getCount()).isPresent();
        } catch (RuntimeException e) { // a component of another mod
            return false;
        }
    }

    // ---------------------------------------------------------------- patterns

    /** Is this a pattern a normal client could have sent? */
    private static boolean isPattern(ServerPlayer player, ItemStack stack) {
        return !stack.isEmpty() && stack.getCount() >= 1 && stack.getCount() <= stack.getMaxStackSize() && ItemStack.validateComponents(stack.getComponents()).isSuccess() && canBeSaved(player, stack) && size(player, stack) <= StallSave.MOST_DATA;
    }

    @Nullable
    public static Component save(ServerPlayer player, StallSave request) {
        Component refusal = refusal(player, request.containerId());
        if (refusal != null) return refusal;
        StallEntity stall = ((OwnStallMenu) player.containerMenu).stall();
        StallShop shop = stall.shop();
        if (stall.seller() == null) return text("nobody_sells");
        Row row = shop.row(request.id());
        if (row == null && request.id() != 0) return text("row_gone");
        if (row != null && row.mark() != request.mark()) return text("changed");
        if (row == null && shop.rows().size() >= stall.places()) return text("no_place");
        boolean buys = row == null || row.buys();
        List<ItemStack> price = request.price().stream().map(Boxes::asPattern).toList();
        long money = request.sameMoney() ? row == null ? 0 : row.money() : Purses.written(request.money());
        if (!request.sameMoney() && !request.money().isEmpty() && !Currency.current().hasPurse()) return text("no_coins");
        if (money < 0 || money > 0 && !price.isEmpty()) return text("bad_pattern");
        if (price.stream().anyMatch(Purses::isCoin)) { // coins are always an amount, wherever they come from
            if (!price.stream().allMatch(Purses::isCoin)) return text("money_or_items");
            for (ItemStack pay : price) money += Currency.current().coin(pay).value() * pay.getCount();
            if (!Currency.current().isWritten(money)) return text("bad_pattern");
            price = List.of();
        }
        // What was paid in belongs to the old price. It would lie there, and nobody could do anything with it.
        if (row != null && row.buys() && row.money() > 0 != money > 0 && !row.isEmpty()) return text("take_out_first");
        Wish wish = null;
        if (request.wish().isPresent()) {
            if (!buys || !Brake.allows(player)) return text(buys ? "too_fast" : "bad_pattern");
            boolean free = StallStaff.mayHire(player);
            wish = Wish.of(request.wish().get(), free);
            // What an operator has allowed goes on as long as nobody changes it.
            if (row != null && wish.equals(row.wish())) wish = wish.withGranted(free || row.wish().isGranted());
            Component why = wish.refusal(stall.filters(free), stack -> isPattern(player, stack));
            if (why != null) return why;
        }
        // The example or the price of a mod that is not there: nothing takes its place before the owner has chosen something else.
        if (row != null && row.unread() != null && row.unread().isRow() && (row.unread().item() != null && (!row.buys() || ItemStack.isSameItemSameComponents(request.item(), row.item())) || row.unread().price() != null && price.isEmpty())) return row.unread().why();
        // Nobody could ever trade with such a pattern.
        for (ItemStack pattern : price) if (Boxes.isLocked(pattern)) return Boxes.why(pattern);
        if (buys && Boxes.isLocked(request.item())) return Boxes.why(request.item());
        // The goods are what really lies there, whatever the client says.
        ItemStack item = buys ? Boxes.asPattern(request.item()) : row.item();
        if (buys && !isPattern(player, item)) return text("bad_pattern");
        if (request.amount() < 1 || request.amount() > Row.most(item, wish) || price.size() > StallShop.PRICES) return text("bad_pattern");
        for (int i = 0; i < price.size(); i++) {
            ItemStack pay = price.get(i);
            if (!isPattern(player, pay) || i > 0 && ExactOffer.fits(pay, price.getFirst())) return text("bad_pattern");
        }
        if (row == null) shop.add(true, item, request.amount(), price, money, List.of(), wish);
        else shop.change(row, item, request.amount(), price, money, wish);
        return null;
    }

    /** The own templates. They count at every own stall, but how many there can be depends on the one in front of the player. */
    @Nullable
    public static Component template(ServerPlayer player, StallTemplate request) {
        Component refusal = refusal(player, request.containerId());
        if (refusal != null) return refusal;
        if (!Brake.allows(player)) return text("too_fast");
        StallEntity stall = ((OwnStallMenu) player.containerMenu).stall();
        if (request.action() != StallTemplate.Action.DELETE) return StallTemplates.save(player.server, player.getUUID(), request.name(), request.with(), request.action() == StallTemplate.Action.OVERWRITE, templates(player, stall));
        StallTemplates.delete(player.server, player.getUUID(), request.name());
        return null;
    }

    private static int templates(ServerPlayer player, StallEntity stall) {
        return StallStaff.mayHire(player) ? -1 : stall.templates();
    }

    // ---------------------------------------------------------------- the text above the stall

    /** Through the text filter of the server like a sign. That may take a while, so everything is checked again afterwards. */
    static void filter(ServerPlayer player, StallText text, Consumer<StallText> then) {
        StallText clean = text.clean();
        player.getTextFilter().processMessageBundle(clean.lines().stream().map(StallText.Line::text).toList()).thenAcceptAsync(filtered -> {
            if (player.hasDisconnected()) return;
            List<StallText.Line> lines = new ArrayList<>();
            for (int i = 0; i < clean.lines().size(); i++) lines.add(clean.line(i).withText(i < filtered.size() ? Optional.of(filtered.get(i)).map(FilteredText::filteredOrEmpty).orElse("") : ""));
            then.accept(new StallText(lines).clean());
        }, player.server);
    }

    public static void write(ServerPlayer player, StallWriting request, Consumer<Component> answer) {
        Component refusal = refusal(player, request.containerId());
        if (refusal != null) {
            answer.accept(refusal);
            return;
        }
        filter(player, request.text(), text -> {
            Component now = refusal(player, request.containerId());
            if (now == null) {
                StallEntity stall = ((OwnStallMenu) player.containerMenu).stall();
                if (!stall.look().data().text().equals(text)) stall.setData(stall.look().data().withText(text));
            }
            answer.accept(now);
        });
    }

    // ---------------------------------------------------------------- what the window shows

    /** What can change without the stall itself: who stands beside it, and whether the villager can go out. */
    public record Around(List<StallStaff.Nearby> nearby, boolean forOwners, boolean pausing, Optional<StallView.Worker> worker) {}

    public static Around around(ServerPlayer player, OwnStallMenu menu) {
        StallWorker worker = menu.stall().worker();
        return new Around(StallStaff.nearby(player, menu.stall(), menu.land), StallStaff.isForOwners(player, menu.stall()), menu.stall().isPausing(), Optional.ofNullable(worker).map(one -> new StallView.Worker(
            menu.stall().look().worker().orElseGet(() -> one.works() ? StallWorker.Shown.of(one.merchant()) : StallWorker.Shown.NOBODY), one.works() ? one.merchant().getVillagerXp() : 0, StallStaff.isBusy(menu.stall()), StallStaff.canBeReplaced(menu.stall()),
            one.missing() != null, Optional.ofNullable(StallStaff.dismissalRefused(player, menu.stall())).map(StallTrouble::text), one.works() && one.merchant() instanceof Gambler own ? own.minutesOutside() : 0)));
    }

    public static StallView view(ServerPlayer player, OwnStallMenu menu, Around around, int answered, @Nullable Component problem) {
        StallEntity stall = menu.stall();
        StallData data = stall.look().data();
        StallProgress progress = stall.progress();
        List<Integer> places = IntStream.rangeClosed(1, StallData.TIERS).map(StallEntity::places).boxed().toList();
        int next = progress.tier() < StallData.TIERS ? StallProgress.needed(progress.tier() + 1) : 0;
        var server = player.server;
        int selling = data.owner().flatMap(owner -> owner.id()).map(owner -> StallList.of(server).count(server, owner)).orElse(0);
        List<StallView.Shown> rows = stall.shop().rows().stream().map(row -> new StallView.Shown(row.id(), row.mark(), row.buys(), row.amount(), copy(row.price()), row.count(), row.buys() ? copy(row.held()) : List.of(), StallTrading.isLocked(row),
            Optional.ofNullable(row.wish()).map(Wish::text), Optional.ofNullable(row.trouble(stall.filters(false))), row.lost(), row.money(), row.paid())).toList();
        return new StallView(menu.containerId, answered, Optional.ofNullable(problem), data, data.isOwner(player.getUUID()), stall.isEmpty(),
            new StallView.Level(progress.tier(), progress.experience(), StallProgress.needed(progress.tier()), next, places),
            new StallView.Stalls(selling, data.owner().flatMap(owner -> owner.id()).map(owner -> StallList.most(server, owner)).orElse(0), Optional.ofNullable(sellingRefused(stall))), rows, copy(stall.shop().earnings()), stall.shop().lostEarnings(),
            around.nearby(), StallStaff.takesVillagers(stall) || StallStaff.takesGambler(stall), around.forOwners(), around.pausing(), Stalls.isOperator(player), StallStaff.canBeHired(stall), around.worker(), stall.filters(StallStaff.mayHire(player)), templates(player, stall), stall.shop().income(), stall.shop().room());
    }

    private static List<ItemStack> copy(List<ItemStack> stacks) {
        return stacks.stream().map(ItemStack::copy).toList();
    }
}
