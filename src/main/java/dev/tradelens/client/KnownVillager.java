package dev.tradelens.client;

import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

/** Everything remembered about one villager. Mutable; owned by {@link TradeCache} on the client thread. */
public final class KnownVillager {
    public enum Source { OPENED, SERVER }

    final UUID uuid;
    String dimension = "";
    Vec3 position = Vec3.ZERO;
    String profession = "";
    int level;
    /** Villager level when the offers were captured; a higher current level means new trades unlocked. */
    int offersLevel;
    @Nullable String customName;
    @Nullable MerchantOffers offers;
    @Nullable Source source;
    long updatedAt;
    /** Cached lower-case text of all trades, used by the finder search. */
    @Nullable String searchText;

    KnownVillager(UUID uuid) {
        this.uuid = uuid;
    }

    public UUID uuid() {
        return uuid;
    }

    public String dimension() {
        return dimension;
    }

    public Vec3 position() {
        return position;
    }

    public String profession() {
        return profession;
    }

    public int level() {
        return level;
    }

    public @Nullable String customName() {
        return customName;
    }

    public @Nullable MerchantOffers offers() {
        return offers;
    }

    /**
     * True when the villager levelled up since its trades were remembered from the trade screen,
     * so newly unlocked trades are missing until it is opened again. Server-synced trades never go stale.
     */
    public boolean isOutdated() {
        return source == Source.OPENED && offers != null && offersLevel > 0 && level > offersLevel;
    }

    public boolean hasOffers() {
        return offers != null && !offers.isEmpty();
    }

    public @Nullable Source source() {
        return source;
    }

    void setOffers(@Nullable MerchantOffers offers, @Nullable Source source) {
        this.offers = offers;
        this.source = offers == null ? null : source;
        this.updatedAt = System.currentTimeMillis();
        this.searchText = null;
    }
}
