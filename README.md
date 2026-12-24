<!-- Logo will be added later:
<p align="center">
  <img src="common/src/main/resources/tradescope_logo.png" alt="Tradescope" width="160">
</p>
-->

<h1 align="center">Tradescope</h1>

<p align="center">
  <img alt="Minecraft 1.21.1" src="https://img.shields.io/badge/Minecraft-1.21.1-5b8731">
  <img alt="NeoForge" src="https://img.shields.io/badge/NeoForge-21.1-e68c37">
  <img alt="License MIT" src="https://img.shields.io/badge/License-MIT-blue">
</p>

> **Work in progress.** Tradescope is in early development. The current version is only the project base: it loads, but it does not change trading yet. Everything marked as *planned* below describes where I am taking it, not what it does today.

Tradescope is a NeoForge mod for Minecraft 1.21.1 (Java 21). The goal: a new trading screen for every merchant. You buy on the left, sell on the right, and settle both in a single trade. What you sell lowers the price, and if it is worth more than what you buy, you get the difference.

> **Client & Server.** The screen is on the client, but the server does the actual trade, so Tradescope belongs on the server and on every client. In singleplayer, one installation is enough.
>
> **Everybody needs it.** Since the market stalls, a client without Tradescope cannot join a server that has it, because it does not know the new block. The other way round still works: with Tradescope you can join servers without it and simply get the vanilla trading screen.

## Screenshots

<!-- Screenshots will be added later. -->

## How it works

All planned, none of this is in the current version yet:

- **Every merchant** (*planned*): Tradescope reads the finished offers from the vanilla trading menu, so villagers, wandering traders and merchants from other mods that build on that menu work without a list of supported mods. The original offers stay as they are.
- **The table** (*planned*): what you want to buy and sell is only marked on the table. Your items stay in your inventory until you confirm the trade.
- **The trade** (*planned*): the server calculates every trade itself and never trusts a price or an amount from the client. It is all or nothing: if something does not fit, nothing happens.

<!-- Technical details (network, how trades are settled) will be added later. -->

## Installation

1. Install NeoForge `21.1` (`21.1.265` or newer) for Minecraft `1.21.1`.
2. Put `tradescope-neoforge-<version>+1.21.1.jar` into the `mods` folder of the **server and of every client**.

Tradescope needs no other mods.

## What it does

Planned building blocks (none of this is in the current version yet):

- **Buy and sell in one trade** (*planned*): goods on the left, your inventory on the right, the table with the bill in the middle.
- **Barter** (*planned*): offers that cost an item, or an item plus emeralds, work in the same screen.
- **Always a reason** (*planned*): when something is locked, the screen tells you why and what you can do about it.
- **Search** (*planned*): find goods by name.
- **Reroll** (*planned*): new offers for a villager you have not traded with yet.
- **Styles** (*planned*): several built-in looks for the screen.

<!-- Later versions (own trader files, limits per player, coins) will be described once they are settled. -->

## Configuration

<!-- Will be added later. -->

There is no config yet.

## Data-driven customization

<!-- Will be added later (planned: one file per trader, currency file). -->

Nothing yet. The plan is that packs can set what a merchant buys and sells.

## Mod compatibility

<!-- Tested mods and versions will be added later. -->

There are no integrations yet. Other mods will always be optional.

## Project layout

The project uses the MultiLoader layout: shared code in `common`, loader-specific code in one module per loader. For now there is only a NeoForge module; a Fabric module can be added later.

| Module | Content |
|---|---|
| `common` | Shared code and all resources (language files). Compiles against vanilla Minecraft only, no loader classes. `platform/` holds the service interfaces for everything that differs between loaders |
| `neoforge` | The `@Mod` entry points (`TradescopeNeoForge`, `TradescopeNeoForgeClient`), the NeoForge implementations of the services and `neoforge.mods.toml` |
| `buildSrc` | Shared Gradle setup of the modules (`multiloader-common`, `multiloader-loader`) |

## Development

Requires Java 21. Gradle 9.2.1 (wrapper), ModDevGradle, NeoForge 21.1.

- No local jars are needed to build or run.
- For the dev runs, every jar in `libs/test/` (git-ignored) is added via `localRuntime`. Put the mod jars you want to test with there.

```
./gradlew build                  # jar in neoforge/build/libs (tradescope-neoforge-<version>+1.21.1.jar)
./gradlew :neoforge:runClient    # dev client (game directory run/)
./gradlew :neoforge:runServer    # dev dedicated server (game directory run/, accept the EULA in run/eula.txt)
```

### Testing

<!-- Testing steps will be added later. -->

1. `runServer` starts up to "Done" with Tradescope in the mod list.
2. `runClient` starts up to the main menu with Tradescope in the mod list.

## License and credits

MIT, see [LICENSE](LICENSE).

- The project is based on the [MultiLoader Template](https://github.com/jaredlll08/MultiLoader-Template) by Jared (CC0-1.0).
- Bug reports and suggestions: [issue tracker](https://github.com/Drehverschluss/Tradescope/issues).
