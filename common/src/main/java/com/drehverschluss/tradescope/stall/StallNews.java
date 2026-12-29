package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.network.stall.StallMessages;
import com.drehverschluss.tradescope.network.stall.StallMessages.Kind;
import com.drehverschluss.tradescope.network.stall.StallMessagesSeen;
import com.drehverschluss.tradescope.network.stall.StallSale;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.stall.StallShop.Row;
import com.drehverschluss.tradescope.stall.StallShop.Sale;
import com.drehverschluss.tradescope.trade.Currency;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * What the owners of stalls read about them. Counted in the data of the world and not in the stall, which is hardly ever loaded when its owner comes back. Only the owner gets anything,
 * and a trade never depends on it. Server thread only.
 */
public final class StallNews extends SavedData {
    private static final String FILE = Constants.MOD_ID + "_stall_news";
    /** Ticks between two packets, and until something new is a message of its own. */
    private static final int PAUSE = 10, TOGETHER = 100, LOOK = 40;
    private static final int MOST_CUSTOMERS = 1000, MOST_PROBLEMS = 64, LONGEST_NAME = 100;

    /** @param row 0: the whole stall */
    private record Key(UUID stall, int row, Kind kind) {}

    private static final class Problem {
        final Component item;
        GlobalPos place;
        /** The {@link Owner#number} it came with. */
        final int number;
        /** Clicked away. It does not come again before it was over. */
        boolean seen;
        /** It happened while the owner was not there. */
        final boolean away;

        Problem(Component item, GlobalPos place, int number, boolean seen, boolean away) {
            this.item = item;
            this.place = place;
            this.number = number;
            this.seen = seen;
            this.away = away;
        }
    }

    private static final class Owner {
        final Map<Key, Problem> problems = new LinkedHashMap<>();
        int number;
        /** While the owner was not there. */
        int sold, bought, awayNumber;
        long emeralds, coins;
        /** Not saved: the client has to be told. */
        boolean isNew;
        @Nullable
        Batch batch;

        boolean isEmpty() {
            return problems.isEmpty() && sold == 0 && bought == 0 && batch == null;
        }

        void changed() {
            number++;
            isNew = true;
        }
    }

    /** Everything that was sold within some seconds. */
    private static final class Batch {
        final int number;
        int sold, bought, count;
        ItemStack item = ItemStack.EMPTY;
        boolean same = true, empty, isNew;
        final Map<Component, StallSale.Money> money = new LinkedHashMap<>();
        final Set<UUID> customers = new HashSet<>();
        String customer = "";
        /** Money, in the smallest coin. */
        long coins;
        long last;

        Batch(int number) {
            this.number = number;
        }

        void add(ItemStack what, int pieces) {
            same &= item.isEmpty() || ItemStack.isSameItemSameComponents(item, what);
            count = same ? count + pieces : pieces;
            item = what.copyWithCount(1);
        }

        void add(ItemStack pay, long pieces) {
            Component key = pay.getHoverName();
            StallSale.Money before = money.get(key);
            money.put(key, new StallSale.Money(pay.copyWithCount(1), pieces + (before == null ? 0 : before.count())));
        }
    }

    private final Map<UUID, Owner> owners = new HashMap<>();
    private int lastBatch;
    private long now;

    private StallNews() {}

    public static StallNews of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(StallNews::new, StallNews::load, DataFixTypes.SAVED_DATA_COMMAND_STORAGE), FILE);
    }

    // ---------------------------------------------------------------- what happens at a stall

    /** After everything has changed hands. Whatever goes wrong in here, the trade stays as it is. */
    static void traded(StallEntity stall, ServerPlayer customer, List<Sale> sales) {
        try {
            UUID owner = stall.seller();
            if (owner == null || owner.equals(customer.getUUID())) return;
            of(customer.server).count(customer.server, stall, owner, customer, sales);
        } catch (RuntimeException | LinkageError e) {
            Constants.LOG.error("The owner of the shop at {} is not told about a trade", stall.getBlockPos().toShortString(), e);
        }
    }

    private void count(MinecraftServer server, StallEntity stall, UUID id, ServerPlayer customer, List<Sale> sales) {
        Owner owner = owners.computeIfAbsent(id, key -> new Owner());
        boolean away = server.getPlayerList().getPlayer(id) == null;
        if (!away && (owner.batch == null || now - owner.batch.last > TOGETHER)) owner.batch = new Batch(++lastBatch);
        for (Sale sale : sales) {
            Row row = sale.row();
            Row left = stall.shop().row(row.id());
            boolean empty = left != null && left.uses() == 0;
            if (empty) add(owner, stall, row.id(), row.buys() ? Kind.PAYMENT_GONE : Kind.SOLD_OUT, title(row), away);
            long emeralds = 0, coins = (row.buys() ? -row.cost() : row.cost()) * sale.bundles();
            for (ItemStack pay : row.price()) if (Currency.atStall().isMoney(pay)) emeralds += (long) pay.getCount() * sale.bundles();
            if (away) {
                if (row.buys()) owner.bought += sale.bundles();
                else owner.sold += sale.bundles();
                owner.emeralds += row.buys() ? -emeralds : emeralds;
                owner.coins += coins;
                continue;
            }
            Batch batch = owner.batch;
            if (row.buys()) batch.bought += sale.bundles();
            else batch.sold += sale.bundles();
            List<ItemStack> handed = row.buys() && sale.handed() != null ? sale.handed() : List.of();
            if (row.wish() == null || handed.isEmpty()) batch.add(row.item(), row.amount() * sale.bundles());
            else handed.forEach(stack -> batch.add(stack, stack.getCount()));
            for (ItemStack pay : row.price()) batch.add(pay, (row.buys() ? -1L : 1L) * pay.getCount() * sale.bundles());
            batch.coins += coins;
            batch.empty = empty;
        }
        if (away) {
            owner.changed();
            owner.awayNumber = owner.number;
        } else {
            owner.batch.customer = customer.getScoreboardName();
            if (owner.batch.customers.size() < MOST_CUSTOMERS) owner.batch.customers.add(customer.getUUID());
            owner.batch.last = now;
            owner.batch.isNew = true;
        }
        if (StallTrading.isFull(stall)) add(owner, stall, 0, Kind.STALL_FULL, Component.empty(), away);
        setDirty();
    }

    private void add(Owner owner, StallEntity stall, int row, Kind kind, Component item, boolean away) {
        Key key = new Key(stall.id(), row, kind);
        if (owner.problems.containsKey(key)) return;
        owner.changed();
        owner.problems.put(key, new Problem(item, GlobalPos.of(stall.getLevel().dimension(), stall.getBlockPos()), owner.number, false, away));
        setDirty();
    }

    /** What the row is about. An item whose mod is not there has only its id. */
    private static Component title(Row row) {
        if (row.wish() != null && row.wish().wanted() != null) return row.wish().wanted().group();
        if (row.unread() != null && row.unread().item() instanceof CompoundTag saved && !saved.getString("id").isEmpty()) return Component.literal(saved.getString("id"));
        Component name = row.item().getHoverName();
        return name.getString().length() > LONGEST_NAME ? row.item().getItem().getDescription() : name.copy();
    }

    /** After every change of a loaded stall, and now and then: what is over does not have to be clicked away. */
    static void look(StallEntity stall) {
        UUID id = stall.seller();
        if (id == null || !(stall.getLevel() instanceof ServerLevel level)) return;
        StallNews news = of(level.getServer());
        Owner owner = news.owners.get(id);
        for (Row row : stall.shop().rows()) if (row.trouble(stall.filters(false)) != null) {
            if (owner == null) news.owners.put(id, owner = new Owner());
            news.add(owner, stall, row.id(), Kind.ROW_HALTED, title(row), level.getServer().getPlayerList().getPlayer(id) == null);
        }
        if (owner == null) return;
        GlobalPos place = GlobalPos.of(level.dimension(), stall.getBlockPos());
        boolean over = owner.problems.entrySet().removeIf(one -> one.getKey().stall.equals(stall.id()) && isOver(stall, one.getKey()));
        for (Map.Entry<Key, Problem> one : owner.problems.entrySet()) if (one.getKey().stall.equals(stall.id()) && !one.getValue().place.equals(place)) {
            one.getValue().place = place; // it was turned or moved
            over = true;
        }
        if (!over) return;
        owner.changed();
        news.setDirty();
    }

    private static boolean isOver(StallEntity stall, Key key) {
        Row row = stall.shop().row(key.row);
        return switch (key.kind) {
            case SOLD_OUT, PAYMENT_GONE -> row == null || row.uses() > 0;
            case ROW_HALTED -> row == null || row.trouble(stall.filters(false)) == null;
            case STALL_FULL -> !StallTrading.isFull(stall);
        };
    }

    // ---------------------------------------------------------------- telling the owner

    public static void tick(MinecraftServer server) {
        StallNews news = of(server);
        news.now++;
        if (news.now % PAUSE != 0 || news.owners.isEmpty()) return;
        if (news.now % LOOK == 0) news.owners.forEach((id, owner) -> news.forgetGone(server, id, owner));
        news.owners.forEach((id, owner) -> {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) news.send(player, owner);
        });
        news.owners.values().removeIf(owner -> {
            if (owner.batch != null && !owner.batch.isNew && news.now - owner.batch.last > TOGETHER) owner.batch = null;
            return owner.isEmpty() && !owner.isNew;
        });
    }

    /** The stall does not stand there any more, or somebody else sells there. Never loads anything. */
    private void forgetGone(MinecraftServer server, UUID id, Owner owner) {
        if (!owner.problems.entrySet().removeIf(one -> {
            GlobalPos place = one.getValue().place;
            ServerLevel level = server.getLevel(place.dimension());
            return level == null || level.isLoaded(place.pos()) && !(level.getBlockEntity(place.pos()) instanceof StallEntity stall && id.equals(stall.seller()) && stall.id().equals(one.getKey().stall));
        })) return;
        owner.changed();
        setDirty();
    }

    private void send(ServerPlayer player, Owner owner) {
        Batch batch = owner.batch;
        if (batch != null && batch.isNew) {
            batch.isNew = false;
            List<StallSale.Money> money = batch.money.values().stream().filter(one -> one.count() != 0).sorted(java.util.Comparator.comparing(one -> !Currency.atStall().isMoney(one.item()))).limit(3).toList();
            Services.NETWORK.sendToPlayer(player, new StallSale(batch.number, batch.sold, batch.bought, batch.item, batch.count, batch.same, money, batch.customer, batch.customers.size(), batch.empty, batch.coins));
        }
        if (!owner.isNew) return;
        owner.isNew = false;
        Services.NETWORK.sendToPlayer(player, messages(owner));
    }

    private static StallMessages messages(Owner owner) {
        List<StallMessages.Problem> problems = new ArrayList<>();
        Set<UUID> stalls = new HashSet<>();
        int empty = 0;
        for (Map.Entry<Key, Problem> one : owner.problems.entrySet()) {
            Problem problem = one.getValue();
            if (problem.seen) continue;
            Kind kind = one.getKey().kind;
            if (problem.away && (kind == Kind.SOLD_OUT || kind == Kind.PAYMENT_GONE)) empty++;
            stalls.add(one.getKey().stall);
            if (problems.size() < MOST_PROBLEMS) problems.add(new StallMessages.Problem(kind, problem.item, problem.place.pos().toShortString()));
        }
        Optional<StallMessages.Away> away = owner.sold == 0 && owner.bought == 0 ? Optional.empty() : Optional.of(new StallMessages.Away(owner.sold, owner.bought, owner.emeralds, empty, owner.coins));
        return new StallMessages(owner.number, away, problems, stalls.size());
    }

    /** What has not been clicked away the last time is there again. */
    public static void joined(ServerPlayer player) {
        Owner owner = of(player.server).owners.get(player.getUUID());
        if (owner == null) return;
        owner.isNew = !messages(owner).isEmpty();
        owner.batch = null;
    }

    public static void onSeen(ServerPlayer player, StallMessagesSeen packet) {
        StallNews news = of(player.server);
        Owner owner = news.owners.get(player.getUUID());
        if (owner == null) return;
        for (Problem problem : owner.problems.values()) problem.seen |= problem.number <= packet.number();
        if (owner.awayNumber <= packet.number()) {
            owner.sold = owner.bought = 0;
            owner.emeralds = owner.coins = 0;
        }
        owner.isNew = true;
        news.setDirty();
    }

    // ---------------------------------------------------------------- the file

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag all = new ListTag();
        owners.forEach((id, owner) -> {
            if (owner.problems.isEmpty() && owner.sold == 0 && owner.bought == 0) return;
            CompoundTag one = new CompoundTag();
            one.putUUID("owner", id);
            one.putInt("number", owner.number);
            one.putInt("sold", owner.sold);
            one.putInt("bought", owner.bought);
            one.putLong("emeralds", owner.emeralds);
            if (owner.coins != 0) one.putLong("coins", owner.coins);
            one.putInt("away_number", owner.awayNumber);
            ListTag problems = new ListTag();
            owner.problems.forEach((key, problem) -> {
                CompoundTag saved = new CompoundTag();
                saved.putUUID("stall", key.stall);
                saved.putInt("row", key.row);
                saved.putString("kind", key.kind.name());
                saved.putString("item", Component.Serializer.toJson(problem.item, registries));
                GlobalPos.CODEC.encodeStart(NbtOps.INSTANCE, problem.place).ifSuccess(place -> saved.put("place", place));
                saved.putInt("number", problem.number);
                saved.putBoolean("seen", problem.seen);
                saved.putBoolean("away", problem.away);
                problems.add(saved);
            });
            one.put("problems", problems);
            all.add(one);
        });
        tag.put("owners", all);
        return tag;
    }

    private static StallNews load(CompoundTag tag, HolderLookup.Provider registries) {
        StallNews news = new StallNews();
        for (Tag entry : tag.getList("owners", Tag.TAG_COMPOUND)) {
            CompoundTag one = (CompoundTag) entry;
            if (!one.hasUUID("owner")) continue;
            Owner owner = new Owner();
            owner.number = one.getInt("number");
            owner.sold = one.getInt("sold");
            owner.bought = one.getInt("bought");
            owner.emeralds = one.getLong("emeralds");
            owner.coins = one.getLong("coins");
            owner.awayNumber = one.getInt("away_number");
            for (Tag part : one.getList("problems", Tag.TAG_COMPOUND)) {
                CompoundTag saved = (CompoundTag) part;
                Kind kind = java.util.Arrays.stream(Kind.values()).filter(value -> value.name().equals(saved.getString("kind"))).findFirst().orElse(null);
                GlobalPos place = GlobalPos.CODEC.parse(NbtOps.INSTANCE, saved.get("place")).result().orElse(null);
                if (kind == null || place == null || !saved.hasUUID("stall")) continue;
                owner.problems.put(new Key(saved.getUUID("stall"), saved.getInt("row"), kind), new Problem(item(saved.getString("item"), registries), place, saved.getInt("number"), saved.getBoolean("seen"), saved.getBoolean("away")));
            }
            news.owners.put(one.getUUID("owner"), owner);
        }
        return news;
    }

    private static Component item(String json, HolderLookup.Provider registries) {
        try {
            Component item = Component.Serializer.fromJson(json, registries);
            return item == null ? Component.empty() : item;
        } catch (RuntimeException e) { // only a name
            return Component.empty();
        }
    }
}
