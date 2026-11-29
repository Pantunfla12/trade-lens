package dev.tradelens.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.tradelens.TradeLens;
import dev.tradelens.TradeLensConfig;
import dev.tradelens.TradeLensConfig.FinderSort;
import dev.tradelens.TradeLensConfig.FinderView;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.SpriteIconButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Remembered and nearby villagers of the current dimension. Two views: one row per villager, or a
 * catalog of every enchantment on offer. Filter by profession and search text; when the server does
 * not share trades, villagers never opened can be sorted or hidden.
 */
public final class VillagerFinderScreen extends Screen {
    private static final Identifier SETTINGS_SPRITE = Identifier.fromNamespaceAndPath(TradeLens.MODID, "icon/settings");
    private static final String WANDERING_TRADER = "minecraft:wandering_trader";
    private static final int PANEL_WIDTH = 360;
    private static final int ROW_HEIGHT = 24;
    private static final int TILE_HEIGHT = 28;
    private static final ItemStack EMERALD_ICON = new ItemStack(Items.EMERALD);
    private static final int TITLE_COLOR = 0xFFFFFFFF;
    private static final int TEXT_COLOR = 0xFFC8C8C8;
    private static final int MUTED_COLOR = 0xFF808080;
    private static final int ACCENT_COLOR = 0xFFFFD23F;
    private static final int ROW_HOVER = 0x30FFFFFF;
    private static final int ROW_TRACKED = 0x40FFD23F;
    private static final int TILE_BACKGROUND = 0x30000000;
    private static final String[] ARROWS = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};

    private record Row(KnownVillager villager, double distance, String direction, boolean loaded) {
    }

    /** One enchantment (name + level) and every villager in range that sells it. */
    private static final class CatalogEntry {
        final Component name;
        final ItemStack icon;
        final List<Row> sellers = new ArrayList<>();
        int cheapest = Integer.MAX_VALUE;

        CatalogEntry(Component name, ItemStack icon) {
            this.name = name;
            this.icon = icon;
        }

        Row nearest() {
            return sellers.stream().min(Comparator.comparingDouble(Row::distance)).orElseThrow();
        }
    }

    private EditBox search;
    private final List<ProfessionButton> professionButtons = new ArrayList<>();
    private final List<Row> rows = new ArrayList<>();
    private final List<CatalogEntry> catalog = new ArrayList<>();
    private int scroll;
    private int left;
    private int listTop;
    private int listBottom;
    private boolean clientOnlyControls;

    public VillagerFinderScreen() {
        super(Component.translatable("tradelens.finder.title"));
    }

    /** Sort/hide-unopened only make sense when trades must be learned by opening villagers. */
    private boolean clientOnlyMode() {
        return !minecraft.isLocalServer() && !TradeCache.get().serverSyncActive();
    }

    @Override
    protected void init() {
        left = (width - PANEL_WIDTH) / 2;
        listBottom = height - 32;
        clientOnlyControls = clientOnlyMode();

        String previous = search != null ? search.getValue() : "";
        search = addRenderableWidget(new EditBox(font, left, 24, PANEL_WIDTH - 24, 18, Component.translatable("tradelens.finder.search")));
        search.setHint(Component.translatable("tradelens.finder.search_hint"));
        search.setMaxLength(64);
        search.setValue(previous);
        search.setResponder(value -> {
            scroll = 0;
            rebuild();
        });

        SpriteIconButton settings = addRenderableWidget(SpriteIconButton.builder(Component.translatable("tradelens.settings.title"),
                        b -> minecraft.gui.setScreen(new TradeLensSettingsScreen(this)), true)
                .width(20).sprite(SETTINGS_SPRITE, 15, 15).withTootip().build());
        settings.setPosition(left + PANEL_WIDTH - 20, 23);

        int half = PANEL_WIDTH / 2 - 2;

        // Profession filter: one icon button per profession (job-site block), wrapping if modded ones add more.
        int controlsY = 46;
        List<String> professions = professionFilterValues();
        String currentProfession = professions.contains(TradeLensConfig.FINDER_PROFESSION.get()) ? TradeLensConfig.FINDER_PROFESSION.get() : "";
        professionButtons.clear();
        int perRow = Math.max(1, (PANEL_WIDTH + 2) / (ProfessionButton.SIZE + 2));
        int barWidth = Math.min(professions.size(), perRow) * (ProfessionButton.SIZE + 2) - 2;
        int barLeft = left + (PANEL_WIDTH - barWidth) / 2;
        for (int i = 0; i < professions.size(); i++) {
            String profession = professions.get(i);
            int x = barLeft + (i % perRow) * (ProfessionButton.SIZE + 2);
            int y = controlsY + (i / perRow) * (ProfessionButton.SIZE + 2);
            ProfessionButton button = addRenderableWidget(new ProfessionButton(x, y, profession, professionLabel(profession), this::selectProfession));
            button.setSelected(profession.equals(currentProfession));
            professionButtons.add(button);
        }
        controlsY += ((professions.size() + perRow - 1) / perRow) * (ProfessionButton.SIZE + 2) + 2;

        // View (+ sort and unopened when trades must be learned by opening villagers).
        int columns = clientOnlyControls ? 3 : 1;
        int controlWidth = clientOnlyControls ? (PANEL_WIDTH - 8) / 3 : half;
        int controlsLeft = clientOnlyControls ? left : left + (PANEL_WIDTH - controlWidth) / 2;
        addRenderableWidget(CycleButton.builder(VillagerFinderScreen::viewLabel, TradeLensConfig.FINDER_VIEW.get())
                .withValues(List.of(FinderView.values()))
                .withTooltip(value -> Tooltip.create(Component.translatable("tradelens.finder.view.tooltip")))
                .create(controlsLeft, controlsY, controlWidth, 20, Component.translatable("tradelens.finder.view"), (b, value) -> {
                    TradeLensConfig.FINDER_VIEW.set(value);
                    TradeLensConfig.SPEC.save();
                    scroll = 0;
                    rebuild();
                }));
        if (columns == 3) {
            addRenderableWidget(CycleButton.builder(VillagerFinderScreen::sortLabel, TradeLensConfig.FINDER_SORT.get())
                    .withValues(List.of(FinderSort.values()))
                    .withTooltip(value -> Tooltip.create(Component.translatable("tradelens.finder.sort.tooltip")))
                    .create(controlsLeft + controlWidth + 4, controlsY, controlWidth, 20, Component.translatable("tradelens.finder.sort"), (b, value) -> {
                        TradeLensConfig.FINDER_SORT.set(value);
                        TradeLensConfig.SPEC.save();
                        rebuild();
                    }));
            addRenderableWidget(CycleButton.onOffBuilder(TradeLensConfig.FINDER_SHOW_UNOPENED.get())
                    .withTooltip(value -> Tooltip.create(Component.translatable("tradelens.finder.show_unopened.tooltip")))
                    .create(controlsLeft + (controlWidth + 4) * 2, controlsY, controlWidth, 20, Component.translatable("tradelens.finder.show_unopened"), (b, value) -> {
                        TradeLensConfig.FINDER_SHOW_UNOPENED.set(value);
                        TradeLensConfig.SPEC.save();
                        scroll = 0;
                        rebuild();
                    }));
        }
        listTop = controlsY + 34;

        addRenderableWidget(Button.builder(Component.translatable("tradelens.finder.stop_tracking"), b -> Tracking.stop())
                .bounds(left, height - 26, half, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(left + PANEL_WIDTH - half, height - 26, half, 20).build());
        rebuild();
    }

    private void selectProfession(String profession) {
        TradeLensConfig.FINDER_PROFESSION.set(profession);
        TradeLensConfig.SPEC.save();
        for (ProfessionButton button : professionButtons) {
            button.setSelected(button.profession().equals(profession));
        }
        scroll = 0;
        rebuild();
    }

    @Override
    public void tick() {
        if (clientOnlyControls != clientOnlyMode()) {
            rebuildWidgets();
        } else if (minecraft.player != null && minecraft.player.tickCount % 10 == 0) {
            rebuild();
        }
    }

    // ------------------------------------------------------------------ data

    private void rebuild() {
        rows.clear();
        catalog.clear();
        catalogIndex.clear();
        if (minecraft.player == null || minecraft.level == null) {
            return;
        }
        String dimension = minecraft.level.dimension().identifier().toString();
        Vec3 self = minecraft.player.position();
        String query = search.getValue().trim().toLowerCase(Locale.ROOT);
        String profession = TradeLensConfig.FINDER_PROFESSION.get();
        boolean hideUnopened = clientOnlyControls && !TradeLensConfig.FINDER_SHOW_UNOPENED.get();
        FinderView view = TradeLensConfig.FINDER_VIEW.get();
        Set<UUID> seen = new HashSet<>();
        List<Row> candidates = new ArrayList<>();

        for (KnownVillager known : TradeCache.get().all()) {
            if (known.dimension().equals(dimension)) {
                seen.add(known.uuid());
                Entity entity = TradeCache.findEntity(minecraft.level, known.uuid());
                candidates.add(row(known, entity != null ? entity.position() : known.position(), self, entity != null));
            }
        }
        for (Entity entity : minecraft.level.entitiesForRendering()) {
            if (entity instanceof AbstractVillager villager && !seen.contains(villager.getUUID())) {
                KnownVillager view0 = TradeCache.get().viewOf(villager, minecraft.level);
                if (view0 != null) {
                    candidates.add(row(view0, villager.position(), self, true));
                }
            }
        }

        for (Row row : candidates) {
            KnownVillager villager = row.villager();
            if (!profession.isEmpty() && !profession.equals(villager.profession())) {
                continue;
            }
            if (view == FinderView.ENCHANTMENTS) {
                addToCatalog(row);
                continue;
            }
            if (hideUnopened && !villager.hasOffers()) {
                continue;
            }
            if (!query.isEmpty() && !TradeText.searchText(villager).contains(query)) {
                continue;
            }
            rows.add(row);
        }

        if (view == FinderView.ENCHANTMENTS) {
            if (!query.isEmpty()) {
                catalog.removeIf(entry -> !entry.name.getString().toLowerCase(Locale.ROOT).contains(query));
            }
            catalog.sort(Comparator.comparing(entry -> entry.name.getString()));
        } else {
            Comparator<Row> byDistance = Comparator.comparingDouble(Row::distance);
            FinderSort sort = clientOnlyControls ? TradeLensConfig.FINDER_SORT.get() : FinderSort.DISTANCE;
            Comparator<Row> order = switch (sort) {
                case DISTANCE -> byDistance;
                case OPENED_FIRST -> Comparator.comparing((Row r) -> !r.villager().hasOffers()).thenComparing(byDistance);
                case UNOPENED_FIRST -> Comparator.comparing((Row r) -> r.villager().hasOffers()).thenComparing(byDistance);
            };
            rows.sort(order);
        }
        scroll = Mth.clamp(scroll, 0, maxScroll());
    }

    private Row row(KnownVillager villager, Vec3 position, Vec3 self, boolean loaded) {
        double distance = self.distanceTo(position);
        double yaw = Math.toDegrees(Math.atan2(-(position.x - self.x), position.z - self.z));
        float relative = Mth.wrapDegrees((float) (yaw - minecraft.player.getYRot()));
        return new Row(villager, distance, ARROWS[Math.floorMod(Math.round(relative / 45f), 8)], loaded);
    }

    private final Map<String, CatalogEntry> catalogIndex = new LinkedHashMap<>();

    private void addToCatalog(Row row) {
        if (!row.villager().hasOffers()) {
            return;
        }
        for (MerchantOffer offer : row.villager().offers()) {
            for (TradeText.EnchantmentEntry enchantment : TradeText.enchantmentEntries(offer.getResult())) {
                String key = enchantment.id() + ":" + enchantment.level();
                CatalogEntry entry = catalogIndex.get(key);
                if (entry == null) {
                    entry = new CatalogEntry(enchantment.name(), offer.getResult());
                    catalogIndex.put(key, entry);
                    catalog.add(entry);
                }
                if (!entry.sellers.contains(row)) {
                    entry.sellers.add(row);
                }
                if (offer.getCostA().is(Items.EMERALD)) {
                    entry.cheapest = Math.min(entry.cheapest, offer.getCostA().getCount());
                }
            }
        }
    }

    private static List<String> professionFilterValues() {
        List<String> values = new ArrayList<>();
        for (Identifier id : BuiltInRegistries.VILLAGER_PROFESSION.keySet()) {
            String value = id.toString();
            if (!id.equals(VillagerProfession.NONE.identifier()) && !id.equals(VillagerProfession.NITWIT.identifier())) {
                values.add(value);
            }
        }
        values.add(WANDERING_TRADER);
        values.sort(Comparator.comparing(id -> TradeText.professionName(id).getString()));
        values.addFirst("");
        return values;
    }

    // ------------------------------------------------------------------ drawing

    private int columns() {
        return 2;
    }

    private int tileWidth() {
        return (PANEL_WIDTH - 4) / columns();
    }

    private int lineCount() {
        return TradeLensConfig.FINDER_VIEW.get() == FinderView.ENCHANTMENTS
                ? (catalog.size() + columns() - 1) / columns()
                : rows.size();
    }

    private int lineHeight() {
        return TradeLensConfig.FINDER_VIEW.get() == FinderView.ENCHANTMENTS ? TILE_HEIGHT : ROW_HEIGHT;
    }

    private int visibleLines() {
        return Math.max(1, (listBottom - listTop) / lineHeight());
    }

    private int maxScroll() {
        return Math.max(0, lineCount() - visibleLines());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractRenderState(graphics, mouseX, mouseY, a);
        graphics.centeredText(font, title, width / 2, 8, TITLE_COLOR);
        Component status = Component.translatable(TradeCache.get().serverSyncActive() || minecraft.isLocalServer()
                ? "tradelens.finder.server_sync_on" : "tradelens.finder.server_sync_off");
        Component hint = Component.translatable(TradeLensConfig.FINDER_VIEW.get() == FinderView.ENCHANTMENTS
                ? "tradelens.finder.hint_catalog" : "tradelens.finder.hint");
        graphics.text(font, hint, left, listTop - 11, MUTED_COLOR);
        graphics.text(font, status, left + PANEL_WIDTH - font.width(status), listTop - 11, MUTED_COLOR);

        boolean catalogView = TradeLensConfig.FINDER_VIEW.get() == FinderView.ENCHANTMENTS;
        if (catalogView ? catalog.isEmpty() : rows.isEmpty()) {
            String key = catalogView ? "tradelens.finder.catalog_empty"
                    : search.getValue().isBlank() ? "tradelens.finder.empty" : "tradelens.finder.no_match";
            graphics.centeredText(font, Component.translatable(key), width / 2, listTop + 20, MUTED_COLOR);
            return;
        }

        graphics.enableScissor(left, listTop, left + PANEL_WIDTH, listBottom);
        if (catalogView) {
            drawCatalog(graphics, mouseX, mouseY);
        } else {
            drawRows(graphics, mouseX, mouseY);
        }
        graphics.disableScissor();
    }

    private void drawRows(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int end = Math.min(rows.size(), scroll + visibleLines() + 1);
        for (int i = scroll; i < end; i++) {
            Row row = rows.get(i);
            int y = listTop + (i - scroll) * ROW_HEIGHT;
            boolean hovered = mouseX >= left && mouseX < left + PANEL_WIDTH && mouseY >= y && mouseY < y + ROW_HEIGHT && mouseY < listBottom;
            if (row.villager().uuid().equals(Tracking.tracked())) {
                graphics.fill(left, y, left + PANEL_WIDTH, y + ROW_HEIGHT - 1, ROW_TRACKED);
            } else if (hovered) {
                graphics.fill(left, y, left + PANEL_WIDTH, y + ROW_HEIGHT - 1, ROW_HOVER);
            }
            drawRow(graphics, row, y);
        }
    }

    private void drawRow(GuiGraphicsExtractor graphics, Row row, int y) {
        KnownVillager villager = row.villager();
        graphics.item(icon(villager), left + 3, y + 3);

        String distance = row.direction() + " " + Math.round(row.distance()) + "m";
        int distanceWidth = font.width(distance);
        graphics.text(font, distance, left + PANEL_WIDTH - distanceWidth - 4, y + 3, row.loaded() ? ACCENT_COLOR : TEXT_COLOR);

        int textX = left + 24;
        String title = (villager.isOutdated() ? "⟳ " : "") + TradeText.title(villager).getString();
        graphics.text(font, fit(title, PANEL_WIDTH - 24 - distanceWidth - 10), textX, y + 3, villager.isOutdated() ? ACCENT_COLOR : TITLE_COLOR);
        String detail;
        if (villager.hasOffers()) {
            detail = TradeText.summary(villager.offers(), 6);
            if (villager.isOutdated()) {
                detail = Component.translatable("tradelens.finder.outdated").getString() + " · " + detail;
            }
        } else {
            detail = Component.translatable("tradelens.finder.not_opened").getString();
        }
        graphics.text(font, fit(detail, PANEL_WIDTH - 28), textX, y + 13, villager.hasOffers() ? TEXT_COLOR : MUTED_COLOR);
    }

    private void drawCatalog(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int tileWidth = tileWidth();
        int first = scroll * columns();
        int last = Math.min(catalog.size(), first + (visibleLines() + 1) * columns());
        for (int i = first; i < last; i++) {
            CatalogEntry entry = catalog.get(i);
            int col = (i - first) % columns();
            int line = (i - first) / columns();
            int x = left + col * (tileWidth + 4);
            int y = listTop + line * TILE_HEIGHT;
            boolean hovered = mouseX >= x && mouseX < x + tileWidth && mouseY >= y && mouseY < y + TILE_HEIGHT - 2 && mouseY < listBottom;
            boolean tracked = entry.sellers.stream().anyMatch(r -> r.villager().uuid().equals(Tracking.tracked()));
            graphics.fill(x, y, x + tileWidth, y + TILE_HEIGHT - 2, tracked ? ROW_TRACKED : hovered ? ROW_HOVER : TILE_BACKGROUND);
            graphics.item(entry.icon, x + 4, y + 5);
            graphics.text(font, fit(entry.name.getString(), tileWidth - 28), x + 24, y + 4, TITLE_COLOR);
            drawCatalogDetail(graphics, entry, x + 24, y + 14, tileWidth - 28);
        }
    }

    /** "1 seller · 19 [emerald] · ← 271m", falling back to plain truncated text when it does not fit. */
    private void drawCatalogDetail(GuiGraphicsExtractor graphics, CatalogEntry entry, int x, int y, int maxWidth) {
        int count = entry.sellers.size();
        String sellers = Component.translatable(count == 1 ? "tradelens.finder.catalog_seller" : "tradelens.finder.catalog_sellers", count).getString();
        Row nearest = entry.nearest();
        String where = " · " + nearest.direction() + " " + Math.round(nearest.distance()) + "m";
        boolean priced = entry.cheapest != Integer.MAX_VALUE;
        String head = priced ? sellers + " · " + entry.cheapest : sellers;
        int iconWidth = priced ? 9 : 0;
        if (font.width(head) + iconWidth + font.width(where) > maxWidth) {
            graphics.text(font, fit(head + where, maxWidth), x, y, TEXT_COLOR);
            return;
        }
        graphics.text(font, head, x, y, TEXT_COLOR);
        int cursor = x + font.width(head);
        if (priced) {
            graphics.pose().pushMatrix();
            graphics.pose().translate(cursor + 1, y - 0.5F);
            graphics.pose().scale(0.5F, 0.5F);
            graphics.item(EMERALD_ICON, 0, 0);
            graphics.pose().popMatrix();
            cursor += iconWidth;
        }
        graphics.text(font, where, cursor, y, TEXT_COLOR);
    }

    /** First enchanted result (books first), otherwise the first result, otherwise an emerald. */
    private static ItemStack icon(KnownVillager villager) {
        if (!villager.hasOffers()) {
            return new ItemStack(Items.EMERALD);
        }
        for (MerchantOffer offer : villager.offers()) {
            if (!TradeText.enchantments(offer.getResult()).isEmpty()) {
                return offer.getResult();
            }
        }
        return villager.offers().get(0).getResult();
    }

    private String fit(String text, int maxWidth) {
        if (font.width(text) <= maxWidth) {
            return text;
        }
        return font.plainSubstrByWidth(text, maxWidth - font.width("...")) + "...";
    }

    private static Component professionLabel(String profession) {
        return profession.isEmpty() ? Component.translatable("tradelens.finder.profession.all") : TradeText.professionName(profession);
    }

    private static Component viewLabel(FinderView view) {
        return Component.translatable("tradelens.finder.view." + view.name().toLowerCase(Locale.ROOT));
    }

    private static Component sortLabel(FinderSort sort) {
        return Component.translatable("tradelens.finder.sort." + sort.name().toLowerCase(Locale.ROOT));
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.x() >= left && event.x() < left + PANEL_WIDTH && event.y() >= listTop && event.y() < listBottom) {
            if (TradeLensConfig.FINDER_VIEW.get() == FinderView.ENCHANTMENTS) {
                CatalogEntry entry = tileAt(event.x(), event.y());
                if (entry != null && event.input() == InputConstants.MOUSE_BUTTON_LEFT) {
                    Tracking.track(entry.nearest().villager().uuid());
                    onClose();
                    return true;
                }
            } else {
                Row row = rowAt(event.y());
                if (row != null && event.input() == InputConstants.MOUSE_BUTTON_LEFT) {
                    Tracking.track(row.villager().uuid());
                    onClose();
                    return true;
                }
                if (row != null && event.input() == InputConstants.MOUSE_BUTTON_RIGHT) {
                    if (row.villager().uuid().equals(Tracking.tracked())) {
                        Tracking.stop();
                    }
                    TradeCache.get().forget(row.villager().uuid());
                    rebuild();
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    private Row rowAt(double y) {
        int index = scroll + (int) ((y - listTop) / ROW_HEIGHT);
        return index >= 0 && index < rows.size() ? rows.get(index) : null;
    }

    private CatalogEntry tileAt(double x, double y) {
        int col = (int) ((x - left) / (tileWidth() + 4));
        int line = (int) ((y - listTop) / TILE_HEIGHT);
        if (col < 0 || col >= columns()) {
            return null;
        }
        int index = (scroll + line) * columns() + col;
        return index >= 0 && index < catalog.size() ? catalog.get(index) : null;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        scroll = Mth.clamp(scroll - (int) Math.signum(scrollY), 0, maxScroll());
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
