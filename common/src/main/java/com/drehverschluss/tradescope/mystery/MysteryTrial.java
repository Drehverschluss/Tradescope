package com.drehverschluss.tradescope.mystery;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import javax.annotation.Nullable;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.ItemEnchantments;

/**
 * What came out when somebody has opened many of the same goods for a try. Nothing of it is real, and it does not touch the dice of any player.
 *
 * @param tries     how many
 * @param nothing   and how often nothing came out
 * @param tiers     how often each tier came
 * @param enchanted items with enchantments, or with affixes if Apotheosis gives them
 * @param levels    how often each power level came, 0 for items without one. Empty if nobody gives any
 * @param books     with one, two and three enchantments, empty if these are no books
 * @param matching  books with three that go together, the perfect ones too
 * @param perfect   and each of them on its highest level
 * @param items     how often each item came, the most frequent ones first
 */
public record MysteryTrial(int tries, int nothing, Map<Integer, Integer> tiers, int enchanted, Map<Integer, Integer> levels, List<Integer> books, int matching, int perfect, List<Hit> items) {
    public record Hit(Item item, int times) {
        static final StreamCodec<RegistryFriendlyByteBuf, Hit> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.registry(Registries.ITEM), Hit::item, ByteBufCodecs.VAR_INT, Hit::times, Hit::new);
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, MysteryTrial> STREAM_CODEC = StreamCodec.of((buffer, trial) -> {
        buffer.writeVarInt(trial.tries);
        buffer.writeVarInt(trial.nothing);
        buffer.writeMap(trial.tiers, (to, tier) -> to.writeVarInt(tier), (to, times) -> to.writeVarInt(times));
        buffer.writeVarInt(trial.enchanted);
        buffer.writeMap(trial.levels, (to, level) -> to.writeVarInt(level), (to, times) -> to.writeVarInt(times));
        ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()).encode(buffer, trial.books);
        buffer.writeVarInt(trial.matching);
        buffer.writeVarInt(trial.perfect);
        Hit.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buffer, trial.items);
    }, buffer -> new MysteryTrial(buffer.readVarInt(), buffer.readVarInt(), buffer.readMap(from -> from.readVarInt(), from -> from.readVarInt()), buffer.readVarInt(), buffer.readMap(from -> from.readVarInt(), from -> from.readVarInt()), ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()).decode(buffer), buffer.readVarInt(),
        buffer.readVarInt(), Hit.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buffer)));

    static MysteryTrial run(MysteryGoods goods, int tries, ServerLevel level, @Nullable ServerPlayer player) {
        RandomSource random = RandomSource.create();
        Map<Integer, Integer> tiers = new TreeMap<>(), levels = new TreeMap<>();
        Map<Item, Integer> items = new HashMap<>();
        boolean book = goods.content() instanceof MysteryGoods.Content.Book;
        Integer[] books = {0, 0, 0};
        int nothing = 0, enchanted = 0, matching = 0, perfect = 0;
        for (int i = 0; i < tries; i++) {
            Find find = MysteryDice.open(goods, random, level, player);
            if (find == null) {
                nothing++;
                continue;
            }
            ItemStack stack = find.stack();
            if (book) {
                books[Math.clamp(stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY).size(), 1, 3) - 1]++;
                if (find.isGreatBook()) matching++;
                if (find.book() == Find.BookLuck.PERFECT) perfect++;
                continue;
            }
            tiers.merge(find.tier(), 1, Integer::sum);
            if (MysteryFiles.mods().affixes() ? find.affixes() : stack.isEnchanted()) enchanted++;
            if (MysteryFiles.mods().power()) levels.merge(com.drehverschluss.tradescope.platform.Services.PLATFORM.powerLevel(stack), 1, Integer::sum);
            items.merge(stack.getItem(), 1, Integer::sum);
        }
        List<Hit> hits = new ArrayList<>();
        items.forEach((item, times) -> hits.add(new Hit(item, times)));
        hits.sort(java.util.Comparator.comparingInt(Hit::times).reversed().thenComparing(hit -> hit.item.toString()));
        return new MysteryTrial(tries, nothing, tiers, enchanted, levels, book ? List.of(books) : List.of(), matching, perfect, hits);
    }

    /** How many were there at all. */
    public int found() {
        return tries - nothing;
    }
}
