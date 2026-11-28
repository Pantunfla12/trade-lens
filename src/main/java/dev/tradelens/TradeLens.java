package dev.tradelens;

import com.mojang.logging.LogUtils;
import dev.tradelens.network.TradeSyncPayload;
import dev.tradelens.server.ServerTradeSync;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.slf4j.Logger;

/**
 * Common entry point (client and server).
 * <p>
 * The mod works client-only: trades are remembered after opening a villager once. When the server
 * also runs it, villager trades nearby are pushed to players automatically (optional channel, so
 * vanilla servers and clients without the mod are unaffected).
 */
@Mod(TradeLens.MODID)
public final class TradeLens {
    public static final String MODID = "tradelens";
    public static final Logger LOGGER = LogUtils.getLogger();

    public TradeLens(IEventBus modBus) {
        modBus.addListener(TradeLens::registerPayloads);
        NeoForge.EVENT_BUS.register(ServerTradeSync.class);
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1")
                .optional()
                .playToClient(TradeSyncPayload.TYPE, TradeSyncPayload.STREAM_CODEC, TradeSyncPayload::handleOnClient);
    }
}
