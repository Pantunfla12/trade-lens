package dev.tradelens.client;

import dev.tradelens.TradeLens;
import net.neoforged.fml.ModList;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Method;

/**
 * Optional integration with the PC Music mod: asks where its now-playing card is so the lens can
 * move out of the way. No compile-time dependency; does nothing when PC Music is not installed.
 */
final class PcMusicCompat {
    private static final String MOD_ID = "pcmusic";
    private static final String API_CLASS = "dev.pcmusic.client.PcMusicHud";

    private static boolean resolved;
    private static @Nullable Method cardBounds;

    private PcMusicCompat() {
    }

    /** {@code {left, top, width, height}} of the visible PC Music card, or {@code null}. */
    static float @Nullable [] cardBounds() {
        Method method = resolve();
        if (method == null) {
            return null;
        }
        try {
            return (float[]) method.invoke(null);
        } catch (ReflectiveOperationException | ClassCastException e) {
            TradeLens.LOGGER.warn("PC Music integration failed; the lens will no longer avoid its card", e);
            cardBounds = null;
            return null;
        }
    }

    private static @Nullable Method resolve() {
        if (!resolved) {
            resolved = true;
            if (ModList.get().isLoaded(MOD_ID)) {
                try {
                    cardBounds = Class.forName(API_CLASS).getMethod("cardBounds");
                } catch (ReflectiveOperationException e) {
                    TradeLens.LOGGER.info("PC Music is installed but too old to share its card position");
                }
            }
        }
        return cardBounds;
    }
}
