package dev.tradelens.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import dev.tradelens.TradeLens;
import dev.tradelens.network.TradeSyncPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Client-side memory of villager trades, one file per world/server under
 * {@code .minecraft/tradelens/}.
 * <p>
 * Trades come from two places: the trade screen (the client only receives offers when a villager
 * is opened) and, when the server runs Trade Lens, {@link TradeSyncPayload} pushes.
 */
public final class TradeCache {
    private static final TradeCache INSTANCE = new TradeCache();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final long INTERACT_WINDOW_MS = 10_000;
    private static final long SAVE_DELAY_MS = 5_000;
    private static final int FILE_VERSION = 1;

    private final Map<UUID, KnownVillager> villagers = new HashMap<>();
    private @Nullable Path file;
    private boolean dirty;
    private long dirtySince;
    private boolean serverSyncSeen;

    /** Villager the player last right-clicked; its trade screen is expected next. */
    private @Nullable UUID pendingVillager;
    private long pendingAt;
    private @Nullable MerchantOffers lastCaptured;

    private TradeCache() {
    }

    public static TradeCache get() {
        return INSTANCE;
    }

    public Collection<KnownVillager> all() {
        return villagers.values();
    }

    public @Nullable KnownVillager find(UUID uuid) {
        return villagers.get(uuid);
    }

    /** True once the server pushed trades this session (it runs Trade Lens). */
    public boolean serverSyncActive() {
        return serverSyncSeen;
    }

    // ------------------------------------------------------------------ lifecycle

    public void onJoin(Minecraft minecraft) {
        villagers.clear();
        serverSyncSeen = false;
        pendingVillager = null;
        file = storageFile(minecraft);
        load(minecraft);
    }

    public void onLeave() {
        save();
        villagers.clear();
        file = null;
        serverSyncSeen = false;
    }

    // ------------------------------------------------------------------ capture

    /** Called when the player right-clicks a villager; its offers arrive with the trade screen. */
    public void onInteract(AbstractVillager villager) {
        pendingVillager = villager.getUUID();
        pendingAt = System.currentTimeMillis();
        lastCaptured = null;
    }

    /** Client tick: captures offers from an open trade screen and refreshes loaded villagers. */
    public void tick(Minecraft minecraft) {
        ClientLevel level = minecraft.level;
        if (level == null || minecraft.player == null) {
            return;
        }
        captureOpenMenu(minecraft, level);
        if (minecraft.player.tickCount % 20 == 0) {
            refreshLoadedVillagers(level);
        }
        if (dirty && System.currentTimeMillis() - dirtySince > SAVE_DELAY_MS) {
            save();
        }
    }

    private void captureOpenMenu(Minecraft minecraft, ClientLevel level) {
        if (pendingVillager == null || !(minecraft.player.containerMenu instanceof MerchantMenu menu)) {
            if (pendingVillager != null && System.currentTimeMillis() - pendingAt > INTERACT_WINDOW_MS
                    && !(minecraft.player.containerMenu instanceof MerchantMenu)) {
                pendingVillager = null;
            }
            return;
        }
        MerchantOffers offers = menu.getOffers();
        if (offers.isEmpty() || offers == lastCaptured) {
            return;
        }
        lastCaptured = offers;
        KnownVillager known = villagers.computeIfAbsent(pendingVillager, KnownVillager::new);
        Entity entity = findEntity(level, pendingVillager);
        if (entity instanceof AbstractVillager villager) {
            updateFromEntity(known, villager, level);
        }
        known.setOffers(offers.copy(), KnownVillager.Source.OPENED);
        known.offersLevel = known.level;
        markDirty();
    }

    public void acceptServerSync(TradeSyncPayload payload) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        serverSyncSeen = true;
        for (TradeSyncPayload.Entry entry : payload.entries()) {
            KnownVillager known = villagers.computeIfAbsent(entry.villager(), KnownVillager::new);
            if (level.getEntity(entry.entityId()) instanceof AbstractVillager villager) {
                updateFromEntity(known, villager, level);
            }
            known.setOffers(entry.offers(), KnownVillager.Source.SERVER);
            known.offersLevel = known.level;
        }
        markDirty();
    }

    /** Keeps position/profession of remembered villagers current while they are loaded. */
    private void refreshLoadedVillagers(ClientLevel level) {
        for (Entity entity : level.entitiesForRendering()) {
            if (entity instanceof AbstractVillager villager) {
                KnownVillager known = villagers.get(villager.getUUID());
                if (known != null) {
                    updateFromEntity(known, villager, level);
                }
            }
        }
    }

    private void updateFromEntity(KnownVillager known, AbstractVillager villager, ClientLevel level) {
        String dimension = level.dimension().identifier().toString();
        Vec3 position = villager.position();
        String profession = "";
        int villagerLevel = 0;
        if (villager instanceof Villager v) {
            profession = v.getVillagerData().profession().unwrapKey().map(k -> k.identifier().toString()).orElse("");
            villagerLevel = v.getVillagerData().level();
        } else {
            profession = "minecraft:wandering_trader";
        }
        String customName = villager.hasCustomName() ? villager.getCustomName().getString() : null;

        // A changed profession means the old trades are gone (e.g. job site broken to reroll).
        if (!known.profession.isEmpty() && !known.profession.equals(profession)) {
            known.setOffers(null, null);
        }
        boolean changed = !dimension.equals(known.dimension) || position.distanceToSqr(known.position) > 0.25
                || !profession.equals(known.profession) || villagerLevel != known.level
                || !java.util.Objects.equals(customName, known.customName);
        known.dimension = dimension;
        known.position = position;
        known.profession = profession;
        known.level = villagerLevel;
        known.customName = customName;
        if (changed) {
            known.searchText = null;
            markDirty();
        }
    }

    /**
     * Read-only view of a loaded villager that is not remembered yet (never opened), so the finder
     * can still list it. Returns null for villagers that cannot trade (babies, unemployed, nitwits).
     */
    public @Nullable KnownVillager viewOf(AbstractVillager villager, ClientLevel level) {
        if (villager instanceof Villager v && (v.isBaby()
                || v.getVillagerData().profession().is(net.minecraft.world.entity.npc.villager.VillagerProfession.NONE)
                || v.getVillagerData().profession().is(net.minecraft.world.entity.npc.villager.VillagerProfession.NITWIT))) {
            return null;
        }
        KnownVillager view = new KnownVillager(villager.getUUID());
        view.dimension = level.dimension().identifier().toString();
        view.position = villager.position();
        if (villager instanceof Villager v) {
            view.profession = v.getVillagerData().profession().unwrapKey().map(k -> k.identifier().toString()).orElse("");
            view.level = v.getVillagerData().level();
        } else {
            view.profession = "minecraft:wandering_trader";
        }
        view.customName = villager.hasCustomName() ? villager.getCustomName().getString() : null;
        return view;
    }

    public static @Nullable Entity findEntity(ClientLevel level, UUID uuid) {
        for (Entity entity : level.entitiesForRendering()) {
            if (entity.getUUID().equals(uuid)) {
                return entity;
            }
        }
        return null;
    }

    public void forget(UUID uuid) {
        if (villagers.remove(uuid) != null) {
            markDirty();
        }
    }

    private void markDirty() {
        if (!dirty) {
            dirty = true;
            dirtySince = System.currentTimeMillis();
        }
    }

    // ------------------------------------------------------------------ persistence

    /** One file per singleplayer world folder or multiplayer server address. */
    private static @Nullable Path storageFile(Minecraft minecraft) {
        String key;
        IntegratedServer server = minecraft.getSingleplayerServer();
        ServerData serverData = minecraft.getCurrentServer();
        if (server != null) {
            Path root = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
            key = "world_" + root.getFileName();
        } else if (serverData != null) {
            key = "server_" + serverData.ip;
        } else {
            return null;
        }
        String safe = key.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]+", "_");
        return minecraft.gameDirectory.toPath().resolve(TradeLens.MODID).resolve(safe + ".json");
    }

    private void load(Minecraft minecraft) {
        if (file == null || !Files.isRegularFile(file) || minecraft.level == null) {
            return;
        }
        RegistryOps<JsonElement> ops = ops(minecraft.level.registryAccess());
        try {
            JsonObject root = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), JsonObject.class);
            for (JsonElement element : root.getAsJsonArray("villagers")) {
                JsonObject json = element.getAsJsonObject();
                KnownVillager known = new KnownVillager(UUID.fromString(json.get("uuid").getAsString()));
                known.dimension = json.get("dimension").getAsString();
                JsonArray pos = json.getAsJsonArray("pos");
                known.position = new Vec3(pos.get(0).getAsDouble(), pos.get(1).getAsDouble(), pos.get(2).getAsDouble());
                known.profession = json.get("profession").getAsString();
                known.level = json.get("level").getAsInt();
                known.customName = json.has("name") ? json.get("name").getAsString() : null;
                known.updatedAt = json.get("updated").getAsLong();
                known.offersLevel = json.has("offersLevel") ? json.get("offersLevel").getAsInt() : known.level;
                if (json.has("offers")) {
                    known.offers = MerchantOffers.CODEC.parse(ops, json.get("offers")).result().orElse(null);
                    known.source = known.offers == null ? null : KnownVillager.Source.valueOf(json.get("source").getAsString());
                }
                villagers.put(known.uuid, known);
            }
        } catch (IOException | RuntimeException e) {
            TradeLens.LOGGER.warn("Could not read remembered villager trades from {}", file, e);
        }
    }

    public void save() {
        Minecraft minecraft = Minecraft.getInstance();
        if (!dirty || file == null || minecraft.level == null) {
            return;
        }
        RegistryOps<JsonElement> ops = ops(minecraft.level.registryAccess());
        JsonArray list = new JsonArray();
        for (KnownVillager known : villagers.values()) {
            JsonObject json = new JsonObject();
            json.addProperty("uuid", known.uuid.toString());
            json.addProperty("dimension", known.dimension);
            JsonArray pos = new JsonArray();
            pos.add(known.position.x);
            pos.add(known.position.y);
            pos.add(known.position.z);
            json.add("pos", pos);
            json.addProperty("profession", known.profession);
            json.addProperty("level", known.level);
            if (known.customName != null) {
                json.addProperty("name", known.customName);
            }
            json.addProperty("updated", known.updatedAt);
            json.addProperty("offersLevel", known.offersLevel);
            if (known.offers != null && known.source != null) {
                MerchantOffers.CODEC.encodeStart(ops, known.offers).result().ifPresent(offers -> {
                    json.add("offers", offers);
                    json.addProperty("source", known.source.name());
                });
            }
            list.add(json);
        }
        JsonObject root = new JsonObject();
        root.addProperty("version", FILE_VERSION);
        root.add("villagers", list);
        try {
            Files.createDirectories(file.getParent());
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temp, GSON.toJson(root), StandardCharsets.UTF_8);
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            dirty = false;
        } catch (IOException e) {
            TradeLens.LOGGER.warn("Could not save villager trades to {}", file, e);
        }
    }

    private static RegistryOps<JsonElement> ops(HolderLookup.Provider registries) {
        return RegistryOps.create(JsonOps.INSTANCE, registries);
    }
}
