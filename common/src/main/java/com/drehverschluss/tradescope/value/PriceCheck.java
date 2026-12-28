package com.drehverschluss.tradescope.value;

import com.drehverschluss.tradescope.trade.ExactPrice;
import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.server.Boxes;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trader.AllOffers;
import com.drehverschluss.tradescope.trader.AllOffers.Asked;
import com.drehverschluss.tradescope.trader.AllOffers.Known;
import com.drehverschluss.tradescope.value.Materials.Made;
import com.drehverschluss.tradescope.value.Materials.Need;
import com.drehverschluss.tradescope.value.Materials.Way;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;

/** Looks for ways to make money out of nothing: goods that cost less at one merchant than another one pays, bought directly or made out of what is bought. It only tells, it never changes anything. */
public final class PriceCheck {
    static final String FILE = "config/tradescope/check.txt";

    /** @param costs emeralds for everything the merchant wants at once, @param crafted there is a recipe in between */
    public record Finding(String item, int count, Fraction costs, Fraction pays, String how, String buyer, boolean crafted) {
        Fraction gain() {
            return pays.minus(costs);
        }

        @Override
        public String toString() {
            return count + " x " + item + ": costs " + ValueFile.text(costs) + ", " + buyer + " pays " + ValueFile.text(pays) + " (" + how + ")";
        }
    }

    /**
     * @param usual      with the normal prices
     * @param discounted only with the largest discount there can be
     * @param found      found items that bring at least what they can cost
     */
    public record Result(List<Finding> usual, List<Finding> discounted, List<Finding> found, boolean written) {}

    private PriceCheck() {}

    public static Result run(MinecraftServer server) {
        List<Known> offers = AllOffers.collect(server).stream().filter(known -> !known.replaced()).toList();
        List<Made> made = new ArrayList<>();
        List<Way> recipes = Materials.recipes(server, made);
        Materials worth = ValueList.create(offers, recipes, new ValueFile("none"), Currency.current().hasPurse(), item -> false).materials();
        Materials usual = materials(offers, recipes, worth, false), least = materials(offers, recipes, worth, true);
        List<Finding> normal = new ArrayList<>(resold(offers, usual, false));
        Set<String> seen = normal.stream().map(finding -> finding.item + finding.buyer).collect(Collectors.toSet());
        List<Finding> discounted = new ArrayList<>(resold(offers, least, true).stream().filter(finding -> !seen.contains(finding.item + finding.buyer)).toList());
        for (Asked asked : AllOffers.asked()) {
            Finding one = wanted(asked, offers, made, usual, false);
            if (one != null) normal.add(one);
            else if ((one = wanted(asked, offers, made, least, true)) != null) discounted.add(one);
        }
        normal = sorted(normal);
        discounted = sorted(discounted);
        List<Finding> found = Values.isReady() ? found(offers, least) : List.of();
        return new Result(normal, discounted, found, write(normal, discounted, found));
    }

    /** What everything costs if it is bought or made. What nobody sells counts with its value. */
    private static Materials materials(List<Known> offers, List<Way> recipes, Materials worth, boolean discount) {
        Materials materials = new Materials();
        ValueList.fixMoney(materials);
        for (Item item : worth.known()) if (materials.cost(item) == null) materials.begin(item, worth.cost(item));
        List<Way> ways = new ArrayList<>(recipes);
        for (Known known : offers) {
            Way way = ValueList.way(known, discount);
            if (way != null && way.plain()) ways.add(way);
        }
        materials.settle(ways);
        return materials;
    }

    private static List<Finding> resold(List<Known> offers, Materials materials, boolean discount) {
        Map<String, Finding> best = new HashMap<>();
        for (Known known : offers) {
            MerchantOffer offer = known.offer();
            ItemStack first = offer.getBaseCostA(), second = offer.getCostB();
            Fraction pays = ExactPrice.paid(offer);
            if (pays.signum() == 0 || Currency.current().isMoney(first) || !first.getComponentsPatch().isEmpty()) continue;
            int count = discount ? known.leastPrice() : first.getCount();
            List<Need> needs = new ArrayList<>(List.of(new Need(List.of(first.getItem()), count)));
            if (!second.isEmpty()) needs.add(new Need(List.of(second.getItem()), second.getCount()));
            // Money is no way to make money, so at least one of the things has to come from a merchant.
            Way sale = new Way("", needs, first.getItem(), 1, true, false);
            long all = materials.cost(sale), cost = all < 0 ? -1 : materials.costBought(sale, all);
            if (cost < 0 || new Fraction(cost, Materials.EMERALD).compareTo(pays) >= 0) continue;
            Way way = materials.boughtWay(first.getItem());
            if (way == null || needsItself(materials, first.getItem())) continue;
            Finding finding = new Finding(ValueFile.id(first.getItem()), count, new Fraction(cost, Materials.EMERALD), pays, how(materials, first.getItem(), 4), known.trader().toString(), !way.trade());
            best.merge(finding.item + finding.buyer, finding, (a, b) -> a.gain().compareTo(b.gain()) >= 0 ? a : b);
        }
        return sorted(best.values().stream().toList());
    }

    /**
     * The cheapest thing that fits what a merchant buys because of its properties: what is sold or made just like that, and what is sold or made with data on it. What a
     * player adds on their own, like an enchantment, nobody can know. Null if it does not pay off.
     */
    @Nullable
    private static Finding wanted(Asked asked, List<Known> offers, List<Made> made, Materials materials, boolean discount) {
        ItemStack best = ItemStack.EMPTY;
        long least = Long.MAX_VALUE;
        String how = "";
        boolean crafted = false;
        for (Item item : asked.wanted().items().toList()) {
            Long cost = materials.bought(item);
            if (cost == null || cost >= least || !asked.wanted().isBought(new ItemStack(item)) || needsItself(materials, item)) continue;
            best = new ItemStack(item);
            least = cost;
            how = how(materials, item, 4);
            crafted = !materials.boughtWay(item).trade();
        }
        for (Known known : offers) {
            ItemStack goods = known.offer().getResult();
            Way way = goods.getComponentsPatch().isEmpty() || !asked.wanted().isBought(goods) || Boxes.isLocked(goods) ? null : ValueList.way(known, discount);
            long cost = way == null ? -1 : Math.ceilDiv(materials.cost(way), way.count());
            if (cost < 0 || cost >= least) continue;
            best = goods;
            least = cost;
            how = "from " + known.trader();
            crafted = false;
        }
        for (Made one : made) {
            long all = asked.wanted().isBought(one.stack()) && !Boxes.isLocked(one.stack()) ? materials.cost(one.way()) : -1, bought = all < 0 ? -1 : materials.costBought(one.way(), all);
            if (bought < 0 || Math.ceilDiv(bought, one.way().count()) >= least) continue;
            best = one.stack();
            least = Math.ceilDiv(bought, one.way().count());
            how = "made with " + one.way().name();
            crafted = true;
        }
        if (best.isEmpty()) return null;
        long all = least * asked.count();
        for (ItemCost extra : asked.extra()) if (materials.cost(extra.item().value()) instanceof Long cost) all += cost * extra.count();
        Fraction costs = new Fraction(all, Materials.EMERALD), pays = asked.price();
        if (costs.compareTo(pays) >= 0) return null;
        return new Finding(ValueFile.id(best.getItem()) + (best.getComponentsPatch().isEmpty() ? "" : " (with data)"), asked.count(), costs, pays, how, asked.trader() + " " + asked.wanted().text(), crafted);
    }

    private static List<Finding> found(List<Known> offers, Materials materials) {
        Map<String, Finding> best = new HashMap<>();
        for (Item item : BuiltInRegistries.ITEM) if (materials.bought(item) != null) found(best, new ItemStack(item), new Fraction(materials.bought(item), Materials.EMERALD), how(materials, item, 4));
        // Also with everything that is on them.
        for (Known known : offers) {
            ItemStack goods = known.offer().getResult();
            Way way = ValueList.way(known, true);
            long cost = way == null ? -1 : materials.cost(way);
            if (cost >= 0) found(best, goods, new Fraction(cost, Materials.EMERALD * goods.getCount()), "from " + known.trader());
        }
        return sorted(best.values().stream().toList());
    }

    private static void found(Map<String, Finding> best, ItemStack stack, Fraction costs, String how) {
        if (stack.isEmpty() || !FoundItems.isWanted(stack)) return;
        FoundItems.Price price = FoundItems.price(stack);
        if (price == null || price.value().compareTo(costs) < 0) return;
        Finding finding = new Finding(ValueFile.id(stack.getItem()), 1, costs, price.value(), how, FoundItems.buyers(stack).getFirst().toString(), false);
        best.merge(finding.item, finding, (a, b) -> a.gain().compareTo(b.gain()) >= 0 ? a : b);
    }

    private static List<Finding> sorted(List<Finding> findings) {
        return findings.stream().sorted(Comparator.comparing(Finding::gain).reversed().thenComparing(Finding::item).thenComparing(Finding::buyer)).toList();
    }

    /** Only the part that is bought is followed, everything else counts with its value. */
    private static String how(Materials materials, Item item, int depth) {
        Way way = materials.boughtWay(item);
        if (way == null || depth == 0) return "...";
        Need bought = materials.boughtNeed(way);
        String needs = way.needs().stream().map(need -> {
            Item used = need == bought ? materials.cheapestBought(need) : materials.cheapest(need);
            if (used == ValueList.MONEY) return ValueFile.text(new Fraction((long) need.count() * Materials.EMERALD - way.off(), Materials.EMERALD)) + " emeralds in coins";
            String name = need.count() + " x " + ValueFile.id(used);
            if (Currency.current().isMoney(new ItemStack(used))) return name;
            return name + (need == bought ? " [" + how(materials, used, depth - 1) + "]" : " (" + ValueFile.text(new Fraction(materials.cost(used), Materials.EMERALD)) + " each)");
        }).collect(Collectors.joining(", "));
        return way.trade() ? way.count() + " from " + way.name() + " for " + needs : way.count() + " made with " + way.name() + " out of " + needs;
    }

    /** Dyeing wool and dyeing it back is no way to get wool. */
    private static boolean needsItself(Materials materials, Item item) {
        Set<Item> seen = new HashSet<>();
        List<Item> open = new ArrayList<>(List.of(item));
        while (!open.isEmpty()) {
            Item next = open.removeLast();
            Way way = next == item || materials.bought(next) != null ? materials.boughtWay(next) : null;
            if (way == null) continue;
            Need bought = materials.boughtNeed(way);
            for (Need need : way.needs()) {
                Item used = need == bought ? materials.cheapestBought(need) : materials.cheapest(need);
                if (used == item) return true;
                if (seen.add(used) && need == bought) open.add(used);
                Way own = need == bought ? null : materials.way(used);
                if (own != null) for (Need inner : own.needs()) if (materials.cheapest(inner) == item) return true;
            }
        }
        return false;
    }

    private static boolean write(List<Finding> usual, List<Finding> discounted, List<Finding> found) {
        StringBuilder out = new StringBuilder("What traders sell for less than others pay, written by /tradescope check. Nothing was changed.\nTreasure maps, machines of other mods and offers a script makes on a click are not looked at, and neither is what players put on an item themselves, like an enchantment.\n");
        section(out, "Normal prices, bought and sold as it is", usual.stream().filter(finding -> !finding.crafted).toList());
        section(out, "Normal prices, with a recipe in between", usual.stream().filter(finding -> finding.crafted).toList());
        section(out, "Only with the largest discount, bought and sold as it is (a single piece as the first price of villagers, a quarter at everybody else, on both sides)", discounted.stream().filter(finding -> !finding.crafted).toList());
        section(out, "Only with the largest discount, with a recipe in between", discounted.stream().filter(finding -> finding.crafted).toList());
        if (Values.isReady()) section(out, "Found items that bring as much as they can cost", found);
        Path file = Services.PLATFORM.configFolder().resolve("tradescope/check.txt");
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, out);
            return true;
        } catch (IOException e) {
            Constants.LOG.error("{} cannot be written", file, e);
            return false;
        }
    }

    private static void section(StringBuilder out, String title, List<Finding> findings) {
        out.append("\n== ").append(title).append(": ").append(findings.size()).append(" ==\n");
        findings.forEach(finding -> out.append("- ").append(finding).append('\n'));
    }
}
