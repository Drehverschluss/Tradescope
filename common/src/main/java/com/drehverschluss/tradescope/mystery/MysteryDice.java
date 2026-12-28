package com.drehverschluss.tradescope.mystery;

import com.drehverschluss.tradescope.mystery.Find.BookLuck;
import com.drehverschluss.tradescope.mystery.MysteryGoods.Content;
import com.drehverschluss.tradescope.mystery.Pot.Choice;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Unit;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;

/**
 * Finds out what mystery goods are. The luck of the player changes nothing, otherwise everybody would put on other gear for it. The same dice always fall the same way: see {@link #of}.
 */
public final class MysteryDice {
    /** A loot table may refuse, for example because of the place. Then the next ones of the same row are tried. */
    private static final int TRIES = 10;

    private MysteryDice() {}

    /**
     * The dice for the n-th item of these goods a player opens. If the server crashes, or somebody goes back to an older copy of the world, the inventory and the number go back together, and the
     * same comes out again. Every kind of goods has a row of its own, so nobody can use up bad luck with something cheaper either.
     *
     * @param secret of the world, never sent to anybody
     */
    public static RandomSource of(long secret, UUID player, String goods, int number) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(ByteBuffer.allocate(3 * Long.BYTES + Integer.BYTES).putLong(secret).putLong(player.getMostSignificantBits()).putLong(player.getLeastSignificantBits()).putInt(number).array());
            ByteBuffer seed = ByteBuffer.wrap(digest.digest(goods.getBytes(StandardCharsets.UTF_8)));
            return new XoroshiroRandomSource(seed.getLong(), seed.getLong());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Null if nothing comes out. @param player null: only to try it out */
    @Nullable
    public static Find open(MysteryGoods goods, RandomSource random, ServerLevel level, @Nullable ServerPlayer player) {
        if (goods.isEmpty()) return null;
        Find find = switch (goods.content()) {
            case Content.Items items -> item(items.pot(), goods.odds(), random, level);
            case Content.Book book -> book(book.enchantments(), goods.odds(), random);
            case Content.Table table -> {
                for (int i = 0; i < TRIES; i++) {
                    List<ItemStack> all = loot(level, player, table.table(), random.nextLong());
                    if (all.size() == 1) yield new Find(all.getFirst(), 0, MysteryFiles.SERVER.guessTier(all.getFirst()), BookLuck.NONE);
                }
                yield null;
            }
        };
        if (find != null) find.stack().set(Mystery.LUCKY, Unit.INSTANCE);
        return find;
    }

    private static Find item(Pot pot, Odds odds, RandomSource random, ServerLevel level) {
        int drawn = odds.drawTier(random), tier = pot.instead(drawn);
        List<Choice> choices = pot.tiers().get(tier);
        Choice choice = choices.get(random.nextInt(choices.size()));
        ItemStack stack = choice.thing().stack();
        // Always both dice, so what comes next does not depend on what this one was.
        boolean enchanted = Odds.hits(odds.enchanted(), random);
        int strength = random.nextIntBetweenInclusive(odds.from(), odds.to());
        if (enchanted && !choice.exact() && !stack.isEnchanted()) {
            var possible = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(EnchantmentTags.IN_ENCHANTING_TABLE);
            if (possible.isPresent()) stack = EnchantmentHelper.enchantItem(random, stack, strength, possible.get().stream().filter(one -> !one.is(EnchantmentTags.CURSE)));
        }
        return new Find(stack, drawn, tier, BookLuck.NONE);
    }

    /** Which enchantments and on which levels, by their place in the list. Any of them can come together, only never the same one twice. */
    public static int[] drawBook(List<Holder<Enchantment>> all, Odds odds, RandomSource random) {
        int count = Math.min(odds.drawEnchantments(random), all.size());
        int[] drawn = new int[2 * count];
        for (int i = 0; i < count; i++) {
            int one = random.nextInt(all.size() - i);
            // The smaller ones are gone already: step over them.
            int[] before = java.util.stream.IntStream.range(0, i).map(k -> drawn[2 * k]).sorted().toArray();
            for (int gone : before) if (one >= gone) one++;
            drawn[2 * i] = one;
            drawn[2 * i + 1] = 1 + random.nextInt(all.get(one).value().getMaxLevel());
        }
        return drawn;
    }

    private static Find book(List<Holder<Enchantment>> all, Odds odds, RandomSource random) {
        int[] drawn = drawBook(all, odds, random);
        ItemStack stack = new ItemStack(Items.ENCHANTED_BOOK);
        ItemEnchantments.Mutable enchantments = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        for (int i = 0; i < drawn.length; i += 2) enchantments.set(all.get(drawn[i]), drawn[i + 1]);
        stack.set(DataComponents.STORED_ENCHANTMENTS, enchantments.toImmutable());
        // What is really in the book counts: another mod may have limited it.
        return new Find(stack, 0, 0, luck(stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY)));
    }

    static BookLuck luck(ItemEnchantments book) {
        List<Holder<Enchantment>> all = List.copyOf(book.keySet());
        if (all.size() < 3) return all.size() == 2 ? BookLuck.TWO : BookLuck.ONE;
        if (!goTogether(all)) return BookLuck.THREE;
        return all.stream().allMatch(one -> book.getLevel(one) >= one.value().getMaxLevel()) ? BookLuck.PERFECT : BookLuck.MATCHING;
    }

    /** No curse, none that excludes another one, and there is an item that can have all of them at once. */
    public static boolean goTogether(List<Holder<Enchantment>> all) {
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).is(EnchantmentTags.CURSE)) return false;
            for (int k = 0; k < i; k++) if (!Enchantment.areCompatible(all.get(i), all.get(k))) return false;
        }
        Set<Holder<Item>> items = new HashSet<>(all.getFirst().value().getSupportedItems().stream().toList());
        for (Holder<Enchantment> one : all) items.retainAll(new HashSet<>(one.value().getSupportedItems().stream().toList()));
        return !items.isEmpty();
    }

    /** What a loot table gives, without empty ones. Only what stands in it, not what other mods add to loot everywhere: that would be a second item. */
    static List<ItemStack> loot(ServerLevel level, @Nullable ServerPlayer player, ResourceKey<LootTable> table, long seed) {
        LootParams.Builder params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, player == null ? Vec3.atCenterOf(level.getSharedSpawnPos()) : player.position()).withLuck(0);
        if (player != null) params.withParameter(LootContextParams.THIS_ENTITY, player);
        LootContext context = new LootContext.Builder(params.create(LootContextParamSets.CHEST)).withOptionalRandomSeed(seed == 0 ? 1 : seed).create(Optional.empty());
        List<ItemStack> all = new ArrayList<>();
        level.getServer().reloadableRegistries().getLootTable(table).getRandomItemsRaw(context, stack -> {
            if (!stack.isEmpty()) all.add(stack);
        });
        return all.size() == 1 && all.getFirst().getCount() > all.getFirst().getMaxStackSize() ? List.of() : all;
    }
}
