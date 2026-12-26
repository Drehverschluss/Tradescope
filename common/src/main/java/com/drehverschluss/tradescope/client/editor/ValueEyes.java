package com.drehverschluss.tradescope.client.editor;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.resources.ResourceLocation;

/** What only a client can find out about the values on an item, for those nobody has written a file for. */
public interface ValueEyes {
    /** @param meaning what the value is called, null if nobody knows */
    TooltipProbe.Look look(DataComponentType<?> type, List<String> path, @Nullable String meaning);

    @Nullable
    LanguageNames.Found names(ResourceLocation component, List<String> path, String value);
}
