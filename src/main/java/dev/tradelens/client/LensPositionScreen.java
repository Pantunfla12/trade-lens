package dev.tradelens.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.tradelens.TradeLensConfig;
import dev.tradelens.TradeLensConfig.LensPosition;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * Drag the lens anywhere on screen. Stored as fractions of the free space so it stays put across
 * resolutions and GUI scales; edges snap, and exact preset spots map back to their preset.
 */
public final class LensPositionScreen extends Screen {
    private static final int SNAP_DISTANCE = 6;
    private static final int OUTLINE = 0xFFFFFFFF;
    private static final int OUTLINE_IDLE = 0x80FFFFFF;
    private static final int GUIDE = 0x60FFFFFF;
    private static final int DIM = 0x50000000;

    private final @Nullable Screen parent;
    private final LensOverlay.Content content;
    private float fx;
    private float fy;
    private boolean dragging;
    private double grabX;
    private double grabY;
    private boolean snappedX;
    private boolean snappedY;

    public LensPositionScreen(@Nullable Screen parent) {
        super(Component.translatable("tradelens.position_editor.title"));
        this.parent = parent;
        this.content = LensOverlay.previewContent();
        LensPosition position = TradeLensConfig.LENS_POSITION.get();
        this.fx = position.x();
        this.fy = position.y();
    }

    @Override
    protected void init() {
        int y = height / 2 + 30;
        addRenderableWidget(Button.builder(Component.translatable("tradelens.position_editor.reset"), b -> {
            fx = LensPosition.TOP_CENTER.x();
            fy = LensPosition.TOP_CENTER.y();
        }).bounds(width / 2 - 102, y, 100, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(width / 2 + 2, y, 100, 20).build());
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        graphics.fill(0, 0, width, height, DIM);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractRenderState(graphics, mouseX, mouseY, a);
        graphics.centeredText(font, title, width / 2, height / 2 - 20, 0xFFFFFFFF);
        graphics.centeredText(font, Component.translatable("tradelens.position_editor.hint"), width / 2, height / 2 - 6, 0xFFC0C0C0);
        if (dragging && snappedX) {
            int x = fx < 0.5f ? 0 : width - 1;
            graphics.fill(x, 0, x + 1, height, GUIDE);
        }
        if (dragging && snappedY) {
            int y = fy < 0.5f ? 0 : height - 1;
            graphics.fill(0, y, width, y + 1, GUIDE);
        }
        graphics.nextStratum();
        LensOverlay.Bounds lens = LensOverlay.draw(graphics, minecraft, content, fx, fy);
        int color = dragging || lens.contains(mouseX, mouseY) ? OUTLINE : OUTLINE_IDLE;
        int x0 = (int) Math.floor(lens.left()) - 1;
        int y0 = (int) Math.floor(lens.top()) - 1;
        int x1 = (int) Math.ceil(lens.left() + lens.width()) + 1;
        int y1 = (int) Math.ceil(lens.top() + lens.height()) + 1;
        graphics.fill(x0, y0, x1, y0 + 1, color);
        graphics.fill(x0, y1 - 1, x1, y1, color);
        graphics.fill(x0, y0, x0 + 1, y1, color);
        graphics.fill(x1 - 1, y0, x1, y1, color);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        LensOverlay.Bounds lens = LensOverlay.bounds(width, height, minecraft, content, fx, fy);
        if (lens.contains(event.x(), event.y())) {
            if (event.input() == InputConstants.MOUSE_BUTTON_RIGHT) {
                fx = LensPosition.TOP_CENTER.x();
                fy = LensPosition.TOP_CENTER.y();
                return true;
            }
            if (event.input() == InputConstants.MOUSE_BUTTON_LEFT) {
                dragging = true;
                grabX = event.x() - lens.left();
                grabY = event.y() - lens.top();
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (!dragging) {
            return super.mouseDragged(event, dx, dy);
        }
        LensOverlay.Bounds lens = LensOverlay.bounds(width, height, minecraft, content, fx, fy);
        float margin = 4;
        float freeX = Math.max(1, width - lens.width() - margin * 2);
        float freeY = Math.max(1, height - lens.height() - margin * 2);
        float left = Math.clamp((float) (event.x() - grabX - margin), 0, freeX);
        float top = Math.clamp((float) (event.y() - grabY - margin), 0, freeY);
        snappedX = left < SNAP_DISTANCE || left > freeX - SNAP_DISTANCE;
        snappedY = top < SNAP_DISTANCE || top > freeY - SNAP_DISTANCE;
        if (snappedX) {
            left = left < freeX / 2 ? 0 : freeX;
        }
        if (snappedY) {
            top = top < freeY / 2 ? 0 : freeY;
        }
        fx = left / freeX;
        fy = top / freeY;
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (dragging && event.input() == InputConstants.MOUSE_BUTTON_LEFT) {
            dragging = false;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public void onClose() {
        LensPosition preset = LensPosition.CUSTOM;
        for (LensPosition position : LensPosition.values()) {
            if (position != LensPosition.CUSTOM && Math.abs(position.x() - fx) < 1e-3 && Math.abs(position.y() - fy) < 1e-3) {
                preset = position;
            }
        }
        TradeLensConfig.LENS_POSITION.set(preset);
        if (preset == LensPosition.CUSTOM) {
            TradeLensConfig.LENS_CUSTOM_X.set((double) fx);
            TradeLensConfig.LENS_CUSTOM_Y.set((double) fy);
        }
        TradeLensConfig.SPEC.save();
        minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
