package com.drehverschluss.tradescope.mystery;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.mystery.Find.BookLuck;
import com.drehverschluss.tradescope.mystery.MysteryGoods.Content;
import com.drehverschluss.tradescope.mystery.Pot.Choice;
import com.drehverschluss.tradescope.platform.Services;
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
            case Content.Items items -> item(items.pot(), goods.odds(), random, level, player);
            case Content.Book book -> book(book.enchantments(), goods.odds(), random);
            case Content.Table table -> {
                for (int i = 0; i < TRIES; i++) {
                    List<ItemStack> all = loot(level, player, table.table(), random.nextLong());
                    if (all.size() == 1) yield table(table.table(), all.getFirst(), goods.odds(), random, level, player);
                }
                yield null;
            }
        };
        if (find != null && find.book() == BookLuck.NONE) find = withPower(find, goods.odds().power().with(MysteryFiles.mods()), random, player);
        if (find != null) find.stack().set(Mystery.LUCKY, Unit.INSTANCE);
        return find;
    }

    /** The table decides what it is and how rare that is. Only what it leaves out comes on top. */
    private static Find table(ResourceKey<LootTable> table, ItemStack stack, Odds odds, RandomSource random, ServerLevel level, @Nullable ServerPlayer player) {
        MysteryMods mods = MysteryFiles.mods();
        boolean affixes = mods.affixes() && Services.PLATFORM.hasAffixes(stack);
        // With affixes on it RarityCore would only say how rare those are.
        int tier = MysteryFiles.SERVER.guessTier(affixes ? new ItemStack(stack.getItem()) : stack);
        boolean second = Odds.hits(mods.affixes() ? odds.affixes() : odds.enchanted(), random);
        if (second && mods.affixes() && !affixes) {
            ItemStack with = Services.PLATFORM.withAffixes(stack.copy(), new XoroshiroRandomSource(random.nextLong(), random.nextLong()), level, player);
            affixes = with != null;
            if (with != null) stack = with;
        } else if (second && !mods.affixes()) stack = enchanted(stack, random.nextIntBetweenInclusive(odds.from(), odds.to()), random, level);
        return new Find(stack, MysteryFiles.isRare(table, tier) ? tier : 0, tier, BookLuck.NONE, affixes, mods.rarest());
    }

    /** Like at the enchanting table. What has enchantments already stays as it is. */
    private static ItemStack enchanted(ItemStack stack, int strength, RandomSource random, ServerLevel level) {
        if (stack.isEnchanted()) return stack;
        var possible = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(EnchantmentTags.IN_ENCHANTING_TABLE);
        return possible.isEmpty() ? stack : EnchantmentHelper.enchantItem(random, stack, strength, possible.get().stream().filter(one -> !one.is(EnchantmentTags.CURSE)));
    }

    /** Last of all, like at a boss: first the affixes, then the level. An item that brings a level of its own keeps it, the first one is just the ground everything stands on. */
    private static Find withPower(Find find, Power power, RandomSource random, @Nullable ServerPlayer player) {
        if (power.mode() == Power.Mode.OFF) return find;
        int level = power.draw(random, player == null ? 1 : Services.PLATFORM.worldTier(player));
        return Services.PLATFORM.powerLevel(find.stack()) > 1 ? find : new Find(Services.PLATFORM.withPowerLevel(find.stack(), level), find.drawn(), find.tier(), find.book(), find.affixes(), find.rarest());
    }

    private static Find item(Pot pot, Odds odds, RandomSource random, ServerLevel level, @Nullable ServerPlayer player) {
        MysteryMods mods = MysteryFiles.mods();
        int drawn = odds.drawTier(random), tier = pot.instead(drawn);
        List<Choice> choices = pot.tiers().get(tier);
        Choice choice = choices.get(random.nextInt(choices.size()));
        if (mods.rarity()) {
            // Before there are affixes on it RarityCore has to say exactly the level that was drawn.
            for (int i = 1; i < TRIES && !MysteryFiles.isCurrent(choice); i++) choice = choices.get(random.nextInt(choices.size()));
            if (!MysteryFiles.isCurrent(choice)) {
                choice = substitute(pot, tier);
                tier = MysteryFiles.SERVER.guessTier(choice.thing().stack());
            }
        }
        ItemStack stack = choice.thing().stack();
        // Always both dice, so what comes next does not depend on what this one was.
        boolean enchanted = Odds.hits(mods.affixes() ? odds.affixes() : odds.enchanted(), random);
        int strength = random.nextIntBetweenInclusive(odds.from(), odds.to());
        if (mods.affixes()) { // dice of their own, so nothing after them depends on how many Apotheosis needs
            RandomSource own = new XoroshiroRandomSource(random.nextLong(), random.nextLong());
            ItemStack with = enchanted && !choice.exact() ? Services.PLATFORM.withAffixes(stack.copy(), own, level, player) : null;
            return new Find(with == null ? stack : with, drawn, tier, BookLuck.NONE, with != null, mods.rarest());
        }
        if (enchanted && !choice.exact()) stack = enchanted(stack, strength, random, level);
        return new Find(stack, drawn, tier, BookLuck.NONE, false, mods.rarest());
    }

    /** RarityCore says something else about everything that was tried: the first item it still gives this level, otherwise the best one below it. So nobody gets something better than what was drawn. */
    private static Choice substitute(Pot pot, int tier) {
        List<Choice> all = pot.tiers().values().stream().flatMap(List::stream).toList();
        java.util.function.ToIntFunction<Choice> now = choice -> MysteryFiles.SERVER.guessTier(choice.thing().stack());
        Choice found = all.stream().filter(choice -> now.applyAsInt(choice) <= tier).max(java.util.Comparator.comparingInt(now)).orElseGet(() -> all.stream().min(java.util.Comparator.comparingInt(now)).orElseThrow());
        Constants.LOG.warn("RarityCore gives no item of these mystery goods the level {} any more, {} is taken instead", tier, found.thing().item().getRegisteredName());
        return found;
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
        return new Find(stack, 0, 0, luck(stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY)), false, MysteryFiles.mods().rarest());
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
