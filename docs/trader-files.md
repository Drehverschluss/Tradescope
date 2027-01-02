# Trader files

A trader file says what one trader sells and wants. Without a file every trader keeps the offers of the game or of its mod, nothing changes.

## Quick start

1. In a world with cheats, type `/tradescope export minecraft:farmer`. This writes `config/tradescope/traders/minecraft_farmer.json` with everything the farmer offers now. `/tradescope export all` does it for every known trader. Existing files are never overwritten.
2. Change the file with a text editor.
3. Type `/reload`. If something is wrong, you see it in the chat, and in the log with the file, the place and what was expected.

A short file looks like this. The farmer sells bread or cake on level 1 and buys wheat, everything else stays as it was:

```json
{
  "trader": "minecraft:farmer",
  "levels": {
    "1": {
      "pick_sells": 1,
      "sells": [
        { "item": "minecraft:bread", "count": 6, "price": 1 },
        { "item": "minecraft:cake", "price": 3 }
      ],
      "buys": [
        { "item": "minecraft:wheat", "count": 20, "price": 1 }
      ]
    }
  }
}
```

## The editor in the game

Without any JSON: in creative mode a trader shows a small pencil at the top right of the trade window. It opens the editor for every trader whose normal offers Tradescope knows: the professions of the game and of other mods (More Villagers), the wandering trader and the goblins of Goblin Traders. A villager in the trader block of Easy Villagers works as well.

- **Goods:** pick up an item from your inventory and click the empty place with the "+". Every place looks like a price tag because it is only a note: your item stays in your hand. A left click takes over the whole stack, each right click adds one, and Shift-clicking an item in your inventory adds it as new goods right away. Your inventory works like in a chest, so you can tidy up while you edit. Potions, books, names and other data are kept.
- **From JEI, REI or EMI:** drag an item from the list or the bookmarks into any place that takes one. The places light up. A single item from a list only means the item: if it replaces something, the old count stays. Fluids are not taken. In the cheat mode of these mods a click that would give you an item puts a pattern at the mouse pointer instead, so no real item appears while the editor is open. If you are holding an item, a click in the list doesn't delete it. The recipe keys work on every item in the editor, and afterwards you are back at the same place.
- **Conditions:** "Conditions..." below a purchase opens a page for everything with certain properties. Put in an example item (you keep it), choose what it stands for (only this item, swords, weapons, all items) and tick what matters: its values are filled in already. Your inventory shows at once what fits. An item with data of its own, like an enchanted sword, opens the page by itself. A click on the example chooses the picture of the row. With FTB Filter System there is a place for a Smart Filter, only its text is copied.
- **Numbers:** count, price, stock and chance are in the middle, and the number for each day if [it is limited](#a-limit-for-each-day). Hold Shift for steps of 10, or click a number to type it in. The price 0 is a swap: the player gives the items at "Plus" and no emeralds. "Plus" is what the player pays on top of the price, in the file it is called `extra`.
- **Levels:** click the number of a level to set how many offers are drawn and how much money the trader has ([funds](#funds-how-much-money-a-trader-has)), or to restore the default for the whole trader.
- **Pools:** traders without levels have pools instead, for goblins from common to legendary. Their page also shows the chance that a trader has offers from this pool at all, this is `group_chance` in the file.
- **Your own pools:** the "+" behind the pools of the wandering trader and the goblins makes a new one. Click its name to change it, only the editor shows it. "Delete" on the page of a pool deletes all of it, one always has to stay. An empty pool can be saved, it just does not count.
- **What another mod changes:** offers of packs for Villager API come along with their weights, villager types, groups and limits. The editor shows what it cannot change (more groups of a level, a limit, offers only for some villagers) and keeps it. If another mod makes its offers in a way that cannot be read, the editor says so before you save.
- **Templates:** the list above the conditions keeps them under a name for other traders, see [properties.md](properties.md#templates).
- **Saving:** nothing counts until you press Save. Then the file is written and used at once, no `/reload` needed. A red dot marks everything that is not saved yet.
- **New offers:** if other goods come out of a level now, the editor asks who gets new offers: only this trader, or all of its kind (operators only). See [below](#new-offers-for-all-traders-of-a-kind).

The editor writes the file that is in use. Without one it writes `config/tradescope/traders/<mod>_<trader>.json`, for example `minecraft_farmer.json`. For a profession only the levels you have changed are in it, for a trader without levels everything. A file from a data pack is copied to the config folder first. Before a file is replaced, a copy goes to `config/tradescope/backup/<trader>/`, the last 10 are kept. If someone else has changed the file in the meantime, the editor asks. Everything it does not show, like locks, own texts and settings of other versions, stays in the file.

The server checks the creative mode and the whole file again for every save. To allow the editor only for operators, set `editorOperatorsOnly` in `tradescope-server.toml`.

## Where the files are

| Place | For |
|---|---|
| `config/tradescope/traders/*.json` | Your own pack. Folders inside are fine. |
| `data/<namespace>/tradescope/traders/*.json` in a data pack | Data packs and mods. With KubeJS: `kubejs/data/<namespace>/tradescope/traders/*.json`. |

The format is the same, and the name of the file does not matter. If both have a file for the same trader, the one in `config` is used and the log says so. Files are read when the world starts and with `/reload`.

## The file

| Setting | Meaning |
|---|---|
| `trader` | Required. A profession (`minecraft:farmer`, `morevillagers:hunter`), `minecraft:wandering_trader`, or a goblin of Goblin Traders (`goblintraders:goblin_trader`). |
| `mode` | `"replace"` (default) replaces the normal offers, `"add"` adds yours to them. |
| `funds` | Only with [funds](#funds-how-much-money-a-trader-has): emeralds the trader has for each player and day. One number for all levels, or for professions a list like `[16, 24, 32, 48, 64]`. `null` in the list, or a level that is missing at its end, keeps the usual amount. `0`: never any money. |
| `sale` | Only with [sales](#sales): `false` means nothing of this trader is ever on sale. |
| `levels` | For professions: the levels `"1"` to `"5"`. A level that is not in the file keeps its normal offers. Write `"3": {}` for a level without any offers. |
| `groups` | For traders without levels: groups with any names, all of them are used. If one group is enough, put `sells` and `buys` right into the file. An empty group does not count, the trader still has the offers of the others. |

## A level or a group

| Setting | Meaning |
|---|---|
| `sells`, `buys` | What the trader sells and what the trader wants. |
| `pick_sells`, `pick_buys` | How many entries are drawn from each list. Missing: all of them. A range like `[2, 4]` is possible. |
| `pick` | Draws from both lists together, like the game does it. Use it instead of the other two. |
| `group_chance` | How likely the whole level or group is there, from 0 to 1. Missing: always. |
| `name` | For groups: what the editor calls it. It has nothing to do with the ids of the entries, those come from the key of the group. So change `name` and not the key, or villagers and traders that exist already lose the connection to your prices. |
| `groups` | Only for a level: more groups besides its own `sells` and `buys`, each of them is drawn on its own. They can have everything in this table except `groups` and `max_offers`. |
| `max_offers` | Only for a level: if more offers than this come out of all its groups, some are left out again. Entries with a higher `chance` are more likely to stay. |

This level has two of its usual offers, and one of two rare finds:

```json
{
  "trader": "minecraft:farmer",
  "levels": {
    "1": {
      "pick": 2,
      "sells": [
        { "item": "minecraft:bread", "count": 6, "price": 1 },
        { "item": "minecraft:cactus", "count": 4, "price": 1, "types": ["minecraft:desert"] }
      ],
      "buys": [
        { "item": "minecraft:wheat", "count": 20, "price": 1 }
      ],
      "groups": {
        "finds": {
          "name": "Rare finds",
          "group_chance": 0.25,
          "pick": 1,
          "sells": [
            { "item": "minecraft:golden_apple", "price": 20, "chance": 10 },
            { "item": "minecraft:enchanted_golden_apple", "price": 64, "chance": 1 }
          ]
        }
      }
    }
  }
}
```

## An entry

Every entry has exactly one of `item`, `tag`, `original`, `match` or `mystery`.

| Setting | Meaning | If it is missing |
|---|---|---|
| `item` | The item, also with data the way the game writes it: `"minecraft:potion[potion_contents={potion:\"minecraft:healing\"}]"` | |
| `components` | The same data as JSON, instead of the brackets | no data |
| `tag` | An item tag like `"c:crops"`. In `buys` the trader wants every item of the tag, each in its own line, at most 16. In `sells` one of the items is drawn. | |
| `original` | A normal offer of this trader that stays random, for example enchanted books and treasure maps. The export writes these names. | |
| `match`, `with`, `icon` | Only in `buys`: everything with certain properties, see [below](#purchases-with-conditions) | |
| `mystery` | Only in `sells`: something nobody knows before it is bought, see [below](#mystery-goods) | |
| `count` | Pieces per trade | 1 |
| `price` | Always in emeralds. In `sells` what the player pays, in `buys` what the trader pays. 1 to 64, in `sells` without `extra` up to 128. With [coins](coins.md) also parts of an emerald, see [below](#prices-with-coins). | required, except for a swap |
| `extra` | Something the player also has to give: `"minecraft:book"` or `{ "item": "minecraft:gold_ingot", "count": 2 }` | nothing |
| `limit` | Trades until the stock is used up | 12 in `sells`, 16 in `buys` |
| `per_day` | Only with a [limit for each day](#a-limit-for-each-day): how often one player can trade this in a day. For traders without levels it counts for as long as they stay. | follows from `limit` |
| `sale` | Only in `sells` and with [sales](#sales): `false` means this entry is never on sale. | it can be |
| `xp` | Experience for the villager | like the game: 1, 5, 10, 15, 30 by level in `sells`, 2, 10, 20, 30, 30 in `buys`; 1 for traders without levels |
| `price_multiplier` | How much demand and reputation change the price | 0.05, for goblins 0 |
| `chance` | How often it is drawn: `"rare"`, `"normal"` or `"often"`. Normal is 4 times as likely as rare, often is 12 times as likely. A whole number works as well, compared to rare = 1, normal = 4 and often = 12. | `"normal"` |
| `types` | Only villagers of these types offer it. The type is the biome a villager comes from: `"minecraft:desert"`, `jungle`, `plains`, `savanna`, `snow`, `swamp`, `taiga`, or one of a mod. One name or a list. | everybody |
| `except_types` | Villagers of these types do not offer it. | nobody |
| `unless` | The name of a mystery goods template or a list of them. If all of them are there, this entry is not sold. So a general kind makes room for the narrower ones of a mod: `"unless": ["tradescope:one_handed", "tradescope:two_handed"]` | always sold |
| `standing` | Only in `levels`: `true` means the entry is never drawn. Every trader who has reached this level has it for as long as it stands in the file, also those who are there already, and `pick` does not count it. | drawn like all others |
| `only_with` | `"coins"`: the entry is only there while players pay with [coins](coins.md). | always there |
| `name`, `tooltip` | Own lines below the item tooltip, only in the trade window of Tradescope. Text or a translation key, `tooltip` can be a list. The item itself stays as it is. | nothing |
| `requires` | An advancement the player needs, for example `"minecraft:nether/root"`. Until then the entry is visible but locked, in the vanilla window as well. | open |
| `requires_text` | Your own reason for the lock. Text or a translation key. | name of the advancement |
| `id` | A lasting name for the entry, any text that is used only once in the file | made from level, list and item |

### A limit for each day

With `preset = "rpg"` or `dailyLimit = "on"` in `tradescope-server.toml` every player has an own amount of everything for each day, and the stock of the traders does not matter any more. Without it nothing in this section has an effect.

- **How much:** 4 times `limit` when the player buys or swaps, once `limit` when the trader pays, because that is where money comes from. Both numbers can be changed (`buyPerDay`, `sellPerDay`). `per_day` sets it for one entry, in trades and without any of these factors.
- **Who shares it:** all villagers with the same profession in a village. A village reaches 128 blocks from the first villager somebody has traded with (`villageRadius`), no bell is needed. Villagers remember their village, so carrying one away brings nothing on the same day.
- **What counts as the same:** the item with its data, bought or sold. Price, count and discounts do not matter, so a new price in the file does not start again. For purchases with conditions `match` and `with` count.
- **When it is new:** at sunrise, if the sun has moved at least 10000 of 24000 ticks since the last time (`awakeTicks`). Time that is skipped in bed does not count, so it fits every length of a day.
- **Wandering traders and goblins** have one amount for each player for as long as they stay: `per_day` or `limit`, without a factor.
- Prices do not rise with the demand then (`steadyPrices`), and all discounts together end at 50 percent (`discounts`).
- In the editor the number is called "Daily", or "In total" for traders that leave again. In brackets it follows from the stock.
- The limit counts in the window of the game as well. Machines that trade without a player, like the Auto Trader, are not limited.
- Operators: `/tradescope limits show <player>`, `/tradescope limits reset <player>` or `all`, and `/tradescope village`.

### Funds: how much money a trader has

With `preset = "rpg"` or `funds = "on"` in `tradescope-server.toml` traders only have so much money for each player and day. After that the things of the player still count against goods, there is just no money for them any more. Without it nothing in this section has an effect.

| | Level 1 | Level 2 | Level 3 | Level 4 | Level 5 | without levels |
|---|---|---|---|---|---|---|
| Emeralds | 16 | 24 | 32 | 48 | 64 | 32 |

- **Who shares it:** all villagers with the same profession in a village, and every player has an own amount there. The level of the villager in front of the player counts, minus what the player got today at others. Villages and days are the same as [above](#a-limit-for-each-day). Wandering traders and goblins have one amount for each player for as long as they stay.
- **What counts:** only money that is really paid out, once at the end of the whole trade. What is settled with goods costs the trader nothing, and money of the player does not fill it up.
- **If it is not quite enough,** the player can sell anyway and gets what is left, but only after a question. Nobody can give away something that brings nothing: then the window says what to take back.
- **Villages:** villagers of the same profession pay a player money in 3 villages a day (`villagesPerDay`, 0 for no limit). Goods are possible in all of them.
- **Settings:** `fundsByLevel`, `fundsWithoutLevel` and `villagesPerDay` in `tradescope-server.toml`, or `funds` in a trader file. This toolsmith has a lot on level 5 and the usual amount before:

```json
{ "trader": "minecraft:toolsmith", "funds": [null, null, null, null, 120] }
```

- A file can be about `funds` alone, like this one. Then all offers stay as they are without a file.
- In the editor the number is on the page of a level. For traders without levels it is the same on the page of every pool. In brackets it is the usual amount.
- In the window of the game an offer the trader cannot pay for is sold out, and its goods say why. Nobody can be asked there.
- **Other mods:** money that another mod gives for a sale (like the Villager Hat of Reliquified Artifacts) comes out of what is left after the trade itself, and ends there. Goods are not touched.
- Machines that trade without a player, trading between players and the own shops of players have no funds.
- `/tradescope limits show` also shows the money and the villages, `/tradescope limits reset` gives everything back.

### Sales

With `preset = "rpg"` or `sales = "on"` in `tradescope-server.toml` traders sell some goods for less on some days. Without it nothing in this section has an effect.

- **Who:** villagers from level 3 on, wandering traders and goblins.
- **When:** each day with a chance of 10 percent, once for each profession in a village. Villages and days are the same as [above](#a-limit-for-each-day). Wandering traders and goblins draw once for as long as they stay. A village has its first sale on the day after somebody has traded there for the first time.
- **What:** one or two of the goods for 20 to 40 percent less. Never what the trader wants, no swaps, and nothing that is locked with `requires`. What the player pays on top (`extra`) stays the same.
- **Whole prices:** 3 emeralds become 2, and 5 become 4 or 3. For 1 and 2 there is no price in between, so they are never on sale.
- **Never too cheap:** a sale never goes below the most another trader pays for the same goods with every bonus there is, sold as they are or after a recipe. With `discountLimit` on, all discounts together still end at `mostDiscount`.
- **Regular customers** (`regularSales`): whoever has traded with the same profession in a village on 5 days gets a sale there that nobody else has. It begins with the next day, waits until the player comes and lasts for that day. One trade a day is enough, and the days need not follow each other. If there is a sale for everybody on the same goods, the better one counts.
- **Settings:** `saleChance`, `leastSale`, `mostSale`, `saleGoods`, `saleLevel` and `regularDays`.
- **In a file:** `"sale": false` for the whole trader or for one entry. A file can be about this alone, then all offers stay as they are:

```json
{ "trader": "minecraft:librarian", "sale": false }
```

- The editor does not show it, but keeps it when you save.

Commands for operators, the console and command blocks:

| Command | What it does |
|---|---|
| `/tradescope sale start <trader or all> [percent] [days] [here]` | Starts a sale now. Without `percent` it is as much as usual, and the price is always the whole number closest to it. Without `days` it ends with the next restock. `here` means only the village you are in. |
| `/tradescope sale stop [trader or all] [here]` | Ends sales that were started like this. |
| `/tradescope sale show` | What is on sale around you, and what is in demand. |
| `/tradescope sale regular <player> <days> [trader]` | Sets the days of a regular customer in the village you are in. |

### Prices with coins

With `currency = "COINS"` or `preset = "RPG"` players pay with [coins](coins.md). Files stay in emeralds, and every price is worth the same: 1 emerald is 1 silver.

- **Between whole emeralds:** `"price": 0.5` is 5 bronze and `"price": 1.3` is 1 silver 3 bronze, with at most six decimals. This butcher sells 3 steaks for 7 bronze and pays 3 bronze for an apple:

```json
{
  "trader": "minecraft:butcher",
  "mode": "add",
  "levels": {
    "1": {
      "sells": [ { "item": "minecraft:cooked_beef", "count": 3, "price": 0.7 } ],
      "buys": [ { "item": "minecraft:apple", "price": 0.3 } ]
    }
  }
}
```

- **Without coins** such a price is rounded to whole emeralds, always in favor of the trader: 1.3 costs 2 in `sells` and brings 1 in `buys`. What would bring less than an emerald is not there. The log and operators read about both.
- **Emeralds** can stand in `buys` as goods, see the [cleric](coins.md#emeralds). In `sells` they cannot.
- A price below one emerald in `buys` works for `item` without own data, `tag` and `match`, but not for `original`. The price of mystery goods is always whole.
- In the editor prices and funds are shown as coins. Typed in they are a number of the smallest coin: 25 is 2 silver 5 bronze.

### Swaps without emeralds

Leave out `price` and use `extra`. This sells 2 gold ingots for 3 iron ingots:

```json
{ "item": "minecraft:gold_ingot", "count": 2, "extra": { "item": "minecraft:iron_ingot", "count": 3 } }
```

Two items are possible with a list: `"extra": [ "minecraft:apple", { "item": "minecraft:stick", "count": 4 } ]`. An offer of the game only has room for two things to give, so it is either emeralds and one extra, or two extras.

### Purchases with conditions

In `buys` a trader can want everything with certain properties. This weaponsmith pays 10 emeralds for any weapon with power level 4 to 7:

```json
{ "match": "#tradescope:found/weapons", "with": { "power_level": "4-7" }, "price": 10, "limit": 3 }
```

| Setting | Meaning |
|---|---|
| `match` | An item, an item tag with a `#`, a list of them, or `"*"` for every item. `"*"` needs at least one condition. |
| `with` | What each item has to have, everything in it has to fit. All properties and every way to write a condition are in [properties.md](properties.md). |
| `icon` | The picture of the row: `{ "item": "minecraft:diamond_sword", "style": "veiled" }`. The style is `"cycling"` (the items that fit, one after the other), `"fixed"` (always the same item) or `"veiled"` (in violet with a question mark). Without it several items cycle, a single one is fixed and a filter is veiled. The picture never changes what is wanted. |

- Players see one row. With the mouse on it, everything in their inventory that fits is framed and the hint lists the conditions, up to five of them and how many more there are. Nothing goes on the table by itself: they click every single piece.
- With a `count` above 1 the pieces can all be different. `extra` can be one usual item besides them, without conditions.
- The price is always the same, no discount and no demand changes it. `price_multiplier` is not possible.
- What is completely broken does not count unless `durability` says so.
- These offers only work in the window of Tradescope. In the vanilla window and for machines like the Auto Trader they are sold out, and without Tradescope as well.
- More examples: `{ "match": "minecraft:enchanted_book", "with": { "enchantments": "mending" }, "price": 12 }`, or old pickaxes without enchantments: `{ "match": "#minecraft:pickaxes", "with": { "durability": "0-25", "enchantments": "none" }, "price": 1 }`.
- To see where buying like this costs you emeralds, use `/tradescope check`.

### Mystery goods

A trader can sell things nobody knows before they are bought: an "Unknown Weapon" turns into a real weapon as soon as it lies in the inventory of the player. Only [the gambler](#the-gambler) sells them by himself, everybody else only if they are in the file. This cleric sells five kinds that come with Tradescope:

```json
{
  "trader": "minecraft:cleric",
  "levels": {
    "3": {
      "sells": [
        { "mystery": "tradescope:weapon" },
        { "mystery": "tradescope:ranged" },
        { "mystery": "tradescope:armor" },
        { "mystery": "tradescope:tool" },
        { "mystery": "tradescope:book", "price": 20, "limit": 2 }
      ]
    }
  }
}
```

| Template | What is in it | Price | Stock |
|---|---|---|---|
| `tradescope:weapon` | swords and axes | 12 | 3 |
| `tradescope:ranged` | bow, crossbow and very rarely a trident | 8 | 3 |
| `tradescope:armor` | helmets, chestplates, leggings and boots | 14 | 3 |
| `tradescope:tool` | pickaxes, shovels, hoes and axes | 10 | 3 |
| `tradescope:book` | an enchanted book with any enchantment on any level, sometimes with two or three | 15 | 3 |
| `tradescope:treasure` | everything the other kinds have except books, with better chances of its own: at least iron, one of four is diamond, 1 of 200 netherite or a trident, and always enchanted | 40 | 1 |

With mods of the RPG Series there are eight more, see [With other mods](#with-other-mods).

- **What the entry can change:** `price`, `extra`, `limit`, `per_day`, `xp`, `chance`, `requires`, and how it looks: `name` and `tooltip` (text or translation key) and `icon` (an item, Tradescope dyes it violet and puts a question mark on it). For mystery goods they stand on the item itself, so everybody sees them everywhere. `count`, `components`, `price_multiplier` and `sale` are not possible.
- **The price is the same for everybody:** no reputation, no Hero of the Village, no demand, no sale and no other mod changes it.
- **When it opens:** on the server, as soon as it lies in the inventory or the other hand of a player in survival or adventure mode, in the same slot. In chests, backpacks, bundles, hoppers and machines it stays closed, and in creative mode as well, so you can put it into chests and quests.
- **No way back:** traders buy neither closed mystery goods nor what came out of them, in no window. The item has a line about it, and the mark (`tradescope:lucky` in `minecraft:custom_data`) stays in the anvil, the grindstone, the smithing table and the crafting grid. Players can sell it to each other, in shops as well.
- **Nobody finds out the chances:** they are in no tooltip and no window, and the server never sends them to a client, only the trader file to somebody who opens the editor in creative mode. So do not write them into names. If your pack comes with the config folder, players can of course read the files there. The safe place is a data pack on the server, see [below](#the-chances).
- **The dice cannot be thrown again:** every player has an own row of results for each kind. After a crash, or in an older copy of the world, the same comes out again.
- **Nothing left:** if there is nothing in it, for example because a mod is gone, the trader does not show it any more and the log says so. Whoever has bought one already gets back what was paid. One nobody has paid for stays closed.
- **Without Tradescope:** if you remove the mod, whatever came out of mystery goods stays complete, and keeps its mark for the day you put the mod back in. Closed ones are gone, so open them before. Traders keep the rest of their goods.

#### Set them up in the game

You need no file for this. In creative mode, everything is at the item itself:

1. Open the creative inventory, tab "Tradescope". There are the five ready-made kinds, "New mystery goods" and all of your own ones. JEI, REI and EMI show them as well. Kinds of other mods come first, so you can see how they are made.
2. Take "New mystery goods" and right-click with it.
3. Pick up an item, for example a sword, and click the place "Icon" with it. You keep the item. The icon turns violet, and the type becomes "Weapons" by itself. You can choose another type beside it.
4. Type a name and press "Save". The item in your hand is the new one now, and you find it in the creative inventory.
5. Open a trader, press the pencil and click an empty place on the left with the item, like with any other goods. Set price and stock and save. Or click the empty place with nothing at the mouse pointer and choose from the list. Point at an entry to see a few things that can be inside and who sells it already (with F3 + H also its id). The small pencil in the row opens the window of the goods again.

You can put the same item into quests, chests and loot.

- **On the left** you see everything that can come out. Click an item to switch it off or on, click the list with an item from your inventory or Shift-click it to add more (you keep it), and change its tier with Shift and the wheel (with RarityCore that mod decides the tier). For books it is a list of enchantments.
- **Chances:** "For all" changes them for all mystery goods, "Only this" just here. The last tier always gets what is left to 100 percent. You can type `8`, `0.05%` or `1:2000`.
- **Try it** opens 1000 of them and shows what came out, for books also how many had three matching enchantments and how many were perfect. Nothing of it is real.
- **More:** the text of the tooltip and a loot table.
- **The list at the top** shows all mystery goods there are. Look at one, change something and press "Save as...", then it was only the start for your own.
- **Saving counts everywhere:** also for pieces that traders already offer and that lie closed in chests, because the content never stands on the item. "Reset" takes a ready-made kind back to how it came. Own ones can be deleted: here, or with the cross behind their name in this list and in the one of the trader editor. A question tells you first which traders sell them. A copy of every file that is replaced or deleted goes to `config/tradescope/backup/mystery/`.
- **Who may do this:** everybody in creative mode, or only operators with `editorOperatorsOnly` in `tradescope-server.toml`. In survival mode the right click does nothing.

The files below are the same goods, written by hand. After changing one of them use `/reload`.

#### Your own content

Instead of the name of a template, `mystery` can be an item tag, or an object with everything about the content:

```json
{ "mystery": "#tradescope:random/armor", "price": 14 }
```

```json
{
  "mystery": {
    "template": "tradescope:weapon",
    "add": [ "minecraft:trident", { "item": "minecraft:golden_sword", "tier": 3 } ],
    "remove": [ "minecraft:stone_axe", "minecraft:stone_sword" ],
    "chances": { "3": "rest", "4": 15, "5": "1:200" },
    "enchanted": 80
  },
  "name": "Dusty Blade",
  "icon": "minecraft:diamond_sword",
  "tooltip": "The dust looks old.",
  "price": 30
}
```

| Setting | Meaning |
|---|---|
| `template` | Begins with a template, everything else here changes it. |
| `kind` | An item tag. By itself only items with a tier come out of it, see below. |
| `add`, `remove` | Items, tags with a `#`, or lists of them. In `add` also `{ "item": ..., "components": ..., "tier": 4 }`. With `components` it comes out exactly like that. |
| `enchantments` | An enchantment tag: an enchanted book instead of an item. |
| `filter` | What a smart filter of FTB Filter System has found. The window writes it, see [below](#a-smart-filter-as-the-content). |
| `loot_table` | A loot table that gives exactly one item every time, like `"minecraft:gameplay/fishing/treasure"`. Tables with none or several are refused, the log says why. What other mods add to loot everywhere does not come along. |
| `chances`, `enchanted`, ... | Only for these goods, see [below](#the-chances). |

Exactly one of `template`, `kind`, `enchantments`, `loot_table` or `filter`. Only a list in `add` works as well.

- **Kinds are tags:** `tradescope:random/weapon`, `ranged`, `armor` and `tool`, and for books the enchantment tag `tradescope:random/book` (the same as `#minecraft:on_random_loot`, curses included). Make your own ones in that folder, for example `data/tradescope/tags/item/random/spears.json`. Tags that begin with `tradescope:random` are not sent to clients.
- **Tiers** say how good an item is, from 1 to 7 (with RarityCore that mod says it, see [With other mods](#with-other-mods)): the item tags `tradescope:random_tier/1` and so on. Wood and leather are 1, stone, chainmail, gold, bow and crossbow 2, iron 3, diamond 4, netherite and the trident 5. An item without a tier never comes into a kind by itself. In `add` it gets one after its rarity if you do not say it.
- **Never:** whatever is in the item tag `tradescope:never_random` never comes out, whoever has added it. The mace and the elytra are in it. Only a [loot table](#a-loot-table-as-the-content) decides everything itself.
- Wood, leather and gold are left out in the templates.
- The luck of the player changes nothing.

#### Templates

Write your own ones into `config/tradescope/mystery/<name>.json`, they are called `config:<name>`. A file in a folder, `config/tradescope/mystery/<namespace>/<name>.json`, replaces the template of a mod or a data pack with this name. In data packs they are in `data/<namespace>/tradescope/mystery/<name>.json`. They have everything of the last table, and `name`, `icon`, `tooltip`, `price`, `limit`, `requires`, `only_with`, `place` and `rarity_chances`:

```json
{
  "kind": "#tradescope:random/spears",
  "name": "Unknown Spear",
  "icon": "minecraft:trident",
  "price": 18,
  "limit": 2
}
```

- `icon` can also be a list, then the first item that is there counts.
- `requires`: a mod or a list of mods. Without all of them the template is not there.
- `only_with`: a list of item tags. The template is only there if at least one of them has something in it. That is better than `requires` if many mods can bring items for it.
- `place`: a number. Templates with one stand at the top of the lists, the lowest first.
- `rarity_chances`: like `chances`, and used instead of them if RarityCore is there. So one template has fair chances with and without its seven levels. The window only knows the chances that count right now, and only writes those.

#### The chances

They are the same for all mystery goods and stand in one place, `config/tradescope/mystery.json`. A data pack can have them as well, in `data/tradescope/tradescope/mystery.json`: on a server that is the safe place, because nobody else gets that file. What the file in the config folder says counts more. Without a file these count:

```json
{
  "chances": { "2": "rest", "3": 45, "4": 8, "5": "1:1000" },
  "enchanted": 50,
  "enchanting_levels": [10, 30],
  "two_enchantments": 12,
  "three_enchantments": 3
}
```

- Numbers are percent, decimals are fine. `"1:1000"` is exactly one of a thousand. One tier gets the `"rest"` to 100 percent.
- If a kind has nothing on a tier, its chance goes to the next lower one that has something, otherwise to the next higher one. So the ranged weapons are bows and crossbows, and 1 of 1000 is a trident.
- `enchanted`: how many items have enchantments, thrown like at the enchanting table with a level from `enchanting_levels`, without curses.
- `affixes`: how many items have affixes, only with Apotheosis. Then `enchanted` does not count, but it stays in the file for the day you remove that mod.
- `power_level`: only with Dungeon Difficulty, see [Power levels](#power-levels).
- `two_enchantments`, `three_enchantments`: how many books have two or three. They need not fit together, only the same one never comes twice.
- Everybody online reads a line in the chat when somebody finds something of tier 5, a book with three enchantments that go together on one item, or the perfect book with all three on their highest level. With RarityCore it is something mythical or unique instead of tier 5. Out of a loot table it only counts if the table seldom gives something that good, at most 1 of 100 times. Turn it off with `announceFinds` in `tradescope-server.toml`. Every player can turn it off in the own settings.

#### With other mods

Tradescope finds these mods by itself, there is nothing to switch on. Without them everything is as described above.

| Mod | What it changes |
|---|---|
| **RarityCore** | Seven levels with its names and colors instead of five tiers. Only RarityCore says which level an item has, also with everything a pack has set there. The tags `random_tier` and a `tier` in `add` do not say how good an item is any more, only that it is known. |
| **Apotheosis** | Affixes instead of enchantments. How rare they are depends on the world tier and the luck of the player who opens it, like with any other loot. |
| **RPG Series** | Eight more kinds, and long bows, short bows, rapid and heavy crossbows among the ranged weapons. |
| **FTB Filter System** | A smart filter can be the content. |
| **Dungeon Difficulty** | Every item gets a power level. With Dungeon Difficulty Addition jewelry and relics too. |

These chances count with RarityCore and Apotheosis if you have set none:

```json
{
  "chances": { "1": "rest", "2": 28, "3": 12, "4": 4, "5": "1:250", "6": "1:800", "7": "1:4000" },
  "affixes": 30
}
```

With Dungeon Difficulty and Apotheosis there is `"power_level": { "world_tier": [0, 0] }` as well.

- 1 is common, 2 uncommon, 3 rare, 4 epic, 5 legendary, 6 mythical and 7 unique. If your own file has chances already, they stay as they are, and levels that are not in it have none.
- **Missing levels:** the chance goes down like without RarityCore. But the ones of mythical and unique items never go to each other, and nothing that is missing ever makes them more likely.
- **Affixes** have the same chance on every level, on unique items too. Items Apotheosis has no category for never have any. The luck of the player only counts for how rare the affixes are, never for the chances you set here.
- The treasure has chances of its own: epic 20 percent, legendary 1 of 50, mythical 1 of 200, unique 1 of 1000 and the rest rare, 60 percent with affixes, and with Dungeon Difficulty the world tier and up to two levels more.
- After a crash the same item comes out again with the same affixes and the same name.
- Tradescope notices when RarityCore changes a level while the server is running.

| Template | What is in it | Price |
|---|---|---|
| `tradescope:one_handed` | swords, daggers, maces, sickles, the knuckles of Forcemaster and the axes of Berserker | 12 |
| `tradescope:two_handed` | claymores, double axes, glaives, hammers, spears | 12 |
| `tradescope:staff` | staves and wands for damage and healing | 12 |
| `tradescope:shield` | shields | 10 |
| `tradescope:magic_armor`, `tradescope:melee_armor`, `tradescope:archery_armor` | all four pieces of armor | 14 |
| `tradescope:jewelry` | rings and necklaces of Jewelry and of mods with the same tags | 16 |

They are made of the tags of the RPG Series, so every mod that uses these tags is in them by itself. Something only comes in by itself if it has a type (`rpg_series:weapon_type/...`, `rpg_series:armor_type/...`) and a loot tier (`rpg_series:loot_tier/...`). What you put into one of the tags `tradescope:random/...` yourself, with a data pack or a script, always counts, also without a loot tier. Or put it in by hand in the window.

More examples. A chest for warriors with better chances, only for these goods:

```json
{
  "kind": "#tradescope:random/two_handed",
  "name": "Chest of the Warlord",
  "icon": "minecraft:chest",
  "only_with": "#rpg_series:weapon_type/claymore",
  "chances": { "3": "rest", "4": 20, "5": 2, "6": "1:300", "7": "1:1500" },
  "affixes": 60,
  "price": 48
}
```

An own kind out of tags of other mods, in `data/tradescope/tags/item/random/daggers.json`. It is in the list of types in the window at once:

```json
{
  "values": [
    { "id": "#rpg_series:weapon_type/dagger", "required": false },
    "minecraft:iron_sword"
  ]
}
```

Items that shall never come out of anything belong into `data/tradescope/tags/item/never_random.json`, for example weapons only a boss may drop.

#### Power levels

With Dungeon Difficulty there is a line "Power Level" at the bottom of the page "Chances". Click it to choose:

| Choice | In a file | What it does |
|---|---|---|
| **Off** | `"off"` | Tradescope leaves the item as it is. |
| **Fixed** | `3` or `[1, 5]` | Always this level, or one out of this range. |
| **World Tier** | `{ "world_tier": [0, 2] }` | The world tier of the player who opens it (Haven 1 to Pinnacle 5) plus 0 to 2. Only with Apotheosis. |

```json
{
  "template": "tradescope:weapon",
  "name": "Sharpened Weapon",
  "power_level": [1, 5]
}
```

- Each higher level is half as likely as the one before it. From 1 to 5 that is 51.6, 25.8, 12.9, 6.5 and 3.2 percent.
- Without a setting it is the world tier with Apotheosis, and off without it. Books never have a level. The highest one is 100000.
- The level is part of the same dice as the item, so after a crash it is the same again. Dungeon Difficulty adds a small random part of its own to the damage of weapons, that one is new every time.
- Affixes come first and then the level, like with loot of a boss. An item out of a loot table that brings a level above 1 keeps it.
- Nobody who buys it sees the setting anywhere. "Try it" shows how often each level came.

#### A loot table as the content

Write down exactly what you want, also items of mods without any tags for this. First the table, for example in `data/my_pack/loot_table/blades.json`. It has to give exactly one item every time:

```json
{
  "type": "minecraft:chest",
  "pools": [
    {
      "rolls": 1,
      "entries": [
        { "type": "minecraft:item", "name": "minecraft:iron_sword", "weight": 60 },
        { "type": "minecraft:item", "name": "minecraft:diamond_sword", "weight": 20 },
        { "type": "minecraft:item", "name": "minecraft:netherite_sword", "weight": 1 }
      ]
    }
  ]
}
```

Then the mystery goods, in `data/my_pack/tradescope/mystery/blade.json`, or in the window with "More" and its name:

```json
{
  "loot_table": "my_pack:blades",
  "name": "Unknown Blade",
  "icon": "minecraft:iron_sword",
  "affixes": 30,
  "power_level": { "world_tier": [0, 2] },
  "price": 14
}
```

- What comes out and how rare it is, only the table decides. The page "Chances" just shows what comes on top: affixes and the power level.
- `affixes` counts like for other goods. An item that brings affixes from the table stays as it is, and with 0 the table decides everything. Without Apotheosis the line is about enchantments, and it is 0 as long as these goods do not say something else themselves.
- Tables that other mods fill when they are loaded, like those of the RPG Series, work too. What mods add to all loot in the world does not come along, that would be a second item.
- `never_random` does not count here: what stands in the table comes out.

#### A smart filter as the content

With FTB Filter System choose the type "FTB filter" and put a Smart Filter in from your inventory. It is only read, you keep it. Tradescope asks it about every item once and shows what fits. Switch off single items or put more in like always.

- The list is saved. It does not change by itself later, and it also counts without FTB Filter System. Put the filter in again to ask it again.
- `never_random` counts more than the filter, and items that stack are left out.
- More than 200 items are refused, and so is a filter that is empty or broken.

#### Changing what comes out

Right before the item lies in the inventory Tradescope fires an event on the event bus of NeoForge: `com.drehverschluss.tradescope.api.MysteryRevealEvent`. It comes for loot tables as well, and after affixes and power level. It knows the player, the item, the goods, the tier and whether there are affixes, and you can change the item or put another one in its place. Afterwards Tradescope makes sure that it is one item with the mark on it. If nothing usable is left, the player gets what it was before. With KubeJS, in `kubejs/server_scripts/`:

```js
NativeEvents.onEvent('com.drehverschluss.tradescope.api.MysteryRevealEvent', event => {
  if (event.getGoods() == 'tradescope:weapon' && event.getTier() <= 2) event.setItem(Item.of('minecraft:iron_sword'))
})
```

| Command | What it does |
|---|---|
| `/tradescope mystery give <players> <template> [count]` | Gives closed ones, for quests and events. Nobody has paid for them. |
| `/tradescope mystery test <template> [count]` | Tries it out 1000 times or up to 100000 times and writes the result into the chat. Nothing of it is real. |

### Original offers

`limit`, `xp`, `price_multiplier` and `price` can be set together with `original`, the rest stays random. If an original offer does not exist any more, for example after an update of a mod, the entry is skipped and reported.

### The id

Villagers remember for each offer which entry it came from. That is how a new price or a lock reaches offers that exist already. The order in the file does not matter. If you do not write an id, the entry gets one from its level, list and item. Write your own if you want to move an entry to another level and keep the connection.

If the same item is in one list several times, the ids also depend on price, count and extra. Give such entries an id of their own.

## The gambler

A hooded trader who sells [mystery goods](#mystery-goods). With `preset = "rpg"` in `tradescope-server.toml`, or with `gambler = "on"`, he turns up near a player in the overworld now and then, and his own shop can be crafted. Without it he never comes, and neither his spawn egg nor his shop is in JEI, REI, EMI or the creative inventory. Operators still get the egg with `/give`, and once they have placed him in a shop he stays there and learns.

| Setting | Meaning | Default |
|---|---|---|
| `gambler` | `on`, `off` or `automatic`: only with the preset RPG | `automatic` |
| `gamblerPause` | For so many minutes nobody comes at the beginning of a world, and again after one has turned up. Only time with somebody in the overworld counts. 0 for no pause. | 120 |
| `gamblerChance`, `gamblerChanceStep`, `gamblerMostChance` | At the end of the pause there is the first attempt, then one every 20 minutes. The first chance, how much more it gets each time he does not come, and the highest one, in percent. | 10, 5, 50 |
| `gamblerDistance` | So many blocks around a gambler no other one turns up, whether he stands in his shop or is on his way, also where nobody has loaded him. Other players far away still get one. If it is like that for everybody, the attempt does not count. 0 for everywhere. | 256 |
| `gamblerStay` | After so many minutes he moves on. The time stands still while somebody trades with him. | 40 |
| `gamblerBoat` | In a boat, a cart or on another seat his time stands still, however long the journey takes. Only after so many minutes at the same place, within 64 blocks, it goes on, until the journey does. 0: he always waits. | 180 |

With these numbers he comes every 3 hours and 10 minutes on average.

- **His shop:** a new empty shop in the middle, three purple wool above it, a gold ingot on both sides, and a bone block, an emerald block and a bone block below. Bring him there by boat, or place the shop beside him, and choose "Take in". As long as he stands there he stays. When he is dismissed his time begins from the start, and he takes level, goods and stock along. A shop with a level, a skin, a light or a text cannot be used for the recipe, so nothing gets lost.
- **What he sells** is in a trader file like that of everybody else, `data/tradescope/tradescope/traders/gambler.json` with five levels. Change it with the pencil in his trade window, or with `/tradescope export tradescope:gambler`. If his file leaves nothing to the dice, like the one that comes with Tradescope, he always has exactly what stands in it, with new goods at once.
- **On his way** he has the goods of his level and a fixed stock for everybody together. He gets nothing new and learns nothing there. In his shop he learns with every purchase and refills like a villager.
- **With a [limit for each day](#a-limit-for-each-day)** the amount for each player and day counts for all gamblers together, in any number of shops and on their way.
- He is no villager: he founds no village, has no sales, and nobody can pick him up as an item. Mods that ask the tag `c:capturing_not_supported` leave him alone.
- `/tradescope gambler` says how likely he comes next, `/tradescope gambler spawn` lets him come at once. Commands and spawn eggs always work.

## Your own traders

The gambler is just one of them. A second file makes a trader of your own, with a name, a figure and a shop. [docs/own-trader](own-trader) has a complete example to copy: a hunter who sells arrows and buys what monsters drop. Copy the folder into `datapacks` of the world **and** into `resourcepacks`, or its folders `data` and `assets` into `kubejs`. Then rename `mypack`.

**1. Who it is:** `data/<namespace>/tradescope/custom_traders/<name>.json`

| Setting | Meaning | If it is missing |
|---|---|---|
| `name` | Text or a translation key | the name of the file |
| `clothes` | The picture of his clothes: `"mypack:hunter"` is `assets/mypack/textures/entity/trader/hunter.png` in a resource pack | those of `profession` |
| `profession` | Without a picture he wears the clothes of this profession, like `"minecraft:fletcher"` or one of a mod | plain clothes of a village |
| `shop` | What a shop looks like while he works in it, any type of shop like `"tradescope:fletcher"`, `"tradescope:gambler"` or `"morevillagers:hunter"` | the market |
| `stay` | Minutes until he moves on | the setting `gamblerStay` |
| `appears` | How he turns up by himself: `chance`, `chance_step`, `most_chance`, `pause` and `distance`, like the settings of the gambler and with the same defaults. Every trader is counted on his own. | never by himself |
| `requires` | A mod or a list of mods. Without them the trader is not there. | |

**2. What he sells:** a trader file with `"trader": "<namespace>:<name>"` and `levels`, like for a profession. He can also buy, everything on this page works.

**3. How he looks:** he is a villager in clothes of his own. The picture has 64 x 64 pixels and is laid out like the one of a profession of the game (`assets/minecraft/textures/entity/villager/profession/`), it goes over the face and skin of the villager. Whatever shall be seen has to be in there, the clothes of the village are not below it. Resource packs that change villagers, like Fresh Animations, move him as well: leave the small area from x 13 to 20 and y 19 to 23 empty, that is where they keep the eyes.

- He works in every shop a villager can work in, and the shop then looks like his. When he goes, it is the shop from before again.
- `/tradescope traders` lists them all, `/tradescope traders spawn <trader>` lets one come, `/tradescope traders egg <trader>` gives his spawn egg.
- All files are read with `/reload`, mistakes stand in the chat and in the log. If the picture is missing he wears the clothes of his profession.
- If his file is gone, he waits: he keeps goods, level and name and does not trade or move on until the file is back.
- Without Tradescope he and the gambler are gone.

## Packs for Villager API and other mods that change offers

Without a trader file Tradescope never touches what other mods offer, and changes of a pack arrive by themselves. As soon as there is a file for a trader, the levels in it count and not the pack.

- `/tradescope export` and the editor start with what the packs of Villager API offer now: weights as `chance`, offers of a biome as `types` and `except_types`, several packs as `groups`, and `trade_list_max` as `max_offers`. "Reset" in the editor, or deleting the file, brings the packs back.
- What packs of Villager API change about the wandering trader cannot be read. The editor and the export say so.
- Mods that change how many offers a level has are taken over as `pick`. Mods that make offers of their own at the moment they are rolled (like Dynamic Villager Trades) cannot be read, there is a warning before you save. Better do not use a file for such traders.

## What happens to villagers that exist already

- New goods come when the villager rolls new offers or reaches the next level.
- A new price, count or limit applies at once. Used stock, demand and discounts stay.
- Offers from before there was a file for the trader know nothing about it. They stay as they are until the villager rolls new ones.
- If someone is trading, the window shows the new state, and a trade with the old price is refused.
- An entry you remove from the file stays with villagers that have it until they roll again. It is not locked any more.
- If the whole file is gone, what was locked stays locked until the villager rolls again.

### New offers for all traders of a kind

After saving or restoring the default, operators can choose "All farmers". Players may have waited a long time for one of these offers, so there is a second question that says what gets lost, and it cannot be undone.

- Only levels whose goods have changed since the last time are rolled again, and offers that do not come from the file any more. All other levels, the level and the experience stay. Traders without levels get all of their offers again.
- Traders that are loaded follow at once, all others as soon as they are loaded, no matter how long that takes. Each of them follows only once. That includes villagers at shops, in blocks and items of Easy Villagers, and zombies that are healed later.
- An open trade window shows the new offers, and what was on the table goes back.
- If another mod has changed the order of the offers of a villager, nobody can tell which ones belong to which level. It keeps all of them, and the editor says how many did. Roll those one by one.
- The server log says who has done it, when and for which levels.

## Mistakes

A mistake never stops the game. The entry is left out, the rest counts. If a level has no usable entry left, it keeps its normal offers. What was locked stays locked while its file has a mistake or is gone. Entries of mods that are not installed are skipped without a warning. Settings Tradescope does not know are reported and kept in the file.

## A complete example

```json
{
  "trader": "minecraft:cleric",
  "mode": "replace",
  "levels": {
    "1": {
      "pick_sells": 1,
      "pick_buys": [1, 2],
      "sells": [
        { "item": "minecraft:redstone", "count": 2, "price": 1 },
        { "item": "minecraft:potion[potion_contents={potion:\"minecraft:healing\"}]", "price": 4, "limit": 6, "chance": "rare" }
      ],
      "buys": [
        { "item": "minecraft:rotten_flesh", "count": 32, "price": 1 },
        { "tag": "c:ingots/gold", "count": 3, "price": 1, "limit": 12 }
      ]
    },
    "2": {
      "sells": [
        {
          "id": "ghast_tear",
          "item": "minecraft:ghast_tear",
          "price": 12,
          "extra": { "item": "minecraft:gold_ingot", "count": 2 },
          "limit": 4,
          "xp": 10,
          "price_multiplier": 0.2,
          "name": "Still warm",
          "tooltip": ["From the far side of the Nether.", "Handle with care."],
          "requires": "minecraft:nether/root",
          "requires_text": "Visit the Nether first."
        }
      ]
    }
  }
}
```
