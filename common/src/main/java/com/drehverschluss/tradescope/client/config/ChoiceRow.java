package com.drehverschluss.tradescope.client.config;

import java.util.List;
import java.util.function.Function;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** A switch or a choice: a button that goes on to the next value, with Shift back to the one before. */
public final class ChoiceRow<T> extends SettingRow<T, CycleButton<T>> {
    public ChoiceRow(Setting<T> setting, List<T> values, Function<T, Component> label) {
        super(setting, CycleButton.builder(label).withValues(values).withInitialValue(setting.value()).displayOnlyValue()
                .create(0, 0, CONTROL_WIDTH, CONTROL_HEIGHT, setting.name(), (button, value) -> setting.change(value)));
    }

    public static ChoiceRow<Boolean> onOff(Setting<Boolean> setting) {
        return new ChoiceRow<>(setting, List.of(true, false), on -> on ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF);
    }

    @Override
    protected void refresh() {
        super.refresh();
        // Also the same value: its label can depend on other settings.
        this.control.setValue(this.setting.value());
    }
}
