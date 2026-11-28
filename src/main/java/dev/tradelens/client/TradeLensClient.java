package dev.tradelens.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.tradelens.TradeLens;
import dev.tradelens.TradeLensConfig;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** Client entry point: key bindings, HUD layers and trade capture. */
@Mod(value = TradeLens.MODID, dist = Dist.CLIENT)
public final class TradeLensClient {
    private static final KeyMapping.Category CATEGORY =
            new KeyMapping.Category(Identifier.fromNamespaceAndPath(TradeLens.MODID, "main"));
    private static final KeyMapping OPEN_FINDER = new KeyMapping("key.tradelens.open_finder", InputConstants.KEY_K, CATEGORY);
    private static final KeyMapping TOGGLE_LENS = new KeyMapping("key.tradelens.toggle_lens", InputConstants.UNKNOWN.getValue(), CATEGORY);
    private static final KeyMapping STOP_TRACKING = new KeyMapping("key.tradelens.stop_tracking", InputConstants.UNKNOWN.getValue(), CATEGORY);

    public TradeLensClient(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, TradeLensConfig.SPEC);
        container.registerExtensionPoint(IConfigScreenFactory.class, (mod, parent) -> new TradeLensSettingsScreen(parent));
        modBus.addListener(TradeLensClient::onRegisterKeys);
        modBus.addListener(TradeLensClient::onRegisterLayers);
        NeoForge.EVENT_BUS.addListener(TradeLensClient::onClientTick);
        NeoForge.EVENT_BUS.addListener(TradeLensClient::onScreenKey);
        NeoForge.EVENT_BUS.addListener(TradeLensClient::onInteract);
        NeoForge.EVENT_BUS.addListener(TradeLensClient::onLogin);
        NeoForge.EVENT_BUS.addListener(TradeLensClient::onLogout);
    }

    private static void onRegisterKeys(RegisterKeyMappingsEvent event) {
        event.registerCategory(CATEGORY);
        event.register(OPEN_FINDER);
        event.register(TOGGLE_LENS);
        event.register(STOP_TRACKING);
    }

    private static void onRegisterLayers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(Identifier.fromNamespaceAndPath(TradeLens.MODID, "lens"),
                (graphics, delta) -> LensOverlay.render(graphics, Minecraft.getInstance()));
        event.registerAboveAll(Identifier.fromNamespaceAndPath(TradeLens.MODID, "tracking"),
                (graphics, delta) -> {
                    Minecraft minecraft = Minecraft.getInstance();
                    if (minecraft.gui.screen() == null && !minecraft.gui.hud.isHidden()) {
                        Tracking.render(graphics, minecraft);
                    }
                });
    }

    private static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        TradeCache.get().tick(minecraft);
        while (OPEN_FINDER.consumeClick()) {
            if (minecraft.gui.screen() == null && minecraft.level != null) {
                minecraft.gui.setScreen(new VillagerFinderScreen());
            }
        }
        while (TOGGLE_LENS.consumeClick()) {
            boolean show = !TradeLensConfig.SHOW_LENS.get();
            TradeLensConfig.SHOW_LENS.set(show);
            TradeLensConfig.SPEC.save();
            minecraft.gui.hud.setOverlayMessage(Component.translatable(show ? "tradelens.lens.enabled" : "tradelens.lens.disabled"), false);
        }
        while (STOP_TRACKING.consumeClick()) {
            Tracking.stop();
        }
    }

/**
     * Pressing the same key that opened the mod's screen closes it again (and any of the mod's
     * screens opened from it), unless the player is typing in a text field.
     */
    private static void onScreenKey(ScreenEvent.KeyPressed.Pre event) {
        net.minecraft.client.gui.screens.Screen screen = event.getScreen();
        boolean ours = screen instanceof VillagerFinderScreen
                || screen instanceof TradeLensSettingsScreen
                || screen instanceof LensPositionScreen;
        if (!ours || !OPEN_FINDER.matches(event.getKeyEvent())
                || screen.getFocused() instanceof net.minecraft.client.gui.components.EditBox) {
            return;
        }
        screen.onClose();
        Minecraft.getInstance().gui.setScreen(null);
        event.setCanceled(true);
    }

    /** Remember which villager was right-clicked; its offers arrive with the trade screen. */
    private static void onInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getLevel().isClientSide() && event.getTarget() instanceof AbstractVillager villager) {
            TradeCache.get().onInteract(villager);
        }
    }

    private static void onLogin(ClientPlayerNetworkEvent.LoggingIn event) {
        TradeCache.get().onJoin(Minecraft.getInstance());
    }

    private static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        Tracking.stop();
        TradeCache.get().onLeave();
    }
}
