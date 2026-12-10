# Companion

[![Minecraft](https://img.shields.io/badge/Minecraft-1.21.1-3C8527?logo=minecraft&logoColor=white)](https://www.minecraft.net/)
[![Mod Loaders](https://img.shields.io/badge/Loaders-Fabric%20%7C%20Forge%20%7C%20NeoForge-blue)](#installation)
[![License](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)
[![CurseForge Downloads](https://img.shields.io/curseforge/dt/%5BCURSEFORGE_SLUG%5D?label=CurseForge%20Downloads&logo=curseforge)](https://www.curseforge.com/minecraft/mc-mods/%5BCURSEFORGE_SLUG%5D)
[![Discord](https://img.shields.io/badge/Discord-Join%20the%20community-5865F2?logo=discord&logoColor=white)](https://discord.gg/%5BDISCORD_INVITE%5D)

**Companion** adds a player-like NPC that can follow and protect you, gather resources, take on jobs, and respond to commands. Give each companion an order, manage a whole group, and let them help with the day-to-day work of surviving in Minecraft.

> **Project details:** Mod ID `companion` · Version `1.0.7` · Minecraft `1.21.1` · Java `21`
>
> Replace `[CURSEFORGE_SLUG]` and `[DISCORD_INVITE]` in the badges with the published project slug and invite before release.

## Features

- **A capable companion:** follows its owner, swims and dives, picks up dropped items, eats when hungry, equips armor, avoids hazards, and fights threats.
- **Choose how it works:** assign follow, stay, passive, combat, woodcutting, stone mining, diamond mining, farming, fishing, or shelter-building orders.
- **More jobs and activities:** ranch animals, patrol, guard an area, explore, sleep, return home, use chests and furnaces, and search for blocks.
- **Builds and gathers:** companions can craft tools, chop trees, mine resources, farm crops, fish, and build a shelter block by block.
- **Manage a group:** press **C** to open the companion manager. Rename companions, view their status and task, issue individual or group orders, recall them, or arrange them in formations.
- **Personality and conversations:** companions have individual names and personalities, remember recent conversations, and can chat in English or Vietnamese.
- **Three mod loaders:** the project provides separate Fabric, Forge, and NeoForge builds for Minecraft 1.21.1.

## Screenshots

<!-- Replace or add images/GIFs here as new showcase media becomes available. -->

| Living homestead and radar | Orders and seek-block UI |
| --- | --- |
| ![Living homestead and radar](curseforge-screenshots/01-living-homestead-and-radar.png) | ![Orders and seek-block UI](curseforge-screenshots/02-orders-and-seek-block-ui.png) |

| Companion manager | Tactical combat and defense |
| --- | --- |
| ![Multi-companion manager](curseforge-screenshots/03-multi-companion-manager.png) | ![Tactical combat and defense](curseforge-screenshots/04-tactical-combat-and-defense.png) |

| Farming, ranching, and fishing |
| --- |
| ![Farming, ranching, and fishing](curseforge-screenshots/05-farming-ranching-and-fishing.png) |

<!-- Showcase GIF: ![Companion gameplay](path/to/showcase.gif) -->

## Installation

Companion targets **Minecraft Java Edition 1.21.1** and requires **Java 21**.

1. Install the mod loader for your Minecraft instance.
2. Download the Companion JAR built for that loader and place it in your instance's `mods` folder.
3. For Fabric, also install **Fabric API 0.107.0+1.21.1**.
4. Launch the game with Minecraft 1.21.1.

| Loader | Required version |
| --- | --- |
| Fabric Loader | 0.16.5 or newer |
| Fabric API | 0.107.0+1.21.1 |
| NeoForge | 21.1.77 or newer |
| Forge | 52.0.28 or newer for Minecraft 1.21.1 |

Use only the JAR that matches your installed loader. Fabric API is required for Fabric; the NeoForge and Forge builds use their respective loaders.

## Getting started

1. In Creative mode, find the **Companion Spawn Egg** in the Spawn Eggs tab and use it on the ground.
2. Right-click a companion to open its command screen.
3. Use **Shift + right-click** to give it the full stack in your main hand.
4. Drop items with **Q** to let a nearby companion pick them up.
5. In Survival, an operator can use `/companion spawn` if cheats are enabled.

New companions receive a random name. Use the command screen to rename them or choose a chat language.

## Orders and controls

Right-click a companion to open its command screen. The primary orders include:

| Order | Behavior |
| --- | --- |
| Follow | Follow the owner and defend them |
| Stay | Hold position while still defending itself |
| Passive | Follow without attacking |
| Fight | Seek nearby hostile mobs and defend the owner |
| Chop trees | Gather wood and craft tools when needed |
| Mine stone | Mine stone and descend underground when appropriate |
| Mine diamonds | Mine toward valuable ores using suitable tools |
| Farm | Harvest mature crops and replant |
| Fish | Find water and fish |
| Build shelter | Construct a small shelter from available materials |

The **Other** tab contains additional tasks and commands, including patrol, guard, explore, sleep, return home, ranch animals, use a chest or furnace, and search for a block. It also provides a search field and a free-form chat box.

Press **C** to open the group manager. It lists nearby owned companions and provides individual controls, bulk orders, recall, and formation options. Change the key in **Options → Controls → Key Binds → Companion**.

## Commands

```text
/companion spawn
/companion mode <mode>
/companion ask <message>
/companion say <message>
/companion seek <target>
/companion pvp
/companion patrol
/companion guard
/companion explore
/companion sleep
/companion home
/companion sit
/companion stand
/companion stop
/companion ranch
/companion chest
/companion furnace
/companion personality <cheerful|calm|bold|curious>
/companion rename <name...>
/companion language <auto|vi|en>
/companion recall
/companion dismiss
/companion info
/companion list
/companion mode_all <mode>
/companion recall_all
```

Valid primary modes are `follow`, `stay`, `passive`, `fight`, `woodcut`, `mine_stone`, `mine_diamond`, `farm`, `fish`, and `shelter`.

## Companion behavior

Companions have a 27-slot inventory and retain their owner, name, orders, hunger, equipment, and other state across saves. They craft tools from available materials, pick up nearby drops, and can ask before taking items that belong to the player from a chest.

Their behavior adapts to the situation: they can defend their owner, call nearby companions for help, retreat to recover when badly hurt, avoid environmental hazards, and resume their previous task when safe. Work tasks include gathering, mining, farming, fishing, ranching, shelter construction, and storage.

The companion manager and HUD display current orders, health, hunger, and activity. The AI uses states such as following, combat, farming, mining, building, gathering, exploring, sleeping, and raising animals.

## Build from source

You need **Java 21**. The Gradle wrapper downloads the required Gradle distribution.

```bash
./gradlew build
```

On Windows Command Prompt or PowerShell, use:

```bat
gradlew.bat build
```

The build produces separate loader JARs under the platform modules' `build/libs/` directories (for example, `fabric/build/libs/`, `forge/build/libs/`, and `neoforge/build/libs/`). Install the JAR for your loader.

Additional development and QA tasks are available:

```bash
./gradlew runGametest
./gradlew runManagerTest
./gradlew runStorageTest
./gradlew runFarmTest
./gradlew runShelterTest
./gradlew runRanchTest
```

## License

The mod metadata declares the **MIT License**. Add the repository's `LICENSE` file before distributing the project so users can read the license terms.

## Community and support

For bug reports, include your Minecraft version, Companion version, mod loader, other installed mods, and a crash log link (for example, from [mclo.gs](https://mclo.gs/)). For feature suggestions, describe the use case and expected behavior.

Join the community on [Discord](https://discord.gg/%5BDISCORD_INVITE%5D), or visit the project on [CurseForge](https://www.curseforge.com/minecraft/mc-mods/%5BCURSEFORGE_SLUG%5D) and [Modrinth](https://modrinth.com/mod/%5BMODRINTH_SLUG%5D).
