package dev.tradelens.server;

import dev.tradelens.network.TradeSyncPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Pushes the trades of villagers around each player that has Trade Lens installed. Only changed
 * offers are re-sent. Reading offers is exactly what opening the trade screen does, so a villager
 * that never generated its trades yet generates them as vanilla would on first interaction.
 */
public final class ServerTradeSync {
    private static final int INTERVAL_TICKS = 40;
    private static final double RADIUS = 48;

    /** Per player: villager UUID → hash of the offers last sent. */
    private static final Map<UUID, Map<UUID, Integer>> SENT = new HashMap<>();

    private ServerTradeSync() {
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % INTERVAL_TICKS != 0) {
            return;
        }
        if (!player.connection.hasChannel(TradeSyncPayload.TYPE)) {
            return;
        }

        Map<UUID, Integer> sent = SENT.computeIfAbsent(player.getUUID(), id -> new HashMap<>());
        List<TradeSyncPayload.Entry> changed = new ArrayList<>();
        for (AbstractVillager villager : player.level().getEntitiesOfClass(AbstractVillager.class,
                player.getBoundingBox().inflate(RADIUS))) {
            if (villager instanceof Villager v
                    && (v.isBaby() || v.getVillagerData().profession().is(VillagerProfession.NONE))) {
                continue;
            }
            MerchantOffers offers = villager.getOffers();
            int hash = hash(offers);
            Integer previous = sent.put(villager.getUUID(), hash);
            if (previous == null || previous != hash) {
                changed.add(new TradeSyncPayload.Entry(villager.getUUID(), villager.getId(), offers.copy()));
            }
        }
        if (!changed.isEmpty()) {
            PacketDistributor.sendToPlayer(player, new TradeSyncPayload(changed));
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        SENT.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        SENT.remove(event.getEntity().getUUID());
    }

    private static int hash(MerchantOffers offers) {
        int hash = offers.size();
        for (MerchantOffer offer : offers) {
            hash = 31 * hash + stackHash(offer.getResult());
            hash = 31 * hash + stackHash(offer.getCostA());
            hash = 31 * hash + stackHash(offer.getCostB());
            hash = 31 * hash + offer.getUses();
            hash = 31 * hash + offer.getMaxUses();
        }
        return hash;
    }

    private static int stackHash(ItemStack stack) {
        return stack.isEmpty() ? 0 : 31 * ItemStack.hashItemAndComponents(stack) + stack.getCount();
    }
}
