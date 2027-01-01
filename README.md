<p align="center">
  <img src="common/src/main/resources/tradescope.png" alt="Tradescope" width="160">
</p>

<h1 align="center">Tradescope</h1>

<p align="center">
  <img alt="Minecraft 1.21.1" src="https://img.shields.io/badge/Minecraft-1.21.1-5b8731">
  <img alt="NeoForge" src="https://img.shields.io/badge/NeoForge-21.1-e68c37">
  <img alt="License MIT" src="https://img.shields.io/badge/License-MIT-blue">
</p>

**Buy, sell and swap in one single trade.** Tradescope is a NeoForge mod for Minecraft 1.21.1 (Java 21) that gives every trader a new window. You put what you want on one side and what you give on the other, and press Trade once. What you sell lowers the price, and if it is worth more than what you buy, you get the difference.

Your villagers stay exactly as they are: same offers, same prices, same discounts. Trading with other players and your own shop are there from the start as well. Everything else, from coins to mystery goods, is off until you turn it on.

> **Server and client.** The server does every trade, so Tradescope belongs on the server and on every client. In singleplayer, one installation is enough.
>
> **Everybody on a server needs it.** A client without Tradescope can't join a server that has it, because it doesn't know the shop block. The other way round works: on a server without it you simply get the trade window of the game.

**[Download](https://www.curseforge.com/minecraft/mc-mods/tradescope-trading-reimagined)** | **[Wiki](https://github.com/Drehverschluss/Tradescope/wiki)** | [Getting started](https://github.com/Drehverschluss/Tradescope/wiki/Getting-Started) | [FAQ](https://github.com/Drehverschluss/Tradescope/wiki/FAQ) | [Report a bug](https://github.com/Drehverschluss/Tradescope/issues)

## Screenshots

![The same farmer, first in the trade window of the game, then with Tradescope](docs/images/vanilla-vs-tradescope.gif)

*The same farmer, before and after.*

![The trade window with the farmer: list, table and bill](docs/images/trade-window.png)

*Goods on the left, the table with the bill on the right, your inventory below.*

![Shops of villagers side by side](docs/images/shops-villagers.png)

*Every profession has its own shop, and it grows with the level of the villager.*

![The same window in all three styles](docs/images/styles.png)

*Vanilla, Ashen and Hudscope.*

**About the pictures:** the ones from the world use Complementary shaders, Fresh Animations and Distant Horizons. None of them is needed or comes with Tradescope.

## How it works

- **Every trader:** Tradescope reads the finished offers from the trade menu of the game. Villagers, wandering traders and traders of other mods that use this menu work without a list of supported mods. The offers themselves stay as they are.
- **The table is only a note.** What you want to buy and sell is marked there, and your items stay in your inventory until you confirm.
- **The server decides.** It works out every trade itself and never trusts a price or an amount from the client. It's all or nothing: if something doesn't fit, nothing happens, and the window tells you why.
- **Shops are a block of their own** with everything inside them: goods, earnings, level, and the villager who works there. Hoppers, machines, explosions and pistons can't get at any of it.

## Installation

1. Install NeoForge `21.1.265` or newer for Minecraft `1.21.1`.
2. Download Tradescope from [CurseForge](https://www.curseforge.com/minecraft/mc-mods/tradescope-trading-reimagined).
3. Put `tradescope-neoforge-<version>+1.21.1.jar` into the `mods` folder of the **server and of every client**.

Tradescope needs no other mods.

## What it does

**Right after installing**

- **[The trade window](https://github.com/Drehverschluss/Tradescope/wiki/The-Trade-Window):** all goods in one list with search, a hint like a price tag at every row, and an inventory that works like in a chest, also with inventory mods.
- **[Trading with players](https://github.com/Drehverschluss/Tradescope/wiki/Trading-with-Players):** sneak and right-click another player, talk in the window, and swap everything in one step. After every change nobody can confirm for five seconds.
- **[Your own shop](https://github.com/Drehverschluss/Tradescope/wiki/Your-Shop):** sell your goods at your own price while you are offline, and let the shop buy things for you. It grows over five levels, and you can unlock [skins](https://github.com/Drehverschluss/Tradescope/wiki/Shop-Skins) for it.
- **[Villagers at shops](https://github.com/Drehverschluss/Tradescope/wiki/Villagers-at-Shops):** let a villager move in with all of its offers, and it gets the shop of its profession.
- **Three styles:** Vanilla, Ashen and Hudscope. Choose one in the settings of the mod.

**Off until you turn it on**

| Extra | What it does | Setting |
|---|---|---|
| [Coins](https://github.com/Drehverschluss/Tradescope/wiki/Extras#coins) | Bronze, silver and gold instead of emeralds, in a purse that takes up no slot | `currency` |
| [Found items](https://github.com/Drehverschluss/Tradescope/wiki/Extras#found-items) | Five kinds of villagers buy the gear you find | `buyFoundItems` |
| [Daily limit](https://github.com/Drehverschluss/Tradescope/wiki/Extras#daily-limit) | Every player has their own amount of everything for each day | `dailyLimit` |
| [Funds](https://github.com/Drehverschluss/Tradescope/wiki/Extras#funds) | Traders only have so much money for you each day | `funds` |
| [Sales](https://github.com/Drehverschluss/Tradescope/wiki/Extras#sales) | Some goods are cheaper on some days, and regular customers get a sale of their own | `sales`, `regularSales` |
| [Gambler](https://github.com/Drehverschluss/Tradescope/wiki/The-Gambler) | A hooded trader turns up now and then and sells goods nobody knows until they are bought | `gambler` |

`preset = "RPG"` in `config/tradescope-server.toml` turns on all of them at once. `preset` and `currency` only change when the server restarts, in singleplayer when you open the world again.

## Configuration

| File | What is in it |
|---|---|
| `config/tradescope-client.toml` | Style, hotbar, messages, sounds and distances. The most important ones are on a screen of their own under Mods, Tradescope, Config |
| `config/tradescope-server.toml` | Extras, limits, shops, claims and marketplaces. Changes count as soon as the file is saved |
| `config/tradescope/` | Trader files, values, mystery goods, skins, templates and backups |

Every setting with its default is in the wiki under [Configuration](https://github.com/Drehverschluss/Tradescope/wiki/Configuration), every command under [Commands](https://github.com/Drehverschluss/Tradescope/wiki/Commands).

## Data-driven customization

Most of it works in the game, without a file: in creative mode a pencil in the trade window opens the [trader editor](https://github.com/Drehverschluss/Tradescope/wiki/Trader-Editor), and a right-click with [mystery goods](https://github.com/Drehverschluss/Tradescope/wiki/Mystery-Goods) opens theirs. The files behind it can go into the config folder or into a data pack, and `/reload` reads them again.

| What | Reference |
|---|---|
| Offers, random goods, conditions, mystery goods, your own traders | [docs/trader-files.md](docs/trader-files.md) |
| A trader of your own to copy | [docs/own-trader](docs/own-trader) |
| What an item can be asked about, templates, shorter lists | [docs/properties.md](docs/properties.md) |
| What found items are worth, and who buys them | [docs/values.md](docs/values.md) |
| Coins, currencies of other mods, money for scripts | [docs/coins.md](docs/coins.md) |
| Skins for shops, how players unlock them, shops for professions | [docs/shop-skins.md](docs/shop-skins.md) |
| Marketplaces and claims | [docs/marketplaces.md](docs/marketplaces.md) |

## Mod compatibility

All other mods are optional. I tested Tradescope on its own and in a modpack with more than 400 mods. The whole list with versions is in the wiki under [Compatibility](https://github.com/Drehverschluss/Tradescope/wiki/Compatibility).

- **Traders:** More Villagers, Goblin Traders, Easy Villagers, Villager API, the RPG Series
- **Items:** Apotheosis, RarityCore, Dungeon Difficulty, FTB Filter System
- **Recipes and inventory:** JEI, REI, EMI, Mouse Tweaks, Inventory Sorter, Trash Slot, Quark, Immersive UI
- **Land and building:** FTB Chunks, FTB Teams, MineColonies, Create
- **Rendering:** Sodium, Iris with Complementary

## How to remove

Villagers who walk around freely stay as they are. What is still **inside a shop** is gone together with the mod, so clear the shops first:

1. Make a backup of your world.
2. Run `/tradescope shops release all confirm` as an operator. All traders leave their shops, and you get a list of the shops that still have something in them.
3. Let the owners empty these shops, and collect what was cleared away with `/tradescope collect`.
4. Stop the world or the server and remove the mod.

The details are in the wiki under [Removing Tradescope](https://github.com/Drehverschluss/Tradescope/wiki/Removing-Tradescope).

## Project layout

The project uses the MultiLoader layout: shared code in `common`, everything about the loader in a module of its own. There is only a NeoForge module.

| Module | Content |
|---|---|
| `common` | Shared code and all resources. Compiles against Minecraft only, without any loader classes. `platform/` has the services for everything that differs between loaders |
| `neoforge` | The entry points, the NeoForge side of the services, the config, and the parts for other mods (`compat`, `mixin`) |
| `neoforge/src/gametest` | The tests, a mod of their own that is never part of the jar |
| `buildSrc` | The shared Gradle setup of the modules |
| `docs` | References for pack makers and servers |

| Package in `common` | Content |
|---|---|
| `trade`, `inventory` | Working out and booking a trade |
| `client` | Windows, styles, hints, shops in the world |
| `trader`, `wanted` | Trader files, the editor on the server, purchases with conditions |
| `swap` | Trading between players |
| `stall`, `skin`, `market` | Shops, their skins and marketplaces. Shops are called stalls in the code |
| `coin`, `value`, `limit`, `sale`, `mystery`, `gambler` | The extras |
| `api` | For scripts and other mods |

## Development

Requires Java 21. Gradle comes with the wrapper.

- No local jars are needed to build or run.
- For the dev runs, every jar in `libs/test/` (git-ignored) is added via `localRuntime`. Put the mods you want to test with there.

```
./gradlew build                  # jar in neoforge/build/libs
./gradlew :neoforge:runClient    # dev client (game directory run/)
./gradlew :neoforge:runServer    # dev dedicated server (game directory run/, accept the EULA in run/eula.txt)
```

### Testing

```
./gradlew :neoforge:runGameTestServer -Ptradescope.sequences=1000 -PtestMods=none    # short, without a window
./gradlew :neoforge:tradeTests --parallel --continue                                 # everything, takes about 10 minutes and opens two small game windows
```

The tests play through random trades and count every item and every emerald before and after, so nothing is ever duplicated or lost. `-Ptradescope.only=<names>` runs single tests, `-Ptradescope.seed=<seed> -Ptradescope.sequences=1` repeats a random one.

## License and credits

MIT, see [LICENSE](LICENSE).

- The textures of the coins and the purse are by Pois1x, from [Numismatic Overhaul](https://github.com/wisp-forest/numismatic-overhaul) (MIT). The full license is in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
- The project is based on the [MultiLoader Template](https://github.com/jaredlll08/MultiLoader-Template) by Jared (CC0-1.0).
- Tradescope is not affiliated with the authors of the mods it works with.
- Bug reports and suggestions: [issue tracker](https://github.com/Drehverschluss/Tradescope/issues).

**How it's made:** I'm a solo dev. I come up with the ideas, design how everything looks and works, and test and balance it myself. The 3D models of the shops are made in Blockbench. For the code and the models I work with AI tools (Claude).
