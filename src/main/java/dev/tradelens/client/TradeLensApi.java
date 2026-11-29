package dev.tradelens.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Public, dependency-free API for other mods (used by Enchanting Calculator). Call it reflectively;
 * only JDK types cross the boundary.
 */
public final class TradeLensApi {
    private TradeLensApi() {
    }

    /**
     * Remembered villagers in the current dimension selling {@code enchantmentId} at {@code minLevel}
     * or higher, nearest first. Each entry has: {@code uuid} (UUID), {@code title} (String),
     * {@code distance} (Double, blocks), {@code price} (Integer emeralds, or -1), {@code level} (Integer).
     */
    public static List<Map<String, Object>> sellers(String enchantmentId, int minLevel) {
        Minecraft minecraft = Minecraft.getInstance();
        List<Map<String, Object>> result = new ArrayList<>();
        if (minecraft.player == null || minecraft.level == null) {
            return result;
        }
        String dimension = minecraft.level.dimension().identifier().toString();
        Vec3 self = minecraft.player.position();
        for (KnownVillager known : TradeCache.get().all()) {
            if (!known.dimension().equals(dimension) || !known.hasOffers()) {
                continue;
            }
            for (MerchantOffer offer : known.offers()) {
                for (TradeText.EnchantmentEntry entry : TradeText.enchantmentEntries(offer.getResult())) {
                    if (entry.id().equals(enchantmentId) && entry.level() >= minLevel) {
                        Entity entity = TradeCache.findEntity(minecraft.level, known.uuid());
                        Vec3 position = entity != null ? entity.position() : known.position();
                        Map<String, Object> seller = new HashMap<>();
                        seller.put("uuid", known.uuid());
                        seller.put("title", TradeText.title(known).getString());
                        seller.put("distance", self.distanceTo(position));
                        seller.put("price", offer.getCostA().is(Items.EMERALD) ? offer.getCostA().getCount() : -1);
                        seller.put("level", entry.level());
                        result.add(seller);
                    }
                }
            }
        }
        result.sort(Comparator.comparingDouble(m -> (Double) m.get("distance")));
        return result;
    }

    /** Starts tracking the villager: it glows for this player and an arrow points to it. */
    public static void track(UUID villager) {
        Tracking.track(villager);
    }

    /** Stops tracking whichever villager is tracked. */
    public static void stop() {
        Tracking.stop();
    }

    /** The tracked villager, or null. */
    public static UUID tracked() {
        return Tracking.tracked();
    }
}
