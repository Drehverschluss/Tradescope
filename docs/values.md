# What found items are worth

With this extra turned on, five traders of the game buy the gear players find: swords from a zombie, armor from a chest, a ring from a boss. This page is for whoever makes a modpack or runs a server.

Without it nothing changes. Trading is exactly like in the game, there is no row for it in the window, and no file is written.

## Turn it on

In `tradescope-server.toml`:

| Setting | Meaning |
|---|---|
| `preset = "rpg"` | All extras are on. `"vanilla"` is the default. |
| `buyFoundItems` | `"automatic"` follows the preset, `"on"` and `"off"` do not. |

`buyFoundItems` works at once. `preset` only changes when the server restarts, in singleplayer when you open the world again.

## Who buys what

| Trader | Buys | Item tag |
|---|---|---|
| Weaponsmith | Weapons, also staffs and wands | `tradescope:found/weapons` |
| Armorer | Armor, robes and shields | `tradescope:found/armor` |
| Toolsmith | Tools | `tradescope:found/tools` |
| Fletcher | Bows and crossbows | `tradescope:found/ranged` |
| Cleric | Jewelry and relics | `tradescope:found/jewelry` |

They do so on every level, at a shop and in the trader block of Easy Villagers as well. Axes go to the weaponsmith and the toolsmith. The tags already contain the gear of the game, of mods that use the common tags, and of the RPG Series, Curios, Relics and Artifacts.

Never bought: money, boxes and backpacks, and everything in `tradescope:found/never`. That tag has the totem of undying and all gear of Silent Gear, because there one weapon can be made of cobblestone or of netherite and nobody can tell what it is worth.

To take something out of a tag, use `remove` in your data pack, for example in `data/tradescope/tags/item/found/never.json`:

```json
{
  "values": [],
  "remove": ["silentgear:ring"]
}
```

## How a price comes about

**(material + rarity) x durability**

- **Material:** what the item is worth without anything on it, see below.
- **Rarity:** with Apotheosis 1 for common, 2 for uncommon, 5 for rare, 10 for epic and 20 for mythic.
- **Durability:** half worn is half the price.

Nothing else counts: no enchantments, gems, names, power levels or discounts. The trader and the player get no experience for found items.

All found items on the table count together, and the sum is rounded down once at the end. If they are not worth a whole emerald together, the trader does not take them.

**Nobody can buy something and sell it for more.** The material never counts more than nine tenths of what the item can cost at the least, with the largest discount, by bartering or by crafting it. Tradescope reads all offers for this, also those of your trader files. Goods with the mark of a trader (`apotheosis:from_trader`) get nothing for their rarity. What machines of other mods make out of cheap goods is not known to Tradescope, so have a look at that yourself.

### In demand today

With `preset = "rpg"` or `demand = "on"` in `tradescope-server.toml` a trader looks for one kind of found items on some days, for example swords, and pays 50 percent more for them. That is drawn like a [sale](trader-files.md#sales): once for each profession in a village, with a chance of 15 percent (`demandChance`, `demandBonus`).

- Only the rarity brings more, never the material. An item without a rarity is worth the same as always, so crafting for such a day does not pay off. Without a mod that gives items a rarity nothing is ever in demand.
- What a trader sells with the same rarity on it never brings more than nine tenths of its lowest price, also on such a day.
- The kinds are item tags in a folder `demand`. Tradescope has `swords`, `axes`, `staves`, `bows`, `crossbows`, `shields`, `helmets`, `chestplates`, `leggings`, `boots`, `pickaxes`, `shovels`, `hoes`, `rings` and `necklaces`. A trader only looks for kinds with something in them it buys.
- **Your own kinds:** put a tag into your data pack, for example `data/mypack/tags/item/demand/scythes.json`, and its name into a language file: `"tag.item.mypack.demand.scythes": "Scythes"`. To leave one out, replace it with an empty tag: `{ "replace": true, "values": [] }` in `data/tradescope/tags/item/demand/hoes.json`.

## Where values come from

Three lists, the first one that knows an item counts:

1. `config/tradescope/values/custom.json`: yours. Tradescope never changes it.
2. `data/<namespace>/tradescope/values/*.json` in a data pack. With KubeJS: `kubejs/data/<namespace>/tradescope/values/*.json`.
3. `config/tradescope/values/generated.json`: written by Tradescope when found items are turned on for the first time. New mods are added, everything else in it stays. Do not change this file, `/tradescope values generate` makes it again.

This is how Tradescope finds a value for the generated list, in this order:

| Source in the file | How |
|---|---|
| `trader buys` | The lowest price a trader pays for it. |
| `recipe` | Its cheapest material, times 0.8. |
| `estimated` | A guess from damage or armor compared with iron and diamond, and at least the value for its level of RarityCore. |
| `trader sells` | Half of the price. This is only a note: nobody buys an item because of it. |

Entries with `"check": true` are guesses. Have a look at them before you publish a pack.

## The file

```json
{
  "values": {
    "minecraft:trident": 6,
    "#rpg_series:loot_tier/tier_1_relics": 0.5,
    "somemod:worthless_sword": 0
  },
  "surcharges": {
    "apotheosis:rarity": { "apotheosis:mythic": 30 }
  }
}
```

| Setting | Meaning |
|---|---|
| `values` | Emeralds for one piece, by item or by item tag with a `#`. Up to three decimals. An item counts more than a tag, 0 means nobody buys it. |
| `surcharges` | What the value of a data component is worth on top: the component, then its value and the emeralds. If an item has several, the highest one counts. |
| `from_merchants` | Data components that say an item came from a trader. Its rarity does not count then. |
| `buyers` | Which item tags a trader buys, for example `"minecraft:mason": ["#mypack:stone_tools"]`. An empty list turns a trader off. |
| `raritycore_levels` | What gear is worth at least by its level of RarityCore, if there is no other value: 1 for level 4, 4 for level 5, 6 for level 6 (mythical) and 20 for level 7 (unique). |
| `raritycore_levels_with_recipe` | The same for gear with a recipe, where it differs: 10 for level 7. |
| `ask_first_level`, `ask_first`, `ask_first_values`, `ask_first_items`, `ask_never_items` | Which items the window asks about before they are sold, see [below](#are-you-sure). |
| `gems` | Data components with gems in them. The window warns about them. |

All settings are optional. A setting in `custom.json` replaces the one of a data pack with the same name: a whole list for `surcharges` and `ask_first_values` of one component and for `buyers` of one trader, single levels for `raritycore_levels`. The lists `from_merchants`, `ask_first`, `ask_first_items`, `ask_never_items` and `gems` are added up. The values in `raritycore_levels` are only used when the list is made, so type `/tradescope values generate` after changing them.

`/reload` reads your file and all data packs again. If something is wrong, operators see it in the chat, and the log has the file, the place and what was expected. The rest of the file still counts.

## Are you sure?

Before something special is sold, the button asks once more. It asks once for each trade, not once for each item, and names the items. This is only a protection against mistakes: it never changes a price.

By default it asks about everything from "Legendary" on, mythic items of Apotheosis (also without RarityCore) and parts of a set. This is the order, the first rule that fits counts:

1. An item with a data component in `ask_first` always asks. By default these are the parts of a set of Spell Engine.
2. Anything in the item tag `tradescope:found/ask_never` or in `ask_never_items` never asks.
3. Anything in the item tag `tradescope:found/ask_first`, in `ask_first_items` or in `ask_first_values` asks.
4. Anything with at least the level in `ask_first_level` asks.

| Setting | Meaning |
|---|---|
| `ask_first_level` | The level of RarityCore from which on the window asks: 5 (legendary) by default, 6 is mythical, 7 is unique, 0 turns it off. If Apotheosis gave the item a rarity, RarityCore only shows that one, but here the higher one of both levels counts: a unique weapon or a netherite sword still asks when it is epic or less, an epic diamond sword does not. |
| `ask_first` | Data components, it is enough if the item has one of them. |
| `ask_first_values` | Single values of a data component: the component, then a list of its values. By default this is `"apotheosis:rarity": ["apotheosis:mythic"]`. |
| `ask_first_items`, `ask_never_items` | Items and what they have to have, written the same way as in [trader files](trader-files.md). |

### With item tags

A tag always counts for every item of a kind. It cannot tell a diamond sword with a rarity from one without, that is what the level and the conditions are for.

Ask about every elytra, `data/tradescope/tags/item/found/ask_first.json`:

```json
{ "values": ["minecraft:elytra"] }
```

Never ask about netherite tools, `data/tradescope/tags/item/found/ask_never.json`:

```json
{ "values": ["minecraft:netherite_pickaxe", "minecraft:netherite_shovel", "minecraft:netherite_hoe"] }
```

### With conditions

The first one asks about epic jewelry but not about epic swords, the second one about everything with power level 5 of Dungeon Difficulty:

```json
{
  "ask_first_items": [
    { "match": "#tradescope:found/jewelry", "with": { "rarity": "epic" } },
    { "match": "*", "with": { "power_level": 5 } }
  ]
}
```

- All properties and conditions are in [properties.md](properties.md). `match` is an item, an item tag with a `#`, a list of them or `"*"` for every item. `with` is what each item has to have, and everything in it has to fit. Without `with` every item of `match` counts.
- `"*"` needs at least one condition.
- An entry with something from a mod that is not there is left out without a message.

## What players see

- A row "Found items" at the top of what the trader wants. With the mouse on it, every item the trader buys shows its value, a click keeps the values in sight.
- The line "Trader value" in the tooltip, only inside the trade window and only if this trader buys the item. With Statscope it stands in the footer.
- Found items never go on the table by themselves, a player offers them with Shift and a click or puts them down there. Before something special is sold, the button asks once more, see [above](#are-you-sure).

The list never leaves the server. A player only gets the values of the items in their own inventory, and only while the window is open.

## Commands

For operators:

| Command | What it does |
|---|---|
| `/tradescope values show` | Says what the item in your hand is worth, and why. |
| `/tradescope values generate` | Makes the generated list again. |
| `/tradescope check` | Looks for goods that cost less at one trader than another one pays, with recipes, the largest discounts and found items. The whole report goes to `config/tradescope/check.txt`. It never changes anything. |
