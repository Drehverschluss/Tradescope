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
| `ask_first` | Data components of gear the window asks about before it is sold, like the parts of a set of Spell Engine. |
| `ask_first_values` | Single values of a data component the window asks about too: the component, then a list of its values. By default this is `"apotheosis:rarity": ["apotheosis:mythic"]`. |
| `gems` | Data components with gems in them. The window warns about them. |

All settings are optional. A setting in `custom.json` replaces the one of a data pack with the same name: a whole list for `surcharges` and `ask_first_values` of one component and for `buyers` of one merchant, single levels for `raritycore_levels`. The lists `from_merchants`, `ask_first` and `gems` are added up. The levels of RarityCore are only used when the list is made, so type `/tradescope values generate` after changing them.

`/reload` reads your file and all data packs again. If something is wrong, operators see it in the chat, and the log has the file, the place and what was expected. The rest of the file still counts.

## What players see

- A row "Found items" at the top of what the merchant wants. With the mouse on it, every item the merchant buys shows its value, a click keeps the values in sight.
- The line "Merchant value" in the tooltip, only inside the trade window and only if this merchant buys the item. With Statscope it stands in the footer.
- Found items never go on the table by themselves. Before mythical and unique items of RarityCore, mythic items of Apotheosis and parts of a set are sold, the button asks once more. Mythic counts without RarityCore too, the other rarities of Apotheosis do not. Change the rarities with `ask_first_values` and add more items with the item tag `tradescope:found/ask_first`.

The list never leaves the server. A player only gets the values of the items in their own inventory, and only while the window is open.

## Commands

For operators:

| Command | What it does |
|---|---|
| `/tradescope values show` | Says what the item in your hand is worth, and why. |
| `/tradescope values generate` | Makes the generated list again. |
| `/tradescope check` | Looks for goods that cost less at one merchant than another one pays, with recipes, the largest discounts and found items. The whole report goes to `config/tradescope/check.txt`. It never changes anything. |
