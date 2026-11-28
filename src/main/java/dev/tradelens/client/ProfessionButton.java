package dev.tradelens.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Map;
import java.util.function.Consumer;

/** One-click profession filter: a vanilla button showing the profession's job-site block. */
final class ProfessionButton extends AbstractButton {
    static final int SIZE = 20;
    private static final int SELECTED_BORDER = 0xFFFFD23F;

    /** Job-site blocks of the vanilla professions; modded ones fall back to a book. */
    private static final Map<String, Item> ICONS = Map.ofEntries(
            Map.entry("minecraft:armorer", Items.BLAST_FURNACE),
            Map.entry("minecraft:butcher", Items.SMOKER),
            Map.entry("minecraft:cartographer", Items.CARTOGRAPHY_TABLE),
            Map.entry("minecraft:cleric", Items.BREWING_STAND),
            Map.entry("minecraft:farmer", Items.COMPOSTER),
            Map.entry("minecraft:fisherman", Items.BARREL),
            Map.entry("minecraft:fletcher", Items.FLETCHING_TABLE),
            Map.entry("minecraft:leatherworker", Items.CAULDRON),
            Map.entry("minecraft:librarian", Items.LECTERN),
            Map.entry("minecraft:mason", Items.STONECUTTER),
            Map.entry("minecraft:shepherd", Items.LOOM),
            Map.entry("minecraft:toolsmith", Items.SMITHING_TABLE),
            Map.entry("minecraft:weaponsmith", Items.GRINDSTONE),
            Map.entry("minecraft:wandering_trader", Items.LEAD));

    private final String profession;
    private final ItemStack icon;
    private final Consumer<String> onSelect;
    private boolean selected;

    ProfessionButton(int x, int y, String profession, Component name, Consumer<String> onSelect) {
        super(x, y, SIZE, SIZE, name);
        this.profession = profession;
        this.icon = new ItemStack(profession.isEmpty() ? Items.EMERALD : ICONS.getOrDefault(profession, Items.BOOK));
        this.onSelect = onSelect;
        setTooltip(Tooltip.create(name));
    }

    String profession() {
        return profession;
    }

    void setSelected(boolean selected) {
        this.selected = selected;
    }

    @Override
    public void onPress(InputWithModifiers input) {
        onSelect.accept(profession);
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        extractDefaultSprite(graphics);
        graphics.item(icon, getX() + 2, getY() + 2);
        if (selected) {
            int x0 = getX();
            int y0 = getY();
            int x1 = x0 + width;
            int y1 = y0 + height;
            graphics.fill(x0, y0, x1, y0 + 1, SELECTED_BORDER);
            graphics.fill(x0, y1 - 1, x1, y1, SELECTED_BORDER);
            graphics.fill(x0, y0, x0 + 1, y1, SELECTED_BORDER);
            graphics.fill(x1 - 1, y0, x1, y1, SELECTED_BORDER);
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}
