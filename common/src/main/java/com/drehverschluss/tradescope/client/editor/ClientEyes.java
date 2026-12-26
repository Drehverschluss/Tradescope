package com.drehverschluss.tradescope.client.editor;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.mixin.client.ClientLanguageAccessor;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.locale.Language;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** With the tooltips and the language file of this player. One for each example item, so nothing is worked out in every frame. */
public final class ClientEyes implements ValueEyes {
    private record Asked(ResourceLocation component, List<String> path, String value) {}

    /** Looking through a language file with 200 000 texts takes a moment, so what was found once stays until there is another language or world. */
    private static Language language;
    private static HolderLookup.Provider world;
    @Nullable
    private static LanguageNames names;
    private static final Map<Asked, Optional<LanguageNames.Found>> FOUND = new HashMap<>();

    private final TooltipProbe probe;

    public ClientEyes(ItemStack sample) {
        HolderLookup.Provider registries = Minecraft.getInstance().level.registryAccess();
        probe = new TooltipProbe(sample, registries);
        if (language == Language.getInstance() && world == registries) return;
        language = Language.getInstance();
        world = registries;
        FOUND.clear();
        names = language instanceof ClientLanguageAccessor texts ? new LanguageNames(texts.tradescope$texts(), registries) : null;
    }

    @Override
    public TooltipProbe.Look look(DataComponentType<?> type, List<String> path, @Nullable String meaning) {
        return probe.look(type, path, meaning);
    }

    @Nullable
    @Override
    public LanguageNames.Found names(ResourceLocation component, List<String> path, String value) {
        if (names == null) return null;
        return FOUND.computeIfAbsent(new Asked(component, path, value), asked -> {
            try {
                return Optional.ofNullable(names.find(component, path, value));
            } catch (RuntimeException e) { // a registry of another mod
                Constants.LOG.debug("No names for {} in {}", value, component, e);
                return Optional.empty();
            }
        }).orElse(null);
    }
}
