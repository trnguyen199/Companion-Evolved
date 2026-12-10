# Companion Mod — MultiLoader Context (Paste into new AI sessions)

- **Mod ID / Name:** `companion` / Companion (`v1.0.7`)
- **Package:** `com.example.companion`
- **Target:** Minecraft `1.21.1`, Java `21`, Yarn `1.21.1+build.3:v2` (+ NeoForge Yarn patch `1.21+build.4`) via **Architectury Loom `1.7.435`**.
- **Modules:** `common` (~90% shared logic & assets), `fabric` (`0.16.5` / API `0.107.0+1.21.1`), `neoforge` (`21.1.77`), `forge` (`1.21.1-52.0.28`).

## Core Classes in `common`
- `CompanionMod`, `CompanionClient`, `ModEntities` (`companion:companion`), `ModItems` (`companion:companion_spawn_egg`).
- `entity/CompanionEntity` + `CompanionAutonomy`, `CompanionStorage`, `CompanionCrafting`, `CompanionConversation`, `CompanionGroupOrders`, `CompanionNavigation`, and AI goals under `entity/goal/*`.
- `command/CompanionCommand` (`/companion ...` Brigadier tree).
- `net/*Payload` (8 `PacketByteBuf` `CustomPayload` records) + `CompanionNetworking` (`handle*` server handlers & `sendList`).
- `client/CompanionScreen`, `CompanionManagerScreen` (`G`), `CompanionMinimapHud` (`M`), `CompanionHud`, `CompanionRenderer`.

## Platform Bridge (`common/.../platform`)
- `Services.PLATFORM` loads `IPlatformHelper` via `META-INF/services`:
  - `getPlatformName()`, `isModLoaded(id)`, `isDevelopmentEnvironment()`
  - `sendToPlayer(ServerPlayerEntity, CustomPayload)`, `sendToServer(CustomPayload)`
- Loader modules (`CompanionFabricMod`, `CompanionNeoForgeMod`, `CompanionForgeMod` + `*Client`) only wire registries, attributes, creative tabs, commands, keybinds, HUD hooks, and packet registration—**never duplicate `common` logic**.
