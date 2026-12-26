# What found items are worth

With this extra turned on, five merchants of the game buy the gear players find: swords from a zombie, armor from a chest, a ring from a boss. This page is for whoever makes a modpack or runs a server.

Without it nothing changes. Merchants trade exactly like in the game, there is no row for it in the window, and no file is written.

## Turn it on

In `tradescope-server.toml`:

| Setting | Meaning |
|---|---|
| `preset = "rpg"` | All extras are on. `"vanilla"` is the default. |
| `buyFoundItems` | `"automatic"` follows the preset, `"on"` and `"off"` do not. |

It works at once, no restart needed.

## Who buys what

| Merchant | Buys | Item tag |
|---|---|---|
| Weaponsmith | Weapons, also staffs and wands | `tradescope:found/weapons` |
| Armorer | Armor, robes and shields | `tradescope:found/armor` |
| Toolsmith | Tools | `tradescope:found/tools` |
| Fletcher | Bows and crossbows | `tradescope:found/ranged` |
| Cleric | Jewelry and relics | `tradescope:found/jewelry` |

They do so on every level, at a market stall and in the trader block of Easy Villagers as well. Axes go to the weaponsmith and the toolsmith. The tags already contain the gear of the game, of mods that use the common tags, and of the RPG Series, Curios, Relics and Artifacts.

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

Nothing else counts: no enchantments, gems, names, power levels or discounts. The merchant and the player get no experience for found items.

All found items on the table count together, and the sum is rounded down once at the end. If they are not worth a whole emerald together, the merchant does not take them.

**Nobody can buy something and sell it for more.** The material never counts more than nine tenths of what the item can cost at the least, with the largest discount, by bartering or by crafting it. Tradescope reads all offers for this, also those of your trader files. Goods with the mark of a merchant (`apotheosis:from_trader`) get nothing for their rarity. What machines of other mods make out of cheap goods is not known to Tradescope, so have a look at that yourself.

## Where values come from

Three lists, the first one that knows an item counts:

1. `config/tradescope/values/custom.json`: yours. Tradescope never changes it.
2. `data/<namespace>/tradescope/values/*.json` in a data pack. With KubeJS: `kubejs/data/<namespace>/tradescope/values/*.json`.
3. `config/tradescope/values/generated.json`: written by Tradescope when found items are turned on for the first time. New mods are added, everything else in it stays. Do not change this file, `/tradescope values generate` makes it again.

This is how Tradescope finds a value for the generated list, in this order:

| Source in the file | How |
|---|---|
| `merchant buys` | The lowest price a merchant pays for it. |
| `recipe` | Its cheapest material, times 0.8. |
| `estimated` | A guess from damage or armor compared with iron and diamond, and at least the value for its level of RarityCore. |
| `merchant sells` | Half of the price. This is only a note: nobody buys an item because of it. |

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
| `from_merchants` | Data components that say an item came from a merchant. Its rarity does not count then. |
| `buyers` | Which item tags a merchant buys, for example `"minecraft:mason": ["#mypack:stone_tools"]`. An empty list turns a merchant off. |
| `raritycore_levels` | What gear is worth at least by its level of RarityCore, if there is no other value: 1 for level 4, 4 for level 5, 6 for level 6 (mythical) and 20 for level 7 (unique). |
| `raritycore_levels_with_recipe` | The same for gear with a recipe, where it differs: 10 for level 7. |
| `ask_first_level`, `ask_first`, `ask_first_values`, `ask_first_items`, `ask_never_items` | Which items the window asks about before they are sold, see [below](#are-you-sure). |
| `gems` | Data components with gems in them. The window warns about them. |

All settings are optional. A setting in `custom.json` replaces the one of a data pack with the same name: a whole list for `surcharges` and `ask_first_values` of one component and for `buyers` of one merchant, single levels for `raritycore_levels`. The lists `from_merchants`, `ask_first`, `ask_first_items`, `ask_never_items` and `gems` are added up. The values in `raritycore_levels` are only used when the list is made, so type `/tradescope values generate` after changing them.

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
| `ask_first_items`, `ask_never_items` | Conditions for items in the format of the game, the same as in advancements and loot tables ("item predicates"). |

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
    { "items": "#tradescope:found/jewelry", "components": { "apotheosis:rarity": "apotheosis:epic" } },
    { "predicates": { "minecraft:custom_data": { "dd.rsf": 5 } } }
  ]
}
```

- An entry has `items`, `count`, `components` and `predicates`, and everything in it has to fit.
- `components` compares the whole component, `minecraft:custom_data` in `predicates` only looks at the keys you write down.
- A whole number in `minecraft:custom_data` fits an int, which is what mods usually write. For other kinds of numbers write the data as text: `"minecraft:custom_data": "{some_key: 5L}"`.
- An entry with something from a mod that is not there is left out without a message.

## What players see

- A row "Found items" at the top of what the merchant wants. With the mouse on it, every item the merchant buys shows its value, a click keeps the values in sight.
- The line "Merchant value" in the tooltip, only inside the trade window and only if this merchant buys the item. With Statscope it stands in the footer.
- Found items never go on the table by themselves. Before something special is sold, the button asks once more, see [above](#are-you-sure).

The list never leaves the server. A player only gets the values of the items in their own inventory, and only while the window is open.

## Commands

For operators:

| Command | What it does |
|---|---|
| `/tradescope values show` | Says what the item in your hand is worth, and why. |
| `/tradescope values generate` | Makes the generated list again. |
| `/tradescope check` | Looks for goods that cost less at one merchant than another one pays, with recipes, the largest discounts and found items. The whole report goes to `config/tradescope/check.txt`. It never changes anything. |
