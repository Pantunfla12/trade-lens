# Trade Lens

NeoForge mod for Minecraft 26.3: see villager trades without opening them, search your trading hall by enchantment and get guided to the villager you need.

See [curseforge/description.md](curseforge/description.md) for the full feature list.

## How it works

- `client/TradeCache.java` – remembers trades per world/server. The client only receives offers when a trade screen opens, so trades are captured then (or pushed by the server).
- `server/ServerTradeSync.java` + `network/TradeSyncPayload.java` – optional server side: sends changed offers of nearby villagers to players that have the mod (optional channel, vanilla-compatible).
- `client/LensOverlay.java` – the look-at panel; `client/VillagerFinderScreen.java` – finder and enchantment catalog; `client/Tracking.java` + `mixin/MinecraftMixin.java` – client-side glow and pointer.

## Building

Requires JDK 25.

```
./gradlew build
```

The jar is written to `build/libs/`.

## License

MIT, see [LICENSE](LICENSE).
