package com.drehverschluss.tradescope.wanted;

import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.value.Rarity;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * The rarity an item has right now. With RarityCore it is exactly the one RarityCore shows for this very item, it decides itself what comes first. A netherite sword that got
 * the lowest rarity of Apotheosis is common then and not legendary any more. This is not the rule of the question before selling something special, there the higher one counts.
 */
public final class Rarities {
    private static final List<String> NAMES = List.of("common", "uncommon", "rare", "epic", "legendary", "mythical", "unique");
    private static final ResourceLocation APOTHEOSIS = ResourceLocation.fromNamespaceAndPath("apotheosis", "rarity");

    private Rarities() {}

    static boolean hasRarityCore() {
        return Services.PLATFORM.isModLoaded("raritycore");
    }

    static boolean isThere() {
        return hasRarityCore() || Services.PLATFORM.isModLoaded("apotheosis");
    }

    static List<String> known() {
        return hasRarityCore() ? NAMES : NAMES.subList(0, 5);
    }

    /** Also without RarityCore: then nothing has it, and that is no mistake. */
    static boolean isInRarityCore(String name) {
        return NAMES.contains(name);
    }

    /** RarityCore shows "mythic" of Apotheosis as "legendary", so both are the same: a file means the same with and without RarityCore. "Mythical" is something else. */
    static String normal(String name) {
        String last = name.substring(name.indexOf(':') + 1).toLowerCase(Locale.ROOT);
        return last.equals("mythic") ? "legendary" : last;
    }

    @Nullable
    static String of(ItemStack stack, PropertySet set) {
        if (hasRarityCore()) {
            int level = Rarity.shown(stack);
            return level < 1 ? null : level <= NAMES.size() ? NAMES.get(level - 1) : "level_" + level;
        }
        DataComponentType<?> type = BuiltInRegistries.DATA_COMPONENT_TYPE.get(APOTHEOSIS);
        return type != null && Value.of(stack, type, List.of(), set.ops()) instanceof Value.Names names && !names.all().isEmpty() ? normal(names.all().getFirst().text()) : null;
    }

    static Component name(String name) {
        int level = NAMES.indexOf(name) + 1;
        if (hasRarityCore() && level > 0) return Component.translatableWithFallback("rarity.core." + level, Property.readable(name)).withColor(Rarity.color(level));
        return Component.translatableWithFallback("rarity.apotheosis:" + (name.equals("legendary") ? "mythic" : name), Property.readable(name));
    }

    /** What RarityCore calls this level, from 1 to 7, in its color and without brackets. */
    public static Component level(int level) {
        return withoutBrackets(name(NAMES.get(Math.clamp(level, 1, NAMES.size()) - 1)));
    }

    /** RarityCore writes "[Epic]" on its items. In a sentence or a list the name does without the brackets, everything else about the text stays. */
    public static Component withoutBrackets(Component text) {
        MutableComponent plain = !(text.getContents() instanceof TranslatableContents said) ? text.plainCopy()
            : said.getKey().startsWith("rarity.core.") ? Component.literal(text.plainCopy().getString().replaceAll("^\\[|]$", ""))
            : Component.translatableWithFallback(said.getKey(), said.getFallback(), Arrays.stream(said.getArgs()).map(one -> one instanceof Component part ? withoutBrackets(part) : one).toArray());
        plain.setStyle(text.getStyle());
        text.getSiblings().forEach(part -> plain.append(withoutBrackets(part)));
        return plain;
    }
}
