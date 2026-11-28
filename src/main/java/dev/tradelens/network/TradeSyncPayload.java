package dev.tradelens.network;

import dev.tradelens.TradeLens;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.trading.MerchantOffers;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;
import java.util.UUID;

/** Server → client: current trades of villagers near the player. */
public record TradeSyncPayload(List<Entry> entries) implements CustomPacketPayload {
    public static final Type<TradeSyncPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(TradeLens.MODID, "trades"));

    public record Entry(UUID villager, int entityId, MerchantOffers offers) {
        static final StreamCodec<RegistryFriendlyByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Entry::villager,
                ByteBufCodecs.VAR_INT, Entry::entityId,
                MerchantOffers.STREAM_CODEC, Entry::offers,
                Entry::new);
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, TradeSyncPayload> STREAM_CODEC = StreamCodec.composite(
            Entry.STREAM_CODEC.apply(ByteBufCodecs.list(256)), TradeSyncPayload::entries,
            TradeSyncPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /**
     * Runs on the client only. The client class is referenced inside the method body, so it is never
     * loaded on a dedicated server.
     */
    public static void handleOnClient(TradeSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> dev.tradelens.client.TradeCache.get().acceptServerSync(payload));
    }
}
