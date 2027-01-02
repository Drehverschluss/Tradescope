package com.drehverschluss.tradescope.client.config;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;

/**
 * One page of a {@link SettingsScreen}, chosen on its left side.
 *
 * @param group stands once above all sections next to each other that share it, null for none
 */
public record Section(@Nullable Component group, Component name, List<Row> rows) {
    public Section(Component name, Row... rows) {
        this(null, name, List.of(rows));
    }
}
