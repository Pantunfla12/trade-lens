package dev.tradelens.client;

import dev.tradelens.TradeLensConfig;
import dev.tradelens.TradeLensConfig.LensPosition;
import dev.tradelens.TradeLensConfig.LensSize;
import dev.tradelens.TradeLensConfig.LensStyle;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/** Lens settings with vanilla-style cycle buttons, explanatory tooltips and a live preview. */
public final class TradeLensSettingsScreen extends Screen {
    private static final List<Boolean> ON_OFF = List.of(true, false);
    private static final int BUTTON_WIDTH = 150;
    private static final int ROW_HEIGHT = 24;

    private final @Nullable Screen parent;
    private LensOverlay.Content preview;

    public TradeLensSettingsScreen(@Nullable Screen parent) {
        super(Component.translatable("tradelens.settings.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        preview = LensOverlay.previewContent();
        int leftX = width / 2 - BUTTON_WIDTH - 5;
        int rightX = width / 2 + 5;
        int y = height / 2 - 40;

        addRenderableWidget(CycleButton.onOffBuilder(TradeLensConfig.SHOW_LENS.get())
                .withTooltip(value -> onOffTooltip("show_lens", value))
                .create(leftX, y, BUTTON_WIDTH, 20, Component.translatable("tradelens.settings.show_lens"),
                        (b, value) -> set(TradeLensConfig.SHOW_LENS, value)));
        addRenderableWidget(CycleButton.builder(TradeLensSettingsScreen::styleLabel, TradeLensConfig.LENS_STYLE.get())
                .withValues(List.of(LensStyle.values()))
                .withTooltip(value -> optionsTooltip("style", List.of(LensStyle.values()), value, TradeLensSettingsScreen::styleLabel))
                .create(rightX, y, BUTTON_WIDTH, 20, Component.translatable("tradelens.settings.style"),
                        (b, value) -> set(TradeLensConfig.LENS_STYLE, value)));

        y += ROW_HEIGHT;
        addRenderableWidget(CycleButton.builder(TradeLensSettingsScreen::positionLabel, TradeLensConfig.LENS_POSITION.get())
                .withValues(List.of(LensPosition.values()))
                .withTooltip(value -> optionsTooltip("position", List.of(LensPosition.values()), value, TradeLensSettingsScreen::positionLabel))
                .create(leftX, y, BUTTON_WIDTH, 20, Component.translatable("tradelens.settings.position"),
                        (b, value) -> set(TradeLensConfig.LENS_POSITION, value)));
        addRenderableWidget(CycleButton.builder(TradeLensSettingsScreen::sizeLabel, TradeLensConfig.LENS_SIZE.get())
                .withValues(List.of(LensSize.values()))
                .withTooltip(value -> Tooltip.create(Component.translatable("tradelens.settings.size.tooltip")))
                .create(rightX, y, BUTTON_WIDTH, 20, Component.translatable("tradelens.settings.size"),
                        (b, value) -> set(TradeLensConfig.LENS_SIZE, value)));

        y += ROW_HEIGHT;
        addRenderableWidget(new IntSlider(leftX, y, BUTTON_WIDTH, 20, TradeLensConfig.LENS_MAX_ROWS, 1, 20,
                Component.translatable("tradelens.settings.max_rows"), value -> Component.literal(Integer.toString(value)),
                Component.translatable("tradelens.settings.max_rows.tooltip")));
        addRenderableWidget(new IntSlider(rightX, y, BUTTON_WIDTH, 20, TradeLensConfig.LENS_RANGE, 3, 64,
                Component.translatable("tradelens.settings.range"), value -> Component.translatable("tradelens.settings.blocks", value),
                Component.translatable("tradelens.settings.range.tooltip")));

        y += ROW_HEIGHT;
        addRenderableWidget(Button.builder(Component.translatable("tradelens.settings.drag_position"),
                        b -> minecraft.gui.setScreen(new LensPositionScreen(this)))
                .bounds(leftX, y, BUTTON_WIDTH * 2 + 10, 20)
                .tooltip(Tooltip.create(Component.translatable("tradelens.settings.drag_position.tooltip")))
                .build());

        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(width / 2 - 100, height - 28, 200, 20).build());
    }

    private static <T> void set(ModConfigSpec.ConfigValue<T> option, T value) {
        option.set(value);
        TradeLensConfig.SPEC.save();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractRenderState(graphics, mouseX, mouseY, a);
        graphics.centeredText(font, title, width / 2, height / 2 - 70, 0xFFFFFFFF);
        graphics.centeredText(font, Component.translatable("tradelens.settings.preview_hint"), width / 2, height / 2 - 56, 0xFFA0A0A0);
        LensPosition position = TradeLensConfig.LENS_POSITION.get();
        graphics.nextStratum();
        LensOverlay.draw(graphics, minecraft, preview, position.x(), position.y());
    }

    @Override
    public void onClose() {
        TradeLensConfig.SPEC.save();
        minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ------------------------------------------------------------------ tooltips & labels

    private static <T extends Enum<T>> Tooltip optionsTooltip(String option, List<T> values, T selected, Function<T, Component> label) {
        MutableComponent text = Component.translatable("tradelens.settings." + option + ".tooltip").copy();
        text.append("\n");
        for (T value : values) {
            text.append("\n").append(line(label.apply(value),
                    Component.translatable("tradelens.settings." + option + "." + key(value) + ".tooltip"), value == selected));
        }
        return Tooltip.create(text);
    }

    private static Tooltip onOffTooltip(String option, boolean selected) {
        MutableComponent text = Component.translatable("tradelens.settings." + option + ".tooltip").copy();
        text.append("\n");
        for (boolean value : ON_OFF) {
            String state = value ? "on" : "off";
            text.append("\n").append(line(Component.translatable("options." + state),
                    Component.translatable("tradelens.settings." + option + "." + state + ".tooltip"), value == selected));
        }
        return Tooltip.create(text);
    }

    private static Component line(Component label, Component explanation, boolean selected) {
        return Component.literal(selected ? "» " : "  ")
                .append(label.copy().withStyle(ChatFormatting.BOLD))
                .append(": ")
                .append(explanation)
                .withStyle(selected ? ChatFormatting.YELLOW : ChatFormatting.GRAY);
    }

    private static String key(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    private static Component styleLabel(LensStyle style) {
        return Component.translatable("tradelens.settings.style." + key(style));
    }

    private static Component positionLabel(LensPosition position) {
        return Component.translatable("tradelens.settings.position." + key(position));
    }

    private static Component sizeLabel(LensSize size) {
        return size == LensSize.DEFAULT
                ? Component.translatable("tradelens.settings.size.default")
                : Component.literal(Integer.toString(size.guiScale));
    }
}
