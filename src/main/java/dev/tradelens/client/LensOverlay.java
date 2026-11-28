package dev.tradelens.client;

import dev.tradelens.TradeLensConfig;
import dev.tradelens.TradeLensConfig.LensStyle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Optional;

/**
 * Jade-style panel showing the trades of the villager you look at. Its position, size, row limit
 * and level of detail are configurable; the same drawing code serves the settings preview and the
 * drag-to-position editor.
 */
public final class LensOverlay {
    private static final int PADDING = 5;
    private static final int ROW_HEIGHT = 18;
    private static final int ICON_CELL = 18;
    private static final int ICON_COLUMNS = 8;
    private static final int BACKGROUND = 0xE0100010;
    private static final int BORDER = 0xFF5000A0;
    private static final int TITLE_COLOR = 0xFFFFFFFF;
    private static final int TEXT_COLOR = 0xFFE0E0E0;
    private static final int SOLD_OUT_COLOR = 0xFF808080;
    private static final int HINT_COLOR = 0xFFA0A0A0;
    private static final int OUTDATED_COLOR = 0xFFFFD23F;
    private static final String ARROW = "→";

    /** What the lens shows: a title, optional trades and an optional hint line. */
    public record Content(Component title, @Nullable MerchantOffers offers, @Nullable Component hint, int hintColor) {
    }

    /** On-screen rectangle of the lens in GUI coordinates. */
    public record Bounds(float left, float top, float width, float height) {
        public boolean contains(double x, double y) {
            return x >= left && x < left + width && y >= top && y < top + height;
        }
    }

    private LensOverlay() {
    }

    // ------------------------------------------------------------------ HUD entry point

    public static void render(GuiGraphicsExtractor graphics, Minecraft minecraft) {
        if (!TradeLensConfig.SHOW_LENS.get() || minecraft.player == null || minecraft.level == null
                || minecraft.gui.screen() != null || minecraft.gui.hud.isHidden()) {
            return;
        }
        AbstractVillager villager = lookedAtVillager(minecraft, TradeLensConfig.LENS_RANGE.get());
        if (villager == null) {
            return;
        }
        TradeLensConfig.LensPosition position = TradeLensConfig.LENS_POSITION.get();
        Content content = contentFor(villager);
        Bounds bounds = bounds(graphics.guiWidth(), graphics.guiHeight(), minecraft, content, position.x(), position.y());
        drawAt(graphics, minecraft, content, avoidPcMusic(bounds, graphics.guiWidth(), graphics.guiHeight()));
    }

    /**
     * Moves the lens out of the way of the PC Music card (if that mod is installed and its card is
     * visible): below or above it first, then beside it, staying on screen.
     */
    private static Bounds avoidPcMusic(Bounds lens, int guiWidth, int guiHeight) {
        float[] card = PcMusicCompat.cardBounds();
        if (card == null) {
            return lens;
        }
        Bounds other = new Bounds(card[0], card[1], card[2], card[3]);
        if (!overlaps(lens, other)) {
            return lens;
        }
        float gap = 2;
        boolean upperHalf = lens.top() + lens.height() / 2 <= guiHeight / 2f;
        float below = other.top() + other.height() + gap;
        float above = other.top() - gap - lens.height();
        float[] verticalTries = upperHalf ? new float[] {below, above} : new float[] {above, below};
        for (float top : verticalTries) {
            if (top >= 0 && top + lens.height() <= guiHeight) {
                return new Bounds(lens.left(), top, lens.width(), lens.height());
            }
        }
        float right = other.left() + other.width() + gap;
        float left = other.left() - gap - lens.width();
        if (right + lens.width() <= guiWidth) {
            return new Bounds(right, lens.top(), lens.width(), lens.height());
        }
        if (left >= 0) {
            return new Bounds(left, lens.top(), lens.width(), lens.height());
        }
        return lens;
    }

    private static boolean overlaps(Bounds a, Bounds b) {
        return a.left() < b.left() + b.width() && b.left() < a.left() + a.width()
                && a.top() < b.top() + b.height() && b.top() < a.top() + a.height();
    }

    public static Content contentFor(AbstractVillager villager) {
        KnownVillager known = TradeCache.get().find(villager.getUUID());
        Component title = known != null && !known.profession().isEmpty() ? TradeText.title(known) : villager.getName();
        if (known == null || !known.hasOffers()) {
            Component hint = Component.translatable(TradeCache.get().serverSyncActive() ? "tradelens.lens.no_trades" : "tradelens.lens.open_once");
            return new Content(title, null, hint, HINT_COLOR);
        }
        Component hint = known.isOutdated() ? Component.translatable("tradelens.lens.outdated") : null;
        return new Content(title, known.offers(), hint, OUTDATED_COLOR);
    }

    /** Sample content for the settings preview when no remembered villager is available. */
    public static Content previewContent() {
        for (KnownVillager known : TradeCache.get().all()) {
            if (known.hasOffers()) {
                return new Content(TradeText.title(known), known.offers(), null, HINT_COLOR);
            }
        }
        MerchantOffers sample = new MerchantOffers();
        sample.add(new MerchantOffer(new ItemCost(Items.EMERALD, 9), Optional.of(new ItemCost(Items.BOOK)), new ItemStack(Items.ENCHANTED_BOOK), 12, 1, 0.2f));
        sample.add(new MerchantOffer(new ItemCost(Items.PAPER, 24), new ItemStack(Items.EMERALD), 16, 2, 0.05f));
        sample.add(new MerchantOffer(new ItemCost(Items.EMERALD, 5), new ItemStack(Items.BOOKSHELF), 12, 1, 0.05f));
        sample.add(new MerchantOffer(new ItemCost(Items.EMERALD, 1), new ItemStack(Items.LANTERN), 12, 1, 0.05f));
        return new Content(Component.translatable("tradelens.settings.preview_title"), sample, null, HINT_COLOR);
    }

    // ------------------------------------------------------------------ layout & drawing

    /** Layout of the lens at its own (unscaled) size. */
    private record Layout(int width, int height, int rows, int hidden, @Nullable Component more) {
    }

    private static Layout layout(Font font, Content content) {
        LensStyle style = TradeLensConfig.LENS_STYLE.get();
        int maxRows = TradeLensConfig.LENS_MAX_ROWS.get();
        MerchantOffers offers = content.offers();
        int count = offers == null ? 0 : offers.size();

        int width = font.width(content.title());
        int height = PADDING * 2 + font.lineHeight + 2;
        int rows;
        if (style == LensStyle.ICONS) {
            int maxIcons = maxRows * ICON_COLUMNS;
            rows = Math.min(count, maxIcons);
            int columns = Math.min(rows, ICON_COLUMNS);
            width = Math.max(width, columns * ICON_CELL);
            height += (rows + ICON_COLUMNS - 1) / ICON_COLUMNS * ICON_CELL;
        } else {
            rows = Math.min(count, maxRows);
            for (int i = 0; i < rows; i++) {
                width = Math.max(width, rowWidth(font, offers.get(i), style));
            }
            height += rows * ROW_HEIGHT;
        }
        int hidden = count - rows;
        Component more = hidden > 0 ? Component.translatable("tradelens.lens.more", hidden) : null;
        if (more != null) {
            width = Math.max(width, font.width(more));
            height += font.lineHeight + 2;
        }
        if (content.hint() != null) {
            width = Math.max(width, font.width(content.hint()));
            height += font.lineHeight + 2;
        }
        return new Layout(width + PADDING * 2, height, rows, hidden, more);
    }

    private static float scale(Minecraft minecraft) {
        int forced = TradeLensConfig.LENS_SIZE.get().guiScale;
        int current = minecraft.getWindow().getGuiScale();
        return forced == 0 || current <= 0 ? 1f : forced / (float) current;
    }

    /** Where the lens sits for placement fractions ({@code fx}, {@code fy}), without drawing it. */
    public static Bounds bounds(int guiWidth, int guiHeight, Minecraft minecraft, Content content, float fx, float fy) {
        float scale = scale(minecraft);
        Layout layout = layout(minecraft.font, content);
        float width = layout.width() * scale;
        float height = layout.height() * scale;
        float margin = 4;
        float left = margin + Math.max(0, guiWidth - width - margin * 2) * Math.clamp(fx, 0f, 1f);
        float top = margin + Math.max(0, guiHeight - height - margin * 2) * Math.clamp(fy, 0f, 1f);
        return new Bounds(left, top, width, height);
    }

    public static Bounds draw(GuiGraphicsExtractor graphics, Minecraft minecraft, Content content, float fx, float fy) {
        return drawAt(graphics, minecraft, content, bounds(graphics.guiWidth(), graphics.guiHeight(), minecraft, content, fx, fy));
    }

    /** Draws the lens with its top-left corner at {@code bounds}. */
    private static Bounds drawAt(GuiGraphicsExtractor graphics, Minecraft minecraft, Content content, Bounds bounds) {
        Font font = minecraft.font;
        Layout layout = layout(font, content);
        LensStyle style = TradeLensConfig.LENS_STYLE.get();

        graphics.pose().pushMatrix();
        graphics.pose().translate(bounds.left(), bounds.top());
        graphics.pose().scale(scale(minecraft), scale(minecraft));

        int w = layout.width();
        int h = layout.height();
        graphics.fill(0, 0, w, h, BACKGROUND);
        graphics.fill(0, 0, w, 1, BORDER);
        graphics.fill(0, h - 1, w, h, BORDER);
        graphics.fill(0, 0, 1, h, BORDER);
        graphics.fill(w - 1, 0, w, h, BORDER);

        int y = PADDING;
        graphics.text(font, content.title(), PADDING, y, TITLE_COLOR);
        y += font.lineHeight + 2;

        MerchantOffers offers = content.offers();
        if (style == LensStyle.ICONS) {
            for (int i = 0; i < layout.rows(); i++) {
                int col = i % ICON_COLUMNS;
                int row = i / ICON_COLUMNS;
                ItemStack result = offers.get(i).getResult();
                drawStack(graphics, font, result, PADDING + col * ICON_CELL, y + row * ICON_CELL);
            }
            y += (layout.rows() + ICON_COLUMNS - 1) / ICON_COLUMNS * ICON_CELL;
        } else {
            for (int i = 0; i < layout.rows(); i++) {
                drawRow(graphics, font, offers.get(i), PADDING, y, style);
                y += ROW_HEIGHT;
            }
        }
        if (layout.more() != null) {
            graphics.text(font, layout.more(), PADDING, y + 1, HINT_COLOR);
            y += font.lineHeight + 2;
        }
        if (content.hint() != null) {
            graphics.text(font, content.hint(), PADDING, y + 1, content.hintColor());
        }
        graphics.pose().popMatrix();
        return bounds;
    }

    private static int rowWidth(Font font, MerchantOffer offer, LensStyle style) {
        int result = 16 + 4 + font.width(rowText(offer));
        if (style == LensStyle.RESULTS) {
            return result;
        }
        int costs = offer.getCostB().isEmpty() ? 16 : 34;
        return costs + 4 + font.width(ARROW) + 4 + result;
    }

    private static Component rowText(MerchantOffer offer) {
        Component text = TradeText.describeResult(offer.getResult());
        return offer.isOutOfStock() ? Component.translatable("tradelens.lens.sold_out", text) : text;
    }

    private static void drawRow(GuiGraphicsExtractor graphics, Font font, MerchantOffer offer, int x, int y, LensStyle style) {
        int cursor = x;
        if (style == LensStyle.FULL) {
            drawStack(graphics, font, offer.getCostA(), cursor, y);
            cursor += 16;
            if (!offer.getCostB().isEmpty()) {
                drawStack(graphics, font, offer.getCostB(), cursor + 2, y);
                cursor += 18;
            }
            cursor += 4;
            graphics.text(font, ARROW, cursor, y + 4, HINT_COLOR);
            cursor += font.width(ARROW) + 4;
        }
        drawStack(graphics, font, offer.getResult(), cursor, y);
        cursor += 20;
        graphics.text(font, rowText(offer), cursor, y + 4, offer.isOutOfStock() ? SOLD_OUT_COLOR : TEXT_COLOR);
    }

    private static void drawStack(GuiGraphicsExtractor graphics, Font font, ItemStack stack, int x, int y) {
        graphics.item(stack, x, y);
        graphics.itemDecorations(font, stack, x, y);
    }

    // ------------------------------------------------------------------ targeting

    /** Villager under the crosshair within {@code range} blocks, respecting walls. */
    public static @Nullable AbstractVillager lookedAtVillager(Minecraft minecraft, double range) {
        Entity camera = minecraft.getCameraEntity() != null ? minecraft.getCameraEntity() : minecraft.player;
        Vec3 eye = camera.getEyePosition(1.0f);
        Vec3 look = camera.getViewVector(1.0f);
        Vec3 end = eye.add(look.scale(range));
        BlockHitResult block = minecraft.level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, camera));
        double reach = block.getType() == HitResult.Type.MISS ? range : eye.distanceTo(block.getLocation());
        end = eye.add(look.scale(reach));
        AABB area = camera.getBoundingBox().expandTowards(look.scale(reach)).inflate(1.0);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(camera, eye, end, area,
                entity -> entity instanceof AbstractVillager && !entity.isSpectator(), reach * reach);
        return hit != null && hit.getEntity() instanceof AbstractVillager villager ? villager : null;
    }
}
