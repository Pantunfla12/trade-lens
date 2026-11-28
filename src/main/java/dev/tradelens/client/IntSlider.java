package dev.tradelens.client;

import dev.tradelens.TradeLensConfig;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.function.IntFunction;

/** Slider bound to an integer config value; writes the config file when released. */
final class IntSlider extends AbstractSliderButton {
    private final ModConfigSpec.IntValue option;
    private final int min;
    private final int max;
    private final Component label;
    private final IntFunction<Component> format;

    IntSlider(int x, int y, int width, int height, ModConfigSpec.IntValue option, int min, int max,
              Component label, IntFunction<Component> format, Component tooltip) {
        super(x, y, width, height, Component.empty(), (Math.clamp(option.get(), min, max) - min) / (double) (max - min));
        this.option = option;
        this.min = min;
        this.max = max;
        this.label = label;
        this.format = format;
        setTooltip(Tooltip.create(tooltip));
        updateMessage();
    }

    private int current() {
        return min + (int) Math.round(value * (max - min));
    }

    @Override
    protected void updateMessage() {
        setMessage(Component.empty().append(label).append(": ").append(format.apply(current())));
    }

    @Override
    protected void applyValue() {
        option.set(current());
    }

    @Override
    public void onRelease(MouseButtonEvent event) {
        super.onRelease(event);
        TradeLensConfig.SPEC.save();
    }
}
