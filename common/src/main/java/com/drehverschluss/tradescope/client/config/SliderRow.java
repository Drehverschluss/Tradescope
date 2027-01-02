package com.drehverschluss.tradescope.client.config;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.function.DoubleFunction;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/** A number. A value beyond the ends of the slider (from the file) is shown and kept until the slider is moved. */
public final class SliderRow extends SettingRow<Double, SliderRow.Slider> {
    public SliderRow(Setting<Double> setting, double min, double max, double step, DoubleFunction<Component> label) {
        super(setting, new Slider(setting, min, max, step, label));
    }

    @Override
    protected void refresh() {
        super.refresh();
        this.control.show(this.setting.value());
    }

    static final class Slider extends AbstractSliderButton {
        private final Setting<Double> setting;
        private final double min;
        private final double max;
        private final double step;
        private final DoubleFunction<Component> label;
        private double number;

        private Slider(Setting<Double> setting, double min, double max, double step, DoubleFunction<Component> label) {
            super(0, 0, CONTROL_WIDTH, CONTROL_HEIGHT, Component.empty(), 0.0);
            this.setting = setting;
            this.min = min;
            this.max = max;
            this.step = step;
            this.label = label;
            this.number = Double.NaN;
            this.show(setting.value());
        }

        private void show(double number) {
            if (number != this.number) {
                this.number = number;
                this.value = Mth.clamp((number - this.min) / (this.max - this.min), 0.0, 1.0);
                this.updateMessage();
            }
        }

        @Override
        protected void updateMessage() {
            this.setMessage(this.label.apply(this.number));
        }

        @Override
        protected void applyValue() {
            long steps = Math.round(this.value * (this.max - this.min) / this.step);
            // Rounded, so the file gets 0.15 and not 0.15000000000000002.
            double next = Math.min(this.max, new BigDecimal(this.min + steps * this.step).round(new MathContext(10)).doubleValue());
            if (next != this.number) {
                this.number = next;
                this.setting.change(next);
            }
        }
    }
}
