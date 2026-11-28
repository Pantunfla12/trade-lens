package dev.tradelens.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

/**
 * The villager the player chose in the finder: it glows through walls (client-side only, see
 * {@code MinecraftMixin}) and an on-screen arrow points to it until the player arrives.
 */
public final class Tracking {
    private static final double ARRIVED_DISTANCE = 3.0;
    private static final long ARRIVED_LINGER_MS = 2500;
    private static final int ARROW_COLOR = 0xFFFFD23F;
    private static final int TEXT_COLOR = 0xFFFFFFFF;
    private static final int SUBTEXT_COLOR = 0xFFC0C0C0;

    private static @Nullable UUID tracked;
    private static long arrivedAt;

    private Tracking() {
    }

    public static void track(UUID uuid) {
        tracked = uuid;
        arrivedAt = 0;
    }

    public static void stop() {
        tracked = null;
        arrivedAt = 0;
    }

    public static @Nullable UUID tracked() {
        return tracked;
    }

    public static boolean isTracked(Entity entity) {
        return tracked != null && tracked.equals(entity.getUUID());
    }

    /** HUD pointer under the crosshair: direction arrow, distance and what the villager sells. */
    public static void render(GuiGraphicsExtractor graphics, Minecraft minecraft) {
        if (tracked == null || minecraft.player == null || minecraft.level == null) {
            return;
        }
        KnownVillager known = TradeCache.get().find(tracked);
        Entity entity = TradeCache.findEntity(minecraft.level, tracked);
        if (known == null && entity == null) {
            stop();
            return;
        }
        Font font = minecraft.font;
        int centerX = graphics.guiWidth() / 2;
        int y = graphics.guiHeight() / 2 + 18;

        String dimension = minecraft.level.dimension().identifier().toString();
        if (entity == null && !dimension.equals(known.dimension())) {
            graphics.centeredText(font, Component.translatable("tradelens.tracking.other_dimension"), centerX, y, SUBTEXT_COLOR);
            return;
        }

        Vec3 target = entity != null ? entity.position() : known.position();
        Vec3 self = minecraft.player.position();
        double distance = self.distanceTo(target);
        Component name = known != null ? TradeText.title(known) : entity.getName();

        if (distance < ARRIVED_DISTANCE) {
            if (arrivedAt == 0) {
                arrivedAt = System.currentTimeMillis();
            } else if (System.currentTimeMillis() - arrivedAt > ARRIVED_LINGER_MS) {
                stop();
                return;
            }
            graphics.centeredText(font, Component.translatable("tradelens.tracking.arrived", name), centerX, y, ARROW_COLOR);
            return;
        }
        arrivedAt = 0;

        // Minecraft yaw: 0 = south (+Z), 90 = west (-X).
        double targetYaw = Math.toDegrees(Math.atan2(-(target.x - self.x), target.z - self.z));
        float relative = Mth.wrapDegrees((float) (targetYaw - minecraft.player.getYRot()));

        graphics.pose().pushMatrix();
        graphics.pose().translate(centerX, y + 4);
        graphics.pose().rotate((float) Math.toRadians(relative));
        graphics.text(font, "▲", -font.width("▲") / 2, -4, ARROW_COLOR);
        graphics.pose().popMatrix();

        int height = (int) Math.round(target.y - self.y);
        String vertical = Math.abs(height) >= 3 ? (height > 0 ? "  ↑" : "  ↓") + Math.abs(height) : "";
        graphics.centeredText(font, Component.literal(Math.round(distance) + "m" + vertical), centerX, y + 12, TEXT_COLOR);
        graphics.centeredText(font, name, centerX, y + 22, SUBTEXT_COLOR);
    }
}
