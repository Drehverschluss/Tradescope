package com.drehverschluss.tradescope.sale;

import com.drehverschluss.tradescope.Constants;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;

/** Sales an operator has started, and the secret of this world all sales are drawn with. Server thread only. */
public final class SaleEvents extends SavedData {
    private static final String FILE = Constants.MOD_ID + "_sales";

    /**
     * @param trader  null for all of them
     * @param village 0 for all of them
     * @param percent how much less, 0 for the usual amount
     * @param last    the last day of it
     */
    public record Event(int id, @Nullable ResourceLocation trader, int village, int percent, int last) {
        boolean isAbout(@Nullable ResourceLocation trader, int village) {
            return java.util.Objects.equals(this.trader, trader) && this.village == village;
        }
    }

    private long secret = new SecureRandom().nextLong();
    private final List<Event> events = new ArrayList<>();
    private int lastId;

    private SaleEvents() {
        setDirty();
    }

    public static SaleEvents of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(SaleEvents::new, SaleEvents::load, DataFixTypes.SAVED_DATA_COMMAND_STORAGE), FILE);
    }

    long secret() {
        return secret;
    }

    /** Those that are not over yet. */
    List<Event> all(int today) {
        if (events.removeIf(event -> event.last < today)) setDirty();
        return List.copyOf(events);
    }

    /** The one that counts for a merchant: for its village before all villages, for its kind before all kinds. */
    @Nullable
    Event find(int today, @Nullable ResourceLocation trader, int village) {
        if (events.isEmpty()) return null;
        Event best = null;
        for (Event event : all(today)) {
            if (event.trader != null && !event.trader.equals(trader) || event.village != 0 && event.village != village) continue;
            if (best == null || rank(event) >= rank(best)) best = event;
        }
        return best;
    }

    private static int rank(Event event) {
        return (event.village != 0 ? 2 : 0) + (event.trader != null ? 1 : 0);
    }

    /** Another one about the same merchants is over with that. */
    Event start(@Nullable ResourceLocation trader, int village, int percent, int last) {
        events.removeIf(event -> event.isAbout(trader, village));
        Event event = new Event(++lastId, trader, village, percent, last);
        events.add(event);
        setDirty();
        return event;
    }

    /** @param trader null for all of them, @param village 0 for everywhere. Returns how many there were */
    int stop(@Nullable ResourceLocation trader, int village) {
        int before = events.size();
        events.removeIf(event -> (trader == null || trader.equals(event.trader)) && (village == 0 || village == event.village));
        setDirty();
        return before - events.size();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putLong("secret", secret);
        tag.putInt("last", lastId);
        ListTag list = new ListTag();
        for (Event event : events) {
            CompoundTag one = new CompoundTag();
            one.putInt("id", event.id);
            if (event.trader != null) one.putString("trader", event.trader.toString());
            one.putInt("village", event.village);
            one.putInt("percent", event.percent);
            one.putInt("until", event.last);
            list.add(one);
        }
        if (!list.isEmpty()) tag.put("events", list);
        return tag;
    }

    private static SaleEvents load(CompoundTag tag, HolderLookup.Provider registries) {
        SaleEvents all = new SaleEvents();
        if (tag.contains("secret")) all.secret = tag.getLong("secret");
        all.lastId = tag.getInt("last");
        for (Tag each : tag.getList("events", Tag.TAG_COMPOUND)) {
            CompoundTag one = (CompoundTag) each;
            ResourceLocation trader = one.contains("trader") ? ResourceLocation.tryParse(one.getString("trader")) : null;
            if (one.contains("trader") && trader == null) continue;
            all.events.add(new Event(one.getInt("id"), trader, one.getInt("village"), one.getInt("percent"), one.getInt("until")));
        }
        return all;
    }
}
